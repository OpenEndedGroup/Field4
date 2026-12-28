@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.closures

import afield.lang.solidsl.GlslWriter
import afield.lang.solidsl.SolidExpr
import kotlin.reflect.KClass

/**
 * A closure as data: [recordOf] calls it once with a symbolic point and keeps what it did as a
 * [ClosureRecord], a shape and the numbers it captured. [evaluate] calls it with an ordinary point.
 *
 * ```kotlin
 * fun circle(centre: Vec2, radius: Double): (GVec2) -> GFloat = { p -> length(p - centre) - radius }
 *
 * recordOf(circle(vec(0.2, 0.1), 0.3))
 * // vec2 v0 = p - vec2(k[0], k[1]);
 * // float v1 = length(v0);
 * // float v2 = v1 - k[2];
 * // return v2;
 * // k = 0.2, 0.1, 0.3
 * ```
 *
 * Every circle written this way has the same shape, whatever its centre and radius, so a shader that
 * knows the shape can draw all of them from their numbers. [ClosureScene] does that.
 *
 * # What makes a new shape
 *
 * The shape is the list of operations the lambda did, and nothing else. A number that Kotlin works out
 * before it meets the point (`2 * radius`) arrives as one value. A Kotlin `if` or `for` on a captured
 * value runs in Kotlin, so taking the other branch, or going round once more, does different
 * operations and is a different shape. Records are made again each time a scene is drawn, so the
 * branch taken is always the current one. To choose at each pixel instead, use [select].
 */

/**
 * A closure after one call with a symbolic point.
 *
 * @property shape the GLSL body it wrote, with `k[n]` wherever a number from Kotlin was used. Two
 *   closures that do the same operations have equal shapes.
 * @property values those numbers, in order.
 */
class ClosureRecord internal constructor(val shape: String, val values: DoubleArray) {
    override fun toString() = shape.trimEnd().lines().joinToString("\n") { it.trim() } + "\nk = " + values.joinToString(", ")
}

@PublishedApi
internal fun dimensionsOf(point: KClass<*>): Int = when (point) {
    GVec2::class -> 2
    GVec3::class -> 3
    else -> throw IllegalArgumentException("a closure takes a GVec2 or a GVec3, not a ${point.simpleName}")
}

/** The record of [closure]: its shape and the numbers it captured. */
inline fun <reified P : GVec<P>> recordOf(noinline closure: (P) -> GValue<*>): ClosureRecord = traced(dimensionsOf(P::class), closure)

@Suppress("UNCHECKED_CAST")
private fun <P> point(dimensions: Int, trace: ClosureTrace, at: DoubleArray): P =
    (if (dimensions == 2) GVec2(trace, "p", at) else GVec3(trace, "p", at)) as P

@PublishedApi
internal fun <P> traced(dimensions: Int, closure: (P) -> GValue<*>): ClosureRecord {
    val values = ArrayList<Double>()
    val writer = GlslWriter(values)
    val result = closure(point(dimensions, ClosureTrace(writer), DoubleArray(dimensions)))
    writer.line("    return ${result.code};")
    return ClosureRecord(writer.text(), values.toDoubleArray())
}

/** What [closure] gives at the point ([at]), worked out on the CPU in doubles by calling it. */
inline fun <reified P : GVec<P>> evaluate(noinline closure: (P) -> GValue<*>, vararg at: Double): DoubleArray =
    evaluated(dimensionsOf(P::class), closure, at)

@PublishedApi
internal fun <P> evaluated(dimensions: Int, closure: (P) -> GValue<*>, at: DoubleArray): DoubleArray {
    require(at.size == dimensions) { "this closure takes $dimensions coordinates, not ${at.size}" }
    return closure(point(dimensions, ClosureTrace(null), at)).numbers
}

/**
 * This solid's record. Two solids built the same way have equal shapes whatever their sizes, positions
 * and angles, where [afield.lang.solidsl.toGlsl] writes those numbers into the text.
 */
fun SolidExpr.toRecord(): ClosureRecord = recordOf<GVec3> { distance(it) }
