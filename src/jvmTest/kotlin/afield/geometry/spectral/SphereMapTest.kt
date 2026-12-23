package afield.geometry.spectral

import afield.geometry.mesh.barycentricVertexAreas
import afield.geometry.mesh.boxMesh
import afield.geometry.mesh.capsuleMesh
import afield.geometry.mesh.decimate
import afield.geometry.mesh.fillHoles
import afield.geometry.mesh.icosphereMesh
import afield.geometry.mesh.loopSubdivide
import afield.geometry.mesh.normalized
import afield.geometry.mesh.repaired
import afield.geometry.mesh.torusMesh
import afield.graphics.scene.meshFromAnyFile
import afield.math.linalg.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SphereMapTest {
    private fun bunny() = meshFromAnyFile("public/docs/assets/spectral_geometry/bun_zipper.ply")
        .repaired().normalized(2.0).decimate(3200).repaired().fillHoles().mesh

    private fun assertOneToOne(name: String, map: SphereMap) {
        assertEquals(0, map.flippedTriangles, "$name has flipped triangles")
        assertEquals(1.0, map.coverage, 1e-9, "$name covers the sphere more or less than once")
    }

    @Test
    fun mapsAreOneToOneAndSpreadingAreaEvensThemOut() {
        val shapes = mapOf(
            "sphere" to icosphereMesh(3),
            "long ellipsoid" to icosphereMesh(3).scaled(1, 0.4, 3),
            "box" to boxMesh(1, 2, 3).repaired().loopSubdivide(3),
            "capsule" to capsuleMesh(height = 3.0).repaired(),
            "inside-out sphere" to icosphereMesh(2).flipped(),
            "bunny" to bunny(),
        )
        for ((name, mesh) in shapes) {
            val conformal = mesh.sphereMap()
            assertOneToOne("$name, conformal", conformal)
            val area = mesh.barycentricVertexAreas()
            fun unevenness(map: SphereMap): Double {
                val logs = map.areaDistortion()
                return sqrt(logs.indices.sumOf { area[it] * logs[it] * logs[it] } / area.sum())
            }
            var previous = unevenness(conformal)
            for (weight in listOf(1.0, 10.0)) {
                val spread = conformal.spreadArea(weight)
                assertOneToOne("$name, area weight $weight", spread)
                val next = unevenness(spread)
                assertTrue(next <= previous + 0.02, "$name at $weight: $next after $previous")
                previous = next
            }
            assertTrue(previous < 0.45, "$name is still uneven by $previous octaves of area")
        }
    }

    @Test
    fun directionsLeadBackToTheSurface() {
        val mesh = icosphereMesh(3).scaled(1, 0.6, 2)
        val map = mesh.sphereMap(1.0)
        for (v in 0 until mesh.vertexCount) {
            assertTrue(map.surfacePoint(map.direction(v)).distance(mesh.position(v)) < 1e-4f)
        }
        val moved = map.withSurface(mesh.translated(0, 0, 5))
        assertTrue(moved.surfacePoint(map.direction(7)).distance(mesh.position(7).add(Vec3(0f, 0f, 5f))) < 1e-4f)
    }

    @Test
    fun surfacesThatCannotCoverASphereAreRefused() {
        assertFailsWith<IllegalArgumentException> { torusMesh().repaired().sphereMap() }
        assertFailsWith<IllegalArgumentException> { icosphereMesh(1).filterTriangles { it > 0 }.sphereMap() }
        assertFailsWith<IllegalArgumentException> { (icosphereMesh(1) + icosphereMesh(1).translated(3, 0, 0)).sphereMap() }
    }

    @Test
    fun ellipsoidCurvatureMatchesItsFormula() {
        val (a, b, c) = Triple(1.0, 0.5, 2.0)
        val basis = SphericalHarmonics(6)
        val spectrum = basis.fit { Vec3((a * it.x).toFloat(), (b * it.y).toFloat(), (c * it.z).toFloat()) }
        val random = Random(4)
        val directions = List(60) {
            Vec3(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f).normalize()
        } + listOf(Vec3(0f, 0f, 1f), Vec3(0f, 0f, -1f), Vec3(1f, 0f, 0f), Vec3(1e-6f, 0f, 1f))
        for (s in directions) {
            val point = basis.surfaceAt(spectrum, s)
            val n = Vec3(s).normalize()
            val x = a * n.x; val y = b * n.y; val z = c * n.z
            val w = x * x / a.pow(4) + y * y / b.pow(4) + z * z / c.pow(4)
            val volume = (a * b * c).pow(2)
            val gaussian = 1 / (volume * w * w)
            val mean = (a * a + b * b + c * c - x * x - y * y - z * z) / (2 * volume * w.pow(1.5))
            assertEquals(gaussian, point.gaussianCurvature, 2e-5 * gaussian, "K at $s")
            assertEquals(mean, point.meanCurvature, 2e-5 * mean, "H at $s")
            val normal = Vec3((x / (a * a)).toFloat(), (y / (b * b)).toFloat(), (z / (c * c)).toFloat()).normalize()
            assertTrue(point.normal.distance(normal) < 2e-5f)
            assertTrue(point.position.distance(basis.evaluate(spectrum, s)) < 1e-6f)
        }
    }

    @Test
    fun bunnyComesBackAsTheDegreeRises() {
        val scan = bunny()
        val map = scan.sphereMap(1.0)
        val basis = SphericalHarmonics(32)
        val spectrum = basis.fit(map)
        val area = scan.barycentricVertexAreas()
        fun error(degree: Int): Double {
            val fitted = basis.surface(spectrum, map.sphereMesh, degree).mesh
            return sqrt(area.indices.sumOf { area[it] * fitted.position(it).distanceSquared(scan.position(it)) } / area.sum())
        }
        val errors = listOf(2, 4, 8, 16, 32).map(::error)
        assertTrue(errors.zipWithNext().all { (low, high) -> high < 0.7 * low }, "$errors")
        assertTrue(errors.last() < 0.01, "$errors")

        // Total Gaussian curvature is 4π on any closed surface without handles, wrinkles and all.
        val sphere = icosphereMesh(5)
        val weights = sphere.barycentricVertexAreas()
        val points = basis.surface(spectrum, sphere, 12).points
        val total = points.indices.sumOf {
            points[it].gaussianCurvature * points[it].areaStretch * weights[it]
        } * 4 * PI / weights.sum()
        assertTrue(abs(total / (4 * PI) - 1) < 0.01, "total curvature ${total / PI} π")
    }
}
