package afield.app.server

import kotlinx.coroutines.CompletableDeferred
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
        val overtaken = Collections.synchronizedList(mutableListOf<String>())
        val lanes = EditLanes(patienceMillis = 2_000, onOvertake = { overtaken += it })
        val hang = CompletableDeferred<Unit>()
        lanes.submit(action) { hang.await() }
        val first = CompletableDeferred<Unit>()
        lanes.submit(edit("a")) { first.complete(Unit) }
        withTimeout(20_000) { first.await() }
        assertEquals(listOf("document"), overtaken.toList())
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
        val stop = LanePlace(listOf("run:a"), atMostMillis = 100)
        lanes.submit("run:a") { delay(20); log += "run" }
        lanes.submit(stop) { log += "stop" }
        val hang = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        lanes.submit("run:a") { hang.await() }
        lanes.submit(stop) { stopped.complete(Unit) }
        withTimeout(5_000) { stopped.await() }
        assertEquals(listOf("run", "stop"), log.toList())
        hang.complete(Unit)
        lanes.finish()
    }

    /** A page closed behind an action that hangs still has its last edit applied. */
    @Test
    fun `finishing applies an edit held up by another lane`() = runBlocking {
        val lanes = EditLanes()
        val hang = CompletableDeferred<Unit>()
        var applied = false
        lanes.submit(action) { hang.await() }
        lanes.submit(edit("a")) { applied = true }
        lanes.finish(timeoutMillis = 100)
        assertTrue(applied)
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
}
