package afield.graphics.vulkan.device

/**
 * An opt-in recorder of the pipeline barriers Field issues, and the work between them, for finding
 * out what a render graph would have generated instead.
 *
 * The method follows Patrick Ahrens' "Practical, efficient render graphs" (Timberdoodle / Daxa,
 * https://ipotrick.github.io/site/blogs/practical-efficient-rendergraphs/): keep a per-resource
 * access timeline, then derive barriers from it. Field has no render graph; its barriers are
 * written by hand at each call site. So the recorder logs what those sites actually issue, one frame
 * at a time, and [BarrierRecorder.analyze] says how many of those `vkCmdPipelineBarrier2` calls a
 * graph-generated schedule would need, with barrier evidence alone:
 *
 * - consecutive barrier calls with no recorded work between them collapse into one call (batching);
 * - an entry identical to an earlier one in the same batch, with no layout change, is dropped;
 * - entries whose stage or access masks are the catch-alls (`ALL_COMMANDS`, `MEMORY_READ/WRITE`)
 *   are counted as broad.
 *
 * "Work" is whatever a call site reports through [BarrierRecorder.work]: dispatches, rendering
 * instances, copies. Without per-dispatch read/write sets the derived count is an upper bound on
 * the true minimum, never a lower one.
 *
 * Nothing is recorded, and nothing is allocated, unless [BarrierRecorder.capture] has armed it.
 */

import org.lwjgl.vulkan.VK13.*
import org.lwjgl.vulkan.VkCommandBuffer
import org.lwjgl.vulkan.VkDependencyInfo

object BarrierRecorder {
    /** One barrier entry, or one work marker (`kind == "work"`), in recording order. */
    data class Entry(
        val frame: Int,
        val cmd: Long,
        val call: Int,
        val site: String,
        val kind: String,
        val resource: Long = 0L,
        val srcStage: Long = 0L,
        val srcAccess: Long = 0L,
        val dstStage: Long = 0L,
        val dstAccess: Long = 0L,
        val oldLayout: Int = 0,
        val newLayout: Int = 0,
    ) {
        /** True when a stage or access mask is a catch-all a render graph would not generate. */
        val broad: Boolean
            get() = kind != "work" && (
                (srcStage or dstStage) and VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT != 0L ||
                    (srcAccess or dstAccess) and (VK_ACCESS_2_MEMORY_READ_BIT or VK_ACCESS_2_MEMORY_WRITE_BIT) != 0L
                )

        /** The fields that make two entries the same dependency, apart from where they were recorded. */
        val signature: List<Long>
            get() = listOf(resource, srcStage, srcAccess, dstStage, dstAccess, oldLayout.toLong(), newLayout.toLong())
    }

    /** Issued vs derived counts for one captured frame. */
    data class Report(
        val frames: Int,
        val issuedCalls: Int,
        val issuedEntries: Int,
        val derivedCalls: Int,
        val derivedEntries: Int,
        val broadEntries: Int,
        val workMarkers: Int,
        val bySite: Map<String, Int>,
        val broadBySite: Map<String, Int>,
    ) {
        fun summary(): String =
            "frames=$frames issuedCalls=$issuedCalls derivedCalls=$derivedCalls " +
                "issuedEntries=$issuedEntries derivedEntries=$derivedEntries broad=$broadEntries work=$workMarkers"
    }

    /**
     * Whether [afield.graphics.vulkan.targets.RenderToTexture] gathers each pass's attachment
     * transitions into one barrier call. On by default; turn it off to measure the difference.
     */
    @Volatile
    var batchImageBarriers = true

    /**
     * Whether RenderToTexture holds a pass's post-render transitions so that the next pass's
     * pre-render transitions join them in one call. On by default. Only a pass rendered from a
     * granting loop carries (`renderTargetsCarrying`: a target's `before` list, a RenderTarget's
     * pre-targets and chained targets), and that loop issues the held batch before any target that
     * is not a RenderToTexture, so a raw `vkCmd…` from ray tracing, video, ImGui or a simulation
     * cannot run ahead of it. Turn it off to measure the difference. See [BarrierBatchState].
     */
    @Volatile
    var carryPostRenderBarriers = true

    /**
     * Times an image barrier batch was asked to transition a subresource it already held a
     * transition for, and issued the earlier ones first so the two stay ordered. Each split costs
     * one extra barrier call; a rising count says a batch is drawn too wide.
     */
    @Volatile
    var splitBatches = 0L
        private set

    /** The site of the most recent split, or null. */
    @Volatile
    var lastSplitSite: String? = null
        private set

    internal fun noteSplitBatch(site: String) {
        splitBatches++
        lastSplitSite = site
    }

    /** Graphics frames submitted since start, recorder armed or not; for frame-time measurement. */
    @Volatile
    var submitted = 0L
        private set

    /** `System.nanoTime()` of the latest graphics submit. */
    @Volatile
    var lastSubmitNanos = 0L
        private set

    private var startNanos = 0L
    private var startSubmitted = 0L

    /** Mean wall milliseconds per graphics submit since the last [capture], or NaN before two submits. */
    fun msPerFrameSinceCapture(): Double {
        val n = submitted - startSubmitted
        return if (n <= 0) Double.NaN else (lastSubmitNanos - startNanos) / 1e6 / n
    }

    /** Graphics submits since the last [capture]. */
    val framesSinceCapture: Long get() = submitted - startSubmitted

    @Volatile
    private var framesLeft = 0
    private var frame = 0
    private var call = 0
    private val entries = ArrayList<Entry>()
    private val lock = Any()

    /** True while a capture is running; call sites test it before decoding anything. */
    val armed: Boolean get() = framesLeft > 0

    /** Record the next [frames] graphics submits, discarding any earlier capture. */
    fun capture(frames: Int = 1) = synchronized(lock) {
        entries.clear(); frame = 0; call = 0
        startNanos = System.nanoTime(); startSubmitted = submitted
        framesLeft = frames
    }

    /** True once the requested frames have all been submitted. */
    val done: Boolean get() = framesLeft == 0 && synchronized(lock) { entries.isNotEmpty() }

    /** Called by the renderer as it submits a graphics frame. */
    fun frameSubmitted() {
        submitted++
        lastSubmitNanos = System.nanoTime()
        if (framesLeft <= 0) return
        synchronized(lock) { frame++; framesLeft-- }
    }

    /** A copy of what was recorded. */
    fun entries(): List<Entry> = synchronized(lock) { entries.toList() }

    /** Note that `cmd` recorded work (a dispatch, a rendering instance, a copy) named [label]. */
    fun work(cmd: VkCommandBuffer, label: String) {
        BarrierBatchState.beforeCommand(cmd.address(), label)
        if (!armed) return
        synchronized(lock) { entries += Entry(frame, cmd.address(), call, label, "work") }
    }

    /** Record `dep` as issued by [site], then issue it. Every routed call site goes through here. */
    fun pipelineBarrier2(cmd: VkCommandBuffer, dep: VkDependencyInfo, site: String) {
        BarrierBatchState.beforeCommand(cmd.address(), site)
        if (armed) record(cmd.address(), dep, site)
        vkCmdPipelineBarrier2(cmd, dep)
    }

    /** [pipelineBarrier2] for an image barrier batch issuing itself, which must not trip its own guard. */
    internal fun batchBarrier2(cmd: VkCommandBuffer, dep: VkDependencyInfo, site: String) {
        if (armed) record(cmd.address(), dep, site)
        vkCmdPipelineBarrier2(cmd, dep)
    }

    private fun record(cmd: Long, dep: VkDependencyInfo, site: String) = synchronized(lock) {
        val c = ++call
        dep.pMemoryBarriers()?.forEach {
            entries += Entry(frame, cmd, c, site, "memory", 0L, it.srcStageMask(), it.srcAccessMask(), it.dstStageMask(), it.dstAccessMask())
        }
        dep.pBufferMemoryBarriers()?.forEach {
            entries += Entry(frame, cmd, c, site, "buffer", it.buffer(), it.srcStageMask(), it.srcAccessMask(), it.dstStageMask(), it.dstAccessMask())
        }
        dep.pImageMemoryBarriers()?.forEach {
            entries += Entry(
                frame, cmd, c, site, "image", it.image(), it.srcStageMask(), it.srcAccessMask(), it.dstStageMask(), it.dstAccessMask(),
                it.oldLayout(), it.newLayout(),
            )
        }
    }

    /** Analyze the last capture. */
    fun analyze(): Report = analyze(entries())

    /** Issued vs derived for [all]; see the class comment for what "derived" means. */
    fun analyze(all: List<Entry>): Report {
        val barriers = all.filter { it.kind != "work" }
        var derivedCalls = 0
        var derivedEntries = 0
        for ((_, stream) in all.groupBy { it.cmd }) {
            val batch = HashSet<List<Long>>()
            var open = false
            for (e in stream) {
                if (e.kind == "work") {
                    open = false; batch.clear(); continue
                }
                if (!open) {
                    derivedCalls++; open = true
                }
                val dropped = e.oldLayout == e.newLayout && !batch.add(e.signature)
                if (!dropped) derivedEntries++
            }
        }
        return Report(
            frames = all.maxOfOrNull { it.frame + 1 } ?: 0,
            issuedCalls = barriers.map { it.cmd to it.call }.distinct().size,
            issuedEntries = barriers.size,
            derivedCalls = derivedCalls,
            derivedEntries = derivedEntries,
            broadEntries = barriers.count { it.broad },
            workMarkers = all.size - barriers.size,
            bySite = barriers.groupingBy { it.site }.eachCount().toSortedMap(),
            broadBySite = barriers.filter { it.broad }.groupingBy { it.site }.eachCount().toSortedMap(),
        )
    }

    /** A plain-text timeline of the capture, one line per entry, for printing next to a box. */
    fun timeline(limit: Int = 200): String = entries().take(limit).joinToString("\n") { e ->
        if (e.kind == "work") "f${e.frame} cmd${e.cmd % 10000} ---- ${e.site}"
        else "f${e.frame} cmd${e.cmd % 10000} #${e.call} ${e.site} ${e.kind} res=${e.resource % 100000} " +
            "src=0x${e.srcStage.toString(16)}/0x${e.srcAccess.toString(16)} dst=0x${e.dstStage.toString(16)}/0x${e.dstAccess.toString(16)}" +
            (if (e.kind == "image") " ${e.oldLayout}->${e.newLayout}" else "") + (if (e.broad) " BROAD" else "")
    }
}
