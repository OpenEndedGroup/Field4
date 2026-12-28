@file:afield.runtime.completion.CompletionCategory("Animation")

/**
 * Stretches of a recording that end close to where they began, and the few poses that make a cycle of one.
 *
 * A recorded movement seldom repeats, but a turn or a swing often comes back near its first pose.
 * [loops] finds those stretches in a list of tracked poses, and [closed] takes evenly spaced poses from one and
 * spreads what is left of the difference over them, so that the last leads into the first.
 *
 * ```kotlin
 * val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) }
 * val best = poses.loops(dt = 4 * dance.frameTime).first()
 * val cycle = poses.closed(best, 6)
 * ```
 *
 * Tests: `MotionLoopsTest`.
 */
package afield.animation.mocap

import afield.math.linalg.Vec3
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A stretch of poses whose end resembles its beginning. Distances are in heights of the performer.
 *
 * @property start the first pose.
 * @property end the pose that resembles it.
 * @property gap how far a point is from where it began, on average, once travel across the floor is taken out.
 * @property motion how far a point strays from its middle position in between, on average.
 */
data class MotionLoop(val start: Int, val end: Int, val gap: Double, val motion: Double)

/**
 * The [count] stretches that come nearest to closing, the best first. Y is up.
 *
 * A stretch is good when its two ends agree in pose and in speed, and a lot happens in between. Travel across the
 * floor does not count against it, but facing another way does. Stretches that nearly coincide are reported once, and
 * points missing from any pose are ignored.
 *
 * @param dt seconds from one pose to the next.
 * @param seconds how long a stretch may last.
 * @param motion the least movement worth reporting, as in [MotionLoop.motion].
 */
fun <K : Any> List<Map<K, Vec3>>.loops(
    dt: Double,
    seconds: ClosedFloatingPointRange<Double> = 0.8..3.0,
    count: Int = 5,
    motion: Double = 0.08,
): List<MotionLoop> {
    require(dt.isFinite() && dt > 0) { "dt must be above 0, got $dt" }
    val keys = if (isEmpty()) emptyList() else first().keys.filter { key -> all { key in it } }
    if (keys.isEmpty() || size < 3) return emptyList()
    val height = map { pose -> keys.maxOf { pose.getValue(it).y } - keys.minOf { pose.getValue(it).y } }.sorted()[size / 2].toDouble()
    if (height <= 0.0) return emptyList()

    // Every pose as one row of numbers, in heights, standing over the middle of its own points.
    val width = 3 * keys.size
    val rows = map { pose ->
        val points = keys.map { pose.getValue(it) }
        val x = points.sumOf { it.x.toDouble() } / keys.size
        val z = points.sumOf { it.z.toDouble() } / keys.size
        DoubleArray(width) { k ->
            val p = points[k / 3]
            when (k % 3) {
                0 -> p.x - x
                1 -> p.y.toDouble()
                else -> p.z - z
            } / height
        }
    }
    val speeds = List(size) { i ->
        val a = max(i - 1, 0)
        val b = minOf(i + 1, lastIndex)
        DoubleArray(width) { (rows[b][it] - rows[a][it]) / ((b - a) * dt) }
    }
    fun apart(a: DoubleArray, b: DoubleArray): Double {
        var sum = 0.0
        for (k in a.indices) sum += (a[k] - b[k]) * (a[k] - b[k])
        return sqrt(sum / keys.size)
    }

    // Running sums, so that the spread of any stretch costs one pass over the points.
    val sums = Array(size + 1) { DoubleArray(width) }
    val squares = DoubleArray(size + 1)
    for (i in indices) {
        for (k in 0 until width) sums[i + 1][k] = sums[i][k] + rows[i][k]
        squares[i + 1] = squares[i] + rows[i].sumOf { it * it }
    }
    fun spread(a: Int, b: Int): Double {
        val n = b - a
        val middle = (0 until width).sumOf { k -> ((sums[b][k] - sums[a][k]) / n).let { it * it } }
        return sqrt(max(0.0, (squares[b] - squares[a]) / n - middle) / keys.size)
    }

    val found = ArrayList<Pair<Double, MotionLoop>>()
    val shortest = max(2, (seconds.start / dt).roundToInt())
    val longest = minOf(lastIndex, (seconds.endInclusive / dt).roundToInt())
    for (length in shortest..longest) for (start in 0 until size - length) {
        val end = start + length
        val moved = spread(start, end)
        if (moved < motion) continue
        val gap = apart(rows[start], rows[end])
        // A tenth of a second at the wrong speed is as bad as the distance it covers.
        found += (gap + 0.1 * apart(speeds[start], speeds[end])) / moved to MotionLoop(start, end, gap, moved)
    }
    found.sortBy { it.first }
    val near = 0.5 / dt
    val kept = ArrayList<MotionLoop>()
    for ((_, loop) in found) {
        if (kept.size >= count) break
        if (kept.all { abs(it.start - loop.start) + abs(it.end - loop.end) > near }) kept += loop
    }
    return kept
}

/**
 * [count] poses spaced evenly along [loop], changed so that one more step leads back to the first. What separates the two ends,
 * travel included, is spread evenly along the way, so the figure stays in one place. A large [MotionLoop.gap] stretches the limbs.
 */
fun <K : Any> List<Map<K, Vec3>>.closed(loop: MotionLoop, count: Int): List<Map<K, Vec3>> {
    require(loop.start in indices && loop.end in indices && loop.start < loop.end) { "$loop is not a stretch of these $size poses" }
    require(count > 0) { "a cycle needs at least one pose, not $count" }
    val first = this[loop.start]
    val last = this[loop.end]
    return List(count) { i ->
        val along = i.toDouble() / count
        val at = loop.start + along * (loop.end - loop.start)
        val a = this[at.toInt()]
        val b = this[minOf(at.toInt() + 1, loop.end)]
        val between = at - at.toInt()
        first.keys.filter { it in last && it in a && it in b }.associateWith { key ->
            fun mixed(of: (Vec3) -> Float): Float {
                val here = of(a.getValue(key)) * (1 - between) + of(b.getValue(key)) * between
                return (here + (of(first.getValue(key)) - of(last.getValue(key))) * along).toFloat()
            }
            Vec3(mixed { it.x }, mixed { it.y }, mixed { it.z })
        }
    }
}
