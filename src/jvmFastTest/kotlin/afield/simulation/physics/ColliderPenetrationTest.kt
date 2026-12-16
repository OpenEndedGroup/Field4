package afield.simulation.physics

import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Covers [Collider.penetration], the read-only query: for every collider type it must agree with
 * the displacement [Collider.projectRange] gives a still, frictionless particle; it must leave
 * [Collider.contacts] alone; and its `pad` must act as extra margin.
 */
class ColliderPenetrationTest {

    private fun colliders(): List<Pair<String, Collider>> = listOf(
        "plane" to PlaneCollider(0.2f, 1f, -0.1f, -0.3f).also { it.margin = 0.02f },
        "sphere" to SphereCollider(0.1f, -0.2f, 0.05f, 0.6f),
        "sphere inside" to SphereCollider(0f, 0f, 0f, 1.1f, inside = true).also { it.margin = 0.05f },
        "capsule" to CapsuleCollider(-0.5f, 0f, 0f, 0.6f, 0.3f, 0.1f, 0.35f).also { it.margin = 0.01f },
        "capsule inside" to CapsuleCollider(-0.5f, 0f, 0f, 0.6f, 0.3f, 0.1f, 0.9f, inside = true),
        "box outside" to BoxCollider(-0.4f, -0.3f, -0.5f, 0.5f, 0.2f, 0.4f, inside = false).also { it.margin = 0.02f },
        "box inside" to BoxCollider(-0.7f, -0.6f, -0.8f, 0.7f, 0.6f, 0.8f, inside = true),
        "sdf ball" to SdfCollider({ x, y, z -> sqrt(x * x + y * y + z * z) - 0.55f }, maxSteps = 1).also { it.translate(0.1f, 0f, 0f) },
        "stairs" to StaircaseCollider(run = 0.3f, rise = 0.2f, originX = -0.6f, originY = -0.4f),
    )

    private fun probe(x: Float, y: Float, z: Float) = SimdVerlet.State3(
        floatArrayOf(x), floatArrayOf(y), floatArrayOf(z), floatArrayOf(x), floatArrayOf(y), floatArrayOf(z),
        FloatArray(1), FloatArray(1), FloatArray(1)
    )

    @Test
    fun queryAgreesWithProjectionOnEveryColliderType() {
        val rnd = Random(7)
        val n = DoubleArray(3)
        for ((name, c) in colliders()) {
            c.friction = 0f; c.tangentialDamping = 0f; c.restitution = 0f
            var hits = 0
            repeat(4000) {
                val x = rnd.nextDouble(-1.2, 1.2).toFloat(); val y = rnd.nextDouble(-1.2, 1.2).toFloat(); val z = rnd.nextDouble(-1.2, 1.2).toFloat()
                val s = probe(x, y, z)
                val hit = c.projectRange(s, 0, 1)
                val d = c.penetration(x.toDouble(), y.toDouble(), z.toDouble(), n)
                if (hit == 0) {
                    assertTrue(d <= 1e-5, "$name: clear by projection at ($x, $y, $z) but query says depth $d")
                } else {
                    hits++
                    assertTrue(d > -1e-5, "$name: projection moved ($x, $y, $z) but query says clear ($d)")
                    for ((a, moved) in listOf(s.x[0] - x, s.y[0] - y, s.z[0] - z).withIndex()) {
                        assertEquals(moved.toDouble(), d * n[a], 2e-5, "$name: axis $a at ($x, $y, $z)")
                    }
                }
            }
            assertTrue(hits > 100, "$name: only $hits of the random points touched it; the test is not testing")
        }
    }

    @Test
    fun queryLeavesContactsAndShapeAlone() {
        val n = DoubleArray(3)
        for ((name, c) in colliders()) {
            c.project(probe(0f, 0f, 0f))
            val before = c.contacts
            val f = c.friction
            repeat(50) { c.penetration(0.01 * it, -0.02 * it, 0.0, n) }
            assertEquals(before, c.contacts, "$name: contacts changed")
            assertEquals(f, c.friction, "$name: friction changed")
            c.project(probe(0f, 0f, 0f))
            assertEquals(before, c.contacts, "$name: projection result changed after querying")
        }
    }

    @Test
    fun padActsAsMargin() {
        val rnd = Random(11)
        val n1 = DoubleArray(3); val n2 = DoubleArray(3)
        for ((name, c) in colliders()) {
            val m = c.margin
            repeat(500) {
                val x = rnd.nextDouble(-1.2, 1.2); val y = rnd.nextDouble(-1.2, 1.2); val z = rnd.nextDouble(-1.2, 1.2)
                c.margin = m
                val padded = c.penetration(x, y, z, n1, 0.03)
                c.margin = m + 0.03f
                val margined = c.penetration(x, y, z, n2)
                assertEquals(margined, padded, 1e-6, "$name at ($x, $y, $z)")
            }
            c.margin = m
        }
    }

    @Test
    fun disabledColliderIsNeverHit() {
        val c = SphereCollider(0f, 0f, 0f, 1f).also { it.enabled = false }
        assertEquals(Double.NEGATIVE_INFINITY, c.penetration(0.0, 0.0, 0.0, DoubleArray(3)))
    }

    @Test
    fun penaltyMatchesQueryAndKeepsContacts() {
        val sphere = SphereCollider(0f, 0f, 0f, 0.5f)
        sphere.project(probe(0f, 0.1f, 0f))
        val before = sphere.contacts
        val penalty = ColliderPenalty(listOf(sphere), 1000.0)
        val g = DoubleArray(3); val hb = DoubleArray(9)
        val e = penalty.add(0, 0.0, 0.3, 0.0, g, hb)
        assertEquals(0.5 * 1000.0 * 0.2 * 0.2, e, 1e-9)
        assertEquals(-1000.0 * 0.2, g[1], 1e-9)
        assertEquals(1000.0, hb[4], 1e-9)
        assertEquals(before, sphere.contacts)
    }
}
