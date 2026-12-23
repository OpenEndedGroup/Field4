@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.lang.solidsl

import afield.geometry.mesh.ScalarField3D
import afield.geometry.mesh.TriMesh
import afield.geometry.mesh.marchingCubes
import afield.geometry.spatial.AxisAlignedBoundingBox3D
import afield.geometry.spectral.PlaneWave
import afield.geometry.spectral.PlaneWaveField
import afield.math.gp.GpRbfFeatures
import afield.math.linalg.Vec3
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Solids with a random surface: a [SolidExpr] plus Gaussian-process noise, whose zero level set is the
 * surface (a Gaussian process implicit surface).
 *
 * ```kotlin
 * val stone = sphere(1.0).rough(amplitude = 0.05, lengthScale = 0.12)
 * showMesh(stone.realization(seed = 4).march(128))   // one draw, as a mesh
 * ```
 *
 * [RoughSolid] is the description, [RoughRealization] one draw of it. `RoughSolidTracer` draws
 * either one of them or the average over many on the GPU.
 *
 * # What one draw is
 *
 * [GpRbfFeatures] supplies the noise: [RoughSolid.waves] sines and cosines whose frequencies are
 * drawn from the RBF kernel's spectrum. With frequencies and weights both redrawn, the value at any
 * one point is exactly Gaussian and the covariance averaged over draws is exactly the RBF kernel; the
 * joint law approaches a Gaussian process as the number of waves grows.
 *
 * The waves are sampled at the nodes of a [RoughGrid], limited to [RoughSolid.cutoff] standard
 * deviations, and interpolated linearly along each axis in between. The surface is the zero set of
 * the solid's own field, evaluated exactly, plus that interpolant.
 *
 * # Holding part of it still
 *
 * [RoughSolid.coherence] `c` splits the noise in two: `c · held + √(1 − c²) · fresh`, where every draw
 * with the same `shared` seed has the same held part. Both are Gaussian and independent, so the variance
 * stays that of [RoughSolid.amplitude], and two draws have correlation `c²` at any point. The two
 * are added before the noise is limited and sampled, so everything below applies to the sum.
 *
 * # Why a grid
 *
 * The waves have a bound of their own, the sum of their amplitudes, but it grows as the square root
 * of their number: about ten standard deviations for 64 waves, where the field is hardly ever past
 * four. The interpolant is far easier to bound. Within a cell it never leaves the range of the eight
 * corner values, and no component of its gradient exceeds the largest difference along an edge
 * divided by the spacing. Taken over a tile of 8³ cells, those give the interval and slope that
 * [RoughRealization.trace] steps by.
 */

/**
 * A [solid] whose surface is disturbed by stationary Gaussian noise with an RBF covariance.
 *
 * @param amplitude standard deviation of the noise, in the solid's units: about how far the surface
 *   moves. Zero is the smooth solid.
 * @param lengthScale the distance over which the noise stays correlated, in the solid's units.
 * @param waves how many plane waves make up one draw.
 * @param cutoff the noise is limited to this many standard deviations, which bounds where a surface
 *   can be.
 * @param coherence how much of the noise is the same in every draw, from 0 (none, each is a new surface) to
 *   1 (all of it, there is only one). In between, the surfaces share their large lumps and differ in the
 *   rest; the correlation between two of them is the square of this.
 * @param fineLengthScale the length scale of the part that differs, or null for [lengthScale]. The amplitude is
 *   shared out by [coherence] either way.
 */
data class RoughSolid(
    val solid: SolidExpr,
    val amplitude: Double,
    val lengthScale: Double,
    val waves: Int = 128,
    val cutoff: Double = 4.0,
    val coherence: Double = 0.0,
    val fineLengthScale: Double? = null,
) {
    init {
        require(amplitude.isFinite() && amplitude >= 0.0) { "amplitude must not be negative, got $amplitude" }
        require(lengthScale.isFinite() && lengthScale > 0.0) { "lengthScale must be positive, got $lengthScale" }
        require(waves in 1..MAX_WAVES) { "waves must be in 1..$MAX_WAVES, got $waves" }
        require(cutoff.isFinite() && cutoff > 0.0) { "cutoff must be positive, got $cutoff" }
        require(coherence in 0.0..1.0) { "coherence must be in 0..1, got $coherence" }
        require(fineLengthScale == null || fineLengthScale.isFinite() && fineLengthScale > 0.0) { "fineLengthScale must be positive, got $fineLengthScale" }
        require(solid.bounds() != null) { "a rough solid needs a bounded solid; intersect this one with something bounded" }
    }

    /** The largest magnitude the noise can have. Beyond this distance from zero, the solid's field decides alone. */
    val reach: Double get() = amplitude * cutoff

    /** Whether [meanLipschitz] is a proved bound, so that a march cannot step through a surface. */
    val isBounded: Boolean get() = solid.lipschitz() != null

    /** [SolidExpr.lipschitz], or the reciprocal of [GlslSolid.stepScale] for a solid that has none. */
    val meanLipschitz: Double get() = solid.lipschitz()?.let { max(it, 1e-6) } ?: (1.0 / solid.toGlsl().stepScale)

    /**
     * The noise for [seed], as plane waves: the function before it is sampled on a grid. Draws with the same
     * [shared] seed have the same held part, as much of the whole as [coherence] says. A draw with
     * both parts has twice [waves] of them.
     */
    fun noise(seed: Long, shared: Long = seed): PlaneWaveField {
        val fine = fineLengthScale ?: lengthScale
        return PlaneWaveField(0.0, when (coherence) {
            0.0 -> draw(seed, fine, 1.0)
            1.0 -> draw(shared, lengthScale, 1.0)
            // The fresh part takes its seeds from elsewhere, or it would repeat the held one when seed == shared.
            else -> draw(shared, lengthScale, coherence) + draw(seed xor FRESH, fine, sqrt(1.0 - coherence * coherence))
        })
    }

    private fun draw(seed: Long, length: Double, scale: Double): List<PlaneWave> {
        val variance = max(amplitude * amplitude, 1e-24)
        // Two streams, so the frequencies and the weights of one draw do not start from the same state.
        val path = GpRbfFeatures(DoubleArray(3) { length }, waves, variance, seed * 2).prior().samplePath(seed * 2 + 1)
        return path.coefficients().map { c ->
            PlaneWave(Vec3(c[0].toFloat(), c[1].toFloat(), c[2].toFloat()), c[3] * scale, c[4] * scale)
        }
    }

    /** The grid a draw is sampled on, [resolution] cells along its longest side. */
    fun grid(resolution: Int = 96): RoughGrid = RoughGrid.around(solid.bounds()!!.expandedBy(reach), resolution)

    /**
     * One draw, sampled on a grid with [resolution] cells along its longest side. The same [seed] gives the
     * same surface. Vary it and keep [shared] for the surfaces that [coherence] makes alike.
     */
    fun realization(seed: Long, resolution: Int = 96, shared: Long = seed): RoughRealization =
        RoughRealization(this, seed, shared, grid(resolution))

    /**
     * How far from the solid's own surface a node of [grid] can be and still matter: [reach], plus the
     * most the solid's field can change across a cell. Infinite when [isBounded] is false.
     */
    fun band(grid: RoughGrid): Double =
        if (isBounded) (reach + meanLipschitz * sqrt(3.0) * grid.spacing) * 1.0001 else 1e30

    companion object {
        /** The most waves a draw may have. */
        const val MAX_WAVES = 1024

        private const val FRESH = 0x3A5C96E1D2B47F08L
    }
}

/** This solid with Gaussian noise of standard deviation [amplitude] and correlation length [lengthScale] on its surface. */
fun SolidExpr.rough(amplitude: Double, lengthScale: Double): RoughSolid = RoughSolid(this, amplitude, lengthScale)

/**
 * Where the noise is sampled: cubic cells of side [spacing] from the corner ([x], [y], [z]), counted
 * by [cellsX], [cellsY] and [cellsZ], each a multiple of [TILE].
 */
data class RoughGrid(
    val x: Double, val y: Double, val z: Double, val spacing: Double,
    val cellsX: Int, val cellsY: Int, val cellsZ: Int,
) {
    val nodeCount: Int get() = (cellsX + 1) * (cellsY + 1) * (cellsZ + 1)
    val tileCount: Int get() = (cellsX / TILE) * (cellsY / TILE) * (cellsZ / TILE)

    fun node(i: Int, j: Int, k: Int): Int = i + (cellsX + 1) * (j + (cellsY + 1) * k)
    fun tile(i: Int, j: Int, k: Int): Int = i + (cellsX / TILE) * (j + (cellsY / TILE) * k)

    /** How many cells span one [lengthScale]. Below about 2 the interpolation visibly flattens the noise. */
    fun cellsPerLength(lengthScale: Double): Double = lengthScale / spacing

    companion object {
        /** Cells along each side of a tile, the unit the bounds are kept for. */
        const val TILE = 8

        /** The grid over [box] with [resolution] cells, rounded up to whole tiles, along the longest side. */
        fun around(box: AxisAlignedBoundingBox3D, resolution: Int): RoughGrid {
            require(resolution in TILE..512) { "resolution must be in $TILE..512, got $resolution" }
            val s = box.size
            val longest = max(s.x, max(s.y, s.z)).toDouble()
            require(longest > 0.0) { "the solid is empty" }
            fun tiles(cells: Double) = max(1, ceil(cells / TILE - 1e-6).toInt()) * TILE
            val spacing = longest / tiles(resolution.toDouble())
            val nx = tiles(s.x / spacing); val ny = tiles(s.y / spacing); val nz = tiles(s.z / spacing)
            val c = box.center
            return RoughGrid(
                c.x - nx * spacing / 2, c.y - ny * spacing / 2, c.z - nz * spacing / 2, spacing, nx, ny, nz,
            )
        }
    }
}

/**
 * One draw of a [RoughSolid], sampled on [grid]: a field you can evaluate, mesh or trace rays
 * against. It is the CPU counterpart of what `RoughSolidTracer` computes for each sample, and both
 * follow the same rules, described at the top of this file.
 */
class RoughRealization internal constructor(val rough: RoughSolid, val seed: Long, val shared: Long, val grid: RoughGrid) {
    /** The noise before sampling. [normal] is taken from this, so shading does not show the cells. */
    val noise: PlaneWaveField = rough.noise(seed, shared)

    private val mean = rough.solid.toField3()
    private val lipschitz = rough.meanLipschitz
    private val reach = rough.reach

    /**
     * The noise at each grid node, limited to [RoughSolid.reach]. A node too far from the solid's
     * surface to touch a cell the rough surface can pass through is left at zero.
     */
    val nodes: FloatArray = FloatArray(grid.nodeCount)

    /** Per tile: the noise's least and greatest value, and a bound on the length of its gradient. */
    val tiles: FloatArray = FloatArray(grid.tileCount * 3)

    init {
        sampleNodes()
        boundTiles()
    }

    private fun sampleNodes() {
        val band = rough.band(grid)
        val h = grid.spacing
        val waves = noise.waves
        IntStream.rangeClosed(0, grid.cellsZ).parallel().forEach { k ->
            val row = DoubleArray(grid.cellsX + 1)
            val z = grid.z + k * h
            for (j in 0..grid.cellsY) {
                val y = grid.y + j * h
                row.fill(0.0)
                for (w in waves) {
                    // Turn (cos, sin) by k·h from node to node instead of calling them at each one.
                    val start = w.kx * grid.x + w.ky * y + w.kz * z
                    var c = cos(start); var s = sin(start)
                    val dc = cos(w.kx * h); val ds = sin(w.kx * h)
                    for (i in row.indices) {
                        row[i] += w.a * c + w.b * s
                        val next = c * dc - s * ds
                        s = s * dc + c * ds
                        c = next
                    }
                }
                for (i in row.indices) if (abs(mean.at(grid.x + i * h, y, z)) <= band) {
                    nodes[grid.node(i, j, k)] = row[i].coerceIn(-reach, reach).toFloat()
                }
            }
        }
    }

    private fun boundTiles() {
        val t = RoughGrid.TILE
        for (tk in 0 until grid.cellsZ / t) for (tj in 0 until grid.cellsY / t) for (ti in 0 until grid.cellsX / t) {
            var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
            var ex = 0f; var ey = 0f; var ez = 0f
            for (c in 0..t) for (b in 0..t) for (a in 0..t) {
                val i = ti * t + a; val j = tj * t + b; val k = tk * t + c
                val v = nodes[grid.node(i, j, k)]
                lo = min(lo, v); hi = max(hi, v)
                if (a < t) ex = max(ex, abs(nodes[grid.node(i + 1, j, k)] - v))
                if (b < t) ey = max(ey, abs(nodes[grid.node(i, j + 1, k)] - v))
                if (c < t) ez = max(ez, abs(nodes[grid.node(i, j, k + 1)] - v))
            }
            val at = grid.tile(ti, tj, tk) * 3
            tiles[at] = lo; tiles[at + 1] = hi
            tiles[at + 2] = (sqrt(ex * ex + ey * ey + ez * ez) / grid.spacing).toFloat()
        }
    }

    /** The noise at a point: the grid's interpolant, and zero outside the grid. */
    fun noiseAt(x: Double, y: Double, z: Double): Double {
        val u = (x - grid.x) / grid.spacing; val v = (y - grid.y) / grid.spacing; val w = (z - grid.z) / grid.spacing
        if (u < 0 || v < 0 || w < 0 || u > grid.cellsX || v > grid.cellsY || w > grid.cellsZ) return 0.0
        val i = min(u.toInt(), grid.cellsX - 1); val j = min(v.toInt(), grid.cellsY - 1); val k = min(w.toInt(), grid.cellsZ - 1)
        val fx = u - i; val fy = v - j; val fz = w - k
        fun n(a: Int, b: Int, c: Int) = nodes[grid.node(i + a, j + b, k + c)].toDouble()
        fun mix(a: Double, b: Double, t: Double) = a + (b - a) * t
        return mix(
            mix(mix(n(0, 0, 0), n(1, 0, 0), fx), mix(n(0, 1, 0), n(1, 1, 0), fx), fy),
            mix(mix(n(0, 0, 1), n(1, 0, 1), fx), mix(n(0, 1, 1), n(1, 1, 1), fx), fy), fz,
        )
    }

    /** The rough solid's field at a point, negative inside. */
    fun at(x: Double, y: Double, z: Double): Double = mean.at(x, y, z) + noiseAt(x, y, z)

    /** The rough solid's field, for anything that takes a [ScalarField3D]. */
    fun toScalarField(): ScalarField3D = { p -> at(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() }

    /** This draw as a mesh, by marching cubes with [resolution] cells along the longest side. */
    fun march(resolution: Int = 128): TriMesh {
        val h = grid.spacing
        val box = AxisAlignedBoundingBox3D(
            Vec3(grid.x.toFloat(), grid.y.toFloat(), grid.z.toFloat()),
            Vec3((grid.x + grid.cellsX * h).toFloat(), (grid.y + grid.cellsY * h).toFloat(), (grid.z + grid.cellsZ * h).toFloat()),
        )
        return marchingCubes(toScalarField(), box, resolution)
    }

    /** The unit normal at a surface point: the solid's gradient plus that of the noise's own waves. */
    fun normal(x: Double, y: Double, z: Double): Vec3 {
        val e = grid.spacing * 0.02
        val g = Vec3(
            ((mean.at(x + e, y, z) - mean.at(x - e, y, z)) / (2 * e)).toFloat(),
            ((mean.at(x, y + e, z) - mean.at(x, y - e, z)) / (2 * e)).toFloat(),
            ((mean.at(x, y, z + e) - mean.at(x, y, z - e)) / (2 * e)).toFloat(),
        )
        return g.add(noise.gradient(Vec3(x.toFloat(), y.toFloat(), z.toFloat()))).normalize()
    }

    /**
     * The distance along the ray from ([ox], [oy], [oz]) in the unit direction ([dx], [dy], [dz]) to
     * the surface, or null if it meets none within [tMax]. It stops where the field first falls to
     * [epsilon].
     *
     * Every step is one of two proved clearances. While the noise is at least `lo`, the solid's field
     * has to fall by `mean + lo` before a surface is possible, and it falls no faster than
     * [SolidExpr.lipschitz]. And within a tile the whole field changes no faster than that plus the
     * tile's gradient bound. Both hold only inside the tile they were measured in, so a step stops
     * at its wall. For a solid with [RoughSolid.isBounded] false the first figure is an estimate.
     */
    fun trace(
        ox: Double, oy: Double, oz: Double, dx: Double, dy: Double, dz: Double,
        tMax: Double = Double.POSITIVE_INFINITY, epsilon: Double = grid.spacing * 0.01, maxSteps: Int = 4096,
    ): Double? {
        val h = grid.spacing
        val o = doubleArrayOf(ox - grid.x, oy - grid.y, oz - grid.z)
        val d = doubleArrayOf(dx, dy, dz)
        val size = doubleArrayOf(grid.cellsX * h, grid.cellsY * h, grid.cellsZ * h)
        val tileCounts = intArrayOf(grid.cellsX / RoughGrid.TILE, grid.cellsY / RoughGrid.TILE, grid.cellsZ / RoughGrid.TILE)
        var t = 0.0; var end = tMax
        for (a in 0..2) {
            if (abs(d[a]) < 1e-12) { if (o[a] < 0 || o[a] > size[a]) return null else continue }
            val p = -o[a] / d[a]; val q = (size[a] - o[a]) / d[a]
            t = max(t, min(p, q)); end = min(end, max(p, q))
        }
        val side = RoughGrid.TILE * h
        val cell = IntArray(3)
        repeat(maxSteps) {
            if (t > end) return null
            val x = ox + dx * t; val y = oy + dy * t; val z = oz + dz * t
            val m = mean.at(x, y, z)
            val clear = m - reach
            if (clear > 0.25 * h) { t += clear / lipschitz; return@repeat }
            var exit = Double.POSITIVE_INFINITY
            for (a in 0..2) {
                val q = (o[a] + d[a] * t) / side
                cell[a] = floor(q).toInt().coerceIn(0, tileCounts[a] - 1)
                if (abs(d[a]) > 1e-12) exit = min(exit, ((cell[a] + if (d[a] > 0) 1 else 0) - q) * side / d[a])
            }
            exit = max(exit, 0.0) + 1e-3 * h
            val at = grid.tile(cell[0], cell[1], cell[2]) * 3
            var step = (m + tiles[at]) / lipschitz
            if (step < exit) {
                val f = m + noiseAt(x, y, z)
                if (f < epsilon) return t
                step = max(step, f / (lipschitz + tiles[at + 2]))
            }
            t += min(step, exit)
        }
        return null
    }
}
