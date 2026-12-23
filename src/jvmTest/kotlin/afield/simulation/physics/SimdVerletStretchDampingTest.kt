package afield.simulation.physics

import afield.math.linalg.vec
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Covers [SimdVerlet.stretchDamping] with no rigid bodies about; [SimdVerletDyn4jBridgeTest] has the rest. */
class SimdVerletStretchDampingTest {

    private val dt = 1f / 240f

    /** A free sheet laid out stretched one way and squashed the other, so that it rings. */
    private fun looseSheet(damping: Float) = SimdVerlet(SimdVerlet.State3.empty()).also { sim ->
        sim.addCloth(
            width = 10, height = 10, spacing = 0.25f, stiffness = 1920f, mass = 0.1f, curvatureStrength = 0f,
            pinned = { _, _ -> false }, position = { col, row -> vec(col * 0.27f, row * 0.23f, 0.01f * col * row) }
        )
        sim.stretchDamping = damping
    }

    private class Motion(val px: Double, val py: Double, val spin: Double, val speed: Double)

    private fun motion(sim: SimdVerlet): Motion {
        val s = sim.state
        var px = 0.0
        var py = 0.0
        var spin = 0.0
        var square = 0.0
        for (i in 0 until s.size) {
            val vx = (s.x[i] - s.px[i]) / dt.toDouble()
            val vy = (s.y[i] - s.py[i]) / dt.toDouble()
            px += 0.1 * vx
            py += 0.1 * vy
            spin += 0.1 * (s.x[i] * vy - s.y[i] * vx)
            square += vx * vx + vy * vy
        }
        return Motion(px, py, spin, sqrt(square / s.size))
    }

    @Test
    fun ringingDiesAndMomentumDoesNotChange() {
        fun after(damping: Float) = looseSheet(damping).let { sim ->
            repeat(480) { sim.step(dt, 1f, 0f, 1, sim.constraints4) }
            motion(sim)
        }
        val free = after(0f)
        val damped = after(0.1f)
        assertTrue(free.speed > 0.5, "undamped it should still ring: ${free.speed}")
        assertTrue(damped.speed < 0.05 * free.speed, "damped ${damped.speed} against ${free.speed}")
        for ((name, value) in listOf("x" to damped.px, "y" to damped.py, "spin" to damped.spin)) assertEquals(0.0, value, 5e-3, name)
    }

    @Test
    fun aFallIsNotSlowed() {
        val sim = looseSheet(0.1f)
        val s = sim.state
        repeat(240) { sim.step(dt, 1f, 0f, 1, sim.constraints4) { state, _ -> for (i in 0 until state.size) state.ay[i] += 0.98f } }
        assertEquals(9.8, motion(sim).py / (0.1 * s.size), 0.01)
    }

    /**
     * A rope at half its stiffness ceiling with something heavy on its end: it stays finite, and settles, however
     * strong the damping. A sheet at a third of its ceiling, stretched a fifth both ways, is the case where damping
     * the velocities before adding the springs blows up.
     */
    @Test
    fun itIsStableAtAnyStrength() {
        val h = 1f / 480f
        for (seconds in listOf(0.02f, 0.1f, 1f, 100f)) for (load in listOf(0.1f, 5f)) {
            val sim = SimdVerlet(SimdVerlet.State3.empty())
            val rope = sim.addStrand(count = 21, spacing = 0.2f, stiffness = 11520f, mass = 0.1f, position = { n -> vec(0f, n * 0.2f, 0f) }, pinned = { it == 0 })
            sim.state.invMass!![rope[20]] = 1f / load
            sim.stretchDamping = seconds
            repeat(960) { sim.step(h, 1f, 0f, 1, sim.constraints4) { s, _ -> for (i in 1..20) s.ay[i] += 9.8f / s.invMass!![i] } }
            val length = hypot(sim.state.x[rope[20]], sim.state.y[rope[20]])
            assertTrue(length > 3.99f && length < 4.3f, "$seconds s, load $load: length $length")
        }

        val sheet = SimdVerlet(SimdVerlet.State3.empty())
        sheet.addCloth(
            width = 12, height = 12, spacing = 0.25f, stiffness = 1920f, mass = 0.1f, curvatureStrength = 0f,
            position = { col, row -> vec(col * 0.3f + 0.001f * (row % 2), row * 0.3f + 0.001f * (col % 2), 0f) },
            pinned = { col, row -> col == 0 || row == 0 || col == 11 || row == 11 }
        )
        sheet.stretchDamping = 0.1f
        repeat(960) { sheet.step(dt, 1f, 0f, 1, sheet.constraints4) }
        val s = sheet.state
        val fastest = (0 until s.size).maxOf { abs(s.x[it] - s.px[it]) + abs(s.y[it] - s.py[it]) } / dt
        assertTrue(fastest < 0.05f, "still moving at $fastest")
    }

    /**
     * Off, which is the default, a step is bit for bit the frame it was before there was any damping: gravity, the
     * constraint solve and the integration, put together here from the kernels.
     */
    @Test
    fun offItChangesNothing() {
        val stepped = looseSheet(0f)
        val byHand = looseSheet(0f)
        assertEquals(0f, SimdVerlet(SimdVerlet.State3.empty()).stretchDamping)
        repeat(480) {
            stepped.step(dt, 0.999f, 9.8f, 4, stepped.constraints4)
            val s = byHand.state
            SimdVerlet.zero3(s)
            for (i in 0 until s.size) s.ay[i] += 9.8f
            SimdVerlet.solveDirectedDist4InPlace(state = s, constraints = byHand.constraints4!!, iterations = 4)
            SimdVerlet.integrateVerlet3(s, dt = dt, damping = 0.999f)
        }
        val a = stepped.state
        val b = byHand.state
        for ((one, other) in listOf(a.x to b.x, a.y to b.y, a.z to b.z, a.px to b.px, a.py to b.py, a.pz to b.pz)) {
            assertContentEquals(other.copyOf(b.size), one.copyOf(a.size))
        }
    }

    @Test
    fun aNegativeTimeIsRefused() {
        assertFailsWith<IllegalArgumentException> { SimdVerlet(SimdVerlet.State3.empty()).stretchDamping = -1f }
    }
}
