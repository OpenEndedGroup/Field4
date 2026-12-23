@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.geometry.spectral

import afield.geometry.mesh.TriMesh
import afield.math.linalg.Vec3
import afield.math.linalg.Vector3d
import java.util.stream.IntStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real spherical harmonics for a three-coordinate map defined on the unit sphere.
 * Modes are ordered by degree and then by order from -degree to +degree. Negative
 * orders use sine and positive orders use cosine. The basis is orthonormal for
 * the sphere's area measure divided by its total area.
 */
class SphericalHarmonics(val maxDegree: Int) {
    init {
        require(maxDegree in 0..32)
    }

    private val modes = (0..maxDegree).flatMap { degree ->
        List(2 * degree + 1) { SpectralMode(sqrt(degree * (degree + 1.0))) }
    }
    private val normalization = Array(maxDegree + 1) { degree ->
        DoubleArray(degree + 1).apply {
            this[0] = sqrt(2.0 * degree + 1)
            if (degree > 0) this[1] = this[0] * sqrt(2.0 / (degree * (degree + 1.0)))
            for (order in 2..degree) {
                this[order] = this[order - 1] / sqrt((degree - order + 1.0) * (degree + order))
            }
        }
    }

    /**
     * Project a spherical parameterization using Gauss–Legendre latitude weights and a uniform
     * azimuth grid. Increase [latitudes] to resolve finer detail in the input before truncation.
     */
    fun fit(latitudes: Int = maxOf(16, 2 * (maxDegree + 1)), sample: (Vec3) -> Vec3): Spectrum =
        project(latitudes, parallel = false, sample)

    private fun project(latitudes: Int, parallel: Boolean, sample: (Vec3) -> Vec3): Spectrum {
        require(latitudes > maxDegree && latitudes <= Int.MAX_VALUE / 2)
        val azimuths = 2 * latitudes
        // Sum around each circle of latitude first: for one order, every degree shares that sum.
        val orders = maxDegree + 1
        val cosines = DoubleArray(azimuths) { cos(TAU * it / azimuths) }
        val sines = DoubleArray(azimuths) { sin(TAU * it / azimuths) }
        val nodes = gaussLegendre(latitudes)
        fun aroundLatitude(z: Double): DoubleArray {
            val around = DoubleArray(6 * orders)
            val radius = sqrt(1 - z * z)
            for (i in 0 until azimuths) {
                val point = sample(Vec3((radius * cosines[i]).toFloat(), (radius * sines[i]).toFloat(), z.toFloat()))
                require(point.isFinite()) { "The spherical parameterization returned a non-finite position" }
                for (order in 0 until orders) {
                    val turn = (order.toLong() * i % azimuths).toInt()
                    val at = 6 * order
                    around[at] += point.x * cosines[turn]
                    around[at + 1] += point.y * cosines[turn]
                    around[at + 2] += point.z * cosines[turn]
                    around[at + 3] += point.x * sines[turn]
                    around[at + 4] += point.y * sines[turn]
                    around[at + 5] += point.z * sines[turn]
                }
            }
            return around
        }
        val rows = IntStream.range(0, latitudes).let { if (parallel) it.parallel() else it }
            .mapToObj { aroundLatitude(nodes[it].first) }.toList()

        val coefficients = DoubleArray(modes.size * 6)
        val basis = DoubleArray(modes.size)
        for ((row, node) in nodes.withIndex()) {
            val (z, weight) = node
            val around = rows[row]
            // At azimuth zero every cosine is one, which leaves the latitude part of the basis.
            fillBasis(z, 0.0, basis)
            for (order in 0 until orders) for (degree in order..maxDegree) {
                val center = degree * (degree + 1)
                val latitude = basis[center + order] * weight / (2 * azimuths)
                for (axis in 0..2) {
                    coefficients[6 * (center + order) + axis] += latitude * around[6 * order + axis]
                    if (order > 0) coefficients[6 * (center - order) + axis] += latitude * around[6 * order + 3 + axis]
                }
            }
        }
        return Spectrum(3, modes, coefficients, this)
    }

    fun evaluate(spectrum: Spectrum, direction: Vec3, throughDegree: Int = maxDegree): Vec3 {
        require(spectrum.domain === this && throughDegree in 0..maxDegree)
        val x = direction.x.toDouble()
        val y = direction.y.toDouble()
        val z = direction.z.toDouble()
        val length = sqrt(x * x + y * y + z * z)
        require(length.isFinite() && length > 0)
        val basis = DoubleArray(modes.size)
        fillBasis(z / length, atan2(y, x), basis)
        val sum = DoubleArray(3)
        for (mode in 0 until (throughDegree + 1) * (throughDegree + 1)) {
            spectrum.accumulate(mode, basis[mode], 0.0, sum)
        }
        return Vec3(sum[0].toFloat(), sum[1].toFloat(), sum[2].toFloat())
    }

    /**
     * Fit a whole closed surface through its map to the sphere: each grid direction looks up the
     * surface point that maps there. Unlike a radial envelope, this reaches every part of the
     * surface, including the parts hidden from any one interior point.
     */
    fun fit(map: SphereMap, latitudes: Int = maxOf(64, 4 * (maxDegree + 1))): Spectrum =
        project(latitudes, parallel = true, map::surfacePoint)

    /**
     * The reconstructed surface at every vertex of [sphere], as a mesh with exact normals and, per
     * vertex, the curvatures from [surfaceAt]. Pass an [afield.geometry.mesh.icosphereMesh] for
     * even detail, or a [SphereMap.sphereMesh] to get the fitted surface's own triangles back.
     */
    fun surface(spectrum: Spectrum, sphere: TriMesh, throughDegree: Int = maxDegree): HarmonicSurface {
        val points = IntStream.range(0, sphere.vertexCount).parallel()
            .mapToObj { surfaceAt(spectrum, sphere.position(it), throughDegree) }.toList()
        fun flat(of: (HarmonicSurfacePoint) -> Vec3) = FloatArray(3 * points.size).also { out ->
            for ((i, point) in points.withIndex()) {
                val v = of(point)
                out[3 * i] = v.x; out[3 * i + 1] = v.y; out[3 * i + 2] = v.z
            }
        }
        return HarmonicSurface(TriMesh(flat { it.position }, sphere.indices, normals = flat { it.normal }), points)
    }

    /**
     * The reconstructed surface at [direction], with its outward normal and its curvatures. They
     * come from the exact first and second derivatives of the harmonics, not from a mesh.
     */
    fun surfaceAt(spectrum: Spectrum, direction: Vec3, throughDegree: Int = maxDegree): HarmonicSurfacePoint {
        require(spectrum.domain === this && spectrum.channels == 3 && throughDegree in 0..maxDegree)
        val s = Vector3d(direction.x.toDouble(), direction.y.toDouble(), direction.z.toDouble())
        require(s.isFinite() && s.lengthSquared() > 0)
        s.normalize()
        // Any tangent frame will do: with t1 × t2 = s the surface normal points outward.
        val t1 = (if (abs(s.z) < 0.9) Vector3d(0.0, 0.0, 1.0) else Vector3d(1.0, 0.0, 0.0)).cross(s).normalize()
        val t2 = Vector3d(s).cross(t1)
        val sum = Array(6) { DoubleArray(3) }
        differentiateBasis(s, t1, t2, throughDegree) { mode, jet ->
            for (k in 0 until 6) spectrum.accumulate(mode, jet[k], 0.0, sum[k])
        }
        fun vector(k: Int) = Vector3d(sum[k][0], sum[k][1], sum[k][2])
        val u = vector(1)
        val v = vector(2)
        val normal = Vector3d(u).cross(v)
        val stretch = normal.length()
        normal.div(stretch)
        val e = u.dot(u); val f = u.dot(v); val g = v.dot(v)
        val l = -vector(3).dot(normal); val m = -vector(4).dot(normal); val n = -vector(5).dot(normal)
        val determinant = stretch * stretch
        return HarmonicSurfacePoint(
            Vec3(sum[0][0].toFloat(), sum[0][1].toFloat(), sum[0][2].toFloat()),
            Vec3(normal.x.toFloat(), normal.y.toFloat(), normal.z.toFloat()),
            meanCurvature = (e * n - 2 * f * m + g * l) / (2 * determinant),
            gaussianCurvature = (l * n - m * m) / determinant,
            areaStretch = stretch,
        )
    }

    /**
     * Value, ∂u, ∂v, ∂uu, ∂uv and ∂vv of every mode along `p(u, v) = s√(1 − u² − v²) + u t1 + v t2`.
     * This is [fillBasis]'s recurrence on second-order jets. It uses (x + iy)ᵐ where fillBasis
     * uses sines and cosines of the azimuth, so the poles are ordinary points.
     */
    private inline fun differentiateBasis(
        s: Vector3d, t1: Vector3d, t2: Vector3d, throughDegree: Int, visit: (mode: Int, jet: DoubleArray) -> Unit,
    ) {
        val x = doubleArrayOf(s.x, t1.x, t2.x, -s.x, 0.0, -s.x)
        val y = doubleArrayOf(s.y, t1.y, t2.y, -s.y, 0.0, -s.y)
        val z = doubleArrayOf(s.z, t1.z, t2.z, -s.z, 0.0, -s.z)
        var real = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0, 0.0)
        var imaginary = DoubleArray(6)
        val scaled = DoubleArray(6)
        for (order in 0..throughDegree) {
            if (order > 0) {
                val a = jetProduct(real, x); val b = jetProduct(imaginary, y)
                val c = jetProduct(real, y); val d = jetProduct(imaginary, x)
                val factor = -(2 * order - 1.0)
                real = DoubleArray(6) { factor * (a[it] - b[it]) }
                imaginary = DoubleArray(6) { factor * (c[it] + d[it]) }
            }
            for (side in 0..(if (order > 0) 1 else 0)) {
                var previous = DoubleArray(6)
                var current = if (side == 0) real else imaginary
                for (degree in order..throughDegree) {
                    val scale = normalization[degree][order]
                    for (k in 0 until 6) scaled[k] = current[k] * scale
                    visit(degree * (degree + 1) + (if (side == 0) order else -order), scaled)
                    val raised = jetProduct(z, current)
                    val next = DoubleArray(6) {
                        ((2 * degree + 1) * raised[it] - (degree + order) * previous[it]) / (degree - order + 1)
                    }
                    previous = current
                    current = next
                }
            }
        }
    }

    private fun fillBasis(z: Double, phi: Double, basis: DoubleArray) {
        val radius = sqrt((1 - z * z).coerceAtLeast(0.0))
        var diagonal = 1.0
        for (order in 0..maxDegree) {
            if (order > 0) diagonal *= -(2 * order - 1) * radius
            val cosine = cos(order * phi)
            val sine = sin(order * phi)
            var previous = 0.0
            var current = diagonal
            for (degree in order..maxDegree) {
                val center = degree * (degree + 1)
                val value = current * normalization[degree][order]
                basis[center + order] = value * cosine
                if (order > 0) basis[center - order] = value * sine
                val next = ((2 * degree + 1) * z * current - (degree + order) * previous) / (degree - order + 1)
                previous = current
                current = next
            }
        }
    }
}

/** Product of two functions given as value, ∂u, ∂v, ∂uu, ∂uv, ∂vv. */
private fun jetProduct(a: DoubleArray, b: DoubleArray): DoubleArray = doubleArrayOf(
    a[0] * b[0],
    a[1] * b[0] + a[0] * b[1],
    a[2] * b[0] + a[0] * b[2],
    a[3] * b[0] + 2 * a[1] * b[1] + a[0] * b[3],
    a[4] * b[0] + a[1] * b[2] + a[2] * b[1] + a[0] * b[4],
    a[5] * b[0] + 2 * a[2] * b[2] + a[0] * b[5],
)

/**
 * A point of a spherical-harmonic surface, from [SphericalHarmonics.surfaceAt].
 *
 * @param meanCurvature the average of the two principal curvatures, positive where the surface is
 *   convex: `1 / r` on a sphere of radius `r`, the convention of [afield.geometry.mesh.meanCurvature].
 * @param gaussianCurvature the product of the two principal curvatures: `1 / r²` on that sphere.
 * @param areaStretch surface area per unit area of the parameter sphere. Curvature divides by it,
 *   so where it nears zero the surface pinches and the curvature blows up.
 */
class HarmonicSurfacePoint(
    val position: Vec3,
    val normal: Vec3,
    val meanCurvature: Double,
    val gaussianCurvature: Double,
    val areaStretch: Double,
)

/** A spherical-harmonic surface sampled into a mesh, with one [points] entry per vertex. */
class HarmonicSurface(val mesh: TriMesh, val points: List<HarmonicSurfacePoint>)

private fun gaussLegendre(count: Int): List<Pair<Double, Double>> {
    val nodes = MutableList(count) { 0.0 to 0.0 }
    fun polynomial(z: Double): Pair<Double, Double> {
        var previous = 0.0
        var current = 1.0
        for (i in 1..count) {
            val next = ((2 * i - 1) * z * current - (i - 1) * previous) / i
            previous = current
            current = next
        }
        val derivative = count * (previous - z * current) / (1 - z * z)
        return current to derivative
    }
    for (i in 0 until (count + 1) / 2) {
        var z = cos(PI * (i + 0.75) / (count + 0.5))
        var converged = false
        for (iteration in 0 until 20) {
            val (value, derivative) = polynomial(z)
            val delta = value / derivative
            z -= delta
            if (abs(delta) < 1e-15) {
                converged = true
                break
            }
        }
        check(converged) { "Gauss–Legendre node did not converge" }
        val derivative = polynomial(z).second
        val weight = 2 / ((1 - z * z) * derivative * derivative)
        nodes[i] = -z to weight
        nodes[count - 1 - i] = z to weight
    }
    return nodes
}
