package afield.geometry.path

import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** [LineArrangement]: Euler's formula, areas, windings, provenance and colourings, on random drawings and on the awkward ones. */
class LineArrangementTest {
    companion object {
        fun circle(cx: Double, cy: Double, r: Double): FLine {
            val k = 0.5522847498 * r
            return FLine().moveTo(cx + r, cy)
                .cubicTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r).cubicTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy)
                .cubicTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r).cubicTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy).close()
        }

        fun rect(x: Double, y: Double, w: Double, h: Double): FLine =
            FLine().moveTo(x, y).lineTo(x + w, y).lineTo(x + w, y + h).lineTo(x, y + h).close()

        fun segment(ax: Double, ay: Double, bx: Double, by: Double): FLine = FLine().moveTo(ax, ay).lineTo(bx, by)

        /** a closed curve through random points, which crosses itself freely. */
        fun tangle(rnd: Random, points: Int, size: Double): FLine {
            val p = List(points) { doubleArrayOf(rnd.nextDouble(-size, size), rnd.nextDouble(-size, size)) }
            val f = FLine().moveTo(p[0][0], p[0][1])
            for (i in p.indices) {
                val a = p[(i + points - 1) % points]; val b = p[i]; val c = p[(i + 1) % points]; val d = p[(i + 2) % points]
                f.cubicTo(b[0] + (c[0] - a[0]) / 6, b[1] + (c[1] - a[1]) / 6, c[0] - (d[0] - b[0]) / 6, c[1] - (d[1] - b[1]) / 6, c[0], c[1])
            }
            return f.close()
        }

        fun randomDrawing(rnd: Random): List<FLine> = List(rnd.nextInt(2, 9)) {
            fun c() = rnd.nextDouble(-100.0, 100.0)
            when (rnd.nextInt(5)) {
                0 -> circle(c(), c(), rnd.nextDouble(5.0, 80.0))
                1 -> tangle(rnd, rnd.nextInt(3, 9), 100.0)
                2 -> segment(c(), c(), c(), c())
                3 -> FLine().moveTo(c(), c()).cubicTo(3 * c(), 3 * c(), 3 * c(), 3 * c(), c(), c()) // often loops over itself
                else -> FLine().also { f -> f.moveTo(c(), c()); repeat(rnd.nextInt(2, 7)) { f.lineTo(c(), c()) }; if (rnd.nextBoolean()) f.close() }
            }
        }

        /** the signed area of the closed subpaths of a line; an open one goes round nothing. */
        fun closedArea(f: FLine): Double = f.exactOpenChains().sumOf { (c, _) ->
            val same = c.first().x0 == c.last().x3 && c.first().y0 == c.last().y3
            if (same) FLineExact.area(listOf(c)) else 0.0
        }

        fun check(d: LineArrangement, name: String, tolerance: Double = 1e-4) {
            assertTrue(d.isConsistent, "$name: inconsistent $d")
            assertEquals(1 + d.components, d.vertices.size - d.edges.size + d.faces.size + 1, "$name: V - E + F = 1 + C for $d")
            val size = d.lines.maxOfOrNull { l -> l.nodes.maxOf { n -> n.storage.maxOfOrNull { max(abs(it.x), abs(it.y)) } ?: 0f } }?.toDouble() ?: 1.0
            for (f in d.faces) {
                assertTrue(f.area > -tolerance * size * size, "$name: $f has negative area")
                assertEquals(f.area, FLineExact.area(f.outline.exactOpenChains().map { it.first }), tolerance * size * size, "$name: outline of $f")
            }
            // every closed line's own area is its winding number added up over the faces
            for ((l, line) in d.lines.withIndex())
                assertEquals(closedArea(line), d.faces.sumOf { it.winding[l] * it.area }, tolerance * size * size, "$name: line $l")
        }
    }

    @Test
    fun euler() {
        for (seed in 1..400) check(randomDrawing(Random(seed)).arrangement(), "seed $seed")
    }

    /** the same shapes with every coordinate on a coarse grid: full of shared edges, triple points and lines ending on lines. */
    @Test
    fun degenerateGrids() {
        for (seed in 1..400) {
            val rnd = Random(seed)
            fun c() = rnd.nextInt(0, 7) * 20.0
            val drawing = List(rnd.nextInt(3, 14)) {
                when (rnd.nextInt(4)) {
                    0 -> rect(c(), c(), 20.0 * rnd.nextInt(1, 5), 20.0 * rnd.nextInt(1, 5))
                    1 -> circle(c(), c(), 20.0 * rnd.nextInt(1, 4))
                    else -> { var a: Double; var b: Double; val x = c(); val y = c(); do { a = c(); b = c() } while (a == x && b == y); segment(x, y, a, b) }
                }
            }
            check(drawing.arrangement(), "grid $seed")
        }
    }

    @Test
    fun facesAgreeWithWindingAtTheirPoints() {
        for (seed in 1..60) {
            val lines = randomDrawing(Random(seed)); val d = lines.arrangement()
            for (f in d.faces) {
                if (f.area < 1.0) continue
                assertSame(f, d.faceAt(f.inside), "seed $seed: inside point of $f")
                for ((l, line) in lines.withIndex()) {
                    val closed = line.exactOpenChains().all { (c, _) -> c.first().x0 == c.last().x3 && c.first().y0 == c.last().y3 }
                    if (closed) assertEquals(line.windingNumber2D(f.inside), f.winding[l], "seed $seed, line $l in $f")
                }
            }
        }
    }

    @Test
    fun regionsAgreeWithExactBooleans() {
        val rnd = Random(3)
        var compared = 0
        repeat(80) { k ->
            val a = tangle(rnd, 3 + k % 4, 100.0); val b = tangle(rnd, 3 + k % 5, 100.0)
            val d = listOf(a, b).arrangement()
            for (op in FLineBooleanOp.values()) {
                val exact = a.booleanExact(b, op)
                if (!exact.exact) continue
                compared++
                val inside = FLineExact.opPredicate(op)
                val mine = d.region { inside(it.winding) }
                assertEquals(exact.line.area2D(), mine.area2D(), 0.05f, "pair $k $op")
                assertEquals(exact.line.segmentCount2D(), mine.segmentCount2D(), "pair $k $op: segments")
            }
        }
        println("$compared of 320 booleans were exact and compared")
        assertTrue(compared > 300, "only $compared booleans were exact")
    }

    @Test
    fun touchingCircles() {
        val outside = listOf(circle(0.0, 0.0, 50.0), circle(100.0, 0.0, 50.0)).arrangement()
        check(outside, "touching outside")
        assertEquals(2, outside.faces.size); assertEquals(0, outside.crossings.size); assertEquals(1, outside.vertices.size)
        val inside = listOf(circle(0.0, 0.0, 50.0), circle(20.0, 0.0, 30.0)).arrangement()
        check(inside, "touching inside")
        assertEquals(2, inside.faces.size); assertEquals(0, inside.crossings.size)
        assertEquals(PI * (2500 - 900), inside.faces.maxOf { it.area }, 3.0)
        // five circles through one point, all with the same tangent there
        val nest = (1..5).map { circle(10.0 * it, 0.0, 10.0 * it) }.arrangement()
        check(nest, "nest"); assertEquals(5, nest.faces.size); assertEquals(listOf(1, 2, 3, 4, 5), nest.faces.map { it.depth }.sorted())
    }

    @Test
    fun sharedEdges() {
        val d = listOf(rect(0.0, 0.0, 100.0, 100.0), rect(100.0, 20.0, 80.0, 60.0)).arrangement()
        check(d, "shared edge"); assertEquals(2, d.faces.size)
        val shared = d.edges.single { e -> e.sources.map { it.line }.distinct().size == 2 }
        assertEquals(setOf(0, 1), shared.sources.map { it.line }.toSet())
        assertEquals(setOf(d.faces[0], d.faces[1]), setOf(shared.left, shared.right))
        val same = listOf(circle(0.0, 0.0, 60.0), circle(0.0, 0.0, 60.0)).arrangement()
        check(same, "same circle twice"); assertEquals(1, same.faces.size); assertEquals(listOf(1, 1), same.faces[0].winding.toList())
        // part of a longer cubic drawn again, backwards
        val curve = FLine().moveTo(0, 0).cubicTo(30, 80, 70, -80, 100, 0)
        val part = FLineExact.toFLine(listOf(listOf(curve.exactOpenChains()[0].first[0].sub(0.3, 0.8).reversed()))).also { it.nodes.removeAt(it.nodes.size - 1) }
        val overlap = listOf(curve, part).arrangement()
        check(overlap, "overlapping cubics"); assertEquals(3, overlap.edges.size); assertEquals(0, overlap.faces.size)
        val both = overlap.edges.single { it.sources.size == 2 }.sources.single { it.line == 0 }
        assertEquals(0.3f, minOf(both.from, both.to), 1e-4f); assertEquals(0.8f, maxOf(both.from, both.to), 1e-4f)
    }

    @Test
    fun triplePoints() {
        val star = (0 until 5).map { val a = PI * it / 5; segment(-100 * cos(a), -100 * sin(a), 100 * cos(a), 100 * sin(a)) }
        val d = (star + circle(0.0, 0.0, 60.0)).arrangement()
        check(d, "five lines through a point")
        assertEquals(10, d.faces.size); assertEquals(10, d.vertices.maxOf { it.degree })
        assertEquals(5, d.crossings.maxOf { it.passes.size }); assertEquals(11, d.crossings.size)
    }

    @Test
    fun nestedHoles() {
        val d = listOf(rect(0.0, 0.0, 100.0, 100.0), rect(10.0, 10.0, 80.0, 80.0), circle(30.0, 30.0, 10.0), circle(70.0, 70.0, 10.0), segment(40.0, 60.0, 60.0, 40.0)).arrangement()
        check(d, "nested")
        assertEquals(4, d.faces.size); assertEquals(5, d.components)
        val middle = d.faceAt(Vec2(50f, 20f))
        assertEquals(6400 - 2 * PI * 100, middle.area, 0.5)
        assertEquals(3, middle.outline.pieces().size)
        assertEquals(3, middle.neighbours.size)
        assertEquals(4, middle.edges.size) // its own boundary, two holes and the line that floats in it
        assertSame(d.outside, d.faceAt(Vec2(150f, 20f)))
        assertTrue(d.faces.filter { it.isOnOutside }.size == 1)
    }

    @Test
    fun looseEnds() {
        // a line that pokes into a circle, one that crosses it, and one that ends on it
        val d = listOf(circle(0.0, 0.0, 50.0), segment(-80.0, 10.0, 0.0, 10.0), segment(-80.0, -10.0, 80.0, -10.0), segment(50.0, 0.0, 90.0, 40.0)).arrangement()
        check(d, "loose ends")
        assertEquals(2, d.faces.size)
        assertEquals(5, d.edges.count { !it.divides }) // two each for the lines that poke in and cross, one for the last
        val upper = d.faceAt(Vec2(0f, 30f))
        assertEquals(1, upper.outline.pieces().size)
        assertTrue(upper.outline.nodes.none { n -> n.toOrNull?.let { abs(it.x) < 1 && abs(it.y - 10) < 1 } == true }, "the end that pokes in is not in the outline")
        assertEquals(1, segment(0.0, 0.0, 10.0, 0.0).arrangement().edges.size)
        assertEquals(0, emptyList<FLine>().arrangement().faces.size)
        assertEquals(0, FLine().moveTo(1, 1).arrangement().edges.size)
    }

    @Test
    fun oneCubicThatLoops() {
        val loop = FLine().moveTo(0, 0).cubicTo(150, 100, -50, 100, 100, 0)
        val d = loop.arrangement()
        check(d, "loop"); assertEquals(1, d.faces.size); assertEquals(1, d.crossings.size); assertEquals(3, d.edges.size)
        assertEquals(listOf(0, 0), d.crossings[0].passes.map { it.line })
        assertEquals(1f, d.crossings[0].passes.sumOf { it.at.toDouble() }.toFloat(), 1e-5f)
        // a drop shape: the cubic ends where it began
        val drop = FLine().moveTo(0, 0).cubicTo(100, 100, -100, 100, 0, 0).arrangement()
        check(drop, "drop"); assertEquals(1, drop.faces.size); assertEquals(0, drop.crossings.size)
    }

    @Test
    fun edgesSayWhereTheyCameFrom() {
        for (seed in 1..60) {
            val d = randomDrawing(Random(seed)).arrangement()
            for (e in d.edges) for (s in e.sources) {
                val line = d.lines[s.line]
                fun at(t: Float): Vec3 { val i = kotlin.math.ceil(t.toDouble()).toInt().coerceIn(1, line.nodes.size - 1); return line.drawnSegmentEndingAt(i)?.at((t - (i - 1)).toDouble()) ?: Vec3(line.endPointOf(i)) }
                if (e.sources.size > 1) continue
                assertTrue(at(s.from).distance(Vec3(e.start.point.x, e.start.point.y, 0f)) < 0.01f, "seed $seed start of $s")
                assertTrue(at(s.to).distance(Vec3(e.end.point.x, e.end.point.y, 0f)) < 0.01f, "seed $seed end of $s")
                val middle = at((s.from + s.to) / 2)
                assertTrue(e.path.nearestLocation(middle)!!.point.distance(middle) < 0.05f, "seed $seed middle of $s")
            }
            // sides, as seen with y pointing down: step off a dividing edge to each side, where there is room to
            for (e in d.edges) if (e.divides && e.path.length() > 5f && e.left.area > 20 && e.right.area > 20) {
                val m = e.path.locationAtFraction(0.4f)!!; val p = Vec2(m.point.x, m.point.y)
                assertSame(e.left, d.faceAt(Vec2(p.x + m.normal2D.x * 0.01f, p.y + m.normal2D.y * 0.01f)), "seed $seed left of edge ${e.index}")
                assertSame(e.right, d.faceAt(Vec2(p.x - m.normal2D.x * 0.01f, p.y - m.normal2D.y * 0.01f)), "seed $seed right of edge ${e.index}")
            }
        }
    }

    @Test
    fun colourings() {
        var four = 0; var total = 0
        for (seed in 1..80) {
            val rnd = Random(seed)
            val closed = List(4) { tangle(rnd, 6, 100.0) }.arrangement()
            val two = assertNotNull(closed.twoColouring(), "closed curves two-colour, seed $seed")
            for (e in closed.edges) if (e.divides && !e.left.isOutside && !e.right.isOutside) assertTrue(two[e.left.index] != two[e.right.index])
            for (d in listOf(closed, (List(25) { segment(rnd.nextDouble(200.0), rnd.nextDouble(200.0), rnd.nextDouble(200.0), rnd.nextDouble(200.0)) } + rect(0.0, 0.0, 200.0, 200.0)).arrangement())) {
                val c = d.colouring(4); total++
                if (c.all { it < 4 }) four++
                for (f in d.faces) for (g in f.neighbours) assertTrue(c[f.index] != c[g.index], "seed $seed: neighbours share a colour")
                assertTrue(d.colouring(5).all { it < 5 }, "seed $seed: five colours are enough")
            }
        }
        println("four colours were enough in $four of $total drawings")
        assertEquals(total, four)
        // a T: three faces round a point, all touching
        assertNull(listOf(rect(0.0, 0.0, 100.0, 100.0), segment(0.0, 50.0, 100.0, 50.0), segment(50.0, 50.0, 50.0, 100.0)).arrangement().twoColouring())
    }

    @Test
    fun farFromTheOrigin() {
        for (seed in 1..60) {
            val d = randomDrawing(Random(seed)).map { it.transform { p -> Vec3(p.x + 20000f, p.y - 30000f, 0f) } }.arrangement()
            assertTrue(d.isConsistent, "seed $seed: $d")
            assertEquals(1 + d.components, d.vertices.size - d.edges.size + d.faces.size + 1)
        }
    }

    /** prints how long realistic drawings take; the bound is loose, for a loaded machine. */
    @Test
    fun timings() {
        val rnd = Random(5)
        fun chord() = (0..1).map { rnd.nextDouble(2 * PI) }.let { (a, b) -> segment(400 * cos(a), 400 * sin(a), 400 * cos(b), 400 * sin(b)) }
        val drawings = listOf(
            "one closed curve, 24 nodes" to listOf(tangle(rnd, 24, 300.0)),
            "60 circles" to List(60) { circle(rnd.nextDouble(600.0), rnd.nextDouble(600.0), rnd.nextDouble(20.0, 120.0)) },
            "300 circles" to List(300) { circle(rnd.nextDouble(1500.0), rnd.nextDouble(1500.0), rnd.nextDouble(20.0, 120.0)) },
            "120 chords and a rim" to List(120) { chord() } + circle(0.0, 0.0, 400.0),
            "400 chords and a rim" to List(400) { chord() } + circle(0.0, 0.0, 400.0),
            "40 tangles of 12" to List(40) { tangle(rnd, 12, 300.0) },
            "2000 separate dots" to List(2000) { circle(20.0 * (it % 50), 20.0 * (it / 50), 5.0) },
        )
        for ((name, lines) in drawings) {
            var best = Double.MAX_VALUE; var d = lines.arrangement()
            repeat(4) { val t = System.nanoTime(); d = lines.arrangement(); best = minOf(best, (System.nanoTime() - t) / 1e6) }
            val t = System.nanoTime(); d.faces.forEach { it.outline }; val outlines = (System.nanoTime() - t) / 1e6
            val u = System.nanoTime(); val c = d.colouring(4).max() + 1; val colours = (System.nanoTime() - u) / 1e6
            val w = System.nanoTime(); val weave = d.weave(3.0); val weaving = (System.nanoTime() - w) / 1e6
            println("TIMING $name: arrangement %.1f ms, outlines %.1f, $c-colouring %.1f, weave %.1f | $d $weave".format(best, outlines, colours, weaving))
            assertTrue(d.isConsistent, name)
            assertTrue(best < 20000, "$name took $best ms")
        }
    }
}
