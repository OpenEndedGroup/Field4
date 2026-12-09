package afield.geometry.kinematics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SurfaceStepClearanceTest {
    private val positions = doubleArrayOf(
        0.0, 0.0, 0.0,
        1.0, 0.0, 0.0,
        0.0, 1.0, 0.0,
        0.0, 0.0, 1.0,
        1.0, 0.0, 1.0,
        0.0, 1.0, 1.0,
    )
    private val indices = intArrayOf(0, 1, 2, 3, 4, 5)

    @Test
    fun limitsAPassThroughThatLeavesTheEndpointsSeparated() {
        val displacement = DoubleArray(positions.size)
        for (v in 3..5) displacement[3 * v + 2] = -2.0
        val local = DoubleArray(6) { 1.0 }
        val accepted = SurfaceStepClearance(positions, indices).fraction(positions, displacement, local)
        assertTrue(accepted in 0.35..0.45)
        assertTrue(local.all { it < 1.0 })
    }

    @Test
    fun commonTranslationDoesNotConsumeClearance() {
        val displacement = DoubleArray(positions.size) { if (it % 3 == 2) 2.0 else 0.0 }
        assertEquals(1.0, SurfaceStepClearance(positions, indices).fraction(positions, displacement))
    }
}
