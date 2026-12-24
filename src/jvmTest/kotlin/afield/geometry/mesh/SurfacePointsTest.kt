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

    /** On meshes: the hexagonal count, on the triangles, half a spacing off an open border, and across a crease. */
    @Test
    fun meshesTakeTheSameRelaxation() {
        val h = 0.1
        val cases = listOf(
            "sphere" to icosphereMesh(4),
            "torus" to marchingCubes(sdfTorus(1.0, 0.4), boundsAround(radius = 1.5), 40),
            "cube" to boxMesh(1.4, 1.4, 1.4),
            "open tube" to cylinderMesh(48, 0.5, 1.4, caps = false),
        )
        for ((name, mesh) in cases) {
            val pts = SurfacePoints(mesh, spacing = { h }).relax(200)
            val hex = mesh.surfaceArea() / (0.866 * h * h)
            println("mesh $name: " + pts.summary())
            assertTrue(abs(pts.count - hex) / hex < 0.05, "$name: count ${pts.count} within 5% of the hexagonal estimate $hex")
            assertTrue(pts.residuals().max() < 1e-5, "$name: on the mesh")
            val (m, s) = sd(pts.spacingRatios())
            // A point beside a cube's edge has its nearest neighbour round the corner, nearer than along the surface.
            assertTrue(s / m < if (name == "cube") 0.2 else 0.08, "$name: spread ${s / m}")
        }
        val tube = SurfacePoints(cases[3].second, spacing = { h }).relax(200).positions()
        val ends = tube.map { 0.7 - maxOf(abs(it.y), if (abs(it.y) > 0.5f) 0f else abs(it.z)) }
        assertTrue(ends.count { it < 0.1 * h } < tube.size / 50, "${ends.count { it < 0.1 * h }} of ${tube.size} points sit on the border")
    }

    /** From a third of the points, and with the spacing halved on one side: count and density follow, as on a field. */
    @Test
    fun meshCountConvergesAndFollowsH() {
        val torus = torusMesh(96, 48)
        val from = SurfacePoints(torus, spacing = { 0.08 }, initialCount = SurfacePoints(torus, spacing = { 0.08 }).predictedCount / 3).relax(300)
        assertTrue(abs(from.count - from.predictedCount) < 0.1 * from.predictedCount, from.summary())
        val pts = SurfacePoints(torus, spacing = { p -> if (p.x > 0) 0.05 else 0.1 }).relax(200).positions()
        val ratio = pts.count { it.x > 0.1f }.toDouble() / pts.count { it.x < -0.1f }
        println("mesh torus graded: ratio %.2f; from a third: ".format(ratio) + from.summary())
        assertTrue(ratio in 3.0..5.0, "density ratio $ratio near 4")
    }

    /** A normal is a face's own up to the crease, the average of the two on it, and smooth on a curve. */
    @Test
    fun meshNormalsRespectCreases() {
        val cube = MeshSurface(boxMesh())
        val n = DoubleArray(3)
        cube.normal(0.5, 0.45, 0.1, 0.1, n)
        assertTrue(abs(n[0] - 1) < 1e-6, "face normal ${n.toList()}")
        cube.normal(0.5, 0.5, 0.1, 0.1, n)
        assertTrue(abs(n[0] - sqrt(0.5)) < 1e-6 && abs(n[1] - sqrt(0.5)) < 1e-6, "edge normal ${n.toList()}")
        for ((p, q) in SurfacePoints(icosphereMesh(3), spacing = { 0.2 }).relax(20).let { it.positions() zip it.normals() }) {
            assertTrue(Vec3(p).normalize().dot(q) > 0.999f, "sphere normal $q at $p")
        }
    }
}
