package afield.simulation.pde

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Coupled walks against independent ones at equal walk count, on harmonic data whose solution is
 * known. Coupling keeps each walk's law, so per-point error must match; it must make neighbouring
 * errors agree and cost fewer steps.
 */
class CoupledWalksTest {
    private fun disk(n: Int = 256, g: (Double, Double) -> Double) = WosBoundary.polygon(
        DoubleArray(n) { cos(2 * PI * it / n) }, DoubleArray(n) { sin(2 * PI * it / n) }, g,
    )

    private val u = { x: Double, y: Double -> x * x - y * y + 0.5 * x }

    /** An 8 x 8 grid of points, 0.05 apart, around (0.1, 0.05). */
    private val side = 8
    private val xs = DoubleArray(side * side) { -0.075 + 0.05 * (it % side) }
    private val ys = DoubleArray(side * side) { -0.125 + 0.05 * (it / side) }

    private class Stats(val pointRmse: Double, val differenceRmse: Double, val stepsPerSolve: Double)

    private fun measure(coupled: Boolean, walks: Int, repeats: Int = 30): Stats {
        val cw = CoupledWalks(WalkOnSpheres(disk(g = u), epsilon = 1e-3))
        var se = 0.0
        var sd = 0.0
        var nd = 0
        var steps = 0L
        repeat(repeats) { rep ->
            val res = cw.solve(xs, ys, walks, clusterSize = 1.0, coupled = coupled, seed = 1000L + rep)
            steps += res.steps
            val err = DoubleArray(xs.size) { res.values[it] - u(xs[it], ys[it]) }
            err.forEach { se += it * it }
            for (i in xs.indices) {
                if (i % side < side - 1) { sd += (err[i + 1] - err[i]).let { it * it }; nd++ }
                if (i / side < side - 1) { sd += (err[i + side] - err[i]).let { it * it }; nd++ }
            }
        }
        return Stats(sqrt(se / (repeats * xs.size)), sqrt(sd / nd), steps.toDouble() / repeats)
    }

    @Test
    fun `coupled walks keep per-point error, smooth it, and cost less at equal walk count`() {
        val walks = 32
        val ind = measure(coupled = false, walks)
        val cpl = measure(coupled = true, walks)
        println(
            "COUPLED_WALKS walks=$walks points=${xs.size} repeats=30 " +
                "independent: rmse=%.4f neighbourDiffRmse=%.4f steps=%.0f | coupled: rmse=%.4f neighbourDiffRmse=%.4f steps=%.0f"
                    .format(ind.pointRmse, ind.differenceRmse, ind.stepsPerSolve, cpl.pointRmse, cpl.differenceRmse, cpl.stepsPerSolve),
        )
        // same marginals: per-point error within sampling noise (30 repeats x 64 correlated points)
        assertTrue(cpl.pointRmse in ind.pointRmse * 0.6..ind.pointRmse * 1.6, "per-point rmse ${cpl.pointRmse} vs ${ind.pointRmse}")
        // errors move together: neighbour differences far less noisy
        assertTrue(cpl.differenceRmse < ind.differenceRmse / 1.5, "difference rmse ${cpl.differenceRmse} vs ${ind.differenceRmse}")
        // merged walks are paid once
        assertTrue(cpl.stepsPerSolve < ind.stepsPerSolve / 3, "steps ${cpl.stepsPerSolve} vs ${ind.stepsPerSolve}")
    }

    @Test
    fun `at equal cost coupled walks are more accurate`() {
        val ind = measure(coupled = false, walks = 16)
        // spend the same steps on coupled walks
        val probe = measure(coupled = true, walks = 16, repeats = 4)
        val walks = (16 * ind.stepsPerSolve / probe.stepsPerSolve).toInt()
        val cpl = measure(coupled = true, walks)
        println(
            "COUPLED_WALKS_EQUAL_COST independent walks=16 rmse=%.4f steps=%.0f | coupled walks=$walks rmse=%.4f steps=%.0f"
                .format(ind.pointRmse, ind.stepsPerSolve, cpl.pointRmse, cpl.stepsPerSolve),
        )
        assertTrue(cpl.pointRmse < ind.pointRmse / 1.5, "equal-cost rmse ${cpl.pointRmse} vs ${ind.pointRmse}")
    }

    @Test
    fun `coupled walks are unbiased on harmonic data`() {
        val cw = CoupledWalks(WalkOnSpheres(disk(g = u), epsilon = 1e-4))
        val px = doubleArrayOf(0.0, 0.3, -0.5, 0.31)
        val py = doubleArrayOf(0.0, 0.2, 0.4, 0.21)
        val res = cw.solve(px, py, 20000, clusterSize = 2.0)
        for (i in px.indices) assertTrue(abs(res.values[i] - u(px[i], py[i])) < 0.02, "at $i got ${res.values[i]} expected ${u(px[i], py[i])}")
        assertTrue(res.merges > 0)
    }

    @Test
    fun `traced walks that merge share their end`() {
        val cw = CoupledWalks(WalkOnSpheres(disk(g = u), epsilon = 1e-3))
        val paths = cw.trace(doubleArrayOf(0.0, 0.02, 0.04, 0.3), doubleArrayOf(0.0, 0.01, 0.0, 0.3), kotlin.random.Random(3))
        for ((i, p) in paths.withIndex()) {
            if (p.mergedInto >= 0) {
                assertTrue(p.value == paths[p.mergedInto].value, "walker $i merged but reports a different value")
                val q = paths[p.mergedInto]
                val hit = q.xs.indices.any { q.xs[it] == p.xs.last() && q.ys[it] == p.ys.last() }
                assertTrue(hit, "walker $i ends on a point its partner passed through")
            }
        }
        assertTrue(paths.any { it.mergedInto >= 0 }, "nearby walkers should merge")
    }

    @Test
    fun `heat walks follow a solution with a time-varying boundary`() {
        // u = x² + y² + 4κt solves u_t = κΔu; on the unit circle it is 1 + 4κt.
        val kappa = 0.1
        val exact = { x: Double, y: Double, t: Double -> x * x + y * y + 4 * kappa * t }
        val heat = HeatWalks(disk { _, _ -> 0.0 }, kappa = kappa, boundaryValue = exact, initial = { x, y -> exact(x, y, 0.0) })
        val px = doubleArrayOf(0.0, 0.4, -0.2)
        val py = doubleArrayOf(0.0, 0.1, -0.5)
        for (t in listOf(0.3, 2.0)) {
            for (coupled in listOf(false, true)) {
                val res = heat.solve(px, py, t, 4000, clusterSize = 2.0, coupled = coupled)
                for (i in px.indices) {
                    val e = exact(px[i], py[i], t)
                    assertTrue(abs(res.values[i] - e) < 0.03, "t=$t coupled=$coupled at $i got ${res.values[i]} expected $e")
                }
            }
        }
    }
}
