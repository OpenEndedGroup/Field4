package afield.animation.mocap

import afield.io.mocap.Bvh
import afield.math.linalg.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MotionLoopsTest {
    private val dt = 1.0 / 30

    // An arm that goes round once every 45 poses while the figure drifts along z, standing still before and after.
    private fun turning(scale: Float = 1f, drift: Float = 0.02f): List<Map<String, Vec3>> =
        (0 until 135).map { i ->
            val a = 2 * PI * (i - 45).coerceIn(0, 45) / 45
            val z = i * drift
            mapOf(
                "foot" to Vec3(0f, 0f, z * scale),
                "head" to Vec3(0f, 1.7f * scale, z * scale),
                "hand" to Vec3(cos(a).toFloat() * scale, 1.2f * scale, (z + sin(a).toFloat()) * scale),
            )
        }

    @Test
    fun findsTheTurn() {
        val best = turning().loops(dt).first()
        assertTrue(abs(best.start - 45) <= 3 && abs(best.end - 90) <= 3, "$best")
        assertTrue(best.gap < 0.02, "$best")
    }

    @Test
    fun unitsDoNotMatter() {
        val small = turning().loops(dt).first()
        val large = turning(scale = 40f).loops(dt).first()
        assertEquals(small.start to small.end, large.start to large.end)
        assertEquals(small.gap, large.gap, 1e-4)
    }

    @Test
    fun aStillFigureHasNone() {
        assertEquals(emptyList(), List(90) { turning()[0] }.loops(dt))
        assertEquals(emptyList(), emptyList<Map<String, Vec3>>().loops(dt))
    }

    @Test
    fun aClosedLoopStaysPutAndMeetsItself() {
        val poses = turning()
        val cycle = poses.closed(MotionLoop(45, 90, 0.0, 0.0), 45)
        // The travel is gone: the foot is where it started in every pose.
        cycle.forEach { assertEquals(poses[45].getValue("foot").z, it.getValue("foot").z, 1e-4f) }
        // The step from the last pose back to the first is no longer than any other.
        val steps = cycle.indices.map { cycle[it].getValue("hand").distance(cycle[(it + 1) % 45].getValue("hand")) }
        assertEquals(steps.min(), steps.max(), 1e-3f)
    }

    @Test
    fun aRecordedDanceHasATurnThatCloses() {
        val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/05_07.bvh.gz")
        val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) }
        val best = poses.loops(4 * dance.frameTime, seconds = 1.0..2.0).first()
        // The turn on one leg, about five seconds in.
        assertTrue(best.start in 140..150 && best.end in 183..193, "$best")
        assertTrue(best.gap < 0.12 && best.motion > 0.2, "$best")
    }
}
