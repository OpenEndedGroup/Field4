package afield.math.statistics

import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class VecNeighborSearchTest {
    @Test
    fun exactSearchPreservesInputIndicesAndCopies() {
        val point = Vec2(1f, 0f)
        val index = vec2NN(listOf(Vec2(4f, 0f), point, Vec2(2f, 0f)), VecNNMode.EXACT)
        point.x = 9f
        val origin = Vec2(0f, 0f)
        val hit = index.nearest(origin)
        assertEquals(1, hit.index)
        assertEquals(1.0, hit.distance)
        hit.point.x = 7f
        assertEquals(1f, index.nearest(origin).point.x)
        assertEquals(listOf(0, 1, 2), index.kNearest(origin, 10).map { it.index }.sorted())
        assertEquals(listOf(1, 2), index.withinRadius(origin, 2.0).map { it.index })
        assertEquals(emptyList(), index.withinRadius(origin, 0.5))
        assertFailsWith<IllegalArgumentException> { index.kNearest(origin, 0) }
    }

    @Test
    fun bothModesKeepCoincidentPointsAndFillShortResults() {
        val origin = Vec3(0f, 0f, 0f)
        val points = listOf(Vec3(0f, 0f, 3f), origin, Vec3(0f, 0f, -1f), origin)
        for (mode in VecNNMode.entries) {
            val index = vec3NN(points, mode)
            assertEquals(listOf(1, 3), index.withinRadius(origin, 0.0).map { it.index })
            assertEquals(points.indices.toSet(), index.kNearest(origin, 4).map { it.index }.toSet())
            assertEquals(0.0, index.nearest(origin).distance)
            assertFailsWith<IllegalArgumentException> { index.withinRadius(origin, -1.0) }
        }
    }
}
