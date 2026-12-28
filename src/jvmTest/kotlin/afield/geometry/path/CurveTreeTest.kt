package afield.geometry.path

import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CurveTreeTest {
    private fun p(x: Int, y: Int) = Vec3(x.toFloat(), y.toFloat(), 0f)

    @Test
    fun longArcAndQuadraticUseDistance() {
        val arc = CurvePiece.Arc(p(-3, 0), p(0, 9), p(3, 0))
        assertTrue(arc.sweep > PI)
        assertTrue(arc.at(arc.length / 2).distance(p(0, 9)) < 1e-5)
        val q = CurvePiece.Quadratic(p(0, 0), p(0, 0), p(10, 0))
        assertTrue(q.at(5.0).distance(p(5, 0)) < 0.001)
        assertEquals(10.0, q.length, 1e-5)
    }

    @Test
    fun joinsAreLocalAndDifferentiable() {
        val a = p(0, 0)
        val b = p(10, 0)
        val c = p(10, 10)
        for (kernel in CurveKernel.entries) {
            val curve = BlendedCurve(listOf(CurvePiece.Line(a, b), CurvePiece.Line(b, c)), listOf(3.0), kernel)
            val hard = curve.withWidth(0, 0.0)
            assertEquals(hard.at(6.0), curve.at(6.0))
            assertEquals(b, curve.at(10.0))
            assertTrue(curve.at(9.0).distance(hard.at(9.0)) > 0.01)
            val left = Vec3(b).sub(curve.at(9.999)).normalize()
            val right = curve.at(10.001).sub(b).normalize()
            assertTrue(left.dot(right) > 0.999f)
            val edit = curve.replace(0, CurvePiece.Arc(a, p(5, 5), b))
            assertTrue(edit.at(edit.pieces.first().length / 2).distance(p(5, 5)) < 1e-4)
            assertEquals(c, edit.sample().last())
        }
    }

    @Test
    fun tiltedNonuniformArc() {
        val stroke = (0..120).map {
            val t = PI * it * it / 14400
            Vec3((10 * cos(t)).toFloat(), (6 * sin(t)).toFloat(), (8 * sin(t)).toFloat())
        }
        val result = stroke.fitCurveTree(CurveFit(0.01)).cut()
        val arc = assertIs<CurvePiece.Arc>(result.nodes.single().piece)
        assertEquals(10.0, arc.radius, 0.001)
        assertTrue(result.meetsTolerance)
    }

    @Test
    fun cornersAndDuplicateVerticesSurviveCuts() {
        val stroke = listOf(Vec2(0f, 0f), Vec2(10f, 0f), Vec2(10f, 0f), Vec2(10f, 10f), Vec2(20f, 10f))
        val tree = stroke.fitCurveTree2D(CurveFit(0.001))
        assertEquals(1, tree.cut(0).nodes.size)
        assertEquals(2, tree.cut(1).nodes.size)
        val fine = tree.cut()
        assertEquals(3, fine.nodes.size)
        assertTrue(fine.meetsTolerance)
        assertTrue(fine.curve.widths.all { it < 0.1 })
        assertTrue(fine.nodes.all { it.piece is CurvePiece.Line })
        assertEquals(0, fine.nodes.first().range.first)
        assertEquals(4, fine.nodes.last().range.last)
        assertTrue(fine.curve.sample().all { it.z == 0f })
        assertTrue(fine.curve.toFLine().nodes.isNotEmpty())
        assertTrue(!stroke.fitCurveTree2D(CurveFit(0.001, maxPieces = 2)).cut().meetsTolerance)
    }

    @Test
    fun quadraticRefinementAndSelectiveCut() {
        val q = CurvePiece.Quadratic(Vec3(), Vec3(5f, 10f, 3f), Vec3(10f, 0f, 1f))
        val samples = (0..100).map { q.at(it * q.length / 100) }
        val result = samples.fitCurveTree(CurveFit(0.01)).cut()
        assertIs<CurvePiece.Quadratic>(result.nodes.single().piece)
        assertTrue(result.meetsTolerance)

        val stroke = FLine().moveTo(p(0, 0))
        for (i in 1..12) stroke.lineTo(p(i, i % 2))
        val tree = stroke.fitCurveTree(CurveFit(0.01))
        val left = tree.root.children.first()
        val selective = tree.cut { it === left }
        assertEquals(left, selective.nodes.first())
        assertTrue(selective.nodes.size < tree.cut().nodes.size)
        assertEquals(12, selective.nodes.last().range.last)
        assertFailsWith<IllegalArgumentException> { stroke.moveTo(p(42, 0)).fitCurveTree(CurveFit(1.0)) }
    }

    @Test
    fun returningAndDegenerateStrokes() {
        val loop = listOf(p(0, 0), p(4, 0), p(4, 4), p(0, 4), p(0, 0))
        assertTrue(loop.fitCurveTree(CurveFit(0.01)).cut().meetsTolerance)
        assertFailsWith<IllegalArgumentException> { List(4) { p(1, 1) }.fitCurveTree(CurveFit(1.0)) }
        assertFailsWith<IllegalArgumentException> { CurvePiece.Arc(p(0, 0), p(1, 0), p(2, 0)) }
    }
}
