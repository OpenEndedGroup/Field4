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

/**
 * The 3D counterpart of [RbfSdfReconstruction2D]: a signed distance field sampled on an
 * `n`×`n`×`n` grid over a cube, rebuilt as a blend of per-block [RbfField]s through the samples near
 * the surface and the surface points their tangent spheres imply. Polygonize it with
 * `marchingCubes` on a finer grid than the samples to see the sharp edges and corners that
 * marching cubes on the samples themselves bevels.
 *
 * The parameters mean what they mean in 2D. The defaults use smaller blocks, because a block's
 * dense solve grows as the cube of the samples in it and a 3D block holds many more.
 *
 * @param sdf the sampled field; only read on the grid, once per node.
 */
class RbfSdfReconstruction3D(
    sdf: (Double, Double, Double) -> Double,
    /** The lower corner of the sampled cube along each axis. */
    val min: Double,
    /** The upper corner of the sampled cube along each axis. */
    val max: Double,
    /** Grid cells along each axis. */
    val n: Int,
    /** Samples with `|d|` above this many cells are left out. */
    val bandCells: Double = 2.0,
    /** How far `|∇d|` may stray from 1 before a sample's implied point is distrusted. */
    val eikonalTolerance: Double = 0.05,
    /** Implied points nearer than this fraction of a cell to an accepted one are merged into it. */
    val mergeFraction: Double = 0.15,
    /** Block size of the partition of unity, in cells. */
    val blockCells: Int = 6,
    /** Margin each block fits beyond its own extent, in cells. */
    val overlapCells: Int = 2,
    /** The kernel of each block's [RbfField]. */
    val kernel: RbfKernel = RbfKernels.cubic,
) {
    init {
        require(n >= 2) { "need at least 2 cells per axis, got $n" }
        require(max > min) { "bounds must have positive extent" }
    }

    /** The cell size. */
    val h = (max - min) / n

    private val m = n + 1
    private val values = DoubleArray(m * m * m).also { v ->
        for (k in 0..n) for (j in 0..n) for (i in 0..n) v[(k * m + j) * m + i] = sdf(min + i * h, min + j * h, min + k * h)
    }

    private fun at(i: Int, j: Int, k: Int) = values[(k * m + j) * m + i]

    private fun derivative(c: Int, lo: Double, mid: Double, hi: Double): Double =
        if (c == 0) (hi - mid) / h else if (c == n) (mid - lo) / h else (hi - lo) / (2 * h)

    /** Implied surface points as `x, y, z` triples, after the eikonal filter and merging. */
    val impliedPoints: List<DoubleArray>

    /** The grid samples used as data, each `(x, y, z, d)`. */
    val bandSamples: List<DoubleArray>

    private class Block(val c: DoubleArray, val r: DoubleArray, val field: RbfField)

    private val blocks: List<Block>

    init {
        val band = bandCells * h
        val merge = mergeFraction * h
        val samples = ArrayList<DoubleArray>()
        val implied = ArrayList<DoubleArray>()
        val hash = HashMap<Triple<Int, Int, Int>, MutableList<Int>>()
        for (k in 0..n) for (j in 0..n) for (i in 0..n) {
            val d = at(i, j, k)
            if (abs(d) > band) continue
            val x = min + i * h; val y = min + j * h; val z = min + k * h
            samples += doubleArrayOf(x, y, z, d)
            val gx = derivative(i, if (i > 0) at(i - 1, j, k) else d, d, if (i < n) at(i + 1, j, k) else d)
            val gy = derivative(j, if (j > 0) at(i, j - 1, k) else d, d, if (j < n) at(i, j + 1, k) else d)
            val gz = derivative(k, if (k > 0) at(i, j, k - 1) else d, d, if (k < n) at(i, j, k + 1) else d)
            val gl = sqrt(gx * gx + gy * gy + gz * gz)
            if (abs(gl - 1.0) > eikonalTolerance || abs(d) < merge) continue
            val p = doubleArrayOf(x - d * gx / gl, y - d * gy / gl, z - d * gz / gl)
            // an implied point on top of a grid node would be a second RBF centre there: singular
            val nearestNode = DoubleArray(3) { min + Math.round((p[it] - min) / h) * h }
            if (sqrt((0..2).sumOf { (p[it] - nearestNode[it]).let { e -> e * e } }) < merge) continue
            val cell = Triple(Math.floor(p[0] / merge).toInt(), Math.floor(p[1] / merge).toInt(), Math.floor(p[2] / merge).toInt())
            var duplicate = false
            search@ for (a in -1..1) for (b in -1..1) for (c in -1..1) {
                for (q in hash[Triple(cell.first + a, cell.second + b, cell.third + c)] ?: continue) {
                    val o = implied[q]
                    val dx = o[0] - p[0]; val dy = o[1] - p[1]; val dz = o[2] - p[2]
                    if (dx * dx + dy * dy + dz * dz < merge * merge) { duplicate = true; break@search }
                }
            }
            if (duplicate) continue
            hash.getOrPut(cell) { mutableListOf() } += implied.size
            implied += p
        }
        impliedPoints = implied
        bandSamples = samples

        val bs = blockCells * h
        val margin = overlapCells * h
        val count = ceil(n.toDouble() / blockCells).toInt()
        val list = ArrayList<Block>()
        for (bk in 0 until count) for (bj in 0 until count) for (bi in 0 until count) {
            val lo = DoubleArray(3); val hi = DoubleArray(3)
            for ((axis, b) in intArrayOf(bi, bj, bk).withIndex()) {
                lo[axis] = min + b * bs - margin
                hi[axis] = min(max, min + (b + 1) * bs) + margin
            }
            fun inside(p: DoubleArray) = p[0] in lo[0]..hi[0] && p[1] in lo[1]..hi[1] && p[2] in lo[2]..hi[2]
            val field = RbfField(3, kernel)
            for (s in samples) if (inside(s)) field.add(doubleArrayOf(s[0], s[1], s[2]), s[3])
            for (p in implied) if (inside(p)) field.add(p, 0.0)
            if (field.size < 8) continue
            list += Block(DoubleArray(3) { (lo[it] + hi[it]) / 2 }, DoubleArray(3) { (hi[it] - lo[it]) / 2 }, field)
        }
        blocks = list
    }

    /** The reconstructed distance; trilinear interpolation of the samples where no block reaches. */
    operator fun invoke(x: Double, y: Double, z: Double): Double {
        var sum = 0.0
        var weight = 0.0
        val p = doubleArrayOf(x, y, z)
        for (b in blocks) {
            var w = 1.0
            for (axis in 0..2) {
                val t = (p[axis] - b.c[axis]) / b.r[axis]
                val s = 1.0 - t * t
                if (s <= 0.0) { w = 0.0; break }
                w *= s * s
            }
            if (w <= 0.0) continue
            sum += w * b.field(p)
            weight += w
        }
        return if (weight > 1e-12) sum / weight else trilinear(x, y, z)
    }

    /** Trilinear interpolation of the grid samples, the field marching cubes sees. */
    fun trilinear(x: Double, y: Double, z: Double): Double {
        fun split(v: Double): Pair<Int, Double> {
            val f = ((v - min) / h).coerceIn(0.0, n.toDouble())
            val i = min(n - 1, f.toInt())
            return i to f - i
        }
        val (i, tx) = split(x); val (j, ty) = split(y); val (k, tz) = split(z)
        fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t
        val c00 = lerp(at(i, j, k), at(i + 1, j, k), tx)
        val c10 = lerp(at(i, j + 1, k), at(i + 1, j + 1, k), tx)
        val c01 = lerp(at(i, j, k + 1), at(i + 1, j, k + 1), tx)
        val c11 = lerp(at(i, j + 1, k + 1), at(i + 1, j + 1, k + 1), tx)
        return lerp(lerp(c00, c10, ty), lerp(c01, c11, ty), tz)
    }
}

/** Rebuild [sdf] sampled on an `n`³ grid over `[-extent, extent]³`; see [RbfSdfReconstruction3D]. */
fun rbfSdfReconstruction3D(sdf: (Double, Double, Double) -> Double, extent: Double = 1.0, n: Int = 12): RbfSdfReconstruction3D =
    RbfSdfReconstruction3D(sdf, -extent, extent, n)
