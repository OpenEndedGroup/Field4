@file:afield.runtime.completion.CompletionCategory("Math")
package afield.math.gp

import kotlin.math.*

/**
 * Split conformal prediction: intervals with a measured, distribution-free coverage guarantee
 * around any point predictor, the Gaussian process included.
 *
 * Fit the predictor on one part of the data, score its absolute residuals on a held-out
 * calibration part, and widen every later prediction by the `⌈(n+1)(1−α)⌉`-th smallest score. If
 * the calibration and test points are exchangeable, a new observation lands inside the interval
 * with probability at least `1 − α`, whatever the predictor and whatever the noise. The predictor
 * only sets the centre (and, for [normalizedConformal], the width's shape); calibration sets the
 * width. Not to be confused with `afield.geometry.conformal`, which is about conformal maps.
 */

/**
 * A calibrated interval rule: `centre(x) ± quantile · scale(x)`. [quantile] is the conformal
 * quantile of the calibration scores; it is `+∞` when the calibration set is too small for the
 * requested [alpha] (fewer than `1/α − 1` points), in which case every interval is unbounded.
 */
class ConformalPredictor internal constructor(
    private val centre: (Double) -> Double,
    private val scale: (Double) -> Double,
    /** The miscoverage level the rule was calibrated for: intervals cover with probability ≥ `1 − alpha`. */
    val alpha: Double,
    /** The calibrated multiplier applied to [scale]. */
    val quantile: Double,
    /** The calibration scores, sorted ascending. */
    val scores: DoubleArray,
) {
    /** The interval at [x]. */
    fun interval(x: Double): ClosedFloatingPointRange<Double> {
        val c = centre(x); val h = quantile * scale(x)
        return (c - h)..(c + h)
    }

    /** Half the interval's width at [x]. */
    fun halfWidth(x: Double): Double = quantile * scale(x)

    /** Whether [y] observed at [x] falls inside the interval. */
    fun covers(x: Double, y: Double): Boolean = interval(x).let { y >= it.start && y <= it.endInclusive }

    /** The fraction of the test pairs `(xs[i], ys[i])` that fall inside their intervals. */
    fun coverage(xs: DoubleArray, ys: DoubleArray): Double {
        require(xs.size == ys.size && xs.isNotEmpty())
        return xs.indices.count { covers(xs[it], ys[it]) }.toDouble() / xs.size
    }
}

/**
 * The split-conformal quantile of [scores] at level [alpha]: the `⌈(n+1)(1−α)⌉`-th smallest score,
 * or `+∞` when that rank exceeds `n`.
 */
fun conformalQuantile(scores: DoubleArray, alpha: Double): Double {
    require(alpha > 0.0 && alpha < 1.0) { "alpha must be in (0, 1)" }
    require(scores.all { !it.isNaN() }) { "NaN score" }
    val n = scores.size
    val rank = ceil((n + 1) * (1 - alpha) - 1e-12).toInt()
    if (rank > n || n == 0) return Double.POSITIVE_INFINITY
    return scores.sortedArray()[max(rank, 1) - 1]
}

/**
 * Split conformal intervals of constant width around [predict], calibrated on held-out
 * `(calibrationX, calibrationY)` the predictor was not fitted to.
 */
fun splitConformal(calibrationX: DoubleArray, calibrationY: DoubleArray, alpha: Double = 0.1,
                   predict: (Double) -> Double): ConformalPredictor =
    normalizedConformal(calibrationX, calibrationY, alpha, predict) { 1.0 }

/**
 * Normalized-residual conformal intervals: scores are `|y − predict(x)| / scale(x)`, so the
 * interval widens where [scale] says the predictor is less sure. Coverage stays ≥ `1 − alpha` for
 * any positive [scale]; a good one makes the intervals adapt. [scale] must be positive and finite
 * at every calibration and query point.
 */
fun normalizedConformal(calibrationX: DoubleArray, calibrationY: DoubleArray, alpha: Double = 0.1,
                        predict: (Double) -> Double, scale: (Double) -> Double): ConformalPredictor {
    require(calibrationX.size == calibrationY.size) { "calibration sizes differ" }
    val scores = DoubleArray(calibrationX.size) {
        val s = scale(calibrationX[it])
        require(s > 0.0 && s.isFinite()) { "scale must be positive and finite" }
        abs(calibrationY[it] - predict(calibrationX[it])) / s
    }
    return ConformalPredictor(predict, scale, alpha, conformalQuantile(scores, alpha), scores.sortedArray())
}

/**
 * Conformal intervals around this GP's mean, scaled by its predictive standard deviation for a new
 * measurement with [noiseStd]. The GP's own band is the shape; the calibration set decides how wide.
 */
fun GaussianProcess.conformal(calibrationX: DoubleArray, calibrationY: DoubleArray, alpha: Double = 0.1,
                              noiseStd: Double = 0.0): ConformalPredictor {
    require(dimensions == 1) { "conformal(): one-dimensional GP" }
    return normalizedConformal(calibrationX, calibrationY, alpha, { mean(it) }) {
        sqrt(predictObservation(doubleArrayOf(it), noiseStd).variance).coerceAtLeast(1e-12)
    }
}
