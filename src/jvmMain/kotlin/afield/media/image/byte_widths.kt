@file:afield.runtime.completion.CompletionCategory("Imaging")

package afield.media.image

import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Guessing how long the records of a file are, by how alike its rows are at each width.
 *
 * [rowLikeness] compares each byte with the one a row below it, for every width. [likelyWidths] picks out the
 * widths that stand above their neighbours, sharply for records and in a broad hill for the rows of a picture, and folds
 * multiples into the width they repeat.
 */

/**
 * A width at which neighbouring rows look alike.
 *
 * @property width bytes in a row
 * @property likeness how alike neighbouring rows are: 0 is what chance would give, 1 is the same
 * @property strength how far [likeness] stands above the widths around it, which is what the guesses are ranked by
 * @property multiples wider widths that do no better than this one, because two or more records in a row line up
 *   as well as one does
 */
data class WidthGuess(val width: Int, val likeness: Double, val strength: Double, val multiples: List<Int>)

/**
 * For each width from 0 to [maxWidth], how alike a byte and the one a row below it are, on a scale where chance is 0 and
 * the same is 1. It is the mean of two measures: how often they are equal, and how close they are in value.
 *
 * @param within the part of the file to look at
 * @param samples how many bytes to compare at each width
 */
fun rowLikeness(bytes: ByteArray, maxWidth: Int = 8192, within: IntRange = bytes.indices, samples: Int = 20_000): FloatArray {
    require(within.isEmpty() || (within.first >= 0 && within.last < bytes.size)) { "$within is outside the ${bytes.size} bytes" }
    val n = within.last - within.first + 1
    val widest = min(maxWidth, n / 4)
    if (widest < 1) return FloatArray(1)
    fun u(i: Int) = bytes[i].toInt() and 255
    // What two bytes drawn at random from this file would score.
    val p = DoubleArray(256)
    for (i in within) p[u(i)] += 1.0 / n
    val equalByChance = p.sumOf { it * it }
    var apartByChance = 0.0
    for (a in 0..255) if (p[a] > 0) for (b in 0..255) apartByChance += p[a] * p[b] * abs(a - b)
    if (apartByChance == 0.0) return FloatArray(widest + 1) // one value all through: every width is alike

    val room = n - widest
    val random = java.util.SplittableRandom(1)
    val at = if (room <= samples) IntArray(room) { within.first + it } else IntArray(samples) { within.first + random.nextInt(room) }.also { it.sort() }
    val out = FloatArray(widest + 1)
    IntStream.rangeClosed(1, widest).parallel().forEach { w ->
        var equal = 0
        var apart = 0L
        for (i in at) {
            val d = abs(u(i) - u(i + w))
            if (d == 0) equal++
            apart += d
        }
        val same = (equal.toDouble() / at.size - equalByChance) / (1 - equalByChance)
        val close = 1 - apart.toDouble() / at.size / apartByChance
        out[w] = ((same + close) / 2).toFloat()
    }
    return out
}

/**
 * The likely lengths of one record in [bytes], best first; empty when no width stands out, as in compressed data.
 *
 * Twice the true width lines up just as well as the true width, so a multiple is listed under the shortest width
 * that explains it, in [WidthGuess.multiples]. A multiple that does clearly better is kept as a guess of its own: in
 * 24-byte records made of 4-byte floats 4 and 24 are both true, and so are 3 and the length of a row in an RGB picture.
 *
 * It cannot see a file filled with a single value, often misses records of nothing but random numbers, and needs a few dozen records.
 *
 * @param maxWidth the longest record to try
 * @param within the part of the file to look at, for one whose header or contents change half way
 * @param limit how many guesses to give
 */
fun likelyWidths(bytes: ByteArray, maxWidth: Int = 8192, within: IntRange = bytes.indices, limit: Int = 8): List<WidthGuess> {
    val room = within.last - within.first + 1 - min(maxWidth, (within.last - within.first + 1) / 4)
    return likelyWidths(rowLikeness(bytes, maxWidth, within), min(20_000, room), limit)
}

/** [likelyWidths] from a [likeness] already measured on [samples] bytes. */
internal fun likelyWidths(likeness: FloatArray, samples: Int, limit: Int): List<WidthGuess> {
    val widest = likeness.size - 1
    if (widest < 2) return emptyList()
    val noise = 0.6f / sqrt(max(1, samples).toFloat())
    val strength = FloatArray(likeness.size)
    val peaks = BooleanArray(likeness.size)
    val around = FloatArray(48)
    for (w in 2..widest) {
        val reach = (w / 2).coerceIn(3, 24)
        var n = 0
        for (v in max(1, w - reach)..min(widest, w + reach)) if (v != w) around[n++] = likeness[v]
        java.util.Arrays.sort(around, 0, n)
        val usual = if (n % 2 == 1) around[n / 2] else (around[n / 2 - 1] + around[n / 2]) / 2
        strength[w] = likeness[w] - usual
        peaks[w] = strength[w] > 4 * noise && likeness[w] >= likeness[w - 1] && (w == widest || likeness[w] >= likeness[w + 1])
    }
    // The rows of a picture line up nearly as well a pixel or two out, so their peak is a broad hill with no sharp top.
    // Among the multiples of [of], this is how far such a hill at [w] rises above the valleys on both sides of it, or 0.
    fun hill(w: Int, of: Int): Float {
        val k = w / of
        val top = likeness[w]
        if (k < 2 || top < 8 * noise) return 0f
        val end = widest / of
        for (j in (2 * k + 2) / 3..min(end, k * 3 / 2)) if (likeness[j * of] > top) return 0f
        var left = top
        for (j in 1 until k) left = min(left, likeness[j * of])
        var right = top
        for (j in k + 1..min(end, k * 19 / 10)) right = min(right, likeness[j * of])
        return if (max(left, right) < top / 2) top - max(left, right) else 0f
    }

    val height = sortedMapOf<Int, Float>()
    val family = mutableMapOf<Int, MutableList<Int>>()
    val hilly = mutableMapOf<Int, Int>()
    for (w in 2..widest) {
        val shorter = height.keys.filter { w % it == 0 }
        val hills = shorter.associateWith { hill(w, it) }
        val alone = if (shorter.isEmpty()) hill(w, 1) else 0f
        if (!peaks[w] && alone == 0f && hills.values.all { it == 0f }) continue
        val explains = shorter.firstOrNull { height.getValue(it) >= 0.85f * strength[w] - 2 * noise && hills[it] == 0f }
        if (explains != null) family.getValue(explains) += w
        else {
            height[w] = max(strength[w], if (shorter.isEmpty()) alone else hills.values.min())
            family[w] = mutableListOf()
            if (alone > 0f || hills.values.any { it > 0f }) hilly[w] = shorter.firstOrNull() ?: 1
        }
    }
    // Hills repeat too, but further out the next one is always close enough to stop [hill] seeing them, so look for their tops.
    for ((w, step) in hilly) for (m in 2 * w..widest step w) {
        if (m in family.getValue(w) || m in height) continue
        val near = w / 2 / step
        if ((-near..near).all { val v = m + it * step; v > widest || likeness[v] <= likeness[m] }) family.getValue(w) += m
    }
    val guesses = height.map { (w, high) -> WidthGuess(w, likeness[w].toDouble(), high.toDouble(), family.getValue(w).sorted()) }.sortedByDescending { it.strength }
    // Fields that happen to agree across records leave small peaks everywhere.
    return guesses.takeWhile { it.strength >= 0.25 * guesses[0].strength }.take(limit)
}
