@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.dither

import afield.geometry.path.FLine
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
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

/*
Single-pencil engraving, oriented pencils and CMYK.

The paper's locally adaptive dither (Sec. 4.1-4.2, Figs 18a/b) keeps every pencil straight and only
picks, per pixel, which of K straight pencils applies: k* = argmax |C_k| over K directions. Each
region is then a piece of one stationary pencil, so stroke widths stay exact, (1 - f) T. Sec. 5.2-5.3
shows why the obvious alternative, a continuously varying normal n(x) in n(x)·(x - p), distorts
widths: |grad F| is no longer 1 and a band of half-width eps comes out about 2 eps / |grad F| wide.

Beyond the paper, this file adds a structure-tensor orientation (a smoother estimate of the same
axis), Jobard-Lefer evenly spaced streamlines through it, and an engraving raster and plotter output
built on those streamlines, where lines really bend with the form and tone sets their width.
*/

/**
 * A per-pixel axis: the direction, in radians, of each pixel's pencil normal. Axial, so θ and θ + π
 * are the same. A normal along the image gradient gives lines along the tangent, which is how an
 * engraver follows a form.
 *
 * @param width pixels across
 * @param height pixels down
 * @param normals `width * height` angles, row by row
 */
class OrientationField(val width: Int, val height: Int, val normals: DoubleArray) {
    init {
        require(normals.size == width * height) { "OrientationField needs width*height angles" }
    }

    /** The normal angle at pixel ([x], [y]), clamped to the edge. */
    operator fun get(x: Int, y: Int): Double = normals[y.coerceIn(0, height - 1) * width + x.coerceIn(0, width - 1)]

    /** Every normal turned by [offset] radians; π/2 swaps lines along the tangent for lines along the gradient. */
    fun rotated(offset: Double) = OrientationField(width, height, DoubleArray(normals.size) { normals[it] + offset })

    /**
     * Every normal snapped to the nearest of [directions] axes k π / directions. Each region is then
     * one stationary pencil, so stroke widths stay exact; this is what the paper's k* rule gives.
     */
    fun quantized(directions: Int): OrientationField {
        val step = PI / directions
        return OrientationField(width, height, DoubleArray(normals.size) { floor(normals[it] / step + 0.5) * step })
    }

    /**
     * The unit vector along the lines (the normal turned by π/2) at a point, interpolated between
     * pixels in doubled-angle form so θ and θ + π average correctly.
     */
    fun tangent(x: Double, y: Double): Pair<Double, Double> {
        val fx = x - 0.5
        val fy = y - 0.5
        val x0 = floor(fx).toInt()
        val y0 = floor(fy).toInt()
        val tx = fx - x0
        val ty = fy - y0
        var c = 0.0
        var s = 0.0
        for (dy in 0..1) for (dx in 0..1) {
            val weight = (if (dx == 0) 1 - tx else tx) * (if (dy == 0) 1 - ty else ty)
            val a = 2 * get(x0 + dx, y0 + dy)
            c += weight * cos(a)
            s += weight * sin(a)
        }
        val normal = 0.5 * atan2(s, c)
        return cos(normal + PI / 2) to sin(normal + PI / 2)
    }

    /**
     * Per-pixel pencils for [HolderDither.dither]: [count] pencils of [spacing] pixels, the first
     * with its normal along this field turned by [offset], the rest π/count further on each.
     */
    fun pencils(spacing: Double, count: Int = 1, offset: Double = 0.0): (Int, Int) -> List<Pencil> =
        { x, y -> List(count) { Pencil(get(x, y) + offset + it * PI / count, spacing) } }
}

/** A printing ink, its colour on white paper and its classic halftone screen angle. */
enum class Ink(val argb: Int, val screenAngle: Double) {
    CYAN(0xff00aeef.toInt(), 15 * PI / 180),
    MAGENTA(0xffec008c.toInt(), 75 * PI / 180),
    YELLOW(0xfffff200.toInt(), 0.0),
    BLACK(0xff231f20.toInt(), 45 * PI / 180),
}

/**
 * An image as ink coverage, 0 (paper) to 1 (solid ink), for cyan, magenta, yellow and black.
 *
 * @param cyan cyan coverage
 * @param magenta magenta coverage
 * @param yellow yellow coverage
 * @param black black coverage
 */
class CmykTone(val cyan: Tone, val magenta: Tone, val yellow: Tone, val black: Tone) {
    val width get() = cyan.width
    val height get() = cyan.height

    /** The coverage of one [ink]. */
    operator fun get(ink: Ink): Tone = when (ink) {
        Ink.CYAN -> cyan
        Ink.MAGENTA -> magenta
        Ink.YELLOW -> yellow
        Ink.BLACK -> black
    }

    /**
     * An ink's coverage as a [Tone] to dither, 1 − coverage, so the usual rule (paper where the tone
     * is above g) prints this ink where it is wanted.
     */
    fun lightness(ink: Ink): Tone = this[ink].map { 1 - it }

    companion object {
        /**
         * Separates [image] into inks. Black generation takes [blackGeneration] (0..1) of the grey
         * component, min(c, m, y), into black; under-colour removal then takes that black back out of
         * cyan, magenta and yellow, (c − k) / (1 − k), so the colour inks are not printed under it.
         */
        fun from(image: RgbTone, blackGeneration: Double = 1.0): CmykTone {
            val n = image.width * image.height
            val out = Array(4) { DoubleArray(n) }
            for (i in 0 until n) {
                val c = 1 - image.red.values[i]
                val m = 1 - image.green.values[i]
                val y = 1 - image.blue.values[i]
                val k = (blackGeneration * minOf(c, m, y)).coerceIn(0.0, 1.0)
                val rest = 1 - k
                out[0][i] = if (rest > 1e-9) ((c - k) / rest).coerceIn(0.0, 1.0) else 0.0
                out[1][i] = if (rest > 1e-9) ((m - k) / rest).coerceIn(0.0, 1.0) else 0.0
                out[2][i] = if (rest > 1e-9) ((y - k) / rest).coerceIn(0.0, 1.0) else 0.0
                out[3][i] = k
            }
            val w = image.width
            val h = image.height
            return CmykTone(Tone(w, h, out[0]), Tone(w, h, out[1]), Tone(w, h, out[2]), Tone(w, h, out[3]))
        }
    }
}

/** Oriented single-pencil engraving, streamline hatching, CMYK separations and multilevel layers. */
object HolderEngraving {
    /**
     * The paper's orientation estimate, Eq. 5: of [directions] candidates φ_k = 2πk/K over the full
     * circle, the one whose asymmetric contrast C_k = s(x − 0.1 R v_k) − s(x + R v_k) is largest in
     * magnitude, R = [radius] pixels. The paper smooths its guide with mipmaps; blur [guide] with
     * [Tone.blur] first. Ties keep the first candidate, so a flat area takes direction 0.
     * Returns the gradient axis as a normal, so a pencil on it has lines along the tangent (Fig. 18a).
     */
    fun paperOrientation(guide: Tone, directions: Int = 30, radius: Double = 6.0): OrientationField =
        OrientationField(guide.width, guide.height, DoubleArray(guide.width * guide.height) {
            val x = it % guide.width + 0.5
            val y = it / guide.width + 0.5
            var best = 0.0
            var bestContrast = 0.0
            for (k in 0 until directions) {
                val a = 2 * PI * k / directions
                val vx = cos(a)
                val vy = sin(a)
                val c = abs(guide.at(x - 0.1 * radius * vx, y - 0.1 * radius * vy) - guide.at(x + radius * vx, y + radius * vy))
                if (c > bestContrast) {
                    bestContrast = c
                    best = a
                }
            }
            best
        })

    /**
     * A smoother gradient axis than [paperOrientation], not in the paper: the dominant eigenvector of
     * the structure tensor, the outer product of the gradient averaged over [tensorRadius] pixels.
     * Averaging the tensor rather than the angle lets opposite gradients on either side of a ridge
     * agree, and the axis turns continuously. The gradient is taken after a [gradientBlur]-pixel blur.
     * [bias] adds a constant tensor along [biasNormal] (π/2: horizontal lines) so that flat areas,
     * where the gradient is only grain, settle into one steady direction, as an engraver's background
     * does; it is in squared tone per pixel, so around 1e-4 affects only nearly flat areas.
     */
    fun structureTensorOrientation(
        tone: Tone,
        gradientBlur: Int = 1,
        tensorRadius: Int = 6,
        bias: Double = 0.0,
        biasNormal: Double = PI / 2,
    ): OrientationField {
        val s = tone.blur(gradientBlur)
        val w = tone.width
        val h = tone.height
        val xx = DoubleArray(w * h)
        val xy = DoubleArray(w * h)
        val yy = DoubleArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val gx = (s[x + 1, y] - s[x - 1, y]) / 2
            val gy = (s[x, y + 1] - s[x, y - 1]) / 2
            xx[y * w + x] = gx * gx + bias * cos(biasNormal) * cos(biasNormal)
            xy[y * w + x] = gx * gy + bias * cos(biasNormal) * sin(biasNormal)
            yy[y * w + x] = gy * gy + bias * sin(biasNormal) * sin(biasNormal)
        }
        val bxx = Tone(w, h, xx).blur(tensorRadius).values
        val bxy = Tone(w, h, xy).blur(tensorRadius).values
        val byy = Tone(w, h, yy).blur(tensorRadius).values
        return OrientationField(w, h, DoubleArray(w * h) { 0.5 * atan2(2 * bxy[it], bxx[it] - byy[it]) })
    }

    /**
     * Evenly spaced streamlines along the lines of [field] (Jobard and Lefer, 1997), [spacing] pixels
     * apart: each is traced both ways from a seed with midpoint steps of [step] pixels, and stops at
     * the image edge, after [maxLength] pixels, or within [testRatio] × spacing of a line already drawn.
     * New seeds are tried a spacing to either side of every accepted line, then on a grid to fill
     * gaps. Lines shorter than [minLength] are dropped. Each FLine is one polyline in image pixels, y down.
     */
    fun streamlines(
        field: OrientationField,
        spacing: Double,
        step: Double = 0.5,
        testRatio: Double = 0.5,
        minLength: Double = spacing,
        maxLength: Double = 4.0 * (field.width + field.height),
    ): List<FLine> {
        val w = field.width
        val h = field.height
        val gw = (w / spacing).toInt() + 1
        val gh = (h / spacing).toInt() + 1
        val grid = Array(gw * gh) { ArrayList<Double>() }
        fun near(x: Double, y: Double, d: Double): Boolean {
            val cx = (x / spacing).toInt()
            val cy = (y / spacing).toInt()
            val r = (d / spacing).toInt() + 1
            for (j in cy - r..cy + r) for (i in cx - r..cx + r) {
                if (i < 0 || j < 0 || i >= gw || j >= gh) continue
                val cell = grid[j * gw + i]
                var k = 0
                while (k < cell.size) {
                    val dx = cell[k] - x
                    val dy = cell[k + 1] - y
                    if (dx * dx + dy * dy < d * d) return true
                    k += 2
                }
            }
            return false
        }
        fun inside(x: Double, y: Double) = x >= 0 && y >= 0 && x < w && y < h
        fun aligned(x: Double, y: Double, px: Double, py: Double): Pair<Double, Double> {
            val (tx, ty) = field.tangent(x, y)
            return if (tx * px + ty * py < 0) -tx to -ty else tx to ty
        }
        fun trace(sx: Double, sy: Double, sign: Double): List<Pair<Double, Double>> {
            val out = ArrayList<Pair<Double, Double>>()
            val (tx, ty) = field.tangent(sx, sy)
            var dx = tx * sign
            var dy = ty * sign
            var x = sx
            var y = sy
            var travelled = 0.0
            while (travelled < maxLength / 2) {
                val (ax, ay) = aligned(x, y, dx, dy)
                val (bx, by) = aligned(x + ax * step / 2, y + ay * step / 2, ax, ay)
                val nx = x + bx * step
                val ny = y + by * step
                if (!inside(nx, ny) || near(nx, ny, testRatio * spacing)) break
                x = nx
                y = ny
                dx = bx
                dy = by
                travelled += step
                out += x to y
            }
            return out
        }
        val lines = ArrayList<FLine>()
        val seeds = ArrayDeque<Pair<Double, Double>>()
        fun accept(points: List<Pair<Double, Double>>) {
            val line = FLine()
            for ((i, pt) in points.withIndex()) {
                if (i == 0) line.moveTo(pt.first, pt.second) else line.lineTo(pt.first, pt.second)
                val cell = grid[(pt.second / spacing).toInt() * gw + (pt.first / spacing).toInt()]
                cell += pt.first
                cell += pt.second
            }
            lines += line
            // New seeds a spacing to either side, every spacing along the line.
            var since = 0.0
            for (i in 1 until points.size) {
                since += step
                if (since < spacing) continue
                since = 0.0
                val (px, py) = points[i]
                val tx = px - points[i - 1].first
                val ty = py - points[i - 1].second
                val l = hypot(tx, ty)
                if (l <= 0) continue
                seeds += (px - ty / l * spacing) to (py + tx / l * spacing)
                seeds += (px + ty / l * spacing) to (py - tx / l * spacing)
            }
        }
        fun tryAt(x: Double, y: Double) {
            if (!inside(x, y) || near(x, y, 0.9 * spacing)) return
            val points = trace(x, y, -1.0).asReversed() + listOf(x to y) + trace(x, y, 1.0)
            if ((points.size - 1) * step >= minLength) accept(points)
        }
        val gridStep = spacing / 2
        var gy = gridStep / 2
        while (gy < h) {
            var gx = gridStep / 2
            while (gx < w) {
                tryAt(gx, gy)
                while (seeds.isNotEmpty()) {
                    val (x, y) = seeds.removeFirst()
                    tryAt(x, y)
                }
                gx += gridStep
            }
            gy += gridStep
        }
        return lines
    }

    /** The points of [line], one list per MoveTo-started stroke. */
    private fun strokes(line: FLine): List<List<Pair<Double, Double>>> {
        val out = ArrayList<MutableList<Pair<Double, Double>>>()
        for (node in line.nodes) {
            if (node is FLine.MoveTo || out.isEmpty()) out += ArrayList<Pair<Double, Double>>()
            out.last() += node.to.x.toDouble() to node.to.y.toDouble()
        }
        return out
    }

    /**
     * An engraving raster from [lines] (typically [streamlines] [spacing] apart): each line is inked
     * with width (1 − f) × spacing, f the tone under it, as a single stationary pencil would be, so
     * lines swell in the shadows and thin out to nothing in the highlights. Returns `true` for paper.
     */
    fun engrave(tone: Tone, lines: List<FLine>, spacing: Double): BooleanArray {
        val w = tone.width
        val paper = BooleanArray(w * tone.height) { true }
        fun stamp(x: Double, y: Double) {
            val r = (1 - tone.at(x, y)).coerceIn(0.0, 1.0) * spacing / 2
            if (r <= 0.0) return
            val ri = r.toInt() + 1
            val cx = floor(x).toInt()
            val cy = floor(y).toInt()
            for (j in cy - ri..cy + ri) for (i in cx - ri..cx + ri) {
                if (i < 0 || j < 0 || i >= w || j >= tone.height) continue
                val dx = i + 0.5 - x
                val dy = j + 0.5 - y
                if (dx * dx + dy * dy <= r * r) paper[j * w + i] = false
            }
        }
        for (line in lines) for (stroke in strokes(line)) {
            for (i in 0 until stroke.size - 1) {
                val (ax, ay) = stroke[i]
                val (bx, by) = stroke[i + 1]
                val n = (hypot(bx - ax, by - ay) / 0.5).toInt() + 1
                for (s in 0..n) stamp(ax + (bx - ax) * s / n, ay + (by - ay) * s / n)
            }
        }
        return paper
    }

    /**
     * Plotter strokes that carry the engraving's tone with a pen of fixed width: along each of
     * [lines] the wanted width is (1 − f) × [spacing]. Where it reaches [minWidth] the centreline is
     * drawn, and parallel passes [penWidth] apart are added on either side while the width allows,
     * so a shadow becomes a wider band of the same bending line. Returns one FLine of strokes.
     */
    fun engraveLines(tone: Tone, lines: List<FLine>, spacing: Double, penWidth: Double, minWidth: Double = penWidth / 2): FLine {
        val out = FLine()
        val maxPass = (spacing / penWidth).toInt()
        for (line in lines) for (stroke in strokes(line)) {
            if (stroke.size < 2) continue
            val raw = DoubleArray(stroke.size) { (1 - tone.at(stroke[it].first, stroke[it].second)).coerceIn(0.0, 1.0) * spacing }
            // Widths averaged over about a spacing along the line, so passes start and stop cleanly
            // instead of flickering on pixel noise.
            val half = 4
            val widths = DoubleArray(stroke.size) { i ->
                var sum = 0.0
                var n = 0
                for (k in maxOf(0, i - half)..minOf(stroke.size - 1, i + half)) {
                    sum += raw[k]
                    n++
                }
                sum / n
            }
            for (j in -maxPass..maxPass) {
                var drawing = false
                for (i in stroke.indices) {
                    val on = if (j == 0) widths[i] >= minWidth else (2 * abs(j) + 1) * penWidth <= widths[i] + penWidth / 2
                    if (!on) {
                        drawing = false
                        continue
                    }
                    val a = stroke[maxOf(0, i - 1)]
                    val b = stroke[minOf(stroke.size - 1, i + 1)]
                    val tx = b.first - a.first
                    val ty = b.second - a.second
                    val l = hypot(tx, ty).takeIf { it > 0 } ?: 1.0
                    val x = stroke[i].first - ty / l * j * penWidth
                    val y = stroke[i].second + tx / l * j * penWidth
                    if (drawing) out.lineTo(x, y) else out.moveTo(x, y)
                    drawing = true
                }
            }
        }
        return out
    }

    /** One stationary halftone screen per ink: [count] pencils [spacing] pixels apart, lines at the ink's screen angle. */
    fun screens(spacing: Double, count: Int = 2, angles: (Ink) -> Double = { it.screenAngle }): (Ink, Int, Int) -> List<Pencil> {
        val sets = Ink.entries.associateWith { HolderDither.pencils(count, angles(it), spacing) }
        return { ink, _, _ -> sets.getValue(ink) }
    }

    /**
     * One oriented screen per ink: [count] pencils following [field], each ink's turned by its screen
     * angle (or [angles]), so the four inks' lines cross instead of landing on one another.
     */
    fun orientedScreens(
        field: OrientationField,
        spacing: Double,
        count: Int = 1,
        angles: (Ink) -> Double = { it.screenAngle },
    ): (Ink, Int, Int) -> List<Pencil> {
        val sets = Ink.entries.associateWith { field.pencils(spacing, count, angles(it)) }
        return { ink, x, y -> sets.getValue(ink)(x, y) }
    }

    /**
     * Subtractive CMYK Hölder dither: each ink of [image] is dithered against its own pencils
     * ([screens] or [orientedScreens]), ink where its coverage reaches g, and the inks are
     * multiplied together on white paper, as overprinted transparent inks are. Returns ARGB pixels.
     */
    fun ditherCmyk(image: CmykTone, p: Double, pencilsAt: (Ink, Int, Int) -> List<Pencil>): IntArray {
        val masks = Ink.entries.associateWith { ink -> HolderDither.dither(image.lightness(ink), p) { x, y -> pencilsAt(ink, x, y) } }
        return composite(image.width * image.height, masks)
    }

    /** Overprints ink [masks] (false = ink, as [HolderDither.dither] returns) multiplicatively on white paper. */
    fun composite(size: Int, masks: Map<Ink, BooleanArray>): IntArray = IntArray(size) { i ->
        var r = 255
        var g = 255
        var b = 255
        for ((ink, mask) in masks) if (!mask[i]) {
            r = r * (ink.argb shr 16 and 255) / 255
            g = g * (ink.argb shr 8 and 255) / 255
            b = b * (ink.argb and 255) / 255
        }
        (0xff shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** A deterministic pseudorandom u in [0, 1) for pixel ([x], [y]) and [layer]. */
    fun hash(x: Int, y: Int, layer: Int = 0): Double {
        var h = x * 374761393 + y * 668265263 + layer * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h.toLong() and 0xffffffffL) / 4294967296.0
    }

    /**
     * Multilevel Hölder dither with threshold noise, the paper's Eq. 7: the average over m = ⌊L⌋
     * layers of ⌈c − A w_j G/2 + η_j⌉ with w_0 = 1, w_j = j/L and η = ρ (u − ½), each layer clamped
     * to 0..1 (the paper's bounded variant; its shader leaves layers unclamped). With [layers] = 1 and
     * [scale] = 2 this is the binary dither plus noise. Returns grey levels in 0..1.
     *
     * @param layers L, the real-valued layer count
     * @param scale A, the threshold scale
     * @param noise ρ, the amplitude of the threshold perturbation
     */
    fun levels(
        tone: Tone,
        p: Double,
        layers: Double = 1.0,
        scale: Double = 2.0,
        noise: Double = 0.0,
        pencilsAt: (Int, Int) -> List<Pencil>,
    ): Tone {
        val m = max(1, floor(layers).toInt())
        return Tone(tone.width, tone.height, DoubleArray(tone.width * tone.height) {
            val x = it % tone.width
            val y = it / tone.width
            val g = HolderDither.value(x + 0.5, y + 0.5, pencilsAt(x, y), p) / 2
            var sum = 0.0
            for (j in 0 until m) {
                val wj = if (j == 0) 1.0 else j / layers
                val eta = noise * (hash(x, y, j) - 0.5)
                sum += ceil(tone.values[it] - scale * wj * g + eta).coerceIn(0.0, 1.0)
            }
            sum / m
        })
    }

    /** Grey levels in 0..1 as opaque ARGB pixels. */
    fun toArgb(tone: Tone): IntArray = IntArray(tone.values.size) {
        val v = (tone.values[it].coerceIn(0.0, 1.0) * 255).toInt()
        (0xff shl 24) or (v shl 16) or (v shl 8) or v
    }
}
