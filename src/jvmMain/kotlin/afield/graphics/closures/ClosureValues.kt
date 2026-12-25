@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.closures

import afield.lang.solidsl.GlslPoint
import afield.lang.solidsl.GlslWriter
import afield.lang.solidsl.SolidExpr
import afield.lang.solidsl.emitSolid
import afield.lang.solidsl.toField3
import afield.math.linalg.Vector2fc
import afield.math.linalg.Vector3fc
import afield.math.linalg.Vector4fc
import kotlin.math.pow

/**
 * The numbers and vectors a GPU closure is written with: [GFloat], [GVec2], [GVec3] and [GVec4], with
 * GLSL's operators and functions.
 *
 * ```kotlin
 * val circle: (GVec2) -> GFloat = { p -> length(p - vec(0.2, 0.1)) - 0.3 }
 * ```
 *
 * Kotlin cannot look inside a lambda, but it can call one. When this lambda is called with a [GVec2]
 * that stands for a point the GPU will supply, each operation on `p` writes one line of GLSL. An
 * ordinary Kotlin number that meets `p` along the way is one of the values the closure captured, and
 * goes into its record instead of into the text. See [recordOf].
 *
 * Every value also carries its number, worked out in Kotlin's doubles at the point the closure was
 * called with. That is how [evaluate] runs the same lambda on the CPU.
 */

/** One call of a closure: where its GLSL is being written. A null [writer] only computes numbers. */
class ClosureTrace internal constructor(internal val writer: GlslWriter?) {
    internal fun lit(v: Double) = writer?.lit(v) ?: ""
    internal fun lit(v: DoubleArray) =
        if (writer == null) "" else if (v.size == 1) lit(v[0]) else "vec${v.size}(${v.joinToString(", ") { lit(it) }})"

    internal fun float(code: String, v: Double) = GFloat(this, assign("float", code), doubleArrayOf(v))
    internal fun assign(type: String, code: String) = writer?.assign("v", code, type) ?: ""

    internal fun solid(e: SolidExpr, p: GVec3): GFloat {
        val at = p.numbers
        val value = e.toField3().at(at[0], at[1], at[2])
        if (writer == null) return GFloat(this, "", doubleArrayOf(value))
        val q = GlslPoint(writer.assign("x", "${p.code}.x"), writer.assign("y", "${p.code}.y"), writer.assign("z", "${p.code}.z"))
        return GFloat(this, emitSolid(e, q, writer), doubleArrayOf(value))
    }
}

/**
 * A number or vector inside a closure: [code] names it in the GLSL being written, and [numbers] is its
 * value at the point the closure was called with.
 */
abstract class GValue<T : GValue<T>> internal constructor(
    internal val trace: ClosureTrace,
    internal val code: String,
    internal val numbers: DoubleArray,
) {
    internal abstract val type: String
    internal abstract fun make(code: String, numbers: DoubleArray): T

    /** A new line of GLSL, `<type> v = [code];`. */
    internal fun next(code: String, numbers: DoubleArray): T = make(trace.assign(type, code), numbers)
    internal fun next(code: String, f: (Int) -> Double): T = next(code, DoubleArray(numbers.size) { f(it) })

    /** [v] as a value of this type, from this trace's record. */
    internal fun constant(v: DoubleArray): T = make(trace.lit(v), v)
    internal fun constant(v: Number): GFloat = GFloat(trace, trace.lit(v.toDouble()), doubleArrayOf(v.toDouble()))

    internal fun infix(op: String, o: GValue<*>, f: (Double, Double) -> Double): T =
        next("$code $op ${o.code}") { f(numbers[it], o.numbers[if (o.numbers.size == 1) 0 else it]) }

    internal fun call(name: String, f: (Double) -> Double): T = next("$name($code)") { f(numbers[it]) }

    operator fun plus(o: T): T = infix("+", o) { a, b -> a + b }
    operator fun minus(o: T): T = infix("-", o) { a, b -> a - b }
    operator fun times(o: T): T = infix("*", o) { a, b -> a * b }
    operator fun div(o: T): T = infix("/", o) { a, b -> a / b }
    operator fun plus(o: Number): T = infix("+", constant(o)) { a, b -> a + b }
    operator fun minus(o: Number): T = infix("-", constant(o)) { a, b -> a - b }
    operator fun times(o: Number): T = infix("*", constant(o)) { a, b -> a * b }
    operator fun div(o: Number): T = infix("/", constant(o)) { a, b -> a / b }
    operator fun unaryMinus(): T = next("-$code") { -numbers[it] }

    override fun toString(): String = numbers.joinToString(", ", "$type(", ")")
}

/** A number inside a closure. Compare it with [lt] and [gt], and choose with [select]. */
class GFloat internal constructor(trace: ClosureTrace, code: String, numbers: DoubleArray) : GValue<GFloat>(trace, code, numbers) {
    override val type get() = "float"
    override fun make(code: String, numbers: DoubleArray) = GFloat(trace, code, numbers)

    /** This number at the point the closure was called with. */
    val value: Double get() = numbers[0]

    operator fun times(o: GVec2): GVec2 = o * this
    operator fun times(o: GVec3): GVec3 = o * this
    operator fun times(o: GVec4): GVec4 = o * this

    /** Is this less than [o]? */
    infix fun lt(o: GFloat) = GBool(trace.assign("bool", "$code < ${o.code}"), value < o.value)
    infix fun lt(o: Number) = lt(constant(o))

    /** Is this greater than [o]? */
    infix fun gt(o: GFloat) = GBool(trace.assign("bool", "$code > ${o.code}"), value > o.value)
    infix fun gt(o: Number) = gt(constant(o))

    /** Not available: the answer differs from pixel to pixel, so a Kotlin `if` cannot have it. */
    @Deprecated("Kotlin's < and > would decide once for every pixel. Write select(a gt b, x, y).", level = DeprecationLevel.ERROR)
    operator fun compareTo(o: GFloat): Int = throw UnsupportedOperationException("compare with lt or gt, and choose with select")

    /** Not available, as above. */
    @Deprecated("Kotlin's < and > would decide once for every pixel. Write select(a gt b, x, y).", level = DeprecationLevel.ERROR)
    operator fun compareTo(o: Number): Int = throw UnsupportedOperationException("compare with lt or gt, and choose with select")
}

/** A yes or no that differs from pixel to pixel: what [GFloat.lt] and [GFloat.gt] return. */
class GBool internal constructor(internal val code: String, internal val value: Boolean)

/** A vector inside a closure. Beside a vector, a number scales or shifts every component. */
abstract class GVec<T : GVec<T>> internal constructor(trace: ClosureTrace, code: String, numbers: DoubleArray) :
    GValue<T>(trace, code, numbers) {
    override val type get() = "vec${numbers.size}"
    operator fun plus(o: GFloat): T = infix("+", o) { a, b -> a + b }
    operator fun minus(o: GFloat): T = infix("-", o) { a, b -> a - b }
    operator fun times(o: GFloat): T = infix("*", o) { a, b -> a * b }
    operator fun div(o: GFloat): T = infix("/", o) { a, b -> a / b }

    internal fun part(i: Int) = GFloat(trace, "$code.${"xyzw"[i]}", doubleArrayOf(numbers[i]))
    val x: GFloat get() = part(0)
    val y: GFloat get() = part(1)
}

/** A `vec2` inside a closure. */
class GVec2 internal constructor(trace: ClosureTrace, code: String, numbers: DoubleArray) : GVec<GVec2>(trace, code, numbers) {
    override fun make(code: String, numbers: DoubleArray) = GVec2(trace, code, numbers)
    internal fun of(v: Vector2fc) = constant(v.numbers())
    operator fun plus(o: Vector2fc) = this + of(o)
    operator fun minus(o: Vector2fc) = this - of(o)
    operator fun times(o: Vector2fc) = this * of(o)
    operator fun div(o: Vector2fc) = this / of(o)
}

/** A `vec3` inside a closure: a point in space, or a colour. */
class GVec3 internal constructor(trace: ClosureTrace, code: String, numbers: DoubleArray) : GVec<GVec3>(trace, code, numbers) {
    override fun make(code: String, numbers: DoubleArray) = GVec3(trace, code, numbers)
    internal fun of(v: Vector3fc) = constant(v.numbers())
    val z: GFloat get() = part(2)
    val xy: GVec2 get() = pair(0, 1)
    val xz: GVec2 get() = pair(0, 2)
    val yz: GVec2 get() = pair(1, 2)
    private fun pair(a: Int, b: Int) = GVec2(trace, "$code.${"xyz"[a]}${"xyz"[b]}", doubleArrayOf(numbers[a], numbers[b]))
    operator fun plus(o: Vector3fc) = this + of(o)
    operator fun minus(o: Vector3fc) = this - of(o)
    operator fun times(o: Vector3fc) = this * of(o)
    operator fun div(o: Vector3fc) = this / of(o)
}

/** A `vec4` inside a closure. */
class GVec4 internal constructor(trace: ClosureTrace, code: String, numbers: DoubleArray) : GVec<GVec4>(trace, code, numbers) {
    override fun make(code: String, numbers: DoubleArray) = GVec4(trace, code, numbers)
    internal fun of(v: Vector4fc) = constant(v.numbers())
    val z: GFloat get() = part(2)
    val w: GFloat get() = part(3)
    operator fun plus(o: Vector4fc) = this + of(o)
    operator fun minus(o: Vector4fc) = this - of(o)
    operator fun times(o: Vector4fc) = this * of(o)
}

private fun Vector2fc.numbers() = doubleArrayOf(x().toDouble(), y().toDouble())
private fun Vector3fc.numbers() = doubleArrayOf(x().toDouble(), y().toDouble(), z().toDouble())
private fun Vector4fc.numbers() = doubleArrayOf(x().toDouble(), y().toDouble(), z().toDouble(), w().toDouble())
private fun GValue<*>.pair(v: Vector2fc) = GVec2(trace, trace.lit(v.numbers()), v.numbers())
private fun GValue<*>.triple(v: Vector3fc) = GVec3(trace, trace.lit(v.numbers()), v.numbers())

operator fun Number.plus(o: GFloat): GFloat = o.constant(this) + o
operator fun Number.minus(o: GFloat): GFloat = o.constant(this) - o
operator fun Number.times(o: GFloat): GFloat = o.constant(this) * o
operator fun Number.div(o: GFloat): GFloat = o.constant(this) / o
operator fun <T : GVec<T>> Number.times(o: T): T = o * this
operator fun Vector2fc.plus(o: GVec2): GVec2 = o.of(this) + o
operator fun Vector2fc.minus(o: GVec2): GVec2 = o.of(this) - o
operator fun Vector2fc.times(o: GFloat): GVec2 = o.pair(this) * o
operator fun Vector3fc.plus(o: GVec3): GVec3 = o.of(this) + o
operator fun Vector3fc.minus(o: GVec3): GVec3 = o.of(this) - o
operator fun Vector3fc.times(o: GVec3): GVec3 = o.of(this) * o
operator fun Vector3fc.times(o: GFloat): GVec3 = o.triple(this) * o

// ---- building ----

/** A `vec2` from its parts, at least one of which came from the closure's point. */
fun vec(x: GFloat, y: GFloat): GVec2 =
    GVec2(x.trace, x.trace.assign("vec2", "vec2(${x.code}, ${y.code})"), doubleArrayOf(x.value, y.value))
fun vec(x: GFloat, y: Number): GVec2 = vec(x, x.constant(y))
fun vec(x: Number, y: GFloat): GVec2 = vec(y.constant(x), y)

/** A `vec3` from its parts, at least one of which came from the closure's point. */
fun vec(x: GFloat, y: GFloat, z: GFloat): GVec3 =
    GVec3(x.trace, x.trace.assign("vec3", "vec3(${x.code}, ${y.code}, ${z.code})"), doubleArrayOf(x.value, y.value, z.value))
fun vec(x: GFloat, y: GFloat, z: Number): GVec3 = vec(x, y, x.constant(z))
fun vec(x: GFloat, y: Number, z: GFloat): GVec3 = vec(x, x.constant(y), z)
fun vec(x: Number, y: GFloat, z: GFloat): GVec3 = vec(y.constant(x), y, z)
fun vec(x: GFloat, y: Number, z: Number): GVec3 = vec(x, x.constant(y), x.constant(z))
fun vec(x: Number, y: GFloat, z: Number): GVec3 = vec(y.constant(x), y, y.constant(z))
fun vec(x: Number, y: Number, z: GFloat): GVec3 = vec(z.constant(x), z.constant(y), z)
fun vec(xy: GVec2, z: GFloat): GVec3 = vec(xy.x, xy.y, z)
fun vec(xy: GVec2, z: Number): GVec3 = vec(xy.x, xy.y, xy.constant(z))

// ---- functions of one value ----

fun <T : GValue<T>> abs(a: T): T = a.call("abs") { kotlin.math.abs(it) }
fun <T : GValue<T>> sin(a: T): T = a.call("sin") { kotlin.math.sin(it) }
fun <T : GValue<T>> cos(a: T): T = a.call("cos") { kotlin.math.cos(it) }
fun <T : GValue<T>> tan(a: T): T = a.call("tan") { kotlin.math.tan(it) }
fun <T : GValue<T>> exp(a: T): T = a.call("exp") { kotlin.math.exp(it) }

/** The natural logarithm: GLSL's `log`. */
fun <T : GValue<T>> ln(a: T): T = a.call("log") { kotlin.math.ln(it) }
fun <T : GValue<T>> sqrt(a: T): T = a.call("sqrt") { kotlin.math.sqrt(it) }
fun <T : GValue<T>> floor(a: T): T = a.call("floor") { kotlin.math.floor(it) }

/** What is left after [floor]. */
fun <T : GValue<T>> fract(a: T): T = a.call("fract") { it - kotlin.math.floor(it) }
fun <T : GValue<T>> sign(a: T): T = a.call("sign") { kotlin.math.sign(it) }

// ---- functions of two or three ----

private fun <T : GValue<T>> T.call2(name: String, o: GValue<*>, f: (Double, Double) -> Double): T =
    next("$name($code, ${o.code})") { f(numbers[it], o.numbers[if (o.numbers.size == 1) 0 else it]) }

fun <T : GValue<T>> min(a: T, b: T): T = a.call2("min", b) { x, y -> kotlin.math.min(x, y) }
fun <T : GValue<T>> max(a: T, b: T): T = a.call2("max", b) { x, y -> kotlin.math.max(x, y) }
fun <T : GValue<T>> min(a: T, b: Number): T = a.call2("min", a.constant(b)) { x, y -> kotlin.math.min(x, y) }
fun <T : GValue<T>> max(a: T, b: Number): T = a.call2("max", a.constant(b)) { x, y -> kotlin.math.max(x, y) }

/** [a] modulo [b], never negative for a positive [b]: GLSL's `mod`. */
fun <T : GValue<T>> mod(a: T, b: Number): T = a.call2("mod", a.constant(b)) { x, y -> x - y * kotlin.math.floor(x / y) }
fun mod(a: GFloat, b: GFloat): GFloat = a.call2("mod", b) { x, y -> x - y * kotlin.math.floor(x / y) }

/** [a] to the power [b]. GLSL leaves a negative [a] undefined. */
fun <T : GValue<T>> pow(a: T, b: Number): T {
    val e = a.constant(b)
    val powers = if (a.numbers.size == 1) e.code else "vec${a.numbers.size}(${e.code})"
    return a.next("pow(${a.code}, $powers)") { a.numbers[it].pow(e.value) }
}

/** The angle of the point ([x], [y]), from -pi to pi: GLSL's two-argument `atan`. */
fun atan2(y: GFloat, x: GFloat): GFloat = y.call2("atan", x) { b, a -> kotlin.math.atan2(b, a) }

/** [a] kept between [lo] and [hi]. */
fun <T : GValue<T>> clamp(a: T, lo: Number, hi: Number): T {
    val l = a.constant(lo)
    val h = a.constant(hi)
    return a.next("clamp(${a.code}, ${l.code}, ${h.code})") { kotlin.math.min(kotlin.math.max(a.numbers[it], l.value), h.value) }
}

/** [a] kept between 0 and 1. */
fun <T : GValue<T>> saturate(a: T): T = a.next("clamp(${a.code}, 0.0, 1.0)") { a.numbers[it].coerceIn(0.0, 1.0) }

/** 0 below [lo], 1 above [hi], and a smooth ramp between. */
fun smoothstep(lo: Number, hi: Number, x: GFloat): GFloat {
    val l = x.constant(lo)
    val h = x.constant(hi)
    val t = ((x.value - l.value) / (h.value - l.value)).coerceIn(0.0, 1.0)
    return x.next("smoothstep(${l.code}, ${h.code}, ${x.code})", doubleArrayOf(t * t * (3 - 2 * t)))
}

private fun <T : GValue<T>> mixed(a: T, b: T, t: GFloat): T =
    a.next("mix(${a.code}, ${b.code}, ${t.code})") { a.numbers[it] * (1 - t.value) + b.numbers[it] * t.value }

/** From [a], where [t] is 0, to [b], where it is 1. */
fun <T : GValue<T>> mix(a: T, b: T, t: GFloat): T = mixed(a, b, t)
fun <T : GValue<T>> mix(a: T, b: T, t: Number): T = mixed(a, b, a.constant(t))
fun mix(a: Number, b: Number, t: GFloat): GFloat = mixed(t.constant(a), t.constant(b), t)
fun mix(a: Vector3fc, b: Vector3fc, t: GFloat): GVec3 = mixed(t.triple(a), t.triple(b), t)
fun mix(a: GVec3, b: Vector3fc, t: GFloat): GVec3 = mixed(a, a.of(b), t)
fun mix(a: Vector3fc, b: GVec3, t: GFloat): GVec3 = mixed(b.of(a), b, t)

/** [yes] where [test] holds and [no] elsewhere, decided at every pixel. */
fun <T : GValue<T>> select(test: GBool, yes: T, no: T): T =
    yes.next("${test.code} ? ${yes.code} : ${no.code}", if (test.value) yes.numbers else no.numbers)

// ---- geometry ----

private fun dotOf(a: DoubleArray, b: DoubleArray) = a.indices.sumOf { a[it] * b[it] }

fun <T : GVec<T>> length(a: T): GFloat = a.trace.float("length(${a.code})", kotlin.math.sqrt(dotOf(a.numbers, a.numbers)))
fun <T : GVec<T>> dot(a: T, b: T): GFloat = a.trace.float("dot(${a.code}, ${b.code})", dotOf(a.numbers, b.numbers))
fun dot(a: GVec2, b: Vector2fc): GFloat = dot(a, a.of(b))
fun dot(a: GVec3, b: Vector3fc): GFloat = dot(a, a.of(b))
fun <T : GVec<T>> normalize(a: T): T {
    val l = kotlin.math.sqrt(dotOf(a.numbers, a.numbers))
    return a.next("normalize(${a.code})") { a.numbers[it] / l }
}

/** [p] turned counter-clockwise by [angle] radians. The sine and cosine are worked out in Kotlin. */
fun rotate(p: GVec2, angle: Number): GVec2 {
    val c = p.constant(kotlin.math.cos(angle.toDouble()))
    val s = p.constant(kotlin.math.sin(angle.toDouble()))
    return vec(c * p.x - s * p.y, s * p.x + c * p.y)
}

/** This solid's distance at [p], inside a closure: its numbers go into the closure's record with the rest. */
fun SolidExpr.distance(p: GVec3): GFloat = p.trace.solid(this, p)

/** The colour [c] everywhere: a shade with nothing to work out at the pixel. */
fun <P : GVec<P>> flat(c: Vector3fc): (P) -> GVec3 = { p -> p.triple(c) }
