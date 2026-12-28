package afield.graphics.closures

import afield.lang.stacksl.cpu.GBinary
import afield.lang.stacksl.cpu.GBlock
import afield.lang.stacksl.cpu.GCall
import afield.lang.stacksl.cpu.GConstruct
import afield.lang.stacksl.cpu.GDeclare
import afield.lang.stacksl.cpu.GExpr
import afield.lang.stacksl.cpu.GField
import afield.lang.stacksl.cpu.GIndex
import afield.lang.stacksl.cpu.GLiteral
import afield.lang.stacksl.cpu.GReturn
import afield.lang.stacksl.cpu.GTernary
import afield.lang.stacksl.cpu.GUnary
import afield.lang.stacksl.cpu.GVarRef
import afield.lang.stacksl.cpu.GlslBase
import afield.lang.stacksl.cpu.GlslEvalError
import afield.lang.stacksl.cpu.GlslUnsupported
import afield.lang.stacksl.cpu.parseGlslShader
import afield.lang.solidsl.glslFloat
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * How a closure of a point changes as the point moves, from the text of its [ClosureRecord].
 *
 * A record's shape is a list of assignments with one operation in each, so its derivative is found by
 * the chain rule, a line at a time. [SlopedShape.at] does that in Kotlin's doubles, and
 * [SlopedShape.glsl] writes it out as GLSL. Both read the text the shader runs, so there is no second
 * version of the closure to disagree with it.
 *
 * `floor`, `sign` and comparisons count as constant, and `select` takes the slope of the side it chose: the
 * slope is that of the piece the point is on, with no spike where two pieces meet.
 */
internal class SlopedShape private constructor(private val lines: List<Pair<String, GExpr>>, private val result: GExpr) {
    /** A value and how fast it changes; a null [d] is not changing at all. */
    private class Dual(val v: DoubleArray, val d: DoubleArray?)

    /**
     * The closure at ([x], [y]) for a point moving at ([dx], [dy]), with [k] the numbers of its record:
     * its value, then the value's rate of change.
     */
    fun at(k: DoubleArray, x: Double, y: Double, dx: Double, dy: Double): DoubleArray {
        val known = HashMap<String, Dual>(lines.size * 2 + 1)
        known["p"] = Dual(doubleArrayOf(x, y), doubleArrayOf(dx, dy))
        for ((name, e) in lines) known[name] = value(e, k, known)
        val r = value(result, k, known)
        return r.v + (r.d ?: DoubleArray(r.v.size))
    }

    private fun value(e: GExpr, k: DoubleArray, known: Map<String, Dual>): Dual {
        fun go(x: GExpr) = value(x, k, known)

        /** The value [f] of two things, a number standing for every component, and its slopes against each. */
        fun both(a: Dual, b: Dual, f: (Double, Double) -> Double, fa: (Double, Double) -> Double, fb: (Double, Double) -> Double): Dual {
            val n = max(a.v.size, b.v.size)
            fun DoubleArray.of(i: Int) = this[if (size == 1) 0 else i]
            val moves = a.d != null || b.d != null
            return Dual(
                DoubleArray(n) { f(a.v.of(it), b.v.of(it)) },
                if (!moves) null else DoubleArray(n) {
                    val p = a.v.of(it)
                    val q = b.v.of(it)
                    // a factor of zero wins over an infinite slope: a part that does not move adds nothing
                    (if (a.d == null) 0.0 else fa(p, q) * a.d.of(it)) + (if (b.d == null) 0.0 else fb(p, q) * b.d.of(it))
                },
            )
        }

        fun each(a: Dual, f: (Double) -> Double, slope: ((Double) -> Double)?) =
            Dual(DoubleArray(a.v.size) { f(a.v[it]) }, if (slope == null) null else a.d?.let { d -> DoubleArray(d.size) { slope(a.v[it]) * d[it] } })

        fun dot(a: DoubleArray, b: DoubleArray) = a.indices.sumOf { a[it] * b[it] }
        return when (e) {
            is GLiteral -> Dual(DoubleArray(e.value.c.size) { e.value.c[it].toDouble() }, null)
            is GVarRef -> known.getValue(e.name)
            is GIndex -> Dual(doubleArrayOf(k[(e.index as GLiteral).value.asInt]), null)
            is GField -> go(e.target).let { a ->
                val at = e.field.map { "xyzw".indexOf(it) }
                Dual(DoubleArray(at.size) { a.v[at[it]] }, a.d?.let { d -> DoubleArray(at.size) { d[at[it]] } })
            }
            is GConstruct -> {
                val parts = e.args.map { go(it) }
                val n = e.type.components
                fun fill(all: DoubleArray) = if (all.size == 1) DoubleArray(n) { all[0] } else all
                Dual(
                    fill(parts.flatMap { it.v.asList() }.toDoubleArray()),
                    if (parts.all { it.d == null }) null else fill(parts.flatMap { (it.d ?: DoubleArray(it.v.size)).asList() }.toDoubleArray()),
                )
            }
            is GUnary -> each(go(e.operand), { -it }, { -1.0 })
            is GTernary -> if (go(e.cond).v[0] != 0.0) go(e.yes) else go(e.no)
            is GBinary -> {
                val a = go(e.left)
                val b = go(e.right)
                when (e.op) {
                    "+" -> both(a, b, { p, q -> p + q }, { _, _ -> 1.0 }, { _, _ -> 1.0 })
                    "-" -> both(a, b, { p, q -> p - q }, { _, _ -> 1.0 }, { _, _ -> -1.0 })
                    "*" -> both(a, b, { p, q -> p * q }, { _, q -> q }, { p, _ -> p })
                    "/" -> both(a, b, { p, q -> p / q }, { _, q -> 1 / q }, { p, q -> -p / (q * q) })
                    "<" -> Dual(doubleArrayOf(if (a.v[0] < b.v[0]) 1.0 else 0.0), null)
                    else -> Dual(doubleArrayOf(if (a.v[0] > b.v[0]) 1.0 else 0.0), null)
                }
            }
            is GCall -> {
                val a = go(e.args[0])
                fun arg(i: Int) = go(e.args[i])
                when (e.name) {
                    "abs" -> each(a, { abs(it) }, { sign(it) })
                    "sin" -> each(a, { sin(it) }, { cos(it) })
                    "cos" -> each(a, { cos(it) }, { -sin(it) })
                    "tan" -> each(a, { tan(it) }, { 1 + tan(it) * tan(it) })
                    "exp" -> each(a, { exp(it) }, { exp(it) })
                    "log" -> each(a, { ln(it) }, { 1 / it })
                    "sqrt" -> each(a, { sqrt(it) }, { 0.5 / sqrt(it) })
                    "floor" -> each(a, { floor(it) }, null)
                    "sign" -> each(a, { sign(it) }, null)
                    "fract" -> each(a, { it - floor(it) }, { 1.0 })
                    "min" -> both(a, arg(1), { p, q -> min(p, q) }, { p, q -> if (p <= q) 1.0 else 0.0 }, { p, q -> if (p <= q) 0.0 else 1.0 })
                    "max" -> both(a, arg(1), { p, q -> max(p, q) }, { p, q -> if (p >= q) 1.0 else 0.0 }, { p, q -> if (p >= q) 0.0 else 1.0 })
                    "mod" -> both(a, arg(1), { p, q -> p - q * floor(p / q) }, { _, _ -> 1.0 }, { p, q -> -floor(p / q) })
                    "pow" -> both(a, arg(1), { p, q -> p.pow(q) }, { p, q -> q * p.pow(q - 1) }, { _, _ -> 0.0 })
                    "atan" -> both(a, arg(1), { y, x -> atan2(y, x) }, { y, x -> x / (x * x + y * y) }, { y, x -> -y / (x * x + y * y) })
                    "clamp" -> {
                        val lo = arg(1).v
                        val hi = arg(2).v
                        each(a, { min(max(it, lo[0]), hi[0]) }, { if (it in lo[0]..hi[0]) 1.0 else 0.0 })
                    }
                    "smoothstep" -> {
                        val lo = a.v[0]
                        val wide = arg(1).v[0] - lo
                        each(arg(2), { ((it - lo) / wide).coerceIn(0.0, 1.0).let { t -> t * t * (3 - 2 * t) } }) {
                            ((it - lo) / wide).coerceIn(0.0, 1.0).let { t -> 6 * t * (1 - t) / wide }
                        }
                    }
                    "mix" -> {
                        val b = arg(1)
                        val t = arg(2)
                        val rest = Dual(doubleArrayOf(1 - t.v[0]), t.d?.let { doubleArrayOf(-it[0]) })
                        fun times(p: Dual, q: Dual) = both(p, q, { x, y -> x * y }, { _, y -> y }, { x, _ -> x })
                        both(times(a, rest), times(b, t), { x, y -> x + y }, { _, _ -> 1.0 }, { _, _ -> 1.0 })
                    }
                    "dot" -> arg(1).let { b ->
                        val moves = a.d != null || b.d != null
                        Dual(doubleArrayOf(dot(a.v, b.v)), if (!moves) null else doubleArrayOf((a.d?.let { dot(it, b.v) } ?: 0.0) + (b.d?.let { dot(it, a.v) } ?: 0.0)))
                    }
                    "length" -> sqrt(dot(a.v, a.v)).let { l -> Dual(doubleArrayOf(l), a.d?.let { doubleArrayOf(dot(a.v, it) / max(l, TINY)) }) }
                    else -> { // normalize
                        val l = sqrt(dot(a.v, a.v))
                        val n = DoubleArray(a.v.size) { a.v[it] / l }
                        Dual(n, a.d?.let { d -> dot(n, d).let { along -> DoubleArray(n.size) { (d[it] - n[it] * along) / l } } })
                    }
                }
            }
            else -> throw GlslUnsupported("not in a record")
        }
    }

    /**
     * The body of a GLSL function of `vec2 p` and `inout mat2 d` that returns the closure's value and multiplies its Jacobian
     * into the columns of `d`. [value] turns `n` into the GLSL that reads `k[n]`.
     */
    fun glsl(value: (Int) -> String): String {
        val sizes = HashMap<String, Int>().also { it["p"] = 2 }

        /** The names that move, and are declared again with `_x` and `_y` after them. */
        val moving = hashSetOf("p")
        fun size(e: GExpr): Int = when (e) {
            is GLiteral -> e.value.c.size
            is GVarRef -> sizes.getValue(e.name)
            is GIndex -> 1
            is GField -> e.field.length
            is GConstruct -> e.type.components
            is GUnary -> size(e.operand)
            is GTernary -> size(e.yes)
            is GBinary -> if (e.op == "<" || e.op == ">") 1 else max(size(e.left), size(e.right))
            is GCall -> when (e.name) {
                "dot", "length" -> 1
                "smoothstep" -> size(e.args[2])
                else -> size(e.args[0])
            }
            else -> throw GlslUnsupported("not in a record")
        }

        fun text(e: GExpr): String = when (e) {
            is GLiteral -> if (e.value.c.size == 1) glslFloat(e.value.c[0].toDouble()) else throw GlslUnsupported("not in a record")
            is GVarRef -> e.name
            is GIndex -> value((e.index as GLiteral).value.asInt)
            is GField -> "${text(e.target)}.${e.field}"
            is GConstruct -> "vec${e.type.components}(${e.args.joinToString(", ") { text(it) }})"
            is GUnary -> "(-${text(e.operand)})"
            is GTernary -> "(${text(e.cond)} ? ${text(e.yes)} : ${text(e.no)})"
            is GBinary -> "(${text(e.left)} ${e.op} ${text(e.right)})"
            is GCall -> "${e.name}(${e.args.joinToString(", ") { text(it) }})"
            else -> throw GlslUnsupported("not in a record")
        }

        // The slope of e along column [c], or null where it does not move. [own] is the name e was given, if any.
        fun slope(e: GExpr, c: String, own: String?): String? {
            fun s(x: GExpr) = slope(x, c, null)
            val v = own ?: text(e)
            fun wide(x: GExpr, n: Int) = if (size(x) == n) text(x) else "vec$n(${text(x)})"
            fun sum(a: String?, b: String?) = if (a == null) b else if (b == null) a else "$a + $b"
            fun zero(n: Int) = if (n == 1) "0.0" else "vec$n(0.0)"
            return when (e) {
                is GLiteral, is GIndex -> null
                is GVarRef -> if (e.name in moving) "${e.name}_$c" else null
                is GField -> s(e.target)?.let { "($it).${e.field}" }
                is GConstruct -> e.args.map { s(it) }.let { d ->
                    if (d.all { it == null }) null
                    else "vec${e.type.components}(${d.indices.joinToString(", ") { i -> d[i] ?: zero(size(e.args[i])) }})"
                }
                is GUnary -> s(e.operand)?.let { "-($it)" }
                is GTernary -> {
                    val a = s(e.yes)
                    val b = s(e.no)
                    if (a == null && b == null) null else "(${text(e.cond)} ? ${a ?: zero(size(e))} : ${b ?: zero(size(e))})"
                }
                is GBinary -> {
                    val a = s(e.left)
                    val b = s(e.right)
                    val n = size(e)
                    // a number that moves beside a vector that does not still moves every component
                    fun fit(d: String?, from: GExpr) = d?.let { if (size(from) == n) it else "vec$n($it)" }
                    when (e.op) {
                        "+" -> sum(fit(a, e.left), fit(b, e.right))
                        "-" -> if (b == null) fit(a, e.left) else (fit(a, e.left) ?: "") + " - (${fit(b, e.right)})"
                        "*" -> sum(a?.let { "($it) * ${text(e.right)}" }, b?.let { "${text(e.left)} * ($it)" })
                        "/" -> sum(a?.let { "($it) / ${text(e.right)}" }, b?.let { "-$v * ($it) / ${text(e.right)}" })
                        else -> null
                    }
                }
                is GCall -> {
                    val a = e.args[0]
                    val d = s(a)
                    val x = text(a)
                    val n = size(e)
                    fun two(first: String, second: String) = sum(
                        d?.let { "($it) * $first" }, s(e.args[1])?.let { "($it) * $second" },
                    )
                    when (e.name) {
                        "floor", "sign" -> null
                        "fract" -> d
                        "abs" -> d?.let { "sign($x) * ($it)" }
                        "sin" -> d?.let { "cos($x) * ($it)" }
                        "cos" -> d?.let { "-sin($x) * ($it)" }
                        "tan" -> d?.let { "(1.0 + $v * $v) * ($it)" }
                        "exp" -> d?.let { "$v * ($it)" }
                        "log" -> d?.let { "($it) / $x" }
                        "sqrt" -> d?.let { "0.5 * ($it) / $v" }
                        // step(a, b) is 1 where a <= b
                        "min" -> wide(e.args[1], n).let { b -> two("step($x, $b)", "(1.0 - step($x, $b))") }
                        "max" -> wide(e.args[1], n).let { b -> two("step($b, $x)", "(1.0 - step($b, $x))") }
                        "mod" -> two("1.0", "-floor($x / ${text(e.args[1])})")
                        "pow" -> d?.let { "${text(e.args[1])} * pow($x, ${text(e.args[1])} - 1.0) * ($it)" }
                        "atan" -> text(e.args[1]).let { b -> two("$b / ($x * $x + $b * $b)", "(-$x) / ($x * $x + $b * $b)") }
                        "clamp" -> d?.let { "step(${wide(e.args[1], n)}, $x) * step($x, ${wide(e.args[2], n)}) * ($it)" }
                        "smoothstep" -> s(e.args[2])?.let {
                            val t = "clamp((${text(e.args[2])} - $x) / (${text(e.args[1])} - $x), 0.0, 1.0)"
                            "6.0 * $t * (1.0 - $t) / (${text(e.args[1])} - $x) * ($it)"
                        }
                        "mix" -> {
                            val t = text(e.args[2])
                            sum(
                                sum(d?.let { "($it) * (1.0 - $t)" }, s(e.args[1])?.let { "($it) * $t" }),
                                s(e.args[2])?.let { "(${text(e.args[1])} - $x) * ($it)" },
                            )
                        }
                        "dot" -> sum(d?.let { "dot($it, ${text(e.args[1])})" }, s(e.args[1])?.let { "dot($x, $it)" })
                        "length" -> d?.let { "dot($x, $it) / max($v, 1.0E-30)" }
                        else -> d?.let { "(($it) - $v * dot($v, $it)) / length($x)" } // normalize
                    }
                }
                else -> throw GlslUnsupported("not in a record")
            }
        }

        return buildString {
            append("    vec2 p_x = d[0];\n    vec2 p_y = d[1];\n")
            for ((name, e) in lines) {
                val n = size(e)
                val comparison = e is GBinary && (e.op == "<" || e.op == ">")
                val type = if (comparison) "bool" else if (n == 1) "float" else "vec$n"
                append("    $type $name = ${text(e)};\n")
                sizes[name] = n
                val x = slope(e, "x", name) ?: continue
                append("    $type ${name}_x = $x;\n    $type ${name}_y = ${slope(e, "y", name)};\n")
                moving += name
            }
            append("    d = mat2(${slope(result, "x", null) ?: "vec2(0.0)"}, ${slope(result, "y", null) ?: "vec2(0.0)"});\n")
            append("    return ${text(result)};\n")
        }
    }

    companion object {
        private const val TINY = 1e-300
        private val known = ConcurrentHashMap<String, SlopedShape>()
        private val plain = ConcurrentHashMap.newKeySet<String>()
        private val calls = setOf(
            "abs", "sin", "cos", "tan", "exp", "log", "sqrt", "floor", "sign", "fract", "min", "max", "mod", "pow", "atan", "clamp",
            "smoothstep", "mix", "dot", "length", "normalize",
        )

        private fun readable(e: GExpr): Boolean = when (e) {
            is GLiteral, is GVarRef -> true
            is GIndex -> (e.target as? GVarRef)?.name == "k" && e.index is GLiteral
            is GField -> readable(e.target)
            is GConstruct -> !e.type.isMatrix && e.type.base == GlslBase.FLOAT && e.args.all { readable(it) }
            is GUnary -> e.op == "-" && readable(e.operand)
            is GTernary -> readable(e.cond) && readable(e.yes) && readable(e.no)
            is GBinary -> e.op in setOf("+", "-", "*", "/", "<", ">") && readable(e.left) && readable(e.right)
            is GCall -> e.name in calls && e.args.all { readable(it) }
            else -> false
        }

        /**
         * [shape], a closure of a `GVec2`, read; or null when it holds more than straight lines of arithmetic, as the distance
         * to a repeated solid does. Its slope then has to come from differences.
         */
        fun of(shape: String): SlopedShape? {
            known[shape]?.let { return it }
            if (shape in plain) return null
            val body = try {
                parseGlslShader("vec4 f(vec2 p) {\n$shape}\n").functions.getValue("f").body
            } catch (_: GlslUnsupported) {
                null
            } catch (_: GlslEvalError) {
                null
            }
            return read(body)?.also { known[shape] = it } ?: null.also { plain += shape }
        }

        private fun read(body: GBlock?): SlopedShape? {
            val lines = ArrayList<Pair<String, GExpr>>()
            for (s in body?.statements ?: return null) when (s) {
                is GDeclare -> for ((name, e) in s.declarators) lines += name to (e?.takeIf { readable(it) } ?: return null)
                is GReturn -> return s.value?.takeIf { readable(it) }?.let { SlopedShape(lines, it) }
                else -> return null
            }
            return null
        }
    }
}
