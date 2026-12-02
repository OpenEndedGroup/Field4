/**
 * An FLine drawing of a [PinwheelCalculator] at any moment of a crank turn.
 *
 * The input disks stand in a row, most significant on the left, seen face on. Each disk turns with
 * the crank; its nine pins sit on one side of the rim, extended ones long and bright, retracted
 * ones as studs, and the orange carry pin sits further round. The engagement point is the top of
 * the disk, where an intermediate gear meets whatever passes beneath it, and above each gear is
 * the accumulator digit on the carriage, shifted left by the carriage position. Between accumulator
 * digits the carry wedges lift when a column rolls over. The crank counter runs along the bottom.
 */
package afield.simulation.machines

import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.thickness
import afield.math.linalg.Vec4
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val brass = Vec4(0.86f, 0.70f, 0.38f, 1f)
private val steel = Vec4(0.62f, 0.66f, 0.72f, 1f)
private val dim = Vec4(0.45f, 0.48f, 0.55f, 0.55f)
private val bright = Vec4(1f, 0.93f, 0.72f, 1f)
private val carryInk = Vec4(1f, 0.48f, 0.22f, 1f)
private val counterInk = Vec4(0.62f, 0.85f, 1f, 1f)
private val counterRed = Vec4(1f, 0.35f, 0.32f, 1f)
private val flash = Vec4(1f, 0.82f, 0.18f, 1f)

/** Horizontal distance between neighbouring columns in a [pinwheelDrawing]. */
const val PINWHEEL_COLUMN_WIDTH = 90.0

/**
 * Draws [calc] as it stands now. [highlight], usually the event just returned by
 * [PinwheelCalculator.step], is drawn lit: the gears and digits it moved glow. Mid-turn, pins
 * passing under the gears and gears that have just moved are lit too, so a turn scrubbed by crank
 * angle reads as well as one stepped by event. [slide], between 0 and 1, draws the drum part way
 * through a carriage shift to the next column, for animating one.
 */
fun pinwheelDrawing(calc: PinwheelCalculator, highlight: PinwheelEvent? = null, slide: Double = 0.0): List<FLine> {
    val out = ArrayList<FLine>()
    val w = PINWHEEL_COLUMN_WIDTH
    val diskR = 32.0
    val diskY = 0.0
    val gearY = diskY + diskR + 17.0
    val digitY = gearY + 40.0
    val counterY = diskY - diskR - 70.0
    val n = calc.accumulatorDigits

    val lit = HashSet<Int>()
    if (highlight != null) {
        when (highlight.kind) {
            PinwheelEventKind.PIN ->
                for (d in 0 until calc.inputDigits) if (calc.input[d] > highlight.column) lit += d + calc.carriage
            PinwheelEventKind.CARRY -> lit += highlight.column
            PinwheelEventKind.COUNTER -> Unit
        }
    }
    // Columns that moved within the last few degrees of crank glow as they turn.
    val glow = 14.0
    fun recent(at: Double) = calc.turning && !at.isNaN() && calc.angle - at in 0.0..glow
    for (c in 0 until n) if (recent(calc.movedAt[c])) lit += c

    // Accumulator column x positions do not move; the input drum slides under them with the carriage.
    fun accX(c: Double) = (n - 1 - c) * w

    fun accX(c: Int) = accX(c.toDouble())

    fun diskX(d: Int) = accX(d + calc.carriage + slide)

    // Carriage rail.
    out += line(accX(n - 1) - w / 2, digitY - 24, accX(0) + w / 2, digitY - 24, dim, 1.0)

    for (d in 0 until calc.inputDigits) {
        val cx = diskX(d)
        out += circle(cx, diskY, diskR, steel, 1.5)
        out += circle(cx, diskY, 5.0, steel, 1.0)
        for (p in 0 until 9) {
            val a = (90.0 + (PinwheelCalculator.PIN_START + p * PinwheelCalculator.PIN_SPACING - calc.angle)) * PI / 180
            val out1 = p < calc.input[d]
            val r0 = diskR - 6
            val r1 = if (out1) diskR + 9 else diskR + 1
            val pinAngle = PinwheelCalculator.PIN_START + p * PinwheelCalculator.PIN_SPACING
            val engaging = calc.turning && kotlin.math.abs(calc.angle - pinAngle) < PinwheelCalculator.PIN_SPACING / 2
            val isLit = out1 && (engaging || highlight?.kind == PinwheelEventKind.PIN && highlight.column == p)
            out += line(
                cx + r0 * cos(a), diskY + r0 * sin(a), cx + r1 * cos(a), diskY + r1 * sin(a),
                if (isLit) flash else if (out1) bright else dim, if (isLit) 5.0 else if (out1) 3.0 else 2.0,
            )
        }
        // The carry pin for the accumulator column this disk drives.
        val col = d + calc.carriage
        if (col in 1 until n) {
            val ca = PinwheelCalculator.CARRY_START + (col - 1) * PinwheelCalculator.CARRY_SPACING
            val a = (90.0 + ca - calc.angle) * PI / 180
            val armed = calc.carryArmed[col] || recent(calc.carriedAt[col])
            val r1 = if (armed) diskR + 9 else diskR + 3
            out += line(cx + (diskR - 6) * cos(a), diskY + (diskR - 6) * sin(a), cx + r1 * cos(a), diskY + r1 * sin(a),
                if (armed) carryInk else carryInk.withAlpha(0.45f), if (armed) 3.5 else 2.0)
        }
    }

    for (c in 0 until n) {
        val cx = accX(c)
        val on = c in lit
        // Intermediate gear: ten teeth, turned by the digit it drives.
        val gr = 11.0
        out += circle(cx, gearY, gr, if (on) flash else brass, if (on) 2.0 else 1.2)
        for (t in 0 until 10) {
            val a = (90.0 - 36.0 * (t + calc.accumulator[c])) * PI / 180
            out += line(cx + gr * cos(a), gearY + gr * sin(a), cx + (gr + 4) * cos(a), gearY + (gr + 4) * sin(a),
                if (on) flash else brass, if (t == 0) 2.5 else 1.2)
        }
        out += sevenSegment(calc.accumulator[c], cx, digitY, 16.0, if (on) flash else bright, 3.0)
        // Carry wedge into this column, between it and the column to its right.
        if (c >= 1) {
            val wx = cx + w / 2
            val up = if (calc.carryArmed[c]) 10.0 else 0.0
            out += FLine().also {
                it.moveTo(wx - 6, -(digitY - 32 + up))
                it.lineTo(wx + 6, -(digitY - 32 + up))
                it.lineTo(wx, -(digitY - 20 + up))
                it.lineTo(wx - 6, -(digitY - 32 + up))
                it.color = if (calc.carryArmed[c]) carryInk else carryInk.withAlpha(0.35f)
                it.filled = calc.carryArmed[c]
                it.thickness = 1.2
            }
        }
    }

    // Crank counter, on the carriage under the accumulator, with a marker at the column it counts.
    val ink = if (calc.counterNegative) counterRed else counterInk
    val counterLit = highlight?.kind == PinwheelEventKind.COUNTER || recent(calc.countedAt)
    for (c in 0 until calc.counterDigits) {
        val cx = accX(c)
        out += sevenSegment(calc.counter[c], cx, counterY, 12.0, if (counterLit && c == calc.carriage) flash else ink, 2.5)
    }
    out += FLine().also {
        val mx = accX(calc.carriage)
        it.moveTo(mx - 6, -(counterY + 30))
        it.lineTo(mx + 6, -(counterY + 30))
        it.lineTo(mx, -(counterY + 22))
        it.lineTo(mx - 6, -(counterY + 30))
        it.color = ink
        it.filled = true
    }

    // The crank itself, at the right: a handle turned to the current angle.
    val kx = accX(0) + w * 0.95
    val ka = (90.0 - calc.angle) * PI / 180
    out += circle(kx, diskY, 4.0, steel, 1.5)
    out += line(kx, diskY, kx + 24 * cos(ka), diskY + 24 * sin(ka), steel, 3.0)
    out += circle(kx + 24 * cos(ka), diskY + 24 * sin(ka), 5.0, if (calc.turning) flash else steel, 2.0)
    // Shaft through the drum.
    out += line(diskX(calc.inputDigits - 1) - diskR - 6, diskY, kx - 4, diskY, dim, 1.0)
    if (calc.bell) out += circle(accX(n - 1) - w * 0.7, digitY, 9.0, counterRed, 3.0)
    return out
}

private fun Vec4.withAlpha(a: Float) = Vec4(x, y, z, a)

// Drawn with y up and flipped on output, because `lines` draws with y down.
private fun line(x0: Double, y0: Double, x1: Double, y1: Double, c: Vec4, t: Double) = FLine().also {
    it.moveTo(x0, -y0)
    it.lineTo(x1, -y1)
    it.color = c
    it.thickness = t
}

private fun circle(cx: Double, cy: Double, r: Double, c: Vec4, t: Double) = FLine().also {
    for (i in 0..48) {
        val a = i * 2 * PI / 48
        if (i == 0) it.moveTo(cx + r * cos(a), -(cy + r * sin(a))) else it.lineTo(cx + r * cos(a), -(cy + r * sin(a)))
    }
    it.color = c
    it.thickness = t
}

// Segments a..g as (x0, y0, x1, y1) on a unit cell 0..1 wide, 0..2 tall, y up.
private val segments = arrayOf(
    doubleArrayOf(0.0, 2.0, 1.0, 2.0), // a top
    doubleArrayOf(1.0, 2.0, 1.0, 1.0), // b upper right
    doubleArrayOf(1.0, 1.0, 1.0, 0.0), // c lower right
    doubleArrayOf(0.0, 0.0, 1.0, 0.0), // d bottom
    doubleArrayOf(0.0, 1.0, 0.0, 0.0), // e lower left
    doubleArrayOf(0.0, 2.0, 0.0, 1.0), // f upper left
    doubleArrayOf(0.0, 1.0, 1.0, 1.0), // g middle
)
private val digitSegments = arrayOf("abcdef", "bc", "abged", "abgcd", "fgbc", "afgcd", "afgedc", "abc", "abcdefg", "abcdfg")

/** Draws digit [d] as seven strokes, [size] wide and twice as tall, centred on ([cx], [cy]); y is up. */
fun sevenSegment(d: Int, cx: Double, cy: Double, size: Double, c: Vec4, t: Double): List<FLine> =
    digitSegments[d].map { s ->
        val g = segments[s - 'a']
        val inset = 0.12
        val dx = (g[2] - g[0]) * inset
        val dy = (g[3] - g[1]) * inset
        line(
            cx + (g[0] + dx - 0.5) * size, cy + (g[1] + dy - 1.0) * size,
            cx + (g[2] - dx - 0.5) * size, cy + (g[3] - dy - 1.0) * size, c, t,
        )
    }

/**
 * Lays out several [pinwheelDrawing]s of the same machine as a grid, [columns] across, read left
 * to right and top to bottom, [gap] apart. Every drawing shares one frame, so parts line up from
 * one drawing to the next.
 */
fun pinwheelGrid(drawings: List<List<FLine>>, columns: Int = drawings.size, gap: Double = 50.0): List<FLine> {
    val all = drawings.flatten().filter { it.nodes.isNotEmpty() }.map { it.fast2DBounds() }
    if (all.isEmpty()) return emptyList()
    val w = all.maxOf { it.x + it.w } - all.minOf { it.x } + gap
    val h = all.maxOf { it.y + it.h } - all.minOf { it.y } + gap
    return drawings.flatMapIndexed { i, d ->
        val dx = (i % columns) * w
        val dy = (i / columns) * h
        d.map { it + afield.math.linalg.vec(dx, dy, 0.0) }
    }
}
