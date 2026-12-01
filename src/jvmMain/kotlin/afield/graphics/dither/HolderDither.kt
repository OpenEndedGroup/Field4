@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.dither

import afield.geometry.path.FLine
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
Hölder dither, after Ergun Akleman, "Hölder Dither: Free-Form Artistic Dithering Using Generalized
Means", arXiv:2611.39169 (CC-BY-4.0). The equation numbers below are the paper's.

A pencil is a family of equally spaced parallel lines. Its function g_i is the triangle wave of the
signed distance along its normal, 0 on a line and 1 halfway between two (Eq. 3). Several pencils are
combined with the Hölder (power) mean H_p (Eq. 2), and a pixel is white where the image is brighter
than the combined value (Eq. 1). Ink therefore grows outward from where g is largest, halfway between
lines. High p tends to the maximum, so ink follows every pencil's midlines (crosshatching); low p
tends to the minimum, so ink appears only where all pencils are far from their lines: isolated dots.
*/

/**
 * One pencil of parallel lines in image pixels.
 *
 * @param angle direction of the lines' normal, in radians; the lines themselves run at `angle + π/2`
 * @param spacing distance between neighbouring lines, in pixels
 * @param phase shift of the lines along the normal, in periods (0..1)
 */
data class Pencil(val angle: Double, val spacing: Double, val phase: Double = 0.0) {
    /** g_i(x, y): 0 on a line, 1 halfway between two, Eq. 3. */
    fun at(x: Double, y: Double): Double =
        HolderDither.triangle((cos(angle) * x + sin(angle) * y) / spacing - phase)
}

/**
 * A grey image as numbers in 0..1 (0 black, 1 white), row by row from the top-left pixel.
 *
 * @param width pixels across
 * @param height pixels down
 * @param values `width * height` intensities
 */
class Tone(val width: Int, val height: Int, val values: DoubleArray) {
    init {
        require(values.size == width * height) { "Tone needs width*height values" }
    }

    /** The intensity at pixel ([x], [y]), clamped to the image edge. */
    operator fun get(x: Int, y: Int): Double = values[y.coerceIn(0, height - 1) * width + x.coerceIn(0, width - 1)]

    /** The intensity at a point in pixel coordinates, nearest pixel. */
    fun at(x: Double, y: Double): Double = get(floor(x).toInt(), floor(y).toInt())

    /**
     * A box blur of [radius] pixels, run twice in each direction. Use it on the tone you pick
     * orientations from, so per-pixel noise does not turn the pencils.
     */
    fun blur(radius: Int): Tone {
        if (radius <= 0) return this
        var current = values
        repeat(2) {
            for (horizontal in listOf(true, false)) {
                val source = current
                current = DoubleArray(source.size) {
                    val x = it % width
                    val y = it / width
                    var sum = 0.0
                    for (d in -radius..radius) {
                        sum += if (horizontal) source[y * width + (x + d).coerceIn(0, width - 1)]
                        else source[(y + d).coerceIn(0, height - 1) * width + x]
                    }
                    sum / (2 * radius + 1)
                }
            }
        }
        return Tone(width, height, current)
    }

    /** A new tone with [f] applied to every intensity, for a tone curve before dithering. */
    fun map(f: (Double) -> Double): Tone = Tone(width, height, DoubleArray(values.size) { f(values[it]) })

    companion object {
        /** A tone filled by [f], called with each pixel's column and row. */
        fun of(width: Int, height: Int, f: (Int, Int) -> Double) =
            Tone(width, height, DoubleArray(width * height) { f(it % width, it / width) })
    }
}

/**
 * An RGB image as three [Tone]s.
 *
 * @param red red channel, 0..1
 * @param green green channel, 0..1
 * @param blue blue channel, 0..1
 */
class RgbTone(val red: Tone, val green: Tone, val blue: Tone) {
    val width get() = red.width
    val height get() = red.height

    /** The paper's monochrome intensity, 0.33 r + 0.33 g + 0.34 b. */
    fun grey(): Tone = Tone(width, height, DoubleArray(width * height) {
        0.33 * red.values[it] + 0.33 * green.values[it] + 0.34 * blue.values[it]
    })

    companion object {
        /** Reads a PNG/JPEG and scales it to [width] pixels across (aspect kept), with plain averaging. */
        fun load(file: String, width: Int = 0): RgbTone {
            val image = ImageIO.read(File(file)) ?: error("can't read image $file")
            val w = if (width > 0) width else image.width
            val h = max(1, (image.height.toDouble() * w / image.width).toInt())
            val channels = Array(3) { DoubleArray(w * h) }
            for (y in 0 until h) for (x in 0 until w) {
                // Average the source pixels that fall in this output pixel.
                val x0 = x * image.width / w
                val x1 = max(x0 + 1, (x + 1) * image.width / w)
                val y0 = y * image.height / h
                val y1 = max(y0 + 1, (y + 1) * image.height / h)
                var r = 0.0
                var g = 0.0
                var b = 0.0
                for (sy in y0 until y1) for (sx in x0 until x1) {
                    val c = image.getRGB(sx, sy)
                    r += (c shr 16 and 255) / 255.0
                    g += (c shr 8 and 255) / 255.0
                    b += (c and 255) / 255.0
                }
                val n = ((x1 - x0) * (y1 - y0)).toDouble()
                channels[0][y * w + x] = r / n
                channels[1][y * w + x] = g / n
                channels[2][y * w + x] = b / n
            }
            return RgbTone(Tone(w, h, channels[0]), Tone(w, h, channels[1]), Tone(w, h, channels[2]))
        }
    }
}

/** Hölder dither: the dithering function, raster dithering in grey and colour, and vector hatching. */
object HolderDither {
    /** M(t) = 2|t − ⌊t + ½⌋|, the period-one triangle wave that is 0 at integers. */
    fun triangle(t: Double): Double = 2 * abs(t - floor(t + 0.5))

    /**
     * The Hölder mean of [values] (each in 0..1) with exponent [p], Eq. 2.
     *
     * p = 1 is the arithmetic mean, −1 harmonic, 0 geometric; p → ±∞ tends to max/min. For p ≤ 0
     * the mean is 0 as soon as any value is 0, so every pencil's lines stay paper-white.
     */
    fun holderMean(values: DoubleArray, p: Double): Double {
        val n = values.size
        require(n > 0) { "holderMean needs at least one value" }
        if (p <= 0 && values.any { it <= 0.0 }) return 0.0
        if (p == 0.0) return exp(values.sumOf { ln(it) } / n)
        if (p == Double.POSITIVE_INFINITY) return values.max()
        if (p == Double.NEGATIVE_INFINITY) return values.min()
        return (values.sumOf { it.pow(p) } / n).pow(1 / p)
    }

    /** g(x, y) = H_p(g_0, …, g_{N−1}): the dithering function of [pencils] at one point. */
    fun value(x: Double, y: Double, pencils: List<Pencil>, p: Double): Double =
        holderMean(DoubleArray(pencils.size) { pencils[it].at(x, y) }, p)

    /**
     * [count] pencils, the first with its lines at [angle] (radians), the rest turned by π/count
     * each — the paper's arrangement. Every pencil has the same [spacing] in pixels.
     */
    fun pencils(count: Int, angle: Double = PI / 4, spacing: Double = 8.0): List<Pencil> =
        List(count) { Pencil(angle + PI / 2 + it * PI / count, spacing) }

    /**
     * Dithers [tone]: true (white) where the intensity is above g, Eq. 1.
     *
     * @param pencilsAt the pencils at each pixel; a constant list gives the stationary dither, a
     *   per-pixel one (for example [gradientPencils]) lets the lines follow the picture
     */
    fun dither(tone: Tone, p: Double, pencilsAt: (Int, Int) -> List<Pencil>): BooleanArray =
        BooleanArray(tone.width * tone.height) {
            val x = it % tone.width
            val y = it / tone.width
            tone.values[it] > value(x + 0.5, y + 0.5, pencilsAt(x, y), p)
        }

    /** [dither] with the same pencils everywhere. */
    fun dither(tone: Tone, p: Double, pencils: List<Pencil>): BooleanArray = dither(tone, p) { _, _ -> pencils }

    /** A dithered result as opaque ARGB pixels, [ink] where false and [paper] where true. */
    fun toArgb(bits: BooleanArray, ink: Int = 0xff000000.toInt(), paper: Int = 0xffffffff.toInt()): IntArray =
        IntArray(bits.size) { if (bits[it]) paper else ink }

    /**
     * Colour Hölder dither (Sec. 4.4): each channel is compared against the same geometric function.
     * Green and blue sample it [channelOffset] pixels further along x and y, so the three channels'
     * lines interleave instead of landing on each other. Returns opaque ARGB pixels.
     */
    fun ditherRgb(
        image: RgbTone,
        p: Double,
        channelOffset: Double = 0.0,
        pencilsAt: (Int, Int) -> List<Pencil>,
    ): IntArray = IntArray(image.width * image.height) {
        val x = it % image.width
        val y = it / image.width
        val pencils = pencilsAt(x, y)
        var argb = 0xff000000.toInt()
        for ((c, channel) in listOf(image.red, image.green, image.blue).withIndex()) {
            val o = c * channelOffset
            if (channel.values[it] > value(x + 0.5 + o, y + 0.5 + o, pencils, p)) argb = argb or (255 shl (16 - 8 * c))
        }
        argb
    }

    /** [ditherRgb] with the same pencils everywhere. */
    fun ditherRgb(image: RgbTone, p: Double, pencils: List<Pencil>, channelOffset: Double = 0.0): IntArray =
        ditherRgb(image, p, channelOffset) { _, _ -> pencils }

    /**
     * The paper's piecewise-stationary orientation (Sec. 4.1): for each pixel, the one of
     * [directions] candidate angles over 0..π with the largest contrast
     * C_k = s(x − 0.1 R v_k) − s(x + R v_k), where s is [tone] and R is [radius] pixels.
     * Returns the chosen candidate index per pixel. Where no direction reaches [minContrast] the
     * picture is flat (or only noisy), and candidate 0 is kept so flat areas hatch evenly.
     */
    fun orientation(tone: Tone, directions: Int = 8, radius: Double = 6.0, minContrast: Double = 0.0): IntArray =
        IntArray(tone.width * tone.height) {
            val x = it % tone.width + 0.5
            val y = it / tone.width + 0.5
            var best = 0
            var bestContrast = -1.0
            for (k in 0 until directions) {
                val a = k * PI / directions
                val vx = cos(a)
                val vy = sin(a)
                val c = abs(tone.at(x - 0.1 * radius * vx, y - 0.1 * radius * vy) - tone.at(x + radius * vx, y + radius * vy))
                if (c > bestContrast) {
                    bestContrast = c
                    best = k
                }
            }
            if (bestContrast < minContrast) 0 else best
        }

    /**
     * Candidate pencil sets, one per orientation of [orientation]: set k has [count] pencils whose
     * first normal is candidate direction k, so the first pencil's lines run across the edge.
     */
    fun candidatePencils(count: Int, directions: Int = 8, spacing: Double = 8.0): List<List<Pencil>> =
        List(directions) { k -> List(count) { Pencil(k * PI / directions + it * PI / count, spacing) } }

    /**
     * Per-pixel pencils that follow the picture: [orientation] picks a candidate from
     * [candidatePencils] for every pixel. Pass the result to [dither] or [ditherRgb].
     */
    fun gradientPencils(
        tone: Tone,
        count: Int,
        spacing: Double = 8.0,
        directions: Int = 8,
        radius: Double = 6.0,
        minContrast: Double = 0.0,
    ): (Int, Int) -> List<Pencil> {
        val chosen = orientation(tone, directions, radius, minContrast)
        val sets = candidatePencils(count, directions, spacing)
        return { x, y -> sets[chosen[y.coerceIn(0, tone.height - 1) * tone.width + x.coerceIn(0, tone.width - 1)]] }
    }

    /**
     * Lays equally sized ARGB [panels] of [width] × [height] out in a grid of [columns], [gap] pixels
     * of white apart, for showing several results in one image. Returns the pixels and their size.
     */
    fun montage(panels: List<IntArray>, width: Int, height: Int, columns: Int = panels.size, gap: Int = 8): Triple<IntArray, Int, Int> {
        val rows = (panels.size + columns - 1) / columns
        val w = columns * width + (columns - 1) * gap
        val h = rows * height + (rows - 1) * gap
        val out = IntArray(w * h) { 0xffffffff.toInt() }
        for ((i, panel) in panels.withIndex()) {
            val ox = (i % columns) * (width + gap)
            val oy = (i / columns) * (height + gap)
            for (y in 0 until height) System.arraycopy(panel, y * width, out, (oy + y) * w + ox, width)
        }
        return Triple(out, w, h)
    }

    /** The fraction of pixels that are ink (false) in a [dither] result. */
    fun inkFraction(bits: BooleanArray): Double = bits.count { !it }.toDouble() / bits.size

    /**
     * Vector hatching for a plotter: walks the midline of every pencil (halfway between its lines,
     * where g_i = 1 and the raster's ink is centred) across [tone] and keeps the stretches where the
     * dither is ink, f ≤ g. At high p g is 1 on every midline, so each is drawn wherever the tone is
     * below 1; as p falls the strokes shorten to dashes and then to dots at the pencils' crossings,
     * as in the raster. Coordinates are image pixels, y down.
     *
     * @param candidates pencil sets; [choose] says which set owns each pixel (0 when there is one)
     * @param step sampling distance along a line, in pixels
     * @param minLength stretches shorter than this many pixels are dropped (a pen can't draw them)
     * @return one FLine per pencil index, each holding many separate strokes
     */
    fun hatch(
        tone: Tone,
        p: Double,
        candidates: List<List<Pencil>>,
        choose: (Int, Int) -> Int = { _, _ -> 0 },
        step: Double = 0.5,
        minLength: Double = 1.0,
    ): List<FLine> {
        val count = candidates.maxOf { it.size }
        val strokes = List(count) { FLine() }
        val diagonal = hypot(tone.width.toDouble(), tone.height.toDouble())
        for ((k, pencils) in candidates.withIndex()) {
            for ((i, pencil) in pencils.withIndex()) {
                val nx = cos(pencil.angle)
                val ny = sin(pencil.angle)
                // Midlines are n·x = (m + ½ + phase) spacing; cover every m whose line can cross the image.
                val mRange = floor(-diagonal / pencil.spacing).toInt()..(diagonal / pencil.spacing).toInt() + 1
                for (m in mRange) {
                    val offset = (m + 0.5 + pencil.phase) * pencil.spacing
                    var runStart: Pair<Double, Double>? = null
                    var last: Pair<Double, Double>? = null
                    fun flush() {
                        val s = runStart
                        val e = last
                        if (s != null && e != null && hypot(e.first - s.first, e.second - s.second) >= minLength) {
                            strokes[i].moveTo(s.first, s.second).lineTo(e.first, e.second)
                        }
                        runStart = null
                    }
                    var t = -diagonal
                    while (t <= diagonal) {
                        val x = nx * offset - ny * t
                        val y = ny * offset + nx * t
                        val inside = x >= 0 && y >= 0 && x < tone.width && y < tone.height
                        val ink = inside && choose(x.toInt(), y.toInt()) == k && tone.at(x, y) <= value(x, y, pencils, p)
                        if (ink) {
                            if (runStart == null) runStart = x to y
                            last = x to y
                        } else flush()
                        t += step
                    }
                    flush()
                }
            }
        }
        return strokes
    }

    /** [hatch] with one pencil set everywhere. */
    fun hatch(tone: Tone, p: Double, pencils: List<Pencil>, step: Double = 0.5, minLength: Double = 1.0): List<FLine> =
        hatch(tone, p, listOf(pencils), step = step, minLength = minLength)

    /** Total drawn length of [hatch] output, in pixels. */
    fun length(lines: List<FLine>): Double {
        var total = 0.0
        for (line in lines) {
            var px = 0.0
            var py = 0.0
            for (node in line.nodes) {
                val x = node.to.x.toDouble()
                val y = node.to.y.toDouble()
                if (node !is FLine.MoveTo) total += sqrt((x - px) * (x - px) + (y - py) * (y - py))
                px = x
                py = y
            }
        }
        return total
    }
}
