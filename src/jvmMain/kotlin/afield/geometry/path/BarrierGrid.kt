/**
 * Barrier-grid animation: several drawings cut into strips and interleaved into one, and the striped sheet that
 * shows them one at a time.
 *
 * ```kotlin
 * val walk = barrierGrid(frames, strip = 0.8) // frames: List<List<FLine>>, in millimetres
 * lines([walk.picture, walk.bars(at = 2.0)])  // the third drawing, seen through the slits
 * ```
 *
 * Each drawing keeps only every n-th strip of itself, so the [BarrierGrid.picture] holds all of them side by side
 * and looks like none of them. [BarrierGrid.bars] is a sheet of opaque bars with slits as wide as a strip. Slid along by one
 * strip it uncovers the next drawing; slid along by n it is back at the first, so a cycle of drawings runs for as long as
 * the sheet is pushed.
 *
 * [stripes] is the plain ruled sheet: a row of upright bars.
 *
 * Tests: `BarrierGridTest`.
 */

package afield.geometry.path

import afield.app.protocol.Rect
import afield.geometry.path.java2d.FLinesAndJavaShapes
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.rect
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.math.linalg.Vec4
import java.awt.geom.Area
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * A row of upright bars [width] wide, one every [pitch], as one filled line cut to [area]. The left edge of one bar is at
 * `area.x + shift`, and the row continues from there both ways, so a [shift] of one [pitch] changes nothing.
 */
fun stripes(area: Rect, pitch: Double, width: Double = pitch / 2, shift: Double = 0.0): FLine {
    require(pitch > 0.0 && pitch.isFinite()) { "stripes need a positive pitch, not $pitch" }
    require(width >= 0.0 && width.isFinite()) { "stripes cannot be $width wide" }
    require(shift.isFinite()) { "stripes cannot be shifted by $shift" }
    val sheet = FLine()
    val first = floor((-shift - width) / pitch).toInt()
    val last = ceil((area.w - shift) / pitch).toInt()
    for (k in first..last) {
        val left = max(0.0, shift + k * pitch)
        val right = min(area.w, shift + k * pitch + width)
        if (right - left > 1e-9) sheet.rect(area.x + left, area.y, right - left, area.h)
    }
    sheet.filled = true
    sheet.stroked = false
    return sheet
}

/** Several drawings interleaved into one picture, with the sheet that separates them again. Made by [barrierGrid]. */
class BarrierGrid internal constructor(
    /** How many drawings there are. */
    val count: Int,
    /** The width of one strip of one drawing. */
    val strip: Double,
    /** The rectangle the picture was cut from. The first strip of the first drawing starts at its left edge. */
    val area: Rect,
    /** All the drawings at once, as one filled line: the page to print. */
    val picture: FLine,
) {
    /** How far the sheet slides before it shows the first drawing again: one strip of every drawing. */
    val period: Double get() = count * strip

    /**
     * The striped sheet, in black, placed to show drawing number [at]. Between two whole numbers it shows part of each, and it repeats
     * every [count]. Its slits are [slit] wide: narrower than a [strip], less of the neighbouring drawings shows while the sheet
     * is moving, and less light comes through. [over] is the part of the page it covers; for a sheet to print, make that
     * at least a [period] wider than the picture.
     */
    fun bars(at: Double = 0.0, slit: Double = strip, over: Rect = area): FLine {
        require(slit > 0.0 && slit <= period) { "a slit $slit wide does not fit a period of $period" }
        // A bar starts where a slit ends, and the slits are centred on the strips.
        val slitEnds = (at + 0.5) * strip + slit / 2
        return stripes(over, period, period - slit, shift = (area.x - over.x + slitEnds).mod(period)).apply { color = Vec4(0f, 0f, 0f, 1f) }
    }

    /** What of the [picture] can be seen through the slits of `bars(at, slit)`. */
    fun seen(at: Double, slit: Double = strip): FLine {
        val slits = stripes(area, period, slit, shift = ((at + 0.5) * strip - slit / 2).mod(period))
        return styled(clip(picture, slits))
    }

    override fun toString(): String = "BarrierGrid($count drawings, strips of $strip, period $period)"
}

/**
 * Interleave [frames] for a barrier-grid animation: drawing `k` keeps the strips `k`, `k + n`, `k + 2n`, …, each [strip] wide, counted from
 * the left of [area] (by default the box around all the drawings). Filled lines are cut as filled shapes and the others as
 * strokes of their `thickness`, or 1 when they have none; everything comes out in one [ink]. What lies outside [area] is left out.
 */
fun barrierGrid(frames: List<List<FLine>>, strip: Double, area: Rect? = null, ink: Vec4 = Vec4(0f, 0f, 0f, 1f)): BarrierGrid {
    require(frames.isNotEmpty()) { "a barrier grid needs at least one drawing" }
    require(strip > 0.0 && strip.isFinite()) { "a strip needs a positive width, not $strip" }
    val shapes = frames.map { frame -> frame.filter { it.nodes.size > 1 }.map(::outline) }
    val page = area ?: run {
        val all = Area()
        shapes.flatten().forEach { all.add(it) }
        require(!all.isEmpty) { "there is nothing to draw in these frames" }
        all.bounds2D.let { Rect(it.x, it.y, it.width, it.height) }
    }
    require(page.w > 0.0 && page.h > 0.0) { "the page has no area: $page" }
    val out = FLine()
    for ((k, frame) in shapes.withIndex()) {
        val whole = Area()
        frame.forEach { whole.add(it) }
        whole.intersect(region(stripes(page, frames.size * strip, strip, shift = k * strip)))
        // The strips of different drawings only touch, so they are gathered without another boolean.
        out.nodes.addAll(FLinesAndJavaShapes.javaShapeToFLine(whole).nodes)
    }
    out.color = Vec4(ink)
    return BarrierGrid(frames.size, strip, page, styled(out))
}

private fun styled(line: FLine) = line.apply {
    filled = true
    stroked = false
}

private fun region(line: FLine) = Area(FLinesAndJavaShapes.flineToJavaShape_notThickened(line))

/** What [line] covers when it is drawn: its inside when it is filled, its stroke when it is not. */
private fun outline(line: FLine): Area =
    if (line.filled) region(line)
    else Area(FLinesAndJavaShapes.flineToJavaShape(if (line.thickness != null) line else line.copy().apply { thickness = 1.0 }))

private fun clip(line: FLine, by: FLine): FLine {
    val a = region(line)
    a.intersect(region(by))
    return FLinesAndJavaShapes.javaShapeToFLine(a).also { it.color = Vec4(line.color) }
}
