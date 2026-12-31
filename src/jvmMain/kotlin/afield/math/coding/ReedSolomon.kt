@file:afield.runtime.completion.CompletionCategory("Math")

package afield.math.coding

import java.util.stream.IntStream

/**
 * Data that survives damage: Reed and Solomon's code of 1960, over any [GaloisField].
 *
 * A [ReedSolomon] code adds a few spare numbers to a message. Any part of the result can be lost, up to
 * the number of spares, and the rest gives the whole thing back exactly. [Interleaved] deals a long
 * run of bytes out over many such words, so that damage in one place takes only a little from each.
 */

/** What [ReedSolomon.mend] gives back. */
class Mended(
    /** The whole word, message and spares, as it was before the damage. */
    val word: IntArray,
    /** The places whose numbers had to be changed, in order. */
    val changed: List<Int>,
)

/**
 * A message with [spares] spare numbers after it, any [spares] of which can go missing.
 *
 * The message and its spares together are a **word**, at most one number shorter than the field is big:
 * 255 bytes. In a full word they are the heights of one polynomial at 255 different places, a polynomial
 * with only as many coefficients as the message has numbers. That many points settle it, so the others can be lost. A
 * shorter word is a full one that starts with zeros, which nobody needs to send.
 *
 * ```kotlin
 * val code = ReedSolomon(spares = 4)
 * val word = code.encode("mend me".encodeToByteArray())
 * word[0] = 0; word[5] = 0                 // two bytes ruined, and nobody told
 * code.mend(word)!!.decodeToString()       // mend me, and the four spares
 * ```
 *
 * [mend] is told where the damage is (`holes`), or finds it. A hole uses up one spare and a mistake
 * nobody knew about uses two: one to find it and one to put it right. Past that it gives back null. If there is much more
 * damage than that, a ruined word can by chance look like another good one with a few
 * mistakes in it, and then [mend] gives back the wrong message. The fewer the spares, the likelier that is.
 *
 * @property spares how many numbers are added
 * @property field the numbers to work in
 * @property firstRoot which power of the generator the word is first a multiple of; QR codes use 0. Both ends must agree on it
 */
class ReedSolomon(val spares: Int, val field: GaloisField = GF256, val firstRoot: Int = 1) {
    /** The most numbers a word can have, message and spares together. */
    val longest: Int = field.size - 1

    init {
        require(spares in 1 until longest) { "spares must be 1 to ${longest - 1}, got $spares" }
    }

    // The polynomial that every word is a multiple of, highest power first: (x - g^r)(x - g^(r+1))...
    private val divisor: IntArray = run {
        var p = intArrayOf(1)
        for (i in 0 until spares) {
            val root = field.exp(firstRoot + i)
            val next = IntArray(p.size + 1)
            for (k in p.indices) {
                next[k] = next[k] xor p[k]
                next[k + 1] = next[k + 1] xor field.times(p[k], root)
            }
            p = next
        }
        p
    }

    // The times table of each root, so that a test is one look-up a number.
    private val byRoot = Array(spares) { i -> field.exp(firstRoot + i).let { root -> IntArray(field.size) { field.times(it, root) } } }

    /** The spare numbers for [message]. */
    fun sparesFor(message: IntArray): IntArray {
        require(message.size in 1..longest - spares) { "a message for $spares spares has 1 to ${longest - spares} numbers, not ${message.size}" }
        // Long division by the divisor; the spares are what is left over.
        val left = IntArray(spares)
        for (m in message) {
            require(m in 0 until field.size) { "$m is not one of the field's numbers" }
            val top = m xor left[0]
            for (k in 0 until spares - 1) left[k] = left[k + 1] xor field.times(top, divisor[k + 1])
            left[spares - 1] = field.times(top, divisor[spares])
        }
        return left
    }

    /** [message] with its spares after it. */
    fun encode(message: IntArray): IntArray = message + sparesFor(message)

    /** [message] with its spares after it, as bytes. */
    fun encode(message: ByteArray): ByteArray = encode(message.numbers()).toBytes()

    /** Whether [word] is undamaged, as far as its spares can tell. */
    fun fits(word: IntArray): Boolean = tests(word).all { it == 0 }

    /** The place where a [locator] is 0 when the number at [index] in a word of [length] is damaged. */
    private fun placeOf(index: Int, length: Int): Int = field.exp(-(length - 1 - index))

    /**
     * [word] put right, or null when there is more damage than the spares can mend.
     *
     * @param word a message and its spares, with some of the numbers wrong
     * @param holes places in it known to be damaged. What is there now does not matter. Two holes cost as much as one mistake that is not listed here
     */
    fun mend(word: IntArray, holes: IntArray = IntArray(0)): Mended? {
        require(word.size in spares + 1..longest) { "a word with $spares spares has ${spares + 1} to $longest numbers, not ${word.size}" }
        for (at in holes) require(at in word.indices) { "there is no place $at in a word of ${word.size}" }
        val lost = holes.distinct()
        if (lost.size > spares) return null
        val out = word.copyOf()
        for (at in lost) out[at] = 0
        val tests = tests(out)
        if (tests.any { it != 0 }) {
            // From here on polynomials have their lowest power first.
            val (locator, mistakes) = locator(tests, lost.map { field.exp(word.size - 1 - it) }) ?: return null
            if (2 * mistakes + lost.size > spares) return null
            val at = if (mistakes == 0) lost else word.indices.filter { field.evaluate(locator, placeOf(it, word.size)) == 0 }
            if (at.size != mistakes + lost.size) return null
            // How far out each of them is (Forney's formula).
            val shape = IntArray(spares)
            for (i in shape.indices) for (k in 0..minOf(i, locator.size - 1)) shape[i] = shape[i] xor field.times(locator[k], tests[i - k])
            val slope = IntArray(locator.size) { if (it % 2 == 0 && it + 1 < locator.size) locator[it + 1] else 0 }
            for (i in at) {
                val place = placeOf(i, word.size)
                val by = field.over(field.evaluate(shape, place), field.evaluate(slope, place))
                out[i] = out[i] xor field.times(by, field.power(place, firstRoot - 1))
            }
            if (mistakes > 0 && !fits(out)) return null
        }
        return Mended(out, word.indices.filter { word[it] != out[it] })
    }

    /** [mend] for bytes: the word put right, or null when there is more damage than the spares can mend. */
    fun mend(word: ByteArray, holes: IntArray = IntArray(0)): ByteArray? = mend(word.numbers(), holes)?.word?.toBytes()

    /** The word, as a polynomial, at each of the places where an undamaged one is 0. */
    private fun tests(word: IntArray) = IntArray(spares) { i ->
        val row = byRoot[i]
        var sum = 0
        for (v in word) sum = row[sum] xor v
        sum
    }

    /**
     * The shortest polynomial that is 0 at every damaged place, and how many of those were not already in [known]
     * (Berlekamp and Massey's method, started from the places that are known).
     */
    private fun locator(tests: IntArray, known: List<Int>): Pair<IntArray, Int>? {
        var c = IntArray(spares + 1)
        c[0] = 1
        for ((n, x) in known.withIndex()) for (k in n + 1 downTo 1) c[k] = c[k] xor field.times(c[k - 1], x)
        var b = c.copyOf()
        var length = known.size
        for (n in known.size until spares) {
            var gap = 0
            for (k in 0..minOf(n, length)) gap = gap xor field.times(c[k], tests[n - k])
            // b moves up one power each time round.
            b = IntArray(spares + 1) { if (it == 0) 0 else b[it - 1] }
            if (gap == 0) continue
            val before = c
            c = IntArray(spares + 1) { before[it] xor field.times(gap, b[it]) }
            if (2 * length <= n + known.size) {
                length = n + known.size + 1 - length
                b = IntArray(spares + 1) { field.over(before[it], gap) }
            }
        }
        val degree = c.indexOfLast { it != 0 }
        if (degree != length) return null
        return c.copyOf(degree + 1) to degree - known.size
    }

    override fun toString(): String = "ReedSolomon($spares spares, words of up to $longest)"
}

/** What [Interleaved.mend] gives back. */
class Repair(
    /** All the bytes, with every word that could be mended put right. The others are as they came. */
    val bytes: ByteArray,
    /** For each byte, true if it was damaged and is damaged still. */
    val lost: BooleanArray,
    /** How many words had too much damage to mend. */
    val lostWords: Int,
    /** The most holes that any one word had. */
    val worst: Int,
)

/**
 * A long run of bytes shared out over [words] words of a [ReedSolomon] code, so that a scratch across one place is a small
 * hole in many words and not a fatal one in a few.
 *
 * Bytes are dealt out like cards: byte 0 to the first word, byte 1 to the next, and round again. The spares come after
 * all of the data, dealt in the same way.
 *
 * @property code the code for each word
 * @property words how many words to share the bytes over
 * @property length how many bytes a word has, message and spares together
 */
class Interleaved(val code: ReedSolomon, val words: Int, val length: Int = code.longest) {
    init {
        require(words >= 1) { "there must be at least one word" }
        require(length in code.spares + 1..code.longest) { "a word has ${code.spares + 1} to ${code.longest} bytes, not $length" }
        require(code.field.size == 256) { "bytes need a field of 256" }
    }

    /** How many bytes of data fit. */
    val room: Int = words * (length - code.spares)

    /** How many bytes there are with the spares. */
    val size: Int = words * length

    /** [data], made up to [room] bytes with zeros, and then the spares: [size] bytes in all. */
    fun protect(data: ByteArray): ByteArray {
        require(data.size <= room) { "${data.size} bytes do not fit: there is room for $room" }
        val out = data.copyOf(size)
        eachWord { w ->
            val spares = code.sparesFor(IntArray(length - code.spares) { out[w + it * words].toInt() and 255 })
            for (i in spares.indices) out[room + w + i * words] = spares[i].toByte()
        }
        return out
    }

    /**
     * [bytes] with every word put right that can be.
     *
     * @param bytes what [protect] made, since damaged
     * @param holes true for each byte known to be damaged, or null when nobody knows. Then only half as much can be mended
     */
    fun mend(bytes: ByteArray, holes: BooleanArray? = null): Repair {
        require(bytes.size == size) { "expected $size bytes, got ${bytes.size}" }
        require(holes == null || holes.size == size) { "expected $size holes, true or false, got ${holes?.size}" }
        val out = bytes.copyOf()
        val lost = BooleanArray(size)
        val counts = IntArray(words)
        val gone = BooleanArray(words)
        eachWord { w ->
            val at = if (holes == null) IntArray(0) else (0 until length).filter { holes[w + it * words] }.toIntArray()
            counts[w] = at.size
            val mended = code.mend(IntArray(length) { bytes[w + it * words].toInt() and 255 }, at)
            if (mended != null) for (i in mended.changed) out[w + i * words] = mended.word[i].toByte()
            else {
                gone[w] = true
                for (i in at) lost[w + i * words] = true
            }
        }
        return Repair(out, lost, gone.count { it }, counts.max())
    }

    private fun eachWord(f: (Int) -> Unit) = IntStream.range(0, words).parallel().forEach { f(it) }
}

private fun ByteArray.numbers() = IntArray(size) { this[it].toInt() and 255 }

private fun IntArray.toBytes() = ByteArray(size) { this[it].toByte() }
