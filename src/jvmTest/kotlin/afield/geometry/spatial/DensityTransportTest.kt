package afield.geometry.spatial

import afield.media.image.Img
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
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
}
