package afield.simulation.physics

import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Covers [Cloth.useImplicit]: a [Cloth] on a [SimdVerlet] stepped by implicit Euler keeps its
 * pins, follows its grab, drapes over a collider expressed as a [ColliderPenalty] energy term,
 * and every solver iteration with that term present leaves the incremental potential no higher.
 */
class ClothImplicitTest {

    private fun cloth(width: Int = 10, height: Int = 10): Cloth {
        val sim = SimdVerlet(SimdVerlet.State3.empty())
        sim.addParticle(x0 = -10f, y0 = 0f, z0 = 0f)
        return sim.addCloth(width = width, height = height, spacing = 0.2f)
    }

    @Test
    fun pinnedNodesStayPut() {
        val c = cloth()
        c.useImplicit()
        val before = c.position(0, c.height - 1)
        repeat(60) { c.step(gravity = -9.8f, iterations = 10) }
        val after = c.position(0, c.height - 1)
        assertEquals(before.x, after.x, 0f)
        assertEquals(before.y, after.y, 0f)
        assertTrue(c.position(0, 0).y < before.y - 1.5f, "the free bottom row hangs below the pinned top")
        val sim = c.sim
        assertEquals(-10f, sim.state.x[0], 0f, "a particle outside the cloth is not moved")
    }

    @Test
    fun grabMovesTheSheet() {
        val c = cloth()
        c.useImplicit()
        repeat(30) { c.step(gravity = -9.8f, iterations = 10) }
        val p = c.position(5, 0)
        val i = c.grabNearest(p.x, p.y, p.z)
        assertEquals(c[5, 0], i)
        c.moveGrabbed(p.x, p.y, p.z + 1f)
        repeat(60) { c.step(gravity = -9.8f, iterations = 10) }
        val q = c.position(5, 0)
        assertTrue(q.z > p.z + 0.7f, "grabbed node followed its target in z: ${q.z}")
        assertTrue(c.position(5, 1).z > p.z + 0.3f, "its neighbour came along: ${c.position(5, 1).z}")
    }

    @Test
    fun sheetDrapesOverASphereInsteadOfPassingThrough() {
        val c = cloth(12, 12)
        val ball = SphereCollider(1.1f, 1.1f, 0.6f, radius = 0.5f)
        val s = c.useImplicit(ball)
        // pin nothing but the top two corners, push the sheet onto the sphere along -z
        repeat(120) { c.step(gravity = 0f, iterations = 15, accumulateForces = null); pushZ(c) }
        var minDist = Double.MAX_VALUE
        for (r in 0 until c.height) for (col in 0 until c.width) {
            val p = c.position(col, r)
            val dx = p.x - 1.1; val dy = p.y - 1.1; val dz = p.z - 0.6
            minDist = minOf(minDist, sqrt(dx * dx + dy * dy + dz * dz))
        }
        assertTrue(minDist > 0.5 - 0.05, "no node is deep inside the sphere: $minDist")
        assertTrue(s.contactEnergy > 0.0, "the sphere is holding the sheet")
    }

    private fun pushZ(c: Cloth) {
        // a constant wind toward +z, applied as a velocity nudge through the Verlet history
        for (k in c.base until c.end) c.sim.state.pz[k] -= 0.002f
    }

    @Test
    fun frictionStopsASlidingSheetAndNoFrictionDoesNot() {
        fun slide(mu: Float): Float {
            val sim = SimdVerlet(SimdVerlet.State3.empty())
            val c = sim.addCloth(
                width = 6, height = 6, spacing = 0.1f,
                position = { col, row -> afield.math.linalg.vec(col * 0.1f, 0.005f, row * 0.1f) },
                pinned = { _, _ -> false },
            )
            val floor = PlaneCollider(0f, 1f, 0f, offset = 0f).also { it.margin = 0.01f; it.friction = mu }
            c.useImplicit(floor)
            repeat(20) { c.step(gravity = -9.8f, iterations = 10) }
            // throw it along +x at 1 unit per second
            for (k in c.base until c.end) c.sim.state.px[k] = c.sim.state.x[k] - 1f / 60f
            val x0 = c.position(0, 0).x
            repeat(120) { c.step(gravity = -9.8f, iterations = 10) }
            return c.position(0, 0).x - x0
        }
        val frictionless = slide(0f)
        val rough = slide(0.6f)
        assertTrue(frictionless > 0.9f, "a frictionless sheet keeps sliding: $frictionless")
        assertTrue(rough < 0.25f * frictionless, "a rough floor stops it: $rough against $frictionless")
    }

    @Test
    fun everyIterationLowersTheEnergyWithAColliderPresent() {
        for (newton in listOf(false, true)) {
            val sheet = ImplicitCloth.grid(10, 10, spacing = 0.1)
            sheet.potentials += ColliderPenalty(listOf(SphereCollider(0.45f, -0.6f, 0.35f, radius = 0.3f)), 4e4)
            repeat(20) { sheet.beginStep(); repeat(10) { sheet.vbdIteration() }; sheet.endStep() }
            for (i in 0 until sheet.n) sheet.v[3 * i + 2] = 9.0
            sheet.beginStep()
            var e = sheet.energy()
            repeat(12) {
                if (newton) sheet.newtonIteration() else sheet.vbdIteration()
                val e1 = sheet.energy()
                assertTrue(e1 <= e + 1e-6 * (1 + kotlin.math.abs(e)), "newton=$newton: E rose $e -> $e1")
                e = e1
            }
            val contact = sheet.potentials.single()
            val touching = (0 until sheet.n).count {
                contact.add(it, sheet.x[3 * it], sheet.x[3 * it + 1], sheet.x[3 * it + 2], null, null) > 0
            }
            assertTrue(touching > 0, "newton=$newton: the sphere is in contact with the sheet")
        }
    }
}
