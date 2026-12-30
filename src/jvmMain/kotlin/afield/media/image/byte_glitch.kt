@file:afield.runtime.completion.CompletionCategory("Imaging")

package afield.media.image

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageReader
import javax.imageio.ImageWriteParam
import javax.imageio.event.IIOReadUpdateListener
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Breaking files on purpose, and looking at what is left.
 *
 * [glitch] changes some of the bytes of a copy: sorts them, shifts them, repeats them, pastes others in.
 * [decodePicture] opens the result, as far as it will open, and says what it met. [fileParts] finds
 * where a file keeps its header, tables and pixels, so that you can choose what to break, and
 * [pngRows] opens a PNG up so that you can break it underneath its compression.
 *
 * Nothing here writes to a file, and [glitch] never changes the bytes it is given.
 */

/**
 * The edits [glitch] offers. Each works on the chosen bytes only, joined together, and they are done in the order you write them.
 *
 * @property bytes the chosen bytes as they are so far. Change them directly for an edit that is not here
 */
class Glitch internal constructor(private val whole: ByteArray, private val pick: BytePick) {
    val bytes: ByteArray = pick.bytes(whole)

    /** Slide everything along by [by] bytes. What falls off the end comes back at the start. */
    fun shift(by: Int) {
        val was = bytes.copyOf()
        for (i in bytes.indices) bytes[Math.floorMod(i + by, bytes.size)] = was[i]
    }

    /** Fill the chosen part with its first [length] bytes, over and over. */
    fun repeat(length: Int) {
        require(length >= 1) { "length must be 1 or more, got $length" }
        for (i in length until bytes.size) bytes[i] = bytes[i - length]
    }

    /** Sort each run of [run] bytes, smallest first, treating every [size] bytes as one thing: 3 keeps the colours of an RGB picture together. */
    fun sort(run: Int = bytes.size, size: Int = 1) {
        require(run >= 1 && size >= 1) { "run and size must be 1 or more" }
        val was = bytes.copyOf()
        for (from in bytes.indices step run) {
            val things = min(run, bytes.size - from) / size
            fun weight(k: Int): Int {
                var sum = 0
                for (c in 0 until size) sum += was[from + k * size + c].toInt() and 255
                return sum
            }
            (0 until things).sortedBy(::weight).forEachIndexed { to, k -> was.copyInto(bytes, from + to * size, from + k * size, from + (k + 1) * size) }
        }
    }

    /** Turn each run of [run] bytes back to front. */
    fun reverse(run: Int = bytes.size) {
        require(run >= 1) { "run must be 1 or more, got $run" }
        for (from in bytes.indices step run) bytes.reverse(from, min(from + run, bytes.size))
    }

    /** Cut the chosen part into blocks of [size] bytes and put them back in a random order. */
    fun shuffle(size: Int, seed: Int = 1) {
        require(size >= 1) { "size must be 1 or more, got $size" }
        val was = bytes.copyOf()
        (0 until bytes.size / size).shuffled(kotlin.random.Random(seed)).forEachIndexed { to, from -> was.copyInto(bytes, to * size, from * size, (from + 1) * size) }
    }

    /** Replace a share of the bytes, from 0 to 1, with random ones. */
    fun noise(share: Double = 0.01, seed: Int = 1) {
        require(share in 0.0..1.0) { "share is 0 to 1, got $share" }
        val random = kotlin.random.Random(seed)
        for (i in bytes.indices) {
            val hit = random.nextDouble() < share
            val value = random.nextInt(256)
            if (hit) bytes[i] = value.toByte()
        }
    }

    /** Add [amount] to every byte, going round from 255 to 0. */
    fun add(amount: Int) {
        for (i in bytes.indices) bytes[i] = (bytes[i] + amount).toByte()
    }

    /** Copy bytes from [other], starting at its byte [from], over the chosen ones. Where [other] runs out they stay as they were. */
    fun paste(other: ByteArray, from: Int = 0) {
        require(from in 0..other.size) { "from is 0 to ${other.size}, got $from" }
        other.copyInto(bytes, 0, from, min(other.size, from + bytes.size))
    }

    /** Exchange the chosen part with the same number of bytes starting at [at], which must not overlap it. */
    fun swap(at: Int) {
        require(at >= 0 && at + bytes.size <= whole.size) { "${bytes.size} bytes from $at run past the end of the file (${whole.size})" }
        require(at > pick.span.last || at + bytes.size <= pick.span.first) { "the two parts to swap overlap" }
        val there = whole.copyOfRange(at, at + bytes.size)
        bytes.copyInto(whole, at)
        there.copyInto(bytes)
    }

    internal fun putBack() {
        for (i in bytes.indices) whole[pick.start + i / pick.length * pick.stride + i % pick.length] = bytes[i]
    }
}

/**
 * A copy of these bytes with the ones in [range] changed. The original is left alone.
 *
 * ```
 * val broken = photo.glitch(9000 until 60000) { sort(run = 2400, size = 3) }
 * ```
 */
fun ByteArray.glitch(range: IntRange = indices, edit: Glitch.() -> Unit): ByteArray {
    require(!range.isEmpty() && range.first >= 0 && range.last < size) { "$range is outside the $size bytes" }
    return glitch(BytePick(range.first, range.last - range.first + 1), edit)
}

/** [glitch] on the bytes picked on a picture, which may be the same field in many records. */
fun ByteArray.glitch(pick: BytePick, edit: Glitch.() -> Unit): ByteArray {
    require(pick.span.last < size) { "the pick runs to byte ${pick.span.last}, past the end of the $size bytes" }
    val copy = copyOf()
    Glitch(copy, pick).apply(edit).putBack()
    return copy
}

// ---- writing the formats ------------------------------------------------------------------

/** This picture as an uncompressed BMP file: a 54-byte header, then rows of blue, green, red from the bottom up. */
fun Img.toBmpBytes(): ByteArray = written("bmp", null)

/** This picture as a JPEG file. [quality] runs from 0, small and blocky, to 1. */
fun Img.toJpegBytes(quality: Double = 0.85): ByteArray {
    require(quality in 0.0..1.0) { "quality is 0 to 1, got $quality" }
    return written("jpeg", quality.toFloat())
}

private fun Img.written(format: String, quality: Float?): ByteArray {
    val source = toRGB().toBufferedImage()
    val rgb = BufferedImage(width, height, if (format == "bmp") BufferedImage.TYPE_3BYTE_BGR else BufferedImage.TYPE_INT_RGB)
    for (y in 0 until height) for (x in 0 until width) rgb.setRGB(x, y, source.getRGB(x, y))
    val out = ByteArrayOutputStream()
    val writer = ImageIO.getImageWritersByFormatName(format).next()
    try {
        ImageIO.createImageOutputStream(out).use { stream ->
            writer.output = stream
            val param = writer.defaultWriteParam
            if (quality != null) {
                param.compressionMode = ImageWriteParam.MODE_EXPLICIT
                param.compressionQuality = quality
            }
            writer.write(null, IIOImage(rgb, null, null), param)
        }
    } finally {
        writer.dispose()
    }
    return out.toByteArray()
}

// ---- opening what is left -----------------------------------------------------------------

/**
 * What came of opening a damaged picture.
 *
 * @property image the picture as far as it could be read, the rest black; null when nothing could be
 * @property rows how many rows were read
 * @property trouble what was wrong, in the order it was met; empty for a sound file
 */
class DecodedPicture(val image: Img?, val rows: Int, val trouble: List<String>) : afield.ui.visualization.ToHTML {
    /** The picture, or a dark one of [width] by [height] when nothing could be read, for putting several side by side. */
    fun imageOr(width: Int, height: Int): Img = image ?: Img.zeros(width, height, 3)

    override fun toHTML(): String {
        val words = if (trouble.isEmpty()) "opened without trouble" else trouble.joinToString("; ")
        val shown = image?.let { "<img src='data:image/png;base64,${java.util.Base64.getEncoder().encodeToString(it.toPngBytes())}' style='max-width:100%;display:block'/>" }.orEmpty()
        return "<figure style='margin:0'>$shown<figcaption>${afield.ui.escapeHtml(words)}</figcaption></figure>"
    }

    override fun toString() = "DecodedPicture(${image?.let { "${it.width}x${it.height}, $rows rows read" } ?: "nothing"}${if (trouble.isEmpty()) "" else ", ${trouble.joinToString("; ")}"})"
}

/**
 * Open a PNG, JPEG, GIF or BMP that may be damaged, and keep whatever comes out.
 *
 * @param strict give up at the first thing wrong, as many programs do. A PNG carries a checksum for each part, so a strict reader refuses one
 *   with a single byte changed. The other formats have nothing to check, and strict makes no difference until the reader itself fails
 */
fun decodePicture(bytes: ByteArray, strict: Boolean = false): DecodedPicture {
    if (isPng(bytes)) readPng(bytes, strict)?.let { return it }
    return readWithImageIO(bytes, strict)
}

private fun readWithImageIO(bytes: ByteArray, strict: Boolean): DecodedPicture {
    val trouble = mutableListOf<String>()
    var image: BufferedImage? = null
    var rows = 0
    try {
        ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { stream ->
            val reader = ImageIO.getImageReaders(stream).asSequence().firstOrNull() ?: return DecodedPicture(null, 0, listOf("not a picture any reader here knows"))
            try {
                reader.input = stream
                reader.addIIOReadWarningListener { _, warning -> if (trouble.size < 8 && warning !in trouble) trouble += warning }
                val w = reader.getWidth(0)
                val h = reader.getHeight(0)
                // A damaged header can ask for a picture of any size.
                require(w.toLong() * h <= 64_000_000L) { "the header now asks for $w by $h pixels" }
                image = reader.getImageTypes(0).next().createBufferedImage(w, h)
                reader.addIIOReadUpdateListener(RowsRead { rows = max(rows, it) })
                reader.read(0, reader.defaultReadParam.apply { destination = image })
                rows = h
            } finally {
                reader.dispose()
            }
        }
    } catch (e: Exception) {
        // Readers fail on damaged data with whatever they trip over: IOException, IndexOutOfBounds, IllegalArgument.
        trouble += e.message?.takeIf { it.length > 3 } ?: "the reader stopped (${e.javaClass.simpleName})"
        if (strict) image = null
    }
    val done = image?.takeIf { rows > 0 }
    return DecodedPicture(done?.toImg(3), if (done == null) 0 else rows, trouble)
}

private class RowsRead(val reached: (Int) -> Unit) : IIOReadUpdateListener {
    override fun imageUpdate(source: ImageReader, image: BufferedImage, minX: Int, minY: Int, width: Int, height: Int, periodX: Int, periodY: Int, bands: IntArray?) =
        reached(minY + (height - 1) * periodY + 1)
    override fun passStarted(source: ImageReader, image: BufferedImage, pass: Int, minPass: Int, maxPass: Int, minX: Int, minY: Int, periodX: Int, periodY: Int, bands: IntArray?) {}
    override fun passComplete(source: ImageReader, image: BufferedImage) {}
    override fun thumbnailPassStarted(source: ImageReader, thumbnail: BufferedImage, pass: Int, minPass: Int, maxPass: Int, minX: Int, minY: Int, periodX: Int, periodY: Int, bands: IntArray?) {}
    override fun thumbnailPassComplete(source: ImageReader, thumbnail: BufferedImage) {}
    override fun thumbnailUpdate(source: ImageReader, thumbnail: BufferedImage, minX: Int, minY: Int, width: Int, height: Int, periodX: Int, periodY: Int, bands: IntArray?) {}
}

// ---- PNG ----------------------------------------------------------------------------------

private val PNG_START = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 13, 10, 26, 10)

private fun isPng(b: ByteArray) = b.size >= 8 && (0 until 8).all { b[it] == PNG_START[it] }

private fun ByteArray.big32(at: Int) = (0..3).fold(0) { v, k -> (v shl 8) or (this[at + k].toInt() and 255) }

private class PngChunk(val type: String, val start: Int, val length: Int, val soundChecksum: Boolean)

/** Every chunk as long as the lengths make sense. */
private fun pngChunks(b: ByteArray): List<PngChunk> = buildList {
    var at = 8
    while (at + 12 <= b.size) {
        val length = b.big32(at)
        if (length < 0 || length > b.size - at - 12) break
        val crc = CRC32().apply { update(b, at + 4, length + 4) }.value.toInt()
        add(PngChunk(String(b, at + 4, 4, Charsets.ISO_8859_1), at + 8, length, crc == b.big32(at + 8 + length)))
        at += length + 12
    }
}

/**
 * A PNG opened up: the pixels as they are just before compression. Each row is one filter byte followed by the row's colours,
 * and the filter says what was subtracted from them: 0 nothing, 1 the pixel to the left, 2 the pixel above, 3 the
 * mean of those two, 4 whichever of three neighbours is the best guess. Change [bytes], then [png] packs them up with checksums that agree.
 *
 * @property width pixels across
 * @property height pixels down
 * @property channels bytes in a pixel
 * @property bytes [height] rows of [rowBytes] bytes
 */
class PngRows internal constructor(val width: Int, val height: Int, val channels: Int, internal val before: ByteArray, val bytes: ByteArray) {
    /** Bytes in a row, with its filter byte. */
    val rowBytes: Int get() = width * channels + 1

    /** The same picture with other row bytes. */
    fun with(bytes: ByteArray): PngRows {
        require(bytes.size == rowBytes * height) { "expected ${rowBytes * height} bytes, got ${bytes.size}" }
        return PngRows(width, height, channels, before, bytes)
    }

    /** [with] the rows changed by [edit]; see [ByteArray.glitch]. */
    fun glitch(range: IntRange = bytes.indices, edit: Glitch.() -> Unit): PngRows = with(bytes.glitch(range, edit))

    /** A PNG file any program will open. */
    fun png(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(before)
        val packed = ByteArrayOutputStream()
        val deflater = Deflater()
        try {
            deflater.setInput(bytes)
            deflater.finish()
            val chunk = ByteArray(65536)
            while (!deflater.finished()) packed.write(chunk, 0, deflater.deflate(chunk))
        } finally {
            deflater.end()
        }
        out.pngChunk("IDAT", packed.toByteArray())
        out.pngChunk("IEND", ByteArray(0))
        return out.toByteArray()
    }
}

private fun ByteArrayOutputStream.pngChunk(type: String, data: ByteArray) {
    fun put(v: Int) = write(byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte()))
    val name = type.toByteArray(Charsets.ISO_8859_1)
    put(data.size)
    write(name)
    write(data)
    put(CRC32().apply { update(name); update(data) }.value.toInt())
}

/** Open [png] up to the bytes under its compression, which must be sound. 8 bits a channel, not interlaced. */
fun pngRows(png: ByteArray): PngRows {
    require(isPng(png)) { "not a PNG file" }
    val chunks = pngChunks(png)
    val head = pngHead(png, chunks) ?: error("pngRows reads PNGs with 8 bits a channel that are not interlaced")
    val (rows, trouble) = pngInflate(png, chunks, head.rowBytes * head.height)
    require(trouble == null && rows.second == rows.first.size) { "the PNG is damaged: ${trouble ?: "it ends early"}" }
    val firstData = chunks.first { it.type == "IDAT" }
    return PngRows(head.width, head.height, head.channels, png.copyOf(firstData.start - 8), rows.first)
}

/**
 * This picture as PNG rows, every one with the same [filter], ready to be broken. The filter decides how damage spreads: 0 keeps
 * it where it is, 1 smears it to the right, 2 runs it down the page, 3 fades it down and to the right, and 4
 * sends it off in all three directions.
 */
fun Img.pngRows(filter: Int = 4): PngRows {
    require(filter in 0..4) { "a PNG filter is 0 to 4, got $filter" }
    val rgb = toRGB()
    val line = width * 3
    val out = ByteArray((line + 1) * height)
    fun at(x: Int, y: Int) = if (x < 0 || y < 0) 0 else q8(rgb.data[y * line + x])
    for (y in 0 until height) {
        val from = y * (line + 1)
        out[from] = filter.toByte()
        for (x in 0 until line) {
            val guess = when (filter) {
                1 -> at(x - 3, y)
                2 -> at(x, y - 1)
                3 -> (at(x - 3, y) + at(x, y - 1)) / 2
                4 -> paeth(at(x - 3, y), at(x, y - 1), at(x - 3, y - 1))
                else -> 0
            }
            out[from + 1 + x] = (at(x, y) - guess).toByte()
        }
    }
    val before = ByteArrayOutputStream()
    before.write(PNG_START)
    val size = java.nio.ByteBuffer.allocate(13).putInt(width).putInt(height).put(8).put(2).put(0).put(0).put(0)
    before.pngChunk("IHDR", size.array())
    return PngRows(width, height, 3, before.toByteArray(), out)
}

private class PngHead(val width: Int, val height: Int, val colour: Int, val channels: Int) {
    val rowBytes get() = width * channels + 1
}

private fun pngHead(b: ByteArray, chunks: List<PngChunk>): PngHead? {
    val c = chunks.firstOrNull()?.takeIf { it.type == "IHDR" && it.length == 13 } ?: return null
    val colour = b[c.start + 9].toInt()
    val channels = mapOf(0 to 1, 2 to 3, 3 to 1, 4 to 2, 6 to 4)[colour] ?: return null
    val w = b.big32(c.start)
    val h = b.big32(c.start + 4)
    if (b[c.start + 8].toInt() != 8 || b[c.start + 12].toInt() != 0 || w < 1 || h < 1 || w.toLong() * h > 64_000_000L) return null
    return PngHead(w, h, colour, channels)
}

/** The inflated rows with how many bytes of them arrived, and what stopped it. */
private fun pngInflate(b: ByteArray, chunks: List<PngChunk>, size: Int): Pair<Pair<ByteArray, Int>, String?> {
    val packed = ByteArrayOutputStream()
    for (c in chunks) if (c.type == "IDAT") packed.write(b, c.start, c.length)
    val rows = ByteArray(size)
    val inflater = Inflater()
    var got = 0
    var trouble: String? = null
    try {
        inflater.setInput(packed.toByteArray())
        while (got < size && !inflater.finished()) {
            // One row's worth or less at a time: what a failing call had already written is not reported back.
            val n = inflater.inflate(rows, got, min(64, size - got))
            if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) { trouble = "the compressed data runs out"; break }
            got += n
        }
        // The checksum of the whole comes after the last row.
        if (trouble == null) { while (!inflater.finished()) if (inflater.inflate(ByteArray(64)) == 0) break }
    } catch (e: DataFormatException) {
        trouble = "the compressed data stops making sense (${e.message})"
    } finally {
        inflater.end()
    }
    return (rows to got) to trouble
}

private fun readPng(b: ByteArray, strict: Boolean): DecodedPicture? {
    val chunks = pngChunks(b)
    val head = pngHead(b, chunks) ?: return null
    val trouble = mutableListOf<String>()
    val wrong = chunks.filter { !it.soundChecksum }
    if (wrong.isNotEmpty()) trouble += "wrong checksum in ${wrong.map { it.type }.distinct().joinToString()}"
    if (chunks.lastOrNull()?.type != "IEND") trouble += "the file ends early"
    if (strict && trouble.isNotEmpty()) return DecodedPicture(null, 0, trouble)
    val (inflated, stopped) = pngInflate(b, chunks, head.rowBytes * head.height)
    if (stopped != null) trouble += stopped
    if (strict && trouble.isNotEmpty()) return DecodedPicture(null, 0, trouble)
    val (rows, got) = inflated
    val n = got / head.rowBytes
    if (n == 0) return DecodedPicture(null, 0, trouble.ifEmpty { listOf("no pixels") })
    val bpp = head.channels
    val line = head.width * bpp
    var above = ByteArray(line)
    val palette = chunks.firstOrNull { it.type == "PLTE" }
    val out = Img.zeros(head.width, head.height, 3)
    var odd = 0
    for (y in 0 until n) {
        val from = y * head.rowBytes
        val filter = rows[from].toInt() and 255
        val now = ByteArray(line)
        if (filter > 4) odd++
        for (i in 0 until line) {
            val left = if (i >= bpp) now[i - bpp].toInt() and 255 else 0
            val up = above[i].toInt() and 255
            val corner = if (i >= bpp) above[i - bpp].toInt() and 255 else 0
            val guess = when (filter) {
                1 -> left
                2 -> up
                3 -> (left + up) / 2
                4 -> paeth(left, up, corner)
                else -> 0
            }
            now[i] = (rows[from + 1 + i] + guess).toByte()
        }
        for (x in 0 until head.width) for (c in 0 until 3) {
            val v = when (head.colour) {
                0, 4 -> now[x * bpp].toInt() and 255
                3 -> { val p = (now[x].toInt() and 255) * 3 + c; if (palette != null && p < palette.length) b[palette.start + p].toInt() and 255 else 0 }
                else -> now[x * bpp + c].toInt() and 255
            }
            out.data[(y * head.width + x) * 3 + c] = v / 255f
        }
        above = now
    }
    if (odd > 0) trouble += "$odd row${if (odd == 1) "" else "s"} with a filter that does not exist"
    return DecodedPicture(out, n, trouble)
}

private fun paeth(a: Int, b: Int, c: Int): Int {
    val p = a + b - c
    val pa = abs(p - a)
    val pb = abs(p - b)
    val pc = abs(p - c)
    return if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
}

// ---- the parts of a file ------------------------------------------------------------------

/** One part of a file: a header, a table, the pixels. */
data class FilePart(val name: String, val range: IntRange)

/**
 * The parts of a BMP, PNG, JPEG, GIF or WAV file, in order; empty for anything else. The biggest one is nearly always the
 * pixels or the samples:
 *
 * ```
 * val pixels = fileParts(photo).first { it.name == "pixels" }.range
 * val broken = photo.glitch(pixels) { noise(0.001) }
 * ```
 *
 * The names are `header`, `pixels` (packed or not), `samples` for a sound, `colours` for a palette, `quantisation` and `codes` for a JPEG's tables, `checksum`,
 * `end`, and the format's own four letters for the rest.
 */
fun fileParts(bytes: ByteArray): List<FilePart> {
    val b = bytes
    fun u(i: Int) = b[i].toInt() and 255
    fun text(at: Int, n: Int) = if (at + n <= b.size) String(b, at, n, Charsets.ISO_8859_1) else ""
    fun little32(at: Int) = u(at) or (u(at + 1) shl 8) or (u(at + 2) shl 16) or (u(at + 3) shl 24)
    val parts = mutableListOf<FilePart>()
    fun add(name: String, from: Int, to: Int) { if (to > from) parts += FilePart(name, from until min(to, b.size)) }
    try {
        when {
            text(0, 2) == "BM" && b.size >= 54 -> {
                val pixels = little32(10)
                val table = 14 + little32(14)
                add("header", 0, min(table, pixels))
                add("colours", table, pixels)
                add("pixels", pixels, b.size)
            }
            isPng(b) -> {
                add("header", 0, 8)
                for (c in pngChunks(b)) {
                    add("header", c.start - 8, c.start)
                    val name = when (c.type) { "IDAT" -> "pixels"; "PLTE" -> "colours"; "IHDR" -> "header"; else -> c.type }
                    add(name, c.start, c.start + c.length)
                    add("checksum", c.start + c.length, c.start + c.length + 4)
                }
            }
            b.size > 4 && u(0) == 0xff && u(1) == 0xd8 -> {
                add("header", 0, 2)
                var at = 2
                while (at + 2 <= b.size && u(at) == 0xff) {
                    val marker = u(at + 1)
                    if (marker == 0xd9) { add("end", at, at + 2); break }
                    if (at + 4 > b.size) break
                    val length = 2 + (u(at + 2) shl 8) + u(at + 3)
                    add(when (marker) { 0xdb -> "quantisation"; 0xc4 -> "codes"; in 0xe0..0xef, 0xfe -> "APP"; else -> "header" }, at, at + length)
                    at += length
                    if (marker == 0xda) {
                        val from = at
                        while (at + 1 < b.size && !(u(at) == 0xff && u(at + 1) != 0 && u(at + 1) !in 0xd0..0xd7)) at++
                        add("pixels", from, at)
                    }
                }
            }
            text(0, 4) == "GIF8" -> {
                fun colours(flags: Int) = if (flags and 0x80 != 0) 3 * (2 shl (flags and 7)) else 0
                add("header", 0, 13)
                var at = 13 + colours(u(10))
                add("colours", 13, at)
                fun blocks(from: Int): Int { var p = from; while (u(p) != 0) p += u(p) + 1; return p + 1 }
                while (at < b.size) when (u(at)) {
                    0x21 -> { val to = blocks(at + 2); add("extension", at, to); at = to }
                    0x2c -> {
                        val table = at + 10
                        val data = table + colours(u(at + 9))
                        add("header", at, table)
                        add("colours", table, data)
                        val to = blocks(data + 1)
                        add("pixels", data, to)
                        at = to
                    }
                    else -> { add("end", at, b.size); at = b.size }
                }
            }
            text(0, 4) == "RIFF" && text(8, 4) == "WAVE" -> {
                add("header", 0, 12)
                var at = 12
                while (at + 8 <= b.size) {
                    val name = text(at, 4)
                    val length = little32(at + 4)
                    if (length < 0) break
                    add("header", at, at + 8)
                    add(when (name) { "data" -> "samples"; "fmt " -> "header"; else -> name.trim() }, at + 8, at + 8 + length)
                    at += 8 + length + (length and 1)
                }
            }
        }
    } catch (_: IndexOutOfBoundsException) {
        // A length that points past the end: keep the parts found before it.
    }
    // Neighbours with the same name are one part.
    return parts.fold(mutableListOf()) { all, p ->
        val last = all.lastOrNull()
        if (last != null && last.name == p.name && last.range.last + 1 == p.range.first) all[all.lastIndex] = FilePart(p.name, last.range.first..p.range.last) else all += p
        all
    }
}
