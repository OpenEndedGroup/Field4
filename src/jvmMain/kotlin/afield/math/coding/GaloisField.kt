@file:afield.runtime.completion.CompletionCategory("Math")

package afield.math.coding

/**
 * Arithmetic in which the answer is always another byte.
 *
 * A [GaloisField] holds a fixed number of values, a power of two, and has all four operations of
 * ordinary arithmetic on them. Any of its numbers can be added to, multiplied by or divided by any
 * other (except by 0), and nothing is ever rounded or too big. So the algebra of polynomials and
 * straight lines works on data, exactly. [ReedSolomon] is built from it.
 */

/** The field of 256 numbers that QR codes and many file formats use: bytes, with 2 as the [GaloisField.generator]. */
val GF256: GaloisField = GaloisField(8, polynomial = 0x11D)

/** The field of 16 numbers, small enough to print its whole times table. */
val GF16: GaloisField = GaloisField(4, polynomial = 0x13)

/**
 * The finite field with 2 to the power [bits] numbers in it, written as the whole numbers from 0 to [size] - 1.
 *
 * Adding is exclusive or, so every number is its own negative. Multiplying is long multiplication without
 * carries, brought back into range by [polynomial] in the way a clock brings back the hours. Every number
 * except 0 is some power of the [generator], so a product is a sum of two [log]s, and that is how [times] works.
 *
 * ```kotlin
 * val c = GF256.times(87, 131)      // 49: another byte
 * GF256.over(c, 131)                // 87 again, exactly
 * ```
 *
 * @property bits how many bits a number has, 2 to 16
 * @property polynomial what products are brought back into range by, as bits, with the highest at place [bits]
 * @property generator the number whose powers are all the others
 */
class GaloisField(val bits: Int, val polynomial: Int, val generator: Int = 2) {
    /** How many numbers there are, 0 among them. */
    val size: Int = 1 shl bits

    // Powers of the generator, twice over, so that the sum of two logs needs no wrapping.
    private val powers = IntArray(2 * (size - 1))
    private val logs = IntArray(size) { -1 }

    init {
        require(bits in 2..16) { "a field here has 2 to 16 bits, not $bits" }
        require(polynomial shr bits == 1) { "the polynomial for $bits bits has its highest 1 at place $bits: 0x${polynomial.toString(16)} does not" }
        require(generator in 2 until size) { "the generator is one of the numbers from 2 to ${size - 1}, not $generator" }
        var x = 1
        for (i in 0 until size - 1) {
            require(logs[x] < 0) {
                "0x${polynomial.toString(16)} with $generator does not make a field with every number a power of $generator: only $i of the ${size - 1} turn up"
            }
            powers[i] = x
            powers[i + size - 1] = x
            logs[x] = i
            x = multiplySlowly(x, generator)
            require(x != 0) { "0x${polynomial.toString(16)} does not make a field: a product of two numbers came to 0" }
        }
    }

    /** The product found by hand: shift, exclusive or, and bring back into range. [times] looks it up instead. */
    internal fun multiplySlowly(a: Int, b: Int): Int {
        var sum = 0
        var shifted = a
        for (place in 0 until bits) {
            if (b shr place and 1 == 1) sum = sum xor shifted
            shifted = shifted shl 1
            if (shifted >= size) shifted = shifted xor polynomial
        }
        return sum
    }

    /** [a] + [b], which is also [a] - [b]: exclusive or. */
    fun plus(a: Int, b: Int): Int = a xor b

    /** [a] × [b]. */
    fun times(a: Int, b: Int): Int = if (a == 0 || b == 0) 0 else powers[logs[a] + logs[b]]

    /** [a] ÷ [b]: the number that [times] [b] is [a]. */
    fun over(a: Int, b: Int): Int {
        if (b == 0) throw ArithmeticException("nothing can be divided by 0, in this field either")
        return if (a == 0) 0 else powers[logs[a] + size - 1 - logs[b]]
    }

    /** [a] multiplied by itself, [n] times in all. A negative [n] divides. */
    fun power(a: Int, n: Int): Int {
        if (n == 0) return 1
        if (a == 0) return if (n > 0) 0 else over(1, 0)
        return powers[Math.floorMod(logs[a].toLong() * n, (size - 1).toLong()).toInt()]
    }

    /** Which power of the [generator] [a] is, from 0 to [size] - 2. The number 0 is none of them. */
    fun log(a: Int): Int {
        if (a == 0) throw ArithmeticException("0 is not a power of anything")
        return logs[a]
    }

    /** The [n]th power of the [generator]. */
    fun exp(n: Int): Int = powers[Math.floorMod(n, size - 1)]

    /** Every power of [a] once, from 1 until it comes round to 1 again. */
    fun powersOf(a: Int): IntArray {
        require(a in 1 until size) { "powersOf takes a number from 1 to ${size - 1}, not $a" }
        val seen = ArrayList<Int>()
        var x = 1
        do {
            seen += x
            x = times(x, a)
        } while (x != 1)
        return seen.toIntArray()
    }

    /** Every byte of [data] times [by]; only for a field of 256. [over] the same number, with `over(1, by)`, undoes it. */
    fun times(data: ByteArray, by: Int): ByteArray {
        require(size == 256) { "bytes are the numbers of a field of 256, not of $size" }
        val row = ByteArray(256) { times(it, by).toByte() }
        return ByteArray(data.size) { row[data[it].toInt() and 255] }
    }

    /** The polynomial with [coefficients], lowest power first, at [x]. */
    fun evaluate(coefficients: IntArray, x: Int): Int = coefficients.foldRight(0) { c, sum -> times(sum, x) xor c }

    /**
     * The height at [x] of the one polynomial through all of [points] (place to height) with no more
     * coefficients than there are points. The places must all be different.
     */
    fun through(points: Map<Int, Int>, x: Int): Int {
        points[x]?.let { return it }
        var sum = 0
        for ((xi, yi) in points) {
            // A polynomial that is yi at xi and 0 at all the other places.
            var term = yi
            for (xj in points.keys) if (xj != xi) term = times(term, over(x xor xj, xi xor xj))
            sum = sum xor term
        }
        return sum
    }

    override fun toString(): String = "GaloisField of $size (0x${polynomial.toString(16)}, powers of $generator)"
}
