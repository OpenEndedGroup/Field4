package afield.animation.mocap

import afield.io.mocap.Bvh
import afield.math.linalg.Vec3
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MotionFootfallsTest {
    private val dt = 1.0 / 30

    // Two feet taking turns: each holds for 12 poses, then swings 0.8 forward in 12. The head is at 1.7.
    private fun walk(scale: Float = 1f, tremble: Float = 0f): List<Map<String, Vec3>> =
        (0 until 96).map { i ->
            fun foot(phase: Int): Vec3 {
                val k = i + phase
                val swing = ((k % 24) - 12).coerceAtLeast(0) / 12f
                val lift = 0.25f * sin(swing * Math.PI).toFloat()
                val shake = if (k % 24 in 3..9) tremble * (if (k % 2 == 0) 1 else -1) else 0f
                return Vec3(0.1f * scale, (0.02f + lift) * scale, ((k / 24 + swing) * 0.8f + shake) * scale)
            }
            mapOf("left" to foot(0), "right" to foot(12), "head" to Vec3(0f, 1.7f * scale, i * 0.033f * scale))
        }

    @Test
    fun aWalkAlternates() {
        val falls = walk().footfalls(listOf("left", "right"), dt)
        assertEquals(listOf("left", "right"), falls.map { it.foot }.distinct())
        falls.zipWithNext { a, b -> assertTrue(a.foot != b.foot, "$a then $b") }
        // One landing per foot per 24 poses, 0.8 apart, held where the foot stood.
        val left = falls.filter { it.foot == "left" }
        assertEquals(4, left.size)
        left.forEachIndexed { k, f ->
            assertEquals(0.8f * k, f.at.z, 0.03f)
            assertTrue(abs(f.start - 24 * k) <= 2 && abs(f.end - (24 * k + 12)) <= 2, "$f")
        }
    }

    @Test
    fun aTremblingFootLandsOnce() {
        // The shake is faster than `still`, slower than twice it, so only leaving and landing again would count it twice.
        val steady = walk().footfalls(listOf("left"), dt).size
        val poses = walk()
        val shaken = poses.mapIndexed { i, pose ->
            val p = pose.getValue("left")
            // 1.7 tall, so `still` is 0.85 a second: drift at 1.2 for two poses in the middle of each hold
            val drift = when (i % 24) {
                in 0..4 -> 0f
                5 -> 0.04f
                in 6..11 -> 0.08f
                else -> 0f
            }
            pose + ("left" to Vec3(p.x + drift, p.y, p.z))
        }
        assertEquals(steady, shaken.footfalls(listOf("left"), dt).size)
    }

    @Test
    fun unitsDoNotMatter() {
        val metres = walk().footfalls(listOf("left", "right"), dt)
        val inches = walk(39.37f).footfalls(listOf("left", "right"), dt)
        assertEquals(metres.map { Triple(it.foot, it.start, it.end) }, inches.map { Triple(it.foot, it.start, it.end) })
    }

    @Test
    fun aMissingFootHasLeft() {
        val poses = walk().mapIndexed { i, pose -> if (i in 28..31) pose - "left" else pose }
        val before = walk().footfalls(listOf("left"), dt)
        val after = poses.footfalls(listOf("left"), dt)
        assertEquals(before.size + 1, after.size)
        assertTrue(after.any { it.end == 28 } && after.any { it.start == 32 })
        assertEquals(emptyList(), poses.map { it - "left" }.footfalls(listOf("left"), dt))
        // A pose with nobody in it is a gap, not an error.
        assertEquals(after.size, (poses + emptyMap()).footfalls(listOf("left"), dt).size)
    }

    @Test
    fun aRecordedDanceAcrossTheFloor() {
        val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/05_14.bvh.gz")
        val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) }
        val falls = poses.footfalls(listOf("LeftToeBase", "RightToeBase"), 4 * dance.frameTime)
        // She crosses from z = 40 to z = -43 on alternate feet.
        falls.zipWithNext { a, b -> assertTrue(a.foot != b.foot, "$a then $b") }
        assertTrue(falls.size in 9..12, "${falls.size} footfalls")
        assertTrue(falls.first().at.z > 30 && falls.last().at.z < -30)
    }
}
