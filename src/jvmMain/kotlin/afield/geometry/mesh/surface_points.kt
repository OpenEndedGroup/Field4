@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.geometry.mesh

import afield.geometry.path.FLine
import afield.geometry.spatial.AxisAlignedBoundingBox3D
import afield.graphics.render.color
import afield.graphics.render.pointSize
import afield.graphics.render.pointed
import afield.graphics.render.stroked
import afield.math.linalg.Vec4
import afield.math.linalg.Vec3
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Evenly spaced points on the zero set of a [ScalarField3D], relaxed frame by frame.
 *
 * The 3D, surface-bound cousin of [afield.geometry.spatial.Stippler]. Points repel their
 * neighbours with a short-range kernel whose reach is set by a spacing field `h(x)`, move only
 * in the tangent plane, and are put back on the surface after every move by Newton steps along
 * the gradient, so no attraction force is needed to hold them there (the Witkin–Heckbert line,
 * after [Globally Adaptive and Locally Regular Point Discretization of Implicit Surface
 * Geometries](https://arxiv.org/abs/2605.03803)). Every few steps a local support measure, a
 * kernel-weighted neighbour count compared with what a hexagonal packing at spacing `h` would
 * give, removes points where there are too many and inserts them where there are too few, so
 * the count converges to about `∫ dA / (0.866 h²)` without being told.
 *
 * ```kotlin
 * val torus = sdfTorus(1.0, 0.4)
 * val pts = SurfacePoints(torus, boundsAround(radius = 1.5), spacing = { 0.08 })
 * pts.relax(200)
 * println(pts.summary())
 * ```
 *
 * [step] is one frame, so a box can draw [positions] after each one and watch the points
 * settle. Any `(Vec3) -> Float` works: the `sdf…` family, `SolidExpr.toScalarField()`, a
 * [sampledField3D]. The field does not have to be a true distance, only smooth enough near its
 * zero set for a gradient to point across it.
 *
 * @param field negative inside, positive outside; the surface is its zero set.
 * @param bounds where the surface is. Seeding marches the field over it, and points that leave
 *   it are dropped.
 * @param spacing the wanted distance to the nearest neighbour at a point on the surface.
 *   [curvatureSpacing] builds one from the field.
 * @param initialCount how many points to start with; `null` estimates the converged count from a
 *   coarse march. Starting far off is allowed, and the insert/fuse rule then has to do the work.
 * @param seed for the initial placement and the direction of inserted points.
 * @param adaptEvery steps between insert/fuse passes; 0 turns adaptation off and keeps the count.
 * @param maxAdaptPasses insert/fuse passes after which the count is frozen regardless, so a
 *   spacing that never lets the count go quiet (a steep graded band) still lets the motion decay.
 */
class SurfacePoints(
    val field: ScalarField3D,
    val bounds: AxisAlignedBoundingBox3D,
    val spacing: (Vec3) -> Double,
    initialCount: Int? = null,
    seed: Int = 1,
    val adaptEvery: Int = 4,
    val maxAdaptPasses: Int = 30,
) {
    private val rng = Random(seed)
    private var xs = DoubleArray(0)
    private var ys = DoubleArray(0)
    private var zs = DoubleArray(0)
    private var hs = DoubleArray(0)
    private var n = 0
    private val probe = Vec3()
    private val g = DoubleArray(3)
    private val projected = DoubleArray(3)
    private var cell = 1.0
    private val buckets = HashMap<Long, IntArrayList>()

    /** Steps taken so far. */
    var iterations = 0
        private set

    /** The point count after each step, starting with the seeded count. */
    val countHistory = ArrayList<Int>()

    /** The largest tangential move of each step, in units of the local spacing. */
    val moveHistory = ArrayList<Double>()

    /** The count a hexagonal packing at [spacing] would give, from the seeding march. */
    val predictedCount: Int

    /**
     * False once insert/fuse has gone quiet: three passes in a row that changed fewer than one
     * point in 100. A packing keeps a few points on the edge of either rule, and each pass then
     * swaps them, which puts a fresh point a full move from rest every [adaptEvery] steps and keeps
     * the largest move from ever falling. Freezing the count lets the motion decay.
     */
    var adapting = true
        private set
    private var quietPasses = 0
    private var adaptPasses = 0

    /** How many points there are now. */
    val count: Int get() = n

    init {
        val mesh = marchingCubes(field, bounds, 40)
        require(!mesh.isEmpty) { "the field has no zero set inside $bounds" }
        val tri = mesh.triangleCount
        val weights = DoubleArray(tri)
        var total = 0.0
        val c = Vec3()
        for (t in 0 until tri) {
            val a = mesh.indices[3 * t]
            val b = mesh.indices[3 * t + 1]
            val d = mesh.indices[3 * t + 2]
            val p = mesh.positions
            val ux = p[3 * b] - p[3 * a].toDouble()
            val uy = p[3 * b + 1] - p[3 * a + 1].toDouble()
            val uz = p[3 * b + 2] - p[3 * a + 2].toDouble()
            val vx = p[3 * d] - p[3 * a].toDouble()
            val vy = p[3 * d + 1] - p[3 * a + 1].toDouble()
            val vz = p[3 * d + 2] - p[3 * a + 2].toDouble()
            val cx = uy * vz - uz * vy
            val cy = uz * vx - ux * vz
            val cz = ux * vy - uy * vx
            val area = 0.5 * sqrt(cx * cx + cy * cy + cz * cz)
            c.set(
                (p[3 * a] + p[3 * b] + p[3 * d]) / 3f,
                (p[3 * a + 1] + p[3 * b + 1] + p[3 * d + 1]) / 3f,
                (p[3 * a + 2] + p[3 * b + 2] + p[3 * d + 2]) / 3f,
            )
            val h = spacing(c).coerceAtLeast(1e-6)
            weights[t] = area / (HEX_AREA * h * h)
            total += weights[t]
        }
        predictedCount = total.toInt()
        val want = (initialCount ?: predictedCount).coerceAtLeast(4)
        // Area-and-density-weighted triangle sampling, then projection onto the true zero set.
        val cumulative = DoubleArray(tri)
        var acc = 0.0
        for (t in 0 until tri) {
            acc += weights[t]
            cumulative[t] = acc
        }
        ensureCapacity(want)
        var tries = 0
        while (n < want && tries < want * 4) {
            tries++
            val r = rng.nextDouble() * acc
            var lo = 0
            var hi = tri - 1
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (cumulative[mid] < r) lo = mid + 1 else hi = mid
            }
            var u = rng.nextDouble()
            var v = rng.nextDouble()
            if (u + v > 1) {
                u = 1 - u
                v = 1 - v
            }
            val p = mesh.positions
            val a = mesh.indices[3 * lo]
            val b = mesh.indices[3 * lo + 1]
            val d = mesh.indices[3 * lo + 2]
            val x = p[3 * a] + u * (p[3 * b] - p[3 * a]) + v * (p[3 * d] - p[3 * a])
            val y = p[3 * a + 1] + u * (p[3 * b + 1] - p[3 * a + 1]) + v * (p[3 * d + 1] - p[3 * a + 1])
            val z = p[3 * a + 2] + u * (p[3 * b + 2] - p[3 * a + 2]) + v * (p[3 * d + 2] - p[3 * a + 2])
            addProjected(x, y, z)
        }
        countHistory.add(n)
    }

    private fun ensureCapacity(k: Int) {
        if (k <= xs.size) return
        val size = max(k, xs.size * 2)
        xs = xs.copyOf(size)
        ys = ys.copyOf(size)
        zs = zs.copyOf(size)
        hs = hs.copyOf(size)
    }

    private fun f(x: Double, y: Double, z: Double): Double =
        field(probe.set(x.toFloat(), y.toFloat(), z.toFloat())).toDouble()

    private fun grad(x: Double, y: Double, z: Double, e: Double) {
        g[0] = (f(x + e, y, z) - f(x - e, y, z)) / (2 * e)
        g[1] = (f(x, y + e, z) - f(x, y - e, z)) / (2 * e)
        g[2] = (f(x, y, z + e) - f(x, y, z - e)) / (2 * e)
    }

    /** Newton steps along the gradient onto the zero set; false when it does not get there. */
    private fun project(x0: Double, y0: Double, z0: Double, scale: Double): Boolean {
        var x = x0
        var y = y0
        var z = z0
        val e = (scale * 0.01).coerceIn(1e-4, 1e-2)
        for (k in 0 until 8) {
            val v = f(x, y, z)
            if (abs(v) < scale * PROJECTION_TOLERANCE) {
                projected[0] = x
                projected[1] = y
                projected[2] = z
                return inside(x, y, z)
            }
            grad(x, y, z, e)
            val gg = g[0] * g[0] + g[1] * g[1] + g[2] * g[2]
            if (gg < 1e-20) return false
            var s = v / gg
            // A Newton step longer than the spacing is leaving the neighbourhood, not converging.
            val len = abs(s) * sqrt(gg)
            if (len > scale) s *= scale / len
            x -= s * g[0]
            y -= s * g[1]
            z -= s * g[2]
        }
        val v = f(x, y, z)
        projected[0] = x
        projected[1] = y
        projected[2] = z
        return abs(v) < scale * PROJECTION_TOLERANCE * 10 && inside(x, y, z)
    }

    private fun inside(x: Double, y: Double, z: Double) =
        x >= bounds.min.x && y >= bounds.min.y && z >= bounds.min.z &&
            x <= bounds.max.x && y <= bounds.max.y && z <= bounds.max.z

    private fun spacingAt(x: Double, y: Double, z: Double): Double =
        spacing(probe.set(x.toFloat(), y.toFloat(), z.toFloat())).coerceAtLeast(1e-6)

    private fun addProjected(x: Double, y: Double, z: Double): Boolean {
        val h0 = spacingAt(x, y, z)
        if (!project(x, y, z, h0)) return false
        ensureCapacity(n + 1)
        xs[n] = projected[0]
        ys[n] = projected[1]
        zs[n] = projected[2]
        hs[n] = spacingAt(projected[0], projected[1], projected[2])
        n++
        return true
    }

    // --- neighbour grid -------------------------------------------------------------------


    private fun key(i: Int, j: Int, k: Int): Long =
        ((i + 0x100000).toLong() shl 42) or ((j + 0x100000).toLong() shl 21) or (k + 0x100000).toLong()

    private fun rebuildGrid() {
        var hMax = 1e-6
        for (i in 0 until n) hMax = max(hMax, hs[i])
        cell = hMax * SUPPORT
        buckets.values.forEach { it.size = 0 }
        for (i in 0 until n) {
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

    // --- one frame --------------------------------------------------------------------------

    /**
     * One frame: repel in the tangent plane, project back, and every [adaptEvery] steps insert
     * and fuse. Returns the largest move as a fraction of the local spacing, which falls towards
     * zero as the points settle; it jumps when the count changes.
     */
    fun step(): Double {
        rebuildGrid()
        val nx = DoubleArray(n)
        val ny = DoubleArray(n)
        val nz = DoubleArray(n)
        val mx = DoubleArray(n)
        val my = DoubleArray(n)
        val mz = DoubleArray(n)
        for (i in 0 until n) {
            grad(xs[i], ys[i], zs[i], (hs[i] * 0.01).coerceIn(1e-4, 1e-2))
            val l = sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2]).coerceAtLeast(1e-20)
            nx[i] = g[0] / l
            ny[i] = g[1] / l
            nz[i] = g[2] / l
            var fx = 0.0
            var fy = 0.0
            var fz = 0.0
            forNeighbours(i) { j, dx, dy, dz, r2 ->
                val hij = 0.5 * (hs[i] + hs[j])
                val reach = hij * SUPPORT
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
            if (project(xs[i] + mx[i], ys[i] + my[i], zs[i] + mz[i], h)) {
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
        countHistory.add(n)
        return worst
    }

    private fun compact(keep: BooleanArray) {
        var w = 0
        for (i in 0 until n) {
            if (!keep[i]) continue
            xs[w] = xs[i]
            ys[w] = ys[i]
            zs[w] = zs[i]
            hs[w] = hs[i]
            w++
        }
        n = w
    }

    /** The kernel-weighted neighbour count of point [i], the local support measure. */
    private fun support(i: Int): Double {
        var s = 1.0
        forNeighbours(i) { j, _, _, _, r2 ->
            val reach = 0.5 * (hs[i] + hs[j]) * SUPPORT
            if (r2 < reach * reach) {
                val t2 = r2 / (reach * reach)
                s += (1 - t2) * (1 - t2)
            }
        }
        return s
    }

    private fun adapt(nx: DoubleArray, ny: DoubleArray, nz: DoubleArray) {
        rebuildGrid()
        val count0 = n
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
        for (a in adds) addProjected(a[0], a[1], a[2])
        if (fused + adds.size <= max(1, count0 / 100)) quietPasses++ else quietPasses = 0
        adaptPasses++
        if (quietPasses >= 3 || adaptPasses >= maxAdaptPasses) adapting = false
    }

    /** [step] until the largest move falls below [tolerance] (and the count has held still), or [iterations] run out. */
    fun relax(iterations: Int = 100, tolerance: Double = 0.0): SurfacePoints {
        repeat(iterations) {
            val move = step()
            if (move < tolerance && countHistory.size > 2 * max(1, adaptEvery) &&
                countHistory.takeLast(2 * max(1, adaptEvery)).distinct().size == 1
            ) return this
        }
        return this
    }

    // --- read-out ---------------------------------------------------------------------------

    /** The points, a new [Vec3] each. */
    fun positions(): List<Vec3> = List(n) { Vec3(xs[it].toFloat(), ys[it].toFloat(), zs[it].toFloat()) }

    /** The unit outward normal at each point, from the field's gradient. */
    fun normals(): List<Vec3> = List(n) {
        grad(xs[it], ys[it], zs[it], (hs[it] * 0.01).coerceIn(1e-4, 1e-2))
        val l = sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2]).coerceAtLeast(1e-20)
        Vec3((g[0] / l).toFloat(), (g[1] / l).toFloat(), (g[2] / l).toFloat())
    }

    /** The spacing field's value at each point. */
    fun spacings(): DoubleArray = hs.copyOf(n)

    /** `|field|` at each point; with a distance field this is how far off the surface each sits. */
    fun residuals(): DoubleArray = DoubleArray(n) { abs(f(xs[it], ys[it], zs[it])) }

    /**
     * Each point's nearest-neighbour distance divided by the spacing it wants. 1 everywhere is a
     * perfect packing; the spread of these is the regularity, their mean whether the count is right.
     */
    fun spacingRatios(): DoubleArray {
        rebuildGrid()
        return DoubleArray(n) { i ->
            var best = Double.MAX_VALUE
            forNeighbours(i) { _, _, _, _, r2 -> best = min(best, r2) }
            if (best == Double.MAX_VALUE) Double.NaN else sqrt(best) / hs[i]
        }
    }

    /** Count, mean and spread of [spacingRatios], worst residual: one line for a print. */
    fun summary(): String {
        val r = spacingRatios().filter { !it.isNaN() }
        val mean = r.average()
        val sd = sqrt(r.sumOf { (it - mean) * (it - mean) } / r.size.coerceAtLeast(1))
        return "%d points (hex estimate %d) after %d steps; nearest/h mean %.3f, sd %.3f (%.1f%%); max |f| %.2e"
            .format(n, predictedCount, iterations, mean, sd, 100 * sd / mean, residuals().maxOrNull() ?: 0.0)
    }

    /**
     * The points as dots for `three { lines(...) }`, one pointed [FLine] per colour band of
     * [spacingRatios]: blue where a point's nearest neighbour is closer than is typical (the
     * median ratio), white at it, orange where it is farther. A settled packing is almost all white.
     *
     * @param size dot size, in FLine `pointSize` units.
     * @param spread the relative deviation from the median drawn at full colour.
     * @param lift how far each dot sits off the surface along its normal, so a mesh drawn under
     *   it does not swallow half of every dot.
     */
    fun dots(size: Double = 2.0, spread: Double = 0.25, lift: Double = 0.0): List<FLine> {
        val ratios = spacingRatios()
        // Centred on the median rather than on 1: a relaxed packing has its defects, which put the
        // typical nearest neighbour a little under h, and that offset is not what the colour is for.
        val centre = ratios.filter { !it.isNaN() }.sorted().let { if (it.isEmpty()) 1.0 else it[it.size / 2] }
        val normals = if (lift != 0.0) normals() else null
        val bands = 9
        val lines = List(bands) { b ->
            val u = (b - (bands - 1) / 2.0) / ((bands - 1) / 2.0) // -1..1
            val c = if (u < 0) Vec4((1 + 0.75 * u).toFloat(), (1 + 0.45 * u).toFloat(), 1f, 1f)
            else Vec4(1f, (1 - 0.35 * u).toFloat(), (1 - 0.9 * u).toFloat(), 1f)
            FLine().also {
                it.pointed = true
                it.stroked = false
                it.pointSize = size
                it.color = c
            }
        }
        for (i in 0 until n) {
            val r = ratios[i]
            val u = if (r.isNaN()) 0.0 else ((r / centre - 1) / spread).coerceIn(-1.0, 1.0)
            val b = ((u + 1) / 2 * (bands - 1) + 0.5).toInt().coerceIn(0, bands - 1)
            val nrm = normals?.get(i)
            lines[b].moveTo(
                xs[i] + (nrm?.x ?: 0f) * lift,
                ys[i] + (nrm?.y ?: 0f) * lift,
                zs[i] + (nrm?.z ?: 0f) * lift,
            )
        }
        return lines.filter { it.nodes.isNotEmpty() }
    }

    private class IntArrayList {
        var data = IntArray(8)
        var size = 0
        fun add(v: Int) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = v
        }
    }

    private companion object {
        /** Area of one point's cell in a hexagonal packing at unit spacing, √3/2. */
        const val HEX_AREA = 0.8660254037844386

        /** Kernel reach in units of spacing; the second hexagonal ring (√3 h) is inside it. */
        const val SUPPORT = 2.0

        /** [support] of a hexagonal packing at exactly spacing h: 1 + 6·(1 − ¼)² + 6·(1 − ¾)². */
        const val IDEAL_SUPPORT = 1.0 + 6 * 0.5625 + 6 * 0.0625

        const val FUSE_ABOVE = 1.1
        const val INSERT_BELOW = 0.9
        const val ADAPT_FRACTION = 0.05
        const val STEP = 0.25
        const val MAX_MOVE = 0.25
        const val PROJECTION_TOLERANCE = 1e-4
    }
}

/**
 * A spacing field that shrinks where [field]'s zero set bends: `h = 1 / (sharpness · κ)`
 * clamped to `[hMin, hMax]`, where `κ = √(κ₁² + κ₂²)` is the curvedness, measured by
 * finite-differencing the unit normal along two tangent directions.
 *
 * Pass the result as [SurfacePoints]' `spacing`. It is evaluated once per point per step, about
 * 30 field evaluations each time, so an expensive field may want a cached or sampled copy.
 */
fun curvatureSpacing(field: ScalarField3D, hMin: Double, hMax: Double, sharpness: Double = 4.0, step: Double = 1e-2): (Vec3) -> Double {
    require(hMin > 0 && hMax >= hMin) { "need 0 < hMin <= hMax, got $hMin, $hMax" }
    return { p -> (1.0 / (sharpness * curvedness(field, p, step).coerceAtLeast(1e-9))).coerceIn(hMin, hMax) }
}

/** `√(κ₁² + κ₂²)` of [field]'s level set through [p], by finite differences of the unit normal. */
fun curvedness(field: ScalarField3D, p: Vec3, step: Double = 1e-2): Double {
    val e = step.toFloat()
    val n0 = field.normalAt(p, step * 0.1)
    // Two tangent directions orthogonal to the normal.
    val a = if (abs(n0.x) < 0.9f) Vec3(1f, 0f, 0f) else Vec3(0f, 1f, 0f)
    val t1 = Vec3(n0.y * a.z - n0.z * a.y, n0.z * a.x - n0.x * a.z, n0.x * a.y - n0.y * a.x)
    t1.mul(1f / t1.length())
    val t2 = Vec3(n0.y * t1.z - n0.z * t1.y, n0.z * t1.x - n0.x * t1.z, n0.x * t1.y - n0.y * t1.x)
    var sum = 0.0
    for (t in arrayOf(t1, t2)) {
        val plus = field.normalAt(Vec3(p.x + t.x * e, p.y + t.y * e, p.z + t.z * e), step * 0.1)
        val minus = field.normalAt(Vec3(p.x - t.x * e, p.y - t.y * e, p.z - t.z * e), step * 0.1)
        val dx = (plus.x - minus.x) / (2.0 * e)
        val dy = (plus.y - minus.y) / (2.0 * e)
        val dz = (plus.z - minus.z) / (2.0 * e)
        sum += dx * dx + dy * dy + dz * dz
    }
    return sqrt(sum)
}

/**
 * [spacing], limited so that it never changes faster than [slope] per unit of distance.
 *
 * A raw [curvatureSpacing] jumps from `hMax` to `hMin` across a sharp edge, within one spacing, and
 * points that straddle the jump swap back and forth between the two densities instead of settling.
 * This samples [spacing] once on a [resolution]³ grid over [bounds], runs a chamfer pass so that
 * neighbouring cells differ by at most `slope × cell`, and reads the result back by trilinear
 * interpolation ([sampledField3D]). The small values around an edge then spread into a graded band.
 * It is also much cheaper per call than the curvature estimate it wraps.
 */
fun gradedSpacing(
    spacing: (Vec3) -> Double,
    bounds: AxisAlignedBoundingBox3D,
    slope: Double = 0.3,
    resolution: Int = 48,
): (Vec3) -> Double {
    require(resolution >= 2 && slope > 0) { "need resolution >= 2 and slope > 0" }
    val r = resolution
    val size = bounds.size
    val cx = size.x / (r - 1)
    val cy = size.y / (r - 1)
    val cz = size.z / (r - 1)
    val v = FloatArray(r * r * r)
    val p = Vec3()
    for (k in 0 until r) for (j in 0 until r) for (i in 0 until r) {
        p.set(bounds.min.x + i * cx, bounds.min.y + j * cy, bounds.min.z + k * cz)
        v[(k * r + j) * r + i] = spacing(p).toFloat()
    }
    // Forward and backward chamfer sweeps along each axis until nothing changes.
    val steps = floatArrayOf((slope * cx).toFloat(), (slope * cy).toFloat(), (slope * cz).toFloat())
    val stride = intArrayOf(1, r, r * r)
    var changed = true
    var sweeps = 0
    while (changed && sweeps < 4 * r) {
        changed = false
        sweeps++
        for (a in 0 until 3) {
            for (k in 0 until r) for (j in 0 until r) for (i in 0 until r) {
                val c = intArrayOf(i, j, k)[a]
                val idx = (k * r + j) * r + i
                if (c > 0) {
                    val m = v[idx - stride[a]] + steps[a]
                    if (m < v[idx]) { v[idx] = m; changed = true }
                }
            }
            for (k in r - 1 downTo 0) for (j in r - 1 downTo 0) for (i in r - 1 downTo 0) {
                val c = intArrayOf(i, j, k)[a]
                val idx = (k * r + j) * r + i
                if (c < r - 1) {
                    val m = v[idx + stride[a]] + steps[a]
                    if (m < v[idx]) { v[idx] = m; changed = true }
                }
            }
        }
    }
    val field = sampledField3D(v, r, r, r, bounds, outside = v.max())
    return { q -> field(q).toDouble() }
}
