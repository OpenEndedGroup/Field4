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
 * conditioned at a corner where dozens land on the same spot. An implied point with no change of sign
 * among the samples around it, or whose interpolated grid value is more than [surfaceTolerance] cells
 * inside, is dropped too: the parts of a `min` union imply their buried edges inside the solid. Only
 * the inside is checked, because interpolation overestimates the distance at a convex corner, which
 * is exactly where implied points matter most.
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
    /** An implied point whose interpolated grid value is more than this many cells inside (negative) is dropped. */
    val surfaceTolerance: Double = 0.25,
    /** Block size of the partition of unity, in cells. */
    val blockCells: Int = 12,
    /** Margin each block fits beyond its own extent, in cells. */
    val overlapCells: Int = 4,
    /** The kernel of each block's [RbfField]; the cubic `r³` is scale free and well posed with the affine trend. */
    val kernel: RbfKernel = RbfKernels.cubic,
    /**
     * Where the four nodes of a cell all trust their gradient and their tangent lines agree on the value
     * to within this many cells, the field is their blended tangent-line prediction instead of the RBF:
     * exact on a straight edge, where the RBF wobbles. `0` turns it off.
     */
    val flatTolerance: Double = 0.05,
) {
    init {
        require(nx >= 2 && ny >= 2) { "need at least 2x2 cells, got ${nx}x$ny" }
        require(xMax > xMin && yMax > yMin) { "bounds must have positive extent" }
    }

    /** Cell sizes. */
    val hx = (xMax - xMin) / nx
    val hy = (yMax - yMin) / ny

    private val values = Array(ny + 1) { j -> DoubleArray(nx + 1) { i -> sdf(xMin + i * hx, yMin + j * hy) } }

    // per-node unit gradient where the central difference passes the eikonal test, else NaN
    private val gradX = Array(ny + 1) { DoubleArray(nx + 1) { Double.NaN } }
    private val gradY = Array(ny + 1) { DoubleArray(nx + 1) { Double.NaN } }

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
            val gx = if (i == 0) (values[j][1] - d) / hx else if (i == nx) (d - values[j][nx - 1]) / hx else (values[j][i + 1] - values[j][i - 1]) / (2 * hx)
            val gy = if (j == 0) (values[1][i] - d) / hy else if (j == ny) (d - values[ny - 1][i]) / hy else (values[j + 1][i] - values[j - 1][i]) / (2 * hy)
            val gl = sqrt(gx * gx + gy * gy)
            if (abs(gl - 1.0) <= eikonalTolerance && i in 1 until nx && j in 1 until ny) { gradX[j][i] = gx / gl; gradY[j][i] = gy / gl }
            samples += doubleArrayOf(x, y, d)
            if (abs(gl - 1.0) > eikonalTolerance) continue
            val px = x - d * gx / gl
            val py = y - d * gy / gl
            // an implied point on top of a grid node would be a second RBF centre there: (nearly) singular
            val nodeX = xMin + Math.round((px - xMin) / hx) * hx
            val nodeY = yMin + Math.round((py - yMin) / hy) * hy
            if ((px - nodeX) * (px - nodeX) + (py - nodeY) * (py - nodeY) < merge * merge) continue
            if (!signChangesNear(px, py) || bilinear(px, py) < -surfaceTolerance * min(hx, hy)) continue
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

    /**
     * Whether the samples in the 4×4 nodes around `(x, y)` include both signs. A true surface point
     * lies where the samples change sign; a union built with `min` is not a distance field inside the
     * solid, and its interior samples imply points on the buried edges of the parts, all inside.
     */
    private fun signChangesNear(x: Double, y: Double): Boolean {
        val i0 = Math.floor((x - xMin) / hx).toInt() - 1
        val j0 = Math.floor((y - yMin) / hy).toInt() - 1
        var negative = false
        var positive = false
        for (j in max(0, j0)..min(ny, j0 + 3)) for (i in max(0, i0)..min(nx, i0 + 3)) {
            if (values[j][i] <= 0.0) negative = true else positive = true
        }
        return negative && positive
    }

    /** The value of the original grid sample at node `(i, j)`. */
    fun sample(i: Int, j: Int): Double = values[j][i]

    /**
     * The reconstructed distance at `(x, y)`. Far from every block that had data this falls back to
     * bilinear interpolation of the grid, which is all a band-limited fit can say there, and so does any
 * point whose interpolated grid value is farther than the band from the surface.
     */
    operator fun invoke(x: Double, y: Double): Double {
        // the fit only has data within the band; beyond it a block extrapolates freely and can invent a
        // stray zero crossing, so far from the surface the grid's own interpolation is the answer
        val grid = bilinear(x, y)
        if (abs(grid) > bandCells * max(hx, hy)) return grid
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
        val rbf = if (weight > 1e-12) sum / weight else grid
        if (flatTolerance <= 0.0) return rbf
        val flat = flatPrediction(x, y) ?: return rbf
        val t = (flat.second / (flatTolerance * min(hx, hy))).coerceIn(0.0, 1.0)
        val s = t * t * (3 - 2 * t)
        return flat.first * (1 - s) + rbf * s
    }

    /**
     * Each corner node of the cell holding `(x, y)` predicts the distance there by extending its own tangent
     * line, `d + g·(p − node)`, which is exact wherever the node and `p` share one straight edge. Returns
     * the bilinearly weighted prediction and the spread of the four, or null unless all four trust their gradient.
     */
    private fun flatPrediction(x: Double, y: Double): Pair<Double, Double>? {
        val i0 = min(nx - 1, max(0, Math.floor((x - xMin) / hx).toInt()))
        val j0 = min(ny - 1, max(0, Math.floor((y - yMin) / hy).toInt()))
        val tx = ((x - xMin) / hx - i0).coerceIn(0.0, 1.0)
        val ty = ((y - yMin) / hy - j0).coerceIn(0.0, 1.0)
        var sum = 0.0
        var wsum = 0.0
        var lo = Double.MAX_VALUE
        var hi = -Double.MAX_VALUE
        for (b in 0..1) for (a in 0..1) {
            val i = i0 + a
            val j = j0 + b
            val gx = gradX[j][i]
            if (gx.isNaN()) return null
            val p = values[j][i] + gx * (x - (xMin + i * hx)) + gradY[j][i] * (y - (yMin + j * hy))
            val w = (if (a == 0) 1 - tx else tx) * (if (b == 0) 1 - ty else ty)
            sum += w * p
            wsum += w
            lo = min(lo, p)
            hi = max(hi, p)
        }
        return (if (wsum > 0.0) sum / wsum else sum) to (hi - lo)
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
    /** An implied point whose interpolated grid value is more than this many cells inside (negative) is dropped. */
    val surfaceTolerance: Double = 0.25,
    /** Block size of the partition of unity, in cells. */
    val blockCells: Int = 6,
    /** Margin each block fits beyond its own extent, in cells. */
    val overlapCells: Int = 2,
    /** The kernel of each block's [RbfField]. */
    val kernel: RbfKernel = RbfKernels.cubic,
    /** As in 2D: within a cell whose eight nodes' tangent planes agree to this many cells, use them; `0` turns it off. */
    val flatTolerance: Double = 0.05,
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

    // unit gradient per interior node, x y z interleaved, NaN where the eikonal test fails
    private val grads = DoubleArray(3 * m * m * m) { Double.NaN }

    /** As in 2D: whether the 4×4×4 nodes around [p] include both signs, so [p] can be on the surface. */
    private fun signChangesNear(p: DoubleArray): Boolean {
        val lo = IntArray(3) { Math.floor((p[it] - min) / h).toInt() - 1 }
        var negative = false
        var positive = false
        for (k in max(0, lo[2])..min(n, lo[2] + 3)) for (j in max(0, lo[1])..min(n, lo[1] + 3)) for (i in max(0, lo[0])..min(n, lo[0] + 3)) {
            if (at(i, j, k) <= 0.0) negative = true else positive = true
        }
        return negative && positive
    }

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
            if (abs(gl - 1.0) <= eikonalTolerance && i in 1 until n && j in 1 until n && k in 1 until n) {
                val g = 3 * ((k * m + j) * m + i)
                grads[g] = gx / gl; grads[g + 1] = gy / gl; grads[g + 2] = gz / gl
            }
            if (abs(gl - 1.0) > eikonalTolerance || abs(d) < merge) continue
            val p = doubleArrayOf(x - d * gx / gl, y - d * gy / gl, z - d * gz / gl)
            // an implied point on top of a grid node would be a second RBF centre there: singular
            val nearestNode = DoubleArray(3) { min + Math.round((p[it] - min) / h) * h }
            if (sqrt((0..2).sumOf { (p[it] - nearestNode[it]).let { e -> e * e } }) < merge) continue
            if (!signChangesNear(p) || trilinear(p[0], p[1], p[2]) < -surfaceTolerance * h) continue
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

    /** The reconstructed distance; trilinear interpolation of the samples beyond the band or where no block reaches. */
    operator fun invoke(x: Double, y: Double, z: Double): Double {
        // as in 2D: beyond the band the blocks have no data, so use the grid's interpolation there
        val grid = trilinear(x, y, z)
        if (abs(grid) > bandCells * h) return grid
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
        val rbf = if (weight > 1e-12) sum / weight else grid
        if (flatTolerance <= 0.0) return rbf
        val flat = flatPrediction(x, y, z) ?: return rbf
        val t = (flat.second / (flatTolerance * h)).coerceIn(0.0, 1.0)
        val s = t * t * (3 - 2 * t)
        return flat.first * (1 - s) + rbf * s
    }

    /** The 3D form of the 2D tangent-line prediction: the eight nodes' tangent planes, trilinearly weighted, and their spread. */
    private fun flatPrediction(x: Double, y: Double, z: Double): Pair<Double, Double>? {
        val p = doubleArrayOf(x, y, z)
        val c = IntArray(3) { min(n - 1, max(0, Math.floor((p[it] - min) / h).toInt())) }
        val t = DoubleArray(3) { ((p[it] - min) / h - c[it]).coerceIn(0.0, 1.0) }
        var sum = 0.0
        var lo = Double.MAX_VALUE
        var hi = -Double.MAX_VALUE
        for (corner in 0 until 8) {
            val i = c[0] + (corner and 1); val j = c[1] + (corner shr 1 and 1); val k = c[2] + (corner shr 2 and 1)
            val g = 3 * ((k * m + j) * m + i)
            if (grads[g].isNaN()) return null
            val v = at(i, j, k) + grads[g] * (x - (min + i * h)) + grads[g + 1] * (y - (min + j * h)) + grads[g + 2] * (z - (min + k * h))
            var w = 1.0
            for (axis in 0..2) w *= if ((corner shr axis and 1) == 0) 1 - t[axis] else t[axis]
            sum += w * v
            lo = min(lo, v)
            hi = max(hi, v)
        }
        return sum to (hi - lo)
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

/**
 * How far a reconstructed outline or surface is from the true one, for comparing
 * [RbfSdfReconstruction2D] / [RbfSdfReconstruction3D] with marching squares and cubes. Distances
 * from the reconstruction to the truth are read off the true signed distance; distances back come
 * from points sampled on the true boundary.
 */
object SdfReconstructionError {
    /**
     * The symmetric Hausdorff distance between [contours] (closed polylines, as `generateIsoContours`
     * returns them) and the zero set of [sdf], sampled as [boundary].
     */
    fun hausdorff2D(contours: List<List<Vec2>>, sdf: (Double, Double) -> Double, boundary: List<Vec2>): Double {
        val segs = contours.flatMap { c -> c.indices.map { k -> c[k] to c[(k + 1) % c.size] } }
        var forward = 0.0
        for ((a, b) in segs) for (s in 0..8) {
            val t = s / 8.0
            forward = max(forward, abs(sdf(a.x + t * (b.x - a.x), a.y + t * (b.y - a.y))))
        }
        var backward = 0.0
        for (p in boundary) {
            var best = Double.MAX_VALUE
            for ((a, b) in segs) {
                val ex = (b.x - a.x).toDouble(); val ey = (b.y - a.y).toDouble()
                val l = ex * ex + ey * ey
                val t = if (l == 0.0) 0.0 else (((p.x - a.x) * ex + (p.y - a.y) * ey) / l).coerceIn(0.0, 1.0)
                val dx = p.x - a.x - t * ex; val dy = p.y - a.y - t * ey
                best = min(best, sqrt(dx * dx + dy * dy))
            }
            backward = max(backward, best)
        }
        return max(forward, backward)
    }

    /**
     * The symmetric Hausdorff distance and the Chamfer distance (the mean of the two mean one-sided
     * distances) between [mesh] and the zero set of [sdf], sampled as [surface] `x, y, z` triples.
     */
    fun mesh(mesh: afield.geometry.mesh.TriMesh, sdf: (Double, Double, Double) -> Double, surface: List<DoubleArray>): Pair<Double, Double> {
        val pos = mesh.positions
        fun vertex(i: Int) = doubleArrayOf(pos[3 * i].toDouble(), pos[3 * i + 1].toDouble(), pos[3 * i + 2].toDouble())
        val tris = (0 until mesh.indices.size / 3).map { t -> arrayOf(vertex(mesh.indices[3 * t]), vertex(mesh.indices[3 * t + 1]), vertex(mesh.indices[3 * t + 2])) }
        var forwardMax = 0.0; var forwardSum = 0.0; var forwardCount = 0
        val barycentric = listOf(0.0 to 0.0, 1.0 to 0.0, 0.0 to 1.0, 1.0 / 3 to 1.0 / 3, 0.5 to 0.0, 0.5 to 0.5, 0.0 to 0.5)
        for ((a, b, c) in tris) for ((u, v) in barycentric) {
            val d = abs(sdf(a[0] + (b[0] - a[0]) * u + (c[0] - a[0]) * v, a[1] + (b[1] - a[1]) * u + (c[1] - a[1]) * v, a[2] + (b[2] - a[2]) * u + (c[2] - a[2]) * v))
            forwardMax = max(forwardMax, d); forwardSum += d; forwardCount++
        }
        val (backwardMax, backwardMean) = backward(tris, surface)
        return max(forwardMax, backwardMax) to 0.5 * (forwardSum / forwardCount + backwardMean)
    }

    /**
     * The largest and the mean distance from the [surface] points to [mesh]: the one-sided half of
     * [mesh], for asking how well one region of the true surface (a concave edge, say) is reached.
     */
    fun meshBackward(mesh: afield.geometry.mesh.TriMesh, surface: List<DoubleArray>): Pair<Double, Double> {
        val pos = mesh.positions
        fun vertex(i: Int) = doubleArrayOf(pos[3 * i].toDouble(), pos[3 * i + 1].toDouble(), pos[3 * i + 2].toDouble())
        return backward((0 until mesh.indices.size / 3).map { t -> arrayOf(vertex(mesh.indices[3 * t]), vertex(mesh.indices[3 * t + 1]), vertex(mesh.indices[3 * t + 2])) }, surface)
    }

    private fun backward(tris: List<Array<DoubleArray>>, surface: List<DoubleArray>): Pair<Double, Double> {
        val cell = 0.1
        fun key(x: Double, y: Double, z: Double) = Triple(Math.floor(x / cell).toInt(), Math.floor(y / cell).toInt(), Math.floor(z / cell).toInt())
        val buckets = HashMap<Triple<Int, Int, Int>, MutableList<Int>>()
        tris.forEachIndexed { t, (a, b, c) ->
            val lo = key(minOf(a[0], b[0], c[0]), minOf(a[1], b[1], c[1]), minOf(a[2], b[2], c[2]))
            val hi = key(maxOf(a[0], b[0], c[0]), maxOf(a[1], b[1], c[1]), maxOf(a[2], b[2], c[2]))
            for (i in lo.first..hi.first) for (j in lo.second..hi.second) for (k in lo.third..hi.third) buckets.getOrPut(Triple(i, j, k)) { mutableListOf() } += t
        }
        var backwardMax = 0.0; var backwardSum = 0.0
        for (p in surface) {
            val k = key(p[0], p[1], p[2])
            var best = Double.MAX_VALUE
            var ring = 1
            while (true) {
                for (i in -ring..ring) for (j in -ring..ring) for (l in -ring..ring)
                    for (t in buckets[Triple(k.first + i, k.second + j, k.third + l)] ?: continue) {
                        val tri = tris[t]
                        best = min(best, pointTriangle(p, tri[0], tri[1], tri[2]))
                    }
                if (best <= (ring - 0.5) * cell || ring >= 6) break
                ring++
            }
            backwardMax = max(backwardMax, best); backwardSum += best
        }
        return backwardMax to backwardSum / surface.size
    }

    /** The distance from [p] to triangle `abc` (Ericson's closest-point regions). */
    fun pointTriangle(p: DoubleArray, a: DoubleArray, b: DoubleArray, c: DoubleArray): Double {
        fun sub(u: DoubleArray, v: DoubleArray) = doubleArrayOf(u[0] - v[0], u[1] - v[1], u[2] - v[2])
        fun dot(u: DoubleArray, v: DoubleArray) = u[0] * v[0] + u[1] * v[1] + u[2] * v[2]
        fun dist(q: DoubleArray) = sqrt(dot(sub(p, q), sub(p, q)))
        fun along(o: DoubleArray, d: DoubleArray, t: Double) = doubleArrayOf(o[0] + d[0] * t, o[1] + d[1] * t, o[2] + d[2] * t)
        val ab = sub(b, a); val ac = sub(c, a); val ap = sub(p, a)
        val d1 = dot(ab, ap); val d2 = dot(ac, ap)
        if (d1 <= 0 && d2 <= 0) return dist(a)
        val bp = sub(p, b); val d3 = dot(ab, bp); val d4 = dot(ac, bp)
        if (d3 >= 0 && d4 <= d3) return dist(b)
        val vc = d1 * d4 - d3 * d2
        if (vc <= 0 && d1 >= 0 && d3 <= 0) return dist(along(a, ab, d1 / (d1 - d3)))
        val cp = sub(p, c); val d5 = dot(ab, cp); val d6 = dot(ac, cp)
        if (d6 >= 0 && d5 <= d6) return dist(c)
        val vb = d5 * d2 - d1 * d6
        if (vb <= 0 && d2 >= 0 && d6 <= 0) return dist(along(a, ac, d2 / (d2 - d6)))
        val va = d3 * d6 - d5 * d4
        if (va <= 0 && (d4 - d3) >= 0 && (d5 - d6) >= 0) return dist(along(b, sub(c, b), (d4 - d3) / ((d4 - d3) + (d5 - d6))))
        val denom = 1.0 / (va + vb + vc)
        val v = vb * denom; val w = vc * denom
        return dist(doubleArrayOf(a[0] + ab[0] * v + ac[0] * w, a[1] + ab[1] * v + ac[1] * w, a[2] + ab[2] * v + ac[2] * w))
    }
}
