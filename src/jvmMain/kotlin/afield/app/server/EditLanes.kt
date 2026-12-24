package afield.app.server

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Where one message stands in the order of its socket: the lanes it takes a place in, and the lanes it
 * waits for without taking one. A lane is a name such as `box:<uid>` (see [messagePlace]).
 *
 * A message waits for every earlier one in its lanes and in those of [after]. It gives up on one that has
 * been running for [EditLanes]' patience, in its own lanes too, so a handler that hangs delays the page
 * once and cannot stop it.
 *
 * @param lanes the lanes this message takes a place in; empty for one that nothing waits for
 * @param after lane names, or prefixes ending in `:` for every lane of a kind, waited for as well
 * @param atMostMillis the longest this message waits in all; null for no such limit
 * @param launches starts something that a later message with [stops] in the same lane withdraws
 * @param stops withdraws the launches in its lanes that have not begun
 * @param values the values this message replaces whole, such as `<uid>/code`
 * @param repeatable setting [values] once more does no harm, so it can put right what an older message overwrote late
 */
internal data class LanePlace(
    val lanes: List<String>,
    val after: List<String> = emptyList(),
    val atMostMillis: Long? = null,
    val launches: Boolean = false,
    val stops: Boolean = false,
    val values: List<String> = emptyList(),
    val repeatable: Boolean = false,
)

/**
 * What a message is told when its handler runs.
 *
 * @param stopped the lanes in which a stop arrived while this launch was waiting: what it has to leave out
 * @param only when a value is set for the second time (see [LanePlace.repeatable]), the ones to set; null the first time
 */
internal class LaneTurn(val stopped: Set<String> = emptySet(), val only: Set<String>? = null)

/**
 * How a message is named.
 *
 * @param log for the log: its name and ids
 * @param plainly for a person: asked for only when a stall is shown, since it looks up the boxes' names
 */
internal class LaneMessage(val log: String, val plainly: () -> String = { log })

/**
 * A handler that ran past the patience while something waited for it.
 *
 * @param id the same for the start and the end of one stall
 * @param startedAt when the handler began, in milliseconds since 1970
 * @param endedAfter how long it ran, once it has finished; null while it still runs
 */
internal class Stall(val id: Long, val message: LaneMessage, val startedAt: Long, val endedAfter: Long?)

/**
 * The threads message handlers run on. Not [Dispatchers.Default], which has a thread per core: that many
 * handlers blocked at once would leave none to run the next message, or to send the page anything. Requests
 * have their own share, so an interrupt gets through whatever the lanes are doing.
 */
internal object SocketThreads {
    val lanes: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(256)
    val requests: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(256)
}

/**
 * Runs the messages of one socket in the order they arrived, where that order matters.
 *
 * Every message used to start in a coroutine of its own, and two sent together could land the other way
 * round: a drag ended on an earlier frame, a box was connected before it existed, a pen stroke lost its
 * points. Which messages have to wait for which is [MESSAGE_ORDER]; this class only keeps the lanes.
 *
 * Boxes don't wait for each other: the first edit to a Kotlin box may build its engine, which takes a while.
 *
 * @param dispatcher where the messages that take a place in a lane run
 * @param patienceMillis how long a message may run before the ones behind it stop waiting
 * @param warn told, in a sentence, whenever the order was not kept or a message was dropped
 * @param stall told once when a handler is passed for running too long, and once when it finishes
 */
internal class EditLanes(
    dispatcher: CoroutineDispatcher = SocketThreads.lanes,
    private val patienceMillis: Long = 10_000,
    private val warn: (String) -> Unit = {},
    private val stall: (Stall) -> Unit = {},
) {
    private enum class State { Waiting, Begun, Dropped }

    private class Entry(val number: Long, val what: LaneMessage, val place: LanePlace, val edit: suspend CoroutineScope.(LaneTurn) -> Unit) {
        lateinit var job: Job
        val state = AtomicReference(State.Waiting)
        /** Completes when this message stops waiting and its handler begins, which is at [began] ([System.nanoTime]). */
        val begun = CompletableDeferred<Unit>()
        @Volatile var began = 0L
        /** The lanes of the stops that arrived while this launch was waiting. */
        val stopped: MutableSet<String> = ConcurrentHashMap.newKeySet()
        /** How many messages went ahead of this one because it ran for too long. */
        val overtakers = AtomicInteger()
        /** Its handler has returned, so it can no longer be passed. Guarded by the entry, as is telling of its stall. */
        var returned = false
        /** The newest message sent after this one for each of its values. */
        val newer = ConcurrentHashMap<String, Entry>()
        val ranMillis: Long get() = (System.nanoTime() - began) / 1_000_000
    }

    private enum class Waited { Ended, Hung, Closing }

    // Not a child of the socket's scope: an edit already received still applies when its page goes away.
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val numbers = AtomicLong()
    /** The messages that have not finished. */
    private val entries: MutableSet<Entry> = ConcurrentHashMap.newKeySet()
    private val closing = CompletableDeferred<Unit>()

    /** Runs [edit] after every edit already submitted for the lane [lane]. */
    fun submit(lane: String, edit: suspend CoroutineScope.(LaneTurn) -> Unit) = submit(LanePlace(listOf(lane)), LaneMessage(lane), edit)

    /** Runs [edit] at [place]. Call it from the one coroutine reading the socket. */
    @Synchronized
    fun submit(place: LanePlace, what: LaneMessage = LaneMessage(place.lanes.firstOrNull().orEmpty()), edit: suspend CoroutineScope.(LaneTurn) -> Unit) {
        val entry = Entry(numbers.incrementAndGet(), what, place, edit)
        val turn = turn(place, what)
        if (place.values.isNotEmpty()) inLanes(place.lanes).forEach { older ->
            place.values.forEach { if (it in older.place.values) older.newer[it] = entry }
        }
        val launches = if (place.stops) inLanes(place.lanes).filter { it.place.launches } else emptyList()
        launches.forEach { it.stopped += place.lanes }
        entry.job = scope.launch {
            turn()
            if (!entry.state.compareAndSet(State.Waiting, State.Begun)) return@launch
            entry.began = System.nanoTime()
            entry.begun.complete(Unit)
            // A launch in the middle of its handler may not have registered yet what there is to stop, so stop it again after.
            val starting = launches.filter { it.state.get() == State.Begun && it.job.isActive }
            try {
                edit(LaneTurn(entry.stopped))
                if (starting.isNotEmpty()) {
                    starting.forEach { waitFor(it) }
                    edit(LaneTurn(entry.stopped))
                }
            } finally {
                synchronized(entry) {
                    entry.returned = true
                    if (entry.overtakers.get() > 0) endStall(entry)
                }
            }
        }
        entries += entry
        entry.job.invokeOnCompletion { entries -= entry }
    }

    /** Whatever [entry] did just now came after messages sent later, so set the newest of its values again. */
    private fun endStall(entry: Entry) {
        if (closing.isCompleted) return
        val again = entry.newer.keys.toList()
        warn("${entry.what.log} finished after ${entry.ranMillis} ms, behind at least ${entry.overtakers.get()} sent after it" +
            if (again.isEmpty()) "" else "; setting ${again.joinToString()} to the newer value again")
        stall(Stall(entry.number, entry.what, System.currentTimeMillis() - entry.ranMillis, entry.ranMillis))
        // [entry] is still in [entries], so a message sent before this one is in `newer`, and one sent after it waits for it.
        // It names no values: it is not a newer one itself.
        if (again.isNotEmpty()) submit(LanePlace(entry.place.lanes), LaneMessage("the newer value after ${entry.what.log}")) {
            entry.newer.entries.groupBy({ it.value }, { it.key }).toSortedMap(compareBy { it.number }).forEach { (newest, values) ->
                if (newest.place.repeatable) newest.edit(this, LaneTurn(only = values.toSet()))
            }
        }
    }

    private fun inLanes(names: List<String>): List<Entry> = if (names.isEmpty()) emptyList() else entries.filter { entry ->
        entry.job.isActive && names.any { name -> if (name.endsWith(':')) entry.place.lanes.any { it.startsWith(name) } else name in entry.place.lanes }
    }

    /**
     * What a message at [place] has to wait for now, as a function that waits for it. For a message that takes
     * no place in a lane: it can run for minutes anywhere, and nothing sent after it waits.
     */
    fun turn(place: LanePlace, what: LaneMessage = LaneMessage("a request")): suspend () -> Unit {
        val ahead = inLanes(place.lanes + place.after).sortedBy { it.number }
        val wait: suspend () -> Unit = { ahead.forEach { if (waitFor(it) == Waited.Hung) overtake(it, what) } }
        return if (place.atMostMillis == null) wait else ({ withTimeoutOrNull(place.atMostMillis) { wait() } })
    }

    private fun overtake(ahead: Entry, what: LaneMessage): Unit = synchronized(ahead) {
        if (ahead.returned || ahead.overtakers.getAndIncrement() > 0) return
        warn("${ahead.what.log} has run for ${ahead.ranMillis} ms; ${what.log} and whatever else waited go ahead of it")
        stall(Stall(ahead.number, ahead.what, System.currentTimeMillis() - ahead.ranMillis, null))
    }

    /** Waits until [entry] ends, has run for the patience, or the socket closes. The time it spends waiting itself does not count. */
    private suspend fun waitFor(entry: Entry): Waited {
        if (!entry.job.isActive) return Waited.Ended
        select<Waited?> {
            entry.job.onJoin { Waited.Ended }
            closing.onAwait { Waited.Closing }
            entry.begun.onAwait { null }
        }?.let { return it }
        return withTimeoutOrNull(patienceMillis - entry.ranMillis) {
            select {
                entry.job.onJoin { Waited.Ended }
                closing.onAwait { Waited.Closing }
            }
        } ?: if (entry.job.isActive) Waited.Hung else Waited.Ended
    }

    /**
     * Waits up to [timeoutMillis] for the messages already submitted. Then the ones that are waiting stop doing so
     * and get a last second, so an edit sent behind an action that hangs is still applied. What is left is dropped,
     * with a warning for each.
     */
    suspend fun finish(timeoutMillis: Long = 5_000) = withContext(NonCancellable) {
        suspend fun all() = scope.coroutineContext.job.children.forEach { it.join() }
        if (withTimeoutOrNull(timeoutMillis) { all() } == null) {
            closing.complete(Unit)
            withTimeoutOrNull(minOf(timeoutMillis, 1_000)) { all() }
        }
        // Copied first: sorting a set that shrinks meanwhile throws.
        entries.filter { true }.sortedBy { it.number }.forEach {
            if (it.state.compareAndSet(State.Waiting, State.Dropped)) dropped(it.what)
            else if (it.job.isActive) warn("${it.what.log} was still running when its page closed")
        }
        scope.cancel()
    }

    /** Says that [what] never ran because its page closed. */
    fun dropped(what: LaneMessage) = warn("${what.log} was dropped: its page closed while it was waiting")
}
