package afield.geometry.spatial

import afield.math.linalg.Vec2
import afield.media.image.Img
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The shared repulsion relaxation: in the plane ([PlanePoints]), on a hand-written constraint, and as a stippler. */
class PointRelaxationTest {

    private fun meanSd(r: DoubleArray): Pair<Double, Double> {
        val v = r.filter { !it.isNaN() }
        val m = v.average()
        return m to sqrt(v.sumOf { (it - m) * (it - m) } / v.size)
    }

    /**
     * A constant spacing fills the rectangle with about area / (0.866 h²) points, evenly, off the
     * edges, from a start a third short. (Insert/fuse changes at most 5% a pass for at most 30 passes,
     * so a start much further off than about 4x does not get all the way.)
     */
    @Test
    fun uniformPlaneCountAndRegularity() {
        val h = 8.0
        val pts = PlanePoints(320.0, 240.0, spacing = { h }, initialCount = 900).relax(200)
        println("plane: " + pts.summary() + "; counts " + pts.countHistory.filterIndexed { i, _ -> i % 25 == 0 })
        val hex = 320.0 * 240.0 / (PointRelaxation.HEX_AREA * h * h)
        assertTrue(abs(pts.count - hex) / hex < 0.12, "count ${pts.count} within 12% of $hex from a start of 900")
        val (m, s) = meanSd(pts.spacingRatios())
        assertTrue(s / m < 0.1, "relative spread ${s / m}")
        assertTrue(m in 0.85..1.1, "mean nearest/h $m")
        val p = pts.points()
        assertTrue(p.all { it.x in 0f..320f && it.y in 0f..240f })
        // Mirrors keep points off the walls: almost none sit on an edge.
        val onEdge = p.count { min(min(it.x, 320f - it.x), min(it.y, 240f - it.y)) < 0.1 * h }
        assertTrue(onEdge < p.size / 50, "$onEdge of ${p.size} points sit on an edge")
    }

    /** Halving the spacing on one half gives about four times the points there. */
    @Test
    fun planeCountFollowsTheSpacingField() {
        val pts = PlanePoints(400.0, 200.0, spacing = { q -> if (q.x < 200) 6.0 else 12.0 }).relax(200)
        val p = pts.points()
        val fine = p.count { it.x < 190 }
        val coarse = p.count { it.x > 210 }
        println("plane graded: " + pts.summary() + "; fine $fine coarse $coarse ratio %.2f".format(fine.toDouble() / coarse))
        assertTrue(fine.toDouble() / coarse in 3.2..4.8, "ratio ${fine.toDouble() / coarse}")
    }

    /** The core works on any constraint: a unit sphere written as a three-line projection. */
    @Test
    fun aHandWrittenConstraintGetsTheSameRules() {
        val sphere = object : PointConstraint {
            override fun project(x: Double, y: Double, z: Double, scale: Double, out: DoubleArray): Boolean {
                val l = sqrt(x * x + y * y + z * z)
                if (l < 1e-12) return false
                out[0] = x / l; out[1] = y / l; out[2] = z / l
                return true
            }

            override fun normal(x: Double, y: Double, z: Double, scale: Double, out: DoubleArray) {
                project(x, y, z, scale, out)
            }
        }
        val h = 0.15
        val r = Random(3)
        val relax = PointRelaxation(sphere, { _, _, _ -> h }, r)
        repeat(150) { relax.add(r.nextDouble() - 0.5, r.nextDouble() - 0.5, r.nextDouble() - 0.5) }
        relax.markSeeded()
        relax.relax(250)
        val hex = 4 * PI / (PointRelaxation.HEX_AREA * h * h)
        val (m, s) = meanSd(relax.spacingRatios())
        println("core sphere: ${relax.count} points vs hex $hex; nearest/h %.3f sd %.3f".format(m, s))
        assertTrue(abs(relax.count - hex) / hex < 0.15, "count ${relax.count} vs $hex")
        assertTrue(s / m < 0.1, "spread ${s / m}")
        assertEquals(relax.count + 0, relax.countHistory.last())
    }

    /** The image chooses the count: a darker picture at the same hMin gets fewer dots, and a Lloyd polish keeps them. */
    @Test
    fun adaptiveStippleCountFollowsBrightness() {
        fun flat(v: Float) = Img(120, 90, 1, FloatArray(120 * 90) { v })
        val bright = flat(1f).stippleAdaptive(hMin = 4.0)
        val dim = flat(0.25f).stippleAdaptive(hMin = 4.0)
        println("adaptive stipple: bright ${bright.size}, quarter-bright ${dim.size}")
        // density ∝ brightness, so a quarter of the brightness wants a quarter of the dots
        assertTrue(dim.size.toDouble() / bright.size in 0.2..0.32, "ratio ${dim.size.toDouble() / bright.size}")
        val polished = flat(0.25f).stippleAdaptive(hMin = 4.0, lloyd = 10)
        assertEquals(dim.size, polished.size)
        assertTrue(polished.all { it.x in 0f..120f && it.y in 0f..90f })
    }

    /** A half-black image gets almost nothing in the black half: hMax there. */
    @Test
    fun imageSpacingClampsDarkToHMax() {
        val img = Img(100, 50, 1, FloatArray(100 * 50) { if (it % 100 < 50) 1f else 0f })
        val s = imageSpacing(img, hMin = 3.0, hMax = 30.0)
        assertEquals(3.0, s(Vec2(10f, 25f)), 1e-6)
        assertEquals(30.0, s(Vec2(90f, 25f)), 1e-6)
    }

    /** Stippler can start from given points and keeps their count; a wrong count is refused. */
    @Test
    fun stipplerStartsFromGivenPoints() {
        val img = Img(64, 64, 1, FloatArray(64 * 64) { 1f })
        val start = List(100) { Vec2((it % 10) * 6f + 3f, (it / 10) * 6f + 3f) }
        val s = Stippler(img, 100, initialPoints = start)
        assertEquals(start, s.points())
        s.relax(5)
        assertEquals(100, s.points().size)
        assertFailsWith<IllegalArgumentException> { Stippler(img, 99, initialPoints = start) }
    }
}
