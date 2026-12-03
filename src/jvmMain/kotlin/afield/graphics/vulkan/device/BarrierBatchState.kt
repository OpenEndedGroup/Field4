package afield.graphics.vulkan.device

/**
 * Which command buffer, on this thread, has an image barrier batch open or carried, and what must
 * happen before anything else is recorded into it.
 *
 * Two states protect the ordering a batch could break:
 *
 * - **scoped**: a batch is open around code that records transitions and nothing else. A command
 *   recorded into that buffer while it is open would run before the barriers it was written after,
 *   so [beforeCommand] throws.
 * - **carried**: a pass's post-render transitions are held so that the next pass's pre-render
 *   transitions can join them in one call. Any other command recorded into that buffer first
 *   flushes them, through the flush function registered with [carry].
 *
 * Every routed barrier ([BarrierRecorder.pipelineBarrier2]) and work marker
 * ([BarrierRecorder.work]) calls [beforeCommand], as does [CommandBuffer.endRecording]. A raw
 * `vkCmd…` call that reports neither cannot be seen. That is why carrying is off unless
 * [BarrierRecorder.carryPostRenderBarriers] turns it on.
 */
object BarrierBatchState {
    private class State(var scoped: Long = 0L, var carried: Long = 0L, var flushCarried: (() -> Unit)? = null)

    private val state = ThreadLocal.withInitial { State() }

    /** Mark a scoped batch open on command buffer [cmd]. */
    fun open(cmd: Long) {
        state.get().scoped = cmd
    }

    /** Mark the scoped batch on [cmd] closed. */
    fun close(cmd: Long) {
        val s = state.get()
        if (s.scoped == cmd) s.scoped = 0L
    }

    /** Hold a batch on [cmd]; [flush] issues it, and is called at most once. */
    fun carry(cmd: Long, flush: () -> Unit) {
        flushCarried()
        val s = state.get()
        s.carried = cmd
        s.flushCarried = flush
    }

    /** Take the carried batch on [cmd] back without flushing it, for a batch that joins it. True if there was one. */
    fun takeCarried(cmd: Long): Boolean {
        val s = state.get()
        if (s.carried != cmd || s.flushCarried == null) return false
        s.carried = 0L
        s.flushCarried = null
        return true
    }

    /** Flush whatever batch is carried on this thread. */
    fun flushCarried() {
        val s = state.get()
        val f = s.flushCarried ?: return
        s.carried = 0L
        s.flushCarried = null
        f()
    }

    /**
     * Call before recording a command into [cmd]. It flushes a carried batch on [cmd] and throws
     * when a scoped batch is open on it.
     */
    fun beforeCommand(cmd: Long, what: String) {
        val s = state.get()
        check(s.scoped != cmd) { "$what recorded into a command buffer with an open image barrier batch; it would run before the barriers written ahead of it" }
        if (s.carried == cmd) flushCarried()
    }

    /** True if a batch is carried on [cmd]. */
    fun isCarried(cmd: Long): Boolean = state.get().carried == cmd && state.get().flushCarried != null
}
