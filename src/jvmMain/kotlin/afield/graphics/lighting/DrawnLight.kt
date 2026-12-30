@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.lighting

import afield.app.protocol.Rect
import afield.geometry.path.FLine
import afield.graphics.render.filled
import afield.graphics.render.stroked
import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import afield.math.linalg.vec
import afield.media.image.Img
import afield.ui.notation.Mark
import java.util.stream.IntStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Light in a flat drawing: lamps, walls and coloured filters drawn as lines, and the light that
 * reaches every pixel from every direction.
 *
 * A [LightScene] is the drawing, on a grid. [sweepLight] lights it on the CPU and returns a
 * [LightField]; [LitDrawing] does the same on the GPU every frame, which is the one to use in a
 * live document. [referenceLight] is the slow, exact answer both are checked against.
 *
 * #### How the light is found
 *
 * The method is Radiance Sweeping, described by Jason McGhee at
 * <https://jason.today/radiance-sweeping-post>. The circle of directions is cut into eight bins of
 * 45°, and each bin into a few directions. For the bins that point mostly rightwards, the light
 * arriving at a pixel in one direction is an interpolation between two pixels of the column to its
 * left; passing through the pixel dims it and adds whatever the pixel emits. So one pass from left
 * to right carries the light across the whole drawing, and three more passes do the other sides.
 * The cost is pixels × directions, whatever has been drawn.
 *
 * Differences from the post: distances are corrected for the slope of the direction, so a filter
 * looks as dense along the diagonal as along the axis; the blur between directions also runs
 * across the axis, where two bins of the same pass meet; and it is applied once per block of
 * [SWEEP_BLOCK] columns, with a strength that does not depend on the resolution.
 */

/** Columns the light crosses between two applications of the angular blur, and in one GPU dispatch. */
const val SWEEP_BLOCK: Int = 16

/** The most directions a 45° bin can be cut into. */
const val MAX_DIRECTIONS_PER_BIN: Int = 16

/** The most sweeps, each in directions of its own, that can be averaged into one picture. */
const val MAX_LIGHT_FRAMES: Int = 8

// log2 of the dimming of one opaque pixel; two of them pass less than a millionth
private const val OPAQUE = 12f

/**
 * What a pixel of a [LightScene] is made of, per colour channel.
 *
 * @param emission the light the surface gives off, as the brightness seen looking straight at it
 * @param transmission the fraction of light that gets through one grid cell
 * @param surface the colour it shows when light falls on it, and the colour it reflects
 */
class LightMaterial(val emission: Vec3, val transmission: Vec3, val surface: Vec3)

/**
 * A drawing to be lit: lamps, walls and filters on a grid of [width] × [height] cells.
 *
 * Shapes are given in drawing coordinates, y down, and [view] says which part of the drawing the
 * grid covers (by default one unit is one cell). A later shape paints over an earlier one. An
 * [FLine] that is `filled` fills; otherwise it is a stroke of the given thickness.
 *
 * ```kotlin
 * val scene = LightScene(400, 300)
 * scene.lamp(80, 150, radius = 12, color = vec(1.0, 0.7, 0.4), brightness = 20)
 * scene.wall(FLine().moveTo(200, 40).lineTo(200, 220))
 * val light = sweepLight(scene)
 * showImg(light.image(scene))
 * ```
 *
 * @param view the rectangle of the drawing the grid covers; its proportions should be those of the grid.
 */
class LightScene(
    /** Cells across. */
    val width: Int,
    /** Cells down. */
    val height: Int,
    view: Rect = Rect(0.0, 0.0, width.toDouble(), height.toDouble()),
) {
    init { require(width >= 4 && height >= 4) { "a light scene is at least 4x4, got ${width}x$height" } }

    /** The rectangle of the drawing the grid covers. Changing it affects shapes drawn afterwards. */
    var view: Rect = view

    /** The colour of empty space where light falls on it. Set it before drawing: it takes effect at the next [clear]. */
    var paper: Vec3 = vec(0.92, 0.9, 0.86)

    /** The light that arrives from outside the drawing, equally from every side. */
    var ambient: Vec3 = vec(0.0, 0.0, 0.0)

    // emitted light, transmission and surface colour per cell, three channels each
    internal val emitted = FloatArray(width * height * 3)
    internal val through = FloatArray(width * height * 3)
    internal val surface = FloatArray(width * height * 3)
    private val coverage = FloatArray(width * height)

    // The packed scene is kept up to date cell by cell, so a frame pays for what is drawn on it rather than for
    // the grid: `drawn` lists the cells something has been painted on since the last clear.
    private val words = IntArray(width * height * 3)
    private val isDrawn = BooleanArray(width * height)
    private var drawn = IntArray(1024)
    private var drawnCount = 0
    private var cleared: Vec3? = null

    init { clear() }

    /** Cells per drawing unit. */
    val scale: Double get() = width / view.w

    /** Empties the drawing. */
    fun clear() {
        val p = Vec3(paper)
        val word = packLight(p.x, p.y, p.z)
        fun empty(i: Int) {
            for (c in 0 until 3) { emitted[i * 3 + c] = 0f; through[i * 3 + c] = 1f }
            surface[i * 3] = p.x; surface[i * 3 + 1] = p.y; surface[i * 3 + 2] = p.z
            words[i] = 0
            words[width * height + i] = 0
            words[2 * width * height + i] = word
            isDrawn[i] = false
        }
        if (cleared == p) for (j in 0 until drawnCount) empty(drawn[j]) else for (i in 0 until width * height) empty(i)
        drawnCount = 0
        cleared = p
    }

    /**
     * A line that gives off light. Lamps are opaque unless [opacity], the fraction of light a cell
     * stops, is lowered. [brightness] is the brightness of its surface: a lamp a hundredth of the
     * circle wide, seen from some pixel, lights that pixel to `brightness / 100`.
     */
    fun lamp(line: FLine, color: Vec3 = vec(1.0, 1.0, 1.0), brightness: Number = 10, thickness: Number = 6, opacity: Number = 1) {
        val a = opacity.toFloat().coerceIn(0.001f, 1f)
        val t = if (a >= 1f) 2f.pow(-OPAQUE) else 1f - a
        paint(line, LightMaterial(Vec3(color).mul(brightness.toFloat()), vec(t, t, t), Vec3(color)), thickness.toDouble())
    }

    /** A round lamp. */
    fun lamp(x: Number, y: Number, radius: Number = 8, color: Vec3 = vec(1.0, 1.0, 1.0), brightness: Number = 10) =
        lamp(FLine().moveTo(x, y).lineTo(x.toDouble() + 1e-3, y), color, brightness, thickness = radius.toDouble() * 2)

    /**
     * A line that stops light. [color] is what it shows and reflects where light falls on it. At
     * least two cells thick, since light could pass between the cells of a thinner diagonal. A
     * little [glow], light of its own in that colour, keeps a wall visible in the dark.
     */
    fun wall(line: FLine, thickness: Number = 6, color: Vec3 = vec(0.55, 0.52, 0.5), glow: Number = 0) {
        val t = 2f.pow(-OPAQUE)
        paint(line, LightMaterial(Vec3(color).mul(glow.toFloat()), vec(t, t, t), Vec3(color)), thickness.toDouble())
    }

    /**
     * A line that colours the light passing through it. White light that has crossed [depth] of it
     * comes out [color]; for a stroke, [depth] is its thickness unless given.
     */
    fun filter(line: FLine, color: Vec3, thickness: Number = 6, depth: Number? = null) {
        val cells = max(1.0, (depth?.toDouble() ?: if (line.filled) 40.0 else thickness.toDouble()) * scale)
        fun per(c: Float) = max(c, 0.002f).toDouble().pow(1.0 / cells).toFloat()
        paint(line, LightMaterial(vec(0.0, 0.0, 0.0), Vec3(per(color.x), per(color.y), per(color.z)), Vec3(color.x * paper.x, color.y * paper.y, color.z * paper.z)), thickness.toDouble())
    }

    /**
     * Marks from the drawing layer, read by how they are drawn: a mark in a grey or black colour is
     * a wall, a coloured one is a lamp, and a coloured one with its opacity turned down is a filter.
     * A filled shape fills. Text is ignored.
     *
     * @param within the part of the drawing layer to light, stretched over the whole grid
     */
    fun marks(marks: Iterable<Mark>, brightness: Number = 10, within: Rect = view) {
        val outer = view
        view = within
        try { drawMarks(marks, brightness) } finally { view = outer }
    }

    private fun drawMarks(marks: Iterable<Mark>, brightness: Number) {
        for (m in marks) {
            if (m.text != null) continue
            val line = m.toFLine()
            val fill = lightColorOf(m.fill)
            line.filled = fill != null
            line.stroked = fill == null
            val c = fill ?: lightColorOf(m.stroke) ?: continue
            // Excalidraw's thinnest pen is one unit, too thin to stop light
            val thickness = max(4.0, m.strokeWidth * 2.0)
            val hi = max(c.x, max(c.y, c.z))
            val lo = min(c.x, min(c.y, c.z))
            when {
                hi <= 0.02f || (hi - lo) / hi < 0.25f -> wall(line, thickness)
                m.opacity < 100.0 -> filter(line, c, thickness)
                else -> lamp(line, c, brightness, thickness)
            }
        }
    }

    /** Whether nothing has been drawn at this place, which is inside the grid: somewhere to walk. */
    fun isClear(x: Number, y: Number): Boolean {
        val cx = floor((x.toDouble() - view.x) * scale).toInt()
        val cy = floor((y.toDouble() - view.y) * scale).toInt()
        return cx in 0 until width && cy in 0 until height && !isDrawn[cy * width + cx]
    }

    /** Paints [line] with any [material], as [lamp], [wall] and [filter] do. */
    fun paint(line: FLine, material: LightMaterial, thickness: Double = 6.0) {
        val rings = rings(line)
        if (rings.isEmpty()) return
        val pad = if (line.filled) 1.0 else thickness * scale * 0.5 + 1.5
        val x0 = max(0, floor(rings.minOf { r -> r.minOf { it[0] } } - pad).toInt())
        val x1 = min(width - 1, ceil(rings.maxOf { r -> r.maxOf { it[0] } } + pad).toInt())
        val y0 = max(0, floor(rings.minOf { r -> r.minOf { it[1] } } - pad).toInt())
        val y1 = min(height - 1, ceil(rings.maxOf { r -> r.maxOf { it[1] } } + pad).toInt())
        if (x0 > x1 || y0 > y1) return
        for (y in y0..y1) coverage.fill(0f, y * width + x0, y * width + x1 + 1)
        if (line.filled) cover(rings, y0, y1)
        if (!line.filled || line.stroked && thickness > 0) stroke(rings, max(1.0, thickness * scale * 0.5))
        val e = floatArrayOf(material.emission.x, material.emission.y, material.emission.z)
        val t = floatArrayOf(material.transmission.x, material.transmission.y, material.transmission.z)
        val s = floatArrayOf(material.surface.x, material.surface.y, material.surface.z)
        for (y in y0..y1) for (x in x0..x1) {
            val a = coverage[y * width + x]
            if (a <= 0f) continue
            val cell = y * width + x
            if (!isDrawn[cell]) {
                isDrawn[cell] = true
                if (drawnCount == drawn.size) drawn = drawn.copyOf(drawnCount * 2)
                drawn[drawnCount++] = cell
            }
            val i = cell * 3
            for (c in 0 until 3) {
                emitted[i + c] += (e[c] * (1f - t[c]) - emitted[i + c]) * a
                through[i + c] += (t[c] - through[i + c]) * a
                surface[i + c] += (s[c] - surface[i + c]) * a
            }
        }
    }

    private fun rings(line: FLine): List<List<DoubleArray>> {
        val out = ArrayList<MutableList<DoubleArray>>()
        val k = scale
        line.uniform_linearize(24) { p, instr ->
            if (instr < 0 || out.isEmpty()) out += ArrayList<DoubleArray>()
            out.last() += doubleArrayOf((p.x - view.x) * k, (p.y - view.y) * k)
        }
        return out.filter { r -> r.size >= 2 && r.all { it[0].isFinite() && it[1].isFinite() } }
    }

    // round-ended strokes: a cell's coverage falls from 1 to 0 over the cell that holds the edge
    private fun stroke(rings: List<List<DoubleArray>>, radius: Double) {
        for (r in rings) for (j in 1 until r.size) {
            val (ax, ay) = r[j - 1]
            val (bx, by) = r[j]
            val dx = bx - ax
            val dy = by - ay
            val len2 = max(dx * dx + dy * dy, 1e-12)
            val x0 = max(0, floor(min(ax, bx) - radius - 1).toInt())
            val x1 = min(width - 1, ceil(max(ax, bx) + radius + 1).toInt())
            val y0 = max(0, floor(min(ay, by) - radius - 1).toInt())
            val y1 = min(height - 1, ceil(max(ay, by) + radius + 1).toInt())
            for (y in y0..y1) for (x in x0..x1) {
                val px = x + 0.5 - ax
                val py = y + 0.5 - ay
                val u = ((px * dx + py * dy) / len2).coerceIn(0.0, 1.0)
                val a = (radius - hypot(px - u * dx, py - u * dy) + 0.5).coerceIn(0.0, 1.0).toFloat()
                val i = y * width + x
                if (a > coverage[i]) coverage[i] = a
            }
        }
    }

    // even-odd fill: four scanlines to a row, exact across
    private fun cover(rings: List<List<DoubleArray>>, y0: Int, y1: Int) {
        val hits = ArrayList<Double>()
        for (y in y0..y1) for (sub in 0 until 4) {
            val sy = y + (sub + 0.5) / 4
            hits.clear()
            for (r in rings) for (j in r.indices) {
                val a = r[j]
                val b = r[(j + 1) % r.size]
                if ((a[1] <= sy) != (b[1] <= sy)) hits += a[0] + (sy - a[1]) / (b[1] - a[1]) * (b[0] - a[0])
            }
            hits.sort()
            for (h in 0 until hits.size - 1 step 2) {
                val from = max(0.0, hits[h])
                val to = min(width.toDouble(), hits[h + 1])
                var x = floor(from).toInt()
                while (x < to) {
                    coverage[y * width + x] += (0.25 * (min(to, x + 1.0) - max(from, x.toDouble()))).coerceAtLeast(0.0).toFloat()
                    x++
                }
            }
        }
        for (y in y0..y1) for (x in 0 until width) if (coverage[y * width + x] > 1f) coverage[y * width + x] = 1f
    }

    /**
     * The scene as the shader and [sweepLight] both read it: three planes of packed colours, the
     * density (log2 of the dimming per cell), the brightness of the surface, and the surface colour.
     */
    fun packed(into: IntArray = IntArray(width * height * 3)): IntArray {
        val n = width * height
        IntStream.range(0, (drawnCount + 4095) / 4096).parallel().forEach { part ->
            for (j in part * 4096 until min(drawnCount, (part + 1) * 4096)) {
                val i = drawn[j]
                val t0 = through[i * 3]; val t1 = through[i * 3 + 1]; val t2 = through[i * 3 + 2]
                words[i] = packLight(-log2(max(t0, 1e-6f)), -log2(max(t1, 1e-6f)), -log2(max(t2, 1e-6f)))
                words[n + i] = packLight(
                    emitted[i * 3] / max(1f - t0, 1e-4f), emitted[i * 3 + 1] / max(1f - t1, 1e-4f), emitted[i * 3 + 2] / max(1f - t2, 1e-4f)
                )
                words[2 * n + i] = packLight(surface[i * 3], surface[i * 3 + 1], surface[i * 3 + 2])
            }
        }
        words.copyInto(into)
        return into
    }
}

private fun lightColorOf(css: String): Vec3? {
    val hex = css.trim().removePrefix("#")
    if (hex.length < 6 || !css.trim().startsWith("#")) return null
    val v = hex.take(6).toIntOrNull(16) ?: return null
    fun linear(b: Int) = (b / 255.0).pow(2.2)
    return vec(linear(v shr 16 and 255), linear(v shr 8 and 255), linear(v and 255))
}

/** Three non-negative floats in 32 bits: nine bits each and a shared exponent (Vulkan's `E5B9G9R9`). */
internal fun packLight(r: Float, g: Float, b: Float): Int {
    val cr = r.coerceIn(0f, 65408f); val cg = g.coerceIn(0f, 65408f); val cb = b.coerceIn(0f, 65408f)
    val m = max(max(cr, cg), max(cb, 1.6e-5f))
    var e = max(-16, Math.getExponent(m)) + 16
    if (m * Math.scalb(1f, 24 - e) + 0.5f >= 512f) e++
    val d = Math.scalb(1f, 24 - e)
    return floor(cr * d + 0.5f).toInt() or (floor(cg * d + 0.5f).toInt() shl 9) or (floor(cb * d + 0.5f).toInt() shl 18) or (e shl 27)
}

/** Channel [c] of a colour packed by [packLight]. */
internal fun unpackLight(v: Int, c: Int): Float = ((v ushr (9 * c)) and 511) * LIGHT_EXPONENTS[v ushr 27]

private val LIGHT_EXPONENTS = FloatArray(32) { 2f.pow(it - 24) }

/**
 * The directions a 45° bin is cut into.
 *
 * @param perBin how many
 * @param refinement 0 spaces them evenly; 1 packs them toward the 45° edge, where the blur between
 *     directions stops because the bin beyond it belongs to another pass
 * @param frame which of [frames] sets this is, from 0. Together the sets are the directions of a bin
 *     cut into `perBin * frames`, dealt out in turn, so the average of a sweep in each of them has
 *     that many directions
 * @param frames how many sets there are
 */
class SweepDirections(val perBin: Int, val refinement: Double = 0.5, val frame: Int = 0, val frames: Int = 1) {
    init {
        require(perBin in 1..MAX_DIRECTIONS_PER_BIN) { "directions per bin must be 1..$MAX_DIRECTIONS_PER_BIN, got $perBin" }
        require(frames in 1..MAX_LIGHT_FRAMES && frame in 0 until frames) { "frame $frame of $frames: there are 1..$MAX_LIGHT_FRAMES frames, counted from 0" }
    }

    // where cut [j] of the `perBin * frames` finer parts falls
    private fun edge(j: Int): Double {
        val t = j.toDouble() / (perBin * frames)
        return PI / 4 * (t + (sin(PI / 2 * t) - t) * refinement.coerceIn(0.0, 1.0))
    }

    // the finer part direction [k] takes in this frame. Even parts come first and then the odd ones, so that
    // frames next to each other in time are not next to each other in angle
    private fun part(k: Int): Int = k * frames + if (frame * 2 < frames) frame * 2 else (frame - (frames + 1) / 2) * 2 + 1

    /** Each direction's angle from the axis its pass runs along, in radians, 0 to π/4. */
    val angles: DoubleArray = DoubleArray(perBin) { (edge(part(it)) + edge(part(it) + 1)) / 2 }

    /** The share of the bin each direction stands for; these sum to 1. */
    val weights: FloatArray = run {
        val wide = DoubleArray(perBin) { edge(part(it) + 1) - edge(part(it)) }
        FloatArray(perBin) { (wide[it] / wide.sum()).toFloat() }
    }

    /** How far each direction moves sideways per column. */
    val slopes: FloatArray = FloatArray(perBin) { tan(angles[it]).toFloat() }

    /** How far light travels per column. */
    val lengths: FloatArray = FloatArray(perBin) { (1 / cos(angles[it])).toFloat() }

    /**
     * The world angle light travels at in [bin], direction [k]: 0 is rightwards and π/2 down. Bins
     * 0 and 1 are the two halves of the rightward pass, then leftward, downward and upward.
     */
    fun angle(bin: Int, k: Int): Double {
        val side = if (bin % 2 == 0) angles[k] else -angles[k]
        val (dx, dy) = heading(bin / 2, side)
        return atan2(dy, dx)
    }

    /** Four floats per direction, as the shader reads them: slope, length, weight, unused. */
    internal fun packed(): FloatArray = FloatArray(perBin * 4) {
        val k = it / 4
        when (it % 4) { 0 -> slopes[k]; 1 -> lengths[k]; 2 -> weights[k]; else -> 0f }
    }

    internal companion object {
        fun heading(axis: Int, side: Double): Pair<Double, Double> = when (axis) {
            0 -> cos(side) to sin(side)
            1 -> -cos(side) to sin(side)
            2 -> sin(side) to cos(side)
            else -> sin(side) to -cos(side)
        }
    }
}

/**
 * The share of a direction's light exchanged with each neighbour per [SWEEP_BLOCK] columns, so that
 * over the longer side of the drawing it spreads by [softness] directions.
 */
internal fun angularExchange(softness: Double, longestSide: Int, block: Int = SWEEP_BLOCK): Float =
    (softness * softness * block / (2.0 * longestSide)).coerceIn(0.0, 0.3).toFloat()

/** The light at one place in a [LightField] or a [LitDrawing]. */
class LightSample(
    /** The average brightness over all directions, red. */
    val red: Float,
    /** The average brightness over all directions, green. */
    val green: Float,
    /** The average brightness over all directions, blue. */
    val blue: Float,
    /**
     * Points toward where the light comes from. Its length is at most [level]: that when all the
     * light comes from one side, near zero when it is even all round.
     */
    val toward: Vec2,
) {
    /** Brightness as one number, weighted as the eye weighs the three colours. */
    val level: Float get() = 0.2126f * red + 0.7152f * green + 0.0722f * blue

    /** The three channels as one vector. */
    val color: Vec3 get() = Vec3(red, green, blue)

    override fun toString(): String = "LightSample(level %.3f, toward %.3f, %.3f)".format(level, toward.x, toward.y)
}

/**
 * The light that arrives at every cell of a drawing, kept as eight parts by direction.
 *
 * @param bins the average arriving light per bin, `[(bin * height + y) * width + x] * 3 + channel`,
 *     where bin `2a` and `2a + 1` are the two halves of pass `a`: rightward, leftward, downward, upward
 * @param flows which way the light of each bin travels, weighted by its brightness:
 *     `[(bin * height + y) * width + x] * 2`, first along the pass and then away from its axis
 */
class LightField(val width: Int, val height: Int, val view: Rect, val bins: FloatArray, val flows: FloatArray) {

    /** The average over all directions, three channels per cell. */
    val mean: FloatArray by lazy {
        val n = width * height * 3
        FloatArray(n) { i -> var s = 0f; for (b in 0 until 8) s += bins[b * n + i]; s / 8 }
    }

    /** The light at a point of the drawing, from the cell that holds it; dark outside. */
    fun at(x: Number, y: Number): LightSample {
        val cx = floor((x.toDouble() - view.x) * width / view.w).toInt()
        val cy = floor((y.toDouble() - view.y) * height / view.h).toInt()
        if (cx !in 0 until width || cy !in 0 until height) return LightSample(0f, 0f, 0f, vec(0.0, 0.0))
        val i = (cy * width + cx) * 3
        var tx = 0f
        var ty = 0f
        for (b in 0 until 8) {
            val o = ((b * height + cy) * width + cx) * 2
            val along = flows[o]
            val aside = if (b % 2 == 0) flows[o + 1] else -flows[o + 1]
            when (b / 2) {
                0 -> { tx -= along; ty -= aside }
                1 -> { tx += along; ty -= aside }
                2 -> { tx -= aside; ty -= along }
                else -> { tx -= aside; ty += along }
            }
        }
        return LightSample(mean[i], mean[i + 1], mean[i + 2], vec(tx / 8, ty / 8))
    }

    /** The lit drawing as a picture: [scene]'s colours under this light, with [exposure] applied. */
    fun image(scene: LightScene, exposure: Number = 1): Img {
        val gain = exposure.toFloat()
        return Img(width, height, 3, FloatArray(width * height * 3) { i ->
            val v = scene.surface[i] * mean[i] + scene.emitted[i]
            (1f - exp(-v * gain)).coerceIn(0f, 1f).pow(1 / 2.2f)
        })
    }
}

/**
 * Lights [scene] on the CPU by sweeping, the same arithmetic [LitDrawing] runs on the GPU. A
 * 400 × 300 drawing takes some tens of milliseconds.
 *
 * @param directions how each 45° bin is cut
 * @param softness how many directions the light spreads over in crossing the drawing, which hides
 *     the steps between directions; 0 turns the blur off
 * @param bounces how many times light is sent on by the surfaces it falls on
 * @param frames how many sweeps to average, each between the directions of the others, as
 *     [LitDrawing.frames] does over time. Each costs a whole sweep; they replace the frame
 *     [directions] names
 * @param trace called with every direction's arriving light: pass, side (0 or 1), direction, column
 *     along the pass, row across it, and the three channels. Passes run on several threads.
 */
fun sweepLight(
    scene: LightScene,
    directions: SweepDirections = SweepDirections(8),
    softness: Double = 2.0,
    bounces: Int = 0,
    frames: Int = 1,
    trace: SweepTrace? = null,
): LightField {
    if (frames > 1) return averageLight(
        List(frames) { sweepLight(scene, SweepDirections(directions.perBin, directions.refinement, it, frames), softness, bounces, trace = trace) }
    )
    val w = scene.width
    val h = scene.height
    val n = w * h
    val packed = scene.packed()
    val source = packed.copyOfRange(n, 2 * n)
    var field = sweepOnce(scene, packed, source, directions, softness, trace)
    repeat(bounces) {
        for (i in 0 until n) source[i] = packLight(
            unpackLight(packed[n + i], 0) + unpackLight(packed[2 * n + i], 0) * field.mean[i * 3],
            unpackLight(packed[n + i], 1) + unpackLight(packed[2 * n + i], 1) * field.mean[i * 3 + 1],
            unpackLight(packed[n + i], 2) + unpackLight(packed[2 * n + i], 2) * field.mean[i * 3 + 2],
        )
        field = sweepOnce(scene, packed, source, directions, softness, trace)
    }
    return field
}

/** The average of several answers for the same drawing. */
internal fun averageLight(fields: List<LightField>): LightField {
    val f = fields.first()
    fun mean(of: (LightField) -> FloatArray): FloatArray {
        val out = FloatArray(of(f).size)
        for (field in fields) of(field).let { for (i in out.indices) out[i] += it[i] / fields.size }
        return out
    }
    return LightField(f.width, f.height, f.view, mean { it.bins }, mean { it.flows })
}

/** Receives the light [sweepLight] finds in every single direction. */
fun interface SweepTrace {
    fun arriving(pass: Int, side: Int, direction: Int, column: Int, row: Int, red: Float, green: Float, blue: Float)
}

private fun sweepOnce(scene: LightScene, packed: IntArray, source: IntArray, directions: SweepDirections, softness: Double, trace: SweepTrace?): LightField {
    val w = scene.width
    val h = scene.height
    val n = w * h
    val k = directions.perBin
    val exchange = angularExchange(softness, max(w, h))
    val out = FloatArray(8 * n * 3)
    val flows = FloatArray(8 * n * 2)
    val ambient = floatArrayOf(scene.ambient.x, scene.ambient.y, scene.ambient.z)
    IntStream.range(0, 4).parallel().forEach { pass ->
        val columns = if (pass < 2) w else h
        val rows = if (pass < 2) h else w
        fun cell(u: Int, v: Int) = when (pass) {
            0 -> v * w + u
            1 -> v * w + (w - 1 - u)
            2 -> u * w + v
            else -> (h - 1 - u) * w + v
        }
        // [side][direction][row][channel]; row -1 and `rows` read as the light from outside
        var line = FloatArray(2 * k * rows * 3) { ambient[it % 3] }
        var next = FloatArray(2 * k * rows * 3)
        for (u in 0 until columns) {
            if (u > 0 && u % SWEEP_BLOCK == 0 && exchange > 0f) {
                for (side in 0 until 2) for (d in 0 until k) for (i in 0 until rows * 3) {
                    val at = (side * k + d) * rows * 3 + i
                    val here = line[at]
                    var v = here
                    // the direction on the other side of the axis is the inner neighbour of direction 0
                    val inner = if (d > 0) at - rows * 3 else ((1 - side) * k) * rows * 3 + i
                    v += (line[inner] - here) * exchange * min(1f, directions.weights[max(d - 1, 0)] / directions.weights[d])
                    if (d < k - 1) v += (line[at + rows * 3] - here) * exchange * min(1f, directions.weights[d + 1] / directions.weights[d])
                    next[at] = v
                }
                val t = line; line = next; next = t
            }
            for (v in 0 until rows) {
                val c = cell(u, v)
                val s0 = unpackLight(packed[c], 0); val s1 = unpackLight(packed[c], 1); val s2 = unpackLight(packed[c], 2)
                val e0 = unpackLight(source[c], 0); val e1 = unpackLight(source[c], 1); val e2 = unpackLight(source[c], 2)
                val clear = packed[c] ushr 27 == 0
                for (side in 0 until 2) {
                    var m0 = 0f; var m1 = 0f; var m2 = 0f
                    var along = 0f; var aside = 0f
                    val from = if (side == 0) v - 1 else v + 1
                    for (d in 0 until k) {
                        val base = (side * k + d) * rows
                        val slope = directions.slopes[d]
                        val a = (base + v) * 3
                        val b = (base + from) * 3
                        val inside = from in 0 until rows
                        val i0 = line[a] * (1 - slope) + (if (inside) line[b] else ambient[0]) * slope
                        val i1 = line[a + 1] * (1 - slope) + (if (inside) line[b + 1] else ambient[1]) * slope
                        val i2 = line[a + 2] * (1 - slope) + (if (inside) line[b + 2] else ambient[2]) * slope
                        val weight = directions.weights[d]
                        m0 += i0 * weight; m1 += i1 * weight; m2 += i2 * weight
                        val ahead = (0.2126f * i0 + 0.7152f * i1 + 0.0722f * i2) * weight / directions.lengths[d]
                        along += ahead; aside += ahead * slope
                        trace?.arriving(pass, side, d, u, v, i0, i1, i2)
                        if (clear) {
                            next[a] = i0; next[a + 1] = i1; next[a + 2] = i2
                        } else {
                            val len = directions.lengths[d]
                            val t0 = 2f.pow(-s0 * len); val t1 = 2f.pow(-s1 * len); val t2 = 2f.pow(-s2 * len)
                            next[a] = i0 * t0 + e0 * (1 - t0)
                            next[a + 1] = i1 * t1 + e1 * (1 - t1)
                            next[a + 2] = i2 * t2 + e2 * (1 - t2)
                        }
                    }
                    val o = ((pass * 2 + side) * n + c) * 3
                    out[o] = m0; out[o + 1] = m1; out[o + 2] = m2
                    val f = ((pass * 2 + side) * n + c) * 2
                    flows[f] = along; flows[f + 1] = aside
                }
            }
            val t = line; line = next; next = t
        }
    }
    return LightField(w, h, scene.view, out, flows)
}

/**
 * The average light at one cell of [scene] found the slow way: [rays] rays walked outward from its
 * centre, cell by cell, until they leave the drawing or are stopped. Nothing is interpolated, so
 * this is the answer the sweeps approximate. No bounces.
 */
fun referenceLight(scene: LightScene, x: Int, y: Int, rays: Int = 2048): Vec3 = referenceLight(scene, scene.packed(), x, y, rays)

internal fun referenceLight(scene: LightScene, packed: IntArray, x: Int, y: Int, rays: Int): Vec3 {
    val w = scene.width
    val h = scene.height
    val n = w * h
    val sum = DoubleArray(3)
    val amb = scene.ambient
    val t = DoubleArray(3)
    for (r in 0 until rays) {
        val a = 2 * PI * (r + 0.5) / rays
        val dx = cos(a)
        val dy = sin(a)
        val stepX = if (dx > 0) 1 else -1
        val stepY = if (dy > 0) 1 else -1
        val perX = 1 / max(abs(dx), 1e-12)
        val perY = 1 / max(abs(dy), 1e-12)
        var toX = perX / 2
        var toY = perY / 2
        var cx = x
        var cy = y
        var at = 0.0
        t.fill(1.0)
        var first = true
        while (true) {
            val leave = min(toX, toY)
            if (!first) {
                val i = cy * w + cx
                if (packed[i] ushr 27 != 0) for (c in 0 until 3) {
                    val dim = 2.0.pow(-unpackLight(packed[i], c) * (leave - at))
                    sum[c] += t[c] * (1 - dim) * unpackLight(packed[n + i], c)
                    t[c] *= dim
                }
                if (max(t[0], max(t[1], t[2])) < 1e-5) break
            }
            first = false
            at = leave
            if (toX < toY) { cx += stepX; toX += perX } else { cy += stepY; toY += perY }
            if (cx !in 0 until w || cy !in 0 until h) {
                sum[0] += t[0] * amb.x; sum[1] += t[1] * amb.y; sum[2] += t[2] * amb.z
                break
            }
        }
    }
    return vec(sum[0] / rays, sum[1] / rays, sum[2] / rays)
}
