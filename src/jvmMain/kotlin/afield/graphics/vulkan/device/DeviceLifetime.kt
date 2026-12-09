package afield.graphics.vulkan.device

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantReadWriteLock

/**
 * Thrown by [DeviceLifetime.whileOpen] once the device's Renderer has begun tearing down, instead of
 * handing a `VkDevice` that is about to be destroyed (or already has been) to the driver.
 */
class DeviceClosedException(message: String) : IllegalStateException(message)

/**
 * Lets threads other than the one tearing a Renderer down create objects on its device without
 * racing `vkDestroyDevice`.
 *
 * A thread that creates device objects off the main runloop (a shader or pipeline rebuild on
 * `Runloop.miscPool`, say) does it inside [whileOpen]. [close], which `Renderer.cleanup()` calls
 * before it touches anything, waits for every such block in flight to finish and refuses the ones
 * that come after with [DeviceClosedException]. Without it a rebuild that began before teardown
 * called `vkCreateShaderModule` on a freed device, and the validation layer aborted the JVM
 * (`vvl::GetDeviceFromKey`, crash report `java-2026-12-01-041605.ips`).
 *
 * Objects a block builds and hands to another thread to install or discard later are registered
 * with [hold]. If teardown starts before that other thread claims them, [close] returns their
 * destroy actions and teardown runs them while the device still exists, so they are neither leaked
 * nor destroyed twice.
 *
 * [close] takes a write lock, so it must not be called from inside [whileOpen] on the same thread;
 * it throws rather than deadlock.
 */
class DeviceLifetime(private val label: String = "device") {
    private val lock = ReentrantReadWriteLock()
    private val held = ConcurrentHashMap.newKeySet<Held>()

    @Volatile
    var isOpen: Boolean = true
        private set

    /**
     * Run [block] with the device guaranteed to outlive it; throws [DeviceClosedException] once
     * [close] has begun. Re-entrant.
     */
    fun <T> whileOpen(what: String, block: () -> T): T {
        lock.readLock().lock()
        try {
            if (!isOpen) {
                throw DeviceClosedException("$what refused: the Renderer that owns this $label has begun disposing")
            }
            return block()
        } finally {
            lock.readLock().unlock()
        }
    }

    /** Run [block] if the device is still open; false, without running it, once [close] has begun. */
    fun ifOpen(block: () -> Unit): Boolean {
        lock.readLock().lock()
        try {
            if (!isOpen) return false
            block()
            return true
        } finally {
            lock.readLock().unlock()
        }
    }

    /**
     * Register objects that were built but not yet installed or discarded. Whoever installs or
     * discards them calls [Held.claim] first, inside [whileOpen] or [ifOpen]; if teardown got there
     * first, [destroy] has already run (or is about to, on the teardown thread) and the claim fails.
     */
    fun hold(destroy: () -> Unit): Held = Held(destroy).also { held += it }

    /**
     * Refuse every later [whileOpen], wait for the ones in flight, and return the destroy actions of
     * everything [hold] registered and nobody claimed. The caller runs them once the device is idle
     * and before it destroys the device. A second call returns nothing.
     */
    fun close(): List<() -> Unit> {
        check(lock.readHoldCount == 0) {
            "$label closed from inside whileOpen on the same thread; that would wait for itself"
        }
        lock.writeLock().lock()
        try {
            isOpen = false
            val orphans = held.filter { it.takeOver() }.map { it.destroy }
            held.clear()
            return orphans
        } finally {
            lock.writeLock().unlock()
        }
    }

    /** One registration from [hold]. Exactly one of [claim] and [close] gets it. */
    inner class Held internal constructor(internal val destroy: () -> Unit) {
        private val owner = java.util.concurrent.atomic.AtomicBoolean(false)

        /** True when the caller now owns the objects; false when teardown took them. */
        fun claim(): Boolean = takeOver().also { if (it) held -= this }

        internal fun takeOver(): Boolean = owner.compareAndSet(false, true)
    }
}
