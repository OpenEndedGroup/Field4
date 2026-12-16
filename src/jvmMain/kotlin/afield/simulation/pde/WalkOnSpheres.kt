/**
 * Walk on Spheres: a grid-free Monte Carlo solver for the 2D Laplace and Poisson equations.
 *
 * The estimator follows Muller's walk on spheres as surveyed in Sawhney et al. and extended in
 * "Beyond Spheres and Stars: Unified Gaussian Level-Set Walks for Higher-Order Kinetic Diffusion"
 * (arXiv:2612.06344). From a query point, step to a uniformly random point on the largest circle
 * that fits inside the domain (radius = distance to the boundary) and repeat until within an
 * epsilon shell of the boundary; the Dirichlet value there is one sample of the solution. A
 * Poisson source term is added by sampling the circle's Green's function at each step.
 *
 * This is the CPU reference; it needs no grid, so the boundary can be any set of closed [FLine]s.
 */
package afield.simulation.pde

import afield.geometry.path.FLine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * A boundary made of straight segments, each carrying Dirichlet values at its two ends that are
 * interpolated linearly along it.
 */
class WosBoundary(private val segments: DoubleArray, private val values: DoubleArray) {
    /** Number of segments. */
    val size: Int get() = values.size / 2

    init {
        require(segments.size == values.size * 2) { "4 coordinates and 2 values per segment" }
    }

    /** Distance from (x, y) to the nearest segment and the boundary value at that closest point. */
    fun closest(x: Double, y: Double, out: DoubleArray) {
        var best = Double.MAX_VALUE
        var bestValue = 0.0
        for (i in 0 until size) {
            val ax = segments[4 * i]
            val ay = segments[4 * i + 1]
            val bx = segments[4 * i + 2]
            val by = segments[4 * i + 3]
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (((x - ax) * dx + (y - ay) * dy) / len2).coerceIn(0.0, 1.0)
            val px = ax + t * dx - x
            val py = ay + t * dy - y
            val d2 = px * px + py * py
            if (d2 < best) {
                best = d2
                bestValue = values[2 * i] * (1 - t) + values[2 * i + 1] * t
            }
        }
        out[0] = sqrt(best)
        out[1] = bestValue
    }

    /** The point on the boundary nearest (x, y), written into out[0], out[1]. */
    fun closestPoint(x: Double, y: Double, out: DoubleArray) {
        var best = Double.MAX_VALUE
        for (i in 0 until size) {
            val ax = segments[4 * i]
            val ay = segments[4 * i + 1]
            val dx = segments[4 * i + 2] - ax
            val dy = segments[4 * i + 3] - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (((x - ax) * dx + (y - ay) * dy) / len2).coerceIn(0.0, 1.0)
            val px = ax + t * dx
            val py = ay + t * dy
            val d2 = (px - x) * (px - x) + (py - y) * (py - y)
            if (d2 < best) {
                best = d2
                out[0] = px
                out[1] = py
            }
        }
    }

    /** Calls [block] with each segment's ends (ax, ay, bx, by) and its end values (va, vb). */
    fun forEachSegment(block: (ax: Double, ay: Double, bx: Double, by: Double, va: Double, vb: Double) -> Unit) {
        for (i in 0 until size) {
            block(segments[4 * i], segments[4 * i + 1], segments[4 * i + 2], segments[4 * i + 3], values[2 * i], values[2 * i + 1])
        }
    }

    companion object {
        /**
         * Builds a boundary from [pieces], each an [FLine] held at one constant value. Lines are used as
         * drawn, so an open edge stays open and a closed curve (a circle) closes itself; curved
         * stretches are sampled every [spacing] units and straight runs kept as single segments.
         */
        fun pieces(pieces: List<Pair<FLine, Double>>, spacing: Float = 0.05f): WosBoundary {
            val seg = ArrayList<Double>()
            val v = ArrayList<Double>()
            for ((line, value) in pieces) {
                val pts = line.sampleByDistance(spacing).toMutableList()
                if (pts.isEmpty()) continue
                // sampling stops short of the end unless the length divides evenly: add the end itself
                val c = line.cursor()
                c.setD(c.lengthD())
                val end = c.position()
                val dx = pts.last().x - end.x
                val dy = pts.last().y - end.y
                if (dx * dx + dy * dy > 1e-12f) pts.add(end)
                // a straight run sampled into many pieces is one segment: drop the points along it
                var k = 1
                while (k < pts.size - 1) {
                    val ux = pts[k].x - pts[k - 1].x
                    val uy = pts[k].y - pts[k - 1].y
                    val vx = pts[k + 1].x - pts[k].x
                    val vy = pts[k + 1].y - pts[k].y
                    val cross = ux * vy - uy * vx
                    if (abs(cross) <= 1e-6f * (ux * ux + uy * uy + vx * vx + vy * vy) && ux * vx + uy * vy > 0) pts.removeAt(k) else k++
                }
                for (i in 0 until pts.size - 1) {
                    seg.add(pts[i].x.toDouble()); seg.add(pts[i].y.toDouble())
                    seg.add(pts[i + 1].x.toDouble()); seg.add(pts[i + 1].y.toDouble())
                    v.add(value); v.add(value)
                }
            }
            return WosBoundary(seg.toDoubleArray(), v.toDoubleArray())
        }

        /**
         * Builds a boundary from [lines], sampled every [spacing] units, taking the Dirichlet value
         * at each sample from [value].
         */
        fun fromLines(lines: List<FLine>, spacing: Float, value: (Double, Double) -> Double): WosBoundary {
            val seg = ArrayList<Double>()
            val v = ArrayList<Double>()
            for (line in lines) {
                val pts = line.sampleByDistance(spacing).toMutableList()
                if (pts.size < 2) continue
                pts.add(pts[0])
                for (i in 0 until pts.size - 1) {
                    val ax = pts[i].x.toDouble()
                    val ay = pts[i].y.toDouble()
                    val bx = pts[i + 1].x.toDouble()
                    val by = pts[i + 1].y.toDouble()
                    seg.add(ax); seg.add(ay); seg.add(bx); seg.add(by)
                    v.add(value(ax, ay)); v.add(value(bx, by))
                }
            }
            return WosBoundary(seg.toDoubleArray(), v.toDoubleArray())
        }

        /** A closed polygon through ([xs], [ys]) with Dirichlet data [value]. */
        fun polygon(xs: DoubleArray, ys: DoubleArray, value: (Double, Double) -> Double): WosBoundary {
            val n = xs.size
            val seg = DoubleArray(4 * n)
            val v = DoubleArray(2 * n)
            for (i in 0 until n) {
                val j = (i + 1) % n
                seg[4 * i] = xs[i]; seg[4 * i + 1] = ys[i]; seg[4 * i + 2] = xs[j]; seg[4 * i + 3] = ys[j]
                v[2 * i] = value(xs[i], ys[i]); v[2 * i + 1] = value(xs[j], ys[j])
            }
            return WosBoundary(seg, v)
        }
    }
}

/**
 * Solves Laplace (or Poisson, with [source]) in the region enclosed by [boundary].
 *
 * Solves `-Δu = f` with `u = g` on the boundary; `f` is [source] and `g` the boundary values.
 * [epsilon] is the stopping shell and [maxSteps] caps a walk that wanders.
 */
class WalkOnSpheres(
    val boundary: WosBoundary,
    val epsilon: Double = 1e-3,
    val maxSteps: Int = 256,
    val source: ((Double, Double) -> Double)? = null,
) {
    /** One walk from (x, y): a single unbiased-up-to-epsilon sample of u(x, y). */
    fun walk(x0: Double, y0: Double, random: Random): Double {
        val q = DoubleArray(2)
        var x = x0
        var y = y0
        var acc = 0.0
        repeat(maxSteps) {
            boundary.closest(x, y, q)
            val r = q[0]
            if (r < epsilon) return acc + q[1]
            if (source != null) {
                // Sample y in the disk with density proportional to G(x, y) = ln(R/ρ)/(2π):
                // ∫G = R²/4, so the contribution is (R²/4) f(y) with ρ drawn from that radial law.
                val rho = r * sampleGreenRadius(random)
                val a = random.nextDouble() * 2 * PI
                acc += r * r / 4 * source.invoke(x + rho * cos(a), y + rho * sin(a))
            }
            val a = random.nextDouble() * 2 * PI
            x += r * cos(a)
            y += r * sin(a)
        }
        boundary.closest(x, y, q)
        return acc + q[1]
    }

    /**
     * One walk from (x, y), recorded: every circle it jumped across, in order, and the boundary value
     * it ended on. The same estimator as [walk] without a source term, kept for drawing the method.
     */
    fun trace(x0: Double, y0: Double, random: Random): WosTrace {
        val q = DoubleArray(2)
        val steps = ArrayList<WosStep>()
        var x = x0
        var y = y0
        repeat(maxSteps) {
            boundary.closest(x, y, q)
            val r = q[0]
            if (r < epsilon) return WosTrace(steps, x, y, q[1])
            steps.add(WosStep(x, y, r))
            val a = random.nextDouble() * 2 * PI
            x += r * cos(a)
            y += r * sin(a)
        }
        boundary.closest(x, y, q)
        return WosTrace(steps, x, y, q[1])
    }

    /** Mean of [walks] walks from (x, y). */
    fun solve(x: Double, y: Double, walks: Int, random: Random = Random(1)): Double {
        var s = 0.0
        repeat(walks) { s += walk(x, y, random) }
        return s / walks
    }

    private fun sampleGreenRadius(random: Random): Double {
        // Radial density on [0,1] ∝ s·ln(1/s); rejection against the bound 1/e on s ln(1/s).
        while (true) {
            val s = random.nextDouble()
            if (s > 0 && random.nextDouble() * (1 / Math.E) <= s * ln(1 / s)) return s
        }
    }
}

/** One jump of a walk: the circle centred at ([x], [y]) with radius [r], the distance to the boundary there. */
data class WosStep(val x: Double, val y: Double, val r: Double)

/** A recorded walk: its [steps], where it stopped ([endX], [endY]) inside the epsilon shell, and the boundary [value] it picked up. */
data class WosTrace(val steps: List<WosStep>, val endX: Double, val endY: Double, val value: Double)
