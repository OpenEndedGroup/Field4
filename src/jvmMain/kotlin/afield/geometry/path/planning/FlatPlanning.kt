@file:afield.runtime.completion.CompletionCategory("Math")

package afield.geometry.path.planning

import afield.document.properties.Delegation
import afield.geometry.path.FLine
import afield.geometry.path.samplePoints
import kotlin.math.*
import kotlin.random.Random

/**
 * Kinodynamic planning for a car in flat output space, after Clayton Ramsey's "Kinodynamic planning
 * shouldn't scare you" (https://claytonwramsey.com/blog/flat-planning/, arXiv 2603.16059).
 *
 * A kinematic car is differentially flat: its position `y(t) = (x, y)` determines everything else,
 * with heading `atan2(y'_y, y'_x)`, speed `|y'|` and curvature `(y' × y'') / |y'|³`. So a car is
 * planned as a curve in the plane. [FlatSteering] joins two [CarState]s with the polynomial of
 * degree `2r − 1` that matches the position and its first `r − 1` derivatives at both ends, which is
 * also the curve minimising `∫ |y⁽ʳ⁾|² dt` for a fixed duration. Its duration `T*` minimises
 * `∫ |y⁽ʳ⁾|² dt + ρ T`; the derivative of that cost, multiplied by `T²ʳ`, is a polynomial of
 * degree `2r` whose positive real roots [FlatPlanning.durationPolynomial] and
 * [FlatPlanning.polynomialRoots] find. [planFlat] runs a seeded RRT over those steerings around
 * obstacle FLines and returns a [FlatPlan] whose FLines carry [flatHeading], [flatSpeed], [flatCurvature] and
 * [flatTravelTime] on every node. `FlatPlanningTest` covers endpoint matching, the minimum and a maze.
 */

/** Heading in radians recovered from the flat output's velocity at this node. */
var FLine.Node.flatHeading by Delegation<Double?>(null)

/** Speed `|y'|` at this node, in the caller's length units per unit time. */
var FLine.Node.flatSpeed by Delegation<Double?>(null)

/** Signed curvature `(y' × y'') / |y'|³` at this node; positive turns left. */
var FLine.Node.flatCurvature by Delegation<Double?>(null)

/** Time since the start of the steering or plan this node was sampled from. */
var FLine.Node.flatTravelTime by Delegation<Double?>(null)

/**
 * The full state of a kinematic car at one instant. [heading] is in radians, [speed] in length per
 * unit time, [acceleration] is along the heading and [curvature] is `1 / turning radius`, positive
 * to the left. A steering of order `r` uses as many of these as it matches derivatives: `r = 2`
 * reads position, heading and speed; `r = 3` adds acceleration and curvature.
 */
data class CarState(
    val x: Double,
    val y: Double,
    val heading: Double,
    val speed: Double,
    val acceleration: Double = 0.0,
    val curvature: Double = 0.0,
) {
    /**
     * The flat output's derivatives 0 until [count] as `[dx, dy]` pairs: position, `v (cos θ, sin θ)`,
     * `a t̂ + v² κ n̂`, and zero beyond.
     */
    fun flatDerivatives(count: Int): Array<DoubleArray> {
        val c = cos(heading)
        val s = sin(heading)
        return Array(count) { k ->
            when (k) {
                0 -> doubleArrayOf(x, y)
                1 -> doubleArrayOf(speed * c, speed * s)
                2 -> {
                    val normal = speed * speed * curvature
                    doubleArrayOf(acceleration * c - normal * s, acceleration * s + normal * c)
                }
                else -> doubleArrayOf(0.0, 0.0)
            }
        }
    }

    /** Straight-line distance between the two positions. */
    fun distanceTo(o: CarState) = hypot(o.x - x, o.y - y)
}

/**
 * One edge: the degree `2r − 1` polynomial from [start] to [end] over [duration], in time units.
 * [cost] is `∫ |y⁽ʳ⁾|² dt + ρ T` for this duration.
 */
class FlatSteering internal constructor(
    val start: CarState,
    val end: CarState,
    val order: Int,
    val rho: Double,
    val duration: Double,
    private val cx: DoubleArray,
    private val cy: DoubleArray,
) {
    /** `∫ |y⁽ʳ⁾|² dt` over the steering, the effort part of [cost]. */
    val effort: Double = FlatPlanning.effort(start, end, order, duration)

    /** Effort plus `ρ T`. */
    val cost: Double get() = effort + rho * duration

    /** The [k]th time derivative of the flat output at time [t] in `0..duration`, as `[x, y]`. */
    fun derivative(k: Int, t: Double): DoubleArray {
        val s = (t / duration).coerceIn(0.0, 1.0)
        val scale = duration.pow(-k)
        return doubleArrayOf(evalDerivative(cx, k, s) * scale, evalDerivative(cy, k, s) * scale)
    }

    /** Position at time [t]. */
    fun position(t: Double) = derivative(0, t)

    /** Speed `|y'|` at time [t]. */
    fun speed(t: Double): Double = derivative(1, t).let { hypot(it[0], it[1]) }

    /**
     * Heading at time [t] from the velocity. Where the car is at rest the velocity has no direction,
     * and this falls back to the first non-zero higher derivative: the direction the car will start
     * moving in, which need not be the heading it was given.
     */
    fun heading(t: Double): Double {
        for (k in 1..max(1, 2 * order - 1)) {
            val d = derivative(k, t)
            if (hypot(d[0], d[1]) > 1e-9 * duration.pow(-k)) return atan2(d[1], d[0])
        }
        return start.heading
    }

    /** Signed curvature at time [t], or 0 at rest. */
    fun curvature(t: Double): Double {
        val v = derivative(1, t)
        val a = derivative(2, t)
        val sp = hypot(v[0], v[1])
        return if (sp < 1e-9) 0.0 else (v[0] * a[1] - v[1] * a[0]) / (sp * sp * sp)
    }

    /** The full car state at time [t]. */
    fun stateAt(t: Double): CarState {
        val p = position(t)
        val v = derivative(1, t)
        val a = derivative(2, t)
        val sp = hypot(v[0], v[1])
        val along = if (sp < 1e-9) 0.0 else (v[0] * a[0] + v[1] * a[1]) / sp
        return CarState(p[0], p[1], heading(t), sp, along, curvature(t))
    }

    /** Polyline length estimated from [samples] chords. */
    fun length(samples: Int = 64): Double {
        var total = 0.0
        var prev = position(0.0)
        for (i in 1..samples) {
            val p = position(duration * i / samples)
            total += hypot(p[0] - prev[0], p[1] - prev[1])
            prev = p
        }
        return total
    }

    /**
     * This steering as a polyline of [samples] + 1 nodes, each carrying [flatHeading], [flatSpeed],
     * [flatCurvature] and [flatTravelTime] (offset by [timeOffset]). Appends to [into] when given.
     */
    fun toFLine(samples: Int = 48, into: FLine? = null, timeOffset: Double = 0.0): FLine {
        val f = into ?: FLine()
        for (i in 0..samples) {
            val t = duration * i / samples
            val p = position(t)
            if (i == 0 && f.nodes.isEmpty()) f.moveTo(p[0], p[1]) else if (i == 0) continue else f.lineTo(p[0], p[1])
            val n = f.nodes.last()
            n.flatHeading = heading(t)
            n.flatSpeed = speed(t)
            n.flatCurvature = curvature(t)
            n.flatTravelTime = timeOffset + t
        }
        return f
    }

    private fun evalDerivative(c: DoubleArray, k: Int, s: Double): Double {
        var acc = 0.0
        for (j in c.indices.reversed()) {
            if (j < k) break
            acc = acc * s + c[j] * fallingFactorial(j, k)
        }
        // Horner over j >= k computes Σ c_j ff(j,k) s^(j-k).
        return acc
    }
}

/** The steering polynomials, duration solve and polynomial roots behind [FlatSteering]. */
object FlatPlanning {
    private val hermiteCache = HashMap<Int, Array<DoubleArray>>()
    private val gramCache = HashMap<Int, Array<DoubleArray>>()

    /**
     * Inverse of the `2r × 2r` boundary matrix on the unit interval: column `i` holds the monomial
     * coefficients of the Hermite basis polynomial whose `k`th derivative is 1 at one end (rows
     * ordered `(end 0, k = 0..r-1)`, then `(end 1, k = 0..r-1)`) and every other condition is 0.
     */
    internal fun hermiteBasis(r: Int): Array<DoubleArray> = synchronized(hermiteCache) {
        hermiteCache.getOrPut(r) {
            val n = 2 * r
            val m = Array(n) { row ->
                val end = if (row < r) 0.0 else 1.0
                val k = row % r
                DoubleArray(n) { j -> if (j < k) 0.0 else fallingFactorial(j, k) * end.pow(j - k) }
            }
            invert(m)
        }
    }

    /** `G_ij = ∫₀¹ H_i⁽ʳ⁾ H_j⁽ʳ⁾ ds` for the Hermite basis. */
    internal fun gram(r: Int): Array<DoubleArray> = synchronized(gramCache) {
        gramCache.getOrPut(r) {
            val h = hermiteBasis(r)
            val n = 2 * r
            Array(n) { i ->
                DoubleArray(n) { j ->
                    var acc = 0.0
                    for (a in r until n) for (b in r until n) {
                        acc += h[a][i] * h[b][j] * fallingFactorial(a, r) * fallingFactorial(b, r) / (a + b - 2 * r + 1)
                    }
                    acc
                }
            }
        }
    }

    /**
     * Coefficients `a_m`, m = 0..2r−2, with `∫ |y⁽ʳ⁾|² dt = Σ a_m T^(m + 1 − 2r)` for the steering
     * from [a] to [b]: the duration dependence of the effort in closed form.
     */
    fun effortCoefficients(a: CarState, b: CarState, r: Int): DoubleArray {
        val g = gram(r)
        val da = a.flatDerivatives(r)
        val db = b.flatDerivatives(r)
        val d = Array(2 * r) { i -> if (i < r) da[i] else db[i - r] }
        val out = DoubleArray(2 * r - 1)
        for (i in 0 until 2 * r) for (j in 0 until 2 * r) {
            out[i % r + j % r] += g[i][j] * (d[i][0] * d[j][0] + d[i][1] * d[j][1])
        }
        return out
    }

    /** `∫ |y⁽ʳ⁾|² dt` for the steering of duration [t]. */
    fun effort(a: CarState, b: CarState, r: Int, t: Double): Double =
        effortCoefficients(a, b, r).withIndex().sumOf { (m, c) -> c * t.pow(m + 1 - 2 * r) }

    /** The full cost `∫ |y⁽ʳ⁾|² dt + ρ T` as a function of the duration [t]. */
    fun cost(a: CarState, b: CarState, r: Int, rho: Double, t: Double): Double = effort(a, b, r, t) + rho * t

    /**
     * `T²ʳ · dJ/dT` as polynomial coefficients, lowest power first: `ρ T²ʳ + Σ a_m (m + 1 − 2r) T^m`.
     * Its positive real roots are the stationary durations of the cost.
     */
    fun durationPolynomial(a: CarState, b: CarState, r: Int, rho: Double): DoubleArray {
        val c = effortCoefficients(a, b, r)
        val p = DoubleArray(2 * r + 1)
        for (m in c.indices) p[m] = c[m] * (m + 1 - 2 * r)
        p[2 * r] = rho
        return p
    }

    /**
     * All complex roots of the polynomial with coefficients [p] (lowest power first), as
     * `(re, im)` pairs, by Durand–Kerner iteration. Fine for the low degrees used here.
     */
    fun polynomialRoots(p: DoubleArray): List<Pair<Double, Double>> {
        var deg = p.size - 1
        while (deg > 0 && p[deg] == 0.0) deg--
        if (deg < 1) return emptyList()
        val lead = p[deg]
        val c = DoubleArray(deg + 1) { p[it] / lead }
        val bound = 1.0 + (0 until deg).maxOf { abs(c[it]) }
        val re = DoubleArray(deg) { bound * cos(2 * PI * it / deg + 0.4) }
        val im = DoubleArray(deg) { bound * sin(2 * PI * it / deg + 0.4) }
        repeat(500) {
            var change = 0.0
            for (i in 0 until deg) {
                // numerator: polynomial at z_i, Horner in complex arithmetic
                var nr = 1.0; var ni = 0.0
                for (j in deg - 1 downTo 0) {
                    val tr = nr * re[i] - ni * im[i] + c[j]
                    ni = nr * im[i] + ni * re[i]
                    nr = tr
                }
                var dr = 1.0; var di = 0.0
                for (j in 0 until deg) if (j != i) {
                    val xr = re[i] - re[j]; val xi = im[i] - im[j]
                    val tr = dr * xr - di * xi
                    di = dr * xi + di * xr
                    dr = tr
                }
                val den = dr * dr + di * di
                if (den == 0.0) continue
                val qr = (nr * dr + ni * di) / den
                val qi = (ni * dr - nr * di) / den
                re[i] -= qr; im[i] -= qi
                change = max(change, hypot(qr, qi))
            }
            if (change < 1e-14 * bound) return (0 until deg).map { re[it] to im[it] }
        }
        return (0 until deg).map { re[it] to im[it] }
    }

    /**
     * The duration minimising `∫ |y⁽ʳ⁾|² dt + ρ T`: the positive real root of [durationPolynomial]
     * with the lowest cost, polished by Newton steps. Throws when there is none, which happens only
     * when the two states are identical and at rest.
     */
    fun optimalDuration(a: CarState, b: CarState, r: Int, rho: Double): Double {
        require(r in 1..4) { "order r must be 1..4, was $r" }
        require(rho > 0 && rho.isFinite()) { "rho must be positive, was $rho" }
        val p = durationPolynomial(a, b, r, rho)
        val candidates = polynomialRoots(p)
            .filter { (x, y) -> x > 0 && abs(y) <= 1e-6 * max(1.0, abs(x)) }
            .map { (x, _) -> polish(p, x) }
            .filter { it > 0 && it.isFinite() }
        require(candidates.isNotEmpty()) { "no positive duration: the states are identical and at rest" }
        return candidates.minBy { cost(a, b, r, rho, it) }
    }

    /** The steering from [a] to [b] of order [r] with the optimal duration for [rho]. */
    fun steer(a: CarState, b: CarState, r: Int = 3, rho: Double = 1.0): FlatSteering =
        steer(a, b, optimalDuration(a, b, r, rho), r, rho)

    /** The steering from [a] to [b] of order [r] with a fixed [duration]. */
    fun steer(a: CarState, b: CarState, duration: Double, r: Int, rho: Double = 1.0): FlatSteering {
        require(r in 1..4) { "order r must be 1..4, was $r" }
        require(duration > 0 && duration.isFinite()) { "duration must be positive, was $duration" }
        val h = hermiteBasis(r)
        val da = a.flatDerivatives(r)
        val db = b.flatDerivatives(r)
        val cx = DoubleArray(2 * r)
        val cy = DoubleArray(2 * r)
        for (i in 0 until 2 * r) {
            val d = if (i < r) da[i] else db[i - r]
            val scale = duration.pow(i % r)
            for (j in 0 until 2 * r) {
                cx[j] += h[j][i] * d[0] * scale
                cy[j] += h[j][i] * d[1] * scale
            }
        }
        return FlatSteering(a, b, r, rho, duration, cx, cy)
    }

    private fun polish(p: DoubleArray, x0: Double): Double {
        var x = x0
        repeat(20) {
            var v = 0.0; var d = 0.0
            for (j in p.indices.reversed()) { d = d * x + v; v = v * x + p[j] }
            if (d == 0.0) return x
            val step = v / d
            x -= step
            if (abs(step) < 1e-15 * abs(x)) return x
        }
        return x
    }

    private fun invert(m: Array<DoubleArray>): Array<DoubleArray> {
        val n = m.size
        val a = Array(n) { i -> DoubleArray(2 * n) { j -> if (j < n) m[i][j] else if (j - n == i) 1.0 else 0.0 } }
        for (col in 0 until n) {
            val pivot = (col until n).maxBy { abs(a[it][col]) }
            val tmp = a[col]; a[col] = a[pivot]; a[pivot] = tmp
            val pv = a[col][col]
            for (j in 0 until 2 * n) a[col][j] /= pv
            for (row in 0 until n) if (row != col) {
                val f = a[row][col]
                if (f != 0.0) for (j in 0 until 2 * n) a[row][j] -= f * a[col][j]
            }
        }
        return Array(n) { i -> DoubleArray(n) { j -> a[i][j + n] } }
    }
}

internal fun fallingFactorial(n: Int, k: Int): Double {
    var r = 1.0
    for (i in 0 until k) r *= (n - i)
    return r
}

/**
 * Obstacles for a flat plan: each FLine's first closed subpath as a polygon (its nodes when it is
 * made of straight segments, else 96 samples), grown by [clearance], inside the box [minX]..[maxX]
 * × [minY]..[maxY].
 */
class FlatWorld(
    obstacles: List<FLine>,
    val minX: Double,
    val minY: Double,
    val maxX: Double,
    val maxY: Double,
    val clearance: Double = 0.0,
) {
    /** The obstacle polygons as flat `[x0, y0, x1, y1, ...]` arrays. */
    val polygons: List<DoubleArray> = obstacles.mapNotNull { polygonOf(it) }

    /** Whether ([x], [y]) is inside the bounds and at least [clearance] outside every obstacle. */
    fun free(x: Double, y: Double): Boolean {
        if (x < minX + clearance || x > maxX - clearance || y < minY + clearance || y > maxY - clearance) return false
        for (p in polygons) {
            if (inside(p, x, y)) return false
            if (clearance > 0 && edgeDistance(p, x, y) < clearance) return false
        }
        return true
    }

    /**
     * Whether [s] stays free, checking positions at most [step] apart along it, its speed stays at or
     * below [speedLimit], the magnitude of its curvature at or below [curvatureLimit] (a car's
     * tightest turn is `1 / curvatureLimit`) and its sideways acceleration `speed² × curvature` at or
     * below [lateralAccelerationLimit] (what the tyres can hold).
     */
    fun free(
        s: FlatSteering,
        step: Double = max(clearance, 1e-3) * 0.5,
        speedLimit: Double = Double.POSITIVE_INFINITY,
        curvatureLimit: Double = Double.POSITIVE_INFINITY,
        lateralAccelerationLimit: Double = Double.POSITIVE_INFINITY,
    ): Boolean {
        val n = max(8, ceil(s.length(32) / step).toInt())
        for (i in 0..n) {
            val t = s.duration * i / n
            val p = s.position(t)
            if (!free(p[0], p[1])) return false
            if (speedLimit.isFinite() && s.speed(t) > speedLimit) return false
            if (curvatureLimit.isFinite() && abs(s.curvature(t)) > curvatureLimit) return false
            if (lateralAccelerationLimit.isFinite()) {
                val v = s.speed(t)
                if (v * v * abs(s.curvature(t)) > lateralAccelerationLimit) return false
            }
        }
        return true
    }

    private fun polygonOf(f: FLine): DoubleArray? {
        val straight = f.nodes.all { it is FLine.MoveTo || it is FLine.LineTo || it is FLine.Close }
        val pts = if (straight) {
            val first = f.nodes.drop(1).indexOfFirst { it is FLine.MoveTo }.let { if (it < 0) f.nodes.size else it + 1 }
            f.nodes.take(first).mapNotNull { it.toOrNull }.map { it.x.toDouble() to it.y.toDouble() }
        } else f.samplePoints(96).map { it.x.toDouble() to it.y.toDouble() }
        if (pts.size < 3) return null
        return DoubleArray(pts.size * 2) { if (it % 2 == 0) pts[it / 2].first else pts[it / 2].second }
    }

    private fun inside(p: DoubleArray, x: Double, y: Double): Boolean {
        var c = false
        val n = p.size / 2
        var j = n - 1
        for (i in 0 until n) {
            val xi = p[2 * i]; val yi = p[2 * i + 1]; val xj = p[2 * j]; val yj = p[2 * j + 1]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) c = !c
            j = i
        }
        return c
    }

    private fun edgeDistance(p: DoubleArray, x: Double, y: Double): Double {
        val n = p.size / 2
        var best = Double.POSITIVE_INFINITY
        for (i in 0 until n) {
            val j = (i + 1) % n
            val ax = p[2 * i]; val ay = p[2 * i + 1]; val bx = p[2 * j]; val by = p[2 * j + 1]
            val vx = bx - ax; val vy = by - ay
            val vv = vx * vx + vy * vy
            val t = if (vv == 0.0) 0.0 else (((x - ax) * vx + (y - ay) * vy) / vv).coerceIn(0.0, 1.0)
            best = min(best, hypot(x - ax - t * vx, y - ay - t * vy))
        }
        return best
    }
}

/**
 * The result of [planFlat]: the [path] of steerings from start to goal (empty when [found] is
 * false), every [tree] edge the planner kept, and the [iterations] it took.
 */
class FlatPlan(val found: Boolean, val path: List<FlatSteering>, val tree: List<FlatSteering>, val iterations: Int) {
    /** Total cost of [path]. */
    val cost: Double get() = path.sumOf { it.cost }

    /** Total duration of [path]. */
    val duration: Double get() = path.sumOf { it.duration }

    /** The path as one FLine with per-node [flatHeading], [flatSpeed], [flatCurvature] and [flatTravelTime]. */
    fun toFLine(samplesPerEdge: Int = 48): FLine {
        val f = FLine()
        var t = 0.0
        for (s in path) {
            s.toFLine(samplesPerEdge, f, t)
            t += s.duration
        }
        return f
    }

    /** Every tree edge as one FLine of separate subpaths. */
    fun treeFLine(samplesPerEdge: Int = 16): FLine {
        val f = FLine()
        for (s in tree) {
            for (i in 0..samplesPerEdge) {
                val p = s.position(s.duration * i / samplesPerEdge)
                if (i == 0) f.moveTo(p[0], p[1]) else f.lineTo(p[0], p[1])
            }
        }
        return f
    }

    /** The car state at plan time [t], clamped to the plan's duration. */
    fun stateAt(t: Double): CarState {
        var left = t.coerceIn(0.0, duration)
        for (s in path) {
            if (left <= s.duration) return s.stateAt(left)
            left -= s.duration
        }
        return path.last().stateAt(path.last().duration)
    }
}

/**
 * A seeded RRT over [FlatSteering]s from [start] to [goal] in [world].
 *
 * Each iteration samples a state (the goal with probability [goalBias]; otherwise a free position,
 * a heading within [headingSpread] of the direction away from its nearest tree node, and a speed in
 * [minSpeed]..[maxSpeed]), pulls it within [maxEdge] of its nearest
 * tree node, and joins it to whichever of the [neighbours] nearest nodes reaches it most cheaply
 * along a collision-free steering. Every new node also tries to steer straight to the goal when it
 * is within [maxEdge]. With [stopAtFirst] the search ends at the first path; otherwise it keeps the
 * cheapest path found in [iterations]. Every edge also respects [speedLimit], [curvatureLimit] and [lateralAccelerationLimit].
 *
 * With [shortcut] on, the found path is then shortened: from each waypoint, the planner tries to
 * steer straight to the furthest later waypoint it can reach collision-free at lower cost than the
 * legs it replaces, and skips the ones in between. This removes the detours and small loops an RRT
 * leaves where it joined two poorly matched samples.
 */
fun planFlat(
    start: CarState,
    goal: CarState,
    world: FlatWorld,
    r: Int = 3,
    rho: Double = 1.0,
    seed: Long = 1L,
    iterations: Int = 2000,
    maxEdge: Double = (world.maxX - world.minX + world.maxY - world.minY) / 8,
    minSpeed: Double = 0.5,
    maxSpeed: Double = 2.0,
    speedLimit: Double = Double.POSITIVE_INFINITY,
    curvatureLimit: Double = Double.POSITIVE_INFINITY,
    lateralAccelerationLimit: Double = Double.POSITIVE_INFINITY,
    neighbours: Int = 8,
    goalBias: Double = 0.1,
    headingSpread: Double = PI / 3,
    stopAtFirst: Boolean = false,
    shortcut: Boolean = true,
): FlatPlan {
    val random = Random(seed)
    val states = mutableListOf(start)
    val parent = mutableListOf(-1)
    val edges = mutableListOf<FlatSteering?>(null)
    val costTo = mutableListOf(0.0)
    var bestGoal: Pair<Int, FlatSteering>? = null
    var bestCost = Double.POSITIVE_INFINITY

    fun steerOrNull(a: CarState, b: CarState): FlatSteering? = try {
        FlatPlanning.steer(a, b, r, rho).takeIf { world.free(it, speedLimit = speedLimit, curvatureLimit = curvatureLimit, lateralAccelerationLimit = lateralAccelerationLimit) }
    } catch (_: IllegalArgumentException) { null }

    fun tryGoal(i: Int) {
        if (states[i].distanceTo(goal) > maxEdge) return
        val s = steerOrNull(states[i], goal) ?: return
        val c = costTo[i] + s.cost
        if (c < bestCost) { bestCost = c; bestGoal = i to s }
    }

    tryGoal(0)
    var it = 0
    while (it < iterations && !(stopAtFirst && bestGoal != null)) {
        it++
        var sample = if (random.nextDouble() < goalBias) goal else CarState(
            world.minX + random.nextDouble() * (world.maxX - world.minX),
            world.minY + random.nextDouble() * (world.maxY - world.minY),
            0.0,
            minSpeed + random.nextDouble() * (maxSpeed - minSpeed),
        )
        val nearest = states.indices.minBy { states[it].distanceTo(sample) }
        if (sample !== goal) {
            // Face roughly away from the tree, so most new edges are drivable without a U-turn.
            val away = atan2(sample.y - states[nearest].y, sample.x - states[nearest].x)
            sample = sample.copy(heading = away + (random.nextDouble() * 2 - 1) * headingSpread)
        }
        val d = states[nearest].distanceTo(sample)
        if (d > maxEdge) {
            val f = maxEdge / d
            val n = states[nearest]
            sample = sample.copy(x = n.x + (sample.x - n.x) * f, y = n.y + (sample.y - n.y) * f)
        }
        if (!world.free(sample.x, sample.y)) continue
        val near = states.indices.sortedBy { states[it].distanceTo(sample) }.take(neighbours)
        var chosen: Pair<Int, FlatSteering>? = null
        var chosenCost = Double.POSITIVE_INFINITY
        for (i in near) {
            val s = steerOrNull(states[i], sample) ?: continue
            if (costTo[i] + s.cost < chosenCost) { chosenCost = costTo[i] + s.cost; chosen = i to s }
        }
        val (p, s) = chosen ?: continue
        states += sample; parent += p; edges += s; costTo += chosenCost
        tryGoal(states.size - 1)
    }

    val tree = edges.filterNotNull()
    val g = bestGoal ?: return FlatPlan(false, emptyList(), tree, it)
    val path = mutableListOf(g.second)
    var i = g.first
    while (parent[i] >= 0) { path += edges[i]!!; i = parent[i] }
    path.reverse()
    return FlatPlan(true, if (shortcut) shortcutPath(path, ::steerOrNull) else path, tree, it)
}

/**
 * Greedy shortcutting of a steering chain: from each waypoint, join the furthest later waypoint that
 * [steer] reaches (non-null) more cheaply than the legs in between, and continue from there.
 */
internal fun shortcutPath(path: List<FlatSteering>, steer: (CarState, CarState) -> FlatSteering?): List<FlatSteering> {
    if (path.size < 2) return path
    val states = listOf(path.first().start) + path.map { it.end }
    val out = mutableListOf<FlatSteering>()
    var i = 0
    while (i < path.size) {
        var chosen = path[i]
        var next = i + 1
        for (j in states.size - 1 downTo i + 2) {
            val direct = steer(states[i], states[j]) ?: continue
            if (direct.cost < (i until j).sumOf { path[it].cost }) {
                chosen = direct
                next = j
                break
            }
        }
        out += chosen
        i = next
    }
    return out
}
