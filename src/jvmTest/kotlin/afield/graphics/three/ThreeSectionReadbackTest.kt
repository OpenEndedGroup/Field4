package afield.graphics.three

import org.graalvm.polyglot.Value
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * What `FieldInspector.sectionLoops` / `sectionAt` / `frameSection` stand on, **executing the shipped
 * JavaScript** of the `inspector-section` region:
 *
 *  * `sectionCutLoops` hands back an open surface's cut whole, as one chain from end to end, even when
 *    the first segment it meets is in the middle of the chain;
 *  * `sectionFractionAt` is the inverse of `sectionPlane`, so a plane asked for at a model offset is
 *    the plane the viewer cuts, and a plane that misses the bounds says so instead of being clamped;
 *  * `sectionReadingFrame` reads the cut as it is seen from the cut-away side: `v` up, `u` to the
 *    right, `u × v = −n`.
 */
class ThreeSectionReadbackTest {

    private fun session() = ViewerJavaScript.Session.open(
        regionName = "inspector-section",
        exports = ViewerJavaScript.KNOWN_REGIONS.getValue("inspector-section"),
    )

    private fun Value.doubles(): DoubleArray = DoubleArray(arraySize.toInt()) { getArrayElement(it.toLong()).asDouble() }

    private fun DoubleArray.json() = joinToString(",", "[", "]")

    @Test
    fun `an open surface's cut comes back as one whole chain`() {
        // A vertical ribbon along the polyline (0,0) → (1,0) → (2,1) → (3,1), z from 0 to 1, cut at
        // z = 0.5. Unindexed, with the middle panel's triangles first, so the walk starts mid-chain.
        val path = listOf(0.0 to 0.0, 1.0 to 0.0, 2.0 to 1.0, 3.0 to 1.0)
        val order = listOf(1, 0, 2)
        val positions = ArrayList<Double>()
        for (i in order) {
            val (ax, ay) = path[i]; val (bx, by) = path[i + 1]
            positions += listOf(ax, ay, 0.0, bx, by, 0.0, bx, by, 1.0)
            positions += listOf(ax, ay, 0.0, bx, by, 1.0, ax, ay, 1.0)
        }
        session().use { js ->
            val plane = js.fromJson("""{"n": [0,0,1], "d": -0.5}""")
            val segments = js.call("sectionCutTriangles", js.fromJson(positions.toDoubleArray().json()), null, plane)
            val chained = js.call("sectionCutLoops", segments, plane)
            assertEquals(0, chained.getMember("loops").arraySize.toInt(), "an open ribbon closed into a loop")
            assertEquals(1, chained.getMember("open").asInt())
            val chains = chained.getMember("chains")
            assertEquals(1, chains.arraySize.toInt(), "the ribbon's cut came back in pieces")
            val chain = chains.getArrayElement(0).doubles()
            // Each panel's two triangles both cross z = 0.5, so the chain also passes the point where the
            // plane meets each panel's diagonal: 3 panels, 6 segments, 7 points (flat as x0 y0 x1 y1 …).
            assertEquals(14, chain.size, "the chain should be the ribbon's six crossings end to end")
            var length = 0.0
            for (k in 2 until chain.size step 2) length += sqrt((chain[k] - chain[k - 2]).let { it * it } + (chain[k + 1] - chain[k - 1]).let { it * it })
            assertEquals(2.0 + sqrt(2.0), length, 1e-9, "the chain should run the whole ribbon end to end")
        }
    }

    @Test
    fun `a plane asked for at an offset is the plane the viewer cuts`() {
        session().use { js ->
            val bounds = js.fromJson("""{"min": [-4.6, -10716.0, 0.0], "max": [20777.2, 0.0, 5302.2]}""")
            for ((normal, offset) in listOf(doubleArrayOf(1.0, 0.0, 0.0) to 10000.0, doubleArrayOf(0.6, 0.0, 0.8) to 7000.0)) {
                val placed = js.call("sectionFractionAt", bounds, js.fromJson(normal.json()), offset)
                assertTrue(placed.getMember("inside").asBoolean())
                val fraction = placed.getMember("fraction").asDouble()
                val plane = js.call("sectionPlane", bounds, js.fromJson(normal.json()), fraction, false)
                assertEquals(offset, plane.getMember("at").asDouble(), 1e-9, "the slider put the plane somewhere else")
                // The plane the viewer clips with is n·p + d = 0, so d = -offset unflipped.
                assertEquals(-offset, plane.getMember("d").asDouble(), 1e-9)
            }
            val missed = js.call("sectionFractionAt", bounds, js.fromJson("[1,0,0]"), 30000.0)
            assertFalse(missed.getMember("inside").asBoolean(), "a plane past the figure was taken as inside it")
        }
    }

    @Test
    fun `the reading frame is the cut as seen from the side cut away`() {
        session().use { js ->
            fun frame(normal: String, up: String?) = js.call("sectionReadingFrame", js.fromJson(normal), up?.let { js.fromJson(it) })
            fun Value.v(name: String) = getMember(name).doubles()
            fun cross(a: DoubleArray, b: DoubleArray) =
                doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])

            // Across a Z-up tube: looking along +x at the cap, up is +z and right is −y.
            val across = frame("[1,0,0]", null)
            assertEquals(listOf(0.0, 0.0, 1.0), across.v("v").toList())
            assertEquals(listOf(0.0, -1.0, 0.0), across.v("u").map { it + 0.0 })
            cross(across.v("u"), across.v("v")).zip(across.v("n").toList()).forEach { (c, n) -> assertEquals(-n, c, 1e-12) }

            // An oblique normal: v is up made square to the plane, u × v = −n still.
            val oblique = frame("[0.6,0,0.8]", "[0,0,1]")
            val n = oblique.v("n"); val u = oblique.v("u"); val v = oblique.v("v")
            assertEquals(0.0, n.zip(v.toList()).sumOf { (a, b) -> a * b }, 1e-12)
            assertTrue(v[2] > 0, "v should point up")
            cross(u, v).zip(n.toList()).forEach { (c, m) -> assertEquals(-m, c, 1e-12) }

            // A horizontal cut has no up in its plane: it falls back to +y, and says so when asked for z.
            val flat = frame("[0,0,1]", "[0,0,1]")
            assertTrue(flat.getMember("fallback").asBoolean())
            assertTrue(abs(flat.v("v")[1] - 1.0) < 1e-12)
        }
    }
}
