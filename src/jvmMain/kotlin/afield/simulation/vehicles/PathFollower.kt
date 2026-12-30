package afield.simulation.vehicles

import afield.geometry.path.FLine
import afield.geometry.path.planning.flatSpeed
import kotlin.math.*

/**
 * A driver that follows a path FLine with a [Car]: pure-pursuit steering toward a point a little way
 * ahead on the path, and throttle and brake toward the speed the path asks for.
 *
 *     val follower = PathFollower(plan.toFLine())
 *     loop { follower.drive(car, car.dt); car.step() }
 *
 * The path is read once, as a polyline through its nodes, in metres. Each node's
 * [afield.geometry.path.planning.flatSpeed] (set by a flat-output plan) is the target speed there;
 * nodes without one use [defaultSpeed]; the target is the slowest of these over the next
 * [brakingPreview] seconds of travel, so the car brakes before a slow stretch. The steering aims the rear axle at the point
 * [lookahead] + [lookaheadTime] × speed metres further along the path, with the bicycle-model angle
 * `atan(2 L sin α / d)`, so it turns as tightly as the path does without being told the curvature.
 * The car looks for its place on the path only a short way ahead of where it last was, so a path
 * that crosses itself is followed in order. [finished] is set, and the car braked to a stop, once it
 * passes the end.
 *
 * @param path the path to follow, in the car's world metres.
 */
class PathFollower(
    path: FLine,
    /** Look-ahead distance at rest, m. */
    var lookahead: Double = 2.5,
    /** Extra look-ahead per m/s of speed, s. */
    var lookaheadTime: Double = 0.3,
    /** Throttle per m/s below the target speed. */
    var speedGain: Double = 0.6,
    /** Brake per m/s above the target speed. */
    var brakeGain: Double = 0.3,
    /** Target speed where a node gives none, m/s. */
    var defaultSpeed: Double = 6.0,
    /** Seconds of travel ahead over which the slowest asked-for speed is the target. */
    var brakingPreview: Double = 1.2,
    /** Most throttle the follower uses; a rear-driven car on full throttle in a bend spins. */
    var maxThrottle: Double = 0.6,
    /** Steering limit, radians. */
    var maxSteer: Double = 0.6,
    /** Fastest the steering may move, rad/s. */
    var steerRate: Double = 6.0,
) {
    private val xs: DoubleArray
    private val ys: DoubleArray
    private val speeds: DoubleArray
    private val along: DoubleArray

    /** Index of the path point the car was last nearest to. */
    var progress = 0
        private set

    /** Whether the car has passed the end of the path. */
    var finished = false
        private set

    init {
        val pts = path.nodes.mapNotNull { n -> n.toOrNull?.let { Triple(it.x.toDouble(), it.y.toDouble(), n.flatSpeed) } }
        require(pts.size >= 2) { "a path to follow needs at least two points" }
        xs = DoubleArray(pts.size) { pts[it].first }
        ys = DoubleArray(pts.size) { pts[it].second }
        speeds = DoubleArray(pts.size) { pts[it].third ?: defaultSpeed }
        along = DoubleArray(pts.size)
        for (i in 1 until pts.size) along[i] = along[i - 1] + hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
    }

    /** Length of the path, m. */
    val length: Double get() = along.last()

    /** Distance along the path of the point the car was last nearest to, m. */
    val distanceAlong: Double get() = along[progress]

    /** Shortest distance from ([x], [y]) to the path polyline, m. */
    fun distanceTo(x: Double, y: Double): Double {
        var best = Double.POSITIVE_INFINITY
        for (i in 0 until xs.size - 1) best = min(best, segmentDistance(i, x, y))
        return best
    }

    /** Forget the progress, for a fresh run along the same path. */
    fun reset() {
        progress = 0
        finished = false
    }

    /** Sets [car]'s steering, throttle and brake for the next [dt] seconds. */
    fun drive(car: Car, dt: Double) {
        // Advance the place on the path, looking a bounded distance ahead only.
        val window = along[progress] + 10.0 + car.speed * 1.0
        var bestI = progress
        var bestD = Double.POSITIVE_INFINITY
        var i = progress
        while (i < xs.size && along[i] <= window) {
            val d = hypot(xs[i] - car.x, ys[i] - car.y)
            if (d < bestD) { bestD = d; bestI = i }
            i++
        }
        progress = bestI
        if (progress == xs.size - 1) finished = true

        if (finished) {
            car.inputs.throttle = 0.0
            car.inputs.brake = 1.0
            return
        }

        val reach = lookahead + lookaheadTime * car.speed
        val target = pointAt(along[progress] + reach)
        val rx = car.x - cos(car.heading) * car.params.cgToRear
        val ry = car.y - sin(car.heading) * car.params.cgToRear
        val dx = target.first - rx
        val dy = target.second - ry
        val alpha = atan2(dy, dx) - car.heading
        val d = max(hypot(dx, dy), 1e-3)
        val steer = atan(2 * car.params.wheelbase * sin(alpha) / d).coerceIn(-maxSteer, maxSteer)
        val ds = steerRate * dt
        car.inputs.steer += (steer - car.inputs.steer).coerceIn(-ds, ds)

        // The slowest speed the path asks for over the next [brakingPreview] seconds of travel, so the
        // car brakes before a slow corner rather than in it.
        val here = along[progress]
        val ahead = here + lookahead + brakingPreview * car.speed
        var wanted = speedAt(here)
        var s = here
        while (s < ahead) {
            s += 0.5
            wanted = min(wanted, speedAt(s))
        }
        val error = wanted - car.speed
        car.inputs.throttle = (speedGain * error + 0.1).coerceIn(0.0, maxThrottle)
        car.inputs.brake = if (error < -0.5) (-brakeGain * error).coerceIn(0.0, 1.0) else 0.0
    }

    private fun index(s: Double): Int {
        var lo = 0
        var hi = along.size - 1
        if (s >= along[hi]) return hi - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) / 2
            if (along[mid] <= s) lo = mid else hi = mid
        }
        return lo
    }

    private fun pointAt(s: Double): Pair<Double, Double> {
        if (s >= along.last()) return xs.last() to ys.last()
        val i = index(s)
        val f = ((s - along[i]) / max(along[i + 1] - along[i], 1e-9)).coerceIn(0.0, 1.0)
        return (xs[i] + (xs[i + 1] - xs[i]) * f) to (ys[i] + (ys[i + 1] - ys[i]) * f)
    }

    private fun speedAt(s: Double): Double {
        if (s >= along.last()) return speeds.last()
        val i = index(s)
        val f = ((s - along[i]) / max(along[i + 1] - along[i], 1e-9)).coerceIn(0.0, 1.0)
        return speeds[i] + (speeds[i + 1] - speeds[i]) * f
    }

    private fun segmentDistance(i: Int, x: Double, y: Double): Double {
        val vx = xs[i + 1] - xs[i]
        val vy = ys[i + 1] - ys[i]
        val vv = vx * vx + vy * vy
        val t = if (vv == 0.0) 0.0 else (((x - xs[i]) * vx + (y - ys[i]) * vy) / vv).coerceIn(0.0, 1.0)
        return hypot(x - xs[i] - t * vx, y - ys[i] - t * vy)
    }
}
