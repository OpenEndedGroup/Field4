@file:afield.runtime.completion.CompletionCategory("Math")

/**
 * One empirical quantile for the whole JVM: [sortedQuantile] and the [quantile] / [median]
 * conveniences built on it.
 *
 * Field had about twenty private percentile, median and quantile helpers, and they did not agree.
 * They used five conventions, now the five values of [QuantileMethod]. [QuantileMethod.LINEAR] is
 * the default and is `numpy.percentile`'s default (R type 7), so its median of an even-sized
 * sample is the mean of the two middle values. The others are kept because some callers' outputs,
 * such as a reported p99 or a picked colour-range bound, depend on returning a sample that was
 * actually observed.
 *
 * Every form returns `NaN` for an empty sample and rejects `q` outside `0..1`. NaN values are not
 * filtered: `sort()` puts them last, so they take the top ranks. Drop them first if they can occur.
 * `QuantilesTest` pins each method against the helper it replaced.
 */

package afield.math.statistics

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * How [sortedQuantile] turns a fraction `q` into a value of a sorted sample of size `n`.
 *
 * The first four place `q` at position `h = q (n − 1)` on the 0-based indices, as NumPy's
 * `method=` argument does. [NEAREST_RANK] is the textbook percentile on 1-based ranks.
 */
enum class QuantileMethod {
    /** Interpolate between the two samples either side of `h` (NumPy `linear`, R type 7). */
    LINEAR,

    /** The sample at `floor(h)`. With `q = 0.5` this is the lower of the two middle values. */
    LOWER,

    /** The sample at `ceil(h)`. With `q = 0.5` this is the `n / 2`-th, the upper middle value. */
    HIGHER,

    /** The sample at `h` rounded half up (NumPy's `nearest` rounds half to even instead). */
    NEAREST,

    /** The sample of rank `ceil(q n)`, at least 1 (R type 1): `p99` of 100 samples is the 99th. */
    NEAREST_RANK,
}

/**
 * The [q] quantile (`0..1`) of a sorted sample of [size] values that [at] reads by index.
 *
 * This is the one implementation; the overloads below call it. Use it directly when the sample
 * is a `LongArray`, a `List<Float>` or anything else, and convert inside [at]:
 * `sortedQuantile(ns.size, 0.99, QuantileMethod.NEAREST_RANK) { ns[it] / 1e6 }`. Returns `NaN`
 * when [size] is 0.
 */
inline fun sortedQuantile(size: Int, q: Double, method: QuantileMethod = QuantileMethod.LINEAR, at: (Int) -> Double): Double {
    require(q in 0.0..1.0) { "quantile fraction $q is not in [0, 1]" }
    if (size == 0) return Double.NaN
    val last = size - 1
    val h = q * last
    return when (method) {
        QuantileMethod.LINEAR -> {
            val lo = floor(h).toInt().coerceIn(0, last)
            val t = h - lo
            if (t == 0.0 || lo == last) at(lo) else {
                val a = at(lo)
                a + (at(lo + 1) - a) * t
            }
        }
        QuantileMethod.LOWER -> at(floor(h).toInt().coerceIn(0, last))
        QuantileMethod.HIGHER -> at(ceil(h).toInt().coerceIn(0, last))
        QuantileMethod.NEAREST -> at(h.roundToInt().coerceIn(0, last))
        QuantileMethod.NEAREST_RANK -> at(ceil(q * size).toInt().coerceIn(1, size) - 1)
    }
}

/** The [q] quantile of [sorted], which must already be ascending. `NaN` when empty. */
fun sortedQuantile(sorted: DoubleArray, q: Double, method: QuantileMethod = QuantileMethod.LINEAR): Double =
    sortedQuantile(sorted.size, q, method) { sorted[it] }

/** The [q] quantile of [sorted], which must already be ascending. `NaN` when empty. */
fun sortedQuantile(sorted: List<Double>, q: Double, method: QuantileMethod = QuantileMethod.LINEAR): Double =
    sortedQuantile(sorted.size, q, method) { sorted[it] }

/** The [q] quantile (`0..1`) of these values, sorting a copy. `NaN` when empty. */
fun DoubleArray.quantile(q: Double, method: QuantileMethod = QuantileMethod.LINEAR): Double =
    sortedQuantile(sortedArray(), q, method)

/** The [q] quantile (`0..1`) of these values, sorting a copy. `NaN` when empty. */
fun Iterable<Double>.quantile(q: Double, method: QuantileMethod = QuantileMethod.LINEAR): Double =
    sortedQuantile(sorted(), q, method)

/** The median, sorting a copy: the mean of the middle two under [QuantileMethod.LINEAR]. `NaN` when empty. */
fun DoubleArray.median(method: QuantileMethod = QuantileMethod.LINEAR): Double = quantile(0.5, method)

/** The median, sorting a copy: the mean of the middle two under [QuantileMethod.LINEAR]. `NaN` when empty. */
fun Iterable<Double>.median(method: QuantileMethod = QuantileMethod.LINEAR): Double = quantile(0.5, method)
