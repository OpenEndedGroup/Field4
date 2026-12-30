@file:afield.runtime.completion.CompletionCategory("Animation")

/**
 * A performer who always faces you, and whose weight stays on the foot that carries it.
 *
 * A recorded dancer turns and crosses the room, which makes the movement hard to put on something flat that stays where it is. [facing] looks at
 * every pose from its own front, and [standing] then moves each pose so that the foot on the ground keeps still.
 *
 * ```kotlin
 * val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) }
 * val seen = poses.facing("LeftUpLeg", "RightUpLeg").standing(["LeftToeBase", "RightToeBase"])
 * ```
 *
 * Both give poses like the ones they take, so [loops], [closed] and [footfalls] work on the answer.
 *
 * Tests: `MotionFacingTest`.
 */
package afield.animation.mocap

import afield.math.linalg.Vec3
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Every pose turned about the vertical to face the same way. Afterwards x runs from the [left] side to the [right], y is still up, z is
 * towards the front or the back, and the point between the two sides is at x and z of 0.
 *
 * Where the line between the two sides is nearly upright it says little about which way the performer faces, and the last answer is kept.
 *
 * @param left a point on the performer's left, such as a hip.
 * @param right the same point on the other side.
 */
fun <K : Any> List<Map<K, Vec3>>.facing(left: K, right: K): List<Map<K, Vec3>> {
    var acrossX = 1.0
    var acrossZ = 0.0
    return map { pose ->
        val a = requireNotNull(pose[left]) { "there is no $left in a pose of ${pose.keys}" }
        val b = requireNotNull(pose[right]) { "there is no $right in a pose of ${pose.keys}" }
        val dx = (b.x - a.x).toDouble()
        val dz = (b.z - a.z).toDouble()
        val level = hypot(dx, dz)
        if (level > 0.3 * a.distance(b)) {
            acrossX = dx / level
            acrossZ = dz / level
        }
        val x = (a.x + b.x) / 2.0
        val z = (a.z + b.z) / 2.0
        pose.mapValues { (_, p) ->
            Vec3(
                ((p.x - x) * acrossX + (p.z - z) * acrossZ).toFloat(),
                p.y,
                ((p.z - z) * acrossX - (p.x - x) * acrossZ).toFloat(),
            )
        }
    }
}

/**
 * Every pose moved over the floor so that the one of [feet] that is on the ground stays where it is, and the rest of the body moves over it.
 * The ground, the lowest level the feet keep coming back to, is put at y = 0. With both feet down the shift is shared between them.
 *
 * @param feet the keys of the feet: toes usually read better than ankles.
 */
fun <K : Any> List<Map<K, Vec3>>.standing(feet: Collection<K>): List<Map<K, Vec3>> {
    require(feet.isNotEmpty() && all { pose -> feet.all { it in pose } }) { "every pose needs all of the feet $feet" }
    if (isEmpty()) return emptyList()
    val levels = flatMap { pose -> feet.map { pose.getValue(it).y.toDouble() } }.sorted()
    val ground = levels[levels.size / 20]
    val height = max(1e-9, map { pose -> pose.values.maxOf { it.y.toDouble() } - ground }.sorted()[size / 2])
    var x = 0.0
    var z = 0.0
    return mapIndexed { i, pose ->
        if (i > 0) {
            val before = this[i - 1]
            // a foot counts for less the higher it is, and for next to nothing a twentieth of the body up
            val lowest = feet.minOf { min(pose.getValue(it).y, before.getValue(it).y) }
            val weights = feet.map { exp(-(min(pose.getValue(it).y, before.getValue(it).y) - lowest) / (0.01 * height)) }
            for ((foot, weight) in feet.zip(weights)) {
                x -= weight / weights.sum() * (pose.getValue(foot).x - before.getValue(foot).x)
                z -= weight / weights.sum() * (pose.getValue(foot).z - before.getValue(foot).z)
            }
        }
        pose.mapValues { (_, p) -> Vec3((p.x + x).toFloat(), (p.y - ground).toFloat(), (p.z + z).toFloat()) }
    }
}
