@file:afield.runtime.completion.CompletionCategory("Imaging")

package afield.media.image

import afield.graphics.color.LinearRgb
import afield.graphics.color.Oklab
import afield.graphics.color.linearSrgbToOklab
import afield.graphics.color.oklabToLinearSrgb
import afield.math.statistics.KMeansAlgorithm
import afield.math.statistics.KMeansOptions
import afield.math.statistics.vec3KMeans
import afield.math.linalg.vec
import afield.ui.visualization.ToHTML
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.stream.IntStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Animated GIFs from [Img]s, and an account of where their bytes went.
 *
 * ```
 * val gif = frames.toGif(fps = 20.0, colors = 64)
 * gif.save("lanterns.gif")
 * display(gif.bytes)                    // it plays in the box's output
 * showImg(gif.bits(3).colormap("magma"))   // what each pixel of frame 3 cost
 * ```
 *
 * A GIF frame is a rectangle of palette indices compressed with LZW (`gif_lzw.kt`). The encoder does four
 * things to make that small:
 *
 * - **A palette for each scene**, chosen with k-means in OKLab. A scene with few enough colours
 *   keeps exactly those. The first scene's palette is the file's global one; later scenes carry their own.
 * - **Only the rectangle that changed** is written, and inside it a pixel that has not changed is written
 *   as *transparent*, which leaves what is on the screen alone.
 * - **Error diffusion** (Floyd and Steinberg's) hides the steps between palette colours.
 * - **A price on bits.** Error diffusion makes noise, and noise is what LZW is worst at. With `bitPrice` above 0 the
 *   encoder looks through the strings the LZW dictionary holds at that moment and picks the one with the best
 *   balance of colour error against bits. The error it makes by settling for a string is diffused onwards
 *   like any other, so areas keep their average colour.
 *
 * The idea of choosing a GIF's pixels by what they will cost the compressor is that of
 * [supergif](https://github.com/jordanful/supergif) and, before it, of the `--lossy` option of gifsicle.
 * This is a separate implementation, written from the GIF89a specification.
 */

/**
 * One frame of a [Gif], as it is in the file.
 *
 * @property x left edge of the rectangle this frame repaints
 * @property y top edge of that rectangle
 * @property width of the rectangle
 * @property height of the rectangle
 * @property palette the frame's colours as `0xRRGGBB`
 * @property transparent the index that means "leave this pixel alone", or -1 when the frame has none
 * @property indices one palette index for each pixel of the rectangle, along the rows
 * @property centiseconds how long the frame stays up, in hundredths of a second
 * @property stream the compressed pixels, with a record of every code
 */
class GifFrame(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val palette: IntArray,
    val transparent: Int,
    val indices: IntArray,
    val centiseconds: Int,
    val stream: LzwStream,
    internal val shown: IntArray,
    internal val bytesInFile: Int
)

/**
 * A finished GIF. [toGif] makes one.
 *
 * @property width pixels across
 * @property height pixels down
 * @property frames what each frame repaints, and how it was coded
 * @property bytes the file
 */
class Gif internal constructor(
    val width: Int,
    val height: Int,
    val frames: List<GifFrame>,
    val bytes: ByteArray
) : ToHTML {
    /** Write the file to [path], creating parent directories. */
    fun save(path: String): File = File(path).also {
        it.absoluteFile.parentFile?.mkdirs()
        it.writeBytes(bytes)
    }

    /** Playing time, in seconds. */
    val seconds: Double get() = frames.sumOf { it.centiseconds } / 100.0

    /** The whole picture on screen during frame [index]: 3 channels, or 4 if the GIF has see-through pixels. */
    fun frame(index: Int): Img {
        val argb = frames[index].shown
        val channels = if (argb.any { it ushr 24 == 0 }) 4 else 3
        val out = Img.zeros(width, height, channels)
        for (p in argb.indices) {
            for (c in 0 until 3) out.data[p * channels + c] = ((argb[p] shr (16 - 8 * c)) and 255) / 255f
            if (channels == 4) out.data[p * 4 + 3] = (argb[p] ushr 24) / 255f
        }
        return out
    }

    /**
     * How many bits each pixel of frame [index] took: a code's bits, shared evenly among its pixels. Pixels
     * outside the rectangle that was written are 0. The sum of this image and the frame's
     * [LzwStream.controlBits] is the size of its image data.
     */
    fun bits(index: Int): Img {
        val f = frames[index]
        val out = Img.zeros(width, height)
        val bits = f.stream.bitsOfPixel()
        for (row in 0 until f.height) System.arraycopy(bits, row * f.width, out.data, (f.y + row) * width + f.x, f.width)
        return out
    }

    /** For each pixel of the whole picture, the position in frame [index]'s codes of the code that painted it, or -1. */
    fun codeOfPixel(index: Int): IntArray {
        val f = frames[index]
        val out = IntArray(width * height) { -1 }
        val codes = f.stream.codeOfPixel()
        for (row in 0 until f.height) System.arraycopy(codes, row * f.width, out, (f.y + row) * width + f.x, f.width)
        return out
    }

    /** Bytes frame [index] takes in the file: its headers, its palette if it has its own, and its pixels. */
    fun bytesOfFrame(index: Int): Int = frames[index].bytesInFile

    override fun toHTML(): String =
        "<div><img src='data:image/gif;base64,${Base64.getEncoder().encodeToString(bytes)}' " +
            "style='max-width:900px;height:auto;border-radius:6px;display:block' alt='$this'/><div>$this</div></div>"

    override fun toString() =
        "Gif(${width}x$height, ${frames.size} frame${if (frames.size == 1) "" else "s"}, %.2f s, %,d bytes)".format(seconds, bytes.size)
}

/** This one picture as a still [Gif]. See the version for a list of frames. */
fun Img.toGif(colors: Int = 256, bitPrice: Double = 1.0, dither: Double = 0.8): Gif =
    listOf(this).toGif(fps = 10.0, colors = colors, bitPrice = bitPrice, dither = dither, loops = null)

/**
 * These pictures as an animated [Gif]. They must all be the same size. A 1-channel picture is taken as grey;
 * in a 4-channel one, pixels with alpha below ½ are see-through.
 *
 * @param fps frames per second, at most 50. GIF counts in hundredths of a second, so at 12 fps some frames
 *   stay up for 8 hundredths and some for 9, and the whole keeps time.
 * @param colors the most colours one scene may use, 2 to 256. If the scene has no more than this, the palette is
 *   exactly its colours, and with [bitPrice] 0 the GIF is an exact copy.
 * @param bitPrice how much colour error is worth making to save a bit, often written λ. 0 picks every pixel's
 *   colour by error alone; at 1 the difference is hard to see; from about 10 pictures turn into brushwork.
 *   (The unit of error is a step of 0.01 in OKLab, squared.)
 * @param dither how much of each pixel's colour error is passed on to its neighbours, 0 to 1. 0 leaves flat bands;
 *   1 is full error diffusion, which is noisier.
 * @param tolerance a pixel that has moved less than this since it was last painted, as a distance in OKLab, counts as
 *   unchanged. 0 repaints anything that differs at all; about 0.02 suits filmed material with grain.
 * @param loops how many times to play, 0 for ever, null to play once and stop
 */
fun List<Img>.toGif(
    fps: Double,
    colors: Int = 256,
    bitPrice: Double = 1.0,
    dither: Double = 0.8,
    tolerance: Double = 0.0,
    loops: Int? = 0
): Gif {
    require(isNotEmpty()) { "a GIF needs at least one frame" }
    require(all { it.width == this[0].width && it.height == this[0].height }) { "every frame of a GIF must be the same size" }
    require(this[0].width <= 65535 && this[0].height <= 65535) { "a GIF is at most 65535 pixels across and down" }
    require(fps > 0.0 && fps <= 50.0) { "GIF times are in hundredths of a second and players slow down frames under 2: use 50 fps or less, got $fps" }
    require(colors in 2..256) { "a GIF palette has 2 to 256 colours, got $colors" }
    require(bitPrice >= 0.0 && dither in 0.0..1.0 && tolerance >= 0.0) { "bitPrice and tolerance must be 0 or more, and dither 0 to 1" }
    require(loops == null || loops in 0..65535) { "loops is 0 (for ever) to 65535, got $loops" }
    return GifEncoder(map { GifSource(it) }, this[0].width, this[0].height, fps, colors, bitPrice, dither, tolerance, loops).encode()
}

/** A frame going in: 8-bit colours, and the same in OKLab times 100, so that a distance of 1 is a small step. */
private class GifSource(img: Img) {
    /** `0xRRGGBB`, or -1 where the picture is see-through. */
    val rgb = IntArray(img.pixelCount)
    val lab = FloatArray(img.pixelCount * 3)

    init {
        for (p in rgb.indices) {
            var packed = 0
            for (c in 0 until 3) {
                val v = img.data[p * img.channels + if (img.channels == 1) 0 else c]
                packed = (packed shl 8) or (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            }
            rgb[p] = if (img.channels == 4 && img.data[p * 4 + 3] < 0.5f) -1 else packed
        }
        IntStream.range(0, img.height).parallel().forEach { row ->
            for (p in row * img.width until (row + 1) * img.width) toLab(rgb[p], lab, p * 3)
        }
    }
}

private val decode = FloatArray(256) { v -> (v / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }.toFloat() }

private fun toLab(rgb: Int, out: FloatArray, at: Int) {
    val lab = linearSrgbToOklab(LinearRgb(decode[(rgb shr 16) and 255], decode[(rgb shr 8) and 255], decode[rgb and 255]))
    out[at] = lab.l * 100
    out[at + 1] = lab.a * 100
    out[at + 2] = lab.b * 100
}

private fun toRgb(l: Float, a: Float, b: Float): Int {
    val c = oklabToLinearSrgb(Oklab(l / 100, a / 100, b / 100))
    fun q(v: Float): Int {
        val u = v.coerceIn(0f, 1f).toDouble()
        return ((if (u <= 0.0031308) u * 12.92 else 1.055 * u.pow(1 / 2.4) - 0.055) * 255).roundToInt()
    }
    return (q(c.r) shl 16) or (q(c.g) shl 8) or q(c.b)
}

/** A scene's colours, and a quick way to the nearest. */
private class GifPalette(val rgb: IntArray, val exact: Boolean) {
    val size = rgb.size
    val lab = FloatArray(size * 3).also { for (i in rgb.indices) toLab(rgb[i], it, i * 3) }
    // Nearest colours by a coarse grid over OKLab, filled in as they are asked for.
    private val grid = ShortArray(GRID * GRID * GRID) { -1 }

    fun distance(index: Int, l: Float, a: Float, b: Float): Float {
        val dl = lab[index * 3] - l
        val da = lab[index * 3 + 1] - a
        val db = lab[index * 3 + 2] - b
        return dl * dl + da * da + db * db
    }

    fun nearest(l: Float, a: Float, b: Float): Int {
        var best = 0
        var least = Float.MAX_VALUE
        for (i in 0 until size) {
            val d = distance(i, l, a, b)
            if (d < least) {
                least = d
                best = i
            }
        }
        return best
    }

    /** The colour nearest to this point's cell of the grid: usually the nearest, and never far from it. */
    fun nearby(l: Float, a: Float, b: Float): Int {
        val i = (l * (GRID / 100f)).toInt().coerceIn(0, GRID - 1)
        val j = ((a + 40f) * (GRID / 80f)).toInt().coerceIn(0, GRID - 1)
        val k = ((b + 40f) * (GRID / 80f)).toInt().coerceIn(0, GRID - 1)
        val cell = (i * GRID + j) * GRID + k
        if (grid[cell] < 0) {
            grid[cell] = nearest((i + 0.5f) * 100 / GRID, (j + 0.5f) * 80 / GRID - 40, (k + 0.5f) * 80 / GRID - 40).toShort()
        }
        return grid[cell].toInt()
    }

    private companion object {
        const val GRID = 64
    }
}

private class GifEncoder(
    val sources: List<GifSource>,
    val width: Int,
    val height: Int,
    val fps: Double,
    val colors: Int,
    val bitPrice: Double,
    val dither: Double,
    val tolerance: Double,
    val loops: Int?
) {
    private val pixels = width * height
    private val seeThrough = sources.any { s -> s.rgb.any { it < 0 } }

    // What is on the screen, and the picture it was painted from.
    private val screen = IntArray(pixels) { -1 }
    private val screenLab = FloatArray(pixels * 3)
    private val paintedRgb = IntArray(pixels) { -1 }
    private val paintedLab = FloatArray(pixels * 3)

    fun encode(): Gif {
        val scenes = scenes()
        val palettes = scenes.map { palette(it) }
        // One index is kept back for "leave it alone" when there is anything to leave alone.
        val reuse = palettes.map { !seeThrough && it.size < 256 && sources.size > 1 }
        val file = ByteArrayOutputStream()
        file.writeBytes("GIF89a".toByteArray(Charsets.US_ASCII))
        file.short(width)
        file.short(height)
        val globalBits = tableBits(palettes[0].size + if (reuse[0] || seeThrough) 1 else 0)
        file.write(0xF0 or (globalBits - 1))
        file.write(0)
        file.write(0)
        file.table(palettes[0].rgb, globalBits)
        if (loops != null && sources.size > 1) {
            file.write(0x21)
            file.write(0xFF)
            file.write(11)
            file.writeBytes("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            file.write(3)
            file.write(1)
            file.short(loops)
            file.write(0)
        }
        val frames = ArrayList<GifFrame>()
        scenes.forEachIndexed { s, scene ->
            for (index in scene) {
                val palette = palettes[s]
                val transparent = if (reuse[s] || seeThrough) palette.size else -1
                val bits = tableBits(palette.size + if (transparent >= 0) 1 else 0)
                val from = Math.round(index * 100.0 / fps)
                val hold = (Math.round((index + 1) * 100.0 / fps) - from).toInt().coerceIn(1, 65535)
                val before = file.size()
                val box = if (seeThrough) intArrayOf(0, 0, width, height) else changed(sources[index])
                val (indices, stream) = pixels(sources[index], box, palette, transparent, max(2, bits))
                file.write(0x21)
                file.write(0xF9)
                file.write(4)
                // Leave the frame up for the next to add to; clear it away if frames have holes in them.
                file.write(((if (seeThrough) 2 else 1) shl 2) or if (transparent >= 0) 1 else 0)
                file.short(hold)
                file.write(max(0, transparent))
                file.write(0)
                file.write(0x2C)
                for (v in box) file.short(v)
                if (s == 0) file.write(0)
                else {
                    file.write(0x80 or (bits - 1))
                    file.table(palette.rgb, bits)
                }
                file.write(max(2, bits))
                for (at in stream.data.indices step 255) {
                    val size = min(255, stream.data.size - at)
                    file.write(size)
                    file.write(stream.data, at, size)
                }
                file.write(0)
                frames += GifFrame(
                    box[0], box[1], box[2], box[3], palette.rgb, transparent, indices, hold, stream,
                    screen.copyOf(), file.size() - before
                )
            }
        }
        file.write(0x3B)
        return Gif(width, height, frames, file.toByteArray())
    }

    /** Runs of frames that share a palette: a new one starts where the whole picture jumps. */
    private fun scenes(): List<IntRange> {
        val starts = arrayListOf(0)
        for (i in 1 until sources.size) {
            val a = sources[i - 1].lab
            val b = sources[i].lab
            var sum = 0.0
            for (p in 0 until pixels) sum += sqrt(square(a, b, p, p))
            if (sum / pixels > CUT) starts += i
        }
        return starts.mapIndexed { k, s -> s..(starts.getOrNull(k + 1)?.minus(1) ?: sources.lastIndex) }
    }

    private fun palette(scene: IntRange): GifPalette {
        val distinct = LinkedHashSet<Int>()
        for (i in scene) for (c in sources[i].rgb) if (c >= 0 && distinct.size <= 256) distinct += c
        if (seeThrough && distinct.isEmpty()) distinct += 0
        val room = if (seeThrough || sources.size > 1) min(colors, 255) else colors
        val exactRoom = if (seeThrough) min(colors, 255) else colors
        if (distinct.size <= exactRoom) return GifPalette(distinct.sorted().toIntArray(), exact = true)
        // A few tens of thousands of pixels, spread through the scene, say enough about its colours.
        val total = scene.count().toLong() * pixels
        val step = max(1L, total / SAMPLES) or 1L
        val sample = ArrayList<afield.math.linalg.Vec3>()
        for (k in 0 until total step step) {
            val s = sources[scene.first + (k / pixels).toInt()]
            val p = (k % pixels).toInt()
            if (s.rgb[p] >= 0) sample += vec(s.lab[p * 3], s.lab[p * 3 + 1], s.lab[p * 3 + 2])
        }
        val k = min(room, sample.toSet().size)
        val found = vec3KMeans(sample, k, KMeansOptions(algorithm = KMeansAlgorithm.LLOYD, epochs = 12, randomSeed = 1L, recordHistory = false))
        return GifPalette(found.centroids.sortedBy { it.x }.map { toRgb(it.x, it.y, it.z) }.distinct().toIntArray(), exact = false)
    }

    private fun square(a: FloatArray, b: FloatArray, p: Int, q: Int): Float {
        val l = a[p * 3] - b[q * 3]
        val m = a[p * 3 + 1] - b[q * 3 + 1]
        val n = a[p * 3 + 2] - b[q * 3 + 2]
        return l * l + m * m + n * n
    }

    private fun unchanged(source: GifSource, p: Int): Boolean =
        paintedRgb[p] >= 0 && (source.rgb[p] == paintedRgb[p] || tolerance > 0 && square(source.lab, paintedLab, p, p) < tolerance * tolerance * 1e4)

    /** The rectangle that holds every changed pixel, as x, y, width, height. One pixel if nothing changed. */
    private fun changed(source: GifSource): IntArray {
        var x0 = width
        var x1 = -1
        var y0 = height
        var y1 = -1
        for (y in 0 until height) for (x in 0 until width) if (!unchanged(source, y * width + x)) {
            x0 = min(x0, x)
            x1 = max(x1, x)
            y0 = min(y0, y)
            y1 = max(y1, y)
        }
        return if (x1 < 0) intArrayOf(0, 0, 1, 1) else intArrayOf(x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    }

    /** Choose and compress the pixels of [box], and paint them onto the screen. */
    private fun pixels(source: GifSource, box: IntArray, palette: GifPalette, transparent: Int, minCodeSize: Int): Pair<IntArray, LzwStream> {
        val w = box[2]
        val count = w * box[3]
        val picker = Picker(source, box, palette, transparent)
        val chosen = IntArray(count)
        if (bitPrice == 0.0) {
            for (i in 0 until count) {
                chosen[i] = picker.plain(i)
                picker.commit(i, chosen[i])
            }
            return chosen to lzw(chosen, minCodeSize)
        }
        val coder = LzwCoder(minCodeSize)
        val search = Search(picker, coder, palette, transparent, count)
        var rate = 1.0
        var at = 0
        while (at < count) {
            coder.clearIfStale()
            var node = search.best(at, rate, chosen)
            var length = search.length
            for (i in at until at + length) picker.commit(i, chosen[i])
            val before = coder.lastWritten
            coder.learn(chosen[at])
            // The entry that last code opened is complete now; if it is this string and one pixel more, try that pixel.
            if (node == before && at + length < count) {
                val longer = coder.child(node, chosen[at])
                if (longer >= 0 && picker.excess(at + length, chosen[at]) <= bitPrice * rate) {
                    chosen[at + length] = chosen[at]
                    picker.commit(at + length, chosen[at])
                    node = longer
                    length++
                }
            }
            coder.put(node, at, length)
            // What a pixel has cost lately. The ones that stand still would only dilute it.
            val painted = (at until at + length).count { chosen[it] != transparent }
            if (painted > 0) rate += (coder.codeBits.toDouble() / painted - rate) * min(1.0, painted / WINDOW)
            at += length
        }
        return chosen to coder.finish()
    }

    /** Knows the colour each pixel should be, given the errors made so far, and what choosing an index would cost. */
    private inner class Picker(val source: GifSource, val box: IntArray, val palette: GifPalette, val transparent: Int) {
        val w = box[2]
        // Errors passed to the current row and the next, with a spare pixel at each end.
        var row = FloatArray((w + 2) * 3)
        var below = FloatArray((w + 2) * 3)
        var rowIndex = 0
        val target = FloatArray(3)
        var still = false

        fun place(i: Int) = (box[1] + i / w) * width + box[0] + i % w

        /** Set [target] for pixel [i], with [l], [a], [b] of extra error handed along the string being tried. */
        fun aim(i: Int, l: Float = 0f, a: Float = 0f, b: Float = 0f) {
            val p = place(i)
            still = transparent >= 0 && !seeThrough && unchanged(source, p)
            if (still) {
                for (c in 0 until 3) target[c] = screenLab[p * 3 + c]
                return
            }
            val errors = if (i / w == rowIndex) row else below
            val e = (i % w + 1) * 3
            var el = errors[e] + l
            var ea = errors[e + 1] + a
            var eb = errors[e + 2] + b
            // An error too big to pay back turns into a streak, so forget the excess.
            val size = sqrt(el * el + ea * ea + eb * eb)
            if (size > MOST_ERROR) {
                el *= MOST_ERROR / size
                ea *= MOST_ERROR / size
                eb *= MOST_ERROR / size
            }
            target[0] = source.lab[p * 3] + el
            target[1] = source.lab[p * 3 + 1] + ea
            target[2] = source.lab[p * 3 + 2] + eb
        }

        /** Squared error of showing [index] at pixel [i], against [target]. */
        fun error(i: Int, index: Int): Float {
            // What stands still is left alone. Repainting it would shimmer, and long runs of "leave it" are the cheapest strings of all.
            if (still) return if (index == transparent) 0f else IMPOSSIBLE
            if (index != transparent) return palette.distance(index, target[0], target[1], target[2])
            val p = place(i)
            if (seeThrough || paintedRgb[p] < 0) return IMPOSSIBLE
            val l = screenLab[p * 3] - target[0]
            val a = screenLab[p * 3 + 1] - target[1]
            val b = screenLab[p * 3 + 2] - target[2]
            return l * l + a * a + b * b
        }

        fun plain(i: Int): Int {
            if (seeThrough && source.rgb[place(i)] < 0) return transparent
            aim(i)
            return if (still) transparent else palette.nearest(target[0], target[1], target[2])
        }

        /** How much worse [index] is than the best colour for pixel [i], after everything committed so far. */
        fun excess(i: Int, index: Int): Float {
            if (seeThrough) {
                val hole = source.rgb[place(i)] < 0
                if (hole || index == transparent) return if (hole && index == transparent) 0f else IMPOSSIBLE
            }
            aim(i)
            return max(0f, error(i, index) - leastError(i))
        }

        fun leastError(i: Int): Float {
            if (still) return 0f
            return error(i, palette.nearby(target[0], target[1], target[2]))
        }

        /** Paint pixel [i] with [index], and hand its error on. Pixels must come in order. */
        fun commit(i: Int, index: Int) {
            if (i / w != rowIndex) {
                val spare = row
                row = below
                below = spare
                below.fill(0f)
                rowIndex = i / w
            }
            val p = place(i)
            if (seeThrough && index == transparent) {
                screen[p] = 0
                return
            }
            aim(i)
            if (index != transparent) {
                screen[p] = palette.rgb[index] or (0xff shl 24)
                System.arraycopy(palette.lab, index * 3, screenLab, p * 3, 3)
            }
            if (still && index == transparent) return
            val settled = still
            paintedRgb[p] = source.rgb[p]
            System.arraycopy(source.lab, p * 3, paintedLab, p * 3, 3)
            if (settled || dither == 0.0) return
            val e = (i % w + 1) * 3
            for (c in 0 until 3) {
                val left = (target[c] - screenLab[p * 3 + c]) * dither.toFloat()
                row[e + 3 + c] += left * (7 / 16f)
                below[e - 3 + c] += left * (3 / 16f)
                below[e + c] += left * (5 / 16f)
                below[e + 3 + c] += left * (1 / 16f)
            }
        }
    }

    /**
     * Finds the dictionary string that suits the next pixels best. It walks down the tree from the root,
     * keeping the few most promising strings of each length. A string's score is what it saves, `bitPrice` times
     * the going rate for each pixel it covers, less the colour error it adds.
     */
    private inner class Search(val picker: Picker, val coder: LzwCoder, val palette: GifPalette, val transparent: Int, val count: Int) {
        var length = 0
            private set

        private var kept = Array(2) { Beam() }
        // Every string looked at, as its last pixel and the string before it.
        private var parents = IntArray(1 shl 12)
        private var symbols = IntArray(1 shl 12)

        inner class Beam {
            var size = 0
            val node = IntArray(BEAM)
            val step = IntArray(BEAM)
            val score = FloatArray(BEAM)
            val error = FloatArray(BEAM * 3)
        }

        fun best(at: Int, rate: Double, chosen: IntArray): Int {
            val saving = (bitPrice * rate).toFloat()
            var steps = 0
            var best = Float.NEGATIVE_INFINITY
            var bestStep = -1
            var bestNode = -1
            var bestLength = 0
            var now = kept[0]
            var then = kept[1]
            now.size = 1
            now.node[0] = -1
            now.step[0] = -1
            now.score[0] = 0f
            now.error.fill(0f, 0, 3)
            var depth = 0
            while (now.size > 0 && at + depth < count) {
                val i = at + depth
                val hole = seeThrough && source(i) < 0
                then.size = 0
                for (k in 0 until now.size) {
                    // Error runs along the row, not round its end.
                    val along = if (i % picker.w == 0) 0f else 1f
                    if (!hole) picker.aim(i, now.error[k * 3] * along, now.error[k * 3 + 1] * along, now.error[k * 3 + 2] * along)
                    val least = if (hole) 0f else picker.leastError(i)
                    val floor = best - saving * SLACK
                    var root = 0
                    var child = if (now.node[k] < 0) 0 else coder.childOf(now.node[k])
                    val rootCount = if (transparent >= 0) transparent + 1 else palette.size
                    while (child >= 0) {
                        val symbol = if (now.node[k] < 0) child else coder.symbolOf(child)
                        val error = if (seeThrough && (hole || symbol == transparent)) {
                            if (hole && symbol == transparent) 0f else IMPOSSIBLE
                        } else picker.error(i, symbol)
                        val score = now.score[k] + saving - max(0f, error - least)
                        if (error < IMPOSSIBLE && (score > floor || depth == 0)) {
                            val slot = slot(then, score)
                            if (slot >= 0) {
                                if (steps == parents.size) {
                                    parents = parents.copyOf(steps * 2)
                                    symbols = symbols.copyOf(steps * 2)
                                }
                                parents[steps] = now.step[k]
                                symbols[steps] = symbol
                                then.node[slot] = child
                                then.step[slot] = steps
                                then.score[slot] = score
                                val p = picker.place(i)
                                for (c in 0 until 3) {
                                    val shown = if (symbol == transparent) screenLab[p * 3 + c] else palette.lab[symbol * 3 + c]
                                    then.error[slot * 3 + c] = if (hole || picker.still) 0f else (picker.target[c] - shown) * (dither * 7 / 16).toFloat()
                                }
                                if (score > best) {
                                    best = score
                                    bestStep = steps
                                    bestNode = child
                                    bestLength = depth + 1
                                }
                                steps++
                            }
                        }
                        child = if (now.node[k] < 0) { if (++root < rootCount) root else -1 } else coder.siblingOf(child)
                    }
                }
                val swap = now
                now = then
                then = swap
                depth++
            }
            length = bestLength
            var s = bestStep
            for (i in bestLength - 1 downTo 0) {
                chosen[at + i] = symbols[s]
                s = parents[s]
            }
            return bestNode
        }

        private fun source(i: Int) = picker.source.rgb[picker.place(i)]

        /** Where in [beam] a string with this [score] goes: a free place, the worst one's if it is better, or -1. */
        private fun slot(beam: Beam, score: Float): Int {
            if (beam.size < BEAM) return beam.size++
            var worst = 0
            for (k in 1 until BEAM) if (beam.score[k] < beam.score[worst]) worst = k
            return if (score > beam.score[worst]) worst else -1
        }
    }

    private fun tableBits(entries: Int): Int = max(1, 32 - Integer.numberOfLeadingZeros(entries - 1))

    private fun ByteArrayOutputStream.short(v: Int) {
        write(v and 255)
        write(v shr 8)
    }

    private fun ByteArrayOutputStream.table(rgb: IntArray, bits: Int) {
        for (i in 0 until (1 shl bits)) {
            val c = rgb.getOrElse(i) { 0 }
            write(c shr 16)
            write((c shr 8) and 255)
            write(c and 255)
        }
    }

    private companion object {
        /** Mean change between frames, in hundredths of OKLab, that counts as a cut to a new scene. */
        const val CUT = 12.0
        const val SAMPLES = 30_000L
        const val MOST_ERROR = 5f
        const val IMPOSSIBLE = 1e9f
        const val BEAM = 8
        /** How far below the best a string may fall and still be followed, in pixels' worth of saving. */
        const val WINDOW = 2000.0
        const val SLACK = 3f
    }
}
