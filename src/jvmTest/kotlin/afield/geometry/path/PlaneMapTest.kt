package afield.geometry.path

import afield.app.protocol.Rect
import afield.geometry.marbling.Comb
import afield.geometry.marbling.Drop
import afield.geometry.marbling.Swirl
import afield.geometry.spatial.LpFanMap
import afield.geometry.spatial.LpPolygon
import afield.geometry.spatial.fanMap
import afield.graphics.render.circle
import afield.graphics.render.color
import afield.math.linalg.Complexd
import afield.math.linalg.Vec2
import afield.math.linalg.vec
import afield.media.image.Affine2D
import afield.media.image.Border
import afield.media.image.Homography
import afield.media.image.Img
import afield.media.image.findHomography
import afield.media.image.sampleBilinear
import afield.media.image.sampleNearest
import afield.media.image.through
import afield.media.image.warpPerspective
import afield.ui.notation.StrokeVerbs
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [FLine.through] and the maps it takes, each against the method it replaced or a map that is wrong on purpose. */
class PlaneMapTest {
    private val table = findHomography(
        listOf(vec(0, 0), vec(200, 0), vec(200, 200), vec(0, 200)), listOf(vec(60, 40), vec(150, 40), vec(210, 190), vec(0, 190)),
    )

    /** w = x - 100: a horizon standing up at x = 100. */
    private val horizon = Homography(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 1.0, 0.0, -100.0))
    private val fan = LpPolygon(listOf(vec(-2.0, -1.0), vec(1.5, -1.5), vec(3.0, 1.0), vec(0.5, 2.5), vec(-2.5, 1.5))).fanMap()
    private val ripple = { p: Vec2 -> vec(p.x + 12 * sin(p.y / 9.0), p.y + 7 * sin(p.x / 14.0)) }

    private fun line(vararg p: Vec2) = polylineFrom(p.toList())

    private fun flat(line: FLine, samples: Int = 24): List<List<Vec2>> {
        val out = ArrayList<ArrayList<Vec2>>()
        line.uniform_linearize(samples) { p, instr ->
            if (instr < 0) out += arrayListOf<Vec2>()
            out.last() += vec(p.x, p.y)
        }
        return out
    }

    private fun distance(x: Double, y: Double, a: Vec2, b: Vec2): Double {
        val dx = (b.x - a.x).toDouble()
        val dy = (b.y - a.y).toDouble()
        val l2 = dx * dx + dy * dy
        val t = if (l2 == 0.0) 0.0 else (((x - a.x) * dx + (y - a.y) * dy) / l2).coerceIn(0.0, 1.0)
        return hypot(a.x + dx * t - x, a.y + dy * t - y)
    }

    /** The farthest any true image point of [source] is from [drawn], over [samples] points of each segment. */
    private fun worst(source: FLine, map: PlaneMap, drawn: FLine, samples: Int = 400): Double {
        val runs = flat(drawn, max(24, 4000 / drawn.nodes.size)) // finely enough that the chords here are not the error
        var worst = 0.0
        for (path in flat(source, samples)) for (i in 1 until path.size) {
            // straight segments were flattened to their ends alone, so look along them here
            for (k in 0 until if (source.nodes.any { it is FLine.CubicTo }) 1 else samples) {
                val t = k / samples.toDouble()
                val p = MapPoint(path[i - 1].x + (path[i].x.toDouble() - path[i - 1].x) * t, path[i - 1].y + (path[i].y.toDouble() - path[i - 1].y) * t)
                map.push(p)
                worst = max(worst, runs.minOf { r -> (1 until r.size).minOf { distance(p.x, p.y, r[it - 1], r[it]) } })
            }
        }
        return worst
    }

    /** What `LpFanMap.warp` used to do: a fixed number of chords for every segment. */
    private fun chords(map: LpFanMap, line: FLine, steps: Int = 16): FLine {
        val out = FLine()
        line.uniform_linearize(steps) { p, instr -> if (instr < 0) out.moveTo(p) else out.lineTo(p) }
        val dense = FLine()
        for (i in out.nodes.indices) {
            val b = out.nodes[i].to
            if (out.nodes[i] is FLine.MoveTo) dense.moveTo(map(vec(b.x, b.y))) else {
                val a = out.nodes[i - 1].to
                val n = if (line.nodes.any { it is FLine.CubicTo }) 1 else steps
                for (k in 1..n) dense.lineTo(map(vec(a.x + (b.x - a.x) * k / n, a.y + (b.y - a.y) * k / n)))
            }
        }
        return dense
    }

    @Test
    fun theImageFollowsTheTrueCurveWhereOldMethodsStrayed() {
        val long = line(vec(0, 20), vec(200, 130))
        val circle = FLine().circle(100, 100, 60)
        val spiral = line(vec(0.3, ln(100.0)), vec(0.3 + PI, ln(1e-3)))
        val ring = line(vec(0.0, ln(1e-2)), vec(2 * PI, ln(1e-2)))
        val waves = polylineFrom((0..240).map { vec(2 * PI * it / 240, ln(0.1) + 0.35 * sin(10 * PI * it / 240)) })
        fun moved(l: FLine, m: PlaneMap) = l.transform { p -> m(vec(p.x, p.y)).let { vec(it.x, it.y, p.z) } }
        class Case(val name: String, val source: FLine, val map: PlaneMap, val old: FLine, val size: Double, val strays: Boolean = true)
        val bend = planeMap(map = ripple)
        val cases = listOf(
            Case("transform, long line, ripple", long, bend, moved(long, bend), 200.0),
            Case("transform, circle, ripple", circle, bend, moved(circle, bend), 120.0),
            Case("transform, circle, homography", circle, table, moved(circle, table), 120.0),
            Case("transform, long line, z squared", line(vec(-1, 0.3), vec(1, 0.5)), complexMap { it * it }, moved(line(vec(-1, 0.3), vec(1, 0.5)), complexMap { it * it }), 1.0),
            Case("LpFanMap.warp, spiral", spiral, fan, chords(fan, spiral), 5.0),
            Case("LpFanMap.warp, ring", ring, fan, chords(fan, ring), 5.0),
            Case("LpFanMap.warp, 240-point wave", waves, fan, chords(fan, waves), 5.0, strays = false),
        )
        for (c in cases) {
            val drawn = c.source.through(c.map)
            val before = worst(c.source, c.map, c.old, if (c.source === waves) 20 else 400) / c.size
            val after = worst(c.source, c.map, drawn, if (c.source === waves) 20 else 400) / c.size
            println("PLANEMAP | %s | %.1e | %d | %.1e | %d |".format(c.name, before, c.old.nodes.size, after, drawn.nodes.size))
            assertTrue(after < 1.0 / 1500, "${c.name}: $after of its size away from the true curve")
            // the same measurement sees the old method miss, so it can see a miss
            if (c.strays) assertTrue(before > 1.0 / 1500, "${c.name}: the old method was already within $before")
        }
    }

    @Test
    fun everyMapPushesItsOwnDerivativeAndRunsBackwards() {
        val square = complexMap(inverse = { it.sqrt() }) { it * it }
        val sheared = planeMap(inverse = { p -> vec(p.x - 0.5 * p.y, p.y) }) { p -> vec(p.x + 0.5 * p.y, p.y) }
        val unit = Affine2D.scale(0.01) // the sheet's 0..200 down to the square's 0..2
        val maps = mapOf(
            "affine" to Affine2D(1.2, 0.3, -0.4, 0.9, 12.0, -7.0),
            "homography" to table,
            "complex" to (unit then square),
            "function" to sheared,
            "drop then table" to (Drop(vec(-20, 90), 30.0) then table),
            "all kinds" to (Swirl(vec(90, 90), 1.5, 50.0) then sheared then table then unit then square),
            "reversed" to (Swirl(vec(90, 90), 1.5, 50.0) then table).reversed().let { back -> table then back },
        )
        val random = Random(4)
        for ((name, map) in maps) repeat(300) {
            val x = 5 + random.nextDouble() * 190
            val y = 5 + random.nextDouble() * 190
            val a = random.nextDouble() * 2 * PI
            val h = 1e-4
            val t = MapPoint(x, y, cos(a), sin(a)).also { map.push(it) }
            val p = MapPoint(x + h * cos(a), y + h * sin(a)).also { map.push(it) }
            val q = MapPoint(x - h * cos(a), y - h * sin(a)).also { map.push(it) }
            val speed = hypot(p.x - q.x, p.y - q.y) / (2 * h)
            // functions of Vec2 answer in floats, too coarse for so small a step
            if (name != "function" && name != "all kinds") assertTrue(hypot((p.x - q.x) / (2 * h) - t.dx, (p.y - q.y) / (2 * h) - t.dy) < 2e-3 * speed, "$name at ($x, $y)")
            assertTrue(map.pull(t), "$name lost ($x, $y)")
            assertTrue(hypot(t.x - x, t.y - y) < 0.02, "$name: ($x, $y) came back as (${t.x}, ${t.y})")
        }
        // a map with the wrong inverse does not come back
        val wrong = planeMap(inverse = { it }) { p -> vec(p.x + 0.5 * p.y, p.y) }
        assertTrue(assertNotNull(wrong.inverse(wrong(vec(10, 80)))).distance(vec(10, 80)) > 30)
        assertFailsWith<UnsupportedOperationException> { planeMap { it }.inverse(vec(0, 0)) }
    }

    @Test
    fun aRippleTooFineToMeetByChanceIsStillFound() {
        // the ends, the middle and the quarters of this line all land on zeros of the ripple
        val source = line(vec(0, 0), vec(160, 0))
        val map = planeMap { p -> vec(p.x, p.y + 5 * sin(2 * PI * p.x / 10)) }
        val drawn = source.through(map)
        assertTrue(worst(source, map, drawn) < 0.1, "${drawn.nodes.size} nodes")
        // told that the map gives hints, which it does not, the same code sees a straight line
        val silent = object : PlaneMap by map {
            override val bending get() = Bending.HINTED
        }
        assertEquals(2, source.through(silent).nodes.size)
    }

    @Test
    fun aLineIsCutAtTheHorizonAndRunsFarTowardsIt() {
        val out = line(vec(0, 10), vec(180, 60)).through(horizon)
        assertEquals(listOf("MoveTo", "LineTo", "MoveTo", "LineTo"), out.nodes.map { it::class.simpleName })
        assertEquals(horizon(vec(0, 10)), out.nodes.first().to.let { vec(it.x, it.y) })
        assertEquals(horizon(vec(180, 60)), out.nodes.last().to.let { vec(it.x, it.y) })
        val (near, far) = out.nodes[1].to to out.nodes[2].to
        assertTrue(near.x < -100 && far.x > 100, "the two cut ends run off opposite ways: $near, $far")
        assertTrue(out.nodes.all { it.to.x.isFinite() && it.to.y.isFinite() })
        // moving the points alone draws one line straight across the gap
        assertEquals(2, line(vec(0, 10), vec(180, 60)).transform { p -> horizon.apply(vec(p.x, p.y)).let { vec(it.x, it.y, 0) } }.nodes.size)
        // a line that stays on one side is one straight line, and so is one that ends exactly on the horizon
        assertEquals(2, line(vec(0, 10), vec(90, 60)).through(horizon).nodes.size)
        val touching = line(vec(0, 10), vec(100, 60)).through(horizon)
        assertEquals(2, touching.nodes.size)
        assertTrue(touching.nodes.all { it.to.x.isFinite() })
    }

    @Test
    fun closedShapesStayClosedOrAreJoinedAcrossTheirStart() {
        val square = FLine().moveTo(10, 10).lineTo(90, 10).lineTo(90, 90).lineTo(10, 90).close()
        val on = square.through(table)
        assertEquals(square.nodes.map { it::class }, on.nodes.map { it::class }, "a square on a table is still four corners")
        for (i in 0..3) assertEquals(table(vec(square.nodes[i].to.x, square.nodes[i].to.y)), on.nodes[i].to.let { vec(it.x, it.y) })
        // across the horizon: one open piece on each side, not three
        val wide = FLine().moveTo(10, 10).lineTo(190, 10).lineTo(190, 90).lineTo(10, 90).close().through(horizon)
        assertEquals(2, wide.pieces().size)
        assertTrue(wide.nodes.none { it is FLine.Close })
        for (p in wide.pieces()) assertEquals(1, p.nodes.map { horizon.inverse(vec(it.to.x, it.to.y))!!.x > 100 }.distinct().size, "a piece crosses the horizon")
        // a hole stays its own subpath
        val holed = FLine().moveTo(10, 10).lineTo(90, 10).lineTo(90, 90).lineTo(10, 90).close().moveTo(30, 30).lineTo(60, 30).lineTo(60, 60).close()
        assertEquals(2, holed.through(map = ripple).nodes.count { it is FLine.Close })
    }

    @Test
    fun linesAreBrokenAtPolesAndCuts() {
        val inversion = complexMap { Complexd(1.0, 0.0) / it }
        val through = line(vec(-1, 0), vec(1.3, 0)).through(inversion)
        assertEquals(2, through.pieces().size, "the pole is on this line")
        val beside = line(vec(-1, 0.1), vec(1.3, 0.1))
        assertEquals(1, beside.through(inversion).pieces().size)
        assertTrue(worst(beside, inversion, beside.through(inversion)) < 0.02)

        val log = complexMap { it.ln() }
        val crossing = line(vec(-1, -1), vec(-1, 1.5))
        val cut = crossing.through(log)
        assertEquals(2, cut.pieces().size, "the logarithm jumps by 2πi here")
        assertTrue(cut.nodes.size < 24, "${cut.nodes.size} nodes: halving towards the cut must not leave a trail")
        assertTrue(worst(crossing, log, cut) < 0.003)
        assertEquals(1, line(vec(1, -1), vec(1, 1.5)).through(log).pieces().size, "no cut on this side")
    }

    @Test
    fun attributesHeightsAndLonePointsComeThrough() {
        val red = vec(1.0, 0.0, 0.0, 1.0)
        val blue = vec(0.0, 0.0, 1.0, 1.0)
        val source = FLine().moveTo(10, 10, 0).lineTo(90, 10, 40)
        source.here.color = red
        source.lineTo(90, 90, 80)
        source.here.color = blue
        source.color = vec(0.2, 0.3, 0.4, 1.0)
        val out = source.through(map = ripple)
        assertEquals(source.color, out.color)
        assertTrue(out.nodes.size > 6)
        val split = out.nodes.indexOfFirst { it.properties["color"] == blue }
        assertTrue(out.nodes.subList(1, split).all { it.properties["color"] == red } && out.nodes.drop(split).all { it.properties["color"] == blue })
        assertEquals(40f, out.nodes[split - 1].to.z)
        val heights = out.nodes.map { it.to.z }
        assertEquals(heights.sorted(), heights)
        assertTrue(heights.distinct().size == heights.size, "heights climb along the new points")

        val cloud = FLine().moveTo(10, 10).moveTo(50, 60).moveTo(100, 50) // the last is on the horizon
        assertEquals(2, cloud.through(horizon).nodes.size)
        assertEquals(3, cloud.through(map = ripple).nodes.size)
        assertEquals(0, FLine().through(table).nodes.size)
    }

    @Test
    fun anAffineMapMovesTheStoredPointsAndAddsNone() {
        val circle = FLine().circle(100, 100, 60)
        val map = Affine2D(1.2, 0.3, -0.4, 0.9, 12.0, -7.0)
        val out = circle.through(map)
        assertEquals(circle.nodes.map { it::class }, out.nodes.map { it::class })
        assertTrue(worst(circle, map, out) < 0.02)
        assertEquals(Bending.PROJECTIVE, (map then table).bending)
        assertEquals(Bending.HINTED, (table then Comb(vec(0, 9), 20.0)).bending)
    }

    @Test
    fun aDrawingSharesOneTolerance() {
        val big = line(vec(0, 0), vec(200, 130))
        val small = line(vec(50, 50), vec(90, 80))
        val together = listOf(big, small).through(map = ripple)
        assertTrue(together[1].nodes.size < small.through(map = ripple).nodes.size, "a small part needs no more care than the page it is on")
        assertEquals(small.through(map = ripple).nodes.size, StrokeVerbs().warp(small, ripple).nodes.size, "a stroke's warp is the same thing")
        // a window asks for more care inside it
        val close = big.through(within = Rect(90.0, 60.0, 2.0, 2.0), map = ripple)
        assertTrue(close.nodes.size > together[0].nodes.size)
    }

    @Test
    fun warpPerspectiveIsBitForBitWhatItWas() {
        val photo = Img.generateRGB(61, 47) { x, y -> Triple(x / 61f, y / 47f, ((x * 7 + y * 13) % 11) / 11f) }
        val h = findHomography(listOf(vec(0, 0), vec(60, 0), vec(60, 46), vec(0, 46)), listOf(vec(12, 5), vec(50, 9), vec(58, 40), vec(3, 44)))
        for (bilinear in listOf(true, false)) for (border in Border.entries) {
            val inv = h.inverse()
            val old = FloatArray(70 * 50 * 3)
            var i = 0
            for (y in 0 until 50) for (x in 0 until 70) {
                val (sx, sy) = inv.apply(x.toDouble(), y.toDouble())
                for (c in 0..2) old[i++] = if (bilinear) photo.sampleBilinear(sx, sy, c, border) else photo.sampleNearest(sx, sy, c, border)
            }
            assertContentEquals(old, photo.warpPerspective(h, 70, 50, bilinear, border).data, "$bilinear $border")
        }
        // `through` measures the plane the same way, so it agrees to rounding; half a pixel aside it does not
        val old = photo.warpPerspective(h)
        assertTrue(photo.through(h, samples = 1).let { t -> t.data.indices.maxOf { abs(t.data[it] - old.data[it]) } } < 1e-3)
        val aside = photo.through(h, lies = Rect(0.0, 0.0, 61.0, 47.0), samples = 1)
        assertTrue(aside.data.indices.maxOf { abs(aside.data[it] - old.data[it]) } > 0.05)
    }

    @Test
    fun picturesAndLinesLandInTheSamePlace() {
        // a white disc on black, and its outline, through the same map
        val disc = FLine().circle(50, 60, 22)
        val photo = Img.generate(120, 120) { x, y -> if (hypot(x - 50.0, y - 60.0) < 22) 1f else 0f }
        val map = Swirl(vec(70, 60), 1.2, 40.0) then Affine2D.rotationAbout(0.3, 60.0, 60.0)
        val picture = photo.through(map, samples = 3)
        val edge = disc.through(map)
        fun mismatch(ring: List<Vec2>): Int {
            var n = 0
            for (y in 2 until 118 step 3) for (x in 2 until 118 step 3) {
                val near = (1 until ring.size).minOf { distance(x.toDouble(), y.toDouble(), ring[it - 1], ring[it]) }
                var inside = false
                for (i in ring.indices) {
                    val a = ring[i]
                    val b = ring[(i + 1) % ring.size]
                    if ((a.y > y) != (b.y > y) && x < a.x + (y - a.y) / (b.y - a.y) * (b.x - a.x)) inside = !inside
                }
                if (near > 1.5 && inside != (picture.at(x, y, 0) > 0.5f)) n++
            }
            return n
        }
        assertEquals(0, mismatch(flat(edge)[0]))
        assertTrue(mismatch(flat(disc)[0]) > 20, "the disc has moved")
        assertNull(Drop(vec(50, 50), 10.0).inverse(vec(52, 50)))
        val dropped = Img.generate(100, 100) { _, _ -> 1f }.through(Drop(vec(50, 50), 10.0), samples = 1)
        assertEquals(0f, dropped.at(50, 50, 0), "nothing lands inside a drop")
        assertEquals(1f, dropped.at(70, 50, 0))
    }

    @Test
    fun theFanMapRunsBackwardsInClosedForm() {
        val random = Random(7)
        repeat(300) {
            val p = MapPoint(random.nextDouble() * 2 * PI, ln(50.0) - random.nextDouble() * 9)
            val (theta, logMu) = p.x to p.y
            fan.push(p)
            assertTrue(fan.pull(p))
            assertEquals(theta, p.x, 1e-3)
            assertEquals(logMu, p.y, 1e-3)
        }
        assertNull(fan.inverse(vec(9, 9)), "outside the polygon")
    }

    @Test
    fun `a line carried with its ink keeps its area`() {
        fun area(line: FLine): Double {
            // each subpath's own signed area: an inner loop runs the other way round and takes its own off
            var sum = 0.0
            var sx = 0.0
            var sy = 0.0
            var px = 0.0
            var py = 0.0
            line.uniform_linearize(64) { p, instr ->
                val x = p.x.toDouble()
                val y = p.y.toDouble()
                if (instr < 0) {
                    sum += px * sy - sx * py
                    sx = x
                    sy = y
                } else sum += px * y - x * py
                px = x
                py = y
            }
            sum += px * sy - sx * py
            return abs(sum) / 2
        }
        val swell = planeMap { p -> vec(p.x + 20 * sin(p.x / 15), p.y + 12 * sin(p.x / 25)) }
        val long = FLine().moveTo(0, 0).lineTo(200, 0)
        assertEquals(200 * 2.0, area(long.inkThrough(Affine2D.rotation(0.4), 2.0)), 0.5)
        assertEquals(200 * 2.0, area(long.inkThrough(Affine2D(3.0, 0.0, 0.0, 0.5, 0.0, 0.0), 2.0)), 0.5)
        assertEquals(200 * 2.0, area(long.inkThrough(swell, 2.0)), 4.0)
        // a closed line is two loops, and one that meets a break is open pieces
        val ring = FLine().circle(100, 100, 50)
        val inked = ring.inkThrough(Affine2D(2.0, 0.0, 0.0, 2.0, 0.0, 0.0), 3.0)
        assertEquals(2, inked.nodes.count { it is FLine.MoveTo })
        assertEquals(2 * PI * 50 * 3.0, area(inked), 3.0)
        val cut = FLine().circle(0, 0, 50).inkThrough(complexMap { z -> z.ln() }, 1.0)
        assertTrue(cut.nodes.all { val q = it.toOrNull; q == null || (q.x.isFinite() && q.y.isFinite()) })
    }
}
