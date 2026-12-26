@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.closures

import afield.geometry.path.MapPoint
import afield.geometry.path.PlaneMap
import afield.geometry.path.pushNumerically
import afield.math.linalg.Complexd

/**
 * Maps of the plane written once, for lines in Kotlin and for pixels in a shader.
 *
 * ```kotlin
 * val ripple = gpuMap(inverse = { p -> vec(p.x, p.y - 8 * sin(p.x / 20)) }) { p -> vec(p.x, p.y + 8 * sin(p.x / 20)) }
 *
 * line.through(ripple)  // bends an FLine
 * photo.through(ripple) // carries an Img
 * mapHere("warp") { ripple } // and `#include "maps/warp"` carries a texture
 * ```
 *
 * [gpuMap] is [afield.geometry.path.planeMap] with a [GVec2] for its point, and [gpuComplexMap] is
 * [afield.geometry.path.complexMap] with a [GComplex]. What comes back is an ordinary [PlaneMap], so it works with
 * `through` and `then`, and [mapHere] can hand it to a shader.
 */

/** A [PlaneMap] made of closures a shader can run; see [gpuMap]. */
class GpuMap internal constructor(internal val forwards: ((GVec2) -> GVec2)?, internal val backwards: ((GVec2) -> GVec2)?) : PlaneMap {
    /**
     * Moves the point with the record of the closure, taken afresh so that a number it captured can change, and its derivative by the
     * chain rule through the same record.
     */
    override fun push(p: MapPoint) {
        val map = forwards ?: throw UnsupportedOperationException("this map only runs backwards")
        val record = traced(2, map)
        val shape = SlopedShape.of(record.shape)
        if (shape == null) {
            pushNumerically(p, 1e-5) { move(map, it) }
            return
        }
        val r = shape.at(record.values, p.x, p.y, p.dx, p.dy)
        p.x = r[0]
        p.y = r[1]
        p.dx = r[2]
        p.dy = r[3]
    }

    override fun pull(p: MapPoint): Boolean {
        move(backwards ?: return super.pull(p), p)
        return p.x.isFinite() && p.y.isFinite()
    }

    override fun reversed(): PlaneMap = GpuMap(backwards, forwards)

    private fun move(map: (GVec2) -> GVec2, p: MapPoint) {
        val r = evaluated(2, map, doubleArrayOf(p.x, p.y))
        p.x = r[0]
        p.y = r[1]
    }
}

/**
 * A map of the plane that lines, pictures and shaders can all use, written as a closure from a point to a point.
 *
 * ```kotlin
 * val lean = gpuMap(inverse = { p -> vec(p.x - 0.3 * p.y, p.y) }) { p -> vec(p.x + 0.3 * p.y, p.y) }
 * ```
 *
 * Inside, `p` is a [GVec2], and `sin`, `length`, `rotate`, `mix`, `select` and the rest work on it as they do in GLSL. A number
 * from Kotlin may change between frames without the shader being compiled again.
 *
 * @param inverse where the point now at `p` came from. Pictures and pixels need it and lines do not. Where nothing lands,
 *   give something that is not a number, as `sqrt` of a negative does.
 * @param map where `p` goes.
 */
fun gpuMap(inverse: ((GVec2) -> GVec2)? = null, map: (GVec2) -> GVec2): PlaneMap = GpuMap(map, inverse)

/**
 * [gpuMap] for a map written as a function of one complex number, `x + iy`.
 *
 * ```kotlin
 * val square = gpuComplexMap(inverse = { it.sqrt() }) { z -> z * z }
 * ```
 *
 * @param inverse where the point now at `z` came from. Pictures and pixels need it and lines do not.
 * @param map where `z` goes.
 */
fun gpuComplexMap(inverse: ((GComplex) -> GComplex)? = null, map: (GComplex) -> GComplex): PlaneMap {
    fun flat(f: (GComplex) -> GComplex): (GVec2) -> GVec2 = { p -> f(GComplex(p)).point }
    return GpuMap(flat(map), inverse?.let { flat(it) })
}

/**
 * A complex number inside a closure, with the operators and functions of [Complexd].
 *
 * @property point the same number as a point: its real part along x and its imaginary part along y.
 */
class GComplex(val point: GVec2) {
    /** The real part. */
    val re: GFloat get() = point.x

    /** The imaginary part. */
    val im: GFloat get() = point.y

    /** The distance from 0. */
    val abs: GFloat get() = length(point)

    /** The angle from the positive real axis, from -pi to pi. */
    val arg: GFloat get() = atan2(im, re)

    /** This number with its imaginary part negated. */
    val conj: GComplex get() = of(re, -im)

    private fun of(re: GFloat, im: GFloat) = GComplex(vec(re, im))
    private fun of(z: Complexd) = GComplex(point.constant(doubleArrayOf(z.re, z.im)))

    operator fun plus(o: GComplex): GComplex = GComplex(point + o.point)
    operator fun minus(o: GComplex): GComplex = GComplex(point - o.point)
    operator fun times(o: GComplex): GComplex = of(re * o.re - im * o.im, re * o.im + im * o.re)
    operator fun div(o: GComplex): GComplex {
        val n = dot(o.point, o.point)
        return of((re * o.re + im * o.im) / n, (im * o.re - re * o.im) / n)
    }

    operator fun plus(o: Complexd): GComplex = this + of(o)
    operator fun minus(o: Complexd): GComplex = this - of(o)
    operator fun times(o: Complexd): GComplex = this * of(o)
    operator fun div(o: Complexd): GComplex = this * of(Complexd(1.0, 0.0) / o)
    operator fun plus(o: GFloat): GComplex = of(re + o, im)
    operator fun minus(o: GFloat): GComplex = of(re - o, im)
    operator fun times(o: GFloat): GComplex = GComplex(point * o)
    operator fun div(o: GFloat): GComplex = GComplex(point / o)
    operator fun plus(o: Number): GComplex = of(re + o, im)
    operator fun minus(o: Number): GComplex = of(re - o, im)
    operator fun times(o: Number): GComplex = GComplex(point * o)
    operator fun div(o: Number): GComplex = GComplex(point / o)
    operator fun unaryMinus(): GComplex = GComplex(-point)

    fun exp(): GComplex = GComplex(vec(cos(im), sin(im)) * exp(re))

    /** The natural logarithm. Its imaginary part is [arg], so it jumps along the negative real axis. */
    fun ln(): GComplex = of(ln(abs), arg)
    fun pow(p: Number): GComplex = (ln() * p).exp()
    fun pow(w: Complexd): GComplex = (ln() * w).exp()
    fun pow(w: GComplex): GComplex = (ln() * w).exp()

    /** The square root with a positive real part. */
    fun sqrt(): GComplex = (arg / 2).let { half -> GComplex(vec(cos(half), sin(half)) * sqrt(abs)) }
    fun sin(): GComplex = waves().let { (up, down) -> of(sin(re) * (up + down) / 2, cos(re) * (up - down) / 2) }
    fun cos(): GComplex = waves().let { (up, down) -> of(cos(re) * (up + down) / 2, -(sin(re) * (up - down)) / 2) }
    private fun waves() = exp(im) to exp(-im)

    override fun toString(): String = "GComplex(${point.numbers[0]}, ${point.numbers[1]})"
}

operator fun Number.plus(z: GComplex): GComplex = z + this
operator fun Number.minus(z: GComplex): GComplex = -z + this
operator fun Number.times(z: GComplex): GComplex = z * this
operator fun Number.div(z: GComplex): GComplex = z.conj * this / dot(z.point, z.point)
operator fun Complexd.plus(z: GComplex): GComplex = z + this
operator fun Complexd.minus(z: GComplex): GComplex = -z + this
operator fun Complexd.times(z: GComplex): GComplex = z * this
operator fun Complexd.div(z: GComplex): GComplex = z.conj * this / dot(z.point, z.point)
