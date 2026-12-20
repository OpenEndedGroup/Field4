package afield.geometry.spatial

import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import java.util.SplittableRandom
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * [matchPointsExact] against the Hungarian [assignment] on random clouds (same cost, and a certified
 * gap that covers it), its certificate checked against every pair by brute force, the 3D form against
 * Hungarian on a dense cost matrix, and a timing table at 10k and 100k points printed from a real run.
 */
class ExactOtTest {
    private fun cloud(n: Int, seed: Long, dx: Float = 0f): List<Vec2> {
        val r = SplittableRandom(seed)
        return List(n) { Vec2(r.nextDouble().toFloat() + dx, r.nextDouble().toFloat()) }
    }

    // Coordinates widen to Double before subtracting, as the solver does, so costs agree to the bit.
    private fun d2(p: Vec2, q: Vec2): Double {
        val dx = p.x.toDouble() - q.x.toDouble()
        val dy = p.y.toDouble() - q.y.toDouble()
        return dx * dx + dy * dy
    }

    private fun dense(a: List<Vec2>, b: List<Vec2>) = Array(a.size) { i -> DoubleArray(b.size) { j -> d2(a[i], b[j]) } }

    private fun cost(a: List<Vec2>, b: List<Vec2>, p: IntArray) = a.indices.sumOf { d2(a[it], b[p[it]]) }

    @Test
    fun equalsHungarianOnRandomClouds() {
        val r = SplittableRandom(11)
        repeat(12) { trial ->
            val n = 20 + r.nextInt(600)
            // a shifted, squashed target cloud so the transport is not near-identity
            val a = cloud(n, 100L + trial)
            val b = cloud(n, 200L + trial, dx = 0.3f * (trial % 3)).map { Vec2(it.x, it.y * 0.5f) }
            val exact = matchPointsExact(a, b)
            assertContentEquals((0 until n).toList(), exact.targetOfSource.sorted(), "a bijection")
            val hungarian = cost(a, b, assignment(dense(a, b)))
            assertEquals(hungarian, exact.primalCost, 1e-9 * hungarian, "trial $trial, n=$n")
            assertEquals(cost(a, b, exact.targetOfSource), exact.primalCost, 1e-9 * hungarian)
            assertTrue(exact.dualBound <= hungarian + 1e-9 * hungarian, "dual bound is a lower bound")
            assertTrue(exact.relativeGap <= 1e-9, "certified: ${exact.relativeGap}")
        }
    }

    @Test
    fun certificateHoldsForEveryPair() {
        val a = cloud(300, 5)
        val b = cloud(300, 6).map { Vec2(it.x * 2f, it.y * 0.3f) }
        val r = matchPointsExact(a, b, neighbours = 3)
        for (i in a.indices) for (j in b.indices) {
            assertTrue(r.sourcePotential[i] + r.targetPotential[j] <= d2(a[i], b[j]) + 1e-12, "dual feasible at $i,$j")
        }
        assertTrue(r.phases.sumOf { it.addedEdges } > 0, "three neighbours are too few; pricing must add edges")
        assertEquals(cost(a, b, assignment(dense(a, b))), r.primalCost, 1e-9 * r.primalCost)
    }

    private fun d3(p: Vec3, q: Vec3): Double {
        val x = p.x.toDouble() - q.x.toDouble()
        val y = p.y.toDouble() - q.y.toDouble()
        val z = p.z.toDouble() - q.z.toDouble()
        return x * x + y * y + z * z
    }

    @Test
    fun threeDimensionsEqualHungarian() {
        val r = SplittableRandom(7)
        val a = List(250) { Vec3(r.nextDouble().toFloat(), r.nextDouble().toFloat(), r.nextDouble().toFloat()) }
        val b = List(250) { Vec3((r.nextDouble() * 2).toFloat(), r.nextDouble().toFloat(), (r.nextDouble() * 0.2).toFloat()) }
        val dense = Array(250) { i -> DoubleArray(250) { j -> d3(a[i], b[j]) } }
        val h = assignment(dense)
        val hc = h.indices.sumOf { dense[it][h[it]] }
        val e = matchPointsExact(a, b)
        assertEquals(hc, e.primalCost, 1e-9 * hc)
    }

    @Test
    fun timingTable() {
        println("n | BSP-OT cost | exact cost | dual bound | relative gap | phases | bids | edges | ms")
        for (n in listOf(10_000, 100_000)) {
            val a = cloud(n, 1)
            val b = cloud(n, 2, dx = 0.25f)
            val r = matchPointsExact(a, b)
            println("$n | ${r.startCost} | ${r.primalCost} | ${r.dualBound} | ${r.relativeGap} | ${r.phases.size} | ${r.bids} | ${r.candidateEdges} | ${r.millis.toLong()}")
            assertTrue(r.primalCost <= r.startCost)
            assertTrue(r.relativeGap <= 1e-9, "certified at $n: ${r.relativeGap}")
        }
    }
}
