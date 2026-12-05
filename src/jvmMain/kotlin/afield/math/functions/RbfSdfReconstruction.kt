@file:afield.runtime.completion.CompletionCategory("Math")

package afield.math.functions

import afield.math.linalg.Vec2
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Sharp-cornered reconstruction of a 2D signed distance field from grid samples, after
 * "RBF Your SDF" (Cheng and Gingold, ACM TOG, arXiv:2609.06209, CC-BY-4.0): [RbfSdfReconstruction2D]
 * and its [rbfSdfReconstruction2D] builder, built on [RbfField].
 */

/**
 * A smooth field rebuilt from a signed distance field sampled on a grid, which keeps the sharp
 * corners that marching squares cuts off.
 *
 * Each grid sample `x` with distance `d` and gradient `g` says more than its own value: the surface
 * touches the circle of radius `|d|` around `x` at `x − d·g/|g|`. Outside a convex corner every
 * nearby sample's circle touches the corner itself, so these implied points pile up exactly where
 * marching squares, which only sees values along cell edges, has no information. The field here is
 * an [RbfField] through the samples near the surface (with their distances) plus the implied points
 * (with distance 0).
 *
 * The gradient is the central difference of the samples, which is wrong where the stencil straddles
 * a medial axis (a crease of the distance field). Such samples are dropped as implied-point sources
 * when `|g|` strays from 1 by more than [eikonalTolerance]: a true distance field has unit gradient,
 * so a stencil that disagrees with that is mixing two nearest features. Implied points closer than
 * [mergeFraction] of a cell to an already accepted one are merged, which keeps the RBF system well
 * conditioned at a corner where dozens land on the same spot.
 *
 * To scale past a few thousand samples the domain is split into square blocks of [blockCells] cells.
 * Each block fits its own [RbfField] to the data within an [overlapCells] margin, and evaluation
 * blends the blocks with a partition of unity (normalised compactly supported weights), so the cost
 * grows with the number of blocks rather than as the cube of the sample count.
 *
 * @param sdf the sampled field; only read on the grid, once per node.
 */
class RbfSdfReconstruction2D(
    sdf: (Double, Double) -> Double,
    val xMin: Double,
    val xMax: Double,
    val yMin: Double,
    val yMax: Double,
    /** Grid cells along x and y. */
    val nx: Int,
    val ny: Int,
    /** Samples with `|d|` above this many cells are left out: they only describe distance far from the surface. */
    val bandCells: Double = 2.5,
    /** How far `|∇d|` may stray from 1 before a sample's implied point is distrusted. */
    val eikonalTolerance: Double = 0.05,
    /** Implied points nearer than this fraction of a cell to an accepted one are merged into it. */
    val mergeFraction: Double = 0.1,
    /** Block size of the partition of unity, in cells. */
    val blockCells: Int = 12,
    /** Margin each block fits beyond its own extent, in cells. */
    val overlapCells: Int = 4,
    /** The kernel of each block's [RbfField]; the cubic `r³` is scale free and well posed with the affine trend. */
    val kernel: RbfKernel = RbfKernels.cubic,
) {
    init {
        require(nx >= 2 && ny >= 2) { "need at least 2x2 cells, got ${nx}x$ny" }
        require(xMax > xMin && yMax > yMin) { "bounds must have positive extent" }
    }

    /** Cell sizes. */
    val hx = (xMax - xMin) / nx
    val hy = (yMax - yMin) / ny

    private val values = Array(ny + 1) { j -> DoubleArray(nx + 1) { i -> sdf(xMin + i * hx, yMin + j * hy) } }

    /** Points the samples imply lie on the surface, after the eikonal filter and merging. */
    val impliedPoints: List<Vec2>

    /** For each entry of [impliedPoints], how many samples implied it: large counts mark corners. */
    val impliedCounts: List<Int>

    /** The grid samples used as data, each `(x, y, d)`. */
    val bandSamples: List<DoubleArray>

    private class Block(val cx: Double, val cy: Double, val rx: Double, val ry: Double, val field: RbfField?)

    private val blocks: List<Block>

    init {
        val band = bandCells * max(hx, hy)
        val samples = ArrayList<DoubleArray>()
        val implied = ArrayList<DoubleArray>()
        val counts = ArrayList<Int>()
        val merge = mergeFraction * min(hx, hy)
        // spatial hash for merging
        val hash = HashMap<Long, MutableList<Int>>()
        fun key(ix: Int, iy: Int) = (ix.toLong() shl 32) xor (iy.toLong() and 0xffffffffL)
        for (j in 0..ny) for (i in 0..nx) {
            val d = values[j][i]
            if (abs(d) > band) continue
            val x = xMin + i * hx
            val y = yMin + j * hy
            samples += doubleArrayOf(x, y, d)
            val gx = if (i == 0) (values[j][1] - d) / hx else if (i == nx) (d - values[j][nx - 1]) / hx else (values[j][i + 1] - values[j][i - 1]) / (2 * hx)
            val gy = if (j == 0) (values[1][i] - d) / hy else if (j == ny) (d - values[ny - 1][i]) / hy else (values[j + 1][i] - values[j - 1][i]) / (2 * hy)
            val gl = sqrt(gx * gx + gy * gy)
            if (abs(gl - 1.0) > eikonalTolerance) continue
            val px = x - d * gx / gl
            val py = y - d * gy / gl
            val hxk = Math.floorDiv((px / merge).toLong(), 1L).toInt()
            val hyk = Math.floorDiv((py / merge).toLong(), 1L).toInt()
            var found = -1
            loop@ for (a in -1..1) for (b in -1..1) {
                for (k in hash[key(hxk + a, hyk + b)] ?: continue) {
                    val q = implied[k]
                    if ((q[0] - px) * (q[0] - px) + (q[1] - py) * (q[1] - py) < merge * merge) { found = k; break@loop }
                }
            }
            if (found >= 0) { counts[found] = counts[found] + 1; continue }
            // an implied point sitting on a sample would duplicate an RBF centre with a different value
            if (abs(d) < merge) { continue }
            hash.getOrPut(key(hxk, hyk)) { mutableListOf() } += implied.size
            implied += doubleArrayOf(px, py)
            counts += 1
        }
        impliedPoints = implied.map { Vec2(it[0].toFloat(), it[1].toFloat()) }
        impliedCounts = counts
        bandSamples = samples

        val bw = blockCells * hx
        val bh = blockCells * hy
        val mx = overlapCells * hx
        val my = overlapCells * hy
        val bnx = ceil(nx.toDouble() / blockCells).toInt()
        val bny = ceil(ny.toDouble() / blockCells).toInt()
        val list = ArrayList<Block>()
        for (bj in 0 until bny) for (bi in 0 until bnx) {
            val x0 = xMin + bi * bw - mx
            val x1 = min(xMax, xMin + (bi + 1) * bw) + mx
            val y0 = yMin + bj * bh - my
            val y1 = min(yMax, yMin + (bj + 1) * bh) + my
            val field = RbfField(2, kernel)
            for (s in samples) if (s[0] in x0..x1 && s[1] in y0..y1) field.add(s[0], s[1], s[2])
            for (p in implied) if (p[0] in x0..x1 && p[1] in y0..y1) field.add(p[0], p[1], 0.0)
            list += Block((x0 + x1) / 2, (y0 + y1) / 2, (x1 - x0) / 2, (y1 - y0) / 2, if (field.size >= 3) field else null)
        }
        blocks = list
    }

    /** The value of the original grid sample at node `(i, j)`. */
    fun sample(i: Int, j: Int): Double = values[j][i]

    /**
     * The reconstructed distance at `(x, y)`. Far from every block that had data this falls back to
     * bilinear interpolation of the grid, which is all a band-limited fit can say there.
     */
    operator fun invoke(x: Double, y: Double): Double {
        var sum = 0.0
        var weight = 0.0
        for (b in blocks) {
            val f = b.field ?: continue
            val u = (x - b.cx) / b.rx
            val v = (y - b.cy) / b.ry
            if (abs(u) >= 1.0 || abs(v) >= 1.0) continue
            val w = bump(u) * bump(v)
            if (w <= 0.0) continue
            sum += w * f(x, y)
            weight += w
        }
        return if (weight > 1e-12) sum / weight else bilinear(x, y)
    }

    /** Bilinear interpolation of the grid samples, the field marching squares sees. */
    fun bilinear(x: Double, y: Double): Double {
        val fx = ((x - xMin) / hx).coerceIn(0.0, nx.toDouble())
        val fy = ((y - yMin) / hy).coerceIn(0.0, ny.toDouble())
        val i = min(nx - 1, fx.toInt())
        val j = min(ny - 1, fy.toInt())
        val tx = fx - i
        val ty = fy - j
        val a = values[j][i] * (1 - tx) + values[j][i + 1] * tx
        val b = values[j + 1][i] * (1 - tx) + values[j + 1][i + 1] * tx
        return a * (1 - ty) + b * ty
    }

    private fun bump(t: Double): Double {
        val s = 1.0 - t * t
        return if (s <= 0.0) 0.0 else s * s
    }
}

/**
 * Rebuild a sharp-cornered field from [sdf] sampled on an `n`×`n` grid over a square
 * `[-extent, extent]²`; see [RbfSdfReconstruction2D].
 */
fun rbfSdfReconstruction2D(sdf: (Double, Double) -> Double, extent: Double = 1.0, n: Int = 16): RbfSdfReconstruction2D =
    RbfSdfReconstruction2D(sdf, -extent, extent, -extent, extent, n, n)
