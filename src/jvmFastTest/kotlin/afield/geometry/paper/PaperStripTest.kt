package afield.geometry.paper

import afield.math.linalg.Vec3
import afield.math.linalg.vec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PaperStripTest {

    private fun dist(p: Vec3, q: Vec3) =
        sqrt(((p.x - q.x) * (p.x - q.x) + (p.y - q.y) * (p.y - q.y) + (p.z - q.z) * (p.z - q.z)).toDouble())

    /** Every panel edge, as (3D length, flat length). */
    private fun edgePairs(strip: PaperStrip, flat: PaperPattern): List<Pair<Double, Double>> {
        val out = mutableListOf<Pair<Double, Double>>()
        for ((ai, bj) in strip.rulings) out += dist(strip.a[ai], strip.b[bj]) to dist(flat.pointA(ai), flat.pointB(bj))
        for (i in 0 until strip.a.size - 1) out += dist(strip.a[i], strip.a[i + 1]) to dist(flat.pointA(i), flat.pointA(i + 1))
        for (j in 0 until strip.b.size - 1) out += dist(strip.b[j], strip.b[j + 1]) to dist(flat.pointB(j), flat.pointB(j + 1))
        return out
    }

    private fun twistedRails(): Pair<List<Vec3>, List<Vec3>> {
        // a saddle-like strip: one rail a planar S, the other lifted and twisted
        val a = (0 until 30).map { val t = it / 29.0; vec(t * 200, 30 * sin(t * PI * 2), 0.0) }
        val b = (0 until 24).map { val t = it / 23.0; vec(t * 210 - 5, 60 + 20 * cos(t * PI), 40 * sin(t * PI)) }
        return a to b
    }

    @Test fun unfoldingKeepsEveryEdgeLengthAndTheArea() {
        val (a, b) = twistedRails()
        val strip = PaperStrip.between(a, b)
        val flat = strip.unfold()
        for ((l3, l2) in edgePairs(strip, flat)) assertEquals(l3, l2, 1e-3 * (1 + l3), "edge length")
        assertEquals(strip.area(), flat.area(), 1e-4 * strip.area(), "area")
        // the panels' flat windings are all positive: no panel flips over in the pattern
        for (k in strip.panels.indices) {
            val p = strip.panels[k]
            val (x, y, z) = if (p.alongA) Triple(flat.pointA(p.i), flat.pointA(p.i + 1), flat.pointB(p.j))
            else Triple(flat.pointA(p.i), flat.pointB(p.j + 1), flat.pointB(p.j))
            val cross = (y.x - x.x) * (z.y - x.y) - (y.y - x.y) * (z.x - x.x)
            assertTrue(cross > -1e-6, "panel $k winds negative")
        }
    }

    @Test fun aCylinderUnfoldsToItsRectangle() {
        val r = 50.0
        val h = 80.0
        val sweep = PI
        val n = 33
        val (a, b) = PaperStrip.cylinderRails(r, h, sweep, n)
        val strip = PaperStrip.between(a, b)
        // the straight generators bend the paper without creasing it: all fold angles small
        assertTrue((1 until strip.rulings.size - 1).all { abs(strip.foldAngle(it)) < sweep / (n - 1) + 1e-6 })
        val flat = strip.unfold()
        val chord = 2 * r * sin(sweep / (n - 1) / 2) * (n - 1)
        // rail a lands on a straight line of length = the polygon's perimeter, rail b parallel at distance h
        for (i in 0 until n) {
            assertEquals(chord * i / (n - 1), dist(flat.pointA(0), flat.pointA(i)), 1e-3)
            assertEquals(h, dist(flat.pointA(i), flat.pointB(i)), 1e-3)
        }
        val (w, hh) = flat.size()
        assertEquals(chord, w, 1e-3)
        assertEquals(h, hh, 1e-3)
        // and the polygon's perimeter is within 0.2% of the analytic arc r × sweep
        assertEquals(r * sweep, w, 2e-3 * r * sweep)
    }

    @Test fun aConeUnfoldsToItsAnnularSector() {
        val r0 = 60.0
        val r1 = 20.0
        val h = 50.0
        val sweep = 1.5 * PI
        val n = 49
        val (a, b) = PaperStrip.coneRails(r0, r1, h, sweep, n)
        val flat = PaperStrip.between(a, b).unfold()
        val slant = hypot(r0 - r1, h)
        val l0 = slant * r0 / (r0 - r1)          // apex to the bottom rail along a generator
        val l1 = l0 - slant
        // the apex: extend the first generator past its top by l1
        val p0 = flat.pointA(0)
        val q0 = flat.pointB(0)
        val ux = (q0.x - p0.x) / slant
        val uy = (q0.y - p0.y) / slant
        val apex = vec(p0.x + ux * l0, p0.y + uy * l0, 0.0)
        for (i in 0 until n) {
            assertEquals(l0, dist(apex, flat.pointA(i)), 5e-3, "bottom rail radius at $i")
            assertEquals(l1, dist(apex, flat.pointB(i)), 5e-3, "top rail radius at $i")
        }
        // the sector's angle is the analytic sweep × r0 / l0, up to the chord/arc difference
        fun ang(v: Vec3) = kotlin.math.atan2((v.y - apex.y).toDouble(), (v.x - apex.x).toDouble())
        var sector = abs(ang(flat.pointA(n - 1)) - ang(flat.pointA(0)))
        if (sector > PI) sector = 2 * PI - sector
        assertEquals(sweep * r0 / l0, sector, 2e-3 * sweep)
    }

    @Test fun theRulingsChosenBendLessThanAFan() {
        val (a, b) = PaperStrip.cylinderRails(50.0, 80.0, PI, 21)
        val best = PaperStrip.between(a, b)
        // a fan: all of rail a first, then all of rail b
        val fan = PaperStrip(a, b, List(a.size - 1) { true } + List(b.size - 1) { false })
        assertTrue(best.bendingEnergy() < 0.1 * fan.bendingEnergy(), "${best.bendingEnergy()} vs ${fan.bendingEnergy()}")
    }

    @Test fun theSvgHasTheOutlineAndEveryInteriorRuling() {
        val (a, b) = PaperStrip.coneRails(60.0, 20.0, 50.0, PI, 9)
        val strip = PaperStrip.between(a, b)
        val svg = strip.unfold().toSvg()
        assertEquals(1, Regex("<polygon").findAll(svg).count())
        assertEquals(strip.rulings.size - 2, Regex("<line ").findAll(svg).count())
    }
}
