package afield.simulation.pde

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

/** Walk on spheres against harmonic and Poisson solutions known in closed form. */
class WalkOnSpheresTest {
    private fun disk(n: Int = 256, g: (Double, Double) -> Double) = WosBoundary.polygon(
        DoubleArray(n) { cos(2 * PI * it / n) }, DoubleArray(n) { sin(2 * PI * it / n) }, g,
    )

    @Test
    fun `harmonic data on the unit disk is reproduced inside`() {
        val u = { x: Double, y: Double -> x * x - y * y + 0.5 * x }
        val wos = WalkOnSpheres(disk(g = u), epsilon = 1e-4)
        for ((x, y) in listOf(0.0 to 0.0, 0.3 to 0.2, -0.5 to 0.4)) {
            val est = wos.solve(x, y, 20000, Random(7))
            assertTrue(abs(est - u(x, y)) < 0.02, "at ($x,$y) got $est expected ${u(x, y)}")
        }
    }

    @Test
    fun `error falls like one over root walk count`() {
        val u = { x: Double, y: Double -> x * x - y * y }
        val wos = WalkOnSpheres(disk(g = u), epsilon = 1e-4)
        fun rms(walks: Int): Double {
            var s = 0.0
            repeat(40) { s += (wos.solve(0.2, 0.1, walks, Random(100L + it)) - u(0.2, 0.1)).let { e -> e * e } }
            return sqrt(s / 40)
        }
        val ratio = rms(100) / rms(1600)
        assertTrue(ratio in 2.5..6.5, "16x walks should cut error ~4x, got $ratio")
    }

    @Test
    fun `poisson source on the disk matches the paraboloid`() {
        // -Δu = 4 with u = 0 on the unit circle gives u = 1 - r².
        val wos = WalkOnSpheres(disk { _, _ -> 0.0 }, epsilon = 1e-4, source = { _, _ -> 4.0 })
        val est = wos.solve(0.3, 0.0, 20000, Random(3))
        assertTrue(abs(est - 0.91) < 0.03, "got $est")
    }

    @Test
    fun `a traced walk jumps by the boundary distance and stops in the shell`() {
        val wos = WalkOnSpheres(disk { x, _ -> x }, epsilon = 1e-3)
        val trace = wos.trace(0.2, 0.1, Random(5))
        assertTrue(trace.steps.isNotEmpty())
        assertTrue(abs(trace.steps.first().r - (1 - sqrt(0.05))) < 1e-3, "first radius ${trace.steps.first().r}")
        assertTrue(abs(sqrt(trace.endX * trace.endX + trace.endY * trace.endY) - 1) < 2e-3)
        assertTrue(abs(trace.value - trace.endX) < 0.02)
    }

    @Test
    fun `pieces keep open edges open and their own values`() {
        val top = afield.geometry.path.FLine().moveTo(-1.0, 1.0).lineTo(1.0, 1.0)
        val bottom = afield.geometry.path.FLine().moveTo(-1.0, -1.0).lineTo(1.0, -1.0)
        val b = WosBoundary.pieces(listOf(top to 1.0, bottom to -1.0), spacing = 0.5f)
        val out = DoubleArray(2)
        b.closest(0.0, 0.8, out)
        assertTrue(abs(out[0] - 0.2) < 1e-6 && out[1] == 1.0)
        b.closest(0.0, -0.9, out)
        assertTrue(abs(out[0] - 0.1) < 1e-6 && out[1] == -1.0)
        var n = 0
        b.forEachSegment { _, _, _, _, _, _ -> n++ }
        assertTrue(n == 2, "two straight edges stay one segment each, got $n")
    }
}
