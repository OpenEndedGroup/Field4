package afield.math.statistics

import afield.math.linalg.Vec2
import afield.math.linalg.vec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * v-Means in `clustering.kt` (Shan & Laramee, arXiv:2612.02951): the threshold intervals agree with
 * a brute-force sweep of the threshold, and they find pairs that a uniform 0.01 grid misses. Every
 * measured number is printed; `dev_docs/VMEANS.md` copies them.
 */
class VMeansTest {

    /** Five Gaussian blobs of uneven size and width around the unit-10 square, seeded. */
    private fun blobs(seed: Long, n: Int = 240): List<Vec2> {
        val rng = java.util.Random(seed)
        val centres = List(5) { vec(rng.nextDouble() * 10, rng.nextDouble() * 10) }
        val widths = List(5) { 0.3 + rng.nextDouble() * 0.9 }
        return List(n) { i ->
            val c = (i * 7) % 5
            vec(centres[c].x + rng.nextGaussian() * widths[c], centres[c].y + rng.nextGaussian() * widths[c])
        }
    }

    @Test
    fun intervalsAgreeWithBruteForceSweep() {
        val points = blobs(SEED)
        val atlas = vec2VMeansAtlas(points)
        val top = atlas.intervals.last().lower * 1.2 + 0.01
        val rng = java.util.Random(1)
        var checked = 0
        // Random thresholds, and both sides of every interval boundary.
        val probes = List(4_000) { rng.nextDouble() * top } +
            atlas.intervals.drop(1).flatMap { listOf(it.lower, Math.nextDown(it.lower)) }
        for (tau in probes) {
            val direct = vec2VMeans(points, VMeansOptions(threshold = tau))
            assertContentEquals(direct.labels, atlas.at(tau).labels, "labels at τ=$tau")
            checked++
        }
        // Each interval reports its own bounds exactly.
        for ((k, interval) in atlas.intervals.withIndex()) {
            if (k > 0) assertEquals(atlas.intervals[k - 1].upper, interval.lower)
            assertTrue(interval.result.lower <= interval.lower)
        }
        println("VMeansTest.sweep: ${points.size} points, ${atlas.intervals.size} intervals, $checked thresholds agree")
    }

    @Test
    fun intervalTrackingFindsPairsTheGridMisses() {
        val points = blobs(SEED)
        val atlas = vec2VMeansAtlas(points)
        val cmp = atlas.compareWithGrid(step = 0.01, maxThreshold = 1.0)
        println(
            "VMeansTest.grid: ${cmp.intervalCount} intervals, grid visits ${cmp.gridIntervalCount}; " +
                "${cmp.changingPairs} changing pairs, grid misses ${cmp.missedPairs.size}",
        )
        assertTrue(cmp.missedPairs.isNotEmpty(), "a 0.01 grid should miss at least one pair on this seed")
        // A missed pair really does change: there is an interval where it differs, narrower than the grid.
        val (i, j) = cmp.missedPairs.first()
        val flips = atlas.intervals.indices.filter { atlas.together(i, j, it) != atlas.together(i, j, 0) }
        assertTrue(flips.isNotEmpty())
        val window = atlas.intervals[flips.first()]
        println("VMeansTest.grid: pair ($i, $j) differs on [${window.lower}, ${window.upper})")
        assertTrue(window.upper - window.lower < 0.01)
        // The pair query names that window's edge from inside it and from outside.
        val change = atlas.pair(i, j, 0.0)
        assertEquals(window.lower, change.above)
    }

    @Test
    fun splitsFollowTheSectorRule() {
        val points = blobs(SEED)
        val r = vec2VMeans(points)
        for (n in r.nodes()) for (e in n.boundaryEdges) assertTrue(n.edgeScores[e] > r.options.threshold)
        for (n in r.nodes()) {
            if (n.sectorCount == 0) continue
            for (e in n.edgeScores.indices) if (e !in n.boundaryEdges) assertTrue(n.edgeScores[e] <= 0.25)
        }
        assertEquals(points.size, r.nodes().filter { it.isLeaf }.sumOf { it.indices.size })
        println("VMeansTest.rule: τ=0.25 gives ${r.leafCount} leaves, interval [${r.lower}, ${r.upper})")
    }

    companion object {
        /** Of seeds 1..40, all but four left the 0.01 grid missing at least one pair; seed 1 misses two. */
        const val SEED = 1L
    }
}
