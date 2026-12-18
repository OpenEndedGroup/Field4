package afield.simulation.physics

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the one orientation every [Collider] shares (`dev_docs/physics/COLLIDER_ORIENTATION.md`):
 * [Collider.penetration] is positive inside the solid, its normal is unit length and points out of
 * the solid, moving a hit point by `depth * normal` puts it on the surface, and [Collider.project]
 * moves a still particle by that same displacement.
 *
 * Each collider is checked over the same scatter, and the number of points that actually hit is
 * floored per collider, so a shape the scatter never reaches fails instead of passing vacuously.
 */
class ColliderOrientationTest {

    private fun cases(): List<Pair<String, Collider>> = listOf(
        "plane" to PlaneCollider(0f, -1f, 0f, offset = -0.5f),
        "sphere outside" to SphereCollider(0.3f, 0.2f, -0.1f, radius = 1.5f),
        "sphere inside" to SphereCollider(0.3f, 0.2f, -0.1f, radius = 1.5f, inside = true),
        "capsule outside" to CapsuleCollider(-1f, 0f, 0f, 1f, 0.5f, 0.2f, radius = 0.9f),
        "capsule inside" to CapsuleCollider(-1f, 0f, 0f, 1f, 0.5f, 0.2f, radius = 0.9f, inside = true),
        "box inside" to BoxCollider(-1.5f, -1.2f, -1.4f, 1.3f, 1.1f, 1.6f, inside = true),
        "box outside" to BoxCollider(-1.5f, -1.2f, -1.4f, 1.3f, 1.1f, 1.6f, inside = false),
        "sdf sphere" to SdfCollider({ x, y, z -> sqrt(x * x + y * y + z * z) - 1.4f }),
        "stairs default" to StaircaseCollider(0.7f, 0.4f),
        "stairs y-up" to StaircaseCollider(0.7f, 0.4f, solidSign = -1f),
        "stairs along z" to StaircaseCollider(0.7f, 0.4f, runAxis = 2),
        "stairs x-up, run -y" to StaircaseCollider(0.7f, 0.4f, runAxis = 1, runSign = -1f, solidAxis = 0, solidSign = -1f),
    )

    private fun points(): List<DoubleArray> {
        val rng = java.util.Random(1216)
        return List(4000) { doubleArrayOf((rng.nextDouble() - 0.5) * 5, (rng.nextDouble() - 0.5) * 5, (rng.nextDouble() - 0.5) * 5) }
    }

    @Test
    fun hitNormalsPointOutOfTheSolidAndReachTheSurface() {
        for ((name, c) in cases()) {
            c.friction = 0f
            var hits = 0
            val n = DoubleArray(3)
            val n2 = DoubleArray(3)
            for (p in points()) {
                val d = c.penetration(p[0], p[1], p[2], n)
                if (d <= 1e-3) continue
                hits++
                assertEquals(1.0, sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]), 1e-5, "$name: unit normal")
                val after = c.penetration(p[0] + d * n[0], p[1] + d * n[1], p[2] + d * n[2], n2)
                assertTrue(after <= 2e-3, "$name: one push lands on the surface, left $after at ${p.toList()}")
                // A smaller step along the normal is still inside, but less so: the normal points out.
                val half = c.penetration(p[0] + 0.5 * d * n[0], p[1] + 0.5 * d * n[1], p[2] + 0.5 * d * n[2], n2)
                assertTrue(half < d, "$name: moving along the normal reduces depth ($half vs $d)")

                val state = SimdVerlet.State3.empty(1)
                state.addParticle(x0 = p[0].toFloat(), y0 = p[1].toFloat(), z0 = p[2].toFloat(),
                    px0 = p[0].toFloat(), py0 = p[1].toFloat(), pz0 = p[2].toFloat())
                c.project(state)
                assertEquals(p[0] + d * n[0], state.x[0].toDouble(), 2e-3, "$name: project x agrees with penetration")
                assertEquals(p[1] + d * n[1], state.y[0].toDouble(), 2e-3, "$name: project y agrees with penetration")
                assertEquals(p[2] + d * n[2], state.z[0].toDouble(), 2e-3, "$name: project z agrees with penetration")
            }
            println("$name: $hits hits")
            assertTrue(hits >= 100, "$name: the scatter reaches the solid ($hits hits)")
        }
    }

    /** The default staircase's solid is +y and its treads face -y; that is what existing callers rely on. */
    @Test
    fun defaultStaircaseKeepsItsOrientation() {
        val s = StaircaseCollider(1f, 0.5f)
        val n = DoubleArray(3)
        assertTrue(s.penetration(0.2, 0.1, 0.0, n) > 0.0)
        assertEquals(listOf(0.0, -1.0, 0.0), n.toList())
        assertTrue(s.penetration(0.95, 0.4, 0.0, n) > 0.0)
        assertEquals(listOf(1.0, 0.0, 0.0), n.toList())
        assertTrue(s.penetration(0.2, -0.1, 0.0, n) < 0.0, "above the tread (smaller y) is clear")
    }

    /**
     * A re-oriented staircase is the default one seen through an axis map: same depth, normal
     * mapped. Checked for the y-up and the along-z flights.
     */
    @Test
    fun reorientedStaircaseIsTheDefaultThroughAnAxisMap() {
        val ref = StaircaseCollider(0.7f, 0.4f)
        val yUp = StaircaseCollider(0.7f, 0.4f, solidSign = -1f)
        val alongZ = StaircaseCollider(0.7f, 0.4f, runAxis = 2)
        val a = DoubleArray(3); val b = DoubleArray(3)
        for (p in points()) {
            val d = ref.penetration(p[0], p[1], p[2], a)
            val d1 = yUp.penetration(p[0], -p[1], p[2], b)
            assertEquals(d, d1, 1e-9); assertEquals(a[0], b[0], 0.0); assertEquals(a[1], -b[1], 0.0); assertEquals(a[2], b[2], 0.0)
            val d2 = alongZ.penetration(p[2], p[1], p[0], b)
            assertEquals(d, d2, 1e-9); assertEquals(a[0], b[2], 0.0); assertEquals(a[1], b[1], 0.0); assertEquals(a[2], b[0], 0.0)
        }
    }

    /** A particle falling along -y (gravity for a y-up scene) comes to rest on a y-up staircase's tread. */
    @Test
    fun particleRestsOnYUpStairs() {
        val stairs = StaircaseCollider(1f, 0.5f, solidSign = -1f)
        val state = SimdVerlet.State3.empty(1)
        state.addParticle(x0 = 1.5f, y0 = 3f, z0 = 0f, px0 = 1.5f, py0 = 3f, pz0 = 0f)
        repeat(400) {
            val vy = state.y[0] - state.py[0] - 0.001f
            state.py[0] = state.y[0]
            state.y[0] += vy
            stairs.project(state)
        }
        // Step 1's tread in local y is originY + rise = 0.5 below, so world y = -0.5.
        assertEquals(-0.5f, state.y[0], 1e-3f, "rests on step 1's tread")
        assertEquals(1.5f, state.x[0], 1e-4f)
        assertTrue(abs(state.y[0] - state.py[0]) < 1e-3f, "at rest")
    }
}
