package afield.geometry.brep

import afield.geometry.path.FLine
import afield.math.linalg.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * springrep's own bracket example, built through the GraalWasm-hosted kernel, must give the
 * figures the native build prints (volume 18276.001643, area 6452.128187, 8 faces).
 */
class SpringrepTest {

    @Test
    fun bracketMatchesTheNativeExample() {
        val plate = Brep.extrudeRect(60, 40, 8, feature = "plate")
        val bore = Brep.extrudeCircle(12, 10, z = -1, feature = "bore")
        val part = (plate - bore).fillet(1.5, "plate.end" to "bore.side")
        val m = part.measure()
        assertEquals("18276.001643", "%.6f".format(m.volume))
        assertEquals("6452.128187", "%.6f".format(m.area))
        assertEquals(8, m.faces)
        assertTrue(part.check().isEmpty())
        val step = part.step("bracket")
        assertTrue(step.startsWith("ISO-10303-21;"), step.take(40))
        assertEquals(8, step.lines().count { it.contains("ADVANCED_FACE(") })
        val file = kotlin.io.path.createTempDirectory("springrep").resolve("bracket.step").toFile()
        assertEquals(step, part.writeStep(file.path, name = "bracket").readText())
        val back = Brep.readStep(step)
        assertEquals("%.3f".format(m.volume), "%.3f".format(back.volume))
        val mesh = part.mesh(0.05)
        assertTrue(mesh.indices.size > 300)
    }

    /**
     * A half-disc boss on a block, flush with its side, its foot and the edges at each end of the
     * foot rounded in one call. Whichever face each pair names first, the fillet builds the same
     * solid. springrep 0a29675 refused four of these eight namings, the first among them, as "edges
     * that do not run on from one to the next"; `patches/0001-blend-oriented-chain.patch` fixes it.
     */
    @Test
    fun aBossFootRoundsHoweverItsPairsNameTheirFaces() {
        val block = Brep.extrudeRect(20, 10, 5, cy = 5, z = -5, feature = "block")
        val boss = Brep.cylinder(3, 4, feature = "cyl") intersect Brep.block(Vec3(6f, 3f, 4f), Vec3(-3f, 0f, 0f), feature = "cut")
        val body = block + boss
        val pairs = listOf("block.end" to "cyl.side", "block.v_min" to "cyl.side", "block.end" to "block.v_min")
        for (mask in 0 until 8) {
            val named = pairs.mapIndexed { i, p -> if (mask shr i and 1 == 1) p.second to p.first else p }
            val part = body.fillet(1.0, *named.toTypedArray(), feature = "f")
            assertEquals("1052.212515", "%.6f".format(part.volume), "naming $mask")
            assertEquals(17, part.faceCount, "naming $mask")
            assertTrue(part.check().isEmpty(), "naming $mask")
        }
    }

    @Test
    fun polygonProfileAndErrors() {
        val tri = FLine().moveTo(0, 0, 0).lineTo(10, 0, 0).lineTo(0, 10, 0).lineTo(0, 0, 0)
        val prism = Brep.extrude(tri, 2.0)
        assertEquals("100.000000", "%.6f".format(prism.volume))
        assertEquals(5, prism.faceCount)
        val cube = Brep.block(Vec3(10f, 10f, 10f))
        assertFailsWith<BrepException> { cube.fillet(1.0, "nope.a" to "nope.b") }
        assertEquals("1000.000000", "%.6f".format(cube.volume))
    }
}
