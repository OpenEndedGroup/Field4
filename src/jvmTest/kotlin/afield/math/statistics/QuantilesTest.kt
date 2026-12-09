package afield.math.statistics

import java.util.Random
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Pins [sortedQuantile] against each private helper it replaced. The old bodies are copied here
 * verbatim, so a change to a [QuantileMethod] shows up as a disagreement with the caller it moved.
 */
class QuantilesTest {

    // ---- the replaced helpers, as they were -------------------------------------------------

    /** stats.kt `quantileSorted`, quantilewarp.kt `empiricalQuantile`, modelling.kt `quantile`, SearchComparison, FieldProbe. */
    private fun oldLinear(sorted: DoubleArray, p: Double): Double {
        val n = sorted.size
        if (n == 0) return Double.NaN
        if (n == 1) return sorted[0]
        val x = (n - 1) * p
        val i = floor(x).toInt()
        val frac = x - i
        return if (i >= n - 1) sorted[n - 1] else sorted[i] * (1 - frac) + sorted[i + 1] * frac
    }

    /** alignment.kt / Server.kt / Runloop.kt `median`: mean of the middle two. */
    private fun oldMidpointMedian(s: DoubleArray): Double {
        val n = s.size
        return if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2.0
    }

    /** PatTranscription, SplatTiles, SplatSet, MotionSession, imaging.kt, ShapeAsciiGpuSmoke, PortableOpticalFlowSmoke. */
    private fun oldLower(sorted: DoubleArray, q: Double): Double =
        sorted[((sorted.size - 1) * q).toInt().coerceIn(0, sorted.size - 1)]

    /** CudaInteropProof / VsyncPacingProbe / OidnComputeSpike `median`: `sorted[n / 2]`. */
    private fun oldUpperMedian(sorted: DoubleArray): Double = sorted[sorted.size / 2]

    /** alife_vehicles.kt `DistanceLog.quantile`. */
    private fun oldNearest(sorted: DoubleArray, q: Double): Double =
        sorted[((sorted.size - 1) * q.coerceIn(0.0, 1.0)).roundToInt()]

    /** Server.kt / Runloop.kt `percentile`. */
    private fun oldNearestRank(sorted: DoubleArray, percent: Double): Double =
        sorted[ceil(percent * sorted.size).toInt().coerceIn(1, sorted.size) - 1]

    // ---- the pins ------------------------------------------------------------------------------

    private val fractions = doubleArrayOf(0.0, 0.01, 0.05, 0.1, 0.25, 0.3, 0.5, 0.7, 0.75, 0.9, 0.95, 0.99, 0.999, 1.0)

    private fun samples(): List<DoubleArray> {
        val rng = Random(7)
        val out = mutableListOf<DoubleArray>()
        for (n in listOf(1, 2, 3, 4, 5, 10, 11, 99, 100, 101, 1000)) {
            out += DoubleArray(n) { rng.nextGaussian() * 10 }.also { it.sort() }
            out += DoubleArray(n) { rng.nextInt(5).toDouble() }.also { it.sort() } // ties
        }
        return out
    }

    @Test
    fun linearMatchesTheOldInterpolatingHelpers() {
        for (s in samples()) for (q in fractions) {
            val old = oldLinear(s, q)
            val new = sortedQuantile(s, q)
            // a + (b - a) t against a (1 - t) + b t: equal up to rounding
            assertTrue(abs(old - new) <= 1e-12 * max(1.0, abs(old)), "n=${s.size} q=$q old=$old new=$new")
        }
    }

    @Test
    fun linearMedianIsTheMidpointMedian() {
        for (s in samples()) {
            val old = oldMidpointMedian(s)
            assertTrue(abs(old - sortedQuantile(s, 0.5)) <= 1e-12 * max(1.0, abs(old)), "n=${s.size}")
            assertEquals(sortedQuantile(s, 0.5), s.toList().shuffled(Random(1)).median())
        }
    }

    @Test
    fun theSelectingMethodsMatchExactly() {
        for (s in samples()) {
            for (q in fractions) {
                assertEquals(oldLower(s, q), sortedQuantile(s, q, QuantileMethod.LOWER), "lower n=${s.size} q=$q")
                assertEquals(oldNearest(s, q), sortedQuantile(s, q, QuantileMethod.NEAREST), "nearest n=${s.size} q=$q")
                assertEquals(oldNearestRank(s, q), sortedQuantile(s, q, QuantileMethod.NEAREST_RANK), "rank n=${s.size} q=$q")
            }
            assertEquals(oldUpperMedian(s), sortedQuantile(s, 0.5, QuantileMethod.HIGHER), "upper median n=${s.size}")
        }
    }

    @Test
    fun knownValues() {
        val s = doubleArrayOf(1.0, 2.0, 3.0, 4.0)
        assertEquals(2.5, sortedQuantile(s, 0.5))
        assertEquals(2.0, sortedQuantile(s, 0.5, QuantileMethod.LOWER))
        assertEquals(3.0, sortedQuantile(s, 0.5, QuantileMethod.HIGHER))
        assertEquals(3.0, sortedQuantile(s, 0.5, QuantileMethod.NEAREST)) // h = 1.5 rounds up
        assertEquals(2.0, sortedQuantile(s, 0.5, QuantileMethod.NEAREST_RANK))
        assertEquals(4.0, sortedQuantile(s, 0.99, QuantileMethod.NEAREST_RANK))
        val hundred = DoubleArray(100) { it + 1.0 }
        assertEquals(99.0, sortedQuantile(hundred, 0.99, QuantileMethod.NEAREST_RANK))
        assertEquals(1.0, sortedQuantile(hundred, 0.0, QuantileMethod.NEAREST_RANK))
    }

    @Test
    fun emptyIsNaNAndFractionsAreChecked() {
        for (m in QuantileMethod.entries) assertTrue(sortedQuantile(DoubleArray(0), 0.5, m).isNaN())
        assertTrue(emptyList<Double>().median().isNaN())
        assertFailsWith<IllegalArgumentException> { sortedQuantile(doubleArrayOf(1.0), 1.5) }
        assertFailsWith<IllegalArgumentException> { sortedQuantile(doubleArrayOf(1.0), Double.NaN) }
    }

    @Test
    fun theIndexFormReadsAnyStorage() {
        val ns = longArrayOf(1_000_000, 2_000_000, 3_000_000)
        assertEquals(3.0, sortedQuantile(ns.size, 0.99, QuantileMethod.NEAREST_RANK) { ns[it] / 1e6 })
        val f = listOf(0.5f, 1.5f, 2.5f)
        assertEquals(1.5f, sortedQuantile(f.size, 0.5, QuantileMethod.LOWER) { f[it].toDouble() }.toFloat())
    }
}
