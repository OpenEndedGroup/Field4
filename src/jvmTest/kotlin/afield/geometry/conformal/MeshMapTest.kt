package afield.geometry.conformal

import afield.geometry.mesh.MeshSolver
import afield.geometry.mesh.cotangentLaplacianMatrix
import afield.geometry.mesh.topology
import afield.geometry.path.FLine
import afield.geometry.path.MapPoint
import afield.geometry.path.PlaneMap
import afield.geometry.path.byJavaOffsetting
import afield.geometry.path.byUnionWith
import afield.geometry.path.through
import afield.graphics.text.typefaceFromFile
import afield.math.linalg.vec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** A mesh whose corners have moved carries what is on it, both ways, and a few pins can move the corners. */
class MeshMapTest {
    private fun PlaneMap.at(x: Double, y: Double, dx: Double = 1.0, dy: Double = 0.0) = MapPoint(x, y, dx, dy).also { push(it) }

    /** Every vertex moved a little, by a wave. */
    private fun wavy(mesh: PlanarMesh) = MeshMap(
        mesh,
        DoubleArray(mesh.vertexCount) { mesh.x[it] + 0.04 * sin(9 * mesh.y[it]) },
        DoubleArray(mesh.vertexCount) { mesh.y[it] + 0.03 * sin(7 * mesh.x[it]) },
    )

    /** An L, whose mesh is numbered in no useful order. */
    private fun ell() = PlanarMesh.outline(doubleArrayOf(0.0, 2.0, 2.0, 1.0, 1.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0, 1.0, 2.0, 2.0), 0.1)

    @Test
    fun cornersGoToCornersAndEverythingComesBack() {
        val map = wavy(PlanarMesh.grid(9))
        assertEquals(0, map.flipped)
        for (i in 0 until map.mesh.vertexCount) {
            val p = map.at(map.mesh.x[i], map.mesh.y[i])
            assertEquals(map.u[i], p.x, 1e-9)
            assertEquals(map.v[i], p.y, 1e-9)
        }
        val random = Random(1)
        repeat(2000) {
            val x = random.nextDouble()
            val y = random.nextDouble()
            val p = map.at(x, y, 0.6, 0.8)
            // the map backwards undoes the slope as well as the place
            map.reversed().push(p)
            assertEquals(x, p.x, 1e-9)
            assertEquals(y, p.y, 1e-9)
            assertEquals(0.6, p.dx, 1e-6)
            assertEquals(0.8, p.dy, 1e-6)
        }
        assertSame(map, map.reversed().reversed())
        assertTrue(map.at(1.2, 0.5).x.isNaN(), "there is nothing outside the mesh")
        assertFalse(map.pull(MapPoint(-0.2, 0.5)))
    }

    @Test
    fun aLineFollowsTheMeshBothWays() {
        val map = wavy(PlanarMesh.grid(12))
        val line = FLine().moveTo(0.1, 0.33).lineTo(0.9, 0.61)
        val back = line.through(map, tolerance = 1e-4).through(map.reversed(), tolerance = 1e-4)
        val worst = back.nodes.maxOf { n -> abs((n.to.x - 0.1) * 0.28 - (n.to.y - 0.33) * 0.8) / hypot(0.8, 0.28) }
        assertTrue(worst < 5e-4, "off the line it started as by $worst")
    }

    @Test
    fun whereTheMeshIsFoldedGoingBackFindsOneOfThePlaces() {
        val mesh = PlanarMesh.grid(6)
        val middle = mesh.nearest(0.5, 0.5)
        val map = MeshMap(mesh, mesh.x.copyOf().also { it[middle] = 0.95 }, mesh.y)
        assertTrue(map.flipped > 0)
        val p = MapPoint(0.8, 0.5)
        assertTrue(map.pull(p))
        map.push(p)
        assertEquals(0.8, p.x, 1e-9)
        assertEquals(0.5, p.y, 1e-9)
    }

    @Test
    fun whatDependsOnTheMeshAloneIsWorkedOutOnce() {
        val mesh = PlanarMesh.grid(4)
        assertSame(wavy(mesh).here.numbers, wavy(mesh).here.numbers)
        assertFailsWith<IllegalArgumentException> { MeshMap(mesh, DoubleArray(3), DoubleArray(3)) }
    }

    @Test
    fun aRegionGoesOntoItsRectangleAndBack() {
        val mesh = PlanarMesh.outline(DoubleArray(80) { 1.5 * cos(2 * PI * it / 80) }, DoubleArray(80) { sin(2 * PI * it / 80) }, 0.1)
        val marks = intArrayOf(10, 30, 50, 70).map { mesh.nearestBoundary(1.5 * cos(2 * PI * it / 80), sin(2 * PI * it / 80)) }.toIntArray()
        val rectangle = RectangleMap(mesh, marks)
        assertEquals(0, rectangle.map.flipped)
        val middle = rectangle.map.reversed().at(0.5, rectangle.modulus / 2)
        assertTrue(hypot(middle.x, middle.y) < 0.03, "the middle of the rectangle is the middle of the ellipse, not ${middle.x}, ${middle.y}")
    }

    @Test
    fun aFactoredSolveIsTheHarmonicMap() {
        for (mesh in listOf(PlanarMesh.grid(20), ell())) {
            val inside = mesh.nearest(0.45, 0.55)
            val to = mesh.boundaryIdentity() + (inside to doubleArrayOf(0.6, 0.5))
            val slow = harmonicMap(mesh, to)
            val fast = PinnedMesh(mesh, to.keys).harmonic(to)
            val worst = (0 until mesh.vertexCount).maxOf { hypot(slow.u[it] - fast.u[it], slow.v[it] - fast.v[it]) }
            assertTrue(worst < 1e-8, "apart by $worst")
        }
    }

    @Test
    fun pinsThatTurnTogetherTurnTheWholeMesh() {
        val mesh = ell()
        val pins = listOf(mesh.nearest(0.1, 0.1), mesh.nearest(1.9, 0.5), mesh.nearest(0.5, 1.9))
        val sheet = PinnedMesh(mesh, pins)
        fun turned(i: Int, a: Double) = doubleArrayOf(cos(a) * mesh.x[i] - sin(a) * mesh.y[i] + 3, sin(a) * mesh.x[i] + cos(a) * mesh.y[i] - 1)
        for (a in listOf(0.3, 0.7, 1.4)) {
            val map = sheet.rigid(pins.associateWith { turned(it, a) }, rounds = 400)
            val worst = (0 until mesh.vertexCount).maxOf { i -> turned(i, a).let { hypot(map.u[i] - it[0], map.v[i] - it[1]) } }
            assertTrue(worst < 1e-4, "turned by $a, and out by $worst")
            assertEquals(0, map.flipped)
        }
        // from the start again the answer is the same
        sheet.reset()
        val again = sheet.rigid(pins.associateWith { turned(it, 0.3) }, rounds = 400)
        assertTrue(hypot(again.u[7] - turned(7, 0.3)[0], again.v[7] - turned(7, 0.3)[1]) < 1e-4)
    }

    /** The mean over the mesh of how far each triangle is from having only turned. */
    private fun strain(map: MeshMap): Double = (0 until map.mesh.triangleCount).sumOf { t ->
        val (a, b, c) = (0..2).map { map.mesh.triangles[3 * t + it] }
        val x = (map.mesh.x[a] + map.mesh.x[b] + map.mesh.x[c]) / 3
        val y = (map.mesh.y[a] + map.mesh.y[b] + map.mesh.y[c]) / 3
        val p = map.at(x, y, 1.0, 0.0)
        val q = map.at(x, y, 0.0, 1.0)
        val e = hypot(p.dx + q.dy, p.dy - q.dx) / 2
        val f = hypot(p.dx - q.dy, p.dy + q.dx) / 2
        map.mesh.areas[t] * ((e + f - 1) * (e + f - 1) + (e - f - 1) * (e - f - 1))
    } / map.mesh.areas.sum()

    @Test
    fun eachRoundLeavesTheTrianglesNearerTheirOwnShape() {
        val mesh = PlanarMesh.grid(16)
        val pins = listOf(mesh.nearest(0.0, 0.0), mesh.nearest(1.0, 0.0), mesh.nearest(0.5, 1.0))
        val to = mapOf(pins[0] to doubleArrayOf(0.0, 0.0), pins[1] to doubleArrayOf(1.0, 0.0), pins[2] to doubleArrayOf(1.2, 0.8))
        val sheet = PinnedMesh(mesh, pins)
        val rubber = strain(sheet.harmonic(to))
        var last = strain(sheet.rigid(to, rounds = 1))
        repeat(12) {
            val now = strain(sheet.rigid(to, rounds = 1))
            assertTrue(now <= last * (1 + 1e-9), "$now after $last")
            last = now
        }
        println("strain %.4f harmonic, %.4f rigid".format(rubber, last))
        assertTrue(last < rubber / 5)
        // the outline is free, and only the harmonic map draws it in
        assertTrue(sheet.harmonic(to).let { it.there.wide * it.there.tall } < 0.98 * sheet.rigid(to).let { it.there.wide * it.there.tall })
    }

    @Test
    fun pinsHaveToHoldEveryPieceAndBeSaidInFull() {
        // two squares that do not touch
        val a = PlanarMesh.grid(2)
        val n = a.vertexCount
        val two = PlanarMesh(a.x + DoubleArray(n) { a.x[it] + 5 }, a.y + a.y, a.triangles + IntArray(a.triangles.size) { a.triangles[it] + n }, a.boundary)
        assertFailsWith<IllegalArgumentException> { PinnedMesh(two, listOf(0, 1)) }
        val held = PinnedMesh(two, listOf(0, n))
        val moved = held.rigid(mapOf(0 to doubleArrayOf(0.0, 1.0), n to doubleArrayOf(5.0, 0.0)))
        assertEquals(1.0, moved.v[4] - a.y[4], 1e-9)
        assertEquals(0.0, moved.v[n + 4] - a.y[4], 1e-9)
        assertFailsWith<IllegalArgumentException> { held.rigid(mapOf(0 to doubleArrayOf(0.0, 1.0))) }
        assertFailsWith<IllegalArgumentException> { PinnedMesh(a, listOf(99)) }
        assertTrue(MeshSolver(two.toTriMesh().topology()).factor(two.toTriMesh().topology().cotangentLaplacianMatrix(fixed = setOf(0, n))))
    }

    @Test
    fun theVerticesNearAPlace() {
        val mesh = PlanarMesh.grid(10)
        val near = mesh.near(0.5, 0.5, 0.11)
        assertEquals(5, near.size)
        assertTrue(mesh.nearest(0.5, 0.5) in near)
        // never empty, however small the disc
        assertEquals(listOf(mesh.nearest(0.53, 0.52)), mesh.near(0.53, 0.52, 0.001))
    }

    @Test
    fun aPinMovesTheVerticesAroundItTogether() {
        val mesh = PlanarMesh.grid(10)
        val pin = mesh.pin(vec(0.5, 0.5), vec(0.7, 0.4))
        assertEquals(mesh.near(0.5, 0.5, 0.15).toSet(), pin.keys)
        for ((i, p) in pin) {
            assertEquals(mesh.x[i] + 0.2, p[0], 1e-6)
            assertEquals(mesh.y[i] - 0.1, p[1], 1e-6)
        }
        assertEquals(1, mesh.pin(vec(0.5, 0.5), radius = 0).size)
        // held where it is, and at one corner, the mesh does not move
        val still = mesh.pin(vec(0.5, 0.5)) + mesh.pin(vec(0, 0))
        val map = PinnedMesh(mesh, still.keys).rigid(still, rounds = 1)
        assertTrue((0 until mesh.vertexCount).all { hypot(map.u[it] - mesh.x[it], map.v[it] - mesh.y[it]) < 1e-9 })
    }

    /** A square ring with a separate square above it, drawn the way a glyph is: the hole runs the other way round. */
    private fun ringAndDot() = FLine()
        .moveTo(0, 0).lineTo(60, 0).lineTo(60, 60).lineTo(0, 60).lineTo(0, 0)
        .moveTo(20, 20).lineTo(20, 40).lineTo(40, 40).lineTo(40, 20).lineTo(20, 20)
        .moveTo(20, -40).lineTo(40, -40).lineTo(40, -20).lineTo(20, -20).lineTo(20, -40)

    @Test
    fun aFilledLineIsMeshedWithItsHolesAndItsSeparatePieces() {
        val line = ringAndDot()
        val exact = PlanarMesh.outline(line, h = 5.0, margin = 0.0)
        assertEquals(3600.0 - 400 + 400, exact.areas.sum(), 1.0)
        val mesh = PlanarMesh.outline(line, h = 5.0, margin = 1.0)
        assertEquals(62.0 * 62 - 18 * 18 + 22 * 22, mesh.areas.sum(), 5.0)
        val still = MeshMap(mesh, mesh.x, mesh.y)
        assertTrue(still.at(30.0, 30.0).x.isNaN(), "the hole is not part of the sheet")
        assertTrue(still.at(30.0, -10.0).x.isNaN(), "nor is the gap under the dot")
        assertTrue(mesh.boundary.size > 60 && mesh.boundary.toSet().size == mesh.boundary.size)
    }

    @Test
    fun theLineItselfGoesThroughAMeshMadeFromIt() {
        val line = ringAndDot()
        val mesh = PlanarMesh.outline(line, h = 5.0)
        // the dot is a piece of its own, and needs a pin of its own
        val ring = mesh.pin(vec(5, 55)) + mesh.pin(vec(55, 55)) + mesh.pin(vec(55, 5), vec(75, 15))
        assertFailsWith<IllegalArgumentException> { PinnedMesh(mesh, ring.keys) }
        val pins = ring + mesh.pin(vec(30, -30), vec(45, -25))
        val moved = line.through(PinnedMesh(mesh, pins.keys).rigid(pins, rounds = 60), tolerance = 0.01)
        assertTrue(moved.nodes.all { it.to.x.isFinite() && it.to.y.isFinite() }, "every point of the line should land somewhere")
        assertEquals(3, moved.nodes.count { it is FLine.MoveTo }, "three rings go in and three come out")
        assertTrue(moved.nodes.any { hypot(it.to.x - 80.0, it.to.y - 10.0) < 8 }, "the pinned corner went along")
    }

    /** At some of these widths the points line up in a way JTS cannot walk across. */
    @Test
    fun lettersOfEveryWidthAreMeshed() {
        val face = typefaceFromFile("src/commonMain/resources/Iosevka-Light.ttf", 136)
        for (char in "MWmw") for (k in 0..8) {
            val thin = face.glyph(char).outline.transform { p -> vec(p.x * (1 + 0.05 * k), p.y, 0) }
            val mesh = PlanarMesh.outline(thin.byUnionWith(thin.byJavaOffsetting(7f)), h = 5.0)
            assertTrue(mesh.triangleCount > 200 && mesh.areas.all { it > 0 }, "$char, $k")
        }
    }

    @Test
    fun aLineWithNothingInsideIsRefused() {
        assertFailsWith<IllegalArgumentException> { PlanarMesh.outline(FLine().moveTo(0, 0).lineTo(10, 0), h = 1.0) }
        assertFailsWith<IllegalArgumentException> { PlanarMesh.outline(ringAndDot(), h = 0.0) }
    }
}
