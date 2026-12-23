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
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Where one message stands in the order of its socket: the lanes it takes a place in, and the lanes it
 * waits for without taking one. A lane is a name such as `box:<uid>` (see [messagePlace]).
 *
 * A message in a lane runs after every earlier one in it, however long that takes, because the later value
 * has to win. It gives up on a message in one of the lanes in [after] once that one has been running for
 * [EditLanes]' patience, so a handler that hangs delays the rest of the socket and cannot stop it.
 *
 * @param lanes the lanes this message takes a place in; empty for one that nothing waits for
 * @param after lane names, or prefixes ending in `:` for every lane of a kind, waited for as well
 * @param atMostMillis the longest this message waits in all, for its own lanes too; null for no such limit
 */
internal data class LanePlace(
    val lanes: List<String>,
    val after: List<String> = emptyList(),
    val atMostMillis: Long? = null,
)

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
 * @param patienceMillis how long a message may run before one that is not in its lane goes ahead of it
 * @param onOvertake told, once per message, the lane of one that ran longer than that
 */
internal class EditLanes(
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val patienceMillis: Long = 10_000,
    private val onOvertake: (lane: String) -> Unit = {},
) {
    private class Entry(val lane: String) {
        lateinit var job: Job
        /** Completes with the time ([System.nanoTime]) this message stopped waiting and its handler began. */
        val begun = CompletableDeferred<Long>()
        val overtaken = AtomicBoolean(false)
    }

    // Not a child of the socket's scope: an edit already received still applies when its page goes away.
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val tails = ConcurrentHashMap<String, Entry>()
    private val closing = CompletableDeferred<Unit>()

    /** Runs [edit] after every edit already submitted for the lane [lane]. */
    fun submit(lane: String, edit: suspend CoroutineScope.() -> Unit) = submit(LanePlace(listOf(lane)), edit)

    /** Runs [edit] at [place]. Call it from the one coroutine reading the socket. */
    fun submit(place: LanePlace, edit: suspend CoroutineScope.() -> Unit) {
        val turn = turn(place)
        val entry = Entry(place.lanes.firstOrNull().orEmpty())
        entry.job = scope.launch {
            turn()
            entry.begun.complete(System.nanoTime())
            edit()
        }
        place.lanes.forEach { tails[it] = entry }
        entry.job.invokeOnCompletion { place.lanes.forEach { tails.remove(it, entry) } }
    }

    /**
     * What a message at [place] has to wait for now, as a function that waits for it. For a message that takes
     * no place in a lane: it can run for minutes anywhere, and nothing sent after it waits.
     */
    fun turn(place: LanePlace): suspend () -> Unit {
        val own = place.lanes.mapNotNull { tails[it] }.distinct()
        val others = place.after.flatMap { name ->
            if (name.endsWith(':')) tails.entries.filter { it.key.startsWith(name) }.map { it.value } else listOfNotNull(tails[name])
        }.distinct() - own.toSet()
        val wait: suspend () -> Unit = {
            own.forEach { it.job.join() }
            others.forEach { waitFor(it) }
        }
        return if (place.atMostMillis == null) wait else ({ withTimeoutOrNull(place.atMostMillis) { wait() } })
    }

    /** Waits until [entry] ends, has run for the patience, or the socket closes. One that is still waiting itself has not run. */
    private suspend fun waitFor(entry: Entry) {
        val began = select<Long?> {
            entry.job.onJoin { null }
            closing.onAwait { null }
            entry.begun.onAwait { it }
        } ?: return
        val left = patienceMillis - (System.nanoTime() - began) / 1_000_000
        val inTime = withTimeoutOrNull(left) {
            select {
                entry.job.onJoin {}
                closing.onAwait {}
            }
        }
        if (inTime == null && entry.job.isActive && entry.overtaken.compareAndSet(false, true)) onOvertake(entry.lane)
    }

    /**
     * Waits up to [timeoutMillis] for the messages already submitted. Then the ones held up by another lane stop
     * waiting and get a last second, so an edit sent behind an action that hangs is still applied; what is left
     * is dropped.
     */
    suspend fun finish(timeoutMillis: Long = 5_000) = withContext(NonCancellable) {
        // Not `tails.values.toList()`: with one entry that throws if the edit finishes in the middle of it.
        suspend fun all() = scope.coroutineContext.job.children.forEach { it.join() }
        if (withTimeoutOrNull(timeoutMillis) { all() } == null) {
            closing.complete(Unit)
            withTimeoutOrNull(minOf(timeoutMillis, 1_000)) { all() }
        }
        scope.cancel()
    }
}
