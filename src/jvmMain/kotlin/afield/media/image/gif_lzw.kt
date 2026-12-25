@file:afield.runtime.completion.CompletionCategory("Imaging")

package afield.media.image

import java.io.ByteArrayOutputStream

/**
 * The compressor inside a GIF: LZW with codes that grow from 3 to 12 bits, as the GIF89a
 * specification (CompuServe, 1990) lays it out.
 *
 * [lzw] compresses a row of palette indices. The [LzwStream] it returns holds the bytes and also the
 * account of them: every [LzwCode], the run of pixels it stands for, and how many bits it took. That
 * account is what `Gif.bits` paints, and it adds up exactly:
 *
 * ```
 * val s = lzw(indices, minCodeSize = 2)
 * s.codes.sumOf { it.bits } + s.controlBits == s.data.size * 8
 * ```
 *
 * The dictionary is a tree. Each entry is a string of pixels that has been written before, one pixel
 * longer than the entry it hangs from, so asking "has this string been seen?" is one step down the tree.
 * [LzwCoder] holds that tree together with the bits written so far; the GIF encoder in `gif.kt` also
 * reads it, to find out which strings would be cheap before it settles on a pixel's colour.
 */

/**
 * One code of an [LzwStream], and the pixels it paints.
 *
 * @property start the first pixel, counted along the rows from the frame's top left
 * @property length how many pixels in a row this one code stands for
 * @property code the number written
 * @property bits how many bits the number took, 3 to 12
 * @property at where in the data the number starts, in bits; the lowest bit of the first byte is 0
 */
data class LzwCode(
    val start: Int,
    val length: Int,
    val code: Int,
    val bits: Int,
    val at: Int
)

/**
 * A finished LZW stream and what is in it.
 *
 * @property data the compressed bytes, before GIF cuts them into blocks of 255
 * @property codes every code that paints pixels, in order
 * @property controlBits the bits that paint nothing: each "forget the dictionary" code, the end code, and
 *   the empty bits that fill the last byte
 * @property clears where the dictionary was forgotten, as positions in [codes]; the first is always 0
 */
class LzwStream(
    val data: ByteArray,
    val codes: List<LzwCode>,
    val controlBits: Int,
    val clears: List<Int>
) {
    /** For each pixel, the position in [codes] of the code that paints it. */
    fun codeOfPixel(): IntArray {
        val out = IntArray(codes.lastOrNull()?.let { it.start + it.length } ?: 0)
        codes.forEachIndexed { k, c -> out.fill(k, c.start, c.start + c.length) }
        return out
    }

    /** For each pixel, its even share of the code that paints it, in bits. */
    fun bitsOfPixel(): FloatArray {
        val out = FloatArray(codes.lastOrNull()?.let { it.start + it.length } ?: 0)
        for (c in codes) out.fill(c.bits.toFloat() / c.length, c.start, c.start + c.length)
        return out
    }

    override fun toString() =
        "LzwStream(${data.size} bytes, ${codes.size} codes, %.1f pixels a code)".format(codes.sumOf { it.length }.toDouble() / maxOf(1, codes.size))
}

/**
 * Compress [indices], each below `1 shl minCodeSize`, as a GIF frame's image data.
 *
 * At every pixel it takes the longest string the dictionary already holds, writes that string's number, and
 * adds the string plus the pixel that broke it as a new entry.
 *
 * @param minCodeSize bits needed for one palette index, 2 to 8; a two-colour picture still uses 2
 */
fun lzw(indices: IntArray, minCodeSize: Int): LzwStream {
    val coder = LzwCoder(minCodeSize)
    var at = 0
    while (at < indices.size) {
        coder.clearIfStale()
        coder.learn(indices[at])
        var node = coder.root(indices[at])
        var length = 1
        while (at + length < indices.size) {
            val next = coder.child(node, indices[at + length])
            if (next < 0) break
            node = next
            length++
        }
        coder.put(node, at, length)
        at += length
    }
    return coder.finish()
}

/**
 * The LZW dictionary and the bits written so far, one code at a time.
 *
 * For each code, in this order: [clearIfStale], choose the string, [learn] its first pixel (which completes
 * the entry the last code opened), then [put] it. After [learn] the string may have gained a child:
 * the entry just completed can be the very next one used.
 */
class LzwCoder(val minCodeSize: Int) {
    init {
        require(minCodeSize in 2..8) { "GIF's minimum code size is 2 to 8, got $minCodeSize" }
    }

    /** How many different pixels there can be. The code after them clears the dictionary; the next ends the data. */
    val roots = 1 shl minCodeSize

    // The tree, as each entry's last pixel, first child and next sibling.
    private val symbols = IntArray(MAX_CODES)
    private val firstChild = IntArray(MAX_CODES)
    private val nextSibling = IntArray(MAX_CODES)
    private var next = roots + 2
    private var width = minCodeSize + 1
    private var last = -1

    private val out = ByteArrayOutputStream()
    private var held = 0L
    private var heldBits = 0
    private var written = 0
    private val codes = ArrayList<LzwCode>()
    private val clears = ArrayList<Int>()
    private var controlBits = 0

    // Since the dictionary filled up: pixels and bits of the current stretch, and the best stretch yet.
    private var stretchPixels = 0
    private var stretchBits = 0
    private var bestRate = Double.MAX_VALUE

    init {
        clear()
    }

    /** The entry for the single pixel [symbol]. */
    fun root(symbol: Int): Int = symbol

    /** The entry for [node]'s string with [symbol] after it, or -1 when it has not been seen. */
    fun child(node: Int, symbol: Int): Int {
        var c = firstChild[node]
        while (c >= 0) {
            if (symbols[c] == symbol) return c
            c = nextSibling[c]
        }
        return -1
    }

    /** The first entry one pixel longer than [node], or -1; [siblingOf] gives the rest. */
    fun childOf(node: Int): Int = firstChild[node]

    /** The next entry that shares [node]'s parent, or -1. */
    fun siblingOf(node: Int): Int = nextSibling[node]

    /** The last pixel of [node]'s string. */
    fun symbolOf(node: Int): Int = symbols[node]

    /** The entry most recently written with [put], or -1 straight after a clear. */
    val lastWritten: Int get() = last

    /** Bits the next code will take. */
    val codeBits: Int get() = width

    /**
     * A full dictionary (4096 entries) learns nothing more. Keep using it while it still fits the picture,
     * and forget it when a stretch costs clearly more per pixel than the best stretch did.
     */
    fun clearIfStale() {
        if (next < MAX_CODES || stretchBits < STRETCH_BITS) return
        val rate = stretchBits.toDouble() / stretchPixels
        if (rate > bestRate * STALE) clear()
        else {
            bestRate = minOf(bestRate, rate)
            stretchBits = 0
            stretchPixels = 0
        }
    }

    /** Add the entry "the last string written, then [symbol]", if there is a last string and there is room. */
    fun learn(symbol: Int) {
        if (last < 0 || next == MAX_CODES) return
        symbols[next] = symbol
        firstChild[next] = -1
        nextSibling[next] = firstChild[last]
        firstChild[last] = next
        advance()
    }

    /** Write the code for [node], which paints the [length] pixels from [start]. */
    fun put(node: Int, start: Int, length: Int) {
        codes += LzwCode(start, length, node, width, written)
        write(node)
        if (next == MAX_CODES) {
            stretchBits += width
            stretchPixels += length
        }
        last = node
    }

    /** Write the end code, fill the last byte, and hand over the stream. */
    fun finish(): LzwStream {
        // The decoder adds an entry for the last code too, and may widen its codes because of it.
        if (last >= 0 && next < MAX_CODES) advance()
        control(roots + 1)
        val pad = (8 - written % 8) % 8
        controlBits += pad
        if (heldBits > 0) out.write(held.toInt() and 0xff)
        return LzwStream(out.toByteArray(), codes, controlBits, clears)
    }

    private fun advance() {
        if (next == 1 shl width && width < 12) width++
        next++
    }

    private fun clear() {
        control(roots)
        clears += codes.size
        firstChild.fill(-1, 0, roots)
        nextSibling.fill(-1, 0, roots)
        for (s in 0 until roots) symbols[s] = s
        next = roots + 2
        width = minCodeSize + 1
        last = -1
        stretchBits = 0
        stretchPixels = 0
        bestRate = Double.MAX_VALUE
    }

    private fun control(code: Int) {
        controlBits += width
        write(code)
    }

    private fun write(code: Int) {
        held = held or (code.toLong() shl heldBits)
        heldBits += width
        written += width
        while (heldBits >= 8) {
            out.write(held.toInt() and 0xff)
            held = held shr 8
            heldBits -= 8
        }
    }

    private companion object {
        const val MAX_CODES = 4096
        const val STRETCH_BITS = 1500
        const val STALE = 1.05
    }
}
