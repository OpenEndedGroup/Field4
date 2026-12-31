package afield.app.server

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EditLanesTest {
    /** A slow first edit must not be overtaken by the ones sent after it, which is how a chat lost its last setting. */
    @Test
    fun `edits to one box apply in the order they arrived`() = runBlocking {
        val lanes = EditLanes()
        val applied = Collections.synchronizedList(mutableListOf<Int>())
        repeat(50) { i ->
            lanes.submit("box") {
                if (i % 10 == 0) delay(5)
                applied += i
            }
        }
        lanes.finish()
        assertEquals((0 until 50).toList(), applied.toList())
    }

    @Test
    fun `a box does not wait for another box`() = runBlocking {
        val lanes = EditLanes()
        val release = CompletableDeferred<Unit>()
        val other = CompletableDeferred<Unit>()
        lanes.submit("slow") { release.await() }
        lanes.submit("other") { other.complete(Unit) }
        withTimeout(5_000) { other.await() }
        release.complete(Unit)
        lanes.finish()
    }

    @Test
    fun `a failed edit does not stop the next one`() = runBlocking {
        val lanes = EditLanes()
        val applied = CompletableDeferred<Unit>()
        lanes.submit("box") { throw kotlinx.coroutines.CancellationException("dropped") }
        lanes.submit("box") { applied.complete(Unit) }
        withTimeout(5_000) { applied.await() }
        lanes.finish()
    }

    /** A page can close at the very moment its last edit completes; finishing then used to throw. */
    @Test
    fun `finishing races the last edit safely`() = runBlocking {
        repeat(20_000) {
            val lanes = EditLanes()
            var applied = false
            lanes.submit("box") { applied = true }
            lanes.finish()
            assertEquals(true, applied)
        }
    }

    /** What [messagePlace] does with an edit, an action and a run, without their handlers. */
    private val action = LanePlace(listOf("document"), after = listOf("box:", "run:"))
    private fun edit(vararg boxes: String) = LanePlace(boxes.map { "box:$it" }, after = listOf("document"))

    @Test
    fun `an action runs after every edit before it and before every edit after it`() = runBlocking {
        val lanes = EditLanes()
        val log = Collections.synchronizedList(mutableListOf<String>())
        lanes.submit(edit("a")) { delay(30); log += "a" }
        lanes.submit(edit("b")) { delay(10); log += "b" }
        lanes.submit(action) { delay(10); log += "action" }
        lanes.submit(edit("c")) { log += "c" }
        lanes.finish()
        // The two boxes finish in either order; the action is between them and the edit sent after it.
        assertEquals(setOf("a", "b"), log.take(2).toSet())
        assertEquals(listOf("action", "c"), log.drop(2))
    }

    @Test
    fun `an edit to several boxes is in order for each of them`() = runBlocking {
        val lanes = EditLanes()
        val log = Collections.synchronizedList(mutableListOf<String>())
        lanes.submit(edit("a")) { delay(20); log += "a" }
        lanes.submit(edit("a", "b")) { log += "ab" }
        lanes.submit(edit("b")) { log += "b" }
        lanes.finish()
        assertEquals(listOf("a", "ab", "b"), log.toList())
    }

    /** An action that asks its page something and waits: the answer, and then the edits, must still get through. */
    @Test
    fun `a handler that hangs delays the rest once and does not stop it`() = runBlocking {
        val said = Collections.synchronizedList(mutableListOf<String>())
        val lanes = EditLanes(patienceMillis = 2_000, warn = { said += it })
        val hang = CompletableDeferred<Unit>()
        lanes.submit(action) { hang.await() }
        val first = CompletableDeferred<Unit>()
        lanes.submit(edit("a")) { first.complete(Unit) }
        withTimeout(20_000) { first.await() }
        assertEquals(1, said.size, said.toString())
        val second = CompletableDeferred<Unit>()
        val started = System.nanoTime()
        lanes.submit(edit("b")) { second.complete(Unit) }
        withTimeout(5_000) { second.await() }
        assertTrue(System.nanoTime() - started < 1_500_000_000, "the second edit waited for the same hanging action again")
        hang.complete(Unit)
        lanes.finish()
    }

    /** A message that is only waiting has not hung: what comes after it waits for it, not just for its patience. */
    @Test
    fun `a reader behind an edit that waits for a hanging action sees the edit`() = runBlocking {
        val lanes = EditLanes(patienceMillis = 200)
        val hang = CompletableDeferred<Unit>()
        var value = 0
        lanes.submit(action) { hang.await() }
        lanes.submit(edit("a")) { delay(50); value = 1 }
        val turn = lanes.turn(LanePlace(emptyList(), after = listOf("box:", "document")))
        withTimeout(20_000) { turn() }
        assertEquals(1, value)
        hang.complete(Unit)
        lanes.finish()
    }

    @Test
    fun `a stop waits for the run before it, but not for long`() = runBlocking {
        val lanes = EditLanes()
        val log = Collections.synchronizedList(mutableListOf<String>())
        fun stop(atMostMillis: Long) = LanePlace(listOf("run:a"), atMostMillis = atMostMillis)
        lanes.submit("run:a") { delay(20); log += "run" }
        // long enough that a busy machine cannot run it out while the 20 ms run is still going
        val waited = CompletableDeferred<Unit>()
        lanes.submit(stop(atMostMillis = 30_000)) { log += "stop"; waited.complete(Unit) }
        withTimeout(20_000) { waited.await() }
        val hang = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        lanes.submit("run:a") { hang.await() }
        lanes.submit(stop(atMostMillis = 100)) { stopped.complete(Unit) }
        withTimeout(20_000) { stopped.await() }
        assertEquals(listOf("run", "stop"), log.toList())
        hang.complete(Unit)
        lanes.finish()
    }

    /** A page closed behind an action that hangs still has its last edit applied. */
    @Test
    fun `finishing applies the edits held up by one that hangs`() = runBlocking {
        val lanes = EditLanes()
        val hang = CompletableDeferred<Unit>()
        val applied = Collections.synchronizedList(mutableListOf<String>())
        lanes.submit(action) { hang.await() }
        lanes.submit(edit("a")) { hang.await() }
        lanes.submit(edit("a")) { applied += "a" }
        lanes.submit(edit("b")) { applied += "b" }
        lanes.finish(timeoutMillis = 100)
        assertEquals(setOf("a", "b"), applied.toSet())
    }

    /** A long request waits for the edits before it, and holds up nothing. */
    @Test
    fun `a turn takes no place`() = runBlocking {
        val lanes = EditLanes()
        val release = CompletableDeferred<Unit>()
        lanes.submit(edit("a")) { release.await() }
        val turn = lanes.turn(LanePlace(emptyList(), after = listOf("box:", "document")))
        val done = launch { turn() }
        val action = CompletableDeferred<Unit>()
        lanes.submit(edit("b")) { action.complete(Unit) }
        withTimeout(5_000) { action.await() }
        assertTrue(done.isActive)
        release.complete(Unit)
        withTimeout(5_000) { done.join() }
        lanes.finish()
    }

    private val launch = LanePlace(listOf("run:a"), launches = true)
    private val stop = LanePlace(listOf("run:a"), atMostMillis = 100, stops = true)
    private fun set(value: String, vararg more: String) =
        LanePlace((listOf(value) + more).map { "box:" + it.substringBefore('/') }.distinct(), values = listOf(value) + more, repeatable = true)

    /** What a lane set told its page and its log. */
    private class Told {
        val said: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val stalls: MutableList<Stall> = Collections.synchronizedList(mutableListOf())
        fun lanes(patienceMillis: Long = 300) = EditLanes(patienceMillis = patienceMillis, warn = { said += it }, stall = { stalls += it })
    }

    /** One action that never returned used to stop every later one until the page was reloaded. */
    @Test
    fun `a hung message is passed by the others in its lane, in their order, and told of once`() = runBlocking {
        val told = Told()
        val lanes = told.lanes()
        val hang = CompletableDeferred<Unit>()
        val log = Collections.synchronizedList(mutableListOf<Int>())
        val done = CompletableDeferred<Unit>()
        lanes.submit(action, LaneMessage("slow", { "Slow" })) { hang.await() }
        repeat(5) { i -> lanes.submit(action, LaneMessage("action $i")) { delay(5L * (5 - i)); log += i; if (i == 4) done.complete(Unit) } }
        withTimeout(10_000) { done.await() }
        assertEquals((0 until 5).toList(), log.toList())
        assertEquals(1, told.said.size, told.said.toString())
        // They stop waiting at the same instant, so any of them may be the one that is named. The order is asserted above.
        assertTrue(Regex("slow has run for \\d+ ms; action \\d and whatever else waited go ahead of it").matches(told.said[0]), told.said[0])
        assertEquals(listOf("Slow" to null), told.stalls.map { it.message.plainly() to it.endedAfter })
        hang.complete(Unit)
        lanes.finish()
        assertTrue(told.said.size == 2 && "slow finished after" in told.said[1], told.said.toString())
        assertEquals(told.stalls[0].id, told.stalls[1].id)
        assertTrue(told.stalls.size == 2 && told.stalls[1].endedAfter!! >= 300)
    }

    @Test
    fun `a slow message that nothing waits for is not a stall`() = runBlocking {
        val told = Told()
        val lanes = told.lanes(patienceMillis = 50)
        lanes.submit(edit("a")) { delay(300) }
        lanes.submit(edit("b")) { }
        lanes.finish()
        assertEquals(emptyList(), told.said.toList())
        assertEquals(0, told.stalls.size)
    }

    /** The old value lands after the newer one, and must not be the one that stays. */
    @Test
    fun `a value set late is replaced by the newest one again`() = runBlocking {
        val told = Told()
        val lanes = told.lanes()
        val values = Collections.synchronizedMap(mutableMapOf<String, Int>())
        val hang = CompletableDeferred<Unit>()
        fun put(turn: LaneTurn, value: Int, vararg names: String) = names.filter { turn.only == null || it in turn.only }.forEach { values[it] = value }
        lanes.submit(set("a/x")) { hang.await(); put(it, 1, "a/x") }
        lanes.submit(set("a/x", "b/x")) { put(it, 2, "a/x", "b/x") }
        val last = CompletableDeferred<Unit>()
        lanes.submit(set("b/x")) { put(it, 3, "b/x"); last.complete(Unit) }
        withTimeout(10_000) { last.await() }
        assertEquals(mapOf("a/x" to 2, "b/x" to 3), values.toMap())
        hang.complete(Unit)
        delay(200)
        lanes.finish()
        // The second message is set again for `a` alone: `b` has had a newer value since.
        assertEquals(mapOf("a/x" to 2, "b/x" to 3), values.toMap())
        assertTrue(told.said.any { "setting a/x to the newer value again" in it }, told.said.toString())
    }

    /** As many blocked handlers as there are cores used to be enough to stop every message of every page. */
    @Test
    fun `many handlers blocked at once leave threads for the rest`() {
        val count = Runtime.getRuntime().availableProcessors() * 2 + 8
        val told = Told()
        val lanes = told.lanes()
        val release = java.util.concurrent.CountDownLatch(1)
        val blocked = java.util.concurrent.CountDownLatch(count + 16)
        runBlocking {
            try {
                repeat(count) { i -> lanes.submit(edit("$i")) { blocked.countDown(); release.await() } }
                // Requests that block have threads of their own.
                repeat(16) { dispatchInOrder(lanes, null, LaneMessage("request")) { blocked.countDown(); release.await() } }
                assertTrue(blocked.await(20, java.util.concurrent.TimeUnit.SECONDS), "only ${count + 16 - blocked.count} of ${count + 16} handlers got a thread")
                val connected = CompletableDeferred<Unit>()
                val interrupted = CompletableDeferred<Unit>()
                val elsewhere = CompletableDeferred<Unit>()
                dispatchInOrder(lanes, null, LaneMessage("interrupt")) { interrupted.complete(Unit) }
                lanes.submit(action) { connected.complete(Unit) }
                launch(kotlinx.coroutines.Dispatchers.Default) { elsewhere.complete(Unit) } // what sends the page its messages
                withTimeout(5_000) { interrupted.await(); elsewhere.await() }
                withTimeout(20_000) { connected.await() }
            } finally {
                release.countDown()
            }
            lanes.finish()
        }
        assertEquals(count, told.stalls.count { it.endedAfter == null })
        assertEquals(count, told.stalls.count { it.endedAfter != null })
    }

    @Test
    fun `a launch still waiting when its stop arrives learns of it, and a later launch does not`() = runBlocking {
        val lanes = EditLanes()
        val log = Collections.synchronizedList(mutableListOf<String>())
        lanes.submit(edit("other")) { delay(600) }
        lanes.submit(launch.copy(after = listOf("box:"))) { log += "first ${it.stopped}" }
        lanes.submit(stop) { log += "stop" }
        lanes.submit(launch.copy(after = listOf("box:"))) { log += "second ${it.stopped}" }
        lanes.finish()
        assertEquals(listOf("stop", "first [run:a]", "second []"), log.toList())
    }

    /** A launch may take longer than the stop waits to register what there is to stop. */
    @Test
    fun `a stop that overtakes a launch in the middle of its handler stops again after it`() = runBlocking {
        val lanes = EditLanes()
        val log = Collections.synchronizedList(mutableListOf<String>())
        val begun = CompletableDeferred<Unit>()
        lanes.submit(launch) { begun.complete(Unit); delay(600); log += "launched" }
        begun.await()
        lanes.submit(stop) { log += "stop" }
        lanes.finish()
        assertEquals(listOf("stop", "launched", "stop"), log.toList())
    }

    @Test
    fun `finishing reports what it drops, and what it leaves running`() = runBlocking {
        val said = Collections.synchronizedList(mutableListOf<String>())
        // One thread, and the first message has it: the second cannot run even when it stops waiting.
        val thread = java.util.concurrent.Executors.newSingleThreadExecutor()
        val lanes = EditLanes(thread.asCoroutineDispatcher(), warn = { said += it })
        val hang = java.util.concurrent.CountDownLatch(1)
        var dropped = true
        lanes.submit(edit("a"), LaneMessage("first")) { hang.await() }
        delay(50)
        lanes.submit(edit("a"), LaneMessage("second")) { dropped = false }
        lanes.finish(timeoutMillis = 100)
        assertEquals(
            setOf("first was still running when its page closed", "second was dropped: its page closed while it was waiting"),
            said.toSet(),
        )
        hang.countDown()
        delay(50)
        assertTrue(dropped)
        thread.shutdown()
    }

    @Test
    fun `nothing is reported when everything finishes`() = runBlocking {
        val said = Collections.synchronizedList(mutableListOf<String>())
        val lanes = EditLanes(warn = { said += it })
        repeat(20) { lanes.submit(if (it % 3 == 0) action else edit("a")) { delay(2) } }
        lanes.finish()
        assertEquals(emptyList(), said.toList())
    }
}
