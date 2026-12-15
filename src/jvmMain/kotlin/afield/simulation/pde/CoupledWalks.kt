/**
 * Coupled random walks for solving at many query points at once, after "Constellations of
 * Clusters" (arXiv:2612.21450): query points are grouped into clusters, the walks of one cluster
 * are maximally coupled so that they merge and share one continuation, and clusters draw common
 * random numbers. Every walk keeps exactly the law of an independent walk, so each point's
 * estimate is as noisy as before; what changes is that neighbouring estimates err together
 * (smooth instead of speckled error) and that merged walks are paid for once.
 *
 * Two uniform laws on circles never overlap, so walk-on-spheres walks could only ever be coupled
 * to meet with probability zero. These walks use the ball form of the mean-value property
 * instead: the next point is uniform in the largest empty disk ("walk on balls"), and two such
 * disks overlap, so a maximal coupling merges two walks with probability equal to the overlap of
 * their two laws. [HeatWalks] does the same for the heat equation with Gaussian steps.
 */
package afield.simulation.pde

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** The outcome of solving at many points: one value per query, the work done, and how often walks merged. */
class CoupledResult(
    /** The estimate at each query point, in the order given. */
    val values: DoubleArray,
    /** Walk steps actually taken (one boundary distance query each): the cost. */
    val steps: Long,
    /** How many times one walk merged into another. */
    val merges: Long,
)

/** One walker of a recorded cluster: the points it passed through, whom it merged into (or -1), and the value it reports. */
class CoupledPath(val xs: DoubleArray, val ys: DoubleArray, val mergedInto: Int, val value: Double)

/**
 * Walks from a set of query points together, maximally coupled within clusters.
 *
 * [wos] supplies the boundary, `epsilon` and `maxSteps`; its walk-on-spheres estimator is not
 * used, since sphere steps cannot be coupled to merge (see the file overview). Laplace only: a
 * [WalkOnSpheres] with a source term is refused.
 */
class CoupledWalks(val wos: WalkOnSpheres) {
    init {
        require(wos.source == null) { "coupled walks solve Laplace only; drop the source term" }
    }

    /**
     * Solves at every (xs[i], ys[i]) with [walks] walks per point.
     *
     * With [coupled], points are clustered into square tiles [clusterSize] wide and walks inside a
     * tile are maximally coupled; otherwise every point walks on its own. With
     * [commonRandomNumbers], walk number w of every cluster draws the same random stream, which
     * correlates neighbouring clusters too.
     */
    fun solve(
        xs: DoubleArray,
        ys: DoubleArray,
        walks: Int,
        clusterSize: Double = 0.25,
        coupled: Boolean = true,
        commonRandomNumbers: Boolean = coupled,
        seed: Long = 1,
    ): CoupledResult {
        val clusters = if (coupled) clusters(xs, ys, clusterSize) else List(xs.size) { intArrayOf(it) }
        val sum = DoubleArray(xs.size)
        var steps = 0L
        var merges = 0L
        for ((c, members) in clusters.withIndex()) {
            val cx = DoubleArray(members.size) { xs[members[it]] }
            val cy = DoubleArray(members.size) { ys[members[it]] }
            val out = DoubleArray(members.size)
            for (w in 0 until walks) {
                val random = Random(streamSeed(seed, if (commonRandomNumbers) 0 else c + 1, w))
                val r = walkCluster(cx, cy, random, out, null)
                steps += r.first
                merges += r.second
                for (k in members.indices) sum[members[k]] += out[k]
            }
        }
        for (i in sum.indices) sum[i] /= walks
        return CoupledResult(sum, steps, merges)
    }

    /** One coupled walk from each of the points (xs[i], ys[i]), all in one cluster, recorded for drawing. */
    fun trace(xs: DoubleArray, ys: DoubleArray, random: Random): List<CoupledPath> {
        val out = DoubleArray(xs.size)
        val record = List(xs.size) { ArrayList<Double>() }
        val merged = IntArray(xs.size) { -1 }
        walkCluster(xs, ys, random, out, Recorder(record, merged))
        return List(xs.size) { i ->
            val pts = record[i]
            CoupledPath(DoubleArray(pts.size / 2) { pts[2 * it] }, DoubleArray(pts.size / 2) { pts[2 * it + 1] }, merged[i], out[i])
        }
    }

    internal class Recorder(val points: List<ArrayList<Double>>, val mergedInto: IntArray)

    /** Runs one coupled walk per point; writes each point's sample into [out]; returns (steps, merges). */
    private fun walkCluster(xs: DoubleArray, ys: DoubleArray, random: Random, out: DoubleArray, rec: Recorder?): Pair<Long, Long> {
        val n = xs.size
        val x = xs.copyOf()
        val y = ys.copyOf()
        val r = DoubleArray(n)
        val nx = DoubleArray(n)
        val ny = DoubleArray(n)
        val parent = IntArray(n) { it }
        val alive = BooleanArray(n) { true }
        val q = DoubleArray(2)
        val stepped = IntArray(n)
        var steps = 0L
        var merges = 0L
        rec?.let { for (i in 0 until n) it.points[i].apply { add(x[i]); add(y[i]) } }
        var remaining = n
        var iter = 0
        while (remaining > 0) {
            val last = iter++ >= wos.maxSteps
            for (i in 0 until n) {
                if (!alive[i]) continue
                wos.boundary.closest(x[i], y[i], q)
                steps++
                r[i] = q[0]
                if (q[0] < wos.epsilon || last) {
                    out[i] = q[1]
                    alive[i] = false
                    remaining--
                }
            }
            var ns = 0
            for (i in 0 until n) {
                if (!alive[i]) continue
                // the nearest walker already stepped this round whose disk overlaps ours
                var j = -1
                var best = Double.MAX_VALUE
                for (k in 0 until ns) {
                    val s = stepped[k]
                    val dx = x[s] - x[i]
                    val dy = y[s] - y[i]
                    val d2 = dx * dx + dy * dy
                    if (d2 < best && sqrt(d2) < r[i] + r[s]) { best = d2; j = s }
                }
                if (j >= 0 && coupleDisk(x[j], y[j], r[j], nx[j], ny[j], x[i], y[i], r[i], random, i, nx, ny)) {
                    parent[i] = j
                    alive[i] = false
                    remaining--
                    merges++
                    rec?.let { it.points[i].apply { add(nx[j]); add(ny[j]) }; it.mergedInto[i] = j }
                    continue
                }
                if (j < 0) uniformInDisk(x[i], y[i], r[i], random, i, nx, ny)
                stepped[ns++] = i
            }
            for (k in 0 until ns) {
                val i = stepped[k]
                x[i] = nx[i]
                y[i] = ny[i]
                rec?.points?.get(i)?.apply { add(x[i]); add(y[i]) }
            }
        }
        for (i in 0 until n) {
            var p = i
            while (parent[p] != p) p = parent[p]
            out[i] = out[p]
        }
        return steps to merges
    }

    private fun uniformInDisk(cx: Double, cy: Double, r: Double, random: Random, i: Int, ox: DoubleArray, oy: DoubleArray) {
        val rho = r * sqrt(random.nextDouble())
        val a = random.nextDouble() * 2 * PI
        ox[i] = cx + rho * cos(a)
        oy[i] = cy + rho * sin(a)
    }

    /**
     * Maximal coupling of walker i's next point (uniform in disk (ix, iy, ir)) with walker j's, already
     * drawn at (jnx, jny) uniformly in disk (jx, jy, jr). Returns true if i lands on j's point (they
     * merge); otherwise writes i's point, drawn from the residual of its law, into (ox, oy)[i].
     */
    private fun coupleDisk(
        jx: Double, jy: Double, jr: Double, jnx: Double, jny: Double,
        ix: Double, iy: Double, ir: Double, random: Random, i: Int, ox: DoubleArray, oy: DoubleArray,
    ): Boolean {
        val pj = 1 / (jr * jr)
        val pi = 1 / (ir * ir)
        val dx = jnx - ix
        val dy = jny - iy
        if (dx * dx + dy * dy < ir * ir && random.nextDouble() * pj <= pi) return true
        while (true) {
            uniformInDisk(ix, iy, ir, random, i, ox, oy)
            val ex = ox[i] - jx
            val ey = oy[i] - jy
            val inJ = ex * ex + ey * ey < jr * jr
            if (!inJ || random.nextDouble() * pi > pj) return false
        }
    }

    companion object {
        /** Groups points into square tiles [size] wide; each returned array holds one tile's point indices. */
        fun clusters(xs: DoubleArray, ys: DoubleArray, size: Double): List<IntArray> {
            val map = LinkedHashMap<Long, ArrayList<Int>>()
            for (i in xs.indices) {
                val key = floor(xs[i] / size).toLong() * 1_000_003L + floor(ys[i] / size).toLong()
                map.getOrPut(key) { ArrayList() }.add(i)
            }
            return map.values.map { it.toIntArray() }
        }

        internal fun streamSeed(seed: Long, stream: Int, walk: Int): Long =
            seed * 6364136223846793005L + stream * 1442695040888963407L + walk * 2862933555777941757L
    }
}

/**
 * The heat equation `∂u/∂t = κ Δu` inside [boundary], with a boundary temperature that may change
 * over time, [boundaryValue] (x, y, t), and the temperature [initial] (x, y) everywhere at t = 0.
 *
 * Solved by Feynman-Kac: from (x, t) a Brownian walk runs backwards in time until it reaches the
 * boundary (reporting the boundary value at that earlier time) or time 0 (reporting the initial
 * value). Steps are Gaussian with standard deviation at most [stepFraction] of the distance to the
 * boundary (a fifth by default); a step at least as long as that distance is taken to have crossed the boundary, and
 * the walk stops at the nearest boundary point, as it does once within [epsilon] of it. As in [CoupledWalks], the walks from a cluster
 * of points are maximally coupled; the walkers of one cluster share their time steps, so that two
 * merged walkers agree on time as well as place.
 */
class HeatWalks(
    val boundary: WosBoundary,
    val kappa: Double = 0.1,
    val epsilon: Double = 5e-3,
    val maxSteps: Int = 4000,
    val stepFraction: Double = 0.2,
    val detach: Double = 0.25,
    val boundaryValue: (Double, Double, Double) -> Double,
    val initial: (Double, Double) -> Double = { _, _ -> 0.0 },
) {
    /** Solves at time [t] at every (xs[i], ys[i]) with [walks] walks per point; options as in [CoupledWalks.solve]. */
    fun solve(
        xs: DoubleArray,
        ys: DoubleArray,
        t: Double,
        walks: Int,
        clusterSize: Double = 0.25,
        coupled: Boolean = true,
        commonRandomNumbers: Boolean = coupled,
        seed: Long = 1,
    ): CoupledResult {
        val clusters = if (coupled) CoupledWalks.clusters(xs, ys, clusterSize) else List(xs.size) { intArrayOf(it) }
        val sum = DoubleArray(xs.size)
        var steps = 0L
        var merges = 0L
        for ((c, members) in clusters.withIndex()) {
            val cx = DoubleArray(members.size) { xs[members[it]] }
            val cy = DoubleArray(members.size) { ys[members[it]] }
            val out = DoubleArray(members.size)
            for (w in 0 until walks) {
                val random = Random(CoupledWalks.streamSeed(seed, if (commonRandomNumbers) 0 else c + 1, w))
                val r = walkCluster(cx, cy, t, random, out)
                steps += r.first
                merges += r.second
                for (k in members.indices) sum[members[k]] += out[k]
            }
        }
        for (i in sum.indices) sum[i] /= walks
        return CoupledResult(sum, steps, merges)
    }

    private fun walkCluster(xs: DoubleArray, ys: DoubleArray, t0: Double, random: Random, out: DoubleArray): Pair<Long, Long> {
        val n = xs.size
        val x = xs.copyOf()
        val y = ys.copyOf()
        val nx = DoubleArray(n)
        val ny = DoubleArray(n)
        val d = DoubleArray(n)
        val parent = IntArray(n) { it }
        val alive = BooleanArray(n) { true }
        val stepped = IntArray(n)
        val q = DoubleArray(2)
        val g = DoubleArray(2)
        var steps = 0L
        var merges = 0L
        var remaining = n
        var tau = t0 // time left before t = 0, shared by the cluster
        var iter = 0
        while (remaining > 0) {
            val last = iter++ >= maxSteps
            var dMin = Double.MAX_VALUE
            for (i in 0 until n) {
                if (!alive[i]) continue
                boundary.closest(x[i], y[i], q)
                steps++
                d[i] = q[0]
                if (q[0] < epsilon || last) {
                    boundary.closestPoint(x[i], y[i], g)
                    out[i] = boundaryValue(g[0], g[1], tau)
                    alive[i] = false
                    remaining--
                } else if (tau <= 0) {
                    out[i] = initial(x[i], y[i])
                    alive[i] = false
                    remaining--
                }
            }
            if (remaining == 0) break
            // The shared step is sized for the walker nearest the boundary. One much nearer than the
            // rest would hold them all to its crawl, so it leaves the cluster and finishes alone.
            var dMax = 0.0
            for (i in 0 until n) if (alive[i]) dMax = maxOf(dMax, d[i])
            for (i in 0 until n) {
                if (!alive[i]) continue
                if (remaining > 1 && d[i] < dMax * detach) {
                    val one = DoubleArray(1)
                    steps += walkCluster(doubleArrayOf(x[i]), doubleArrayOf(y[i]), tau, random, one).first
                    out[i] = one[0]
                    alive[i] = false
                    remaining--
                } else dMin = min(dMin, d[i])
            }
            // one shared step: σ = √(2κ dt) ≤ stepFraction·d for the closest walker, and no further back than t = 0
            val dt = min(tau, (dMin * stepFraction).let { it * it } / (2 * kappa))
            val sigma = sqrt(2 * kappa * dt)
            tau -= dt
            if (tau < 1e-12) tau = 0.0
            var ns = 0
            for (i in 0 until n) {
                if (!alive[i]) continue
                var j = -1
                var best = Double.MAX_VALUE
                for (k in 0 until ns) {
                    val s = stepped[k]
                    val dx = x[s] - x[i]
                    val dy = y[s] - y[i]
                    val d2 = dx * dx + dy * dy
                    if (d2 < best && d2 < 64 * sigma * sigma) { best = d2; j = s }
                }
                var same = false
                if (j >= 0) {
                    // maximal coupling of N(x_i, σ²) with j's draw from N(x_j, σ²)
                    if (ln(random.nextDouble()) <= logRatio(nx[j], ny[j], x[i], y[i], x[j], y[j], sigma)) {
                        nx[i] = nx[j]
                        ny[i] = ny[j]
                        same = true
                    } else while (true) {
                        gauss(random, g)
                        nx[i] = x[i] + sigma * g[0]
                        ny[i] = y[i] + sigma * g[1]
                        if (ln(random.nextDouble()) > logRatio(nx[i], ny[i], x[j], y[j], x[i], y[i], sigma)) break
                    }
                } else {
                    gauss(random, g)
                    nx[i] = x[i] + sigma * g[0]
                    ny[i] = y[i] + sigma * g[1]
                }
                // a step as long as the distance to the boundary has crossed it: stop there
                val sx = nx[i] - x[i]
                val sy = ny[i] - y[i]
                if (sx * sx + sy * sy >= d[i] * d[i]) {
                    boundary.closestPoint(x[i], y[i], q)
                    out[i] = boundaryValue(q[0], q[1], tau)
                    alive[i] = false
                    remaining--
                    continue
                }
                if (same) {
                    parent[i] = j
                    alive[i] = false
                    remaining--
                    merges++
                    continue
                }
                stepped[ns++] = i
            }
            for (k in 0 until ns) {
                val i = stepped[k]
                x[i] = nx[i]
                y[i] = ny[i]
            }
        }
        for (i in 0 until n) {
            var p = i
            while (parent[p] != p) p = parent[p]
            out[i] = out[p]
        }
        return steps to merges
    }

    /** ln(φ_a(p) / φ_b(p)) for isotropic Gaussians of equal σ centred at a and b. */
    private fun logRatio(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double, sigma: Double): Double {
        val da = (px - ax) * (px - ax) + (py - ay) * (py - ay)
        val db = (px - bx) * (px - bx) + (py - by) * (py - by)
        return (db - da) / (2 * sigma * sigma)
    }

    private fun gauss(random: Random, out: DoubleArray) {
        val u = 1 - random.nextDouble()
        val m = sqrt(-2 * ln(u))
        val a = 2 * PI * random.nextDouble()
        out[0] = m * cos(a)
        out[1] = m * sin(a)
    }
}
