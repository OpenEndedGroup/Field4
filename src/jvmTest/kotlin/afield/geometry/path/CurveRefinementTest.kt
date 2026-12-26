package afield.geometry.path

import afield.math.linalg.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CurveRefinementTest {
    private val stroke = listOf(Vec3(), Vec3(3f, 4f, 0f), Vec3(3f, 4f, 0f), Vec3(12f, 0f, 0f))
    private val fit = CurveFit(0.01, arcs = false, quadratics = false, blendFraction = 0.0)

    @Test
    fun residualHasASideAndAnInputAddress() {
        val tree = stroke.fitCurveTree(fit)
        val cut = tree.cut(0)
        val d = tree.distanceAtVertex(1)
        assertEquals(d, cut.maxErrorAt)
        val e = cut.errorAt(d)
        assertEquals(cut.maxError, e.magnitude, 1e-5)
        assertEquals(4.0, e.lateral)
        assertEquals(-4.0, cut.errorAt(d, Vec3(0f, 0f, -1f)).lateral)
        assertEquals(null, cut.errorAt(d, Vec3(1f, 0f, 0f)).lateral)
        assertEquals(12, cut.errors(12).size)
        assertEquals(0.0, tree.cut().errorAt(d).magnitude)
    }

    @Test
    fun editsRemeasureNarrowWindowsAndKeepOtherJoins() {
        val points = listOf(Vec3(), Vec3(10f, 0f, 0f), Vec3(10f, 10f, 0f), Vec3(20f, 10f, 0f))
        val sharp = points.fitCurveTree(fit).cut()
        val soft = sharp.withBlend(0, 1.0, CurveKernel.CUBIC)
        assertEquals(0.0, sharp.maxError, 1e-6)
        assertTrue(!soft.meetsTolerance && soft.rmsError > 0)
        assertEquals(0.0, soft.curve.widths[1])
        val custom = soft.withBlend(0, basis = CurveBasis { r -> (1 - r) * (1 - r) })
        assertTrue(custom.atSource(9.5).distance(soft.atSource(9.5)) > 0.001)
        assertEquals(1.0, custom.curve.widths[0])
        assertEquals(CurveKernel.WENDLAND, custom.curve.bases[1])
    }

    @Test
    fun pricesChangeSelectionWithoutDiscountingError() {
        val q = CurvePiece.Quadratic(Vec3(), Vec3(6f, 7f, 0f), Vec3(12f, 0f, 0f))
        val points = (0..100).map { q.at(it * q.length / 100) }
        val ordinary = points.fitCurveTree(CurveFit(0.02)).root
        val costly = points.fitCurveTree(CurveFit(0.02, costs = CurveCosts(quadratic = 10000.0))).root
        assertIs<CurvePiece.Quadratic>(ordinary.piece)
        assertIs<CurvePiece.Arc>(costly.piece)
        assertTrue(costly.maxError > ordinary.maxError)
    }

    @Test
    fun stripsAndExtrapolationFollowBothCuts() {
        val tree = stroke.fitCurveTree(fit)
        val pair = tree.refinement(0)
        val d = tree.distanceAtVertex(1)
        assertEquals(stroke[1], pair.at(d, 1.0))
        assertEquals(8f, pair.at(d, 2.0).y, 1e-5f)
        assertEquals(-4f, pair.at(d, -1.0).y, 1e-5f)
        assertEquals(2f, pair.at(d, 0.5).y, 1e-5f)
        val band = pair.bands().single()
        assertTrue(d in band.distances)
        assertEquals(band.coarse, pair.blend(0.0).nodes.map { it.to })
        assertEquals(band.fine, pair.blend(1.0).nodes.map { it.to })
        assertIs<FLine.Close>(pair.shapes().single().nodes.last())
        assertTrue(tree.refinement(1).bands().isEmpty())
        assertFailsWith<IllegalArgumentException> { CurveRefinement(pair.coarse, stroke.fitCurveTree(fit).cut()) }
    }
}
