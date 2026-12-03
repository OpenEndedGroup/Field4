@file:afield.runtime.completion.CompletionCategory("Simulation")

/**
 * A sequential lens tracer: rays through a list of refracting surfaces, one after another, the way a
 * lens designer traces a prescription.
 *
 * A [LensPrescription] is a list of [LensSurface]s in order from the object side, each with a vertex
 * radius, a conic, even-asphere coefficients, the distance to the next surface and the index of the
 * material after it. [LensPrescription.trace] follows one real ray (Snell's law in three dimensions at
 * every surface) and returns the points where it crossed them; [LensPrescription.spot] traces a grid
 * over the stop and returns where each ray lands on the sensor; [LensPrescription.paraxialFocalLength]
 * is the first-order focal length from the classic `y-nu` trace:
 *
 *     import afield.simulation.optics.*
 *
 *     val lens = LensPrescription.smartphone()
 *     println(lens.paraxialFocalLength())          // ≈ 4.0 mm, as the patent states
 *     val spot = lens.spot(fieldDeg = 30.0)         // [x, y] pairs on the sensor, mm
 *
 * #### Units and frames
 *
 * Millimetres. The optical axis is +z, from object to image; the first surface's vertex is at z = 0.
 * Field angles are in degrees from the axis, tilted in y. A positive radius has its centre of curvature
 * on the image side. The sag of an even asphere at height ρ is
 * `z(ρ) = cρ² / (1 + √(1 − (1+k)c²ρ²)) + A₄ρ⁴ + A₆ρ⁶ + …`, with c = 1/radius.
 */

package afield.simulation.optics

import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.thickness
import afield.math.linalg.Vec4
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One surface of a [LensPrescription]: a sphere, conic or even asphere about the axis, or a plane.
 *
 * [radius] is the vertex radius (infinite for a plane), [conic] the conic constant k, [asphere] the
 * even-power coefficients A₄, A₆, A₈, … in that order, [thickness] the axial distance to the next
 * surface and [index] the refractive index after this surface. A [stop] surface is the aperture stop:
 * a plane that does not refract.
 */
data class LensSurface(
    val radius: Double,
    val thickness: Double,
    val index: Double,
    val conic: Double = 0.0,
    val asphere: List<Double> = emptyList(),
    val stop: Boolean = false,
) {
    /** The vertex curvature, 1/[radius]; zero for a plane. */
    val curvature: Double get() = if (radius.isInfinite()) 0.0 else 1.0 / radius

    /** The surface's departure along the axis from its vertex plane, at height [rho] (the sag formula above). */
    fun sag(rho: Double): Double {
        val c = curvature
        val r2 = rho * rho
        val root = 1 - (1 + conic) * c * c * r2
        var z = if (root < 0) Double.NaN else c * r2 / (1 + sqrt(root))
        var p = r2 * r2
        for (a in asphere) {
            z += a * p
            p *= r2
        }
        return z
    }

    /** dz/dρ, the slope of the profile at height [rho]. */
    fun slope(rho: Double): Double {
        val c = curvature
        val root = 1 - (1 + conic) * c * c * rho * rho
        var s = if (root <= 0) Double.NaN else c * rho / sqrt(root)
        var power = 4
        for (a in asphere) {
            s += power * a * Math.pow(rho, (power - 1).toDouble())
            power += 2
        }
        return s
    }
}

/** A real ray through a [LensPrescription]: the [points] `[x, y, z]` where it met each surface, then the sensor; [ok] is false when it missed a surface or was totally reflected. */
class TracedRay(val points: List<DoubleArray>, val ok: Boolean) {
    /** Where the ray reached the sensor plane, `[x, y]`, or `null` when it did not. */
    val image: DoubleArray? get() = if (ok) points.last().let { doubleArrayOf(it[0], it[1]) } else null
}

/**
 * A sequence of refracting [surfaces] and a sensor: the last surface's [LensSurface.thickness] is the
 * distance from it to the sensor. [stopSemiDiameter] is the radius of the aperture stop (the surface
 * marked [LensSurface.stop], or the first surface).
 */
class LensPrescription(val name: String, val surfaces: List<LensSurface>, val stopSemiDiameter: Double) {
    /** The z of each surface's vertex, and last of all the sensor. */
    val vertices: List<Double> = surfaces.runningFold(0.0) { z, s -> z + s.thickness }

    /** The z of the sensor plane. */
    val sensorZ: Double get() = vertices.last()

    private val stopIndex = surfaces.indexOfFirst { it.stop }.let { if (it < 0) 0 else it }

    /** The index of the medium before surface [i]: air before the first. */
    fun indexBefore(i: Int): Double = if (i == 0) 1.0 else surfaces[i - 1].index

    /**
     * The paraxial (first-order) effective focal length, from a `y-nu` trace of a ray parallel to the axis
     * at unit height: `n′u′ = nu − y·(n′ − n)·c` at each surface, `y ← y + t·u′` between them.
     */
    fun paraxialFocalLength(): Double {
        var y = 1.0
        var nu = 0.0
        for ((i, s) in surfaces.withIndex()) {
            if (!s.stop) nu -= y * (s.index - indexBefore(i)) * s.curvature
            if (i < surfaces.size - 1) y += s.thickness * nu / s.index
        }
        return -1.0 / nu
    }

    /**
     * The Petzval sum `∑ (n′ − n)·c / (n·n′)` over the refracting surfaces, in 1/mm. A flat image needs it
     * near zero; on its own it bends the image onto a sphere of radius about −1/sum.
     */
    fun petzvalSum(): Double = surfaces.withIndex().sumOf { (i, s) ->
        val n = indexBefore(i)
        if (s.stop) 0.0 else (s.index - n) * s.curvature / (n * s.index)
    }

    /**
     * Trace a ray from a distant object at [fieldDeg] degrees through the point ([px], [py]) of the stop,
     * in units of the stop's radius (so the unit disc is the open aperture). The sensor sits [defocus]
     * further back than [sensorZ].
     */
    fun trace(fieldDeg: Double, px: Double, py: Double, defocus: Double = 0.0): TracedRay {
        val a = fieldDeg * PI / 180
        val dir = doubleArrayOf(0.0, sin(a), cos(a))
        val zStop = vertices[stopIndex]
        val sx = px * stopSemiDiameter
        val sy = py * stopSemiDiameter
        // Start one unit in front of the frontmost vertex, on the line through the stop point.
        val z0 = vertices.min() - 1.0
        val back = (zStop - z0) / dir[2]
        var lx = sx - back * dir[0]
        var ly = sy - back * dir[1]
        if (surfaces.take(stopIndex).any { it.curvature != 0.0 || it.index != 1.0 }) {
            // Glass before the stop bends the ray on its way there: aim it, adjusting the launch point
            // until the ray crosses the stop at (sx, sy) (Newton with a finite-difference Jacobian).
            repeat(12) {
                val h = 1e-6
                val at = launch(z0, lx, ly, dir, 0.0).points.getOrNull(stopIndex + 1) ?: return@repeat
                val ex = at[0] - sx
                val ey = at[1] - sy
                if (abs(ex) + abs(ey) < 1e-11) return@repeat
                val ax = launch(z0, lx + h, ly, dir, 0.0).points.getOrNull(stopIndex + 1) ?: return@repeat
                val ay = launch(z0, lx, ly + h, dir, 0.0).points.getOrNull(stopIndex + 1) ?: return@repeat
                val j00 = (ax[0] - at[0]) / h; val j10 = (ax[1] - at[1]) / h
                val j01 = (ay[0] - at[0]) / h; val j11 = (ay[1] - at[1]) / h
                val det = j00 * j11 - j01 * j10
                lx -= (j11 * ex - j01 * ey) / det
                ly -= (-j10 * ex + j00 * ey) / det
            }
        }
        return launch(z0, lx, ly, dir, defocus)
    }

    private fun launch(z0: Double, lx: Double, ly: Double, dir: DoubleArray, defocus: Double): TracedRay {
        var p = doubleArrayOf(lx, ly, z0)
        var d = dir
        val points = mutableListOf(p)
        for ((i, s) in surfaces.withIndex()) {
            val hit = intersect(s, vertices[i], p, d) ?: return TracedRay(points, false)
            p = hit
            points += p
            if (s.stop) continue
            val nrm = normal(s, p)
            d = refract(d, nrm, indexBefore(i), s.index) ?: return TracedRay(points, false)
        }
        val t = (sensorZ + defocus - p[2]) / d[2]
        points += doubleArrayOf(p[0] + t * d[0], p[1] + t * d[1], p[2] + t * d[2])
        return TracedRay(points, true)
    }

    /**
     * Where rays from [fieldDeg] land on the sensor (shifted by [defocus]): a square grid of [grid]×[grid]
     * points over the stop, kept inside the unit disc, as `[x, y]` in millimetres.
     */
    fun spot(fieldDeg: Double, grid: Int = 21, defocus: Double = 0.0): List<DoubleArray> {
        val out = mutableListOf<DoubleArray>()
        for (j in 0 until grid) for (i in 0 until grid) {
            val px = -1 + 2.0 * (i + 0.5) / grid
            val py = -1 + 2.0 * (j + 0.5) / grid
            if (px * px + py * py > 1) continue
            trace(fieldDeg, px, py, defocus).image?.let { out += it }
        }
        return out
    }

    /** The root-mean-square distance of [spot] points from their centroid, in millimetres. */
    fun rmsSpotRadius(fieldDeg: Double, grid: Int = 21, defocus: Double = 0.0): Double {
        val pts = spot(fieldDeg, grid, defocus)
        if (pts.isEmpty()) return Double.NaN
        val cx = pts.sumOf { it[0] } / pts.size
        val cy = pts.sumOf { it[1] } / pts.size
        return sqrt(pts.sumOf { (it[0] - cx) * (it[0] - cx) + (it[1] - cy) * (it[1] - cy) } / pts.size)
    }

    /**
     * How far behind the sensor (negative: in front) the rays of a thin fan from [fieldDeg] cross: the
     * tangential fan in the plane of the field tilt when [tangential], the sagittal fan across it
     * otherwise. Plotted against field angle this is the field curvature.
     */
    fun focusShift(fieldDeg: Double, tangential: Boolean, eps: Double = 0.02): Double {
        val chief = trace(fieldDeg, 0.0, 0.0)
        val a = if (tangential) trace(fieldDeg, 0.0, eps) else trace(fieldDeg, eps, 0.0)
        if (!chief.ok || !a.ok) return Double.NaN
        // Each ray's last segment, from the last surface to the sensor; where they meet is the focus.
        fun seg(r: TracedRay): Pair<DoubleArray, DoubleArray> {
            val q = r.points[r.points.size - 2]
            val e = r.points.last()
            return q to doubleArrayOf(e[0] - q[0], e[1] - q[1], e[2] - q[2])
        }
        val (q0, d0) = seg(chief)
        val (q1, d1) = seg(a)
        val k = if (tangential) 1 else 0
        // The two segments projected onto the (k, z) plane are lines k = q + (z − q_z)·slope; intersect them.
        val s0 = d0[k] / d0[2]
        val s1 = d1[k] / d1[2]
        val zMeet = (q1[k] - q1[2] * s1 - (q0[k] - q0[2] * s0)) / (s0 - s1)
        return zMeet - sensorZ
    }

    /**
     * The largest height at which rays from fields 0 up to [maxFieldDeg] cross each surface: the clear
     * semi-aperture a drawing of the elements needs.
     */
    fun clearSemiApertures(maxFieldDeg: Double): List<Double> {
        val out = DoubleArray(surfaces.size)
        for (f in listOf(0.0, maxFieldDeg * 0.5, maxFieldDeg, -maxFieldDeg)) for (py in listOf(-1.0, 1.0)) {
            val r = trace(f, 0.0, py)
            for (i in surfaces.indices) {
                val p = r.points.getOrNull(i + 1) ?: break
                out[i] = max(out[i], sqrt(p[0] * p[0] + p[1] * p[1]))
            }
        }
        return out.toList()
    }

    /**
     * A side view for a `showPlane` figure: each glass element as a filled outline (its two surfaces'
     * profiles from [LensSurface.sag], out to the clear apertures for [maxFieldDeg]), the stop, the
     * sensor, and a fan of [rays] meridional rays from each angle in [fields], each fan in its colour from
     * [colors]. A point (z, y) in millimetres is drawn at (`left + z·scale`, `axis − y·scale`).
     */
    fun sideView(
        fields: List<Double>,
        colors: List<Vec4>,
        scale: Double,
        left: Double,
        axis: Double,
        maxFieldDeg: Double = fields.maxOf { abs(it) },
        rays: Int = 7,
    ): List<FLine> {
        fun px(z: Double) = left + z * scale
        fun py(y: Double) = axis - y * scale
        val clear = clearSemiApertures(maxFieldDeg).map { it * 1.05 }
        val out = mutableListOf<FLine>()
        for (i in surfaces.indices) {
            if (surfaces[i].index == 1.0 || surfaces[i].stop || i + 1 >= surfaces.size) continue
            val a = surfaces[i]
            val b = surfaces[i + 1]
            val h = max(clear[i], clear[i + 1])
            out += FLine().also { f ->
                for (k in 0..40) {
                    val y = -h + 2 * h * k / 40
                    val z = vertices[i] + a.sag(minOf(abs(y), clear[i]))
                    if (k == 0) f.moveTo(px(z), py(y)) else f.lineTo(px(z), py(y))
                }
                for (k in 40 downTo 0) {
                    val y = -h + 2 * h * k / 40
                    f.lineTo(px(vertices[i + 1] + b.sag(minOf(abs(y), clear[i + 1]))), py(y))
                }
                f.close()
                f.filled = true
                f.color = Vec4(0.4f, 0.9f, 1.0f, if (a.index > 1.6) 0.4f else 0.2f)
            }
        }
        val stopZ = vertices[stopIndex]
        for (sgn in listOf(-1.0, 1.0)) out += FLine().also { f ->
            f.moveTo(px(stopZ), py(sgn * stopSemiDiameter))
            f.lineTo(px(stopZ), py(sgn * (stopSemiDiameter + 0.4 * clear.max())))
            f.color = Vec4(1f, 1f, 1f, 0.8f)
            f.thickness = 2.5
        }
        val images = fields.mapNotNull { trace(it, 0.0, 0.0).image?.let { p -> abs(p[1]) } }
        val sensorHalf = max(clear.last(), (images.maxOrNull() ?: 0.0) * 1.1)
        out += FLine().also { f ->
            f.moveTo(px(sensorZ), py(-sensorHalf))
            f.lineTo(px(sensorZ), py(sensorHalf))
            f.color = Vec4(1f, 1f, 1f, 0.6f)
            f.thickness = 2.0
        }
        for ((n, field) in fields.withIndex()) for (k in 0 until rays) {
            val r = trace(field, 0.0, -1 + 2.0 * k / (rays - 1) * 0.98 + 0.01)
            if (!r.ok) continue
            out += FLine().also { f ->
                // From where the ray enters the drawing, a little in front of the first glass.
                val p0 = r.points[0]
                val p1 = r.points[1]
                val z0 = vertices.min() - 0.15 * (sensorZ - vertices.min())
                val t = (z0 - p0[2]) / (p1[2] - p0[2])
                f.moveTo(px(z0), py(p0[1] + t * (p1[1] - p0[1])))
                // The stop is not drawn as a corner: in the patent lens it lies behind the first vertex.
                for ((i, p) in r.points.drop(1).withIndex()) if (i >= surfaces.size || !surfaces[i].stop) f.lineTo(px(p[2]), py(p[1]))
                f.color = colors[n % colors.size]
                f.thickness = 1.0
            }
        }
        return out
    }

    /** The same lens with every asphere coefficient multiplied by [k]: 0 leaves only the spheres and conics. */
    fun withAsphereStrength(k: Double): LensPrescription =
        LensPrescription(name, surfaces.map { s -> s.copy(asphere = s.asphere.map { it * k }) }, stopSemiDiameter)

    /** The same lens with every length multiplied by [k]: the focal length scales with it, the angles do not. */
    fun scaled(k: Double): LensPrescription = LensPrescription(
        name,
        surfaces.map { s ->
            var m = 1.0 / (k * k * k)
            s.copy(radius = s.radius * k, thickness = s.thickness * k, asphere = s.asphere.map { a -> (a * m).also { m /= k * k } })
        },
        stopSemiDiameter * k,
    )

    /** The same lens with the sensor moved to the paraxial focus. */
    fun focused(): LensPrescription {
        val last = surfaces.last()
        // A sensor 1 mm behind the last surface gives each ray a final segment to extend.
        val probe = LensPrescription(name, surfaces.dropLast(1) + last.copy(thickness = 1.0), stopSemiDiameter)
        val shift = probe.focusShift(0.0, tangential = true, eps = 0.01)
        return LensPrescription(name, surfaces.dropLast(1) + last.copy(thickness = 1.0 + shift), stopSemiDiameter)
    }

    companion object {
        private fun intersect(s: LensSurface, zv: Double, p: DoubleArray, d: DoubleArray): DoubleArray? {
            // Start from the vertex plane, then Newton on f(t) = z(t) − zv − sag(ρ(t)).
            var t = (zv - p[2]) / d[2]
            repeat(40) {
                val x = p[0] + t * d[0]
                val y = p[1] + t * d[1]
                val z = p[2] + t * d[2]
                val rho = sqrt(x * x + y * y)
                val f = z - zv - s.sag(rho)
                if (f.isNaN()) return null
                val ds = if (rho < 1e-12) 0.0 else s.slope(rho) / rho
                val df = d[2] - ds * (x * d[0] + y * d[1])
                val step = f / df
                t -= step
                if (abs(step) < 1e-12) return doubleArrayOf(p[0] + t * d[0], p[1] + t * d[1], p[2] + t * d[2])
            }
            return null
        }

        private fun normal(s: LensSurface, p: DoubleArray): DoubleArray {
            val rho = sqrt(p[0] * p[0] + p[1] * p[1])
            val ds = if (rho < 1e-12) 0.0 else s.slope(rho) / rho
            val n = doubleArrayOf(-ds * p[0], -ds * p[1], 1.0)
            val l = sqrt(n[0] * n[0] + n[1] * n[1] + 1)
            return doubleArrayOf(n[0] / l, n[1] / l, n[2] / l)
        }

        /** Snell's law in vector form; `null` for total internal reflection. */
        private fun refract(d: DoubleArray, nrm: DoubleArray, n1: Double, n2: Double): DoubleArray? {
            var cosI = -(d[0] * nrm[0] + d[1] * nrm[1] + d[2] * nrm[2])
            var m = nrm
            if (cosI < 0) {
                m = doubleArrayOf(-nrm[0], -nrm[1], -nrm[2])
                cosI = -cosI
            }
            val eta = n1 / n2
            val k = 1 - eta * eta * (1 - cosI * cosI)
            if (k < 0) return null
            val c = eta * cosI - sqrt(k)
            return doubleArrayOf(eta * d[0] + c * m[0], eta * d[1] + c * m[1], eta * d[2] + c * m[2])
        }

        /** A single glass lens: front radius [r1], back radius [r2], centre [thickness], [index], the sensor [back] behind it, stop at the front. */
        fun singlet(r1: Double, r2: Double, thickness: Double, index: Double, back: Double, semiDiameter: Double): LensPrescription =
            LensPrescription("singlet", listOf(LensSurface(r1, thickness, index), LensSurface(r2, back, 1.0)), semiDiameter)

        /**
         * A Cooke triplet: two positive LAK9 elements around a negative SF5 one, the stop on the flint's
         * front face. The design is Geiser's f/4, ±20°, 50 mm triplet as tabulated in José Sasián, *Lens
         * Design OPTI 517*, lecture "Cooke triplet", slide 7 (University of Arizona): radii 23.713,
         * 7331.288, −24.456, 21.896, 86.759, −20.4942 mm; spacings 4.831, 5.86, 0.975, 4.822, 3.127 mm and
         * 41.10346 mm to the image. Indices are Schott's d-line values, LAK9 1.6910 and SF5 1.6727.
         * [focalLength] scales the whole design (the published one is about 50 mm); the stop is sized so
         * the entrance pupil is focal length / 4.
         */
        fun cookeTriplet(focalLength: Double = 50.0): LensPrescription {
            val lak9 = 1.6910
            val sf5 = 1.6727
            val surfaces = listOf(
                LensSurface(23.713, 4.831, lak9),
                LensSurface(7331.288, 5.86, 1.0),
                LensSurface(Double.POSITIVE_INFINITY, 0.0, 1.0, stop = true),
                LensSurface(-24.456, 0.975, sf5),
                LensSurface(21.896, 4.822, 1.0),
                LensSurface(86.759, 3.127, lak9),
                LensSurface(-20.4942, 41.10346, 1.0),
            )
            // The stop radius that passes an axial beam of radius f/8 (f/4): a paraxial ray to the stop.
            val probe = LensPrescription("probe", surfaces, 1.0)
            val f = probe.paraxialFocalLength()
            var y = f / 8
            var nu = 0.0
            for ((i, s) in surfaces.withIndex()) {
                if (s.stop) break
                nu -= y * (s.index - probe.indexBefore(i)) * s.curvature
                y += s.thickness * nu / s.index
            }
            return LensPrescription("Cooke triplet (Geiser, f/4)", surfaces, y).scaled(focalLength / f)
        }

        /**
         * The six-element smartphone camera lens of US patent application 2017/0299845 A1 (Apple), first
         * embodiment, "lens system 110", Tables 1 and 2A–2C: f = 4 mm, f/1.8, half field 38°. Five plastics
         * at n = 1.545 and one high-index plastic at 1.640, every lens surface an even asphere up to A₂₀,
         * then a flat IR filter and the sensor. Surfaces S3–S16 of the patent in order; the stop is the
         * patent's S2, a plane 0.2967 mm behind the first vertex (so the
         * first lens surface follows it at a negative distance, as in the patent's table).
         */
        fun smartphone(): LensPrescription = LensPrescription(
            "US 2017/0299845 A1, lens system 110",
            listOf(
                LensSurface(Double.POSITIVE_INFINITY, -0.2967, 1.0, stop = true),
                LensSurface(2.2001, 0.5857, 1.545, asphere = listOf(1.94742E-03, 3.01649E-03, 7.79493E-03, -1.61730E-02, 1.51498E-02, -5.33754E-03)),
                LensSurface(7.8533, 0.3165, 1.0, asphere = listOf(-3.06430E-02, 3.08167E-02, -1.92082E-02, -2.31225E-03, 1.13409E-02, -7.34768E-03)),
                LensSurface(3.9452, 0.2540, 1.640, asphere = listOf(-2.34868E-01, 1.52848E-01, -5.71983E-02, -2.28201E-02, 3.23800E-02, -1.47561E-02)),
                LensSurface(1.8392, 0.1433, 1.0, asphere = listOf(-2.42440E-01, 1.79201E-01, -1.26144E-01, 6.61102E-02, -2.65255E-02, 4.54964E-03)),
                LensSurface(3.7628, 0.6553, 1.545, asphere = listOf(-6.40257E-03, -7.56965E-03, -2.69463E-02, 3.07352E-02, -2.02858E-02, 4.61602E-03)),
                LensSurface(-9.1748, 0.3100, 1.0, asphere = listOf(-1.13243E-02, 2.65339E-02, -4.56762E-02, 2.14388E-02, -8.08709E-03, 1.67454E-03)),
                LensSurface(-4.8096, 0.5241, 1.545, asphere = listOf(-6.24328E-02, 1.07479E-01, -1.29872E-01, 9.49171E-02, -3.91544E-02, 8.33900E-03, -2.96682E-04, -1.64410E-04)),
                LensSurface(9.2340, 0.1000, 1.0, asphere = listOf(-3.55800E-01, 2.75575E-01, -1.54492E-01, 5.96377E-02, -1.43857E-02, 4.49095E-03, -1.59437E-03, 2.27097E-04)),
                LensSurface(1.4328, 0.5271, 1.545, conic = -1.0, asphere = listOf(-1.33939E-01, 6.65563E-02, -4.72003E-02, -5.72527E-03, 2.25401E-02, -1.11988E-02, 2.26626E-03, -1.64895E-04)),
                LensSurface(4.9841, 0.4706, 1.0, asphere = listOf(1.76831E-01, -1.48911E-01, 2.53123E-02, 1.70834E-02, -1.15030E-02, 3.00751E-03, -3.78263E-04, 1.87296E-05, 1.19759E-08)),
                LensSurface(1.7349, 0.4500, 1.545, conic = -1.0, asphere = listOf(-3.35772E-01, 9.43709E-02, 5.16187E-02, -7.01966E-02, 3.50377E-02, -9.52759E-03, 1.47430E-03, -1.21780E-04, 4.16141E-06)),
                LensSurface(1.0513, 0.3034, 1.0, conic = -1.0, asphere = listOf(-4.10700E-01, 2.52834E-01, -1.22801E-01, 4.26734E-02, -1.02969E-02, 1.69864E-03, -1.83493E-04, 1.16681E-05, -3.29217E-07)),
                LensSurface(Double.POSITIVE_INFINITY, 0.2100, 1.517),
                LensSurface(Double.POSITIVE_INFINITY, 0.6000, 1.0),
            ),
            stopSemiDiameter = 4.0 / 1.8 / 2,
        )
    }
}
