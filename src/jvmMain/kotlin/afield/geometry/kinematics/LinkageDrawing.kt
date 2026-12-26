@file:afield.runtime.completion.CompletionCategory("Graphics")

/**
 * # Drawing a linkage
 *
 * [Pose.drawing] is a machine as `FLine`s: bars with rounded ends in one colour each, the crank in orange, pins where
 * they meet, and a mount under each pivot that is fixed to the page. [bar] is the rounded bar on its own.
 */
package afield.geometry.kinematics

import afield.geometry.path.FLine
import afield.graphics.render.circle
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.math.linalg.Vec2
import afield.math.linalg.Vec4
import kotlin.math.hypot

private val CRANK = Vec4(0.98f, 0.56f, 0.24f, 1f)
private val BARS = listOf(
    Vec4(0.36f, 0.62f, 0.86f, 1f), Vec4(0.33f, 0.72f, 0.66f, 1f), Vec4(0.62f, 0.56f, 0.86f, 1f), Vec4(0.80f, 0.70f, 0.44f, 1f),
)
private val DARK = Vec4(0.07f, 0.08f, 0.10f, 1f)
private val PALE = Vec4(0.93f, 0.94f, 0.96f, 1f)

/** A filled bar from [a] to [b], [width] across, with a round end about each. */
fun bar(a: Vec2, b: Vec2, width: Double, color: Vec4): FLine {
    val r = width / 2
    val dx = (b.x - a.x).toDouble()
    val dy = (b.y - a.y).toDouble()
    val d = hypot(dx, dy)
    val ux = if (d == 0.0) r else dx / d * r
    val uy = if (d == 0.0) 0.0 else dy / d * r
    val k = 0.5522847498
    val line = FLine()
    line.moveTo(a.x + uy, a.y - ux)
    line.lineTo(b.x + uy, b.y - ux)
    // Half a circle about each end, in two quarter turns.
    fun quarter(c: Vec2, px: Double, py: Double, qx: Double, qy: Double) =
        line.cubicTo(c.x + px + k * qx, c.y + py + k * qy, c.x + qx + k * px, c.y + qy + k * py, c.x + qx, c.y + qy)
    quarter(b, uy, -ux, ux, uy)
    quarter(b, ux, uy, -uy, ux)
    line.lineTo(a.x - uy, a.y + ux)
    quarter(a, -uy, ux, -ux, -uy)
    quarter(a, -ux, -uy, uy, -ux)
    line.close()
    line.filled = true
    line.color = Vec4(color)
    return line
}

private fun disc(at: Vec2, r: Double, color: Vec4) = FLine().circle(at.x, at.y, r).also { it.filled = true; it.color = Vec4(color) }

/**
 * This pose as lines to draw, back to front, with bars [width] across.
 *
 * Plates come first, then the pens' arms, the bars, the pins, and a dot of [pen] colour at each pen. A null [pen]
 * leaves the pens and their arms out. [fade] makes the whole machine fainter, for one that stands behind another.
 */
fun Pose.drawing(width: Double = 10.0, pen: Vec4? = Vec4(1f, 0.35f, 0.45f, 1f), fade: Double = 1.0): List<FLine> {
    val out = ArrayList<FLine>()
    fun at(i: Int) = Vec2(xy[2 * i].toFloat(), xy[2 * i + 1].toFloat())
    fun faded(c: Vec4, a: Double = 1.0) = Vec4(c.x, c.y, c.z, (c.w * a * fade).toFloat())
    val parts = machine.parts

    fun plate(corners: List<Vec2>, color: Vec4) {
        val f = FLine()
        corners.forEachIndexed { i, c -> if (i == 0) f.moveTo(c) else f.lineTo(c) }
        f.close()
        f.filled = true
        f.color = faded(color, 0.28)
        out += f
    }
    machine.plates.forEachIndexed { i, p -> plate(p.map(::at), BARS[i % BARS.size]) }

    // A mount under each fixed pivot.
    for ((i, p) in parts.withIndex()) if (p is GroundPart) {
        val c = at(i)
        val f = FLine().moveTo(c.x, c.y).lineTo(c.x + width * 1.1, c.y + width * 1.7).lineTo(c.x - width * 1.1, c.y + width * 1.7).close()
        f.filled = true
        f.color = faded(Vec4(0.45f, 0.48f, 0.54f, 1f))
        out += f
    }

    var next = 0
    val moving = ArrayList<FLine>()
    // The colour of the bar between each pair of pivots, so a pen's arm can match the bar it is fixed to.
    val colours = HashMap<Set<Int>, Vec4>()
    for ((i, p) in parts.withIndex()) when (p) {
        is CrankPart -> { moving += bar(at(p.about), at(i), width, faded(CRANK)); colours[setOf(p.about, i)] = CRANK }
        is JointPart -> for (from in intArrayOf(p.a, p.b)) {
            val c = BARS[next++ % BARS.size]
            colours[setOf(from, i)] = c
            moving += bar(at(from), at(i), width, faded(c))
        }
        is PenPart -> if (pen != null) {
            val c = colours[setOf(p.a, p.b)] ?: BARS[0]
            if (p.off != 0.0) plate(listOf(at(p.a), at(p.b), at(i)), c)
            else if (p.along < 0 || p.along > 1) out += bar(at(if (p.along < 0) p.a else p.b), at(i), width * 0.6, faded(c))
        }
        is GroundPart -> {}
    }
    out += moving
    for ((i, p) in parts.withIndex()) if (p is PenPart) { if (pen != null) out += disc(at(i), width * 0.5, faded(pen)) }
    else {
        out += disc(at(i), width * 0.34, faded(DARK))
        out += disc(at(i), width * 0.2, faded(PALE))
    }
    return out
}
