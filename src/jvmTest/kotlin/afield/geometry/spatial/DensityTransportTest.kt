package afield.geometry.spatial

import afield.geometry.marbling.Inside
import afield.geometry.path.FLine
import afield.geometry.path.MapPoint
import afield.geometry.path.inkThrough
import afield.geometry.path.through
import afield.math.linalg.vec
import afield.media.image.Img
import afield.media.image.gaussianBlur
import afield.media.image.resize
import afield.media.image.toImg
import afield.media.image.toLinear
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * [transportDensity] against maps known in closed form, with the grid refined to show second-order
 * convergence, and its general promises (invertible, sides to sides, light conserved) on hard-edged pictures.
 */
class DensityTransportTest {
    /** Average over pixel [i] of [c] of `1 + amp cos(pi k x)`. */
    private fun ripple(k: Double, i: Int, c: Int, amp: Double) =
        1 + amp * (sin(PI * k * (i + 1) / c) - sin(PI * k * i / c)) / (PI * k / c)

    @Test
    fun convergesToTheSeparableMap() {
        // For a density g1(x) g2(y) the best map is the two one-dimensional ones, (G1(x), G2(y)).
        fun error(n: Int): Double {
            val m = n * 5 / 4
            val img = Img.generate(n, m) { x, y -> (ripple(1.0, x, n, 0.8) * ripple(2.0, y, m, -0.7)).toFloat() }
            val t = transportDensity(img, floor = 1e-9, toWidth = 1.0, toHeight = 1.25)
            val o = DoubleArray(5)
            var e = 0.0
            for (j in 0 until m) for (i in 0 until n) {
                val x = (i + 0.5) / n
                val y = (j + 0.5) / m
                t.toSource(x, y * 1.25, o)
                e = max(e, hypot(o[0] - (x + 0.8 / PI * sin(PI * x)), o[1] - 1.25 * (y - 0.7 / (2 * PI) * sin(2 * PI * y))))
            }
            return e
        }
        val errors = listOf(32, 64, 128).map { error(it) }
        println("separable map, largest error at 32, 64, 128: $errors")
        assertTrue(errors[2] < 5e-5)
        assertTrue(errors[0] / errors[1] > 3.5 && errors[1] / errors[2] > 3.5, "not second order: $errors")
    }

    @Test
    fun convergesToAMapThatMixesTheAxes() {
        // A bump that is not separable: psi = |y|^2/2 + a cos(pi x) cos(pi y), whose density is worked out by hand.
        val a = -0.03
        fun error(n: Int): Double {
            fun det(x: Double, y: Double): Double {
                val c = a * PI * PI * cos(PI * x) * cos(PI * y)
                val s = a * PI * PI * sin(PI * x) * sin(PI * y)
                return (1 - c) * (1 - c) - s * s
            }
            val t = transportDensity(
                Img.generate(n, n) { i, j -> det((i + 0.5) / n, (j + 0.5) / n).toFloat() },
                floor = 1e-9, toWidth = 1.0, toHeight = 1.0,
            )
            val o = DoubleArray(5)
            var e = 0.0
            for (j in 0 until n) for (i in 0 until n) {
                val x = (i + 0.5) / n
                val y = (j + 0.5) / n
                t.toSource(x, y, o)
                e = max(e, hypot(o[0] - (x - a * PI * sin(PI * x) * cos(PI * y)), o[1] - (y - a * PI * cos(PI * x) * sin(PI * y))))
            }
            return e
        }
        val errors = listOf(32, 64, 128).map { error(it) }
        println("coupled map, largest error at 32, 64, 128: $errors")
        assertTrue(errors[2] < 5e-5)
        assertTrue(errors[0] / errors[1] > 3.3 && errors[1] / errors[2] > 3.3, "not second order: $errors")
    }

    private val disc = Img.generate(96, 72) { x, y -> if (hypot(x - 40.0, y - 30.0) < 20) 1f else 0f }
    private val bars = Img.generate(96, 72) { x, _ -> if (x / 12 % 2 == 0) 1f else 0.1f }

    @Test
    fun joinsTwoHardEdgedPictures() {
        val t = transportDensity(disc, bars)
        println(t)
        assertTrue(t.residual < 1e-5, "did not converge: $t")
        // There and back. At a hard edge the spline can crease within a pixel, so two places may share a
        // source; what must hold everywhere is that the answer's source is the place asked about.
        val o = DoubleArray(5)
        val back = DoubleArray(2)
        var same = 0
        for (k in 0 until 200) {
            val x = (k * 0.618 % 1) * 96
            val y = (k * 0.755 % 1) * 72
            t.toSource(x, y, o)
            back[0] = 48.0; back[1] = 36.0
            t.toTarget(o[0], o[1], back)
            if (hypot(back[0] - x, back[1] - y) < 1e-5) same++
            val u = o[0]
            val v = o[1]
            t.toSource(back[0], back[1], o)
            assertTrue(hypot(o[0] - u, o[1] - v) < 1e-5, "nothing lands at ($u, $v)")
        }
        assertTrue(same > 190, "only $same of 200 places came back to themselves")
        // sides go to sides
        t.toSource(0.0, 31.0, o); assertEquals(0.0, o[0], 1e-9)
        t.toSource(96.0, 31.0, o); assertEquals(96.0, o[0], 1e-9)
        t.toSource(31.0, 72.0, o); assertEquals(72.0, o[1], 1e-9)
        // the morph starts at one picture and ends at the other, and carries the same light throughout
        fun apart(a: Img, b: Img): Double {
            val ma = a.data.average()
            val mb = b.data.average()
            return a.data.indices.sumOf { abs(a.data[it] / ma - b.data[it] / mb) } / a.data.size
        }
        assertTrue(apart(t.morph(1.0), disc) < 0.25)
        assertTrue(apart(t.morph(0.0), bars) < 0.25)
        // The other way round the hard black-and-white disc is the source, which the solver has to look up.
        // At the default floor it finds no map and says so; with a little more light in the black it does.
        assertFailsWith<IllegalStateException> { transportDensity(bars, disc) }
        assertTrue(transportDensity(bars, disc, floor = 0.3).residual < 1e-5)
        for (at in listOf(0.0, 0.3, 1.0)) assertEquals(1.0, t.morph(at).data.average(), 1e-3)
    }

    @Test
    fun everyCellOfTheNetHoldsTheSameLight() {
        val t = transportDensity(disc)
        // the source area under the bright disc is its share of the light
        val o = DoubleArray(5)
        var inDisc = 0
        val n = 200
        for (j in 0 until n) for (i in 0 until n) {
            o[0] = 48.0; o[1] = 36.0
            t.toTarget((i + 0.5) * 96 / n, (j + 0.5) * 72 / n, o)
            if (disc.at(o[0].toInt().coerceIn(0, 95), o[1].toInt().coerceIn(0, 71)) > 0) inDisc++
        }
        var want = 0.0
        for (j in 0 until 72) for (i in 0 until 96) if (disc.at(i, j) > 0) want += t.density.at(i, j)
        assertEquals(want / (96 * 72), inDisc.toDouble() / (n * n), 0.012) // a pixel at the edge shares its light with its neighbour
        assertEquals(9 + 7, t.net(6, 8).size)
    }

    @Test
    fun picturesOfDifferentShapesAndEvenOnes() {
        val even = transportDensity(Img.generate(32, 32) { _, _ -> 0.4f }, fromWidth = 2.0, fromHeight = 1.0, toWidth = 1.0, toHeight = 3.0)
        val p = even.toSource(0.25, 1.5)
        assertEquals(0.5, p.x.toDouble(), 1e-6)
        assertEquals(0.5, p.y.toDouble(), 1e-6)
        assertFailsWith<IllegalArgumentException> { transportDensity(Img.generate(8, 8) { _, _ -> 0f }) }
        assertFailsWith<IllegalArgumentException> { transportDensity(disc, floor = 0.0) }
    }

    /** A map whose axes mix, known in closed form: the gradient of `|y|^2/2 + a cos(pi x) cos(pi y)` on the unit square. */
    private fun coupled(n: Int): DensityTransport = transportDensity(
        Img.generate(n, n) { i, j ->
            val x = PI * (i + 0.5) / n
            val y = PI * (j + 0.5) / n
            val c = -0.03 * PI * PI * cos(x) * cos(y)
            val s = -0.03 * PI * PI * sin(x) * sin(y)
            ((1 - c) * (1 - c) - s * s).toFloat()
        },
        floor = 1e-9, toWidth = 1.0, toHeight = 1.0,
    )

    @Test
    fun aTransportIsAPlaneMapWithTheRightDerivative() {
        val t = coupled(128)
        val a = -0.03
        val random = Random(1)
        var place = 0.0
        var slope = 0.0
        var home = 0.0
        repeat(2000) {
            val x = random.nextDouble()
            val y = random.nextDouble()
            // forwards from the closed form's source should land back on (x, y), with the inverse of its derivative
            val p = MapPoint(x - a * PI * sin(PI * x) * cos(PI * y), y - a * PI * cos(PI * x) * sin(PI * y), 0.6, 0.8)
            val sx = p.x
            val sy = p.y
            t.push(p)
            place = max(place, hypot(p.x - x, p.y - y))
            val c = 1 - a * PI * PI * cos(PI * x) * cos(PI * y)
            val s = a * PI * PI * sin(PI * x) * sin(PI * y)
            val det = c * c - s * s
            slope = max(slope, hypot(p.dx - (c * 0.6 - s * 0.8) / det, p.dy - (c * 0.8 - s * 0.6) / det))
            assertTrue(t.pull(p))
            home = max(home, hypot(p.x - sx, p.y - sy))
        }
        println("push against the closed form: %.1e, its derivative %.1e, there and back %.1e".format(place, slope, home))
        assertTrue(place < 1e-5 && slope < 1e-3 && home < 1e-10)
    }

    @Test
    fun partWayMapsAgreeWithTheWholeAndWithDifferences() {
        val t = transportDensity(disc.gaussianBlur(3.0), bars.gaussianBlur(3.0), toWidth = 60.0, toHeight = 50.0)
        val random = Random(2)
        for (at in listOf(0.0, 0.25, 0.7, 1.0)) {
            val map = t.partWay(at)
            for (way in listOf(map, map.reversed())) {
                val region = if (way === map) 0.0 else at
                var home = 0.0
                var slope = 0.0
                repeat(500) {
                    val x = random.nextDouble(0.01, 0.99) * (96 + (60 - 96) * region)
                    val y = random.nextDouble(0.01, 0.99) * (72 + (50 - 72) * region)
                    val p = MapPoint(x, y, 0.6, 0.8).also { way.push(it) }
                    val h = 1e-5
                    val f = MapPoint(x + 0.6 * h, y + 0.8 * h).also { way.push(it) }
                    val b = MapPoint(x - 0.6 * h, y - 0.8 * h).also { way.push(it) }
                    slope = max(slope, hypot(p.dx - (f.x - b.x) / (2 * h), p.dy - (f.y - b.y) / (2 * h)) / max(1.0, hypot(p.dx, p.dy)))
                    if (way === map) {
                        // straight paths at a steady speed
                        val whole = t(vec(x, y))
                        assertEquals(x + (whole.x - x) * at, p.x, 1e-4)
                        assertEquals(y + (whole.y - y) * at, p.y, 1e-4)
                    }
                    assertTrue(way.pull(p))
                    home = max(home, hypot(p.x - x, p.y - y))
                }
                println("part way $at${if (way === map) "" else ", reversed"}: there and back %.1e, derivative against differences %.1e".format(home, slope))
                assertTrue(home < 1e-6, "there and back $home")
                assertTrue(slope < 1e-3, "slope $slope")
            }
        }
        assertFailsWith<IllegalArgumentException> { t.partWay(1.2) }
    }

    @Test
    fun aLineStopsAtTheEdgeOfThePicture() {
        val t = transportDensity(disc)
        val crossing = FLine().moveTo(-30, 30).lineTo(130, 30).through(t)
        assertEquals(1, crossing.nodes.count { it is FLine.MoveTo })
        assertEquals(0.0, crossing.nodes.first().to.x.toDouble(), 1e-3)
        assertEquals(96.0, crossing.nodes.last().to.x.toDouble(), 1e-3)
        // but one drawn along the edge, in floats, is on it
        val edge = FLine().moveTo(0, 0).lineTo(96, 0).lineTo(96, 72).through(t)
        assertEquals(1, edge.nodes.count { it is FLine.MoveTo })
        assertEquals(null, t.inverse(vec(-1, 3)))
        assertEquals(null, t.inverse(vec(3, 73)))
    }

    /** The light of [t]'s picture inside the closed [line], counted over [n] by [n] places in each pixel. */
    private fun lightInside(t: DensityTransport, line: FLine, n: Int = 6): Double {
        val inside = Inside(line)
        var sum = 0.0
        for (j in 0 until t.height * n) for (i in 0 until t.width * n) {
            val x = (i + 0.5) / n
            val y = (j + 0.5) / n
            if (inside.contains(x * t.toWidth / t.width, y * t.toHeight / t.height)) sum += t.density.at(i / n, j / n)
        }
        return sum / (n * n) / (t.width * t.height)
    }

    @Test
    fun theLightBetweenNeighbouringLinesIsTheSame() {
        val face = javax.imageio.ImageIO.read(java.io.File("public/docs/assets/holder_dither/vermeer_face.jpg")).toImg()
        val t = transportDensity(face.toLinear().resize(160, 188))
        val bands = 40
        var worst = 0.0
        for (k in 0 until bands) {
            val x0 = 160.0 * k / bands
            val x1 = 160.0 * (k + 1) / bands
            val band = FLine().moveTo(x0, 0).lineTo(x1, 0).lineTo(x1, 188).lineTo(x0, 188).close().through(t)
            worst = max(worst, abs(lightInside(t, band) * bands - 1))
        }
        println("$bands bands across a face: the light in one is at most %.2f%% from its share".format(100 * worst))
        assertTrue(worst < 0.03)
    }

    @Test
    fun aCarriedLineStaysWithinItsTolerance() {
        val face = javax.imageio.ImageIO.read(java.io.File("public/docs/assets/holder_dither/vermeer_face.jpg")).toImg()
        val t = transportDensity(face.toLinear().resize(160, 188))
        for ((name, map) in listOf("all the way" to t, "half-way" to t.partWay(0.5), "back" to t.reversed())) for (tolerance in listOf(0.5, 0.05)) {
            var worst = 0.0
            var nodes = 0
            for (r in 0 until 24) {
                val y = (r + 0.5) * 188 / 24
                val line = FLine().moveTo(0, y).lineTo(160, y).through(map, tolerance)
                nodes += line.nodes.size
                val drawn = ArrayList<Pair<Double, Double>>()
                var from = line.nodes[0].to
                for (n in line.nodes.drop(1)) {
                    val c = n as FLine.CubicTo
                    for (k in 0 until 40) {
                        val u = k / 40.0
                        val v = 1 - u
                        fun at(a: Float, b: Float, d: Float, e: Float) = v * v * v * a + 3 * v * v * u * b + 3 * v * u * u * d + u * u * u * e
                        drawn += at(from.x, c.c1.x, c.c2.x, c.to.x) to at(from.y, c.c1.y, c.c2.y, c.to.y)
                    }
                    from = c.to
                }
                drawn += from.x.toDouble() to from.y.toDouble()
                var near = 0
                for (k in 0..4000) {
                    val p = MapPoint(160.0 * k / 4000, y).also { map.push(it) }
                    fun gap(i: Int): Double {
                        val (ax, ay) = drawn[i]
                        val (bx, by) = drawn[i + 1]
                        val d = (bx - ax) * (bx - ax) + (by - ay) * (by - ay)
                        val u = if (d == 0.0) 0.0 else (((p.x - ax) * (bx - ax) + (p.y - ay) * (by - ay)) / d).coerceIn(0.0, 1.0)
                        return hypot(p.x - ax - u * (bx - ax), p.y - ay - u * (by - ay))
                    }
                    var best = gap(near)
                    for (i in near..min(drawn.size - 2, near + 200)) gap(i).let { if (it < best) { best = it; near = i } }
                    worst = max(worst, best)
                }
            }
            println("$name, tolerance $tolerance: %.3f off at worst, $nodes nodes in 24 lines".format(worst))
            assertTrue(worst < 1.5 * tolerance, "$name: $worst")
        }
    }

    @Test
    fun aLineCarriesTheLightItCrossesOnlyIfItsWidthFollowsItsStretch() {
        // Lines of one width make a picture that is too flat, and lines that thin as they are stretched make the right one.
        val picture = Img.generate(64, 64) { x, y -> (1 + 0.9 * sin(x / 9.0) * sin(y / 11.0)).toFloat() }
        val t = transportDensity(picture)
        fun tone(width: (Double) -> Double): Img {
            val ink = FloatArray(16 * 16)
            for (line in 0 until 256) {
                val n = 4000
                for (k in 0 until n) {
                    val p = MapPoint((line + 0.5) / 4, (k + 0.5) * 64 / n, 0.0, 1.0).also { t.push(it) }
                    val speed = hypot(p.dx, p.dy)
                    val cell = (p.y / 4).toInt().coerceIn(0, 15) * 16 + (p.x / 4).toInt().coerceIn(0, 15)
                    ink[cell] += (speed * width(speed)).toFloat()
                }
            }
            val mean = ink.average().toFloat()
            return Img(16, 16, 1, FloatArray(256) { ink[it] / mean })
        }
        val want = t.density.resize(16, 16)
        fun off(got: Img) = kotlin.math.sqrt((0 until 256).sumOf { ((got.data[it] - want.data[it]) / want.data[it]).toDouble().let { e -> e * e } } / 256)
        val even = off(tone { 1.0 })
        val kept = off(tone { 1 / it })
        println("rms error in tone: one width %.1f%%, width over stretch %.1f%%".format(100 * even, 100 * kept))
        assertTrue(kept < 0.05 && even > 4 * kept)
    }

    @Test
    fun ruledLinesCarriedWithTheirInkDrawThePicture() {
        // Filled outlines, counted over cells four pixels across, against the light the picture has there.
        val picture = Img.generate(64, 64) { x, y -> (1 + 0.9 * sin(x / 9.0) * sin(y / 11.0)).toFloat() }
        val t = transportDensity(picture)
        val gap = 0.8
        val width = 0.3
        val rows = List(80) { FLine().moveTo(0, (it + 0.5) * gap).lineTo(64, (it + 0.5) * gap) }
        val inked = rows.inkThrough(t, width).map { Inside(it) }
        val n = 16
        val got = Img.generate(16, 16) { i, j ->
            var hits = 0
            for (b in 0 until 4 * n) for (a in 0 until 4 * n) if (inked.any { it.contains(4 * i + (a + 0.5) / n, 4 * j + (b + 0.5) / n) }) hits++
            hits / (16f * n * n)
        }
        val want = t.density.resize(16, 16)
        val off = got.data.indices.map { got.data[it] / (width / gap) / want.data[it] - 1 }
        println("ink against light, cell by cell: rms %.1f%%, all together %.2f%%".format(100 * kotlin.math.sqrt(off.sumOf { it * it } / off.size), 100 * (got.data.average() / (width / gap) - 1)))
        assertTrue(kotlin.math.sqrt(off.sumOf { it * it } / off.size) < 0.08)
        assertEquals(1.0, got.data.average() / (width / gap), 0.01)
    }
}
