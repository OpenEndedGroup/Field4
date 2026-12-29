package afield.geometry.marbling

import afield.app.protocol.Rect
import afield.geometry.path.FLine
import afield.geometry.path.MapPoint
import afield.geometry.path.java2d.FLinesAndJavaShapes
import afield.geometry.path.polylineFrom
import afield.graphics.render.circle
import afield.graphics.render.color
import afield.math.linalg.Vec2
import afield.math.linalg.Vec4
import afield.math.linalg.vec
import afield.media.image.Img
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MarblingTest {
    private val red = vec(1.0, 0.0, 0.0, 1.0)
    private val blue = vec(0.0, 0.0, 1.0, 1.0)

    /** One of each kind of map, sized for a 200 by 200 sheet. */
    private val maps: Map<String, MarblingMap> = mapOf(
        "drop" to Drop(vec(90, 110), 30.0),
        "tine" to Comb(vec(20, 35), null, 8.0, vec(100, 100)),
        "comb" to Comb(vec(0, 40), 22.0, 4.0),
        "wave" to Wave(vec(12, 5), 60.0, 0.2),
        "wavy comb" to wavyComb(Comb(vec(30, 10), 25.0, 5.0), 9.0, 70.0),
        "swirl" to Swirl(vec(110, 80), 2.5, 45.0),
        "ring tine" to RingTine(vec(100, 100), 40.0, 30.0, 8.0),
        "stylus" to Stylus(listOf(vec(40, 40), vec(120, 90), vec(150, 160)), 14.0),
    )

    private fun area(points: List<Vec2>): Double {
        var a = 0.0
        for (i in points.indices) {
            val p = points[i]
            val q = points[(i + 1) % points.size]
            a += p.x.toDouble() * q.y - q.x.toDouble() * p.y
        }
        return abs(a / 2)
    }

    private fun flat(line: FLine, samples: Int = 10): List<Vec2> {
        val out = ArrayList<Vec2>()
        line.uniform_linearize(samples) { p, _ -> out += vec(p.x, p.y) }
        return out
    }

    private fun inside(p: Vec2, ring: List<Vec2>): Boolean {
        var c = false
        for (i in ring.indices) {
            val a = ring[i]
            val b = ring[(i + 1) % ring.size]
            if ((a.y > p.y) != (b.y > p.y) && p.x < a.x + (p.y - a.y).toDouble() / (b.y - a.y) * (b.x - a.x)) c = !c
        }
        return c
    }

    @Test
    fun everyMapUndoesItself() {
        val random = Random(1)
        for ((name, map) in maps) repeat(2000) {
            val p = vec(random.nextDouble() * 200, random.nextDouble() * 200)
            val back = assertNotNull(map.inverse(map(p)), "$name lost $p")
            assertTrue(back.distance(p) < 2e-3, "$name: $p came back as $back")
        }
        assertNull(maps.getValue("drop").inverse(vec(95, 115)), "nothing was inside a drop before it fell")
    }

    @Test
    fun everyMapPreservesArea() {
        // the determinant of each map's derivative, from the tangents it pushes itself
        val random = Random(2)
        for ((name, map) in maps) repeat(2000) {
            val x = random.nextDouble() * 200
            val y = random.nextDouble() * 200
            val a = MapPoint(x, y, 1.0, 0.0).also { map.push(it) }
            val b = MapPoint(x, y, 0.0, 1.0).also { map.push(it) }
            assertEquals(1.0, a.dx * b.dy - a.dy * b.dx, 1e-6, "$name at ($x, $y)")
        }
    }

    @Test
    fun pushedTangentsAreTheRealDerivative() {
        val random = Random(3)
        val h = 1e-5
        for ((name, map) in maps) repeat(500) {
            val x = random.nextDouble() * 200
            val y = random.nextDouble() * 200
            val a = random.nextDouble() * 2 * PI
            val t = MapPoint(x, y, cos(a), sin(a)).also { map.push(it) }
            val p = MapPoint(x + h * cos(a), y + h * sin(a)).also { map.push(it) }
            val q = MapPoint(x - h * cos(a), y - h * sin(a)).also { map.push(it) }
            assertEquals((p.x - q.x) / (2 * h), t.dx, 1e-3 * (1 + abs(t.dx)), "$name dx")
            assertEquals((p.y - q.y) / (2 * h), t.dy, 1e-3 * (1 + abs(t.dy)), "$name dy")
        }
    }

    @Test
    fun dropsKeepEveryOtherInksArea() {
        val bath = marbling(400, 400) {
            drop(200, 200, 40, red)
            drop(215, 190, 30, blue) // inside the first
            drop(150, 230, 35, red) // across its edge
            sprinkle(30, radius = 14, colors = listOf(blue), margin = 0, seed = 5)
            comb(vec(0, 25), spacing = 40)
        }
        val drops = bath.steps.filterIsInstance<Drop>()
        val outlines = bath.lines(tolerance = 0.01).drop(1)
        assertEquals(drops.size, outlines.size)
        // An outline also encloses the ink that later fell inside it, so subtract: the area of the
        // points of a drop's own colour is measured by carrying a fine grid back to where it fell.
        val own = DoubleArray(drops.size)
        val step = 0.5
        for (i in 0 until 1200) for (j in 0 until 1200) {
            val p = MapPoint(-100 + (i + 0.5) * step, -100 + (j + 0.5) * step)
            val hit = bath.steps.indices.reversed().firstOrNull { !bath.steps[it].pull(p) } ?: continue
            own[bath.steps.take(hit).count { it is Drop }] += step * step
        }
        for (i in drops.indices) {
            val expected = PI * drops[i].radius * drops[i].radius
            assertEquals(expected, own[i], expected * 0.02, "drop $i of radius ${drops[i].radius}")
        }
        // and the last drop's outline, which nothing fell inside, has exactly its own area
        val last = drops.last()
        assertEquals(PI * last.radius * last.radius, area(flat(outlines.last())), 0.5)
    }

    @Test
    fun cubicsFollowTheTrueCurve() {
        val steps = listOf(maps.getValue("comb"), maps.getValue("swirl"), Comb(vec(35, 0), 18.0, 3.0), maps.getValue("stylus"))
        val circle = FLine().circle(100, 100, 60)
        val image = flat(circle.marbled(steps, tolerance = 0.05), 16)
        fun distance(p: Vec2, a: Vec2, b: Vec2): Double {
            val dx = (b.x - a.x).toDouble()
            val dy = (b.y - a.y).toDouble()
            val l2 = dx * dx + dy * dy
            val t = if (l2 == 0.0) 0.0 else (((p.x - a.x) * dx + (p.y - a.y) * dy) / l2).coerceIn(0.0, 1.0)
            return hypot(a.x + dx * t - p.x, a.y + dy * t - p.y)
        }
        val cursor = circle.cursor()
        for (i in 0 until 1500) {
            var p = cursor.setD(cursor.lengthD() * i / 1500f).position().let { vec(it.x, it.y) }
            for (s in steps) p = s(p)
            val miss = (1 until image.size).minOf { distance(p, image[it - 1], image[it]) }
            // the tolerance is tested at the middle of each piece, so allow a little more between
            assertTrue(miss < 0.15, "true point $p is $miss from the drawn curve")
        }
    }

    @Test
    fun combedRingsStayNested() {
        val bath = marbling(300, 300) {
            rings(150, 150, count = 14, radius = 110, colors = listOf(red, blue))
            thereAndBack(vec(0, 60), spacing = 40)
            comb(vec(30, 0), spacing = 14)
            swirl(150, 150, 2.0, 90)
        }
        // whole rings, in a window nothing reaches the edge of, then the same rings cut to the sheet
        for (window in listOf(Rect(-300.0, -300.0, 900.0, 900.0), bath.sheet)) {
            val rings = bath.lines(tolerance = 0.02, within = window).drop(1).map { flat(it, 4) }
            assertEquals(14, rings.size)
            // cut rings share the sheet's edge, where neither is inside the other
            fun onEdge(p: Vec2) = p.x <= window.x || p.y <= window.y || p.x >= window.x + window.w || p.y >= window.y + window.h
            if (window != bath.sheet) assertTrue(rings.all { r -> r.none(::onEdge) }, "a ring reaches the wide window's edge")
            for (i in 1 until rings.size) for (p in rings[i])
                if (!onEdge(p)) assertTrue(inside(p, rings[i - 1]), "ring $i leaves ring ${i - 1} at $p")
        }
    }

    @Test
    fun ringsAreEvenlySpaced() {
        val bath = marbling(300, 300) { rings(150, 150, count = 10, radius = 100, colors = listOf(red, blue)) }
        val radii = bath.lines().drop(1).map { it.fast2DBounds().w / 2 }
        for (i in radii.indices) assertEquals(100.0 - 10.0 * i, radii[i], 0.1)
    }

    @Test
    fun piecesAreBounded() {
        val steps = List(12) { Comb(if (it % 2 == 0) vec(0, 60) else vec(60, 0), 12.0, 1.5) }
        val line = polylineFrom(listOf(vec(0, 0), vec(200, 130)))
        val out = line.marbled(steps, tolerance = 0.01, maxPieces = 500)
        assertTrue(out.nodes.size in 400..502, "${out.nodes.size}")
        // and a line nothing reaches gains nothing
        assertEquals(2, line.marbled(listOf(Swirl(vec(5000, 5000), 2.0, 10.0))).nodes.size)
    }

    @Test
    fun linesKeepTheirShapeAndAttributes() {
        val square = FLine().moveTo(10, 10).lineTo(90, 10).lineTo(90, 90).lineTo(10, 90).close().moveTo(30, 30).lineTo(60, 30).lineTo(60, 60).close()
        square.color = red
        val out = Comb(vec(0, 20), 30.0)(square)
        assertEquals(2, out.nodes.count { it is FLine.MoveTo })
        assertEquals(2, out.nodes.count { it is FLine.Close })
        assertEquals(red, out.color)
        assertEquals(6400.0, area(flat(out.pieces()[0])), 5.0)
    }

    @Test
    fun outlinesStayOnTheSheet() {
        val bath = marbling(200, 120) {
            sprinkle(60, radius = 14, colors = listOf(red, blue), seed = 2)
            comb(vec(0, 40), spacing = 20)
        }
        val pens = bath.outlines()
        assertTrue(pens.size > 40)
        assertEquals(setOf(red, blue), pens.map { it.color }.toSet(), "each pen keeps its ink's colour")
        for (l in pens + bath.lines()) l.fast2DBounds().let {
            assertTrue(it.x > -0.01 && it.y > -0.01 && it.x + it.w < 200.01 && it.y + it.h < 120.01, "$it")
        }
    }

    @Test
    fun aShapeHidesTheOutlinesItCovers() {
        val bath = marbling(200, 200) {
            sprinkle(60, radius = 14, colors = listOf(red), seed = 4)
            ink(FLine().circle(100, 100, 45), blue)
            drop(100, 100, 12, red) // lands on the shape, so it shows
            comb(vec(0, 20), spacing = 30)
        }
        val shape = bath.lines(tolerance = 0.02).last { it.color == blue }.let { flat(it, 24) }
        // points a little inside the shape's edge and clear of the drop that fell on it
        val last = bath.lines(tolerance = 0.02).last().let { flat(it, 24) }
        fun hidden(line: FLine) = flat(line, 6).count { p ->
            inside(p, shape) && !inside(p, last) && (shape + last).minOf { it.distance(p) } > 0.6
        }
        val pens = bath.outlines()
        assertEquals(0, pens.sumOf { hidden(it) }, "a covered edge is drawn")
        // the same count does find them in the layers as they were painted
        assertTrue(bath.lines().drop(1).sumOf { hidden(it) } > 100)
        assertTrue(pens.count { it.color == blue } == 1 && pens.last().color == red, "the shape and the drop on it are whole")
        // what is outside the shape is all still there
        fun length(lines: List<FLine>) = lines.sumOf { l -> flat(l, 24).zipWithNext { a, b -> if (inside(a, shape)) 0.0 else a.distance(b).toDouble() }.sum() }
        val without = marbling(200, 200) { steps += bath.steps.filter { it !is InkShape } }
        assertEquals(length(without.outlines()), length(pens.filter { it.color == red }), 12.0)
    }

    /** [groups] drawn one after another, [times] larger; at 1 the edges are soft and the joins fall between pixels. */
    private fun drawn(times: Int, vararg groups: List<FLine>): BufferedImage {
        val image = BufferedImage(170 * times, 170 * times, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        if (times == 1) g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        g.scale(0.83 * times, 0.83 * times)
        for (line in groups.flatMap { it }) {
            g.color = java.awt.Color(line.color.x, line.color.y, line.color.z)
            g.fill(FLinesAndJavaShapes.flineToJavaShape_notThickened(line))
        }
        g.dispose()
        return image
    }

    @Test
    fun tilesMeetWithoutALine() {
        val bath = marbling(200, 200) {
            sprinkle(40, 30, listOf(red), seed = 1)
            sprinkle(40, 24, listOf(blue), seed = 2)
            sprinkle(40, 18, listOf(vec(1.0, 0.8, 0.1, 1.0)), seed = 3)
            comb(vec(0, 30), 25)
        }
        val quarters = listOf(Rect(0.0, 0.0, 97.0, 91.0), Rect(97.0, 0.0, 103.0, 91.0), Rect(0.0, 91.0, 97.0, 109.0), Rect(97.0, 91.0, 103.0, 109.0))
        val column = (97 * 0.83).toInt()
        val row = (91 * 0.83).toInt()
        val joins = (3 until 163).flatMap { listOf(column to it, it to row) }

        // each of those pixels as the average of 16 by 16 from the sheet drawn whole
        val fine = drawn(16, bath.lines(tolerance = 0.02))
        val truth = joins.map { (x, y) ->
            listOf(0, 8, 16).map { c -> (0 until 256).sumOf { fine.getRGB(x * 16 + it % 16, y * 16 + it / 16) shr c and 255 } / 256.0 }
        }
        // how far the joins are from it on average, out of 255
        fun off(vararg pieces: List<FLine>): Double {
            val image = drawn(1, *pieces)
            return joins.indices.map { i ->
                val (x, y) = joins[i]
                (0..2).maxOf { abs((image.getRGB(x, y) shr (8 * it) and 255) - truth[i][it]) }
            }.average()
        }
        val cut = off(*quarters.map { bath.lines(within = it) }.toTypedArray())
        val lapped = off(*quarters.map { q -> bath.lines(within = Rect(q.x, q.y, q.w + 4, q.h + 4)) }.toTypedArray())
        val tiled = off(*quarters.map { bath.tile(it, lap = 4.0) }.toTypedArray())
        assertTrue(cut > 20, "pieces that only touch let the background through: $cut")
        assertTrue(lapped > 20, "pieces that overlap let the lower inks through: $lapped")
        assertTrue(tiled < 2, "tiles should match the whole sheet: $tiled")
    }

    @Test
    fun pixelsAndLinesAgree() {
        val bath = marbling(200, 200) {
            sprinkle(40, radius = 16, colors = listOf(red, blue), seed = 4)
            drop(195, 5, 30, red) // over a corner
            comb(vec(0, 40), spacing = 25)
            ink(FLine().circle(100, 100, 20), vec(0.0, 1.0, 0.0, 1.0))
            swirl(100, 100, 1.5, 60)
        }
        val pixels = bath.raster(200, samples = 1)
        val layers = bath.lines(tolerance = 0.02).drop(1).map { it.color to flat(it, 6) }
        var differ = 0
        for (i in 0 until 200 step 5) for (j in 0 until 200 step 5) {
            val p = vec(i + 0.5, j + 0.5)
            val c: Vec4 = layers.lastOrNull { inside(p, it.second) }?.first ?: bath.paper
            if (abs(c.x - pixels.at(i, j, 0)) + abs(c.y - pixels.at(i, j, 1)) + abs(c.z - pixels.at(i, j, 2)) > 0.01) differ++
        }
        assertTrue(differ <= 3, "$differ of 1600 points disagree")
    }

    @Test
    fun anUntouchedPhotoComesBackUnchanged() {
        val photo = Img.generateRGB(40, 30) { x, y -> Triple(x / 40f, y / 30f, 0.5f) }
        val same = marbling(400, 300).raster(40, photo, samples = 1)
        for (i in photo.data.indices) assertEquals(photo.data[i], same.data[i], 1e-5f)
        val there = marbling(400, 300) { comb(vec(0, 50), spacing = 40); comb(vec(0, -50), spacing = 40) }.raster(40, photo, samples = 1)
        for (i in photo.data.indices) assertEquals(photo.data[i], there.data[i], 1e-4f)
    }

    @Test
    fun theStylusOnlyMovesInkNearIt() {
        val stick = Stylus(listOf(vec(50, 100), vec(150, 100)), 10.0, 0.6)
        val under = stick(vec(100, 100))
        assertTrue(under.x - 100 > 15, "ink under the stick follows it: $under")
        assertTrue(hypot(under.x - 100.0, under.y - 100.0) < 90)
        assertEquals(vec(100, 170), stick(vec(100, 170)))
    }
}
