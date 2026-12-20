package afield.geometry.mesh

import afield.math.linalg.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertTrue

/** [SurfacePoints] on a sphere and a torus: on the surface, evenly spaced, and as many as h asks for. */
class SurfacePointsTest {

    private fun sd(r: DoubleArray): Pair<Double, Double> {
        val v = r.filter { !it.isNaN() }
        val m = v.average()
        return m to sqrt(v.sumOf { (it - m) * (it - m) } / v.size)
    }

    /** Points sit on the sphere and their nearest-neighbour distance is within a few percent of h everywhere. */
    @Test
    fun uniformSphereIsOnTheSurfaceAndRegular() {
        val h = 0.15
        val pts = SurfacePoints(sdfSphere(1.0), boundsAround(radius = 1.3), spacing = { h })
        val (m0, s0) = sd(pts.spacingRatios())
        pts.relax(150)
        println("sphere: seeded nearest/h mean %.3f sd %.3f; ".format(m0, s0) + pts.summary())
        val (m, s) = sd(pts.spacingRatios())
        assertTrue(pts.residuals().max() < 1e-3, "every point within 1e-3 of the sphere")
        for (p in pts.positions()) assertTrue(abs(p.length() - 1f) < 1e-3f)
        assertTrue(s / m < 0.08, "relative nearest-neighbour spread ${s / m} below 8%")
        assertTrue(s < s0 / 3, "relaxing cut the spread from $s0 to $s")
        assertTrue(m in 0.85..1.15, "nearest neighbour is about h: mean ratio $m")
        val hex = 4 * PI / (0.866 * h * h)
        assertTrue(abs(pts.count - hex) / hex < 0.15, "count ${pts.count} within 15% of the hexagonal estimate $hex")
    }

    /** Starting with a third of the points, insert/fuse brings the count to within 15% of the estimate. */
    @Test
    fun countConvergesFromAWrongStart() {
        val h = 0.12
        val torus = sdfTorus(1.0, 0.4)
        val pts = SurfacePoints(torus, boundsAround(radius = 1.6), spacing = { h }, initialCount = 300)
        pts.relax(300)
        val hex = 4 * PI * PI * 1.0 * 0.4 / (0.866 * h * h)
        println("torus from 300: " + pts.summary() + "; hex area estimate %.0f; counts ".format(hex) + pts.countHistory.filterIndexed { i, _ -> i % 25 == 0 })
        assertTrue(abs(pts.count - hex) / hex < 0.15, "count ${pts.count} vs $hex")
        val tail = pts.countHistory.takeLast(40)
        assertTrue(tail.max() - tail.min() <= pts.count * 0.03, "count has settled: last 40 ${tail.min()}..${tail.max()}")
        val (m, s) = sd(pts.spacingRatios())
        assertTrue(s / m < 0.12, "torus spread ${s / m}")
    }

    /** A spacing that halves on one side of the torus gives about four times the density there. */
    @Test
    fun adaptiveCountFollowsH() {
        val torus = sdfTorus(1.0, 0.4)
        val spacing: (Vec3) -> Double = { p -> if (p.x > 0) 0.08 else 0.16 }
        val pts = SurfacePoints(torus, boundsAround(radius = 1.6), spacing = spacing)
        pts.relax(200)
        val pos = pts.positions()
        val fine = pos.count { it.x > 0.1f }
        val coarse = pos.count { it.x < -0.1f }
        println("adaptive torus: " + pts.summary() + "; fine side $fine, coarse side $coarse, ratio %.2f".format(fine.toDouble() / coarse))
        assertTrue(fine.toDouble() / coarse in 3.0..5.0, "density ratio ${fine.toDouble() / coarse} near 4")
        val ratios = pts.spacingRatios()
        val inFine = pos.indices.filter { pos[it].x > 0.3f }.map { ratios[it] }
        val inCoarse = pos.indices.filter { pos[it].x < -0.3f }.map { ratios[it] }
        assertTrue(abs(inFine.average() - inCoarse.average()) < 0.15, "nearest/h is the same on both sides")
    }

    /**
     * curvatureSpacing on a sphere of radius 0.5 is 1 / (sharpness · √2 / 0.5) clamped; gradedSpacing
     * keeps the minimum and never changes faster than its slope between grid neighbours.
     */
    @Test
    fun spacingHelpers() {
        val ball = sdfSphere(0.5)
        val raw = curvatureSpacing(ball, hMin = 0.01, hMax = 1.0, sharpness = 2.0)
        val expected = 1.0 / (2.0 * sqrt(2.0) / 0.5)
        val onSurface = raw(Vec3(0.5f, 0f, 0f))
        assertTrue(abs(onSurface - expected) / expected < 0.05, "curvature spacing $onSurface vs $expected")

        val bounds = boundsAround(radius = 1.0)
        val step: (Vec3) -> Double = { p -> if (p.x > 0) 0.02 else 0.2 }
        val graded = gradedSpacing(step, bounds, slope = 0.3, resolution = 41)
        assertTrue(graded(Vec3(0.5f, 0f, 0f)) < 0.021, "the small side is kept")
        // 0.05 into the large side: at most 0.02 + 0.3 · (0.05 + one cell) away from the small value.
        val near = graded(Vec3(-0.05f, 0f, 0f))
        assertTrue(near < 0.02 + 0.3 * (0.05 + 0.05) + 1e-3, "graded band, got $near")
        assertTrue(graded(Vec3(-0.9f, 0f, 0f)) > near, "grows away from the step")
    }
}
