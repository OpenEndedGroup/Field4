package afield.simulation.physics

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Covers [ImplicitCloth]: the gradient matches finite differences, every iteration of both
 * solvers leaves E no higher than it found it, and converged VBD and Newton land on the same
 * positions.
 */
class ImplicitClothTest {

    private fun moving(): ImplicitCloth {
        val c = ImplicitCloth.grid(6, 5, spacing = 0.1)
        val rng = Random(3)
        for (i in c.v.indices) c.v[i] = rng.nextDouble() - 0.5
        c.beginStep()
        return c
    }

    @Test
    fun gradientMatchesFiniteDifferences() {
        val c = moving()
        for (i in c.x.indices) c.x[i] += 0.01 * kotlin.math.sin(i * 1.7)
        val g = DoubleArray(c.x.size)
        c.gradient(g)
        val eps = 1e-6
        for (k in c.x.indices) {
            if (c.pinned[k / 3]) continue
            val x0 = c.x[k]
            c.x[k] = x0 + eps; val ep = c.energy()
            c.x[k] = x0 - eps; val em = c.energy()
            c.x[k] = x0
            val fd = (ep - em) / (2 * eps)
            assertTrue(abs(fd - g[k]) <= 1e-4 * (1 + abs(fd)), "component $k: fd $fd vs ${g[k]}")
        }
    }

    @Test
    fun everyIterationLowersTheIncrementalPotential() {
        val solvers = mapOf<String, (ImplicitCloth) -> Unit>(
            "vbd" to { c -> c.vbdIteration() },
            "newton" to { c -> c.newtonIteration() },
        )
        for ((name, step) in solvers) {
            val c = moving()
            var e = c.energy()
            repeat(15) {
                step(c)
                val e1 = c.energy()
                assertTrue(e1 <= e + 1e-9 * abs(e), "$name iteration $it raised E from $e to $e1")
                e = e1
            }
        }
    }

    @Test
    fun convergedVbdAndNewtonAgree() {
        val a = moving()
        val b = moving()
        repeat(4000) { a.vbdIteration() }
        repeat(30) { b.newtonIteration(cgIterations = 400, cgTolerance = 1e-10) }
        var worst = 0.0
        for (i in a.x.indices) worst = maxOf(worst, abs(a.x[i] - b.x[i]))
        assertTrue(a.residual() < 1e-6 && b.residual() < 1e-6, "residuals ${a.residual()} ${b.residual()}")
        assertTrue(worst < 1e-6, "VBD and Newton differ by $worst")
    }
}
