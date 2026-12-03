package afield.math.sequence

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DynamicTimeWarpTest {
    @Test
    fun `the optimal path repeats a sample where one sequence holds a value`() {
        val a = doubleArrayOf(0.0, 2.0, 0.0)
        val b = doubleArrayOf(0.0, 2.0, 2.0, 0.0)
        val fit = assertNotNull(dynamicTimeWarp(a.size, b.size, radius = 0.2, stepPenalty = 0.1) { i, j ->
            abs(a[i] - b[j])
        })
        assertEquals(listOf(WarpMatch(0, 0), WarpMatch(1, 1), WarpMatch(1, 2), WarpMatch(2, 3)), fit.path)
        assertEquals(0.1, fit.cost, 1e-12)
    }

    @Test
    fun `endpoints are required even when a diagonal band or a cost blocks the path`() {
        assertNull(dynamicTimeWarp(3, 4, radius = 0.0) { _, _ -> 0.0 })
        assertNull(dynamicTimeWarp(3, 3) { i, _ -> if (i == 1) Double.POSITIVE_INFINITY else 0.0 })
        val fit = assertNotNull(dynamicTimeWarp(1, 4, radius = 0.0) { _, _ -> 1.0 })
        assertEquals((0..3).map { WarpMatch(0, it) }, fit.path)
        assertEquals(1.0, fit.meanCost)
    }
}
