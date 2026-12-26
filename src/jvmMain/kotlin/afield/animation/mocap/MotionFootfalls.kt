@file:afield.runtime.completion.CompletionCategory("Animation")

/**
 * Where and when a performer's feet hold the ground, read out of a list of tracked poses.
 *
 * A pose here is what every `trackedPoints(...)` returns: a position for each named point. So the same call
 * works for a [Bvh][afield.io.mocap.Bvh] take, a motion recording or a live body.
 *
 * ```kotlin
 * val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) }
 * val steps = poses.footfalls(["LeftToeBase", "RightToeBase"], dt = 4 * dance.frameTime)
 * ```
 *
 * Tests: `MotionFootfallsTest`.
 */
package afield.animation.mocap

import afield.math.linalg.Vec3

/**
 * One foot landing and holding still.
 *
 * @property foot the key of the foot in the poses.
 * @property start the pose in which it lands.
 * @property end the first pose after it leaves, or the number of poses if it never does.
 * @property at where it held: the average of its positions, in the poses' own units.
 */
data class MotionFootfall<K : Any>(val foot: K, val start: Int, val end: Int, val at: Vec3)

/**
 * Every landing of [feet] in this list of poses, in the order they happen. Y is up.
 *
 * A foot lands when it is near the ground and has almost stopped, and leaves once it is clearly higher or
 * faster than that, so a foot that trembles or turns on the spot counts once. The ground is the lowest level
 * the feet keep coming back to. [near] and [still] are fractions of the performer's height, so they mean the
 * same in metres and in inches. A foot already down in the first pose counts as landing there, and one missing
 * from a pose has left the ground.
 *
 * @param feet the keys to watch: toes usually read better than ankles, which stay off the ground.
 * @param dt seconds from one pose to the next.
 * @param near how far above the ground still counts as on it.
 * @param still the fastest a landed foot may slide, in heights per second.
 * @param hold the shortest contact worth reporting, in seconds.
 */
fun <K : Any> List<Map<K, Vec3>>.footfalls(
    feet: Collection<K>,
    dt: Double,
    near: Double = 0.05,
    still: Double = 0.5,
    hold: Double = 0.1,
): List<MotionFootfall<K>> {
    require(dt.isFinite() && dt > 0) { "dt must be above 0, got $dt" }
    val levels = feet.flatMap { foot -> mapNotNull { it[foot]?.y?.toDouble() } }.sorted()
    if (levels.isEmpty()) return emptyList()
    val ground = levels[levels.size / 20]
    val heights = filter { it.isNotEmpty() }.map { pose -> pose.values.maxOf { it.y.toDouble() } - ground }.sorted()
    val height = heights[heights.size / 2]
    val falls = ArrayList<MotionFootfall<K>>()
    for (foot in feet) {
        fun speed(i: Int): Double {
            val a = (i - 1).coerceAtLeast(0)
            val b = (i + 1).coerceAtMost(lastIndex)
            val p = this[a][foot] ?: return 0.0
            val q = this[b][foot] ?: return 0.0
            return if (a == b) 0.0 else p.distance(q) / ((b - a) * dt)
        }
        fun within(i: Int, slack: Double): Boolean {
            val p = this[i][foot] ?: return false
            return p.y - ground < near * height * slack && speed(i) < still * height * slack
        }
        var i = 0
        while (i < size) {
            if (!within(i, 1.0)) {
                i++
                continue
            }
            val start = i
            while (i < size && within(i, 2.0)) i++
            if ((i - start) * dt < hold) continue
            val at = Vec3()
            for (k in start until i) at.add(this[k].getValue(foot))
            falls += MotionFootfall(foot, start, i, at.mul(1f / (i - start)))
        }
    }
    return falls.sortedBy { it.start }
}
