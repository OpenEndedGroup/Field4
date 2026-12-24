@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.geometry.spatial

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Where a [PointRelaxation]'s points are allowed to be: a plane region, an implicit surface, a
 * triangle mesh, or anything else a point can be projected onto and has a normal.
 *
 * The relaxation moves every point in the tangent plane of the constraint set, then calls
 * [project] to put it back. For the plane that is a clamp and the normal is `+z`; for a surface
 * it is Newton steps along the gradient onto the zero set (`SurfacePoints` in
 * `afield.geometry.mesh`).
 */
interface PointConstraint {
    /**
     * Put `(x, y, z)` onto the constraint set and write the result into [out] (three doubles).
     * [scale] is the local spacing, the length a projection may travel. Returns false when the
     * point cannot be placed, and the relaxation then drops it.
     */
    fun project(x: Double, y: Double, z: Double, scale: Double, out: DoubleArray): Boolean

    /** The unit normal of the constraint set at `(x, y, z)`, into [out] (three doubles). */
    fun normal(x: Double, y: Double, z: Double, scale: Double, out: DoubleArray)

    /**
     * Mirror planes within [reach] of `(x, y, z)`: walls the points should treat as reflecting, so
     * that a point near one feels the mirror images of itself and its neighbours instead of empty
     * space. Write each plane as four doubles `nx, ny, nz, c` (the plane `n · p = c`) into [out],
     * which has room for [MAX_MIRRORS], and return how many. A closed surface has none.
     */
    fun mirrors(x: Double, y: Double, z: Double, reach: Double, out: DoubleArray): Int = 0

    companion object {
        /** The most mirror planes [mirrors] may report for one point. */
        const val MAX_MIRRORS = 4
    }
}

/**
 * The relaxation [afield.geometry.mesh.SurfacePoints] and [PlanePoints] share: points repel their
 * neighbours with a short-range kernel whose reach is a spacing field `h(x)`, move only in the
 * [PointConstraint]'s tangent plane and are projected back onto it, and every [adaptEvery] steps a
 * local support measure fuses points where there are too many and inserts them where there are
 * too few. The count therefore converges to about `∫ dA / (0.866 h²)`, the hexagonal packing at
 * spacing `h`, whatever it started at.
 *
 * The support measure of a point is `1 + Σ (1 − r²/R²)²` over neighbours within `R = 2h`; a
 * hexagonal packing at exactly `h` gives [IDEAL_SUPPORT], 4.75. A point above 1.1 times that is a
 * candidate for fusing, below 0.9 times for an insertion one spacing away from its neighbours'
 * centroid; at most 5% of the points change per pass, and points next to one that changed wait for
 * the next pass. After three quiet passes (fewer than one point in 100 changed) or
 * [maxAdaptPasses] passes, the count freezes, so the motion can decay to rest.
 *
 * Not to be confused with [Stippler], which is Lloyd relaxation: it moves each point to the
 * density-weighted centroid of its Voronoi cell and keeps the count it was given. The two meet in
 * [stippleAdaptive], which lets this relaxation pick the count and Lloyd polish the result.
 *
 * Use the wrappers; this is public so a new constraint (a height field, a sphere of directions) can
 * reuse the same rules.
 *
 * @param constraint where points may be.
 * @param spacing the wanted nearest-neighbour distance at `(x, y, z)`.
 * @param rng random source for the direction of an insertion with no preferred side.
 * @param adaptEvery steps between insert/fuse passes; 0 keeps the count.
 * @param maxAdaptPasses passes after which the count freezes regardless.
 */
class PointRelaxation(
    val constraint: PointConstraint,
    val spacing: (Double, Double, Double) -> Double,
    private val rng: Random,
    val adaptEvery: Int = 4,
    val maxAdaptPasses: Int = 30,
) {
    /** Point `i`'s `x`; valid below [count]. The array is replaced when it grows. */
    var xs = DoubleArray(0)
        private set

    /** Point `i`'s `y`. */
    var ys = DoubleArray(0)
        private set

    /** Point `i`'s `z`; 0 in the plane. */
    var zs = DoubleArray(0)
        private set

    /** The spacing field at point `i`, as of its last move. */
    var hs = DoubleArray(0)
        private set

    /** How many points there are now. */
    var count = 0
        private set

    private val normalOut = DoubleArray(3)
    private val projected = DoubleArray(3)
    private val planes = DoubleArray(4 * PointConstraint.MAX_MIRRORS)
    private var neighbourScratch = IntArray(32)
    private var neighbourScratchSize = 0
    private var cell = 1.0
    private val buckets = HashMap<Long, IntArrayList>()

    /** Steps taken so far. */
    var iterations = 0
        private set

    /** The count after each step; the caller adds the seeded count with [markSeeded]. */
    val countHistory = ArrayList<Int>()

    /** The largest move of each step, in units of the local spacing. */
    val moveHistory = ArrayList<Double>()

    /** False once insert/fuse has gone quiet or run [maxAdaptPasses] passes; the count is frozen. */
    var adapting = true
        private set
    private var quietPasses = 0
    private var adaptPasses = 0

    /** Record the seeded count as the first entry of [countHistory]. */
    fun markSeeded() {
        countHistory.add(count)
    }

    private fun ensureCapacity(k: Int) {
        if (k <= xs.size) return
        val size = max(k, xs.size * 2)
        xs = xs.copyOf(size)
        ys = ys.copyOf(size)
        zs = zs.copyOf(size)
        hs = hs.copyOf(size)
    }

    private fun spacingAt(x: Double, y: Double, z: Double) = spacing(x, y, z).coerceAtLeast(1e-6)

    /** Project `(x, y, z)` onto the constraint and add it; false (and nothing added) if that fails. */
    fun add(x: Double, y: Double, z: Double): Boolean {
        val h0 = spacingAt(x, y, z)
        if (!constraint.project(x, y, z, h0, projected)) return false
        ensureCapacity(count + 1)
        xs[count] = projected[0]
        ys[count] = projected[1]
        zs[count] = projected[2]
        hs[count] = spacingAt(projected[0], projected[1], projected[2])
        count++
        return true
    }

    // --- neighbour grid ---------------------------------------------------------------------

    private fun key(i: Int, j: Int, k: Int): Long =
        ((i + 0x100000).toLong() shl 42) or ((j + 0x100000).toLong() shl 21) or (k + 0x100000).toLong()

    /** Rebuild the spatial hash; the [forNeighbours] queries after it see the current positions. */
    fun rebuildGrid() {
        var hMax = 1e-6
        for (i in 0 until count) hMax = max(hMax, hs[i])
        cell = hMax * SUPPORT
        buckets.values.forEach { it.size = 0 }
        for (i in 0 until count) {
            buckets.getOrPut(key(cellOf(xs[i]), cellOf(ys[i]), cellOf(zs[i]))) { IntArrayList() }.add(i)
        }
    }

    private fun cellOf(v: Double) = floor(v / cell).toInt()

    private inline fun forNeighbours(i: Int, block: (j: Int, dx: Double, dy: Double, dz: Double, r2: Double) -> Unit) {
        val ci = cellOf(xs[i])
        val cj = cellOf(ys[i])
        val ck = cellOf(zs[i])
        for (a in -1..1) for (b in -1..1) for (c in -1..1) {
            val list = buckets[key(ci + a, cj + b, ck + c)] ?: continue
            for (m in 0 until list.size) {
                val j = list.data[m]
                if (j == i) continue
                val dx = xs[i] - xs[j]
                val dy = ys[i] - ys[j]
                val dz = zs[i] - zs[j]
                val r2 = dx * dx + dy * dy + dz * dz
                if (r2 < cell * cell) block(j, dx, dy, dz, r2)
            }
        }
    }

    /**
     * The mirror images, across the walls near point [i], of [i] itself and of its neighbours that
     * land within [i]'s reach. A neighbour whose image is near [i] is itself within about two
     * reaches; the grid only finds those within one cell, so the far images are missed, and their
     * kernel weight is small there.
     */
    private inline fun forMirrorImages(i: Int, block: (dx: Double, dy: Double, dz: Double, r2: Double, hj: Double) -> Unit) {
        val reach = hs[i] * SUPPORT
        val k = constraint.mirrors(xs[i], ys[i], zs[i], reach, planes)
        if (k > 0) {
            neighbourScratchSize = 0
            forNeighbours(i) { j, _, _, _, _ ->
                if (neighbourScratchSize == neighbourScratch.size) neighbourScratch = neighbourScratch.copyOf(neighbourScratchSize * 2)
                neighbourScratch[neighbourScratchSize++] = j
            }
        }
        for (p in 0 until k) {
            val nx = planes[4 * p]
            val ny = planes[4 * p + 1]
            val nz = planes[4 * p + 2]
            val c = planes[4 * p + 3]
            // i itself first, then its neighbours
            var m = -1
            var j = i
            while (true) {
                val s = 2 * (nx * xs[j] + ny * ys[j] + nz * zs[j] - c)
                val dx = xs[i] - (xs[j] - s * nx)
                val dy = ys[i] - (ys[j] - s * ny)
                val dz = zs[i] - (zs[j] - s * nz)
                block(dx, dy, dz, dx * dx + dy * dy + dz * dz, hs[j])
                m++
                if (m >= neighbourScratchSize) break
                j = neighbourScratch[m]
            }
        }
    }

    // --- one frame --------------------------------------------------------------------------

    /**
     * One frame: repel in the tangent plane, project back, and every [adaptEvery] steps insert and
     * fuse. Returns the largest move as a fraction of the local spacing.
     */
    fun step(): Double {
        rebuildGrid()
        val n = count
        val nx = DoubleArray(n)
        val ny = DoubleArray(n)
        val nz = DoubleArray(n)
        val mx = DoubleArray(n)
        val my = DoubleArray(n)
        val mz = DoubleArray(n)
        for (i in 0 until n) {
            constraint.normal(xs[i], ys[i], zs[i], hs[i], normalOut)
            nx[i] = normalOut[0]
            ny[i] = normalOut[1]
            nz[i] = normalOut[2]
            var fx = 0.0
            var fy = 0.0
            var fz = 0.0
            fun push(dx: Double, dy: Double, dz: Double, r2: Double, hj: Double) {
                val reach = 0.5 * (hs[i] + hj) * SUPPORT
                if (r2 < reach * reach && r2 > 0) {
                    val r = sqrt(r2)
                    val t = r / reach
                    // Strongest at contact. A kernel whose force vanishes at t = 0, such as the
                    // derivative of (1 − t²)², lets two points sit on top of each other and act
                    // as one, and a relaxation with it collapses into pairs.
                    val w = (1 - t) * (1 - t)
                    fx += w * dx / r
                    fy += w * dy / r
                    fz += w * dz / r
                }
            }
            forNeighbours(i) { j, dx, dy, dz, r2 -> push(dx, dy, dz, r2, hs[j]) }
            forMirrorImages(i) { dx, dy, dz, r2, hj -> push(dx, dy, dz, r2, hj) }
            val dot = fx * nx[i] + fy * ny[i] + fz * nz[i]
            fx -= dot * nx[i]
            fy -= dot * ny[i]
            fz -= dot * nz[i]
            mx[i] = fx * hs[i] * STEP
            my[i] = fy * hs[i] * STEP
            mz[i] = fz * hs[i] * STEP
            val len = sqrt(mx[i] * mx[i] + my[i] * my[i] + mz[i] * mz[i])
            val cap = hs[i] * MAX_MOVE
            if (len > cap) {
                mx[i] *= cap / len
                my[i] *= cap / len
                mz[i] *= cap / len
            }
        }
        var worst = 0.0
        val keep = BooleanArray(n) { true }
        for (i in 0 until n) {
            val h = hs[i]
            if (constraint.project(xs[i] + mx[i], ys[i] + my[i], zs[i] + mz[i], h, projected)) {
                val dx = projected[0] - xs[i]
                val dy = projected[1] - ys[i]
                val dz = projected[2] - zs[i]
                worst = max(worst, sqrt(dx * dx + dy * dy + dz * dz) / h)
                xs[i] = projected[0]
                ys[i] = projected[1]
                zs[i] = projected[2]
                hs[i] = spacingAt(xs[i], ys[i], zs[i])
            } else {
                keep[i] = false
            }
        }
        compact(keep)
        iterations++
        if (adapting && adaptEvery > 0 && iterations % adaptEvery == 0) adapt(nx, ny, nz)
        moveHistory.add(worst)
        countHistory.add(count)
        return worst
    }

    private fun compact(keep: BooleanArray) {
        var w = 0
        for (i in 0 until count) {
            if (!keep[i]) continue
            xs[w] = xs[i]
            ys[w] = ys[i]
            zs[w] = zs[i]
            hs[w] = hs[i]
            w++
        }
        count = w
    }

    /**
     * The kernel-weighted neighbour count of point [i], mirror images included: the local support
     * measure, [IDEAL_SUPPORT] in a hexagonal packing at spacing `h`. Call [rebuildGrid] first if
     * points have moved.
     */
    fun support(i: Int): Double {
        var s = 1.0
        fun add(r2: Double, hj: Double) {
            val reach = 0.5 * (hs[i] + hj) * SUPPORT
            if (r2 < reach * reach) {
                val t2 = r2 / (reach * reach)
                s += (1 - t2) * (1 - t2)
            }
        }
        forNeighbours(i) { j, _, _, _, r2 -> add(r2, hs[j]) }
        forMirrorImages(i) { _, _, _, r2, hj -> add(r2, hj) }
        return s
    }

    private fun adapt(nx: DoubleArray, ny: DoubleArray, nz: DoubleArray) {
        rebuildGrid()
        val count0 = count
        // The normals were taken before this step's move; points moved a fraction of h, so
        // they are still good enough to pick a tangent direction for an insertion.
        val rho = DoubleArray(count0) { support(it) }
        val keep = BooleanArray(count0) { true }
        val touched = BooleanArray(count0)
        val budget = max(1, (count0 * ADAPT_FRACTION).toInt())
        var fused = 0
        val order = (0 until count0).sortedByDescending { rho[it] }
        for (i in order) {
            if (fused >= budget || rho[i] < IDEAL_SUPPORT * FUSE_ABOVE) break
            if (touched[i]) continue
            keep[i] = false
            touched[i] = true
            forNeighbours(i) { j, _, _, _, _ -> touched[j] = true }
            fused++
        }
        val adds = ArrayList<DoubleArray>()
        for (i in order.asReversed()) {
            if (adds.size >= budget || rho[i] > IDEAL_SUPPORT * INSERT_BELOW) break
            if (touched[i] || !keep[i]) continue
            // Insert one spacing away from the centroid of the neighbours, in the tangent plane.
            var cx = 0.0
            var cy = 0.0
            var cz = 0.0
            forNeighbours(i) { j, dx, dy, dz, _ ->
                touched[j] = true
                cx -= dx
                cy -= dy
                cz -= dz
            }
            var dx = -cx
            var dy = -cy
            var dz = -cz
            val dn = dx * nx[i] + dy * ny[i] + dz * nz[i]
            dx -= dn * nx[i]
            dy -= dn * ny[i]
            dz -= dn * nz[i]
            var l = sqrt(dx * dx + dy * dy + dz * dz)
            if (l < 1e-9 * hs[i]) {
                // No preferred side: a random tangent direction.
                val rx = rng.nextDouble() - 0.5
                val ry = rng.nextDouble() - 0.5
                val rz = rng.nextDouble() - 0.5
                val rn = rx * nx[i] + ry * ny[i] + rz * nz[i]
                dx = rx - rn * nx[i]
                dy = ry - rn * ny[i]
                dz = rz - rn * nz[i]
                l = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-12)
            }
            touched[i] = true
            val s = hs[i] / l
            adds.add(doubleArrayOf(xs[i] + dx * s, ys[i] + dy * s, zs[i] + dz * s))
        }
        compact(keep)
        for (a in adds) add(a[0], a[1], a[2])
        if (fused + adds.size <= max(1, count0 / 100)) quietPasses++ else quietPasses = 0
        adaptPasses++
        if (quietPasses >= 3 || adaptPasses >= maxAdaptPasses) adapting = false
    }

    /**
     * [step] until the largest move falls below [tolerance] and the count has held still for two
     * adapt periods, or [iterations] run out.
     */
    fun relax(iterations: Int = 100, tolerance: Double = 0.0): PointRelaxation {
        repeat(iterations) {
            val move = step()
            if (move < tolerance && countHistory.size > 2 * max(1, adaptEvery) &&
                countHistory.takeLast(2 * max(1, adaptEvery)).distinct().size == 1
            ) return this
        }
        return this
    }

    /**
     * Each point's nearest-neighbour distance divided by the spacing it wants. 1 everywhere is a
     * perfect packing; the spread is the regularity, the mean whether the count is right. Mirror
     * images do not count as neighbours.
     */
    fun spacingRatios(): DoubleArray {
        rebuildGrid()
        return DoubleArray(count) { i ->
            var best = Double.MAX_VALUE
            forNeighbours(i) { _, _, _, _, r2 -> best = min(best, r2) }
            if (best == Double.MAX_VALUE) Double.NaN else sqrt(best) / hs[i]
        }
    }

    private class IntArrayList {
        var data = IntArray(8)
        var size = 0
        fun add(v: Int) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = v
        }
    }

    companion object {
        /** Area of one point's cell in a hexagonal packing at unit spacing, √3/2. */
        const val HEX_AREA = 0.8660254037844386

        /** Kernel reach in units of spacing; the second hexagonal ring (√3 h) is inside it. */
        const val SUPPORT = 2.0

        /** [support] of a hexagonal packing at exactly spacing h: 1 + 6·(1 − ¼)² + 6·(1 − ¾)². */
        const val IDEAL_SUPPORT = 1.0 + 6 * 0.5625 + 6 * 0.0625

        private const val FUSE_ABOVE = 1.1
        private const val INSERT_BELOW = 0.9
        private const val ADAPT_FRACTION = 0.05
        private const val STEP = 0.25
        private const val MAX_MOVE = 0.25
    }
}
