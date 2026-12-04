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
 * #### Apertures, vignetting and folds
 *
 * A surface with a finite [LensSurface.semiDiameter] is cut off at that height: a ray that meets it
 * further out is stopped there, and [TracedRay.clippedAt] says where. The aperture stop clips at
 * [LensPrescription.stopSemiDiameter]. [LensPrescription.relativeIllumination] is the brightness of the
 * image at a field angle against the centre, counting both the rays the rims stop (vignetting) and the
 * cos⁴-like falloff of a tilted beam. A [Fold] surface is a plane mirror (or a prism's reflecting face):
 * rays are traced in the unfolded frame, which is exact for plane mirrors, and
 * [LensPrescription.foldedPath] and [LensPrescription.sideView] draw them folded.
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
 * [semiDiameter] is the clear aperture: a ray meeting the surface further than this from the axis is
 * stopped (infinite, the default, never stops one). A [fold] makes the surface a plane mirror instead
 * of a refracting one; its [radius] is ignored and [index] is the medium after it (the same glass, for a
 * reflecting face inside a prism).
 */
data class LensSurface(
    val radius: Double,
    val thickness: Double,
    val index: Double,
    val conic: Double = 0.0,
    val asphere: List<Double> = emptyList(),
    val stop: Boolean = false,
    val semiDiameter: Double = Double.POSITIVE_INFINITY,
    val fold: Fold? = null,
) {
    /** True for a surface that bends rays by refraction: neither the stop nor a fold mirror. */
    val refracts: Boolean get() = !stop && fold == null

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

/**
 * A plane mirror at a surface of a [LensPrescription], turning the axis by [deviationDeg] degrees in the
 * y–z plane (positive turns +z towards +y, so a 90° fold sends the light upward in a side view). The mirror
 * is tilted by half the deviation. When [totalInternal] is true it is an uncoated prism face that
 * reflects only by total internal reflection: a ray meeting it more steeply than the critical angle of
 * the glass before it leaks out and is lost.
 */
data class Fold(val deviationDeg: Double = 90.0, val totalInternal: Boolean = false) {
    /** The mirror's tilt from the axis, half the deviation, in radians. */
    val tilt: Double get() = deviationDeg * PI / 360
}

/**
 * A real ray through a [LensPrescription]: the [points] `[x, y, z]` (in the unfolded frame) where it met
 * each surface, then the sensor; [ok] is false when it missed a surface, was totally reflected, or was
 * stopped. [clippedAt] is the index of the surface whose rim (or failed total internal reflection, or an
 * element's edge, where the ray would meet this face behind the last) stopped it, the last of its [points]; −1 when nothing did.
 */
class TracedRay(val points: List<DoubleArray>, val ok: Boolean, val clippedAt: Int = -1) {
    /** True when an aperture rim, the stop, or a leaking prism face stopped this ray. */
    val clipped: Boolean get() = clippedAt >= 0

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
            if (s.refracts) nu -= y * (s.index - indexBefore(i)) * s.curvature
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
        if (s.refracts) (s.index - n) * s.curvature / (n * s.index) else 0.0
    }

    /**
     * Trace a ray from a distant object at [fieldDeg] degrees through the point ([px], [py]) of the stop,
     * in units of the stop's radius (so the unit disc is the open aperture). The sensor sits [defocus]
     * further back than [sensorZ]. With [clip] the rims and the stop stop rays that meet them outside
     * their semi-diameters; without it every surface is unbounded.
     */
    fun trace(fieldDeg: Double, px: Double, py: Double, defocus: Double = 0.0, clip: Boolean = true): TracedRay {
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
        return launch(z0, lx, ly, dir, defocus, clip)
    }

    /**
     * Follow one ray from the launch plane at [z0]. With [edges] a ray that meets a surface behind the one
     * before it is stopped there: it is above an element's edge, where the element's faces cross.
     * Only [pupilArea] asks for that so far; [trace] and the spots it feeds still let such rays through.
     */
    private fun launch(z0: Double, lx: Double, ly: Double, dir: DoubleArray, defocus: Double, clip: Boolean = false, edges: Boolean = false): TracedRay {
        var p = doubleArrayOf(lx, ly, z0)
        var d = dir
        val points = mutableListOf(p)
        // Where the ray last met glass or a mirror. The stop is only a plane, which a ray may cross
        // after a concave face that bulges in front of it, so it does not count.
        var last = p
        for ((i, s) in surfaces.withIndex()) {
            val f = s.fold
            val hit = (if (f != null) foldHit(f, vertices[i], p, d) else intersect(s, vertices[i], p, d)) ?: return TracedRay(points, false)
            p = hit
            points += p
            if (edges && !s.stop) {
                // Each surface lies ahead of the one before. Above an element's edge, where its two
                // faces cross, the next face's intersection is behind the last: there is no glass there,
                // so the edge stops the ray as a rim would.
                val ahead = (p[0] - last[0]) * d[0] + (p[1] - last[1]) * d[1] + (p[2] - last[2]) * d[2]
                if (ahead <= 0) return TracedRay(points, false, i)
            }
            if (!s.stop) last = p
            if (clip) {
                val limit = if (i == stopIndex) minOf(stopSemiDiameter, s.semiDiameter) else s.semiDiameter
                val r = if (f != null) mirrorRadius(f, vertices[i], p) else sqrt(p[0] * p[0] + p[1] * p[1])
                if (r > limit * (1 + 1e-9)) return TracedRay(points, false, i)
            }
            if (s.stop) continue
            if (f != null) {
                // A plane mirror in the unfolded frame leaves the direction alone; an uncoated face
                // reflects only beyond the critical angle.
                if (f.totalInternal) {
                    val cosI = abs(d[1] * cos(f.tilt) - d[2] * sin(f.tilt))
                    val n = indexBefore(i)
                    if (n * n * (1 - cosI * cosI) < 1) return TracedRay(points, false, i)
                }
                continue
            }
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
     * The largest height at which rays from fields 0 up to [maxFieldDeg] cross each surface, with no rim
     * stopping them: the clear semi-aperture each surface would need to pass the whole stop. On a fold
     * mirror it is the distance from the mirror's centre, measured in its tilted plane.
     */
    fun clearSemiApertures(maxFieldDeg: Double): List<Double> {
        val out = DoubleArray(surfaces.size)
        for (f in listOf(0.0, maxFieldDeg * 0.5, maxFieldDeg, -maxFieldDeg)) for (py in listOf(-1.0, 1.0)) {
            val r = trace(f, 0.0, py, clip = false)
            for (i in surfaces.indices) {
                val p = r.points.getOrNull(i + 1) ?: break
                val fold = surfaces[i].fold
                out[i] = max(out[i], if (fold != null) mirrorRadius(fold, vertices[i], p) else sqrt(p[0] * p[0] + p[1] * p[1]))
            }
        }
        return out.toList()
    }

    /**
     * The fraction of the rays aimed over the stop from [fieldDeg] (a [grid]×[grid] square kept inside the
     * unit disc, as [spot] uses) that a rim stops before the sensor. Zero when the stop alone limits the
     * beam; this is the vignetting a lens designer quotes.
     */
    fun vignetting(fieldDeg: Double, grid: Int = 31): Double {
        var all = 0
        var stopped = 0
        for (j in 0 until grid) for (i in 0 until grid) {
            val px = -1 + 2.0 * (i + 0.5) / grid
            val py = -1 + 2.0 * (j + 0.5) / grid
            if (px * px + py * py > 1) continue
            all++
            if (!trace(fieldDeg, px, py).ok) stopped++
        }
        return if (all == 0) 0.0 else stopped.toDouble() / all
    }

    /**
     * The cross-section, in mm², of the beam from a distant point at [fieldDeg] that reaches the sensor,
     * measured square to the beam in front of the lens: a [grid]×[grid] lattice of parallel rays over the
     * entrance pupil, each one kept only if no rim, the stop, an element's edge (where its faces cross) or a leaking
     * prism face stopped it. For a bare
     * stop facing the light it is the stop's area times the cosine of the field angle.
     */
    fun pupilArea(fieldDeg: Double, grid: Int = 64): Double {
        val a = fieldDeg * PI / 180
        val dir = doubleArrayOf(0.0, sin(a), cos(a))
        val z0 = vertices.min() - 1.0
        // The stop's rim, aimed through any glass in front of it, bounds the beam in the launch plane.
        val centre = trace(fieldDeg, 0.0, 0.0, clip = false).points[0]
        var hx = 0.0
        var hy = 0.0
        for (k in 0 until 16) {
            val t = 2 * PI * k / 16
            val p = trace(fieldDeg, cos(t), sin(t), clip = false).points[0]
            hx = max(hx, abs(p[0] - centre[0]))
            hy = max(hy, abs(p[1] - centre[1]))
        }
        hx *= 1.25
        hy *= 1.25
        var passed = 0
        for (j in 0 until grid) for (i in 0 until grid) {
            val lx = centre[0] - hx + 2 * hx * (i + 0.5) / grid
            val ly = centre[1] - hy + 2 * hy * (j + 0.5) / grid
            if (launch(z0, lx, ly, dir, 0.0, clip = true, edges = true).ok) passed++
        }
        // Each lattice cell is (2hx/grid)·(2hy/grid) in the launch plane, cos(a) of that square to the beam.
        return passed * (2 * hx / grid) * (2 * hy / grid) * cos(a)
    }

    /**
     * The image's brightness at [fieldDeg] against its centre, for a uniformly bright distant scene: the
     * beam that gets through ([pupilArea], so vignetting and the tilted pupil both count) divided by the
     * sensor area that a small patch of sky at that angle lands on. That area comes from the chief ray's
     * image height h(θ): a solid angle sin θ dθ dφ lands on h·dh/dθ·dφ / … so the ratio is
     * `A(θ)/A(0) · f² sin θ / (h · dh/dθ)`, with f = dh/dθ at the centre. An unvignetted thin lens at its
     * stop gives cos⁴θ.
     */
    fun relativeIllumination(fieldDeg: Double, grid: Int = 64): Double {
        if (abs(fieldDeg) < 1e-9) return 1.0
        val d = 0.05
        fun h(f: Double) = trace(f, 0.0, 0.0, clip = false).image?.get(1) ?: Double.NaN
        val f0 = (h(d) - h(-d)) / (2 * d * PI / 180)
        val hh = h(fieldDeg)
        val dh = (h(fieldDeg + d) - h(fieldDeg - d)) / (2 * d * PI / 180)
        val area = pupilArea(fieldDeg, grid) / pupilArea(0.0, grid)
        return area * f0 * f0 * sin(abs(fieldDeg) * PI / 180) / abs(hh * dh)
    }

    /**
     * Where a ray's points land in the side view once every fold mirror has turned the light: one `[z, y]`
     * pair per point of [ray], in millimetres of the drawing (the unfolded frame before the first fold).
     */
    fun foldedPath(ray: TracedRay): List<DoubleArray> = ray.points.mapIndexed { k, p ->
        // points[0] is the launch point; points[k] is where the ray met surface k − 1.
        foldFrame(k - 1).apply(p[2], p[1])
    }

    /** The drawing transform in force after surface [i]: every fold at or before it applied. */
    private fun foldFrame(i: Int): Frame2 = frames[foldsUpTo[i.coerceIn(-1, surfaces.size - 1) + 1]]

    /** foldsUpTo[i + 1] counts the folds among surfaces 0..i. */
    private val foldsUpTo: IntArray = IntArray(surfaces.size + 1).also { c ->
        for (i in surfaces.indices) c[i + 1] = c[i] + if (surfaces[i].fold != null) 1 else 0
    }

    private val frames: List<Frame2> = buildList {
        var t = Frame2.IDENTITY
        add(t)
        for ((i, s) in surfaces.withIndex()) {
            val f = s.fold ?: continue
            t = t.then(Frame2.reflection(vertices[i], 2 * f.tilt))
            add(t)
        }
    }

    /**
     * A side view for a `showPlane` figure: each glass element as a filled outline (its two surfaces'
     * profiles from [LensSurface.sag], out to each surface's [LensSurface.semiDiameter], or to the clear
     * apertures for [maxFieldDeg] when it has none), every fold mirror as a line, the stop, the sensor,
     * and a fan of [rays] meridional rays from each angle in [fields], each fan in its colour from
     * [colors]. A ray a rim stops is drawn faint up to where it hit, with a short red bar there. A point
     * (z, y) in millimetres is drawn at (`left + z·scale`, `axis − y·scale`), after the folds.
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
        val needed = clearSemiApertures(maxFieldDeg).map { it * 1.05 }
        val clear = surfaces.mapIndexed { i, s ->
            when {
                s.fold != null && s.semiDiameter.isFinite() -> s.semiDiameter * abs(sin(s.fold.tilt))
                s.fold != null -> needed[i] * abs(sin(s.fold.tilt))
                s.semiDiameter.isFinite() -> s.semiDiameter
                else -> needed[i]
            }
        }
        val out = mutableListOf<FLine>()
        fun FLine.to(frame: Frame2, z: Double, y: Double, first: Boolean) {
            val q = frame.apply(z, y)
            if (first) moveTo(px(q[0]), py(q[1])) else lineTo(px(q[0]), py(q[1]))
        }
        // A surface's profile z at height y: the sag, or a fold mirror's tilted line.
        fun profile(i: Int, y: Double): Double {
            val s = surfaces[i]
            val f = s.fold
            return if (f != null) vertices[i] + y / kotlin.math.tan(f.tilt) else vertices[i] + s.sag(minOf(abs(y), clear[i]))
        }
        for (i in surfaces.indices) {
            if (surfaces[i].index == 1.0 || surfaces[i].stop || i + 1 >= surfaces.size) continue
            val h = if (surfaces[i].fold != null || surfaces[i + 1].fold != null) minOf(clear[i], clear[i + 1]) else max(clear[i], clear[i + 1])
            val frame = foldFrame(i)
            out += FLine().also { f ->
                for (k in 0..40) {
                    val y = -h + 2 * h * k / 40
                    f.to(frame, profile(i, y), y, k == 0)
                }
                for (k in 40 downTo 0) {
                    val y = -h + 2 * h * k / 40
                    f.to(frame, profile(i + 1, y), y, false)
                }
                f.close()
                f.filled = true
                f.color = Vec4(0.4f, 0.9f, 1.0f, if (surfaces[i].index > 1.6) 0.4f else 0.2f)
            }
        }
        for ((i, s) in surfaces.withIndex()) {
            val fold = s.fold ?: continue
            // The mirror itself, in the frame before it turns the light (points on it are fixed by the turn).
            val h = clear[i]
            out += FLine().also { f ->
                f.to(foldFrame(i - 1), profile(i, -h), -h, true)
                f.to(foldFrame(i - 1), profile(i, h), h, false)
                f.color = if (fold.totalInternal) Vec4(0.7f, 0.95f, 1f, 0.9f) else Vec4(1f, 1f, 1f, 0.9f)
                f.thickness = 2.0
            }
        }
        val stopZ = vertices[stopIndex]
        for (sgn in listOf(-1.0, 1.0)) out += FLine().also { f ->
            val frame = foldFrame(stopIndex)
            f.to(frame, stopZ, sgn * stopSemiDiameter, true)
            f.to(frame, stopZ, sgn * (stopSemiDiameter + 0.4 * clear.max()), false)
            f.color = Vec4(1f, 1f, 1f, 0.8f)
            f.thickness = 2.5
        }
        // Rims: a short dark bar at the edge of each surface that has a finite semi-diameter.
        for ((i, s) in surfaces.withIndex()) {
            if (s.stop || s.fold != null || !s.semiDiameter.isFinite()) continue
            for (sgn in listOf(-1.0, 1.0)) out += FLine().also { f ->
                val y = sgn * s.semiDiameter
                f.to(foldFrame(i), profile(i, y), y, true)
                f.to(foldFrame(i), profile(i, y), y + sgn * 0.15 * clear.max(), false)
                f.color = Vec4(1f, 1f, 1f, 0.5f)
                f.thickness = 2.0
            }
        }
        val images = fields.mapNotNull { trace(it, 0.0, 0.0, clip = false).image?.let { p -> abs(p[1]) } }
        val sensorHalf = max(needed.last(), (images.maxOrNull() ?: 0.0) * 1.1)
        out += FLine().also { f ->
            val frame = foldFrame(surfaces.size - 1)
            f.to(frame, sensorZ, -sensorHalf, true)
            f.to(frame, sensorZ, sensorHalf, false)
            f.color = Vec4(1f, 1f, 1f, 0.6f)
            f.thickness = 2.0
        }
        for ((n, field) in fields.withIndex()) for (k in 0 until rays) {
            val r = trace(field, 0.0, -1 + 2.0 * k / (rays - 1) * 0.98 + 0.01)
            if (!r.ok && !r.clipped) continue
            val path = foldedPath(r)
            out += FLine().also { f ->
                // From where the ray enters the drawing, a little in front of the first glass.
                val p0 = r.points[0]
                val p1 = r.points[1]
                val z0 = vertices.min() - 0.15 * (sensorZ - vertices.min())
                val t = (z0 - p0[2]) / (p1[2] - p0[2])
                f.moveTo(px(z0), py(p0[1] + t * (p1[1] - p0[1])))
                // The stop is not drawn as a corner: in the patent lens it lies behind the first vertex.
                for ((i, q) in path.drop(1).withIndex()) if (i >= surfaces.size || !surfaces[i].stop || i == r.clippedAt) f.lineTo(px(q[0]), py(q[1]))
                val c = colors[n % colors.size]
                f.color = if (r.clipped) Vec4(c.x, c.y, c.z, c.w * 0.35f) else c
                f.thickness = 1.0
            }
            if (r.clipped) out += FLine().also { f ->
                val q = path.last()
                f.moveTo(px(q[0]) - 4, py(q[1]))
                f.lineTo(px(q[0]) + 4, py(q[1]))
                f.color = Vec4(1f, 0.3f, 0.3f, 1f)
                f.thickness = 2.5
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
            s.copy(radius = s.radius * k, thickness = s.thickness * k, semiDiameter = s.semiDiameter * k, asphere = s.asphere.map { a -> (a * m).also { m /= k * k } })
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
        /** Where a ray from [p] along [d] meets the tilted plane of fold [f], centred on the axis at [zv]. */
        private fun foldHit(f: Fold, zv: Double, p: DoubleArray, d: DoubleArray): DoubleArray? {
            // The mirror's normal in the unfolded frame: square to the line z = zv + y·cot(tilt) in y–z.
            val ny = cos(f.tilt)
            val nz = -sin(f.tilt)
            val den = ny * d[1] + nz * d[2]
            if (abs(den) < 1e-12) return null
            val t = (ny * (0 - p[1]) + nz * (zv - p[2])) / den
            return doubleArrayOf(p[0] + t * d[0], p[1] + t * d[1], p[2] + t * d[2])
        }

        /** How far the point [p] on fold [f]'s mirror is from the mirror's centre, measured in its plane. */
        private fun mirrorRadius(f: Fold, zv: Double, p: DoubleArray): Double {
            val s = p[1] * sin(f.tilt) + (p[2] - zv) * cos(f.tilt)
            return sqrt(p[0] * p[0] + s * s)
        }

        /**
         * A periscope: [lens] behind a right-angle prism of side [prismSide] mm and index [prismIndex] that
         * turns the light by [deviationDeg] (90° turns light coming down through a phone's back into a lens
         * lying along the phone). The prism's long face reflects by total internal reflection unless
         * [mirrored]; its two short faces are square apertures modelled as discs of radius side / 2. [gap]
         * is the air between the prism and the lens. A plane block in the parallel light from a distant
         * object changes neither the focal length nor the sharpness: only what gets through.
         */
        fun periscope(
            lens: LensPrescription,
            prismSide: Double,
            prismIndex: Double = 1.517,
            gap: Double = 0.5,
            deviationDeg: Double = 90.0,
            mirrored: Boolean = false,
        ): LensPrescription {
            val half = prismSide / 2
            val stopped = if (lens.surfaces.any { it.stop }) lens.surfaces else
                listOf(LensSurface(Double.POSITIVE_INFINITY, 0.0, 1.0, stop = true)) + lens.surfaces
            val prism = listOf(
                LensSurface(Double.POSITIVE_INFINITY, half, prismIndex, semiDiameter = half),
                LensSurface(Double.POSITIVE_INFINITY, half, prismIndex, fold = Fold(deviationDeg, totalInternal = !mirrored)),
                LensSurface(Double.POSITIVE_INFINITY, gap, 1.0, semiDiameter = half),
            )
            return LensPrescription("${lens.name}, folded", prism + stopped, lens.stopSemiDiameter)
        }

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

/** A rotation-or-reflection plus a shift of the side view's (z, y) plane, for drawing folded light. */
private class Frame2(val a: Double, val b: Double, val c: Double, val d: Double, val tz: Double, val ty: Double) {
    fun apply(z: Double, y: Double): DoubleArray = doubleArrayOf(a * z + b * y + tz, c * z + d * y + ty)

    /** This frame applied after [m]: q ↦ this(m(q)). */
    fun then(m: Frame2): Frame2 = Frame2(
        a * m.a + b * m.c, a * m.b + b * m.d,
        c * m.a + d * m.c, c * m.b + d * m.d,
        a * m.tz + b * m.ty + tz, c * m.tz + d * m.ty + ty,
    )

    companion object {
        val IDENTITY = Frame2(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)

        /** The mirror image across the line through (z, y) = ([z0], 0) at angle [twice] / 2 from the z axis. */
        fun reflection(z0: Double, twice: Double): Frame2 {
            val cs = cos(twice)
            val sn = sin(twice)
            // q ↦ P + R(q − P) with P = (z0, 0) and R = [[cs, sn], [sn, −cs]].
            return Frame2(cs, sn, sn, -cs, z0 - cs * z0, -sn * z0)
        }
    }
}
