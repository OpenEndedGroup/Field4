package afield.animation.mocap

import afield.math.linalg.Vec3
import afield.math.linalg.vec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Poses turned to the front, and moved so that the foot on the ground stays put. */
class MotionFacingTest {
    /** A figure whose right hand is out to the side and in front, turned by [angle] and standing at ([x], [z]). */
    private fun figure(angle: Double, x: Double, z: Double): Map<String, Vec3> =
        mapOf("left" to vec(-1, 10, 0), "right" to vec(1, 10, 0), "hand" to vec(6, 15, 2), "head" to vec(0, 20, 0)).mapValues { (_, p) ->
            Vec3((p.x * cos(angle) - p.z * sin(angle) + x).toFloat(), p.y, (p.x * sin(angle) + p.z * cos(angle) + z).toFloat())
        }

    @Test
    fun aTurningFigureKeepsFacingTheSameWay() {
        val seen = List(40) { figure(2 * PI * it / 40, 3.0 * it, -2.0 * it) }.facing("left", "right")
        for (pose in seen) {
            assertTrue(pose.getValue("hand").distance(vec(6, 15, 2)) < 1e-3, "the hand is at ${pose.getValue("hand")}")
            assertTrue(pose.getValue("left").distance(vec(-1, 10, 0)) < 1e-3)
        }
    }

    @Test
    fun anUprightPairOfHipsKeepsTheLastDirection() {
        val turned = figure(PI / 2, 0.0, 0.0)
        val onEdge = turned + ("left" to vec(0, 9, 0)) + ("right" to vec(0.01, 11, 0))
        val seen = listOf(turned, onEdge).facing("left", "right")
        assertEquals(6f, seen[1].getValue("hand").x, 0.05f)
        assertFailsWith<IllegalArgumentException> { listOf(turned).facing("left", "elsewhere") }
    }

    /** Hips that stay at 0 while each foot in turn swings back along the ground, as in [facing]'s answer for someone walking sideways. */
    private fun steps(): List<Map<String, Vec3>> = List(80) { i ->
        val along = (i % 20) / 20.0
        val leftDown = i / 20 % 2 == 0
        val down = 2 - 4 * along
        val up = -2 + 4 * along
        val lift = 5 + 3 * sin(PI * along)
        mapOf(
            "hips" to vec(0, 14, 0),
            "left" to (if (leftDown) vec(down, 5, 0) else vec(up, lift, 0)),
            "right" to (if (leftDown) vec(up, lift, 0) else vec(down, 5, 0)),
        )
    }

    @Test
    fun theFootOnTheGroundStaysAndTheBodyMovesOverIt() {
        val seen = steps().standing(listOf("left", "right"))
        // in the middle of each step one foot carries everything
        for (step in 0 until 4) {
            val foot = if (step % 2 == 0) "left" else "right"
            val at = (5..15).map { seen[step * 20 + it].getValue(foot) }
            assertTrue(at.all { abs(it.x - at[0].x) < 0.05 }, "the standing foot slid from ${at.first().x} to ${at.last().x}")
            assertEquals(0f, at[0].y, 1e-4f)
        }
        assertTrue(seen.last().getValue("hips").x > 10, "four steps should carry the body along")
        assertEquals(emptyList(), emptyList<Map<String, Vec3>>().standing(listOf("left")))
        assertFailsWith<IllegalArgumentException> { steps().standing(listOf("tail")) }
    }
}
