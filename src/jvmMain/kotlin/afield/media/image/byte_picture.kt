@file:afield.runtime.completion.CompletionCategory("Imaging")

package afield.media.image

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.min

/**
 * Any run of bytes as a picture: a file, a sound, a vertex buffer.
 *
 * Fold the bytes into rows of a chosen width and colour each one. When the width is the length of one
 * record (one row of an image, one vertex, one frame of samples), the same field lands in the same column all
 * the way down, and stripes appear. [bytesToImg] makes the still picture; `showBytes` is the
 * one you can drag. [ByteLook] says how a byte becomes a colour and [ByteGrid] which bytes a pixel stands for.
 *
 * Credit: the idea comes from vizbin, by scottvr (https://github.com/scottvr/vizbin).
 */

/**
 * How bytes become colours.
 *
 * Number looks draw signed values in blue below zero and orange above, black at zero, and unsigned ones in
 * grey. Values that are not finite are magenta.
 *
 * @property bytes how many bytes one pixel stands for
 * @property element the number each pixel reads, for the number looks
 */
enum class ByteLook(val bytes: Int, val element: BufferElement? = null) {
    /** One byte a pixel, 0 black to 255 white. */
    Grey(1),
    /** Three bytes a pixel: red, green, blue. */
    RGB(3),
    /** Three bytes a pixel: blue, green, red, as BMP files store them. */
    BGR(3),
    /** Four bytes a pixel: red, green, blue, and a fourth that is not drawn. */
    RGBA(4),
    /** What kind of byte: zero black, text blue, control codes green, 128 and up orange, 255 white. */
    Kind(1),
    /** How unpredictable the 256 bytes around each one are: dark for repetition, pale yellow for compressed data or noise. */
    Entropy(1),
    /** The change since the byte before. */
    Previous(1),
    /** The change since the byte one row up. Records that line up go dark. */
    Above(1),
    /** The lowest bit of each byte, black or white. */
    Bit0(1), Bit1(1), Bit2(1), Bit3(1), Bit4(1), Bit5(1), Bit6(1),
    /** The highest bit of each byte, black or white. */
    Bit7(1),
    I8(1, BufferElement.I8),
    U16(2, BufferElement.U16),
    I16(2, BufferElement.I16),
    U32(4, BufferElement.U32),
    I32(4, BufferElement.I32),
    F16(2, BufferElement.F16),
    F32(4, BufferElement.F32),
    F64(8, BufferElement.F64),
}

/**
 * Which bytes each pixel of a byte picture stands for.
 *
 * Every byte from [offset] on belongs to exactly one pixel. When [width] is not a multiple of [cell], or the
 * file ends inside a pixel, that pixel stands for the bytes that are there.
 *
 * @property size how many bytes there are
 * @property width bytes in one row
 * @property offset the byte at the top left; those before it are left out
 * @property cell bytes in one pixel
 */
data class ByteGrid(val size: Int, val width: Int, val offset: Int = 0, val cell: Int = 1) {
    init {
        require(width >= 1) { "width must be at least 1 byte, got $width" }
        require(offset in 0..size) { "offset is 0 to $size, got $offset" }
        require(cell >= 1) { "cell must be at least 1 byte, got $cell" }
    }

    /** Pixels in a row. */
    val columns: Int get() = (width + cell - 1) / cell

    /** Rows, counting a last one that is only partly full. */
    val rows: Int get() = ((size - offset).toLong() + width - 1).div(width).toInt()

    /** The first byte of pixel ([x], [y]), or -1 when no byte is there. */
    fun byteAt(x: Int, y: Int): Int {
        if (x !in 0 until columns || y !in 0 until rows) return -1
        val at = offset + y.toLong() * width + x.toLong() * cell
        return if (at < size) at.toInt() else -1
    }

    /** Every byte pixel ([x], [y]) stands for; empty when no byte is there. */
    fun bytesAt(x: Int, y: Int): IntRange {
        val at = byteAt(x, y)
        if (at < 0) return IntRange.EMPTY
        val rowEnd = offset + (y + 1L) * width
        return at until minOf(at + cell.toLong(), rowEnd, size.toLong()).toInt()
    }

    /** The pixel that byte [at] is in, as `x to y`, or null when it is not in the picture. */
    fun pixelOf(at: Int): Pair<Int, Int>? {
        if (at < offset || at >= size) return null
        val r = at - offset
        return r % width / cell to r / width
    }
}

/**
 * These bytes as a picture, one pixel for each [ByteLook.bytes] of them.
 *
 * ```
 * showImg(bytesToImg(path.file("photo.bmp").readBytes(), width = 960, offset = 54, look = ByteLook.BGR))
 * ```
 *
 * @param width bytes in one row: a guess at the length of one record. [likelyWidths] makes good guesses
 * @param offset how many bytes to leave out at the start
 * @param order which end of a 16-, 32- or 64-bit number comes first
 * @param firstRow the row to start at
 * @param rows how many rows, at most 4096 unless you say so
 * @param original a second version to compare with. Bytes that differ from it turn pink and the rest go dim
 */
fun bytesToImg(
    bytes: ByteArray,
    width: Int,
    offset: Int = 0,
    look: ByteLook = ByteLook.Grey,
    order: ByteOrder = ByteOrder.LITTLE_ENDIAN,
    firstRow: Int = 0,
    rows: Int = 4096,
    original: ByteArray? = null,
): Img {
    val grid = ByteGrid(bytes.size, width, offset, look.bytes)
    val h = min(rows, grid.rows - firstRow)
    require(h >= 1) { "no rows to draw: the picture has ${grid.rows} rows, asked for $rows from $firstRow" }
    val argb = byteColours(bytes, grid, look, order, 0, firstRow, grid.columns, h, original)
    val out = Img.zeros(grid.columns, h, 3)
    for (i in argb.indices) for (c in 0 until 3) out.data[i * 3 + c] = (argb[i] shr (16 - 8 * c) and 255) / 255f
    return out
}

/** The colour of a pixel that has only some of the bytes it needs. */
private const val PARTIAL = 0x2a2a33
private const val NOT_FINITE = 0xff00ff

/**
 * `0xRRGGBB` for a [w] by [h] patch of [grid] from ([x0], [y0]); -1 where there is no byte. The viewer's
 * JavaScript (`byte-viewer.js`) computes the same numbers, and `BytePictureTest` compares the two.
 */
internal fun byteColours(
    bytes: ByteArray, grid: ByteGrid, look: ByteLook, order: ByteOrder,
    x0: Int, y0: Int, w: Int, h: Int, original: ByteArray? = null,
): IntArray {
    val buffer = ByteBuffer.wrap(bytes).order(order)
    val element = look.element
    val scale = if (element != null) byteScale(bytes, grid, element, order) else 1.0
    val entropy = HashMap<Int, Int>()
    fun u(i: Int) = bytes[i].toInt() and 255
    val out = IntArray(w * h) { -1 }
    for (y in 0 until h) for (x in 0 until w) {
        val span = grid.bytesAt(x0 + x, y0 + y)
        if (span.isEmpty()) continue
        val at = span.first
        val whole = span.last - at + 1 == look.bytes
        var rgb = when {
            !whole -> PARTIAL
            element != null -> numberColour(element.read(buffer, at), scale, element.signed)
            else -> when (look) {
                ByteLook.Grey -> u(at) * 0x010101
                ByteLook.RGB, ByteLook.RGBA -> (u(at) shl 16) or (u(at + 1) shl 8) or u(at + 2)
                ByteLook.BGR -> (u(at + 2) shl 16) or (u(at + 1) shl 8) or u(at)
                ByteLook.Kind -> byteKindColour(u(at))
                ByteLook.Entropy -> entropy.getOrPut(at shr 4) { ENTROPY[(byteEntropy(bytes, at shr 4) / 8 * 255 + 0.5).toInt()] }
                ByteLook.Previous -> if (at == 0) 0 else changeColour(u(at) - u(at - 1))
                ByteLook.Above -> if (at - grid.width < grid.offset) 0 else changeColour(u(at) - u(at - grid.width))
                else -> if (u(at) shr (look.ordinal - ByteLook.Bit0.ordinal) and 1 == 1) 0xffffff else 0
            }
        }
        if (original != null) rgb = compared(rgb, span.any { it >= original.size || bytes[it] != original[it] })
        out[y * w + x] = rgb
    }
    return out
}

private fun compared(rgb: Int, changed: Boolean): Int {
    var out = 0
    for (shift in intArrayOf(16, 8, 0)) {
        val v = rgb shr shift and 255
        out = out or ((if (changed) (v * 77 + ((0xff4fa0 shr shift) and 255) * 179) shr 8 else (v * 90) shr 8) shl shift)
    }
    return out
}

private fun byteKindColour(b: Int) = when {
    b == 0 -> 0x101018
    b == 255 -> 0xffffff
    b in 0x20..0x7e -> 0x4da3ff
    b < 0x20 || b == 0x7f -> 0x53c28b
    else -> 0xf2803c
}

private fun changeColour(d: Int): Int {
    val s = ((d + 128) and 255) - 128
    return (if (s < 0) BELOW else ABOVE)[min(255, abs(s) * 2)]
}

private fun numberColour(v: Double, scale: Double, signed: Boolean): Int {
    if (!v.isFinite()) return NOT_FINITE
    val t = min(255.0, floor(abs(v) / scale * 255 + 0.5)).toInt()
    return if (!signed) t * 0x010101 else if (v < 0) BELOW[t] else ABOVE[t]
}

/**
 * The value drawn at full brightness: a size that 98 in 100 of the numbers in the picture stay under,
 * from up to 4096 of them spread over the whole file. Single bytes use their full range.
 */
internal fun byteScale(bytes: ByteArray, grid: ByteGrid, element: BufferElement, order: ByteOrder): Double {
    if (element.bytes == 1) return if (element.signed) 128.0 else 255.0
    val buffer = ByteBuffer.wrap(bytes).order(order)
    val cells = grid.columns.toLong() * grid.rows
    val n = min(4096L, cells)
    val seen = DoubleArray(n.toInt())
    var count = 0
    for (j in 0 until n) {
        val c = j * cells / n
        val span = grid.bytesAt((c % grid.columns).toInt(), (c / grid.columns).toInt())
        if (span.isEmpty() || span.last - span.first + 1 != element.bytes) continue
        val v = abs(element.read(buffer, span.first))
        if (v.isFinite()) seen[count++] = v
    }
    if (count == 0) return 1.0
    java.util.Arrays.sort(seen, 0, count)
    val high = seen[min(count - 1, count * 98 / 100)]
    return if (high > 0) high else if (seen[count - 1] > 0) seen[count - 1] else 1.0
}

private val plogp = DoubleArray(257) { if (it == 0) 0.0 else it * ln(it.toDouble()) / ln(2.0) }

/** Shannon entropy, in bits, of the 256 bytes around the 16-byte [block]. Random bytes come to about 7.2, since 256 of them never all differ. */
internal fun byteEntropy(bytes: ByteArray, block: Int): Double {
    val from = maxOf(0, block * 16 - 120)
    val to = minOf(bytes.size, block * 16 + 136)
    val count = IntArray(256)
    for (i in from until to) count[bytes[i].toInt() and 255]++
    var sum = 0.0
    for (c in count) sum += plogp[c]
    val n = to - from
    return maxOf(0.0, ln(n.toDouble()) / ln(2.0) - sum / n)
}

/** 256 colours through evenly spaced stops. */
private fun ramp(vararg stops: Int) = IntArray(256) { i ->
    val p = i / 255.0 * (stops.size - 1)
    val k = min(stops.size - 2, p.toInt())
    var rgb = 0
    for (shift in intArrayOf(16, 8, 0)) {
        val a = stops[k] shr shift and 255
        val b = stops[k + 1] shr shift and 255
        rgb = rgb or (floor(a + (b - a) * (p - k) + 0.5).toInt() shl shift)
    }
    rgb
}

private val ABOVE = ramp(0x000000, 0xb04a10, 0xff9a3c, 0xfff0c4)
private val BELOW = ramp(0x000000, 0x1f4fb0, 0x4aa8ff, 0xc8ecff)
private val ENTROPY = ramp(0x000004, 0x420a68, 0x932667, 0xdd513a, 0xfca50a, 0xfcffa4)

// ---- records -------------------------------------------------------------------------------

/**
 * One record of a file, for reading its fields by how far in they start. [records] hands these out.
 *
 * @property index which record this is, from 0
 * @property start its first byte
 * @property size how many bytes it has
 */
class ByteRecord internal constructor(private val from: ByteBuffer, val index: Int, val start: Int, val size: Int) {
    private fun at(offset: Int, bytes: Int): Int {
        require(offset >= 0 && offset + bytes <= size) { "a $bytes-byte field at $offset does not fit in a record of $size bytes" }
        return start + offset
    }

    /** A whole number, 0 to 255. */
    fun u8(offset: Int): Int = from.get(at(offset, 1)).toInt() and 255
    /** A whole number, -128 to 127. */
    fun i8(offset: Int): Int = from.get(at(offset, 1)).toInt()
    /** A 16-bit whole number, 0 to 65535. */
    fun u16(offset: Int): Int = from.getShort(at(offset, 2)).toInt() and 0xffff
    /** A 16-bit whole number, -32768 to 32767. */
    fun i16(offset: Int): Int = from.getShort(at(offset, 2)).toInt()
    /** A 32-bit whole number, 0 to about 4.3 billion. */
    fun u32(offset: Int): Long = from.getInt(at(offset, 4)).toLong() and 0xffffffffL
    /** A 32-bit whole number. */
    fun i32(offset: Int): Int = from.getInt(at(offset, 4))
    /** A 64-bit whole number. */
    fun i64(offset: Int): Long = from.getLong(at(offset, 8))
    /** A 16-bit float. */
    fun f16(offset: Int): Float = java.lang.Float.float16ToFloat(from.getShort(at(offset, 2)))
    /** A 32-bit float. */
    fun f32(offset: Int): Float = from.getFloat(at(offset, 4))
    /** A 64-bit float. */
    fun f64(offset: Int): Double = from.getDouble(at(offset, 8))
    /** [length] bytes as text, up to the first zero. */
    fun text(offset: Int, length: Int): String =
        String(ByteArray(length) { from.get(at(offset, length) + it) }.takeWhile { it != 0.toByte() }.toByteArray(), Charsets.ISO_8859_1)
}

/**
 * Read these bytes as records of [width] bytes each and turn every whole one into a value:
 *
 * ```
 * val points = bytes.records(24, offset = 80) { vec(f32(0), f32(4), f32(8)) }
 * ```
 *
 * @param offset where the first record starts
 * @param count how many to read; by default as many whole ones as there are
 * @param order which end of a number comes first
 */
fun <T> ByteArray.records(
    width: Int, offset: Int = 0, count: Int = Int.MAX_VALUE, order: ByteOrder = ByteOrder.LITTLE_ENDIAN, decode: ByteRecord.() -> T,
): List<T> {
    require(width >= 1) { "a record has at least 1 byte, got $width" }
    require(offset in 0..size) { "offset is 0 to $size, got $offset" }
    val buffer = ByteBuffer.wrap(this).order(order)
    return List(min(count, (size - offset) / width)) { ByteRecord(buffer, it, offset + it * width, width).decode() }
}

/**
 * Bytes picked out on a byte picture: [length] of them from [start], and again every [stride] bytes, [count]
 * times. A drag along the rows is one run ([count] 1); a drag down a column is the same field in each record.
 *
 * It says nothing about the width of the picture, so it means the same bytes whatever the width becomes.
 */
data class BytePick(val start: Int, val length: Int, val stride: Int = length, val count: Int = 1) {
    init {
        require(start >= 0 && length >= 1 && count >= 1) { "a pick needs start 0 or more, and length and count 1 or more: $this" }
        require(count == 1 || stride >= length) { "stride $stride is shorter than length $length" }
    }

    /** How many bytes are picked. */
    val size: Int get() = length * count

    /** From the first picked byte to the last, with any gaps between. */
    val span: IntRange get() = start until start + stride * (count - 1) + length

    /** Each run of neighbouring bytes. */
    val ranges: List<IntRange> get() = List(count) { start + it * stride until start + it * stride + length }

    operator fun contains(at: Int): Boolean = at in span && (at - start) % (if (count == 1) length + 1 else stride) < length

    /** The picked bytes of [from], joined together. */
    fun bytes(from: ByteArray): ByteArray = ByteArray(size) { from[start + it / length * stride + it % length] }

    /**
     * The records of [width] bytes that this pick touches, whole, each turned into a value. Give the same
     * [width] and [offset] as the picture.
     */
    fun <T> records(
        from: ByteArray, width: Int, offset: Int = 0, order: ByteOrder = ByteOrder.LITTLE_ENDIAN, decode: ByteRecord.() -> T,
    ): List<T> {
        val first = Math.floorDiv(maxOf(span.first, offset) - offset, width)
        val last = Math.floorDiv(span.last - offset, width)
        if (last < first) return emptyList()
        return from.records(width, min(from.size, offset + first * width), last - first + 1, order, decode)
    }
}
