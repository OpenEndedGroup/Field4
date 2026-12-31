@file:afield.runtime.completion.CompletionCategory("Math")

package afield.math.coding

import java.math.BigInteger
import kotlin.math.log2

/**
 * Arithmetic coding: a whole message as one number.
 *
 * Every message a [SymbolModel] can write has a stretch of the line from 0 to 1 to itself, as long as
 * the message is likely. [interval] finds that stretch exactly, however long the message, and
 * [CodeInterval] gives the shortest number inside it. [encode] does the same for real work, with
 * 32-bit arithmetic and bits that leave as soon as they are certain, and [decode] reads them back.
 */

/**
 * A row of bits, packed eight to the byte.
 *
 * @property size How many bits.
 */
class BitString internal constructor(private val packed: ByteArray, val size: Int) {
    /** Bit [i]: 0 or 1. Past the end, 0. */
    operator fun get(i: Int): Int = if (i < size) (packed[i shr 3].toInt() shr (7 - (i and 7))) and 1 else 0

    /** The bits in bytes; the last is filled up with 0s. */
    fun toByteArray(): ByteArray = packed.copyOf()

    /** The bits as `0` and `1`. */
    override fun toString(): String = String(CharArray(size) { '0' + get(it) })

    override fun equals(other: Any?): Boolean = other is BitString && size == other.size && packed.contentEquals(other.packed)

    override fun hashCode(): Int = 31 * size + packed.contentHashCode()
}

internal class BitWriter {
    private var packed = ByteArray(64)
    var size = 0
        private set

    fun put(bit: Int) {
        if (size shr 3 == packed.size) packed = packed.copyOf(packed.size * 2)
        if (bit == 1) packed[size shr 3] = (packed[size shr 3].toInt() or (128 shr (size and 7))).toByte()
        size++
    }

    fun done() = BitString(packed.copyOf((size + 7) / 8), size)
}

private const val TOP = 1L shl 32
private const val HALF = TOP / 2
private const val QUARTER = TOP / 4

/**
 * [message] as bits. They number at most two more than its [price], however long it is, give or take a
 * few hundredths of a bit lost to 32-bit arithmetic in a very long one.
 *
 * The coder keeps the ends of the current stretch in two 32-bit registers. When both ends are in the
 * same half of the line the next bit is certain: it goes out and the half is blown up to the whole.
 * When the ends are either side of the middle but close, the middle half is blown up and the bit owed
 * is remembered until it is known which way the next one goes.
 */
fun SymbolModel.encode(message: IntArray): BitString {
    val out = BitWriter()
    var low = 0L
    var high = TOP - 1
    var owed = 0
    fun put(bit: Int) {
        out.put(bit)
        while (owed > 0) {
            out.put(1 - bit)
            owed--
        }
    }
    for (i in message.indices) {
        val shares = shares(message, i)
        var from = 0
        for (s in 0 until message[i]) from += shares[s]
        val range = high - low + 1
        high = low + range * (from + shares[message[i]]) / WHOLE - 1
        low += range * from / WHOLE
        while (true) {
            if (high < HALF) put(0)
            else if (low >= HALF) {
                put(1)
                low -= HALF
                high -= HALF
            } else if (low >= QUARTER && high < HALF + QUARTER) {
                owed++
                low -= QUARTER
                high -= QUARTER
            } else break
            low = low * 2
            high = high * 2 + 1
        }
    }
    // Two more bits name a quarter of the line that lies wholly inside what is left.
    if (message.isNotEmpty()) {
        owed++
        put(if (low < QUARTER) 0 else 1)
    }
    return out.done()
}

/** The first [count] symbols of the message in [bits]. The number never says where to stop, so you must. */
fun SymbolModel.decode(bits: BitString, count: Int): IntArray {
    val message = IntArray(count)
    var low = 0L
    var high = TOP - 1
    var next = 0
    var value = 0L
    repeat(32) { value = value * 2 + bits[next++] }
    for (i in 0 until count) {
        val shares = shares(message, i)
        val range = high - low + 1
        val symbol = symbolAt(shares, (((value - low + 1) * WHOLE - 1) / range).toInt())
        message[i] = symbol
        var from = 0
        for (s in 0 until symbol) from += shares[s]
        high = low + range * (from + shares[symbol]) / WHOLE - 1
        low += range * from / WHOLE
        while (true) {
            if (high < HALF) Unit
            else if (low >= HALF) {
                low -= HALF
                high -= HALF
                value -= HALF
            } else if (low >= QUARTER && high < HALF + QUARTER) {
                low -= QUARTER
                high -= QUARTER
                value -= QUARTER
            } else break
            low = low * 2
            high = high * 2 + 1
            value = value * 2 + bits[next++]
        }
    }
    return message
}

/**
 * The stretch of the line from 0 to 1 that belongs to one message, exactly: it starts at
 * [start] / 2^[scale] and is [length] / 2^[scale] long.
 */
class CodeInterval(val start: BigInteger, val length: BigInteger, val scale: Int) {
    /** How many bits it takes to say something this unlikely: -log2 of the length. */
    val bits: Double
        get() {
            // Only the top 60 bits of the length matter to a Double.
            val drop = maxOf(0, length.bitLength() - 60)
            return scale - drop - log2(length.shiftRight(drop).toDouble())
        }

    /** The stretch that [symbol] has of this one, when the next symbols have [shares]. */
    fun narrow(shares: IntArray, symbol: Int): CodeInterval {
        var from = 0
        for (s in 0 until symbol) from += shares[s]
        return CodeInterval(
            start.shiftLeft(WHOLE_BITS) + length * from.toBigInteger(),
            length * shares[symbol].toBigInteger(),
            scale + WHOLE_BITS,
        )
    }

    /** Where the stretch starts, cut off after [digits] decimal digits. */
    fun startDecimal(digits: Int): String = "0." + (start * BigInteger.TEN.pow(digits)).shiftRight(scale).toString().padStart(digits, '0')

    /** Where the stretch ends, cut off after [digits] decimal digits. */
    fun endDecimal(digits: Int): String {
        val end = ((start + length) * BigInteger.TEN.pow(digits)).shiftRight(scale)
        return if (end == BigInteger.TEN.pow(digits)) "1." + "0".repeat(digits) else "0." + end.toString().padStart(digits, '0')
    }

    /**
     * The shortest decimal that names this stretch and nothing outside it: whatever digits are written
     * after it, the number is still inside.
     */
    fun shortestDecimal(): String = shortest(BigInteger.TEN)?.let { "0.$it" } ?: "0"

    /** The shortest row of bits after the point that names this stretch and nothing outside it. */
    fun shortestBinary(): String = shortest(BigInteger.TWO) ?: ""

    // The first cell [m, m + 1) / base^k that fits inside, for the smallest k that has one.
    private fun shortest(base: BigInteger): String? {
        if (start.signum() == 0 && length.bitLength() == scale + 1) return null // the whole line
        val one = BigInteger.ONE.shiftLeft(scale)
        // No cell fits before it is as short as the stretch.
        var k = maxOf(1, (bits / log2(base.toDouble()) - 1e-6).toInt())
        while (true) {
            val cells = base.pow(k)
            val m = (start * cells + one - BigInteger.ONE).shiftRight(scale)
            if ((m + BigInteger.ONE).shiftLeft(scale) <= (start + length) * cells) return m.toString(base.toInt()).padStart(k, '0')
            k++
        }
    }

    companion object {
        /** The whole line from 0 to 1: the message with nothing in it. */
        val ALL: CodeInterval = CodeInterval(BigInteger.ZERO, BigInteger.ONE, 0)
    }
}

/** The stretch of the line that belongs to every text beginning with [message], exactly. */
fun SymbolModel.interval(message: IntArray): CodeInterval =
    message.indices.fold(CodeInterval.ALL) { stretch, i -> stretch.narrow(shares(message, i), message[i]) }

/**
 * What the number 0.[digits] says: the symbols that are certain however the number goes on. At most
 * [most] of them.
 */
fun SymbolModel.read(digits: String, most: Int = 400): IntArray {
    require(digits.all { it in '0'..'9' }) { "only the digits after the point" }
    val said = IntArray(most)
    // The number is somewhere from low / one up to high / one. `one` stands for the stretch read so far.
    var one = BigInteger.TEN.pow(digits.length)
    var low = if (digits.isEmpty()) BigInteger.ZERO else BigInteger(digits)
    var high = low + BigInteger.ONE
    for (i in 0 until most) {
        val shares = shares(said, i)
        low = low.shiftLeft(WHOLE_BITS)
        high = high.shiftLeft(WHOLE_BITS)
        val symbol = symbolAt(shares, (low / one).toInt())
        var from = 0
        for (s in 0 until symbol) from += shares[s]
        if (high > one * (from + shares[symbol]).toBigInteger()) return said.copyOf(i)
        said[i] = symbol
        low -= one * from.toBigInteger()
        high -= one * from.toBigInteger()
        one *= shares[symbol].toBigInteger()
    }
    return said
}
