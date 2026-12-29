package afield.runtime.execution

/**
 * Which boxes are executing their body right now, as distinct from a frame loop or callback the body
 * started: [BoxBodyRun] counts each box's nested body runs, and a source-backed block reads it to
 * refuse re-entering its own box.
 */


import afield.document.graph.Box

/**
 * Which boxes' bodies are executing right now: set by execution around a box's run or launch, and not by
 * its frame loop or callbacks, which run after the body has returned.
 *
 * This is what lets a saved `sourceBlock` refuse to hydrate on its own box's engine while that box's body
 * is still running. Evaluating there would run the body again (see `SourceBackedBlockSelfBoxReentry`).
 */
object BoxBodyRun {
    private val running = java.util.concurrent.ConcurrentHashMap<Box, Int>()

    /** Run [block] as the body of [box]. */
    inline fun <T> during(box: Box, block: () -> T): T {
        enter(box)
        try { return block() } finally { exit(box) }
    }

    @PublishedApi internal fun enter(box: Box) { running.merge(box, 1, Int::plus) }
    @PublishedApi internal fun exit(box: Box) { running.computeIfPresent(box) { _, n -> (n - 1).takeIf { it > 0 } } }

    /** Whether [box] is running its body (rather than a frame loop or a callback). */
    fun isRunning(box: Box): Boolean = running.containsKey(box)
}
