package afield.geometry.kinematics

import afield.geometry.path.FLine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LinkageSearchTest {
    private fun drawn(n: Int, at: (Double) -> Pair<Double, Double>) = FLine().also { f ->
        for (i in 0 until n) at(2 * PI * i / n).let { (x, y) -> if (i == 0) f.moveTo(x, y) else f.lineTo(x, y) }
        f.close()
    }

    /** The largest distance from either curve to the other, as a fraction of the first one's size, measured outside the search. */
    private fun apart(a: FLine, b: FLine): Double {
        val p = a.sampleByNumber(1500)
        val q = b.sampleByNumber(1500)
        fun far(u: List<afield.math.linalg.Vec3>, v: List<afield.math.linalg.Vec3>) =
            u.maxOf { s -> v.minOf { t -> hypot((s.x - t.x).toDouble(), (s.y - t.y).toDouble()) } }
        val r = a.fast2DBounds()
        return max(far(p, q), far(q, p)) / max(r.w, r.h)
    }

    private fun machine(random: Random): Linkage {
        while (true) {
            val (g, r, c, f) = List(4) { exp(ln(5.0) * random.nextDouble()) }
            val s = listOf(g, r, c, f).sorted()
            if (s[0] + s[3] > 0.95 * (s[1] + s[2]) || s[0] != r) continue
            return linkage {
                ground("O", 0, 0); ground("C", 40 * g, 0)
                crank("A", about = "O", length = 40 * r)
                joint("B", "A" to 40 * c, "C" to 40 * f)
                pen("P", on = "A" to "B", along = 2 * random.nextDouble() - 0.5, off = 2 * random.nextDouble() - 1)
            }
        }
    }

    @Test
    fun aCurveMadeByAMachineIsDrawnAgain() {
        val random = Random(11)
        val errors = List(12) { k ->
            val curve = machine(random).trace("P")
            val fit = LinkageSearch(curve, seed = 1).run(steps = 150)
            val e = apart(curve, fit.machine.trace("P"))
            println("known machine $k: search error ${fit.error}, worst ${fit.worst}, measured outside $e")
            e
        }
        println("within 0.1%: ${errors.count { it < 0.001 }}, within 1%: ${errors.count { it < 0.01 }} of ${errors.size}")
        assertTrue(errors.count { it < 0.01 } >= 10, "$errors")
    }

    @Test
    fun aHandDrawnCurveIsMatchedAsWellAsItCanBe() {
        val bean = drawn(90) { a -> (100 + 14 * cos(2 * a)) * cos(a) + 3 * sin(7 * a) to (60 + 22 * sin(a)) * sin(a) + 25 * cos(2 * a) }
        val star = drawn(10) { a -> (if (Math.round(a / (PI / 5)) % 2 == 0L) 100.0 else 42.0).let { it * sin(a) to -it * cos(a) } }
        for ((name, curve, most) in listOf(Triple("bean", bean, 0.03), Triple("star", star, 0.2))) {
            val fit = LinkageSearch(curve).run(steps = 200)
            println("$name: ${fit.error} worst ${fit.worst}")
            assertTrue(fit.error < most, "$name ${fit.error}")
            if (name == "star") assertTrue(fit.error > 0.02, "a four-bar cannot draw a star, but reports ${fit.error}")
            // What it reports is what its machine draws.
            assertEquals(fit.worst, apart(curve, fit.machine.trace("P")), 0.02)
            assertTrue(fit.machine.turnsFully)
        }
    }

    /** A machine that whipped far away between two samples of its curve would pass the search's own measure and fail this one. */
    @Test
    fun aSquaresMachineHasNoSpikes() {
        val square = FLine().moveTo(-42, -42).lineTo(42, -42).lineTo(42, 42).lineTo(-42, 42).close()
        for (seed in 1..4) {
            val fit = LinkageSearch(square, seed).run(steps = 60)
            println("square $seed: ${fit.error} worst ${fit.worst}")
            assertEquals(fit.worst, apart(square, fit.machine.trace("P")), 0.03)
        }
    }

    @Test
    fun aMachineStaysOnThePageWhenAsked() {
        val page = afield.app.protocol.Rect(-150.0, -110.0, 300.0, 220.0)
        val curve = drawn(80) { a -> 60 * cos(a) + 8 * cos(2 * a) to 40 * sin(a) + 20 * cos(2 * a) }
        val fit = LinkageSearch(curve, within = page).run(steps = 80)
        println("on the page: ${fit.error}")
        assertTrue(fit.error < 0.04)
        for (pose in fit.machine.poses(360)) for (n in listOf("O", "C", "A", "B")) {
            assertTrue(pose.x(n) in -151.0..151.0 && pose.y(n) in -111.0..111.0, "$n is at ${pose[n]}")
        }
    }

    @Test
    fun aSearchRepeatsAndOnlyImproves() {
        val curve = drawn(60) { a -> 90 * cos(a) to 40 * sin(a) + 12 * cos(2 * a) }
        val a = LinkageSearch(curve, seed = 3)
        val b = LinkageSearch(curve, seed = 3)
        var before = Double.MAX_VALUE
        repeat(20) {
            a.step(); b.step()
            assertEquals(a.best.error, b.best.error)
            assertTrue(a.best.error <= before)
            before = a.best.error
        }
        assertEquals(6000, a.tried)
        val fits = a.fits(4)
        assertEquals(4, fits.size)
        assertTrue(fits.zipWithNext().all { (x, y) -> x.error <= y.error })
        assertTrue(a.polished > 0 && abs(a.size - 180) < 1)
    }
}
