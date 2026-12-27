package afield.geometry.path

import afield.math.linalg.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class CurveLobesTest {
    private val fit = CurveFit(0.01, arcs = false, quadratics = false, blendFraction = 0.0)
    private fun drawing(vararg heights: Int) = CurvePyramid(
        heights.mapIndexed { i, y -> Vec3(i.toFloat(), y.toFloat(), 0f) }.fitCurveTree(fit)
    )

    @Test
    fun triangleHasOneAttachedLobe() {
        val p = drawing(0, 1, 0)
        val lobes = p.lobes()
        val l = lobes.all.single()
        assertEquals(l, lobes["0.0"])
        assertEquals(l, lobes[0, 0])
        assertEquals(1.0, l.signedArea, 1e-5)
        assertEquals(-1.0, p.lobes(normal = Vec3(0f, 0f, -1f)).all.single().signedArea, 1e-5)
        assertEquals(1.0, l.maxThickness, 1e-5)
        assertEquals(Vec3(1f, 0.5f, 0f), l.point(0.5))
        assertEquals(Vec3(1f, 1f, 0f), l.point(0.5, 1.0))
        assertEquals(0.0, l.start.section.thickness)
        assertEquals(0.0, l.end.section.thickness)
        assertEquals(12, l.grow(6).size)
        assertTrue(l.grow().all { it.nodes.last() is FLine.Close })
        assertTrue(l.outline().nodes.last() is FLine.Close)
        assertTrue(p.lobes(minArea = 1.1).all.isEmpty())
        assertFailsWith<IllegalArgumentException> { l.point(1.1) }
    }

    @Test
    fun crossingAtDifferentAddressesClosesBothLobes() {
        val a = Vec3()
        val b = Vec3(4f, 0f, 0f)
        val band = CurveBand(0..3, listOf(0.0, 1.0, 2.0, 3.0),
            listOf(a, Vec3(1f, 0f, 0f), Vec3(2f, 0f, 0f), b),
            listOf(a, Vec3(1f, 1f, 0f), Vec3(3f, -1f, 0f), b))
        val lobes = mutableListOf<CurveLobe>()
        band.extractLobes(0, Vec3(0f, 0f, 1f), 0.0, lobes)
        assertEquals(2, lobes.size)
        val join = lobes.first().end
        assertEquals(2.0, join.coarseDistance)
        assertEquals(1.5, join.fineDistance)
        assertEquals(0.0, join.section.thickness)
        assertEquals(join.section.midpoint, lobes.last().start.section.midpoint)
        assertEquals(1.0, lobes.first().signedArea, 1e-6)
        assertEquals(-1.0, lobes.last().signedArea, 1e-6)
    }

    @Test
    fun familiesAdvanceOneCutAtATime() {
        val lobes = drawing(0, 2, -1, 3, -2, 1, 0).lobes()
        assertTrue("FIELD_DATA" !in lobes.figure().html)
        val root = lobes[0, 0]
        assertTrue(root.children.isNotEmpty())
        assertTrue(root.descendants().count() > root.children.size)
        for (l in lobes.all) for (c in l.children) {
            assertEquals(l.depth + 1, c.depth)
            assertEquals(l, c.parent)
            assertTrue(c.start.coarseDistance < l.end.fineDistance)
        }
        assertTrue(drawing(0, 0, 0).lobes().all.isEmpty())
    }
}
