package afield.graphics.vulkan.util

import java.lang.ref.PhantomReference
import java.lang.ref.ReferenceQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Releases Vulkan handles when the Kotlin object that owned them is garbage collected.
 *
 * A resource calls [AutoDisposer.register] with a cleanup lambda and keeps the returned
 * [AutoDisposer.Token]. When the object has been collected, the renderer's frame loop calls
 * [AutoDisposer.drain] and queues the cleanup on its retirement queue. Explicit cleanup calls
 * [AutoDisposer.Token.disable] first, so a resource is released at most once whichever path gets
 * there first. Tests are in `AutoDisposerTest`.
 */

/**
 * GC-driven disposal, with optional device ownership for deterministic shutdown.
 * Cleanup actions must capture handles, not the registered object itself.
 *
 * A renderer drains only its own device's collected objects onto its retirement queue.
 * At shutdown it also releases still-reachable resources, after waiting for the device.
 * Explicit cleanup and an already-enqueued GC action share one token and cannot both win.
 */
object AutoDisposer {
    class Token internal constructor(
        internal val ref: PhantomReference<Any>,
        internal val name: String,
        internal val site: StackTraceElement?,
        internal val owner: Any?,
        internal val order: Long,
    ) {
        private var cleanup: (() -> Unit)? = null

        /** True once this has been released, or is waiting in a retirement queue to be: from then on no new frame may use it. */
        @Volatile
        var released = false
            internal set

        @Synchronized
        fun updateCleanup(c: () -> Unit) {
            cleanup = c
            released = false
            entries[ref] = this
        }

        /** Claim ownership for explicit cleanup; false means another path already released it. */
        fun disable(): Boolean = takeCleanup() != null

        @Synchronized
        private fun takeCleanup(): (() -> Unit)? {
            val action = cleanup
            cleanup = null
            released = true
            entries.remove(ref, this)
            ready.remove(ref, this)
            return action
        }

        internal fun runCleanup() {
            val action = takeCleanup() ?: return
            action()
        }
    }

    private val queue = ReferenceQueue<Any>()
    private val entries = ConcurrentHashMap<PhantomReference<Any>, Token>()
    private val ready = ConcurrentHashMap<PhantomReference<Any>, Token>()
    private val nextOrder = AtomicLong()

    /** Track [target]; [cleanup] runs once after it is collected, or when [owner] shuts down. */
    fun register(
        target: Any,
        name: String = target.javaClass.simpleName.ifEmpty { "unnamed" },
        owner: Any? = null,
        cleanup: () -> Unit,
    ): Token {
        val trace = Exception().stackTrace
        val site = trace.getOrNull(2) ?: trace.getOrNull(1)
        val ref = PhantomReference(target, queue)
        return Token(ref, name, site, owner, nextOrder.incrementAndGet()).also {
            it.updateCleanup(cleanup)
            collectors.get()?.forEach { c -> c.add(it) }
        }
    }

    private val collectors = ThreadLocal<ArrayList<Collection>?>()

    /**
     * The tokens registered on this thread between [beginCollecting] and [Collection.finish]: what a
     * constructor allocated, so that something other than the garbage collector can release it.
     * Collections nest; an inner one's tokens are also an outer one's.
     */
    class Collection internal constructor() {
        private val tokens = ArrayList<Token>()
        internal fun add(token: Token) { synchronized(tokens) { tokens.add(token) } }

        /** Stop collecting and return what was registered, oldest first. Idempotent. */
        fun finish(): List<Token> {
            collectors.get()?.let { stack ->
                stack.remove(this)
                if (stack.isEmpty()) collectors.remove()
            }
            return synchronized(tokens) { tokens.toList() }
        }
    }

    /** Start collecting the tokens this thread registers; call [Collection.finish] (in a `finally`) to stop. */
    fun beginCollecting(): Collection {
        val stack = collectors.get() ?: ArrayList<Collection>().also { collectors.set(it) }
        return Collection().also { stack.add(it) }
    }

    /**
     * Run [block] with this thread's collections set aside, so nothing it registers joins them.
     *
     * For something that allocates while a simulation is being built but outlives it: a box's field
     * probe is made once and serves every later run. Claimed by the first simulation, its buffer was
     * released when the box ran again, and the probe's next write crashed the JVM.
     */
    fun <T> uncollected(block: () -> T): T {
        val stack = collectors.get() ?: return block()
        collectors.remove()
        try {
            return block()
        } finally {
            collectors.set(stack)
        }
    }

    /**
     * Release [tokens] now rather than at collection, newest first, through [enqueue] (a renderer's
     * retirement queue, so frames still in flight keep their handles). A token whose resource was
     * already released, explicitly or by the collector, does nothing. Returns how many were still live.
     */
    fun release(tokens: List<Token>, enqueue: (Runnable) -> Unit): Int {
        var live = 0
        tokens.sortedByDescending { it.order }.forEach { token ->
            if (entries[token.ref] === token) {
                live++
                token.released = true
                enqueue(Runnable { token.runCleanup() })
            }
        }
        return live
    }

    /** The name a token was registered under (`"VulkanBuffer(size=…)"`, `"Image(…)"`, …). */
    fun nameOf(token: Token): String = token.name

    /** Poll collected objects, keeping other owners' releases for their own render thread. */
    fun drain(owner: Any? = null, enqueue: (Runnable) -> Unit) {
        while (true) {
            val ref = queue.poll() ?: break
            entries[ref]?.let { ready[it.ref] = it }
        }
        if (ready.isEmpty()) return
        ready.values.filter { it.owner === owner }.sortedByDescending { it.order }.forEach { token ->
            if (ready.remove(token.ref, token)) enqueue(Runnable { token.runCleanup() })
        }
    }

    /** Release remaining resources, including those already awaiting deferred GC cleanup. */
    internal fun releaseOwner(owner: Any, enqueue: (Runnable) -> Unit) {
        // Reverse construction order puts views after their use and before their images.
        entries.values.filter { it.owner === owner }.sortedByDescending { it.order }.forEach { token ->
            enqueue(Runnable { token.runCleanup() })
        }
    }

    internal fun ownedCount(owner: Any): Int = entries.values.count { it.owner === owner }

    /** [ownedCount] split by kind: each token's name up to its first `(`, so `"Image"`, `"ModulePipeline"`, … */
    internal fun ownedKinds(owner: Any): Map<String, Int> =
        entries.values.filter { it.owner === owner }.groupingBy { it.name.substringBefore('(') }.eachCount().toSortedMap()
}
