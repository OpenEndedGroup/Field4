package afield.math.gp

import kotlin.math.*
import kotlin.test.*

class GpConformalTest {
    // Heteroscedastic data: noise grows with |x|, so a constant-width band is wrong somewhere.
    private fun data(n: Int, rng: java.util.Random): Pair<DoubleArray, DoubleArray> {
        val xs = DoubleArray(n) { -2 + 4 * rng.nextDouble() }
        val ys = DoubleArray(n) { sin(2 * xs[it]) + (0.05 + 0.25 * abs(xs[it])) * rng.nextGaussian() }
        return xs to ys
    }

    @Test fun `quantile uses the finite sample rank`() {
        val s = doubleArrayOf(5.0, 1.0, 4.0, 2.0, 3.0, 6.0, 8.0, 7.0, 9.0)
        assertEquals(9.0, conformalQuantile(s, 0.1)) // ceil(10 * 0.9) = 9
        assertEquals(5.0, conformalQuantile(s, 0.5)) // ceil(10 * 0.5) = 5
        assertEquals(Double.POSITIVE_INFINITY, conformalQuantile(s, 0.05)) // rank 10 > 9
    }

    @Test fun `split conformal covers at least 1 minus alpha over many seeded splits`() {
        for (alpha in doubleArrayOf(0.05, 0.1, 0.2)) {
            var total = 0.0
            repeat(200) { seed ->
                val rng = java.util.Random(1000L + seed)
                val (tx, ty) = data(20, rng)
                val (cx, cy) = data(60, rng)
                val (qx, qy) = data(200, rng)
                val gp = gp1D(tx, ty, GpKernels.rbf(0.6), noiseStd = 0.3)
                total += splitConformal(cx, cy, alpha) { gp.mean(it) }.coverage(qx, qy)
            }
            val mean = total / 200
            println("split conformal alpha=$alpha mean coverage over 200 splits: $mean")
            assertTrue(mean >= 1 - alpha - 0.01, "alpha=$alpha coverage=$mean")
            assertTrue(mean <= 1 - alpha + 1.0 / 61 + 0.02, "alpha=$alpha over-covers: $mean")
        }
    }

    @Test fun `normalized GP conformal keeps coverage and adapts its width`() {
        var total = 0.0
        repeat(200) { seed ->
            val rng = java.util.Random(5000L + seed)
            val (tx, ty) = data(20, rng)
            val (cx, cy) = data(60, rng)
            val (qx, qy) = data(200, rng)
            total += gp1D(tx, ty, GpKernels.rbf(0.6), noiseStd = 0.3).conformal(cx, cy, 0.1, noiseStd = 0.3).coverage(qx, qy)
        }
        println("GP-shaped conformal alpha=0.1 mean coverage over 200 splits: ${total / 200}")
        assertTrue(total / 200 >= 0.89, "coverage=${total / 200}")
        val gp = gp1D(doubleArrayOf(-1.0, 0.0, 1.0), doubleArrayOf(0.0, 1.0, 0.0), GpKernels.rbf(0.5), noiseStd = 0.1)
        val c = gp.conformal(doubleArrayOf(-0.5, 0.5, 0.2), doubleArrayOf(0.5, 0.4, 0.9), 0.5)
        assertTrue(c.halfWidth(3.0) > 3 * c.halfWidth(0.0)) // wider far from the data
    }

    @Test fun `too small a calibration set gives unbounded intervals`() {
        val c = splitConformal(doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 1.0), 0.1) { 0.0 }
        assertTrue(c.covers(0.0, 1e9))
    }
}
