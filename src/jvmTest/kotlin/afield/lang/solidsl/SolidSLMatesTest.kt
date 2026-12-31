package afield.lang.solidsl

import afield.geometry.mesh.isWatertight
import afield.geometry.path.FLine
import afield.graphics.render.circle
import afield.math.linalg.Vec3
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Where faces are, meshes that know them, and parts put together by them.
 *
 * A mate is checked on the solved solids, by sampling one part's surface and reading the other's field, and not by asking
 * the solver for its own residual.
 */
class SolidSLMatesTest {

    private fun v(x: Double, y: Double, z: Double) = Vec3(x.toFloat(), y.toFloat(), z.toFloat())
    private operator fun Vec3.plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    private operator fun Vec3.minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    private fun Field3.at(p: Vec3) = at(p.x.toDouble(), p.y.toDouble(), p.z.toDouble())

    /** The least distance from [a]'s surface to [b], read from b's field at the corners of a's mesh: negative when they overlap. */
    private fun gap(a: SolidExpr, b: SolidExpr): Double {
        val m = a.faceMesh(resolution = 80).mesh; val f = b.toField3()
        return (0 until m.vertexCount).minOf { f.at(m.position(it)) }
    }

    // ---- frames ------------------------------------------------------------------------------

    @Test
    fun `a frame lies on the face it is of, wherever the solid is put`() {
        val r = Random(11)
        val shapes = listOf(
            cuboid(2, 1, 0.6), cylinder(1.4, 0.5), sphere(0.7), Profile.ngon(5, 1.0).extruded(0.8), (Profile.circle(1.0) - Profile.circle(0.6)).extruded(0.8),
            Profile.rect(0.5, 1.0).translated(1.2, 0.0).revolved(200.0), cuboid(2, 1, 0.6) - cylinder(2, 0.2).at(0.4, 0.1, 0), cuboid(1, 1, 1).shelled(0.1),
        )
        var flat = 0; var round = 0
        for (s in shapes) repeat(6) {
            fun turn() = r.nextDouble() * 360
            val placed = s.sized(0.5 + r.nextDouble()).turned(turn(), turn(), turn()).at(r.nextDouble(), r.nextDouble(), r.nextDouble()).mirrored(1, 0.3, 0.2)
            val faces = placed.faces()
            for (face in faces.all) {
                val f = faces.frameOf(face).orThrow(); val field = faces.fieldOf(face)
                val at = "$face of $placed"
                assertEquals(1.0, f.normal.length().toDouble(), 1e-5, at)
                assertEquals(0.0, (f.u dot f.v).toDouble(), 1e-5, at)
                if (f.shape == SolidFaceShape.PLANE) {
                    flat++
                    for (p in listOf(f.point(0.0, 0.0), f.point(0.3, -0.2))) assertEquals(0.0, field.at(p), 1e-5, at)
                    f.locate(f.point(0.3, -0.2)).let { assertEquals(0.3, it.x.toDouble(), 1e-5, at); assertEquals(-0.2, it.y.toDouble(), 1e-5, at) }
                    assertTrue(field.at(f.point(0.0, 0.0, 0.05)) > 0, "the normal points into the material, $at")
                } else {
                    round++
                    if (f.shape == SolidFaceShape.SPHERE) assertEquals(-f.radius, field.at(f.origin) * (if (f.isCut) -1 else 1), 1e-5, at)
                    if (f.shape == SolidFaceShape.CYLINDER) {
                        // less than half way round, past which the same point is nearer the other way
                        val along = 2.5 * f.radius
                        for (p in listOf(f.point(0.0, 0.0), f.point(along, 0.05))) assertEquals(0.0, field.at(p), 1e-5, at)
                        f.locate(f.point(along, 0.05)).let { assertEquals(along, it.x.toDouble(), 1e-5, at); assertEquals(0.05, it.y.toDouble(), 1e-5, at) }
                        assertTrue(field.at(f.point(0.1, 0.0, 0.03)) > 0, "lift goes into the material, $at")
                    }
                }
            }
        }
        assertTrue(flat > 240 && round > 40, "$flat $round")
    }

    @Test
    fun `a copy has a frame of its own`() {
        val pegs = cylinder(1.0, 0.2).repeated(1.0, 0, 0, count = 2)
        val name = pegs.faces().nameAt(2.2, 0.0, 0.0).orThrow()
        assertEquals(2.0, pegs.faces().frameOf(name).orThrow().origin.x.toDouble(), 1e-6)
        assertEquals(0.0, pegs.faces().frameOf(name.face).orThrow().origin.x.toDouble(), 1e-6)
    }

    @Test
    fun `a face with no one place says so`() {
        val g = (gyroid(3.0, 0.1) and sphere(1.0)).faces()
        assertIs<SolidLowering.Refused>(g.frameOf(g["Gyroid#+side"]))
        val twisted = Profile.rect(1.0, 1.0).extruded(1.0, twistDegrees = 30.0).faces()
        assertIs<SolidLowering.Refused>(twisted.frameOf(twisted["Rect#+x"]))
    }

    @Test
    fun `a drawing on a face stays on it when the shape's numbers change`() {
        val ring = FLine().circle(0.0, 0.0, 0.2)
        for (width in listOf(1.0, 1.7, 3.0)) for (face in listOf("Cuboid#+z", "Cuboid#+x", "wall")) {
            val plate = (cuboid(width * 2, width, 0.5 * width) - cylinder(4, 0.3 * width)).turned(20, 10 * width, 5)
            val faces = plate.faces()
            val drawn = faces.frameOf(faces[face]).orThrow().draw(ring)
            val f = faces.fieldOf(faces[face])
            drawn.nodes.indices.forEach { assertEquals(0.0, f.at(drawn.endPointOf(it)), 1e-5, "$face at $width") }
        }
    }

    // ---- meshes ------------------------------------------------------------------------------

    @Test
    fun `a labelled mesh puts each triangle on its face`() {
        for (e in listOf(cuboid(4, 2, 0.5) - cylinder(2, 0.4).at(1, 0, 0), smoothUnion(cuboid(1, 1, 1), sphere(0.6).at(0.6, 0, 0.3), 0.2), cylinder(2, 1).shelled(0.1) and cuboid(3, 3, 1.5))) {
            val m = e.faceMesh(resolution = 40)
            assertEquals(m.mesh.triangleCount, m.faceOf.size)
            assertTrue(m.mesh.isWatertight(), "$e")
            for ((face, piece) in m.pieces()) {
                val f = e.toField3()
                for (t in 0 until piece.vertexCount) assertEquals(0.0, f.at(piece.position(t)), 0.02, "$face of $e")
            }
            assertEquals(m.mesh.triangleCount, m.pieces().values.sumOf { it.triangleCount })
            assertEquals(m.mesh.triangleCount, m.coloured { v(1.0, 0.0, 0.0) }.triangleCount)
            assertTrue(m.faceOf(0) in e.faces().all)
        }
    }

    @Test
    fun `marching with names has sharp edges and plain marching does not`() {
        val e = (cuboid(4, 2, 0.5) - cylinder(2, 0.4).at(1, 0, 0)).turned(20, 30, 10)
        val f = e.toField3()
        // the middle of a triangle that cuts an edge off is inside the solid or outside it
        fun worst(m: afield.geometry.mesh.TriMesh) = (0 until m.triangleCount).maxOf { t ->
            val p = (0..2).map { m.position(m.indices[t * 3 + it]) }
            val c = p[0] + p[1] + p[2]
            abs(f.at(c.x / 3.0, c.y / 3.0, c.z / 3.0))
        }
        val sharp = e.marchFaces(40).mesh
        assertTrue(sharp.isWatertight())
        val a = worst(sharp); val b = worst(e.march(40))
        println("worst triangle middle: named $a, plain $b")
        assertTrue(a < b / 4, "$a against $b")
        // the plate's eight corners are vertices of it
        val corners = listOf(-2.0, 2.0).flatMap { x -> listOf(-1.0, 1.0).flatMap { y -> listOf(-0.25, 0.25).map { z -> Triple(x, y, z) } } }
        val faces = e.faces()
        for ((x, y, z) in corners) {
            val want = listOf(if (x > 0) "+x" else "-x", if (y > 0) "+y" else "-y", if (z > 0) "+z" else "-z").map { faces.fieldOf(faces["Cuboid#$it"]) }
            assertTrue((0 until sharp.vertexCount).any { i -> want.all { abs(it.at(sharp.position(i))) < 1e-4 } }, "no vertex at $x $y $z")
        }
    }

    @Test
    fun `no edge is left cut off, whichever way the solid is turned`() {
        val r = Random(7)
        val plate = cuboid(4, 2, 0.8) - cylinder(2, 0.5).at(1, 0, 0)
        val worst = List(40) { n ->
            val e = if (n == 0) plate.turned(20, 30, 10) else plate.turned(r.nextDouble(360.0), r.nextDouble(360.0), r.nextDouble(360.0))
            val f = e.toField3(); val m = e.marchFaces(24).mesh
            assertTrue(m.isWatertight(), "tilt $n")
            (0 until m.triangleCount).maxOf { t ->
                val c = (0..2).map { m.position(m.indices[t * 3 + it]) }.reduce { a, b -> a + b }
                abs(f.at(c.x / 3.0, c.y / 3.0, c.z / 3.0))
            } / (4.0 / 24)
        }
        println("worst triangle middle over ${worst.size} tilts, in cells: ${worst.max()}")
        // what is left is the flat facets of the round hole; one edge cut off is 0.2 or more
        assertTrue(worst.max() < 0.13, "$worst")
    }

    // ---- mates -------------------------------------------------------------------------------

    @Test
    fun `a post stands on a base and a ball on the post`() {
        val stand = solidAssembly {
            val base = part("base", cylinder(0.3, 1.2), fixed = true, turned = v(25.0, 10.0, 0.0))
            val post = part("post", cylinder(3, 0.15), at = v(2.0, 1.0, 1.0), turned = v(100.0, 20.0, 0.0))
            val ball = part("ball", sphere(0.5), at = v(1.0, 1.0, 5.0))
            post["bottom"] touches base["top"]
            post["bottom"] centredOn base["top"]
            ball["surface"] touches post["top"]
            ball["surface"] concentricWith post["wall"]
        }
        assertFalse(stand.start.holds)
        val p = stand.solve()
        assertTrue(p.holds, p.report())
        assertEquals(0.0, gap(p["post"], p["base"]), 2e-3)
        assertEquals(0.0, gap(p["ball"], p["post"]), 5e-3)
        // up the base's own axis: half the base, the post, the ball's radius
        assertEquals(0.15 + 3 + 0.5, (p.point("ball", v(0.0, 0.0, 0.0)) - p.point("base", v(0.0, 0.0, 0.0))).length().toDouble(), 1e-5)
    }

    @Test
    fun `each mate does what it says`() {
        val block = cuboid(1, 1, 1)
        fun placed(mate: SolidAssemblyBuilder.(SolidPart, SolidPart) -> Unit) = solidAssembly {
            val a = part("a", cuboid(3, 3, 1), fixed = true)
            val b = part("b", block, at = v(0.3, 0.2, 2.0), turned = v(10.0, 15.0, 5.0))
            mate(a, b)
        }.solve().also { assertTrue(it.holds, it.report()) }

        assertEquals(0.0, placed { a, b -> b["-z"] touches a["+z"] }.let { gap(it["b"], it["a"]) }, 1e-3)
        assertEquals(0.4, placed { a, b -> b["-z"].gapTo(a["+z"], 0.4) }.let { gap(it["b"], it["a"]) }, 1e-3)
        // flush: the block's top is level with the plate's, so nothing of it is above z = 0.5 and something is there
        placed { a, b -> b["+z"] flushWith a["+z"] }.let { p ->
            val m = p["b"].march(60)
            assertEquals(0.5, (0 until m.vertexCount).maxOf { m.position(it).z }.toDouble(), 2e-3)
        }
        placed { a, b -> b["-z"] centredOn a["+z"] }.point("b", v(0.0, 0.0, -0.5)).let { assertEquals(0.0, sqrt(it.x * it.x + it.y * it.y).toDouble(), 1e-5) }
        placed { a, b -> b["+x"] parallelTo a["+x"] }.let { p ->
            val d = p.point("b", v(1.0, 0.0, 0.0)) - p.point("b", v(0.0, 0.0, 0.0))
            assertEquals(1.0, abs(d.x).toDouble(), 1e-6)
        }
        placed { a, b -> b["+z"].atAngleTo(a["+z"], 60.0) }.let { p ->
            val d = p.point("b", v(0.0, 0.0, 1.0)) - p.point("b", v(0.0, 0.0, 0.0))
            assertEquals(0.5, d.z.toDouble(), 1e-5)
        }
    }

    @Test
    fun `a pin goes in a hole, and two balls and two rods rest side by side`() {
        val pin = solidAssembly {
            val plate = part("plate", cuboid(4, 2, 0.5) - cylinder(2, 0.4).at(1, 0, 0), fixed = true)
            val pin = part("pin", cylinder(2, 0.35), at = v(0.0, 0.0, 2.0), turned = v(40.0, 0.0, 0.0))
            pin["wall"] concentricWith plate["wall"]
            pin["bottom"] flushWith plate["-z"]
        }.solve()
        assertTrue(pin.holds, pin.report())
        assertEquals(0.05, gap(pin["pin"], pin["plate"]), 2e-3)

        val balls = solidAssembly {
            val a = part("a", sphere(0.5), fixed = true); val b = part("b", sphere(0.3), at = v(1.0, 1.0, 0.0))
            a["surface"] touches b["surface"]
        }.solve()
        assertEquals(0.8, balls.point("b", v(0.0, 0.0, 0.0)).length().toDouble(), 1e-5)

        val rods = solidAssembly {
            val a = part("a", cylinder(2, 0.5), fixed = true); val b = part("b", cylinder(2, 0.3), at = v(1.0, 1.0, 0.0), turned = v(20.0, 30.0, 0.0))
            a["wall"] touches b["wall"]
        }.solve()
        assertTrue(rods.holds, rods.report())
        assertEquals(0.0, gap(rods["b"], rods["a"]), 3e-3)
    }

    @Test
    fun `turned exactly the wrong way round is not a trap`() {
        val p = solidAssembly {
            val a = part("a", cuboid(2, 2, 1), fixed = true)
            val b = part("b", cylinder(1, 0.4), at = v(0.0, 0.0, 3.0), turned = v(180.0, 0.0, 0.0))
            b["bottom"] touches a["+z"]
        }.solve()
        assertTrue(p.holds, p.report())
        assertEquals(0.0, gap(p["b"], p["a"]), 1e-3)
        assertTrue(p.point("b", v(0.0, 0.0, 0.5)).z > p.point("b", v(0.0, 0.0, -0.5)).z)
    }

    @Test
    fun `a freed number is solved for as well`() {
        val p = solidAssembly {
            val floor = part("floor", cuboid(4, 4, 0.2), fixed = true)
            val shelf = part("shelf", cuboid(4, 4, 0.2), fixed = true, at = v(0.0, 0.0, 2.0))
            val leg = part("leg", cylinder(1, 0.2), at = v(0.5, 0.5, 1.0))
            leg.free("height", "Cylinder.height")
            leg["bottom"] touches floor["+z"]
            leg["top"] touches shelf["-z"]
        }.solve()
        assertTrue(p.holds, p.report())
        assertEquals(1.8, p.value("leg.height"), 1e-5)
        assertEquals(0.0, gap(p["leg"], p["shelf"]), 2e-3)
        assertFailsWith<IllegalArgumentException> { p.value("leg.width") }
    }

    @Test
    fun `mates that cannot all hold are named, and faces that cannot mate are refused`() {
        val p = solidAssembly {
            val a = part("a", cuboid(1, 1, 1), fixed = true); val b = part("b", cuboid(1, 1, 1), fixed = true, at = v(3.0, 0.0, 0.0))
            val c = part("c", cuboid(1, 1, 1), at = v(1.5, 0.0, 0.0))
            c["-x"] touches a["+x"]
            c["+x"] touches b["-x"]
        }.solve()
        assertFalse(p.holds)
        assertTrue(p.unmet.isNotEmpty() && p.report().contains("off by"), p.report())
        assertFailsWith<IllegalArgumentException> {
            solidAssembly { val a = part("a", cylinder(1, 1)); val b = part("b", cuboid(1, 1, 1)); a["wall"] flushWith b["+x"] }
        }
    }

    @Test
    fun `pulling a part goes as near as its mates allow and stays there`() {
        var peg: SolidPart? = null
        val arm = solidAssembly {
            val post = part("post", cylinder(1, 0.2), fixed = true)
            val bar = part("bar", cuboid(2, 0.4, 0.2) - cylinder(1, 0.2).at(-0.8, 0, 0), at = v(0.8, 0.0, 0.0))
            bar["wall"] concentricWith post["wall"]
            bar["+z"] flushWith post["top"]
            peg = bar
        }
        var pose = arm.solve()
        val tip = v(1.0, 0.0, 0.0)
        for (k in 1..20) {
            val a = k * 0.1; val to = v(3 * Math.cos(a), 3 * Math.sin(a), 2.0)
            pose = arm.solve(from = pose, pull = SolidPull(peg!!, tip, to))
            assertTrue(pose.holds, "at $a: ${pose.report()}")
            val at = pose.point("bar", tip)
            assertEquals(1.8, Math.hypot(at.x.toDouble(), at.y.toDouble()), 1e-5)
            assertEquals(a, Math.atan2(at.y.toDouble(), at.x.toDouble()), 0.03, "the arm points at the pull")
        }
        val at = pose.point("bar", tip)
        assertEquals(0.0, (pose.local("bar", at) - tip).length().toDouble(), 1e-6)
        val t = pose.transform("bar")
        assertEquals(at.x, t[0] * tip.x + t[4] * tip.y + t[8] * tip.z + t[12], 1e-6f)
    }

    @Test
    fun `parts kept apart move the shortest way out, and their mates still hold`() {
        val boxes = solidAssembly {
            val a = part("a", cuboid(2, 2, 2), fixed = true); val b = part("b", cuboid(1, 1, 1), at = v(0.9, 0.2, 0.1))
            keepApart(a, b)
        }
        assertEquals(0.6, boxes.start.overlap, 1e-5)
        val p = boxes.solve()
        assertTrue(p.holds, p.report())
        assertEquals(0.6, (p.point("b", v(0.0, 0.0, 0.0)) - v(0.9, 0.2, 0.1)).length().toDouble(), 5e-3)

        val coins = solidAssembly {
            val table = part("table", cuboid(6, 6, 0.4), fixed = true)
            val a = part("a", cylinder(0.3, 1), at = v(0.0, 0.0, 1.0)); val b = part("b", cylinder(0.3, 0.8), at = v(0.5, 0.3, 1.0))
            a["bottom"] touches table["+z"]; b["bottom"] touches table["+z"]
            keepApart(a, b, 0.1)
        }.solve()
        assertTrue(coins.holds, coins.report())
        assertEquals(1.9, (coins.point("a", v(0.0, 0.0, 0.0)) - coins.point("b", v(0.0, 0.0, 0.0))).length().toDouble(), 0.01)
        assertEquals(0.0, gap(coins["a"], coins["table"]), 2e-3)
    }
}
