package afield.graphics.vulkan.device

/**
 * Draws a [BarrierRecorder] capture as [FLine]s, for `lines(...)` in a box next to the chain it
 * measured.
 *
 * One frame of one command buffer reads left to right. Each issued `vkCmdPipelineBarrier2` call is
 * a column of small squares, one per barrier entry, coloured by the call site that issued it; each
 * piece of recorded work (a dispatch, a rendering instance, an upload) is a thin grey rule. The
 * strip under the columns is what a render graph would issue: one bar per run of calls with no work
 * between them, so wherever two columns share a bar, two calls could have been one.
 */

import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.graphics.render.tooltip
import afield.math.linalg.Vector4f

object BarrierTimeline {
    /** Colours for call sites, in order of first appearance. */
    private val palette = listOf(
        Vector4f(0.30f, 0.65f, 1.00f, 1f),
        Vector4f(1.00f, 0.60f, 0.20f, 1f),
        Vector4f(0.45f, 0.85f, 0.45f, 1f),
        Vector4f(0.90f, 0.40f, 0.80f, 1f),
        Vector4f(0.95f, 0.85f, 0.30f, 1f),
        Vector4f(0.60f, 0.60f, 0.95f, 1f),
    )

    /** The site → colour mapping [lines] used, for a legend. */
    fun siteColors(entries: List<BarrierRecorder.Entry>): Map<String, Vector4f> =
        entries.filter { it.kind != "work" }.map { it.site }.distinct()
            .mapIndexed { i, s -> s to palette[i % palette.size] }.toMap()

    /**
     * Lines for frame [frame] of the command buffer that issued the most barriers in it.
     * [step] is the width of one column, [cell] the size of one entry's square.
     */
    fun lines(entries: List<BarrierRecorder.Entry> = BarrierRecorder.entries(), frame: Int = 0, step: Double = 10.0, cell: Double = 7.0): List<FLine> {
        val inFrame = entries.filter { it.frame == frame }
        val cmd = inFrame.filter { it.kind != "work" }.groupingBy { it.cmd }.eachCount().maxByOrNull { it.value }?.key ?: return emptyList()
        val stream = inFrame.filter { it.cmd == cmd }
        val colors = siteColors(entries)
        val out = ArrayList<FLine>()
        val tallest = stream.filter { it.kind != "work" }.groupingBy { it.call }.eachCount().values.maxOrNull() ?: 1
        val top = -(tallest * (cell + 2.0)) - 6.0

        var x = 0.0
        var lastCall = -1
        var stack = 0
        var batchStart = Double.NaN
        fun closeBatch(end: Double) {
            if (batchStart.isNaN()) return
            out += FLine().apply {
                moveTo(batchStart, 6.0); lineTo(end, 6.0); lineTo(end, 12.0); lineTo(batchStart, 12.0); lineTo(batchStart, 6.0)
                filled = true; stroked = false; color = Vector4f(0.75f, 0.75f, 0.75f, 1f)
                tooltip = "one derived barrier call"
            }
            batchStart = Double.NaN
        }
        for (e in stream) {
            if (e.kind == "work") {
                closeBatch(x)
                x += step
                out += FLine().apply {
                    moveTo(x - step / 2, top); lineTo(x - step / 2, 0.0)
                    thickness = 0.6; color = Vector4f(0.55f, 0.55f, 0.55f, 0.8f)
                    tooltip = e.site
                }
                lastCall = -1
                continue
            }
            if (e.call != lastCall) {
                if (batchStart.isNaN()) batchStart = x
                x += step; lastCall = e.call; stack = 0
            }
            val y0 = -(stack + 1) * (cell + 2.0)
            val x0 = x - step / 2 - cell / 2
            out += FLine().apply {
                moveTo(x0, y0); lineTo(x0 + cell, y0); lineTo(x0 + cell, y0 + cell); lineTo(x0, y0 + cell); lineTo(x0, y0)
                filled = true; stroked = e.broad
                color = colors[e.site] ?: palette[0]
                tooltip = "#${e.call} ${e.site} ${e.kind} src 0x${e.srcStage.toString(16)} → dst 0x${e.dstStage.toString(16)}" +
                    if (e.broad) " (broad)" else ""
            }
            stack++
        }
        closeBatch(x)
        return out
    }
}
