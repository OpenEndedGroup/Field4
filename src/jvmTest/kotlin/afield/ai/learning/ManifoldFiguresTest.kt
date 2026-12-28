package afield.ai.learning

import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.pointSize
import afield.graphics.render.pointed
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.math.linalg.vec
import afield.ui.visualization.Chart
import afield.ui.visualization.MarkKind
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ManifoldFiguresTest {
    @Test
    fun histogramWrapsTheSeamAndNormalizesDensity() {
        val width = 2.0 * PI / 4.0
        val curve = angularHistogram(
                listOf(
                        doubleArrayOf(PI),
                        doubleArrayOf(-PI),
                        doubleArrayOf(PI + 0.1),
                        doubleArrayOf(0.0),
                ),
                bins = 4,
        )

        assertEquals(listOf(3.0 / (4.0 * width), 0.0, 1.0 / (4.0 * width), 0.0), curve.y)
        assertEquals(1.0, curve.massBetween(-PI, PI), 1e-12)
        assertEquals(0.75, curve.tailMass(PI / 2.0), 1e-12)
    }

    @Test
    fun midpointCellsClipRangesAndBothTails() {
        val curve = DensityCurve(
                listOf(-3.0, -1.0, 1.0, 3.0),
                listOf(0.125, 0.125, 0.125, 0.125),
        )

        assertEquals(1.0, curve.massBetween(-4.0, 4.0), 1e-12)
        assertEquals(0.25, curve.massBetween(-1.0, 1.0), 1e-12)
        assertEquals(0.5, curve.tailMass(2.0), 1e-12)
    }

    @Test
    fun secondModePeakUsesOnlyTheRequestedInterval() {
        val curve = DensityCurve(
                listOf(-2.0, -1.0, 0.0, 1.0, 2.0),
                listOf(0.1, 0.8, 0.2, 0.35, 0.1),
        )

        assertEquals(0.35, curve.peakBetween(0.5, 1.5))
        assertFailsWith<IllegalArgumentException> { curve.peakBetween(3.0, 4.0) }
    }

    @Test
    fun densityChartRetainsExactAndGeneratedData() {
        val exact = DensityCurve(listOf(-1.0, 0.0, 1.0), listOf(0.1, 0.4, 0.1))
        val generated = DensityCurve(listOf(-1.0, 0.0, 1.0), listOf(0.1, 0.22, 0.1))
        val chart = Chart().densityComparison(exact, generated)

        assertEquals(2, chart.marks.size)
        assertEquals(MarkKind.LINE, chart.marks[0].kind)
        assertEquals(MarkKind.POINTS, chart.marks[1].kind)
        assertEquals("analytic target", chart.marks[0].label)
        assertEquals("generated", chart.marks[1].label)
        assertEquals(0.4, chart.marks[0].y[1])
        assertEquals(0.22, chart.marks[1].y[1])
    }

    @Test
    fun pointCloudEmbedsEverySampleWithPointOnlyStyling() {
        val sphere = SphereManifold()
        val color = vec(0.44, 0.83, 0.78, 0.95)
        val cloud = manifoldCloud(
                sphere,
                listOf(doubleArrayOf(0.0, 0.0, 1.0), doubleArrayOf(1.0, 0.0, 0.0)),
                color,
                3.0,
        )

        assertEquals(2, cloud.nodes.size)
        assertTrue(cloud.nodes.all { it is FLine.MoveTo })
        assertTrue(cloud.pointed)
        assertFalse(cloud.stroked)
        assertEquals(3.0, cloud.pointSize)
        assertEquals(color, cloud.color)
    }

    @Test
    fun pathDrawingUsesEmbeddedStatesAndVisibleStroke() {
        val sphere = SphereManifold()
        val path = listOf(
                TangentState(doubleArrayOf(0.0, 0.0, 1.0), doubleArrayOf(1.0, 0.0, 0.0)),
                TangentState(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0)),
        )
        val line = manifoldPath(sphere, path, vec(0.95, 0.63, 0.20, 0.72), 1.4)

        assertEquals(2, line.nodes.size)
        assertIs<FLine.MoveTo>(line.nodes[0])
        assertIs<FLine.LineTo>(line.nodes[1])
        assertEquals(1.4, line.thickness)
        assertEquals(0.95, line.color.x.toDouble(), 1e-6)
    }

    @Test
    fun invalidCurvesAndHistogramsAreRejected() {
        assertFailsWith<IllegalArgumentException> { DensityCurve(listOf(0.0), listOf(1.0)) }
        assertFailsWith<IllegalArgumentException> {
            DensityCurve(listOf(0.0, 0.0), listOf(1.0, 1.0))
        }
        assertFailsWith<IllegalArgumentException> { angularHistogram(emptyList()) }
        assertFailsWith<IllegalArgumentException> { angularHistogram(listOf(DoubleArray(1)), bins = 0) }
    }
}
