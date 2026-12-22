package afield.app.server

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
