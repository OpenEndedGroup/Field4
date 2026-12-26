package afield.ai.tools

import afield.runtime.lifecycle.Runloop
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.coroutineContext

/**
 * The check that turns a deadlocking `aiTool` call into an error message.
 *
 * A tool body runs on the Runloop's main thread, so a caller that is already blocking that thread inside
 * `runBlocking` can never let the body run: the call would wait for a thread that is waiting for it.
 * Giving the `runBlocking` a `Dispatchers.IO` context moves the body but not the blocked caller, so that
 * case is checked as well, by looking for `runBlocking` on the owning thread's stack. Both messages name
 * the two ways of calling a tool that do work: directly from AI4, or inside `start { ... }` in box code.
 */

/** Fail before dispatch when a synchronous caller is preventing the owner from running. */
internal suspend fun checkToolRunloopDispatch() {
    check(!Runloop.isMainThread || coroutineContext[ContinuationInterceptor] === Runloop.runLoop.main) {
        "Calling an aiTool from runBlocking on Field's UI thread would deadlock. " +
            "Call the registered tool directly from AI4, or invoke it inside start { ... } in box code."
    }
    // Choosing Dispatchers.IO for runBlocking moves its body, not the blocked caller.
    // The owner is already inside runBlocking before that body's first dispatch.
    val owner = Runloop.mainThread
    if (owner == null || owner === Thread.currentThread()) return
    check(!ownerStaysBlocked { owner.stackTrace }) {
        "Calling an aiTool while Field's UI thread is in runBlocking would deadlock, even with Dispatchers.IO. " +
            "Call the registered tool directly from AI4, or invoke it inside start { ... } in box code."
    }
}

/**
 * Whether every one of a few [look]s at the owner's stack finds it inside a `runBlocking` that waits on us.
 *
 * A blocked caller stays blocked; a `runBlocking` that returns by itself does not, so one look that finds
 * the owner free is enough to dispatch.
 */
internal suspend fun ownerStaysBlocked(look: () -> Array<StackTraceElement>): Boolean {
    repeat(OWNER_SAMPLES) { i ->
        if (i > 0) kotlinx.coroutines.delay(OWNER_SAMPLE_GAP_MS)
        if (!stackBlocksOwner(look())) return false
    }
    return true
}

private const val OWNER_SAMPLES = 4
private const val OWNER_SAMPLE_GAP_MS = 15L

/**
 * Whether a main-thread [stack] is inside a `runBlocking` that could be waiting on a tool call.
 *
 * Not every `runBlocking` there is one. The renderer records each frame's command buffers on worker
 * threads inside a short `runBlocking` (`withWorkerParallelism`), many times a second, so a single
 * look at a rendering Field finds the main thread there about half the time. Before this was
 * excluded, every box tool in a document with a live renderer refused at random (seen 2026-12-16 on
 * `RecallLook`).
 */
internal fun stackBlocksOwner(stack: Array<StackTraceElement>): Boolean {
    val at = stack.indexOfFirst { it.className.startsWith("kotlinx.coroutines.BuildersKt") && it.methodName.startsWith("runBlocking") }
    if (at < 0) return false
    val caller = stack.asList().subList(at + 1, stack.size).firstOrNull { !it.className.startsWith("kotlinx.coroutines.") }
    return caller == null || !caller.className.startsWith("afield.graphics.vulkan.")
}
