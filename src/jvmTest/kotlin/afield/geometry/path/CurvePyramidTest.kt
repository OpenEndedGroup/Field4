package afield.geometry.path

import afield.math.linalg.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CurvePyramidTest {
    @Test
    fun gainsRecoverEveryCutAndReverseAnIndividualDisplacement() {
        val tree = (0..24).map { Vec3(it.toFloat(), (it % 3).toFloat(), (it % 5).toFloat()) }
            .fitCurveTree(CurveFit(0.1))
        val p = CurvePyramid(tree)
        assertTrue(p.depth > 1)
        for ((i, cut) in p.cuts.withIndex()) {
            val gains = List(p.depth) { if (it < i) 1.0 else 0.0 }
            for (s in cut.sourceKnots) {
                assertTrue(s in p.distances(2))
                assertEquals(cut.atSource(s), p.at(s, gains))
            }
        }
        val reversed = List(p.depth) { if (it == 1) -1.0 else 0.0 }
        for (s in p.distances(2)) {
            val target = p.cuts.first().atSource(s).sub(p.detail(1, s))
            assertTrue(target.distance(p.at(s, reversed)) < 1e-4)
        }
        assertFailsWith<IllegalArgumentException> { p.reconstruct(listOf(Double.NaN)) }
    }

    @Test
    fun singlePieceNeedsNoDetail() {
        val tree = listOf(Vec3(), Vec3(1f, 1f, 1f)).fitCurveTree(CurveFit(0.01))
        val p = CurvePyramid(tree)
        val figure = tree.ornamentFigure()
        assertTrue("FIELD_DATA" !in figure.html)
        assertTrue("Reconstruction" in figure.html)
        assertEquals(0, p.depth)
        assertEquals(Vec3(1f, 1f, 1f), p.reconstruct(emptyList()).nodes.last().to)
        assertFailsWith<IllegalArgumentException> { p.at(0.0, listOf(1.0)) }
    }
}
