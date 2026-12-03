package afield.graphics.vulkan.device

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.test.*

/**
 * The ordering a Renderer's teardown relies on when another thread is building on its device: an
 * in-flight build finishes before [DeviceLifetime.close] returns, later ones are refused, and
 * built-but-unclaimed objects go to exactly one of the claimant and the teardown.
 */
class DeviceLifetimeTest {
    /** Open runs the block; after close, whileOpen throws by name and ifOpen skips. */
    @Test
    fun refusesAfterClose() {
        val lifetime = DeviceLifetime("test device")
        assertEquals(3, lifetime.whileOpen("sum") { 1 + 2 })
        assertTrue(lifetime.ifOpen { })
        assertEquals(emptyList(), lifetime.close())
        assertFalse(lifetime.isOpen)
        val refused = assertFailsWith<DeviceClosedException> { lifetime.whileOpen("shader module") { 0 } }
        assertContains(refused.message.orEmpty(), "shader module refused")
        var ran = false
        assertFalse(lifetime.ifOpen { ran = true })
        assertFalse(ran)
    }

    /** close waits for a build already inside whileOpen on another thread, then returns. */
    @Test
    fun closeWaitsForTheBuildInFlight() {
        val lifetime = DeviceLifetime()
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        val events = java.util.Collections.synchronizedList(mutableListOf<String>())
        val builder = thread(name = "afield-misc-test") {
            lifetime.whileOpen("build") {
                inside.countDown()
                release.await(10, TimeUnit.SECONDS)
                events += "build finished"
            }
        }
        assertTrue(inside.await(10, TimeUnit.SECONDS))
        val closer = thread(name = "teardown-test") {
            lifetime.close()
            events += "closed"
        }
        // The builder holds the device open; close must still be waiting.
        closer.join(200)
        assertTrue(closer.isAlive, "close returned while a build was still using the device")
        assertTrue(events.isEmpty())
        release.countDown()
        closer.join(10_000)
        builder.join(10_000)
        assertEquals(listOf("build finished", "closed"), events)
    }

    /** A build that starts while close is waiting is refused rather than let through. */
    @Test
    fun buildQueuedBehindCloseIsRefused() {
        val lifetime = DeviceLifetime()
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        val first = thread {
            lifetime.whileOpen("first") {
                inside.countDown()
                release.await(10, TimeUnit.SECONDS)
            }
        }
        assertTrue(inside.await(10, TimeUnit.SECONDS))
        val closer = thread { lifetime.close() }
        // Wait until the closer is queued on the lock, then try a second build.
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (closer.state != Thread.State.WAITING && System.nanoTime() < deadline) Thread.onSpinWait()
        val second = AtomicReference<Throwable?>()
        val late = thread { second.set(runCatching { lifetime.whileOpen("second") { } }.exceptionOrNull()) }
        release.countDown()
        listOf(first, closer, late).forEach { it.join(10_000) }
        assertIs<DeviceClosedException>(second.get())
    }

    /** Objects held and claimed belong to the claimant; unclaimed ones come back from close, once. */
    @Test
    fun heldObjectsGoToExactlyOneOwner() {
        val lifetime = DeviceLifetime()
        val destroyed = mutableListOf<String>()
        val installed = lifetime.hold { destroyed += "installed" }
        val orphan = lifetime.hold { destroyed += "orphan" }
        assertTrue(lifetime.whileOpen("install") { installed.claim() })
        assertFalse(installed.claim(), "a second claim must fail")

        val orphans = lifetime.close()
        assertEquals(1, orphans.size)
        orphans.forEach { it() }
        assertEquals(listOf("orphan"), destroyed)
        assertFalse(orphan.claim(), "teardown took it; a late claim must fail")
        assertEquals(emptyList(), lifetime.close(), "a second close returns nothing")
    }

    /** Closing from inside whileOpen on the same thread would wait for itself; it throws instead. */
    @Test
    fun closeInsideWhileOpenThrows() {
        val lifetime = DeviceLifetime()
        assertFailsWith<IllegalStateException> {
            lifetime.whileOpen("outer") { lifetime.close() }
        }
        assertTrue(lifetime.isOpen)
    }
}
