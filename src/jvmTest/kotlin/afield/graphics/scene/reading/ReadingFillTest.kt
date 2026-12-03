package afield.graphics.scene.reading

import afield.geometry.path.FLine
import afield.graphics.text.Typefaces
import afield.math.linalg.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.*

class ReadingFillTest {
    private fun square(r: Float, clockwise: Boolean = false, z: Float = 0f) = FLine().apply {
        val pts = listOf(-r to -r, r to -r, r to r, -r to r).let { if (clockwise) it.reversed() else it }
        moveTo(pts[0].first, pts[0].second, z)
        for (p in pts.drop(1)) lineTo(p.first, p.second, z)
        close()
    }

    @Test
    fun anXyPathKeepsItsOwnAxesAndBounds() {
        val shape = assertNotNull(readingPlanarShape(square(.2f).apply { this += Vector3f(.1f, .1f, 0f) }, .0003f))
        assertTrue(Vector3f(1f, 0f, 0f).distance(shape.u) < 1e-6f)
        assertTrue(Vector3f(0f, 1f, 0f).distance(shape.v) < 1e-6f)
        // Clockwise or not, an XY path's plane faces +z, so x and y are never mirrored.
        val reversed = assertNotNull(readingPlanarShape(square(.2f, clockwise = true), .0003f))
        assertTrue(Vector3f(1f, 0f, 0f).distance(reversed.u) < 1e-6f)
        assertEquals(.4, reversed.right - reversed.left, 1e-6)
        assertEquals(4, reversed.edges.size)
    }

    @Test
    fun bothWindingRulesDecideHolesAsTheShadersDo() {
        val same = FLine().apply { this += square(.3f); this += square(.1f) }
        val opposite = FLine().apply { this += square(.3f); this += square(.1f, clockwise = true) }
        val middle = ReadingFramePoint(0.0, 0.0)
        val ring = ReadingFramePoint(.2, 0.0)
        val outside = ReadingFramePoint(.5, 0.0)
        val s = assertNotNull(readingPlanarShape(same, .0003f))
        assertTrue(s.contains(middle) && s.contains(ring) && !s.contains(outside))
        assertTrue(!s.contains(middle, evenOdd = true) && s.contains(ring, evenOdd = true))
        val o = assertNotNull(readingPlanarShape(opposite, .0003f))
        assertTrue(!o.contains(middle) && o.contains(ring))
        assertTrue(!o.contains(middle, evenOdd = true) && o.contains(ring, evenOdd = true))
    }

    @Test
    fun aTiltedCurvedPathFlattensIntoItsPlaneAndMapsBack() {
        val tilt = Matrix4f().translation(.1f, -.2f, .3f).rotateX(.6f).rotateY(-.4f)
        val line = FLine().moveTo(0f, 0f, 0f).cubicTo(.1f, .2f, 0f, .3f, .2f, 0f, .4f, 0f, 0f).lineTo(.2f, -.2f, 0f).close()
            .transform { tilt.transformPosition(Vector3f(it)) }
        val shape = assertNotNull(readingPlanarShape(line, .0003f))
        assertTrue(shape.edges.size > 8, "cubic was not subdivided")
        val back = shape.localToDiagram
        for (c in shape.contours) for (p in c) {
            val q = back.transformPosition(Vector3f(p.x.toFloat(), p.y.toFloat(), 0f))
            val local = Matrix4f(tilt).invert().transformPosition(Vector3f(q))
            assertEquals(0f, local.z, 1e-5f)
        }
        assertNull(readingPlanarShape(FLine().moveTo(0f, 0f, 0f).lineTo(1f, 0f, 0f).lineTo(2f, 0f, 0f), .0003f))
    }

    @Test
    fun fillRecordsCarryPlaneEdgesAndEncodedColour() {
        val g = DiagramGeometry()
        g.fill(square(.2f), Vector4f(1f, 1f, 1f, .4f), feather = .01f)
        g.fill(FLine().apply { this += square(.3f); this += square(.1f) }, Vector4f(.5f), evenOdd = true)
        g.fill(square(.2f), Vector4f(1f, 1f, 1f, 0f)) // transparent: nothing
        assertEquals(2, g.fills.size)
        assertEquals(12, g.fillEdgeCount)
        val records = ByteBuffer.allocate(2 * 96).order(ByteOrder.nativeOrder())
        g.writeFills(records) { Vector4f(it).mul(2f) }
        records.flip()
        val f = FloatArray(48) { records.float }
        assertEquals(.01f, f[3]) // feather
        assertEquals(0f, f[7]) // first edge
        assertEquals(4f, f[11]) // edge count
        assertEquals(.8f, f[19], 1e-6f) // encoded light
        assertEquals(0f, f[20]) // non-zero
        assertEquals(4f, f[24 + 7]) // second fill starts after the first's edges
        assertEquals(8f, f[24 + 11])
        assertEquals(1f, f[24 + 20]) // even-odd
        val edges = ByteBuffer.allocate(12 * 16).order(ByteOrder.nativeOrder())
        g.writeFillEdges(edges)
        assertEquals(0, edges.remaining())
        g.clear()
        assertTrue(g.fills.isEmpty())
    }

    private fun player(block: ReadingDiagramBuilder.() -> Unit, score: DiagramScoreBuilder.() -> Unit = {}): ReadingDiagramPlayer {
        val graph = readingDiagram {
            point("p", 0, 0, pinned = true)
            block()
        }
        return ReadingDiagramPlayer(graph, Typefaces.named("Serif", 100), emptyMap(), diagramScore(graph, 10.0, score), emptyMap())
    }

    @Test
    fun aPathFillFollowsOpacityAndItsOwnScoreChannel() {
        lateinit var box: DiagramPath
        val p = player({
            box = path("box", shape = { square(.2f) }) { color = Vector4f(1f, 1f, 1f, .8f) }
        }) {
            fadeIn(box, at = 0.0, seconds = 2.0)
            fillIn(box, at = 4.0, seconds = 2.0)
            fillOut(box, at = 8.0, seconds = 2.0)
        }
        p.playback.playing = false
        fun lightAt(t: Double): Float {
            p.playback.seek(t)
            p.update(0.0)
            return p.geometry.fills.singleOrNull()?.color?.w ?: 0f
        }
        assertEquals(0f, lightAt(3.0)) // no fill set yet
        box.fill(opacity = .5f, feather = .004f)
        assertEquals(0f, lightAt(3.0)) // the fill channel has not poured in
        assertEquals(.8f * .5f * .5f, lightAt(5.0), 1e-4f)
        assertEquals(.4f, lightAt(7.0), 1e-4f)
        assertEquals(.2f, lightAt(9.0), 1e-4f)
        assertEquals(.004f, p.geometry.fills.single().feather)
        // The outline stays: fill cues never touch the stroke.
        assertTrue(p.geometry.segments.isNotEmpty())
        assertEquals(1f, p.frame(9.0).pose(box).opacity)
    }

    @Test
    fun aFrostedPathIsASurfaceInItsOwnPlaneWithItsFillRule() {
        lateinit var box: DiagramPath
        val p = player({
            box = path("box", shape = { square(.2f, z = .05f) })
        })
        p.playback.playing = false
        assertTrue(p.frostSurfaces.isEmpty())
        box.frost.enabled = true
        box.fill(evenOdd = true)
        val s = p.frostSurfaces.single()
        assertSame(box, s.owner)
        assertSame(box.frost, s.settings)
        assertNull(s.frame)
        assertTrue(s.geometry.rectlets.isEmpty() && s.geometry.evenOdd)
        for (e in s.geometry.edges) {
            val q = s.localToDiagram.transformPosition(Vector3f(e.a.x.toFloat(), e.a.y.toFloat(), 0f))
            assertEquals(.05f, q.z, 1e-6f)
            assertEquals(.2f, maxOf(kotlin.math.abs(q.x), kotlin.math.abs(q.y)), 1e-6f)
        }
        box.frost.opacity = 0f
        assertTrue(p.frostSurfaces.isEmpty())
    }
}
