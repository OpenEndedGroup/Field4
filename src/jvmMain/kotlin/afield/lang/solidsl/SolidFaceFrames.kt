@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.lang.solidsl

import afield.geometry.path.FLine
import afield.math.autodiff.AD
import afield.math.autodiff.ADTape
import afield.math.autodiff.abs
import afield.math.autodiff.cos
import afield.math.autodiff.sin
import afield.math.autodiff.sq
import afield.math.autodiff.sqrt
import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/**
 * Where a named face is: the plane, cylinder, cone or sphere it lies on, worked out from the expression.
 *
 * ```kotlin
 * val faces = plate.faces()
 * val top = faces.frameOf(faces["top"]).orThrow()
 * top.point(0.5, 0.0)        // half a unit along the face from its centre
 * ```
 *
 * It is computed in [AD] arithmetic over [SolidNumerics], as [toADField] is, so a face's position has a derivative with
 * respect to any number in the tree. `SolidMates.kt` solves with those.
 */

/** What a face lies on. */
enum class SolidFaceShape { PLANE, CYLINDER, CONE, SPHERE, TORUS }

/**
 * Where a face is.
 *
 * @property origin the middle of a flat face before anything is cut from it, a point on the axis of a round one, or a
 *   sphere's centre.
 * @property normal a plane's direction, pointing out of the material; for a round face the axis.
 * @property u the direction that is right on a drawing put on the face.
 * @property v the direction that is up on it.
 * @property radius a cylinder's or sphere's radius, otherwise 0.
 * @property isCut whether the material is outside the round face, as in a hole.
 */
data class SolidFaceFrame(
    val face: SolidFace,
    val shape: SolidFaceShape,
    val origin: Vec3,
    val normal: Vec3,
    val u: Vec3,
    val v: Vec3,
    val radius: Double,
    val isCut: Boolean,
) {
    /**
     * The point [a] along the face and [b] up it from the middle, [lift] off the surface. On a cylinder [a] is
     * measured round the surface, so a drawing wraps on without stretching.
     */
    fun point(a: Double, b: Double, lift: Double = 0.0): Vec3 = when (shape) {
        SolidFaceShape.PLANE -> mix(a, b, lift)
        SolidFaceShape.CYLINDER -> {
            val turn = a / radius
            val r = radius + (if (isCut) -lift else lift)
            val out = middle()
            val c = r * cos(turn); val s = r * sin(turn)
            Vec3(
                (origin.x + c * out.x + s * u.x + b * v.x).toFloat(),
                (origin.y + c * out.y + s * u.y + b * v.y).toFloat(),
                (origin.z + c * out.z + s * u.z + b * v.z).toFloat(),
            )
        }
        else -> noDrawing()
    }

    /** Where along the face and up it the point [p] is, the inverse of [point]: a click's position, say. */
    fun locate(p: Vec3): Vec2 {
        val dx = p.x - origin.x; val dy = p.y - origin.y; val dz = p.z - origin.z
        val along = dx * u.x + dy * u.y + dz * u.z; val up = dx * v.x + dy * v.y + dz * v.z
        return when (shape) {
            SolidFaceShape.PLANE -> Vec2(along, up)
            SolidFaceShape.CYLINDER -> middle().let { m -> Vec2((radius * atan2(along, dx * m.x + dy * m.y + dz * m.z)).toFloat(), up) }
            else -> noDrawing()
        }
    }

    /**
     * From a cylinder's axis to where along it is 0. On the wall of a hole that is the far side from the one it would be
     * on outside, so that both are seen from one place, right way round.
     */
    private fun middle(): Vec3 {
        val s = if (isCut) -1 else 1
        return Vec3(s * (u.y * v.z - u.z * v.y), s * (u.z * v.x - u.x * v.z), s * (u.x * v.y - u.y * v.x))
    }

    private fun noDrawing(): Nothing = error("a drawing needs a flat face or a cylinder, and $face is a ${shape.name.lowercase()}")

    private fun mix(a: Double, b: Double, c: Double) = Vec3(
        (origin.x + a * u.x + b * v.x + c * normal.x).toFloat(),
        (origin.y + a * u.y + b * v.y + c * normal.y).toFloat(),
        (origin.z + a * u.z + b * v.z + c * normal.z).toFloat(),
    )

    /**
     * A flat drawing put on this face, its x and y going along and up from the middle, [lift] off the surface. On a
     * cylinder a curve becomes [samples] short lines, and a straight line as many as it needs to bend round.
     */
    fun draw(line: FLine, lift: Double = 0.0, samples: Int = 24): FLine {
        fun place(p: Vec3) = point(p.x.toDouble(), p.y.toDouble(), lift + p.z)
        if (shape == SolidFaceShape.PLANE) return line.transform(::place)
        val out = FLine()
        var from = Vec3()
        line.nodes.forEachIndexed { i, node ->
            val to = line.endPointOf(i)
            val c1 = (node as? FLine.CubicTo)?.c1; val c2 = (node as? FLine.CubicTo)?.c2
            val pieces = if (c1 != null) samples else ceil(abs(to.x - from.x) / radius * STEPS_PER_RADIAN).toInt().coerceAtLeast(1)
            if (node is FLine.MoveTo) out.moveTo(place(to)) else for (k in 1..pieces) {
                val t = k.toFloat() / pieces; val s = 1 - t
                fun at(a: Float, b: Float, f: (Vec3) -> Float) =
                    if (c1 == null || c2 == null) s * a + t * b
                    else s * s * s * a + 3 * s * s * t * f(c1) + 3 * s * t * t * f(c2) + t * t * t * b
                out.lineTo(place(Vec3(at(from.x, to.x) { it.x }, at(from.y, to.y) { it.y }, at(from.z, to.z) { it.z })))
            }
            from = Vec3(to)
        }
        out.properties.putAll(line.properties)
        return out
    }
}

/** A straight line round a cylinder is cut this finely. */
private const val STEPS_PER_RADIAN = 16

/** A face's place with derivatives; [SolidFaceFrame] without its drawing directions. */
internal class ADFrame(val shape: SolidFaceShape, val origin: AD3, val normal: AD3, val v: AD3, val radius: AD, val isCut: Boolean) {
    fun moved(origin: AD3 = this.origin, normal: AD3 = this.normal, v: AD3 = this.v, radius: AD = this.radius, isCut: Boolean = this.isCut) =
        ADFrame(shape, origin, normal, v, radius, isCut)

    /** The same face pushed [d] out of the material. */
    fun pushed(d: AD) = if (shape == SolidFaceShape.PLANE) moved(origin = origin + normal * d) else moved(radius = if (isCut) radius - d else radius + d)

    /** The same surface with the material on its other side. */
    fun flipped() = if (shape == SolidFaceShape.PLANE) moved(normal = -normal, isCut = !isCut) else moved(isCut = !isCut)
}

internal class AD3(val x: AD, val y: AD, val z: AD) {
    operator fun plus(o: AD3) = AD3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: AD3) = AD3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: AD) = AD3(x * k, y * k, z * k)
    operator fun unaryMinus() = AD3(-x, -y, -z)
    infix fun dot(o: AD3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: AD3) = AD3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun unit() = (this dot this).let { val l = sqrt(it); AD3(x / l, y / l, z / l) }
    fun list() = listOf(x, y, z)
    fun value() = Vec3(x.value.toFloat(), y.value.toFloat(), z.value.toFloat())
}

/** Thrown inside the walk and turned into a refusal by [faceFrame]. */
private class NoFrame(message: String) : Exception(message)

/** Where [face] is, or why it has no single plane, cylinder or sphere. For a repeat or a fold, say which copy. */
fun SolidFaces.frameOf(face: SolidFace, copies: List<SolidCopy> = emptyList()): SolidLowering<SolidFaceFrame> {
    val numerics = SolidNumerics(ADTape())
    return when (val f = faceFrame(solid, idOf(face), numerics, copies, face)) {
        is SolidLowering.Refused -> f
        is SolidLowering.Lowered -> {
            val n = f.value.normal.value(); val v = f.value.v.value()
            val along = if (f.value.shape == SolidFaceShape.PLANE) n else {
                // a round face is drawn on from the side its reference direction points to
                f.value.v.value()
            }
            val up = if (f.value.shape == SolidFaceShape.PLANE) v else n
            val u = Vec3(up.y * along.z - up.z * along.y, up.z * along.x - up.x * along.z, up.x * along.y - up.y * along.x)
            SolidLowering.Lowered(SolidFaceFrame(face, f.value.shape, f.value.origin.value(), n, u, up, f.value.radius.value, f.value.isCut))
        }
    }
}

/** [frameOf] for a named point: the face, and the copy of it, that the point is on. */
fun SolidFaces.frameOf(name: SolidSurfaceName): SolidLowering<SolidFaceFrame> = frameOf(name.face, name.copies)

internal fun faceFrame(e: SolidExpr, id: Int, numerics: SolidNumerics, copies: List<SolidCopy>, face: SolidFace): SolidLowering<ADFrame> = try {
    require(id >= 0) { "$face is not a face of this solid" }
    SolidLowering.Lowered(FrameWalk(numerics, copies).solid(e, id, ""))
} catch (refused: NoFrame) {
    SolidLowering.Refused("$face has no simple place: ${refused.message}", e.toString(), closable = false)
}

private class FrameWalk(val numerics: SolidNumerics, val copies: List<SolidCopy>) {

    private fun lit(v: Double) = numerics.literal(v)
    private fun vec(x: Double, y: Double, z: Double) = AD3(lit(x), lit(y), lit(z))
    private val zero = lit(0.0)

    private fun plane(origin: AD3, normal: AD3, v: AD3) = ADFrame(SolidFaceShape.PLANE, origin, normal, v, zero, false)
    private fun round(shape: SolidFaceShape, origin: AD3, axis: AD3, radius: AD, isCut: Boolean = false) =
        ADFrame(shape, origin, axis, vec(1.0, 0.0, 0.0), radius, isCut)

    /** The cell of the copy asked for, or the original's. */
    private fun cell(node: String, size: Int) = copies.firstOrNull { it.node == node }?.index ?: List(size) { 0 }

    fun solid(e: SolidExpr, id: Int, prefix: String): ADFrame {
        val self = prefix + e.nodeName()
        fun num(field: String, v: Double) = numerics.at("$self.$field", v)
        val below = childPrefixes(e, self)
        fun child() = solid(e.children().single(), id, below.single())
        return when (e) {
            is SolidExpr.Sphere -> round(SolidFaceShape.SPHERE, vec(0.0, 0.0, 0.0), vec(0.0, 0.0, 1.0), num("radius", e.radius))

            is SolidExpr.Cuboid -> {
                val s = if (id % 2 == 0) 1.0 else -1.0
                val half = when (id / 2) { 0 -> num("x", e.x); 1 -> num("y", e.y); else -> num("z", e.z) } * (s / 2)
                val origin = when (id / 2) { 0 -> AD3(half, zero, zero); 1 -> AD3(zero, half, zero); else -> AD3(zero, zero, half) }
                val normal = when (id / 2) { 0 -> vec(s, 0.0, 0.0); 1 -> vec(0.0, s, 0.0); else -> vec(0.0, 0.0, s) }
                plane(origin, normal, if (id < 4) vec(0.0, 0.0, 1.0) else vec(0.0, 1.0, 0.0))
            }

            is SolidExpr.Cylinder -> {
                val h = abs(num("height", e.height)) * 0.5
                when (id) {
                    0 -> {
                        val low = num("radiusLow", e.radiusLow); val high = num("radiusHigh", e.radiusHigh)
                        val shape = if (e.radiusLow == e.radiusHigh) SolidFaceShape.CYLINDER else SolidFaceShape.CONE
                        round(shape, vec(0.0, 0.0, 0.0), vec(0.0, 0.0, 1.0), (low + high) * 0.5)
                    }
                    1 -> plane(AD3(zero, zero, h), vec(0.0, 0.0, 1.0), vec(0.0, 1.0, 0.0))
                    else -> plane(AD3(zero, zero, -h), vec(0.0, 0.0, -1.0), vec(0.0, 1.0, 0.0))
                }
            }

            is SolidExpr.Extrude -> {
                val h = num("height", e.height)
                val middle = e.profile.bounds()!!.let { P2((it.minX + it.maxX) / 2, (it.minY + it.maxY) / 2) }
                when (id) {
                    0 -> if (e.twistDegrees != 0.0 || e.scaleTop != 1.0) plane(AD3(zero, zero, h), vec(0.0, 0.0, 1.0), vec(0.0, 1.0, 0.0))
                    else plane(AD3(lit(middle.x), lit(middle.y), h), vec(0.0, 0.0, 1.0), vec(0.0, 1.0, 0.0))
                    1 -> plane(vec(middle.x, middle.y, 0.0), vec(0.0, 0.0, -1.0), vec(0.0, 1.0, 0.0))
                    else -> {
                        if (e.twistDegrees != 0.0) throw NoFrame("a twisted side is not flat")
                        if (e.scaleTop != 1.0) throw NoFrame("a tapered side is not handled")
                        val f = profile(e.profile, id - 2, "$self/profile/")
                        val at = AD3(f.x, f.y, h * 0.5)
                        val r = f.radius
                        if (r == null) plane(at, AD3(f.nx, f.ny, zero), vec(0.0, 0.0, 1.0))
                        else round(SolidFaceShape.CYLINDER, at, vec(0.0, 0.0, 1.0), r, f.isCut)
                    }
                }
            }

            is SolidExpr.Revolve -> when (id) {
                0 -> plane(vec(0.0, 0.0, 0.0), vec(0.0, -1.0, 0.0), vec(0.0, 0.0, 1.0))
                1 -> {
                    val a = num("degrees", e.degrees) * (Math.PI / 180)
                    plane(vec(0.0, 0.0, 0.0), AD3(-sin(a), cos(a), zero), vec(0.0, 0.0, 1.0))
                }
                else -> {
                    val f = profile(e.profile, id - 2, "$self/profile/")
                    val axis = vec(0.0, 0.0, 1.0)
                    val at = AD3(zero, zero, f.y)
                    val r = f.radius
                    when {
                        r != null -> round(if (f.x.value == 0.0) SolidFaceShape.SPHERE else SolidFaceShape.TORUS, at, axis, r, f.isCut)
                        kotlin.math.abs(f.nx.value) < 1e-9 -> plane(at, AD3(zero, zero, f.ny), vec(0.0, 1.0, 0.0))
                        kotlin.math.abs(f.ny.value) < 1e-9 -> round(SolidFaceShape.CYLINDER, at, axis, f.x, f.nx.value < 0)
                        else -> round(SolidFaceShape.CONE, at, axis, f.x, f.nx.value < 0)
                    }
                }
            }

            is SolidExpr.Gyroid -> throw NoFrame("a gyroid is curved everywhere")
            SolidExpr.Empty -> error("an empty solid has no faces")

            is SolidExpr.Translate -> child().let { f -> f.moved(origin = f.origin + AD3(num("x", e.x), num("y", e.y), num("z", e.z))) }

            is SolidExpr.Rotate -> {
                val f = child()
                val m = adEulerMatrixTranspose(num("x", e.x), num("y", e.y), num("z", e.z))
                fun turn(p: AD3) = AD3(
                    m[0] * p.x + m[3] * p.y + m[6] * p.z,
                    m[1] * p.x + m[4] * p.y + m[7] * p.z,
                    m[2] * p.x + m[5] * p.y + m[8] * p.z,
                )
                f.moved(turn(f.origin), turn(f.normal), turn(f.v))
            }

            is SolidExpr.Scale -> {
                val f = child()
                val s = AD3(num("x", e.x), num("y", e.y), num("z", e.z))
                val even = kotlin.math.abs(e.x) == kotlin.math.abs(e.y) && kotlin.math.abs(e.y) == kotlin.math.abs(e.z)
                if (!even && f.shape != SolidFaceShape.PLANE) throw NoFrame("an uneven scale squashes a round face")
                val origin = AD3(f.origin.x * s.x, f.origin.y * s.y, f.origin.z * s.z)
                val v = AD3(f.v.x * s.x, f.v.y * s.y, f.v.z * s.z).unit()
                if (f.shape == SolidFaceShape.PLANE) f.moved(origin, AD3(f.normal.x / s.x, f.normal.y / s.y, f.normal.z / s.z).unit(), v)
                else f.moved(origin, AD3(f.normal.x * s.x, f.normal.y * s.y, f.normal.z * s.z).unit(), v, f.radius * abs(s.x))
            }

            is SolidExpr.Mirror -> reflected(child(), AD3(num("x", e.x), num("y", e.y), num("z", e.z)), zero)

            is SolidExpr.Fold -> child().let { f ->
                if (cell(self, 1)[0] == 0) f else reflected(f, AD3(num("x", e.x), num("y", e.y), num("z", e.z)), num("offset", e.offset))
            }

            is SolidExpr.Repeat -> {
                val f = child(); val (i, j, k) = cell(self, 3)
                f.moved(origin = f.origin + AD3(num("x", e.x) * i.toDouble(), num("y", e.y) * j.toDouble(), num("z", e.z) * k.toDouble()))
            }

            is SolidExpr.Round -> child().pushed(num("radius", e.radius))

            is SolidExpr.Shell -> {
                val count = facesIn(e.child)
                val f = solid(e.child, id % count, below.single())
                (if (id < count) f else f.flipped()).pushed(num("thickness", e.thickness))
            }

            is SolidExpr.Union, is SolidExpr.Intersect, is SolidExpr.SmoothUnion -> childOf(e.children().map { facesIn(it) }, id).let { (i, n) ->
                solid(e.children()[i], n, below[i])
            }

            is SolidExpr.Difference, is SolidExpr.SmoothDifference -> childOf(e.children().map { facesIn(it) }, id).let { (i, n) ->
                solid(e.children()[i], n, below[i]).let { if (i == 0) it else it.flipped() }
            }
        }
    }

    private fun reflected(f: ADFrame, normal: AD3, offset: AD): ADFrame {
        val n = normal.unit()
        fun flip(p: AD3, o: AD) = p - n * (((p dot n) - o) * 2.0)
        return f.moved(flip(f.origin, offset), flip(f.normal, zero), flip(f.v, zero))
    }

    /** A profile's edge: a line through ([x], [y]) facing ([nx], [ny]), or with a [radius] a circle about ([x], [y]). */
    private inner class Edge(val x: AD, val y: AD, val nx: AD, val ny: AD, val radius: AD?, val isCut: Boolean = false) {
        fun with(x: AD = this.x, y: AD = this.y, nx: AD = this.nx, ny: AD = this.ny, radius: AD? = this.radius, isCut: Boolean = this.isCut) =
            Edge(x, y, nx, ny, radius, isCut)
    }

    private fun profile(p: Profile, id: Int, prefix: String): Edge {
        val self = prefix + p.nodeName()
        fun num(field: String, v: Double) = numerics.at("$self.$field", v)
        val below = childPrefixes(p, self)
        fun child() = profile(p.childProfiles().single(), id, below.single())
        return when (p) {
            is Profile.Circle -> Edge(zero, zero, zero, zero, num("radius", p.radius))
            is Profile.Rect -> {
                val s = if (id % 2 == 0) 1.0 else -1.0
                if (id < 2) Edge(num("x", p.x) * (s / 2), zero, lit(s), zero, null) else Edge(zero, num("y", p.y) * (s / 2), zero, lit(s), null)
            }
            is Profile.Polygon -> {
                val j = (id + 1) % p.points.size
                fun x(i: Int) = numerics.at("$self.points[$i].x", p.points[i].x)
                fun y(i: Int) = numerics.at("$self.points[$i].y", p.points[i].y)
                val s = if (signedArea(p.points) < 0) -1.0 else 1.0
                val ex = x(j) - x(id); val ey = y(j) - y(id)
                val l = sqrt(ex.sq() + ey.sq())
                Edge((x(id) + x(j)) * 0.5, (y(id) + y(j)) * 0.5, ey / l * s, ex / l * -s, null)
            }
            Profile.Empty -> error("an empty profile has no faces")
            is Profile.Offset -> child().let { f ->
                val d = num("delta", p.delta); val r = f.radius
                if (r != null) f.with(radius = if (f.isCut) r - d else r + d) else f.with(x = f.x + f.nx * d, y = f.y + f.ny * d)
            }
            is Profile.Translate -> child().let { it.with(x = it.x + num("x", p.x), y = it.y + num("y", p.y)) }
            is Profile.Rotate -> {
                val f = child(); val a = num("degrees", p.degrees) * (Math.PI / 180)
                val c = cos(a); val s = sin(a)
                f.with(c * f.x - s * f.y, s * f.x + c * f.y, c * f.nx - s * f.ny, s * f.nx + c * f.ny)
            }
            is Profile.Scale -> {
                val f = child(); val sx = num("x", p.x); val sy = num("y", p.y); val r = f.radius
                if (r != null) {
                    if (kotlin.math.abs(p.x) != kotlin.math.abs(p.y)) throw NoFrame("an uneven scale squashes a round face")
                    f.with(x = f.x * sx, y = f.y * sy, radius = r * abs(sx))
                } else {
                    val nx = f.nx / sx; val ny = f.ny / sy; val l = sqrt(nx.sq() + ny.sq())
                    f.with(f.x * sx, f.y * sy, nx / l, ny / l)
                }
            }
            is Profile.Fold -> child().let { f ->
                if (cell(self, 1)[0] == 0) f else {
                    val a = num("degrees", p.degrees) * (Math.PI / 180)
                    val nx = -sin(a); val ny = cos(a)
                    val k = (f.x * nx + f.y * ny) * 2.0; val m = (f.nx * nx + f.ny * ny) * 2.0
                    f.with(f.x - k * nx, f.y - k * ny, f.nx - m * nx, f.ny - m * ny)
                }
            }
            is Profile.Repeat -> {
                val f = child(); val (i, j) = cell(self, 2)
                f.with(x = f.x + num("x", p.x) * i.toDouble(), y = f.y + num("y", p.y) * j.toDouble())
            }
            is Profile.Union, is Profile.Intersect -> childOf(p.childProfiles().map { facesIn(it) }, id).let { (i, n) -> profile(p.childProfiles()[i], n, below[i]) }
            is Profile.Difference -> childOf(p.children.map { facesIn(it) }, id).let { (i, n) ->
                val f = profile(p.children[i], n, below[i])
                if (i == 0) f else f.with(nx = -f.nx, ny = -f.ny, isCut = !f.isCut)
            }
        }
    }
}
