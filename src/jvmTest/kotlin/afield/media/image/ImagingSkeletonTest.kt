package afield.media.image

import afield.geometry.path.FLine
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * [Img.thin], [Img.traceSkeleton] and [Img.toSkeletonFLines] on shapes whose skeleton is known: a bar
 * thins to its midline, a ring to one closed loop, a plus to four arms meeting at its centre, and
 * pruning removes the whiskers a rectangle's corners grow.
 */
class ImagingSkeletonTest {
    private fun mask(w: Int, h: Int, inside: (Int, Int) -> Boolean) = Img.generate(w, h) { x, y -> if (inside(x, y)) 1f else 0f }

    private fun Img.onPixels() = (0 until pixelCount).filter { data[it] > 0.5f }.map { it % width to it / width }

    @Test fun aBarThinsToItsMidline() {
        val skel = mask(80, 30) { x, y -> x in 10..69 && y in 10..18 }.thin()
        val px = skel.onPixels()
        assertTrue(px.isNotEmpty(), "the bar vanished")
        assertTrue(px.all { (_, y) -> abs(y - 14) <= 1 }, "skeleton off the midline: ${px.map { it.second }.toSet()}")
        val cols = px.groupBy { it.first }
        assertTrue(cols.values.all { it.size == 1 }, "skeleton is more than one pixel wide in some column")
        assertTrue(cols.size >= 50, "midline too short: ${cols.size} of 60 columns")
    }

    @Test fun aRingStaysOneClosedLoop() {
        val ring = mask(64, 64) { x, y -> hypot(x - 32.0, y - 32.0) in 12.0..18.0 }
        val paths = ring.thin().traceSkeleton()
        assertEquals(1, paths.size, "a ring is one stroke, got ${paths.map { it.size }}")
        assertTrue(paths[0].all { abs(hypot(it.x - 32.0, it.y - 32.0) - 15.0) < 2.0 }, "loop is not at the ring's mid radius")
        val lines = ring.toSkeletonFLines()
        assertEquals(1, lines.size)
        assertTrue(lines[0].nodes.last() is FLine.Close, "the ring's FLine should come back closed")
    }

    @Test fun aPlusIsFourArmsMeetingAtTheCentre() {
        val plus = mask(81, 81) { x, y -> (abs(x - 40) <= 3 && y in 10..70) || (abs(y - 40) <= 3 && x in 10..70) }
        val arms = plus.thin().traceSkeleton(pruneSpurs = 6)
        assertEquals(4, arms.size, "a plus has four arms, got ${arms.map { it.size }}")
        // Each arm has one end near the centre and the other near a tip.
        for (a in arms) {
            val ends = listOf(a.first(), a.last()).map { hypot(it.x - 40.0, it.y - 40.0) }.sorted()
            assertTrue(ends[0] < 4.0, "arm does not reach the centre: $ends")
            assertTrue(ends[1] > 25.0, "arm does not reach its tip: $ends")
        }
    }

    @Test fun pruningRemovesAWhiskerFromABump() {
        // A bar with a small knob on its upper edge: the knob thins to a short side branch.
        val bar = mask(100, 40) { x, y -> (x in 10..89 && y in 16..24) || (x in 46..53 && y in 10..16) }
        val raw = bar.thin().traceSkeleton()
        val pruned = bar.thin().traceSkeleton(pruneSpurs = 12)
        assertTrue(raw.size >= 3, "the knob should grow a side branch, got ${raw.map { it.size }}")
        assertTrue(pruned.size < raw.size, "pruning removes the side branch: ${raw.size} -> ${pruned.size}")
        assertTrue(pruned.flatten().all { abs(it.y - 20.0) <= 1.5 }, "what survives is the midline")
        assertTrue(pruned.sumOf { it.size } >= 60, "and the midline is still all there")
    }

    @Test fun foregroundOnTheImageEdgeIsThinnedToo() {
        val skel = mask(40, 9) { _, _ -> true }.thin()
        val px = skel.onPixels()
        assertTrue(px.isNotEmpty() && px.all { (_, y) -> abs(y - 4) <= 1 }, "edge-touching bar thins to its midline: $px")
    }

    @Test fun theArrayEntryPointMatchesImgThin() {
        val img = mask(60, 40) { x, y -> hypot(x - 30.0, y - 20.0) < 15 || (x in 5..55 && y in 18..22) }
        val w = img.width + 2
        val h = img.height + 2
        val raw = BooleanArray(w * h)
        for (y in 0 until img.height) for (x in 0 until img.width) raw[(y + 1) * w + x + 1] = img.at(x, y) > 0.5f
        zhangSuenThin(raw, w, h)
        val viaImg = img.thin()
        for (y in 0 until img.height) for (x in 0 until img.width) assertEquals(raw[(y + 1) * w + x + 1], viaImg.at(x, y) > 0.5f)
    }
}
