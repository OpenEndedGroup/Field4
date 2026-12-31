@file:afield.runtime.completion.CompletionCategory("Math")

package afield.math.coding

import afield.geometry.path.FLine
import kotlin.math.abs

/**
 * QR codes drawn and read from scratch: a [ReedSolomon] code laid out in a square.
 *
 * [QrCode.of] turns a text into squares, and [QrCode.read] turns squares back into the text and mends what is wrong
 * with them. The patterns, the order of the bytes and the masks follow the QR standard (ISO/IEC 18004), so an ordinary QR reader can
 * read what is drawn. The ten smallest sizes are here, up to 57 squares a side.
 */

/**
 * How much of a [QrCode] is spare, under the standard's names. The more, the more of the drawing can be wrong,
 * and the more squares it takes to say the same thing.
 *
 * @property mends about how much of the code can be wrong and still be read, from 0 to 1
 */
enum class QrLevel(val mends: Double, internal val mark: Int, internal val sparesInBlock: IntArray, internal val blocks: IntArray) {
    /** About a fourteenth of it can be wrong. */
    L(0.07, 1, intArrayOf(7, 10, 15, 20, 26, 18, 20, 24, 30, 18), intArrayOf(1, 1, 1, 1, 1, 2, 2, 2, 2, 4)),

    /** About a seventh of it can be wrong. */
    M(0.15, 0, intArrayOf(10, 16, 26, 18, 24, 16, 18, 22, 22, 26), intArrayOf(1, 1, 1, 2, 2, 4, 4, 4, 5, 5)),

    /** About a quarter of it can be wrong. */
    Q(0.25, 3, intArrayOf(13, 22, 18, 26, 18, 24, 18, 22, 20, 24), intArrayOf(1, 1, 2, 2, 4, 4, 6, 6, 8, 8)),

    /** Nearly a third of it can be wrong. */
    H(0.30, 2, intArrayOf(17, 28, 22, 16, 22, 28, 26, 26, 24, 28), intArrayOf(1, 1, 2, 4, 4, 4, 5, 6, 8, 8)),
}

/** What [QrCode.read] found. */
class QrReading(
    /** The text, or null when there is too much damage to say. */
    val text: String?,
    /** How many of the bytes were wrong. Only the blocks that could be mended are counted. */
    val wrong: Int,
    /** For each block of the code, how many of its bytes were wrong, or null when that was too many. */
    val blocks: List<Int?>,
    /** How many wrong bytes each block can stand. */
    val limit: Int,
)

/**
 * A QR code: [size] by [size] squares, dark or light. [of] makes one.
 *
 * ```kotlin
 * val code = QrCode.of("https://openendedgroup.com", QrLevel.H)
 * lines(code.toFLine(cell = 8.0), channel = "code")
 * QrCode.read(code.size) { x, y -> code[x, y] }.text
 * ```
 *
 * @property version its size, 1 to 10: each is four squares bigger than the last
 * @property level how much of it is spare
 * @property mask which of eight patterns its bytes were combined with, to break up large areas of one colour
 */
class QrCode private constructor(val version: Int, val level: QrLevel, val mask: Int, private val dark: Array<BooleanArray>) {
    /** Squares along a side. */
    val size: Int get() = dark.size

    private val layout = Layout.of(version)

    /** Whether the square at column [x], row [y] is dark. */
    operator fun get(x: Int, y: Int): Boolean = dark[y][x]

    /** Which byte the square at column [x], row [y] belongs to, in the order they are laid down; -1 for the fixed patterns. */
    fun byteAt(x: Int, y: Int): Int = layout.owner[y][x]

    /** How many bytes there are. The first [data] of them hold the text, and the rest are spare. */
    val bytes: Int get() = layout.bytes

    /** How many of the [bytes] are not spare. */
    val data: Int get() = layout.bytes - level.sparesInBlock[version - 1] * level.blocks[version - 1]

    /** The dark squares as one filled line, [cell] to a side, with the top left corner at [x0], [y0]. */
    fun toFLine(cell: Double = 1.0, x0: Double = 0.0, y0: Double = 0.0): FLine {
        val line = FLine()
        for (y in 0 until size) {
            var x = 0
            while (x < size) {
                val from = x
                while (x < size && dark[y][x]) x++
                // Neighbours in a row are one rectangle, so that no hairline shows between them.
                if (x > from) line.square(x0 + from * cell, y0 + y * cell, (x - from) * cell, cell)
                x++
            }
        }
        line.properties["filled"] = true
        line.properties["stroked"] = false
        return line
    }

    override fun toString(): String = "QrCode(version $version, $size by $size, level $level, mask $mask)"

    companion object {
        /**
         * The smallest code that holds [text], with [level] spares. [mask] is chosen as the standard asks when left out.
         * A text that needs more than size 10 is refused.
         */
        fun of(text: String, level: QrLevel = QrLevel.M, mask: Int? = null): QrCode {
            require(mask == null || mask in 0..7) { "mask is 0 to 7, not $mask" }
            val said = text.encodeToByteArray()
            fun bitsFor(version: Int) = 4 + (if (version < 10) 8 else 16) + 8 * said.size
            val version = (1..10).firstOrNull { bitsFor(it) <= 8 * dataBytes(it, level) }
                ?: throw IllegalArgumentException("${said.size} bytes of text is too long: at level $level there is room for ${dataBytes(10, level) - 3}")
            // Four bits for "bytes follow", how many, the bytes, and filling.
            val room = dataBytes(version, level)
            val bits = BitWriter()
            bits.number(0b0100, 4)
            bits.number(said.size, if (version < 10) 8 else 16)
            for (b in said) bits.number(b.toInt() and 255, 8)
            bits.number(0, minOf(4, 8 * room - bits.size))
            while (bits.size % 8 != 0) bits.put(0)
            var filler = 0xEC
            while (bits.size < 8 * room) {
                bits.number(filler, 8)
                filler = filler xor 0xEC xor 0x11
            }
            val packed = bits.done().toByteArray()
            val data = IntArray(room) { packed[it].toInt() and 255 }
            val all = shuffled(data, version, level)
            fun drawn(mask: Int) = draw(all, version, level, mask)
            val best = mask ?: (0..7).minBy { ugliness(drawn(it)) }
            return QrCode(version, level, best, drawn(best))
        }

        /**
         * Read the code whose squares are [dark] at column x, row y. [size] is how many there are along a side. It has to be upright and whole in outline;
         * finding a code in a photograph is another matter.
         */
        fun read(size: Int, dark: (x: Int, y: Int) -> Boolean): QrReading {
            val version = (size - 17) / 4
            require(version in 1..10 && version * 4 + 17 == size) { "a code here has 21, 25, ... or 57 squares a side, not $size" }
            // How it was made is written twice, and any three of its fifteen bits can be wrong.
            val (level, mask, _) = [0, 1].map { copy ->
                val seen = formatPlaces(size, copy).foldIndexed(0) { i, sum, (x, y) -> if (dark(x, y)) sum or (1 shl i) else sum }
                QrLevel.entries.flatMap { l -> (0..7).map { m -> Triple(l, m, Integer.bitCount(formatBits(l, m) xor seen)) } }.minBy { it.third }
            }.minBy { it.third }
            val layout = Layout.of(version)
            val bytes = IntArray(layout.bytes)
            for ((i, at) in layout.order.withIndex()) {
                val (x, y) = at
                if (dark(x, y) != masked(mask, x, y)) bytes[i / 8] = bytes[i / 8] or (128 shr i % 8)
            }
            // Deal the bytes back into their blocks and mend each one.
            val spares = level.sparesInBlock[version - 1]
            val code = ReedSolomon(spares, firstRoot = 0)
            val places = blockPlaces(version, level)
            val before = places.map { at -> IntArray(at.size) { bytes[at[it]] } }
            val mended = before.map { code.mend(it) }
            val counts = mended.map { it?.changed?.size }
            val text = if (mended.any { it == null }) null else said(mended.flatMap { it!!.word.dropLast(spares) }, version)
            return QrReading(text, counts.sumOf { it ?: 0 }, counts, spares / 2)
        }

        private fun BitWriter.number(value: Int, bits: Int) { for (k in bits - 1 downTo 0) put(value shr k and 1) }

        private fun said(data: List<Int>, version: Int): String? {
            fun bits(from: Int, count: Int) = (from until from + count).fold(0) { sum, i -> sum * 2 + (data[i / 8] shr (7 - i % 8) and 1) }
            if (bits(0, 4) != 0b0100) return null
            val wide = if (version < 10) 8 else 16
            val count = bits(4, wide)
            if (4 + wide + 8 * count > 8 * data.size) return null
            return ByteArray(count) { bits(4 + wide + 8 * it, 8).toByte() }.decodeToString()
        }

        private fun dataBytes(version: Int, level: QrLevel) =
            Layout.of(version).bytes - level.sparesInBlock[version - 1] * level.blocks[version - 1]

        /** For each block, where in the finished run of bytes its own are: dealt out in turn, data first and then the spares. */
        private fun blockPlaces(version: Int, level: QrLevel): List<IntArray> {
            val total = Layout.of(version).bytes
            val blocks = level.blocks[version - 1]
            val spares = level.sparesInBlock[version - 1]
            // The last few blocks are one byte longer when it does not divide evenly.
            val short = blocks - total % blocks
            val sizes = IntArray(blocks) { total / blocks - spares + if (it >= short) 1 else 0 }
            val places = List(blocks) { ArrayList<Int>() }
            var next = 0
            for (i in 0 until sizes.last()) for (b in 0 until blocks) if (i < sizes[b]) places[b] += next++
            for (i in 0 until spares) for (b in 0 until blocks) places[b] += next++
            return places.map { it.toIntArray() }
        }

        private fun shuffled(data: IntArray, version: Int, level: QrLevel): IntArray {
            val spares = level.sparesInBlock[version - 1]
            val code = ReedSolomon(spares, firstRoot = 0)
            val out = IntArray(Layout.of(version).bytes)
            var from = 0
            for (places in blockPlaces(version, level)) {
                val word = code.encode(data.copyOfRange(from, from + places.size - spares))
                from += places.size - spares
                for (i in word.indices) out[places[i]] = word[i]
            }
            return out
        }

        private fun draw(bytes: IntArray, version: Int, level: QrLevel, mask: Int): Array<BooleanArray> {
            val layout = Layout.of(version)
            val dark = Array(layout.size) { layout.fixed[it].copyOf() }
            for ((i, at) in layout.order.withIndex()) {
                val (x, y) = at
                val bit = i < 8 * bytes.size && bytes[i / 8] shr (7 - i % 8) and 1 == 1
                dark[y][x] = bit != masked(mask, x, y)
            }
            val format = formatBits(level, mask)
            for (copy in 0..1) for ((i, at) in formatPlaces(layout.size, copy).withIndex()) dark[at.second][at.first] = format shr i and 1 == 1
            return dark
        }

        private fun masked(mask: Int, x: Int, y: Int): Boolean = when (mask) {
            0 -> (x + y) % 2
            1 -> y % 2
            2 -> x % 3
            3 -> (x + y) % 3
            4 -> (x / 3 + y / 2) % 2
            5 -> x * y % 2 + x * y % 3
            6 -> (x * y % 2 + x * y % 3) % 2
            else -> ((x + y) % 2 + x * y % 3) % 2
        } == 0

        /** Two bits of level and three of mask, with ten spare bits: a remainder again, this time of single bits. */
        private fun formatBits(level: QrLevel, mask: Int): Int {
            val data = level.mark shl 3 or mask
            return (data shl 10 or remainder(data, 10, 0x537)) xor 0x5412
        }

        /** What is left when [value], moved up [places], is divided by [by] without carries. */
        private fun remainder(value: Int, places: Int, by: Int): Int {
            var left = value
            repeat(places) { left = left shl 1 xor (left shr places - 1 and 1) * by }
            return left and (1 shl places) - 1
        }

        private fun formatPlaces(size: Int, copy: Int): List<Pair<Int, Int>> =
            if (copy == 0) (0..5).map { 8 to it } + listOf(8 to 7, 8 to 8, 7 to 8) + (9..14).map { 14 - it to 8 }
            else (0..7).map { size - 1 - it to 8 } + (8..14).map { 8 to size - 15 + it }

        /** The standard's score for how hard a code is to scan: long runs, blocks, look-alikes of the corners, and a poor balance. */
        private fun ugliness(dark: Array<BooleanArray>): Int {
            val n = dark.size
            var sum = 0
            val corner = [true, false, true, true, true, false, true]
            for (across in [true, false]) for (row in 0 until n) {
                fun at(i: Int) = if (across) dark[row][i] else dark[i][row]
                var run = 1
                for (i in 1..n) {
                    if (i < n && at(i) == at(i - 1)) run++
                    else {
                        if (run >= 5) sum += run - 2
                        run = 1
                    }
                }
                for (i in 0..n - 11) {
                    fun corner(from: Int) = corner.indices.all { at(from + it) == corner[it] }
                    if (corner(i) && (7..10).none { at(i + it) } || corner(i + 4) && (0..3).none { at(i + it) }) sum += 40
                }
            }
            for (y in 1 until n) for (x in 1 until n)
                if (dark[y][x] == dark[y - 1][x] && dark[y][x] == dark[y][x - 1] && dark[y][x] == dark[y - 1][x - 1]) sum += 3
            val filled = dark.sumOf { row -> row.count { it } }
            return sum + abs(filled * 20 - n * n * 10) / (n * n) * 10
        }
    }

    /** Where everything goes in a code of one version: the fixed patterns, and the order the bits are laid in. */
    private class Layout(version: Int) {
        val size = 17 + 4 * version
        val fixed = Array(size) { BooleanArray(size) }
        val owner = Array(size) { IntArray(size) }
        val order = ArrayList<Pair<Int, Int>>()
        val bytes: Int

        init {
            val taken = Array(size) { BooleanArray(size) }
            fun put(x: Int, y: Int, isDark: Boolean) {
                if (x !in 0 until size || y !in 0 until size) return
                fixed[y][x] = isDark
                taken[y][x] = true
            }
            for (i in 0 until size) {
                put(6, i, i % 2 == 0)
                put(i, 6, i % 2 == 0)
            }
            // The three big eyes, with a light border.
            for ((cx, cy) in [3 to 3, size - 4 to 3, 3 to size - 4]) for (dy in -4..4) for (dx in -4..4) {
                val ring = maxOf(abs(dx), abs(dy))
                put(cx + dx, cy + dy, ring != 2 && ring != 4)
            }
            // The small ones, on a grid that keeps clear of the big ones.
            val middles = when (version) {
                1 -> []
                in 2..6 -> [6, size - 7]
                else -> [6, size / 2, size - 7]
            }
            for (cx in middles) for (cy in middles) {
                if (cx == 6 && cy == 6 || cx == 6 && cy == size - 7 || cx == size - 7 && cy == 6) continue
                for (dy in -2..2) for (dx in -2..2) put(cx + dx, cy + dy, maxOf(abs(dx), abs(dy)) != 1)
            }
            for (copy in 0..1) for ((x, y) in formatPlaces(size, copy)) put(x, y, false)
            put(8, size - 8, true)
            if (version >= 7) {
                val said = version shl 12 or remainder(version, 12, 0x1F25)
                for (i in 0 until 18) {
                    val along = size - 11 + i % 3
                    put(along, i / 3, said shr i and 1 == 1)
                    put(i / 3, along, said shr i and 1 == 1)
                }
            }
            // Two columns at a time from the right, up and then down, stepping over the dotted column.
            var right = size - 1
            var up = true
            while (right > 0) {
                if (right == 6) right = 5
                for (k in 0 until size) for (x in [right, right - 1]) {
                    val y = if (up) size - 1 - k else k
                    if (!taken[y][x]) order += x to y
                }
                up = !up
                right -= 2
            }
            bytes = order.size / 8
            for (row in owner) row.fill(-1)
            for ((i, at) in order.withIndex()) if (i / 8 < bytes) owner[at.second][at.first] = i / 8
        }

        companion object {
            private val made = arrayOfNulls<Layout>(11)
            fun of(version: Int): Layout = synchronized(made) { made[version] ?: Layout(version).also { made[version] = it } }
        }
    }
}

private fun FLine.square(x: Double, y: Double, w: Double, h: Double) =
    moveTo(x, y).lineTo(x + w, y).lineTo(x + w, y + h).lineTo(x, y + h).close()
