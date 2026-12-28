package afield.geometry.path

import afield.geometry.path.LineArrangementTest.Companion.circle
import afield.geometry.path.LineArrangementTest.Companion.randomDrawing
import afield.geometry.path.LineArrangementTest.Companion.segment
import afield.geometry.path.LineArrangementTest.Companion.tangle
import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [weave]: closed lines always alternate, the gap is as wide as asked, and the awkward cases are reported. */
class LineWeaveTest {
    @Test
    fun closedLinesAlwaysAlternate() {
        for (seed in 1..200) {
            val rnd = Random(seed)
            val drawing = (List(rnd.nextInt(1, 5)) { tangle(rnd, rnd.nextInt(3, 10), 100.0) } + circle(0.0, 0.0, 70.0)).arrangement()
            val weave = drawing.weave(1.0)
            assertTrue(weave.alternates, "seed $seed: ${weave.repeats}")
            assertEquals(drawing.crossings.size, weave.crossings.size)
            // each crossing cuts one line once
            val whole = weave.lines.count { l -> l.nodes.last() is FLine.Close }
            assertEquals(weave.crossings.size, weave.lines.size - whole, "seed $seed")
        }
    }

    @Test
    fun theGapIsMeasuredFromTheLineOnTop() {
        // a shallow crossing needs a longer cut than a square one to leave the same gap
        for (angle in listOf(PI / 2, PI / 4, PI / 8)) {
            val a = segment(-100.0, 0.0, 100.0, 0.0)
            val b = segment(-100 * cos(angle), -100 * sin(angle), 100 * cos(angle), 100 * sin(angle))
            val weave = listOf(a, b).arrangement().weave(8.0) { 0 }
            assertEquals(listOf(0, 1, 1), weave.sources)
            for (l in weave.lines.drop(1)) {
                val end = listOf(l.endPointOf(0), l.endPointOf(1)).minBy { it.length() }
                assertEquals(8f, kotlin.math.abs(end.y), 0.01f, "at $angle")
            }
        }
        // never more than half way to the next crossing, however wide the gap
        val rows = (0..5).map { segment(-10.0, it * 10.0, 60.0, it * 10.0) } + (0..5).map { segment(it * 10.0, -10.0, it * 10.0, 60.0) }
        val weave = rows.arrangement().weave(50.0)
        assertTrue(weave.alternates); assertTrue(weave.lines.all { it.length() > 0.9f })
    }

    @Test
    fun aLineOfManyShortSegmentsIsCutLikeAnyOther() {
        // the top line's segments are far shorter than the gap, so a cut has to look past the two that meet at the crossing
        for (angle in listOf(PI / 2, PI / 4, PI / 8)) for (width in listOf(0.0, 16.0)) {
            fun top(pieces: Int) = FLine().moveTo(-200.0, 0.0).also { l -> for (i in 1..pieces) l.lineTo(-200.0 + 400.0 * i / pieces, 0.0) }
            val b = segment(-200 * cos(angle), -200 * sin(angle), 200 * cos(angle), 200 * sin(angle))
            fun under(pieces: Int) = listOf(top(pieces), b).arrangement().weave(5.0, width) { 0 }.let { w -> w.lines.filterIndexed { i, _ -> w.sources[i] == 1 } }
            for ((coarse, fine) in under(2).zip(under(160))) {
                assertEquals(coarse.length(), fine.length(), 0.1f, "at $angle, width $width")
                val near = fine.nodes.mapNotNull { it.toOrNull }.minOf { kotlin.math.abs(it.y) }
                assertEquals(5f + width.toFloat() / 2, near, 0.05f, "at $angle, width $width")
            }
        }
    }

    @Test
    fun overAndUnderDoNotDependOnWhereALineStarts() {
        // the way the top line runs through each crossing, as an angle between 0 and a half turn
        fun tops(points: List<Vec2>): List<Pair<Vec2, Double>> {
            val line = hobbySplineFrom(points, closed = true)
            return line.arrangement().weave(1.0).crossings.map { x ->
                val way = line.cursor().apply { setT(x.top.at) }.location()!!.tangent
                x.point to (kotlin.math.atan2(way.y.toDouble(), way.x.toDouble()) + 2 * PI) % PI
            }
        }
        var compared = 0
        for (seed in 1..40) {
            val rnd = Random(seed)
            val points = List(9) { Vec2(rnd.nextDouble(-200.0, 200.0).toFloat(), rnd.nextDouble(-200.0, 200.0).toFloat()) }
            val drawn = tops(points)
            for (other in listOf(points.drop(4) + points.take(4), points.reversed())) for ((p, angle) in tops(other)) {
                val (q, was) = drawn.minBy { it.first.distance(p) }
                assertTrue(q.distance(p) < 0.05f, "seed $seed")
                val apart = kotlin.math.abs(was - angle).let { minOf(it, PI - it) }
                assertTrue(apart < 0.02, "seed $seed at $p: $was and $angle")
                compared++
            }
        }
        assertTrue(compared > 400, "$compared")
    }

    @Test
    fun whatCannotAlternateIsReported() {
        // a circle crossed once meets itself: over there, and over there again
        val poked = listOf(circle(0.0, 0.0, 50.0), segment(0.0, 0.0, 100.0, 0.0)).arrangement().weave(5.0)
        assertFalse(poked.alternates); assertEquals(1, poked.repeats.size); assertEquals(0, poked.repeats[0].line)
        // three lines through a point: one over, two cut
        val star = (0 until 3).map { val a = PI * it / 3; segment(-100 * cos(a), -100 * sin(a), 100 * cos(a), 100 * sin(a)) }.arrangement().weave(5.0)
        assertEquals(1, star.crossings.size); assertEquals(2, star.crossings[0].under.size); assertEquals(5, star.lines.size)
        // touching is not crossing
        val touching = listOf(circle(0.0, 0.0, 50.0), circle(100.0, 0.0, 50.0), segment(0.0, 50.0, 0.0, 100.0)).arrangement().weave(5.0)
        assertEquals(3, touching.lines.size); assertEquals(0, touching.crossings.size)
    }

    @Test
    fun anyDrawingCanBeWoven() {
        var repeats = 0; var crossings = 0
        for (seed in 1..200) {
            val drawing = randomDrawing(Random(seed)).arrangement()
            val weave = drawing.weave(1.0)
            repeats += weave.repeats.size; crossings += weave.crossings.size
            // nothing is drawn that was not there, and the pieces keep to their own line
            for ((l, s) in weave.lines.zip(weave.sources)) {
                val m = l.locationAtFraction(0.37f)!!.point
                assertTrue(drawing.lines[s].nearestLocation(m)!!.point.distance(Vec3(m)) < 0.05f, "seed $seed")
            }
            val other = drawing.weave(1.0, mirrored = true)
            assertEquals(weave.repeats.size, other.repeats.size, "seed $seed: the mirror image is as good")
        }
        println("random drawings with loose ends: $repeats repeats over $crossings crossings")
    }

    /** a band's end is as far from the top line at both corners as it is in the middle, whatever the angle. */
    @Test
    fun bandsEndAlongTheLineOnTop() {
        for (angle in listOf(PI / 2, PI / 3, PI / 5)) {
            val a = segment(-200.0, 0.0, 200.0, 0.0)
            val b = segment(-200 * cos(angle), -200 * sin(angle), 200 * cos(angle), 200 * sin(angle))
            val weave = listOf(a, b).arrangement().weave(gap = 4.0, width = 20.0) { 0 }
            assertEquals(3, weave.lines.size)
            assertEquals(400f * 20f, kotlin.math.abs(weave.lines[0].area2D()), 0.5f)
            for (l in weave.lines.drop(1)) {
                val near = l.nodes.mapNotNull { it.toOrNull }.map { kotlin.math.abs(it.y) }.sorted().take(2)
                for (y in near) assertEquals(14f, y, 0.02f, "at $angle")
            }
        }
        // a circle that nothing crosses becomes a ring
        val ring = circle(0.0, 0.0, 50.0).arrangement().weave(1.0, width = 10.0).lines.single()
        assertEquals((PI * (55 * 55 - 45 * 45)).toFloat(), kotlin.math.abs(ring.area2D()), 3f)
        // Together the bands cover about the line's length times their width. They overlap only where the line runs beside
        // itself closer than a band is wide (seed 5 does, 3% of it, and seed 2 1.2%), since there is no room there to stop short.
        for (seed in 1..12) {
            val knot = tangle(Random(seed), 9, 300.0)
            val drawing = knot.arrangement()
            val bands = drawing.weave(3.0, width = 6.0)
            val painted = bands.lines.sumOf { kotlin.math.abs(it.area2D()).toDouble() }
            val covered = kotlin.math.abs(bands.lines.arrangement().region { f -> f.winding.any { it != 0 } }.area2D())
            // every crossing takes a piece out of one line, longer the shallower they meet
            val whole = knot.length() * 6.0
            assertTrue(painted in whole * 0.6..whole * 1.001, "seed $seed: $painted of $whole, ${drawing.crossings.size} crossings")
            assertEquals(painted, covered.toDouble(), painted * (if (seed == 5) 0.04 else if (seed == 2) 0.014 else 0.01), "seed $seed")
        }
    }

    /**
     * Bands up to far wider than the drawing's own detail. Every one is drawn, and nearly all stay within half their width of
     * their line. The few that do not are at bends much tighter than the band, where its inner edge folds over.
     */
    @Test
    fun bandsStayInTheirLane() {
        val rnd = Random(5)
        var bands = 0; var strays = 0; var worst = 0.0
        repeat(60) { k ->
            val lines = if (k % 2 == 0) listOf(tangle(rnd, 9, 300.0)) else randomDrawing(rnd)
            val width = rnd.nextDouble(0.5, 40.0)
            val weave = lines.arrangement().weave(rnd.nextDouble(0.0, 8.0), width = width)
            for ((i, band) in weave.lines.withIndex()) {
                assertTrue(band.nodes.size > 3, "drawing $k band $i is empty")
                val own = lines[weave.sources[i]].exactOpenChains().flatMap { it.first }
                val far = band.exactOpenChains().flatMap { it.first }.maxOf { b ->
                    (0..8).maxOf { t ->
                        val x = b.x(t / 8.0); val y = b.y(t / 8.0)
                        own.minOf { o -> val u = FLineExact.nearestT(o, x, y); kotlin.math.hypot(o.x(u) - x, o.y(u) - y) }
                    }
                }
                bands++; worst = maxOf(worst, far / width)
                if (far > width / 2 * 1.02 + 0.01) strays++
            }
        }
        println("BANDS $strays of $bands stray from their lane, at worst %.2f widths from the line".format(worst))
        assertTrue(strays <= bands / 50, "$strays of $bands")
        assertTrue(worst < 1.2, "$worst")
    }

    /** What is wrong with the ends over a fixed set of drawings, by the kind of drawing. The first way of cutting got 402 wrong of 1089 crossings, not counting narrow gaps. */
    @Test
    fun bandsHaveCleanEnds() {
        // what is left: bends far tighter than the band, and tangles with lines nearly on top of each other
        val most = mapOf("angle" to 0, "lens" to 0, "tangent" to 0, "three" to 0, "close" to 0, "bend" to 4, "page" to 0, "glass" to 0, "tangle" to 45)
        val found = WeaveFaults.cases.groupBy { it.family }.mapValues { (_, cases) ->
            cases.map { c -> c.lines.arrangement().let { WeaveFaults.of(it, it.weave(c.gap, c.width), c.gap, c.width) } }.reduce { a, b -> a + b }
        }
        for ((family, faults) in found) println("WEAVE $family $faults")
        assertEquals(most.keys, found.keys)
        for ((family, faults) in found) {
            assertTrue(faults.bad <= most.getValue(family), "$family: $faults")
            assertEquals(0, faults.hidden, "$family: the line on top is always there")
        }
        // a gap closes only where lines are too close for one, and before it took 414 of them
        assertTrue(found.values.sumOf { it.narrow.size } <= 170)
    }

    /** Three bands that nearly meet in a point are each on top at one crossing, however small the triangle between them. */
    @Test
    fun threeBandsThatNearlyMeetAreAllThere() {
        for (side in 1..20) {
            val drawing = WeaveFaults.three(side.toDouble()).arrangement(); val weave = drawing.weave(3.0, width = 10.0)
            val faults = WeaveFaults.of(drawing, weave, 3.0, 10.0)
            assertEquals(3, faults.crossings); assertEquals(0, faults.hidden, "side $side: $faults"); assertEquals(0, faults.bad, "side $side: $faults")
        }
    }

    /** The leading of the glass in A Machine Ties a Knot is woven with no gap, so nothing may show through it, wherever the pin has wandered to. */
    @Test
    fun withNoGapNothingShowsThrough() {
        for (k in 0 until 24) {
            val drawing = WeaveFaults.glassRopes(k / 48.0).arrangement()
            val (bare, all) = WeaveFaults.bare(drawing, drawing.weave(0.0, width = 11.0), 11.0)
            assertEquals(0, bare, "$k of 48: $bare of $all places are bare")
        }
    }

    /** Two bands that cross twice share the space between, and do so steadily as the space grows. */
    @Test
    fun twoBandsShareTheSpaceBetweenTwoCrossings() {
        var before: List<Double>? = null
        for (k in 0..160) {
            val high = 2 + k / 9.0
            val drawing = WeaveFaults.lens(120.0, high).arrangement(); val weave = drawing.weave(3.0, width = 10.0)
            val faults = WeaveFaults.of(drawing, weave, 3.0, 10.0)
            assertEquals(2, faults.crossings)
            assertEquals(0, faults.bad, "$high high: $faults"); assertEquals(0, faults.narrow.size, "$high high: $faults")
            val areas = weave.lines.map { kotlin.math.abs(it.area2D()).toDouble() }
            before?.let { b -> for ((p, q) in b.zip(areas)) assertTrue(kotlin.math.abs(p - q) < 100, "$high high: a band went from $p to $q") }
            before = areas
        }
    }

    @Test
    fun styleIsKept() {
        val a = segment(-10.0, 0.0, 10.0, 0.0).also { it.properties["thickness"] = 3.0; it.properties["key"] = "a" }
        val weave = listOf(a, segment(0.0, -10.0, 0.0, 10.0)).arrangement().weave(1.0) { 1 }
        assertEquals(2, weave.sources.count { it == 0 })
        assertTrue(weave.lines.zip(weave.sources).filter { it.second == 0 }.all { it.first.properties["thickness"] == 3.0 && "key" !in it.first.properties })
    }
}
