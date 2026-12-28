package afield.lang.solidsl

import afield.math.autodiff.valueAndGrad
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Every operator with [SolidExpr.Empty] on each side, in all three readings of the field.
 *
 * `Empty` reads as a very large distance, and an operator that adds and subtracts its operands loses the other
 * one beside it: `smoothUnion(x, Empty)` used to read 0 at every point.
 */
class SolidSLEmptyOperandTest {

    private val x = sphere(0.8)
    private val none = SolidExpr.Empty
    private val flat = Profile.rect(1.2, 0.7)
    private val noProfile = Profile.Empty
    private fun solid(p: Profile) = p.extruded(0.8)

    /** An expression and the plain shape its field has to equal; `null` is "nothing there". */
    private val cases: List<Triple<String, SolidExpr, SolidExpr?>> = listOf(
        Triple("union(x, 0)", unionOf(listOf(x, none)), x),
        Triple("union(0, x)", unionOf(listOf(none, x)), x),
        Triple("union()", SolidExpr.Union(emptyList()), null),
        Triple("intersect(x, 0)", intersectionOf(listOf(x, none)), null),
        Triple("intersect(0, x)", intersectionOf(listOf(none, x)), null),
        Triple("intersect()", SolidExpr.Intersect(emptyList()), null),
        Triple("difference(x, 0)", differenceOf(listOf(x, none)), x),
        Triple("difference(0, x)", differenceOf(listOf(none, x)), null),
        Triple("difference()", SolidExpr.Difference(emptyList()), null),
        Triple("smoothUnion(x, 0)", smoothUnion(x, none, 0.2), x),
        Triple("smoothUnion(0, x)", smoothUnion(none, x, 0.2), x),
        Triple("smoothUnion(0, 0)", smoothUnion(none, none, 0.2), null),
        Triple("smoothDifference(x, 0)", smoothDifference(x, none, 0.2), x),
        Triple("smoothDifference(0, x)", smoothDifference(none, x, 0.2), null),
        Triple("smoothDifference(0, 0)", smoothDifference(none, none, 0.2), null),
        Triple("translate(0)", none.at(1.0, 2.0, 3.0), null),
        Triple("rotate(0)", none.turned(10.0, 20.0, 30.0), null),
        Triple("scale(0)", none.sized(0.5, 2.0, 1.0), null),
        Triple("mirror(0)", none.mirrored(1.0, 0.0, 0.0), null),
        Triple("fold(0)", none.folded(1.0, 0.0, 0.0), null),
        Triple("repeat(0)", none.repeated(1.0, 1.0, 1.0, 2), null),
        Triple("round(0)", none.rounded(0.1), null),
        Triple("shell(0)", none.shelled(0.1), null),
        Triple("smoothUnion(x, shell(0))", smoothUnion(x, none.shelled(0.1), 0.2), x),
        Triple("extrude(0)", solid(noProfile), null),
        Triple("extrude(0), twisted", noProfile.extruded(0.8, twistDegrees = 40.0, scaleTop = 0.5), null),
        Triple("revolve(0)", noProfile.revolved(360.0), null),
        Triple("revolve(0), wedge", noProfile.revolved(120.0), null),
        Triple("smoothUnion(x, extrude(0))", smoothUnion(x, solid(noProfile), 0.2), x),
        Triple("profile union(p, 0)", solid(Profile.union(flat, noProfile)), solid(flat)),
        Triple("profile intersect(p, 0)", solid(Profile.intersect(flat, noProfile)), null),
        Triple("profile intersect()", solid(Profile.Intersect(emptyList())), null),
        Triple("profile difference(p, 0)", solid(Profile.difference(flat, noProfile)), solid(flat)),
        Triple("profile difference(0, p)", solid(Profile.difference(noProfile, flat)), null),
        Triple("profile offset(0)", solid(noProfile.offset(0.2)), null),
    )

    /** Each lowering as a function of a point. */
    private fun readings(e: SolidExpr): Map<String, (Double, Double, Double) -> Double> {
        val field = e.toField3()
        val glsl = e.toGlsl().let { GlslInterpreter.parse(it.glsl, it.functionName) }
        return mapOf(
            "field" to { a, b, c -> field.at(a, b, c) },
            "glsl" to { a, b, c -> glsl.eval(a, b, c) },
            "gradient" to { a, b, c -> gradient(e, a, b, c).first },
        )
    }

    private fun gradient(e: SolidExpr, a: Double, b: Double, c: Double): Pair<Double, DoubleArray> {
        val g = valueAndGrad(doubleArrayOf(a, b, c)) { p -> e.toADField(SolidNumerics(p[0].tape)).at(p[0], p[1], p[2]) }
        return g.value to g.gradient
    }

    @Test
    fun `an empty operand leaves the other one alone, or leaves nothing`() {
        val wrong = mutableListOf<String>()
        val random = Random(5)
        val points = List(200) { List(3) { (random.nextDouble() - 0.5) * 4.0 } }
        for ((name, expr, plain) in cases) {
            val want = plain?.toField3()
            for ((reading, at) in readings(expr)) {
                val worst = points.maxOf { (a, b, c) ->
                    val got = at(a, b, c)
                    if (want == null) (if (got > 1e15) 0.0 else Double.MAX_VALUE) else abs(got - want.at(a, b, c))
                }
                if (!(worst < 1e-12)) wrong += "$name [$reading] is off by $worst"
            }
            if (plain != null) {
                val worst = points.take(40).maxOf { (a, b, c) ->
                    val g = gradient(expr, a, b, c).second
                    val w = gradient(plain, a, b, c).second
                    (0..2).fold(0.0) { m, i -> max(m, abs(g[i] - w[i])) }
                }
                if (!(worst < 1e-12)) wrong += "$name [derivative] is off by $worst"
            }
        }
        assertTrue(wrong.isEmpty(), "${wrong.size} readings are wrong:\n${wrong.joinToString("\n")}")
    }

    @Test
    fun `an operand far beyond the blend is not lost to rounding either`() {
        val far = sphere(1.0).at(1e12, 0.0, 0.0)
        for ((name, expr) in listOf("smoothUnion" to smoothUnion(x, far, 0.2), "smoothDifference" to smoothDifference(x, far, 0.2))) {
            for ((reading, at) in readings(expr)) {
                val got = at(1.0, 0.5, 0.25)
                val want = x.toField3().at(1.0, 0.5, 0.25)
                assertTrue(abs(got - want) < 1e-12, "$name [$reading] reads $got beside a sphere 1e12 away, wanted $want")
            }
        }
    }
}
