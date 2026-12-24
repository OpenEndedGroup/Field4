package afield.geometry.mesh

import afield.geometry.spatial.PointRelaxation
import afield.math.linalg.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [remesh]: better triangles, the same surface, the same topology, and creases and borders where they were. */
class MeshRemeshTest {

    private val blob = marchingCubes(
        sdfSmoothUnion(sdfSphere(0.7, Vec3(-0.4f, 0f, 0f)), sdfTorus(0.7, 0.25, Vec3(0.5f, 0.1f, 0f)), 0.2),
        boundsAround(radius = 1.6),
        48,
    )

    private fun hexCount(area: Double, h: Double) = area / (PointRelaxation.HEX_AREA * h * h)

    /** The surface is the same one: closed, oriented, with the same Euler characteristic and pieces. */
    private fun assertSameTopology(before: TriMesh, after: TriMesh, name: String) {
        val a = before.surfaceTopology()
        val b = after.topology()
        assertTrue(b.isManifold, "$name: manifold, got $b")
        assertTrue(b.isConsistentlyOriented, "$name: consistently wound")
        assertEquals(a.eulerCharacteristic, b.eulerCharacteristic, "$name: Euler characteristic")
        assertEquals(a.componentCount, b.componentCount, "$name: components")
        assertEquals(a.boundaryLoops.size, b.boundaryLoops.size, "$name: borders")
        assertTrue(after.isFinite(), "$name: finite")
    }

    /**
     * Four closed meshes whose smallest angles run from 0.1 to 6 degrees come back closed, with none under
     * 30, near the hexagonal count, and within an eighth of the spacing of where they were.
     */
    @Test
    fun badTrianglesBecomeGoodOnesAndTheSurfaceStays() {
        val cases = listOf(
            Triple("marched blob", blob, 0.08),
            Triple("marched torus", marchingCubes(sdfTorus(1.0, 0.4), boundsAround(radius = 1.5), 40), 0.1),
            Triple("cylinder with caps", cylinderMesh(48, 0.5, 1.0), 0.08),
            Triple("uv sphere", uvSphereMesh(64, 32), 0.1),
        )
        for ((name, mesh, h) in cases) {
            val out = mesh.remesh(h)
            val before = mesh.quality()
            val after = out.quality()
            val moved = maxDeviation(mesh, out)
            val hex = hexCount(mesh.surfaceArea(), h)
            println(
                "remesh %-19s %5d -> %4d triangles; smallest angle %.2f -> %.1f, mean smallest %.1f -> %.1f; moved %.4f (%.2f h); vertices/hex %.3f"
                    .format(name, mesh.triangleCount, out.triangleCount, before.minAngleDegrees, after.minAngleDegrees,
                        before.meanMinAngleDegrees, after.meanMinAngleDegrees, moved, moved / h, out.vertexCount / hex),
            )
            assertSameTopology(mesh, out, name)
            assertTrue(out.isWatertight(), "$name stays closed")
            assertTrue(before.minAngleDegrees < 6, "$name starts bad")
            assertTrue(after.minAngleDegrees > 30, "$name smallest angle ${after.minAngleDegrees}")
            assertTrue(after.meanMinAngleDegrees > 51, "$name mean smallest angle ${after.meanMinAngleDegrees}")
            assertTrue(moved < 0.12 * h, "$name moved $moved at spacing $h")
            assertEquals(1.0, out.vertexCount / hex, 0.1, "$name vertex count against the hexagonal estimate")
            assertEquals(1.0, out.meanEdgeLength() / h, 0.05, "$name mean edge over the spacing")
        }
    }

    /** A cube keeps its corners exactly, its edges straight, and so its volume and its flat faces. */
    @Test
    fun sharpEdgesAndCornersStay() {
        val out = boxMesh().remesh(0.13)
        assertSameTopology(boxMesh(), out, "cube")
        assertEquals(1.0, out.signedVolume(), 1e-5)
        assertEquals(0.0, maxDeviation(boxMesh(), out), 1e-6)
        for (x in listOf(-0.5f, 0.5f)) for (y in listOf(-0.5f, 0.5f)) for (z in listOf(-0.5f, 0.5f)) {
            assertTrue(out.vertices().any { it.distance(Vec3(x, y, z)) < 1e-6f }, "corner $x $y $z is still a vertex")
        }
        assertTrue(out.quality().minAngleDegrees > 25, "${out.quality()}")

        // With no creases kept the same call rounds them.
        val round = boxMesh().remesh(0.13, creaseAngleDegrees = 180.0)
        assertTrue(round.signedVolume() < 0.995, "rounded volume ${round.signedVolume()}")
        assertSameTopology(boxMesh(), round, "rounded cube")
    }

    /** An open sheet keeps its border: the same outline, the same area, one hole-free disc. */
    @Test
    fun openBordersStay() {
        val sheet = planeMesh(2, 2)
        val out = sheet.remesh(0.06)
        assertSameTopology(sheet, out, "sheet")
        assertEquals(sheet.surfaceArea(), out.surfaceArea(), 1e-5)
        assertTrue(out.quality().minAngleDegrees > 30, "${out.quality()}")

        val tube = cylinderMesh(48, 0.5, 1.0, caps = false)
        val even = tube.remesh(0.08)
        val alongY = tube.vertices().all { abs(abs(it.y) - 0.5f) < 1e-6f }
        assertSameTopology(tube, even, "open tube")
        assertEquals(2, even.boundaryLoops().size)
        for ((a, _) in even.topology().boundaryEdges) {
            val p = even.position(a)
            assertEquals(0.5, abs(if (alongY) p.y else p.z).toDouble(), 1e-5, "a border vertex left its rim")
        }
        assertTrue(maxDeviation(tube, even) < 0.12 * 0.08)
    }

    /** With a curvature spacing the triangles are smaller round the tube's inside, and still good. */
    @Test
    fun aSpacingFieldGradesTheTriangles() {
        val torus = marchingCubes(sdfTorus(1.0, 0.4), boundsAround(radius = 1.5), 40)
        val spacing = { p: Vec3 -> 0.05 + 0.1 * ((p.x + 1.4) / 2.8).coerceIn(0.0, 1.0) }
        val out = torus.remesh(spacing)
        assertSameTopology(torus, out, "graded torus")
        val ratios = out.topology().edges.map { (a, b) -> out.position(a).distance(out.position(b)) / (0.5 * (spacing(out.position(a)) + spacing(out.position(b)))) }
        println("graded torus: ${out.triangleCount} triangles, edge/h mean %.3f in %.2f..%.2f; ${out.quality()}".format(ratios.average(), ratios.min(), ratios.max()))
        assertEquals(1.0, ratios.average(), 0.07)
        assertTrue(ratios.min() > 0.5 && ratios.max() < 1.6, "edges ${ratios.min()}..${ratios.max()} of the spacing")
        assertTrue(out.quality().minAngleDegrees > 28, "${out.quality()}")

        // curvatureSpacing on a sphere of radius r is 1 / (sharpness √2 / r), and hMax on a cube, whose creases are not bends.
        val ball = icosphereMesh(4, 0.5).curvatureSpacing(hMin = 0.01, hMax = 1.0, sharpness = 2.0)
        assertEquals(0.5 / (2 * sqrt(2.0)), ball(Vec3(0.5f, 0f, 0f)), 0.01)
        assertEquals(0.3, boxMesh().curvatureSpacing(0.01, 0.3)(Vec3(0.5f, 0.5f, 0.1f)), 1e-9)
    }

    /** Twelve random unions, cuts and blends, marched: whatever the triangles, the topology never changes. */
    @Test
    fun topologySurvivesRandomShapes() {
        val random = Random(7)
        fun at(size: Double) = Vec3(
            ((random.nextDouble() - 0.5) * size).toFloat(),
            ((random.nextDouble() - 0.5) * size).toFloat(),
            ((random.nextDouble() - 0.5) * size).toFloat(),
        )
        var small = 0
        var all = 0
        repeat(12) { i ->
            var field: ScalarField3D = sdfSphere(0.3 + 0.3 * random.nextDouble(), at(1.0))
            repeat(4) {
                val next: ScalarField3D = when (random.nextInt(4)) {
                    0 -> sdfTorus(0.5, 0.1 + 0.1 * random.nextDouble(), at(1.0))
                    1 -> sdfBox(Vec3(0.5f, 0.7f, 0.4f), at(1.0))
                    2 -> sdfCylinder(0.2, 1.2, at(0.8))
                    else -> sdfSphere(0.4, at(1.0))
                }
                field = when (random.nextInt(3)) {
                    0 -> sdfUnion(field, next)
                    1 -> sdfSubtract(field, next)
                    else -> sdfSmoothUnion(field, next, 0.15)
                }
            }
            val mesh = marchingCubes(field, boundsAround(radius = 1.6), 40)
            val h = 0.05 + 0.15 * random.nextDouble()
            val out = mesh.remesh(h)
            assertSameTopology(mesh, out, "shape $i at $h")
            assertEquals(0, out.quality().degenerateCount, "shape $i")
            small += (0 until out.triangleCount).count { smallestAngle(out, it) < 15 }
            all += out.triangleCount
        }
        println("random shapes: $small of $all triangles under 15 degrees")
        assertTrue(small < all / 50, "$small of $all triangles under 15 degrees")
    }

    private fun smallestAngle(m: TriMesh, t: Int): Double {
        val (a, b, c) = m.triangle(t)
        return minOf(
            angleBetweenDegrees(Vec3(b).sub(a), Vec3(c).sub(a)),
            angleBetweenDegrees(Vec3(a).sub(b), Vec3(c).sub(b)),
            angleBetweenDegrees(Vec3(a).sub(c), Vec3(b).sub(c)),
        )
    }

    /** The two skins of a shell a tenth of the spacing thick stay on their own sides. */
    @Test
    fun thinWallsDoNotSwapSides() {
        val shell = icosphereMesh(4, 1.0) + icosphereMesh(4, 0.95).flipped()
        val out = shell.remesh(0.5)
        assertSameTopology(shell, out, "shell")
        val radii = out.topology().components.map { c -> c.map { out.position(it).length() } }
        for (r in radii) assertTrue(r.max() - r.min() < 0.01f, "one skin runs from ${r.min()} to ${r.max()}")
    }

    /** Heat-method distances from the pole of a marched sphere, against the great-circle distance. */
    @Test
    fun geodesicsImproveOnTheResult() {
        val rough = marchingCubes(sdfSphere(1.0), boundsAround(radius = 1.3), 30).weld(1e-6)
        val even = rough.remesh(rough.meanEdgeLength() * 1.2)
        fun error(m: TriMesh): Double {
            val pole = m.nearestVertex(0, 1, 0)
            val p = m.position(pole).normalize()
            val d = m.geodesicDistance(pole)
            return sqrt((0 until m.vertexCount).sumOf { v ->
                val exact = acos(p.dot(m.position(v).normalize()).toDouble().coerceIn(-1.0, 1.0))
                (d[v] - exact) * (d[v] - exact)
            } / m.vertexCount)
        }
        val before = error(rough)
        val after = error(even)
        fun negative(m: TriMesh) = m.topology().cotangentWeights().count { it < 0 }
        println("geodesic rms error: ${rough.vertexCount} vertices %.4f -> ${even.vertexCount} vertices %.4f; negative cotangent weights ${negative(rough)} -> ${negative(even)}".format(before, after))
        assertTrue(after < before, "rms error $before -> $after")
        assertEquals(0, negative(even), "no negative cotangent weights")
    }

    /** Colours follow the surface, flat-shaded copies included, and so do texture coordinates until they have a seam. */
    @Test
    fun coloursAndSeamlessTextureStay() {
        val sheet = heightfieldMesh(30, 30, 2.0, 2.0) { x, z -> 0.2f * x * z }.let { m ->
            TriMesh(m.positions, m.indices, null, FloatArray(2 * m.vertexCount) { m.positions[3 * (it / 2) + 2 * (it % 2)] }, null)
        }
        fun painted(p: Vec3) = Vec3(0.5f + 0.4f * p.x, 0.5f - 0.4f * p.z, 0.25f)
        for ((name, mesh) in listOf("shared" to sheet, "flat-shaded" to sheet.flatShaded())) {
            val out = mesh.coloredBy(::painted).remesh(0.11)
            val colors = assertNotNull(out.colors, name)
            val uvs = assertNotNull(out.uvs, name)
            for (v in 0 until out.vertexCount) {
                val want = painted(out.position(v))
                for ((k, w) in listOf(want.x, want.y, want.z).withIndex()) assertEquals(w, colors[3 * v + k], 1e-4f, "$name colour")
                assertEquals(out.x(v), uvs[2 * v], 1e-4f, "$name u")
                assertEquals(out.z(v), uvs[2 * v + 1], 1e-4f, "$name v")
            }
        }
        // Two copies of the sheet's middle line, with different coordinates either side of it: a seam.
        fun left(t: Int) = sheet.x(sheet.ia(t)) + sheet.x(sheet.ib(t)) + sheet.x(sheet.ic(t)) < 0
        val halves = sheet.filterTriangles { left(it) } + sheet.filterTriangles { !left(it) }
        val shifted = TriMesh(halves.positions, halves.indices, null, FloatArray(2 * halves.vertexCount) { halves.uvs!![it] + if (it >= halves.vertexCount) 5f else 0f })
        assertNotNull(shifted.uvs)
        assertNull(shifted.remesh(0.2).uvs, "a seam cannot be kept")
    }

    /** The spacing at a drilled hole is the one its radius asks for, though the flat face it is cut in meets it there. */
    @Test
    fun aDrilledHoleIsABend() {
        // A square plate with a 48-sided hole: two flat rings and two walls.
        val n = 48
        val plate = triMesh {
            fun ring(radius: (Double) -> Double, y: Double) = (0 until n).map { i ->
                val a = 2 * PI * i / n
                vertex(radius(a) * cos(a), y, radius(a) * sin(a))
            }
            val square = { a: Double -> 2 / max(abs(cos(a)), abs(sin(a))) }
            val round = { _: Double -> 0.5 }
            val rings = listOf(ring(round, 0.0), ring(square, 0.0), ring(square, 0.3), ring(round, 0.3))
            for (r in 0..3) for (i in 0 until n) {
                val j = (i + 1) % n
                val next = rings[(r + 1) % 4]
                quad(rings[r][i], next[i], next[j], rings[r][j])
            }
        }
        val spacing = plate.curvatureSpacing(hMin = 0.01, hMax = 1.0, sharpness = 4.0)
        assertEquals(0.5 / 4, spacing(Vec3(0.5f, 0f, 0f)), 0.01, "at the rim")
        assertEquals(0.5 / 4, spacing(Vec3(0.5f, 0.15f, 0f)), 0.01, "on the wall")
        assertTrue(spacing(Vec3(1.9f, 0f, 1.9f)) > 0.3, "on the flat")
    }

    /** A flat-shaded mesh is welded first; a surface that is not manifold is refused, with the reason. */
    @Test
    fun weldsItsInputAndRefusesWhatItCannotDo() {
        val whole = icosphereMesh(3)
        assertEquals(whole.remesh(0.2).triangleCount, whole.flatShaded().remesh(0.2).triangleCount, 12)
        assertTrue(TriMesh.empty.remesh(0.1).isEmpty)

        val pair = triMesh {
            val a = vertex(0, 0, 0)
            val b = vertex(1, 0, 0)
            for ((y, z) in listOf(1 to 0, -1 to 0, 0 to 1)) triangle(a, b, vertex(0.5, y, z))
        }
        val refused = assertFailsWith<IllegalArgumentException> { pair.remesh(0.1) }
        assertTrue("1 edge" in refused.message!!, refused.message!!)
        assertFailsWith<IllegalArgumentException> { whole.remesh(0.0) }
    }

    private fun assertEquals(expected: Int, actual: Int, within: Int) =
        assertTrue(abs(expected - actual) <= within, "$actual within $within of $expected")
}
