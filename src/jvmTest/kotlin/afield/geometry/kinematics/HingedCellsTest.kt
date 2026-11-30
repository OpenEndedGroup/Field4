package afield.geometry.kinematics

import afield.math.linalg.Matrix4dc
import afield.math.linalg.Vector3d
import afield.math.linalg.Vector3dc
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HingedCellsTest {
    private val cube = MagicPhotoCube.cells()
    private val routeA = MagicPhotoCube.redGreenBlue(cube)
    private val routeB = MagicPhotoCube.blueRedGreen(cube)

    @Test fun theRingHasTheHingesOfThePaper() {
        assertEquals(8, cube.cells.size)
        assertEquals(mapOf("red" to 2, "green" to 2, "blue" to 4), cube.hinges.groupingBy { it.family }.eachCount())
        // Every cell has exactly two hinges: the connectivity graph is the cycle C8.
        for (c in cube.cells.indices) assertEquals(2, cube.hinges.count { it.a == c || it.b == c })
        // Freeing the red hinges leaves the two z layers; freeing green, the two x halves.
        assertEquals(setOf(cube.group("011", "001", "101", "111"), cube.group("110", "100", "000", "010")), cube.components("red").toSet())
        assertEquals(setOf(cube.group("101", "111", "100", "110"), cube.group("011", "001", "010", "000")), cube.components("green").toSet())
    }

    @Test fun bothRoutesFoldWithoutTearingOrPassingThrough() {
        for (route in listOf(routeA, routeB)) {
            assertEquals(emptyList(), route.problems(samples = 36))
            assertTrue(route.start.isCompact())
            assertTrue(route.end.isCompact())
            assertTrue(route.start.isCube() && route.end.isCube())
            // Between stages the ring lies as a slab or a tower: compact, but not a cube.
            for (k in 1..2) assertTrue(route.after(k).isCompact() && !route.after(k).isCube(), "after stage $k")
            // Half-way through each stage the assembly is open.
            for (k in route.stages.indices) assertTrue(!route.at(k + 0.5).isCompact(), "stage $k half made should not be compact")
        }
    }

    @Test fun theTwoTerminalConfigurationsAreRigidlyEquivalentWithLabels() {
        val a = routeA.end; val b = routeB.end
        // They sit in different places in the world...
        assertTrue(cube.cells.indices.any { a.centre(it).distance(b.centre(it)) > 0.5 })
        // ...but one proper rigid motion takes every labelled cell, frame and centre, onto the other.
        val match = assertNotNull(a.rigidMatch(b), "terminal configurations should be rigidly equivalent")
        assertEquals(1.0, match.motion.determinant(), 1e-12)
        assertTrue(match.frameError < 1e-12 && match.centreError < 1e-12, "$match")
        // The paper's Eq. 24: a proper quarter turn, −90° about world z (column vectors).
        assertEquals(90.0, match.angleDegrees, 1e-9)
        assertEquals(listOf(listOf(0.0, 1.0, 0.0), listOf(-1.0, 0.0, 0.0), listOf(0.0, 0.0, 1.0)), match.rotationRows())
        // As in its figures (y up): route A closes above the starting block, route B below it.
        val meanY = { c: Configuration -> cube.cells.indices.sumOf { c.centre(it).y() } / 8 }
        assertTrue(meanY(a) > 1.0, "route A should close above the start, mean y ${meanY(a)}")
        assertTrue(meanY(b) < -1.0, "route B should close below the start, mean y ${meanY(b)}")

        // Face labels: the same cell faces are on the outside, and each side's tiles map to the side the
        // match turns it to.
        assertEquals(a.exteriorFaces(), b.exteriorFaces())
        assertEquals(24, a.exteriorFaces().size)
        val sidesA = a.sides(); val sidesB = b.sides()
        assertEquals(6, sidesA.size)
        for ((side, tiles) in sidesA) {
            val n = axis(side)
            val turned = Vector3d(
                match.motion.m00() * n.x() + match.motion.m10() * n.y() + match.motion.m20() * n.z(),
                match.motion.m01() * n.x() + match.motion.m11() * n.y() + match.motion.m21() * n.z(),
                match.motion.m02() * n.x() + match.motion.m12() * n.y() + match.motion.m22() * n.z(),
            )
            assertEquals(tiles, sidesB.getValue(name(turned)), "side $side")
        }
    }

    @Test fun theFoldShowsOtherFaces() {
        val before = cube.rest().exteriorFaces(); val after = routeA.end.exteriorFaces()
        assertEquals(24, before.size)
        assertNotEquals(before, after)
        // The folded cube is a different labelled assembly from the start, not the start moved.
        assertNull(cube.rest().rigidMatch(routeA.end))
        // Every face hidden inside the starting cube is on the outside of the folded one, and the reverse.
        val all = cube.cells.flatMap { c -> CubeFace.entries.map { CellFace(c.name, it) } }.toSet()
        assertEquals(emptySet(), before intersect after)
        assertEquals(all, before + after)
    }

    @Test fun swappingTwoLabelsBreaksTheMatch() {
        val a = routeA.end
        val poses = cube.cells.indices.map { a.pose(it) }.toMutableList<Matrix4dc>()
        // Give cell 000 the pose that puts it where 111 is and the reverse: same shape, wrong labels.
        val swapped = Configuration(cube, poses.mapIndexed { i, m -> if (i == 0) shifted(a, 0, 7) else if (i == 7) shifted(a, 7, 0) else m })
        assertNull(a.rigidMatch(swapped))
        assertNotNull(a.rigidMatch(a))
    }

    @Test fun aFoldAboutAMovedHingeUsesItsTransportedAxis() {
        // After the red stage, turning the front layer back by 180° about the same, now transported, hinge
        // leaves the two layers as they started relative to each other.
        val red = routeA.after(1)
        val back = red.fold(Fold(cube.group("011", "001", "101", "111"), 5, 180.0))
        assertNotNull(cube.rest().rigidMatch(back))
        assertTrue(back.maxHingeGap() < 1e-12)
    }

    @Test fun aWrongFoldIsReported() {
        // Folding two cubes of the top layer away on a red hinge tears the green hinge holding them to the rest.
        val bad = FoldSequence(cube.rest(), listOf(FoldStage("bad", listOf(Fold(cube.group("011", "001"), 1, 90.0)))))
        assertTrue(bad.problems().any { "hinge opens" in it })
        // Folding the top layer into the bottom one is a collision.
        val through = FoldSequence(cube.rest(), listOf(FoldStage("through", listOf(Fold(cube.group("011", "001", "101", "111"), 1, 90.0)))))
        assertTrue(through.problems().any { "passes through" in it })
        assertFailsWith<IllegalArgumentException> { cube.rest().fold(Fold(cube.group("000"), 3, 90.0)) }
    }

    @Test fun hingesMustLieOnBothCells() {
        val cells = HingedCells()
        cells.cube("a", Vector3d(0.0, 0.0, 0.0)); cells.cube("b", Vector3d(1.0, 0.0, 0.0))
        cells.hinge("a", "b", Vector3d(0.5, 0.5, 0.5), Vector3d(0.5, 0.5, -0.5))
        assertFailsWith<IllegalArgumentException> { cells.hinge("a", "b", Vector3d(-0.5, 0.5, 0.5), Vector3d(0.5, 0.5, 0.5)) }
    }

    @Test fun facesTransformsAndHingeLinesFollowTheCell() {
        val c = routeA.after(1)
        val top = cube.cell("011").index
        // A face's corners wind counter-clockwise seen from outside: (b − a) × (c − a) is the outward normal.
        for (f in CubeFace.entries) {
            val (a, b, d) = c.faceCorners(top, f)
            val e1 = Vector3d(b).sub(a); val e2 = Vector3d(d).sub(a)
            val n = Vector3d(e1.y() * e2.z() - e1.z() * e2.y(), e1.z() * e2.x() - e1.x() * e2.z(), e1.x() * e2.y() - e1.y() * e2.x())
            assertTrue(n.sub(c.normal(top, f)).length() < 1e-9, "face $f")
        }
        // The cell transform places a unit cube centred on the origin where the cell is.
        val t = c.cellTransform(top)
        val centre = c.centre(top)
        assertEquals(centre.x(), t[12].toDouble(), 1e-6); assertEquals(centre.y(), t[13].toDouble(), 1e-6); assertEquals(centre.z(), t[14].toDouble(), 1e-6)
        // Both cells of a hinge carry its line to the same place.
        for (h in cube.hinges) {
            val (a0, a1) = c.hingeLine(h.index, h.a); val (b0, b1) = c.hingeLine(h.index, h.b)
            assertTrue(a0.distance(b0) < 1e-12 && a1.distance(b1) < 1e-12, "hinge ${h.index}")
        }
    }

    @Test fun theKaleidocycleStaysClosedAllTheWayRound() {
        val ring = Kaleidocycle()
        assertEquals(6, ring.cells.cells.size); assertEquals(6, ring.cells.hinges.size)
        assertTrue(ring.cells.cells.none { it.isCube })
        // Four triangular faces per tetrahedron, wound so the normal points away from the cell's centre.
        val faces = ring.at(10.0).facePolygons(0)
        assertEquals(4, faces.size)
        val centre = ring.at(10.0).centre(0)
        for (f in faces) {
            val u = Vector3d(f[1]).sub(f[0]); val w = Vector3d(f[2]).sub(f[0])
            val n = Vector3d(u.y() * w.z() - u.z() * w.y(), u.z() * w.x() - u.x() * w.z(), u.x() * w.y() - u.y() * w.x())
            assertTrue(n.dot(Vector3d(f[0]).sub(centre)) > 0)
        }
        var worst = 0.0
        val collisions = ArrayList<String>()
        for (k in 0 until 360 step 3) {
            val c = ring.at(k.toDouble())
            worst = maxOf(worst, c.maxHingeGap())
            val o = c.overlaps()
            if (o.isNotEmpty()) collisions += "$k°: $o"
            // Joint angles alternate θ, φ, θ, φ, …
            val q = ring.jointAngles(k.toDouble())
            for (j in 2 until 6) assertEquals(q[j - 2], q[j], 1e-12)
        }
        // The closing hinge, from t5 back to t0, holds although nothing places t5 by it.
        assertTrue(worst < 1e-9, "the loop opened by $worst")
        assertEquals(emptyList(), collisions)
        // Regular tetrahedra stay closed too, but are too fat to turn: they pass through one another.
        val regular = Kaleidocycle(1.0, kotlin.math.sqrt(2.0))
        val v = regular.cells.cells[0].vertices
        val lengths = (0 until 4).flatMap { a -> (a + 1 until 4).map { b -> v[a].distance(v[b]) } }
        for (l in lengths) assertEquals(lengths[0], l, 1e-9)
        assertTrue(regular.at(0.0).maxHingeGap() < 1e-9)
        assertTrue(regular.at(0.0).overlaps().isNotEmpty())
        // The ring turns: a full cycle returns it to where it began.
        assertNotNull(ring.at(0.0).rigidMatch(ring.at(360.0), 1e-6))
    }

    @Test fun polyhedraRefuseHingesOffTheirSurface() {
        val ring = Kaleidocycle()
        val t0 = ring.cells.cells[0]
        assertFailsWith<IllegalArgumentException> { ring.cells.hinge("t0", "t1", t0.centre, t0.vertices[0]) }
    }

    private fun Vector3dc.distance(o: Vector3dc): Double = Vector3d(this).sub(o).length()

    /** A pose that puts cell [from]'s rest cube where cell [to] is, with cell [to]'s frame. */
    private fun shifted(c: Configuration, from: Int, to: Int): Matrix4dc {
        val m = afield.math.linalg.Matrix4d(c.pose(to))
        val target = c.centre(to); val now = m.transformPoint(cube.cells[from].centre)
        m.m30 += target.x() - now.x(); m.m31 += target.y() - now.y(); m.m32 += target.z() - now.z()
        return m
    }

    private fun axis(name: String): Vector3d {
        val s = if (name[0] == '+') 1.0 else -1.0
        return when (name[1]) { 'x' -> Vector3d(s, 0.0, 0.0); 'y' -> Vector3d(0.0, s, 0.0); else -> Vector3d(0.0, 0.0, s) }
    }

    private fun name(n: Vector3d): String = when {
        kotlin.math.abs(n.x()) > 0.5 -> if (n.x() > 0) "+x" else "-x"
        kotlin.math.abs(n.y()) > 0.5 -> if (n.y() > 0) "+y" else "-y"
        else -> if (n.z() > 0) "+z" else "-z"
    }
}
