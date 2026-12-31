package afield.simulation.flow

import afield.app.protocol.Rect
import afield.document.graph.Box
import afield.geometry.marbling.marbling
import afield.geometry.path.FLine
import afield.geometry.path.MapPoint
import afield.geometry.topology.vectorfield.FlowCriticalType
import afield.geometry.topology.vectorfield.VectorFieldTopology
import afield.graphics.render.circle
import afield.graphics.render.rect
import afield.math.linalg.Vec2
import afield.math.linalg.vec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CurrentTest {
    private fun tangle(seed: Int, count: Int = 40) = Random(seed).let { r ->
        Current(
            List(count) { Eddy(r.nextDouble() * 400, r.nextDouble() * 300, 20 + r.nextDouble() * 120, r.nextDouble() * 200 - 100) },
            vec(r.nextDouble() * 10, r.nextDouble() * 10),
        )
    }

    /** The definition, straight from the paper's kernel, asking every eddy. */
    private fun slowStream(c: Current, x: Double, y: Double) = c.drift.x * y - c.drift.y * x + c.eddies.sumOf { e ->
        val r = hypot(x - e.x, y - e.y) / e.radius
        val phi = if (r >= 1) 0.0 else Math.pow(1 - r, 6.0) * (35 * r * r + 18 * r + 3)
        e.strength * e.radius * e.radius * phi
    }

    private fun sampled(c: Current, x: Double, y: Double) = CurrentSample().also { c.sample(x, y, it) }

    private fun area(points: List<Vec2>): Double {
        var a = 0.0
        for (i in points.indices) {
            val p = points[i]
            val q = points[(i + 1) % points.size]
            a += p.x.toDouble() * q.y - q.x.toDouble() * p.y
        }
        return abs(a / 2)
    }

    private fun flat(line: FLine, samples: Int = 24): List<Vec2> = ArrayList<Vec2>().also { out -> line.uniform_linearize(samples) { p, _ -> out += vec(p.x, p.y) } }

    @Test
    fun `velocity is the turned gradient of the stream function`() {
        val step = 1e-4
        repeat(5) { seed ->
            val c = tangle(seed)
            val random = Random(seed + 100)
            repeat(400) {
                val x = random.nextDouble() * 500 - 50
                val y = random.nextDouble() * 400 - 50
                val s = sampled(c, x, y)
                assertEquals(slowStream(c, x, y), s.stream, 1e-7)
                assertEquals((slowStream(c, x, y + step) - slowStream(c, x, y - step)) / (2 * step), s.u, 1e-4, "u at ($x, $y)")
                assertEquals(-(slowStream(c, x + step, y) - slowStream(c, x - step, y)) / (2 * step), s.v, 1e-4, "v at ($x, $y)")
            }
        }
    }

    @Test
    fun `gradient and vorticity are those of the velocity, and divergence is nothing`() {
        val step = 1e-4
        var worst = 0.0
        repeat(5) { seed ->
            val c = tangle(seed)
            val random = Random(seed + 200)
            repeat(400) {
                val x = random.nextDouble() * 400
                val y = random.nextDouble() * 300
                val right = sampled(c, x + step, y)
                val left = sampled(c, x - step, y)
                val below = sampled(c, x, y + step)
                val above = sampled(c, x, y - step)
                val ux = (right.u - left.u) / (2 * step)
                val uy = (below.u - above.u) / (2 * step)
                val vx = (right.v - left.v) / (2 * step)
                val vy = (below.v - above.v) / (2 * step)
                val s = sampled(c, x, y)
                assertEquals(ux, s.ux, 1e-5)
                assertEquals(uy, s.uy, 1e-5)
                assertEquals(vx, s.vx, 1e-5)
                worst = max(worst, abs(ux + vy))
                val g = c.gradient(vec(x, y))
                assertEquals(0.0, g[0] + g[3])
                // the vorticity of the kernel in closed form, as a second derivation: 56 s (1-r)^4 (2 + 8r - 40r^2)
                val p = vec(x, y)
                val closed = c.eddies.sumOf { e ->
                    val r = hypot(p.x - e.x, p.y - e.y) / e.radius
                    if (r >= 1) 0.0 else 56 * e.strength * Math.pow(1 - r, 4.0) * (2 + 8 * r - 40 * r * r)
                }
                assertEquals(closed, c.vorticity(p), 1e-9)
            }
        }
        println("current: largest divergence by central differences $worst")
        assertTrue(worst < 1e-6, "$worst")
    }

    @Test
    fun `an eddy goes as fast as it says, the way it says`() {
        val e = Eddy(100, 100, radius = 80, speed = 30)
        val c = Current([e])
        val speeds = (0..800).map { c.velocity(vec(100 + it / 10.0, 100)) }
        assertEquals(30.0, speeds.maxOf { it.length().toDouble() }, 1e-3)
        assertEquals(Eddy.FASTEST * 80, speeds.indexOfFirst { it.length() >= speeds.maxOf { v -> v.length() } } / 10.0, 0.6)
        // from x towards y: on the right of the centre it moves towards positive y
        assertTrue(c.velocity(vec(119, 100)).y > 29)
        assertTrue(c.vorticity(vec(100, 100)) > 0)
        assertEquals(vec(0, 0), c.velocity(vec(100, 100)))
        assertEquals(vec(0, 0), c.velocity(vec(181, 100)))
    }

    @Test
    fun `currents add, scale and turn round`() {
        val a = tangle(1)
        val b = tangle(2)
        val p = vec(210, 130)
        fun near(x: Vec2, y: Vec2) = assertTrue(x.distance(y) < 1e-3, "$x $y")
        near(vec(a.velocity(p).x + b.velocity(p).x, a.velocity(p).y + b.velocity(p).y), (a + b).velocity(p))
        near(vec(a.velocity(p).x * 3, a.velocity(p).y * 3), (a * 3).velocity(p))
        near(vec(-a.velocity(p).x, -a.velocity(p).y), (-a).velocity(p))
        assertEquals(41, (a + Eddy(vec(1, 2), 3, 4)).eddies.size)
        assertEquals(vec(7, 8), Eddy(1, 2, 3, 4).at(vec(7, 8)).center)
        assertEquals(vec(3, 4), Current([], vec(3, 4)).velocity(p))
        assertFailsWith<IllegalArgumentException> { Eddy(0, 0, 0, 1) }
    }

    @Test
    fun `carrying keeps area, comes back, and pushes true tangents`() {
        val random = Random(4)
        var area = 0.0
        var back = 0.0
        repeat(3) { seed ->
            val c = tangle(seed, 20)
            val map = c.carry(3.0)
            repeat(200) {
                val x = random.nextDouble() * 400
                val y = random.nextDouble() * 300
                val a = MapPoint(x, y, 1.0, 0.0).also { map.push(it) }
                val b = MapPoint(x, y, 0.0, 1.0).also { map.push(it) }
                area = max(area, abs(a.dx * b.dy - a.dy * b.dx - 1))
                val step = 1e-5
                val p = MapPoint(x + step, y).also { map.push(it) }
                val q = MapPoint(x - step, y).also { map.push(it) }
                assertEquals((p.x - q.x) / (2 * step), a.dx, 1e-3 * (1 + abs(a.dx) + abs(a.dy)))
                assertEquals((p.y - q.y) / (2 * step), a.dy, 1e-3 * (1 + abs(a.dx) + abs(a.dy)))
                val home = MapPoint(a.x, a.y).also { assertTrue(map.pull(it)) }
                back = max(back, hypot(home.x - x, home.y - y))
            }
        }
        println("current: carry(3 s) changes a small area by at most $area, and comes back to within $back")
        assertTrue(area < 2e-3, "$area")
        assertTrue(back < 0.05, "$back")
    }

    @Test
    fun `a closed curve keeps its area over many steps`() {
        val pool = Current([Eddy(200, 150, 120, 80), Eddy(300, 180, 90, -60), Eddy(240, 220, 100, 50)])
        val ring = FLine().circle(230, 160, 40)
        val before = area(flat(ring, 400))
        // forty hand-overs of a tenth of a second, each a fresh map on the whole journey so far
        val after = (1..40 step 13).map { k -> area(flat(pool.carry(k * 0.1)(ring))) }
        println("current: ring area $before, then ${after.map { it / before - 1 }}")
        after.forEach { assertEquals(before, it, before * 2e-3) }
        // and what a marbling bath does with it as one of its steps
        val bath = marbling(400, 300) { drop(230, 160, 40, vec(1, 0, 0, 1)) }
        bath.add(pool.carry(2.0))
        assertEquals(PI * 1600, area(flat(bath.lines(tolerance = 0.01)[1])), PI * 1600 * 2e-3)
    }

    private val bend = FLine().moveTo(80, 300).cubicTo(250, 40, 420, 60, 460, 240).cubicTo(490, 380, 640, 400, 760, 220)

    @Test
    fun `a drawn current runs along its line at the speed asked`() {
        val c = currentAlong(bend, speed = 100, width = 40)
        val course = bend.courses().single()
        val at = DoubleArray(4)
        val along = ArrayList<Double>()
        val across = ArrayList<Double>()
        val half = ArrayList<Double>()
        var backwards = 0.0
        for (s in course.stops(4.0)) {
            course.at(s, at)
            val now = sampled(c, at[0], at[1])
            along += now.u * at[2] + now.v * at[3]
            across += abs(now.v * at[2] - now.u * at[3])
            for (side in [-1, 1]) {
                val beside = sampled(c, at[0] - at[3] * 20 * side, at[1] + at[2] * 20 * side)
                half += beside.u * at[2] + beside.v * at[3]
                for (aside in 2..12) if (s in 100.0..(course.length - 100)) sampled(c, at[0] - at[3] * 20 * side * aside, at[1] + at[2] * 20 * side * aside).let {
                    backwards = minOf(backwards, it.u * at[2] + it.v * at[3])
                }
            }
        }
        println("current: asked 100 along, got ${along.min()} to ${along.max()}; most across ${across.max()}; at half a width ${half.average()}; back at most ${-backwards}; ${c.eddies.size} eddies")
        assertTrue(along.min() > 94 && along.max() < 106, "${along.min()} ${along.max()}")
        assertTrue(across.max() < 5, "${across.max()}")
        assertEquals(50.0, half.average(), 8.0)
        assertTrue(backwards > -30, "$backwards")
        // half as fast at the start, by pressure
        val pressed = currentAlong(bend, 100, 40) { 0.5 + 0.5 * it }
        assertEquals(50.0, pressed.velocity(vec(80, 300)).length().toDouble(), 8.0)
        assertTrue(currentAlong(FLine(), 1, 1).eddies.isEmpty())
    }

    @Test
    fun `a tight reach, a loop and a line in two pieces`() {
        assertTrue(currentAlong(bend, 100, 40, reach = 2).eddies.size < currentAlong(bend, 100, 40).eddies.size)
        val loop = currentAlong(FLine().circle(300, 300, 150), speed = 60, width = 40)
        for (k in 0 until 12) {
            val a = 2 * PI * k / 12
            assertEquals(60.0, loop.velocity(vec(300 + 150 * cos(a), 300 + 150 * sin(a))).length().toDouble(), 4.0, "at $k")
        }
        val two = currentAlong(FLine().moveTo(0, 0).lineTo(300, 0).moveTo(0, 900).lineTo(300, 900), 50, 30)
        assertTrue(two.velocity(vec(150, 0)).x > 45 && two.velocity(vec(150, 900)).x > 45)
    }

    @Test
    fun `a wall lets next to nothing through`() {
        val pond = FLine().moveTo(100, 200).cubicTo(100, 20, 380, 40, 420, 120).cubicTo(520, 60, 640, 180, 560, 300).cubicTo(420, 420, 100, 380, 100, 200).also { it.close() }
        val free = currentAlong(FLine().moveTo(160, 220).cubicTo(260, 60, 400, 330, 560, 200), speed = 100, width = 40) + Eddy(500, 250, 160, 60)
        val kept = free.walledBy(pond)
        println("current: fastest across the wall ${free.crossing(pond)} before, ${kept.crossing(pond)} after")
        assertTrue(free.crossing(pond) > 20)
        assertTrue(kept.crossing(pond) < 1.5, "${kept.crossing(pond)}")
        // nothing dropped inside gets out
        val outline = afield.geometry.marbling.Inside(pond)
        val map = kept.carry(20.0)
        val random = Random(9)
        var inside = 0
        var lost = 0
        while (inside < 300) {
            val p = MapPoint(100 + random.nextDouble() * 480, 40 + random.nextDouble() * 360)
            if (!outline.contains(p.x, p.y)) continue
            inside++
            map.push(p)
            if (!outline.contains(p.x, p.y)) lost++
        }
        println("current: $lost of $inside crossed the wall in 20 s")
        assertTrue(lost <= 3, "$lost")
        // and a steady drift goes round an island
        val island = FLine().rect(200, 150, 90, 70)
        val round = Current([], vec(40, 0)).walledBy(island)
        println("current: a drift of 40 crosses the island at ${round.crossing(island)}")
        assertTrue(round.crossing(island) < 4)
        assertEquals(40.0, round.velocity(vec(900, 150)).x.toDouble(), 1e-3)
    }

    @Test
    fun `eddies are recovered from the flow they make`() {
        val truth = tangle(7, 12).let { Current(it.eddies) }
        val targets = (0 until 40 * 30).flatMap { k ->
            val p = vec((k % 40) * 10, (k / 40) * 10)
            flowTargets(p, truth.velocity(p))
        }
        val found = fitCurrent(truth.eddies.map { it.copy(speed = 0.0) }, targets, ridge = 1e-9)
        truth.eddies.zip(found.eddies).forEach { (a, b) -> assertEquals(a.speed, b.speed, 0.05) }
        assertTrue(fitCurrent([], targets).eddies.isEmpty())
        assertTrue(fitCurrent([Eddy(5000, 0, 10, 1)], targets).eddies.isEmpty())
    }

    private fun gridOf(wide: Int, high: Int) = (0 until high).flatMap { y -> (0 until wide).map { x -> Eddy(x * 12, y * 12, 38, 0) } }

    private fun contoursOver(wide: Int, high: Int) = (0 until high * 3).flatMap { y ->
        (0 until wide * 3).flatMap { x -> flowTargets(vec(x * 4, y * 4), vec(30 * sin(y * 0.21), 30 * cos(x * 0.17))) }
    }

    @Test
    fun `a fit does not depend on the order of its eddies`() {
        // row by row the matrix is a narrow band, and shuffled it is nearly full
        val places = gridOf(24, 20)
        val inRows = fitCurrent(places, contoursOver(24, 20), ridge = 1e-3)
        val shuffled = fitCurrent(places.shuffled(Random(4)), contoursOver(24, 20), ridge = 1e-3).eddies.associateBy { it.x to it.y }
        assertTrue(inRows.eddies.any { abs(it.speed) > 1 })
        inRows.eddies.forEach { assertEquals(it.speed, shuffled.getValue(it.x to it.y).speed, 1e-7) }
    }

    @Test
    fun `a fit of ten thousand eddies ends, and can be interrupted`() {
        val places = gridOf(91, 107)
        val targets = contoursOver(91, 107)
        val began = System.nanoTime()
        assertEquals(places.size, fitCurrent(places, targets, ridge = 1e-3).eddies.size)
        println("current: fitted ${places.size} eddies to ${targets.size} targets in ${(System.nanoTime() - began) / 1_000_000} ms")
        Thread.currentThread().interrupt()
        assertFailsWith<InterruptedException> { fitCurrent(places, targets, ridge = 1e-3) }
        assertTrue(!Thread.interrupted(), "the interrupt was taken")
    }

    @Test
    fun `eddies carry each other`() {
        // two alike circle the point between them, and stay as far apart
        val alike = Current([Eddy(100, 100, 100, 40), Eddy(140, 100, 100, 40)])
        val later = alike.adrift(3.0)
        val (a, b) = later.eddies
        assertEquals(40.0, a.center.distance(b.center).toDouble(), 1e-3)
        assertEquals(120.0, (a.x + b.x) / 2, 1e-6)
        assertTrue(abs(a.y - 100) > 1)
        // and an opposite pair travels straight, both the same way
        val pair = Current([Eddy(100, 100, 100, 40), Eddy(140, 100, 100, -40)]).adrift(3.0)
        assertEquals(pair.eddies[0].y, pair.eddies[1].y, 1e-6)
        assertEquals(100.0, pair.eddies[0].x, 1e-6)
        assertTrue(abs(pair.eddies[0].y - 100) > 50)
    }

    @Test
    fun `streamlines hold the stream function still, and paths follow the flow`() {
        val c = tangle(3, 15)
        val lines = c.streamlines(Rect(0.0, 0.0, 400.0, 300.0), count = 12)
        assertTrue(lines.size >= 8)
        val span = (0 until 1200).map { c.stream(vec((it % 40) * 10, (it / 40) * 10)) }.let { it.max() - it.min() }
        for (line in lines) {
            val values = flat(line, 4).map { c.stream(it) }
            assertTrue(values.max() - values.min() < span * 0.01, "${values.max() - values.min()} of $span")
        }
        val path = c.path(vec(200, 150), 2.0)
        val end = c.carry(2.0)(vec(200, 150))
        assertTrue(path.endPointOf(path.nodes.size - 1).let { hypot((it.x - end.x).toDouble(), (it.y - end.y).toDouble()) } < 0.05)
        assertTrue(Current([]).streamlines(Rect(0.0, 0.0, 10.0, 10.0)).isEmpty())
    }

    @Test
    fun `a path stays on the flow with few nodes, forwards and back`() {
        var worst = 0.0
        for (seed in 1..20) {
            val c = tangle(seed, 15)
            for (time in listOf(2.0, -2.0)) for (k in 0 until 10) {
                val from = vec(40 + k * 35, 30 + (k * 97) % 240)
                val path = c.path(from, time)
                val end = c.carry(time, steps = 4000)(from)
                val last = path.endPointOf(path.nodes.size - 1)
                worst = max(worst, hypot((last.x - end.x).toDouble(), (last.y - end.y).toDouble()))
                // with no drift to carry it, a path runs along one contour of the stream function, between its nodes too
                val still = Current(c.eddies)
                val values = flat(still.path(from, time), 12).map { still.stream(it) }
                val span = still.eddies.maxOf { abs(it.strength) * it.radius * it.radius * 3 }
                assertTrue(values.max() - values.min() < span * 2e-3, "${values.max() - values.min()} of $span")
            }
        }
        println("current: furthest a path ends from 4000 steps $worst")
        assertTrue(worst < 0.1, "$worst")

        // one fast eddy far away does not make a path here any longer
        val slow = Current([Eddy(0, 0, radius = 100, speed = 5), Eddy(1000, 0, radius = 100, speed = 5000)])
        assertTrue(slow.path(vec(30, 0), 2.0).nodes.size < 12)
        assertEquals(7, Current([], vec(3, 0)).path(vec(0, 0), 2.0).nodes.size)
        assertEquals(1, slow.path(vec(30, 0), 0).nodes.size)
    }

    @Test
    fun `topology of a current has no sources or sinks`() {
        val c = Current(tangle(5, 14).eddies)
        val topology = VectorFieldTopology.compute(c.toImg(200, 150, cell = 2), minStrength = 0.5)
        assertTrue(topology.of(FlowCriticalType.CENTER).size > 2)
        assertEquals(0, topology.of(FlowCriticalType.SOURCE, FlowCriticalType.SINK).size)
    }

    @Test
    fun `a shader finds the current above it`() {
        val owner = Box("currents-owner")
        val below = Box("currents-below")
        owner.children.add(below)
        below.parents.add(owner)
        var flow = tangle(1)
        val made = owner.currentHere("river") { flow }
        val source = currentsIncludeSource(below, "river")
        assertTrue("vec2 river_velocity(vec2 p)" in source && "N_" !in source)
        assertEquals(made.glsl(), currentsIncludeSource(below, "river.glsl"))
        flow = tangle(2)
        assertEquals(flow, made.current)
        assertEquals(source, currentsIncludeSource(below, "river"), "another flow is not another shader")
        assertTrue("no current called 'sea'" in assertFailsWith<IllegalStateException> { currentsIncludeSource(below, "sea") }.message!!)
        assertTrue("sea_velocity" in missingCurrentSource(below, "sea")!!)
        assertEquals(null, missingCurrentSource(below, "river"))
        // the packed grid gives every eddy that a point needs
        val k = ShaderCurrent.pack(flow)
        assertEquals(40f, k[0])
        assertEquals(flow.eddies.last().strength.toFloat(), k.last())
    }
}
