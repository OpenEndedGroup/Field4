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
}
