@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.geometry.mesh

import afield.geometry.path.FLine
import afield.geometry.spatial.AxisAlignedBoundingBox3D
import afield.geometry.spatial.PointConstraint
import afield.geometry.spatial.PointRelaxation
import afield.graphics.render.color
import afield.graphics.render.pointSize
import afield.graphics.render.pointed
import afield.graphics.render.stroked
import afield.math.linalg.Vec4
import afield.math.linalg.Vec3
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Evenly spaced points on a surface, relaxed frame by frame: the zero set of a [ScalarField3D], or a
 * [TriMesh].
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
 * The relaxation itself is [PointRelaxation], shared with the plane version
 * [afield.geometry.spatial.PlanePoints]; this class supplies the surface constraint (Newton
 * projection, gradient normal) and the seeding, and exposes the shared engine as [relaxation].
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
 * A mesh takes the same relaxation: `SurfacePoints(mesh, spacing = { 0.08 })`. There the points are
 * put back by the nearest point on the mesh, open borders act as mirrors, so points settle about
 * half a spacing inside one, and [TriMesh.curvatureSpacing] is the adaptive spacing. [remesh] is
 * the related step from even points to even triangles.
 *
 * @property field the surface is its zero set: negative inside, positive outside. For a mesh it is
 *   the unsigned distance to it.
 * @property bounds where the surface is. Points that leave it are dropped.
 * @property spacing the wanted distance to the nearest neighbour at a point on the surface.
 * @property adaptEvery steps between insert/fuse passes; 0 turns adaptation off and keeps the count.
 * @property maxAdaptPasses insert/fuse passes after which the count is frozen regardless, so a
 *   spacing that never lets the count go quiet (a steep graded band) still lets the motion decay.
 */
class SurfacePoints private constructor(
    val field: ScalarField3D,
    val bounds: AxisAlignedBoundingBox3D,
    val spacing: (Vec3) -> Double,
    initialCount: Int?,
    seed: Int,
    val adaptEvery: Int,
    val maxAdaptPasses: Int,
    onMesh: MeshSurface?,
) {
    /**
     * Points on the zero set of [field].
     *
     * @param field negative inside, positive outside; the surface is its zero set.
     * @param bounds where the surface is. Seeding marches the field over it, and points that leave
     *   it are dropped.
     * @param spacing the wanted distance to the nearest neighbour at a point on the surface.
     *   [curvatureSpacing] builds one from the field.
     * @param initialCount how many points to start with; `null` estimates the converged count from a
     *   coarse march. Starting far off is allowed, and the insert/fuse rule then has to do the work.
     * @param seed for the initial placement and the direction of inserted points.
     * @param adaptEvery steps between insert/fuse passes; 0 keeps the count.
     * @param maxAdaptPasses insert/fuse passes after which the count is frozen regardless.
     */
    constructor(
        field: ScalarField3D,
        bounds: AxisAlignedBoundingBox3D,
        spacing: (Vec3) -> Double,
        initialCount: Int? = null,
        seed: Int = 1,
        adaptEvery: Int = 4,
        maxAdaptPasses: Int = 30,
    ) : this(field, bounds, spacing, initialCount, seed, adaptEvery, maxAdaptPasses, null)

    /**
     * Points on [mesh], open or closed. It is welded first, so flat-shaded and split-normal meshes
     * are one surface.
     *
     * The mesh should be finer than, or as smooth as, the points are meant to be: they sit on its
     * triangles, not on the curve the triangles stand for. Two sheets closer together than a
     * quarter of the spacing are too close to tell apart, and a point may change sides.
     *
     * @param mesh the surface.
     * @param spacing the wanted distance to the nearest neighbour. [TriMesh.curvatureSpacing] builds one.
     * @param initialCount how many points to start with; `null` estimates it from the mesh's area.
     * @param seed for the initial placement and the direction of inserted points.
     * @param adaptEvery steps between insert/fuse passes; 0 keeps the count.
     * @param maxAdaptPasses insert/fuse passes after which the count is frozen regardless.
     * @param creaseAngleDegrees an edge that turns more than this is sharp, and [normals] do not
     *   average across it.
     */
    constructor(
        mesh: TriMesh,
        spacing: (Vec3) -> Double,
        initialCount: Int? = null,
        seed: Int = 1,
        adaptEvery: Int = 4,
        maxAdaptPasses: Int = 30,
        creaseAngleDegrees: Double = 35.0,
    ) : this(MeshSurface(mesh.weldedSurface(mesh.defaultWeldTolerance()), creaseAngleDegrees, spacing), spacing, initialCount, seed, adaptEvery, maxAdaptPasses)

    private constructor(on: MeshSurface, spacing: (Vec3) -> Double, initialCount: Int?, seed: Int, adaptEvery: Int, maxAdaptPasses: Int) :
        this({ p -> on.distance(p).toFloat() }, on.bvh.bounds(), spacing, initialCount, seed, adaptEvery, maxAdaptPasses, on)

    private val rng = Random(seed)
    private val probe = Vec3()
    private val g = DoubleArray(3)

    /** Newton projection onto the zero set inside [bounds]; the normal is the field's gradient. */
    private val surface: PointConstraint = onMesh ?: object : PointConstraint {
        override fun project(x: Double, y: Double, z: Double, scale: Double, out: DoubleArray): Boolean {
            var px = x
            var py = y
            var pz = z
            val e = (scale * 0.01).coerceIn(1e-4, 1e-2)
            for (k in 0 until 8) {
                val v = f(px, py, pz)
                if (abs(v) < scale * PROJECTION_TOLERANCE) {
                    out[0] = px
                    out[1] = py
                    out[2] = pz
                    return inside(px, py, pz)
                }
                grad(px, py, pz, e)
                val gg = g[0] * g[0] + g[1] * g[1] + g[2] * g[2]
                if (gg < 1e-20) return false
                var s = v / gg
                // A Newton step longer than the spacing is leaving the neighbourhood, not converging.
                val len = abs(s) * sqrt(gg)
                if (len > scale) s *= scale / len
                px -= s * g[0]
                py -= s * g[1]
                pz -= s * g[2]
            }
            val v = f(px, py, pz)
            out[0] = px
            out[1] = py
            out[2] = pz
            return abs(v) < scale * PROJECTION_TOLERANCE * 10 && inside(px, py, pz)
        }

        override fun normal(x: Double, y: Double, z: Double, scale: Double, out: DoubleArray) {
            grad(x, y, z, (scale * 0.01).coerceIn(1e-4, 1e-2))
            val l = sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2]).coerceAtLeast(1e-20)
            out[0] = g[0] / l
            out[1] = g[1] / l
            out[2] = g[2] / l
        }
    }

    /** The shared relaxation (repulsion, projection, insert/fuse) this class seeds and reads out. */
    val relaxation = PointRelaxation(
        surface,
        { x, y, z -> spacing(probe.set(x.toFloat(), y.toFloat(), z.toFloat())) },
        rng,
        adaptEvery,
        maxAdaptPasses,
    )

    /** Steps taken so far. */
    val iterations: Int get() = relaxation.iterations

    /** The point count after each step, starting with the seeded count. */
    val countHistory: List<Int> get() = relaxation.countHistory

    /** The largest tangential move of each step, in units of the local spacing. */
    val moveHistory: List<Double> get() = relaxation.moveHistory

    /** The count a hexagonal packing at [spacing] would give, from the seeding march. */
    val predictedCount: Int

    /**
     * False once insert/fuse has gone quiet: three passes in a row that changed fewer than one
     * point in 100. A packing keeps a few points on the edge of either rule, and each pass then
     * swaps them, which puts a fresh point a full move from rest every [adaptEvery] steps and keeps
     * the largest move from ever falling. Freezing the count lets the motion decay.
     */
    val adapting: Boolean get() = relaxation.adapting

    /** How many points there are now. */
    val count: Int get() = relaxation.count

    private val n: Int get() = relaxation.count
    private val xs: DoubleArray get() = relaxation.xs
    private val ys: DoubleArray get() = relaxation.ys
    private val zs: DoubleArray get() = relaxation.zs
    private val hs: DoubleArray get() = relaxation.hs

    init {
        val mesh = onMesh?.mesh?.refinedForSampling() ?: marchingCubes(field, bounds, 40)
        require(!mesh.isEmpty) { if (onMesh != null) "the mesh has no triangles" else "the field has no zero set inside $bounds" }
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
            weights[t] = area / (PointRelaxation.HEX_AREA * h * h)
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
        var tries = 0
        while (relaxation.count < want && tries < want * 4) {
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
            relaxation.add(x, y, z)
        }
        relaxation.markSeeded()
    }

    private fun f(x: Double, y: Double, z: Double): Double =
        field(probe.set(x.toFloat(), y.toFloat(), z.toFloat())).toDouble()

    private fun grad(x: Double, y: Double, z: Double, e: Double) {
        g[0] = (f(x + e, y, z) - f(x - e, y, z)) / (2 * e)
        g[1] = (f(x, y + e, z) - f(x, y - e, z)) / (2 * e)
        g[2] = (f(x, y, z + e) - f(x, y, z - e)) / (2 * e)
    }

    private fun inside(x: Double, y: Double, z: Double) =
        x >= bounds.min.x && y >= bounds.min.y && z >= bounds.min.z &&
            x <= bounds.max.x && y <= bounds.max.y && z <= bounds.max.z

    /**
     * One frame: repel in the tangent plane, project back, and every [adaptEvery] steps insert
     * and fuse. Returns the largest move as a fraction of the local spacing, which falls towards
     * zero as the points settle; it jumps when the count changes.
     */
    fun step(): Double = relaxation.step()

    /** [step] until the largest move falls below [tolerance] (and the count has held still), or [iterations] run out. */
    fun relax(iterations: Int = 100, tolerance: Double = 0.0): SurfacePoints {
        relaxation.relax(iterations, tolerance)
        return this
    }

    // --- read-out ---------------------------------------------------------------------------

    /** The points, a new [Vec3] each. */
    fun positions(): List<Vec3> = List(n) { Vec3(xs[it].toFloat(), ys[it].toFloat(), zs[it].toFloat()) }

    /** The unit outward normal at each point: the field's gradient, or the mesh's interpolated normal. */
    fun normals(): List<Vec3> {
        val out = DoubleArray(3)
        return List(n) {
            surface.normal(xs[it], ys[it], zs[it], hs[it], out)
            Vec3(out[0].toFloat(), out[1].toFloat(), out[2].toFloat())
        }
    }

    /** The spacing field's value at each point. */
    fun spacings(): DoubleArray = hs.copyOf(n)

    /** `|field|` at each point; with a distance field, or a mesh, this is how far off the surface each sits. */
    fun residuals(): DoubleArray = DoubleArray(n) { abs(f(xs[it], ys[it], zs[it])) }

    /**
     * Each point's nearest-neighbour distance divided by the spacing it wants. 1 everywhere is a
     * perfect packing; the spread of these is the regularity, their mean whether the count is right.
     */
    fun spacingRatios(): DoubleArray = relaxation.spacingRatios()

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


    private companion object {
        const val PROJECTION_TOLERANCE = 1e-4

        /**
         * The mesh as loose triangles, none longer than a fortieth of its size, so that a spacing
         * read once per triangle follows the field across a cube's two-triangle face.
         */
        fun TriMesh.refinedForSampling(): TriMesh {
            val longest = bounds().size.length() / 40
            val out = TriMeshBuilder()
            fun emit(a: Vec3, b: Vec3, c: Vec3, depth: Int) {
                val ab = a.distance(b)
                val bc = b.distance(c)
                val ca = c.distance(a)
                if (depth == 0 || maxOf(ab, bc, ca) <= longest) {
                    out.triangle(out.vertex(a), out.vertex(b), out.vertex(c))
                    return
                }
                // Halve the longest edge.
                fun middle(p: Vec3, q: Vec3) = Vec3((p.x + q.x) / 2, (p.y + q.y) / 2, (p.z + q.z) / 2)
                when (maxOf(ab, bc, ca)) {
                    ab -> middle(a, b).let { emit(a, it, c, depth - 1); emit(it, b, c, depth - 1) }
                    bc -> middle(b, c).let { emit(a, b, it, depth - 1); emit(a, it, c, depth - 1) }
                    else -> middle(c, a).let { emit(a, b, it, depth - 1); emit(it, b, c, depth - 1) }
                }
            }
            for (t in 0 until triangleCount) triangle(t).let { (a, b, c) -> emit(a, b, c, 14) }
            return out.build()
        }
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
