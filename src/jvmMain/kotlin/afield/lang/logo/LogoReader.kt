package afield.lang.logo

import kotlin.math.abs
import kotlin.math.floor

/**
 * Logo source as data: how text becomes words, numbers and [LogoList]s, and how a list becomes
 * instructions ([LogoExpr]) once it is known how many inputs each procedure takes.
 *
 * Everything a program is made of is a list, a line included, so a list read from the page and one a
 * program builds are run by the same path. Items read from the page remember their [LogoPlace], which is
 * how an error, or the running program's display, points at the word it is about.
 */

/** Where a word sits in the box: [line] from 1, [col] from 0, [len] characters. */
data class LogoPlace(val line: Int, val col: Int, val len: Int)

/** A Logo error, with the word it is about, where that word is, and the procedure being run. */
open class LogoError(message: String, val place: LogoPlace? = null, var procedure: String? = null) : RuntimeException(message) {
    /** The message with ` in <procedure>` after it, as Logo writes it. */
    val full: String get() = (message ?: "error") + (procedure?.takeIf { message?.startsWith("$it ") != true }?.let { "  in $it" } ?: "")
}

/** A program used up its steps: it may have no end on purpose, so [LogoRun] decides whether that is a mistake. */
internal class LogoOutOfSteps(message: String, place: LogoPlace?, procedure: String?) : LogoError(message, place, procedure)

/**
 * A Logo list. Items are `String` (a word), `Double` (a number), [LogoList] or [LogoArray]; read them with
 * [get] or [values]. Immutable, like Logo's own: `fput` makes a new one.
 */
class LogoList internal constructor(internal val raw: List<Any>, internal val places: List<LogoPlace?>? = null) {
    constructor(items: List<Any>) : this(items, null)

    val size: Int get() = raw.size
    operator fun get(i: Int): Any = raw[i].let { if (it is String) unprotect(it) else it }

    /** The items, as Kotlin values. */
    val values: List<Any> get() = raw.map { if (it is String) unprotect(it) else it }

    internal fun slice(from: Int, to: Int) = LogoList(raw.subList(from, to), places?.subList(from, to))

    // The parsed form, good for one version of the procedure table: arities decide how a line reads.
    internal var parsed: List<LogoExpr>? = null
    internal var parsedVersion = -1

    override fun toString() = logoShow(this)

    companion object { val EMPTY = LogoList(emptyList()) }
}

/** A Logo array: fixed length, changed in place by `setitem`, and indexed from [origin]. */
class LogoArray(val items: Array<Any>, val origin: Int = 1) {
    override fun toString() = logoShow(this)
}

/** What a line of Logo reads as. */
internal sealed class LogoExpr { abstract val place: LogoPlace? }
internal class LogoConst(val value: Any, override val place: LogoPlace?) : LogoExpr()
internal class LogoVar(val name: String, val written: String, override val place: LogoPlace?) : LogoExpr()

/** A call of [name]; [written] is how the page has it, so `fd` in an error is not `forward`. */
internal class LogoCall(val name: String, val written: String, val args: List<LogoExpr>, override val place: LogoPlace?) : LogoExpr()

// ---- characters protected by | | or \ ----

private const val PROTECT = 0xE000
private const val SPECIALS = " \t\n()[]{}+-*/=<>\";:~|\\"

private fun protect(c: Char): Char = if (c in SPECIALS) (PROTECT + c.code).toChar() else c

/** [s] with characters written inside `| |` or after a backslash turned back into themselves. */
internal fun unprotect(s: String): String {
    if (s.none { it.code in PROTECT..PROTECT + 127 }) return s
    return buildString { s.forEach { append(if (it.code in PROTECT..PROTECT + 127) (it.code - PROTECT).toChar() else it) } }
}

// ---- numbers and printing ----

/** A number the way Logo prints it: whole numbers without a point, others to 15 significant digits. */
internal fun logoNumber(v: Double): String {
    if (v == floor(v) && abs(v) < 1e15) return v.toLong().toString()
    if (v.isNaN() || v.isInfinite()) return v.toString().lowercase()
    val s = java.math.BigDecimal(v).round(java.math.MathContext(15)).stripTrailingZeros()
    return if (abs(v) in 1e-6..1e15) s.toPlainString() else s.toString().replace("E", "e").replace("e+", "e")
}

private val NUMBER = Regex("[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?")

/** [s] as a number, or null when it is not written as one. */
internal fun logoParseNumber(s: String): Double? {
    val c = s.firstOrNull() ?: return null
    if (!(c.isDigit() || c == '-' || c == '.' || c == '+')) return null
    return if (NUMBER.matches(s)) s.toDouble() else null
}

/** [v] as `print` writes it: a list without its outer brackets. */
internal fun logoPrint(v: Any): String = when (v) {
    is LogoList -> v.values.joinToString(" ") { logoShow(it) }
    else -> logoShow(v)
}

/** [v] as `show` writes it, brackets and all. */
internal fun logoShow(v: Any): String = when (v) {
    is Double -> logoNumber(v)
    is LogoList -> v.values.joinToString(" ", "[", "]") { logoShow(it) }
    is LogoArray -> v.items.joinToString(" ", "{", "}") { logoShow(it) } + if (v.origin == 1) "" else "@${v.origin}"
    else -> v.toString()
}

// ---- reading ----

/** A procedure as `to … end` wrote it. */
internal class LogoDefinition(val title: LogoList, val lines: List<LogoList>, val place: LogoPlace?, val source: String, val firstLine: Int)

/** Source text read into [definitions] and the [lines] outside them. */
internal class LogoSource(val definitions: List<LogoDefinition>, val lines: List<LogoList>)

/** Reads [src], numbering its first line [firstLine]. */
internal class LogoReader(private val src: String, private val firstLine: Int = 1) {
    private var i = 0
    private var line = firstLine
    private var lineStart = 0
    private var parens = 0
    private var openParen: LogoPlace? = null

    private fun here(len: Int = 1) = LogoPlace(line, i - lineStart, len)
    private fun newline() { i++; line++; lineStart = i }

    fun read(): LogoSource {
        val definitions = ArrayList<LogoDefinition>()
        val lines = ArrayList<LogoList>()
        val text = src.split("\n")
        while (i < src.length) {
            val l = items(null)
            if (l.size == 0) continue
            if ((l.raw[0] as? String)?.lowercase() != "to") { lines += l; continue }
            val toPlace = l.places?.get(0)
            val name = l.raw.getOrNull(1) as? String ?: throw LogoError("to needs a name: to square :size", toPlace)
            val body = ArrayList<LogoList>()
            while (true) {
                if (i >= src.length) throw LogoError("to $name has no end", toPlace)
                val b = items(null)
                if (b.size == 0) continue
                val first = (b.raw[0] as? String)?.lowercase()
                if (first == "end") break
                if (first == "to") throw LogoError("to $name has no end before the next to", toPlace)
                body += b
            }
            val from = toPlace!!.line
            val endLine = if (i > 0 && src[i - 1] == '\n') line - 1 else line
            definitions += LogoDefinition(l.slice(1, l.size), body, l.places[1],
                text.subList(from - firstLine, endLine - firstLine + 1).joinToString("\n"), from)
        }
        return LogoSource(definitions, lines)
    }

    /** The items up to the closing bracket, or to the end of the line when [open] is null. */
    private fun items(open: LogoPlace?, close: Char = ']'): LogoList {
        val out = ArrayList<Any>()
        val places = ArrayList<LogoPlace?>()
        if (open == null) { parens = 0; openParen = null }
        while (true) {
            if (i >= src.length) {
                if (open != null) throw LogoError("no $close for the ${if (close == ']') '[' else '{'} here", open)
                if (parens > 0) throw LogoError("no ) for the ( here", openParen)
                break
            }
            val c = src[i]
            when {
                c == '\n' -> {
                    // A line goes on while a bracket is open, or when the next one starts with a list.
                    if (open == null && parens <= 0 && !nextLineIsList(out)) { newline(); break }
                    newline()
                }
                c.isWhitespace() -> i++
                c == ';' -> skipComment()
                c == '~' && restIsBlank() -> { while (i < src.length && src[i] != '\n') i++; if (i < src.length) newline() }
                c == '[' || c == '{' -> {
                    val p = here()
                    i++
                    val saved = parens
                    val inner = items(p, if (c == '[') ']' else '}')
                    parens = saved
                    out += if (c == '[') inner else LogoArray(inner.raw.toTypedArray())
                    places += p
                }
                c == ']' || c == '}' -> {
                    if (open == null || c != close) throw LogoError("unexpected '$c'", here())
                    i++
                    break
                }
                else -> {
                    val p = here()
                    val w = word()
                    places += p.copy(len = maxOf(1, i - lineStart - p.col))
                    // `007` and `1.50` stay words, so they print as they were written.
                    val n = logoParseNumber(w)
                    out += if (n != null && logoNumber(n) == w) n else w
                }
            }
        }
        return LogoList(out, places)
    }

    private fun nextLineIsList(soFar: List<Any>): Boolean {
        if (soFar.isEmpty()) return false
        var k = i + 1
        while (k < src.length && src[k].isWhitespace() && src[k] != '\n') k++
        return k < src.length && src[k] == '['
    }

    private fun restIsBlank(): Boolean {
        var k = i + 1
        while (k < src.length && src[k] != '\n') { if (src[k] == ';') return true; if (!src[k].isWhitespace()) return false; k++ }
        return true
    }

    private fun skipComment() { while (i < src.length && src[i] != '\n') i++ }

    private fun word(): String {
        val sb = StringBuilder()
        val quoted = src[i] == '"'
        while (i < src.length) {
            val c = src[i]
            if (c == '\\' && i + 1 < src.length && src[i + 1] != '\n') { sb.append(protect(src[i + 1])); i += 2; continue }
            if (c == '|') {
                val p = here()
                i++
                while (i < src.length && src[i] != '|') { if (src[i] == '\n') throw LogoError("no | to close the | here", p); sb.append(protect(src[i])); i++ }
                if (i >= src.length) throw LogoError("no | to close the | here", p)
                i++
                continue
            }
            if (c.isWhitespace() || c in "[]{};") break
            if (c == '(') { if (parens++ <= 0) openParen = here() }
            if (c == ')') parens--
            sb.append(c); i++
            if (quoted && c != '"' && i < src.length && src[i] == '~' && restIsBlank()) break
        }
        return sb.toString()
    }
}

// ---- parsing a list into instructions ----

/** What the parser needs to know about a procedure: how many inputs it takes. */
internal interface LogoArity { val min: Int; val usual: Int; /** -1: any number. */ val max: Int }

internal class LogoParser(private val list: LogoList, private val arity: (String) -> LogoArity?) {

    private class Tok(val kind: Kind, val text: String, val value: Any?, val place: LogoPlace?, val spaceBefore: Boolean = false, val spaceAfter: Boolean = false)
    private enum class Kind { CONST, VAR, NAME, OP, OPEN, CLOSE }

    private val toks = ArrayList<Tok>()
    private var i = 0
    private var gaveUp = false

    fun parse(): List<LogoExpr> {
        for (k in 0 until list.size) split(list.raw[k], list.places?.get(k))
        val out = ArrayList<LogoExpr>()
        while (i < toks.size && !gaveUp) {
            if (toks[i].kind == Kind.CLOSE) throw LogoError("unexpected ')'", toks[i].place)
            out += expression(0)
        }
        return out
    }

    private fun split(item: Any, place: LogoPlace?) {
        if (item !is String) { toks += Tok(Kind.CONST, "", item, place); return }
        var k = 0
        fun at(from: Int, to: Int) = place?.let { if (it.len >= item.length) LogoPlace(it.line, it.col + from, to - from) else it }
        fun isDelim(c: Char) = c in "()+-*/=<>"
        while (k < item.length) {
            val s = k
            val c = item[k]
            when {
                c == '"' -> {
                    k++
                    while (k < item.length && item[k] != '(' && item[k] != ')') k++
                    toks += Tok(Kind.CONST, "", unprotect(item.substring(s + 1, k)), at(s, k))
                }
                c == '(' || c == ')' -> { k++; toks += Tok(if (c == '(') Kind.OPEN else Kind.CLOSE, c.toString(), null, at(s, k)) }
                isDelim(c) -> {
                    k++
                    if (k < item.length && item.substring(s, k + 1) in setOf("<=", ">=", "<>")) k++
                    toks += Tok(Kind.OP, item.substring(s, k), null, at(s, k), spaceBefore = s == 0, spaceAfter = k == item.length)
                }
                else -> {
                    val number = if (c.isDigit() || c == '.') NUMBER_AT.matchAt(item, k)?.value?.takeIf { k + it.length == item.length || isDelim(item[k + it.length]) } else null
                    if (number != null) {
                        k += number.length
                        toks += Tok(Kind.CONST, "", number.toDouble(), at(s, k))
                    } else {
                        while (k < item.length && !isDelim(item[k])) k++
                        val w = unprotect(item.substring(s, k))
                        toks += if (c == ':') Tok(Kind.VAR, w.substring(1), null, at(s, k)) else Tok(Kind.NAME, w, null, at(s, k))
                    }
                }
            }
        }
    }

    private fun peekOp(): Tok? = toks.getOrNull(i)?.takeIf { it.kind == Kind.OP && !isUnaryMinus(it) }

    /** `3 -4` is two numbers and `3 - 4` or `3-4` is one difference: the spaces decide, as in Berkeley Logo. */
    private fun isUnaryMinus(t: Tok) = t.text == "-" && t.spaceBefore && !t.spaceAfter

    private fun expression(minPrec: Int): LogoExpr {
        var left = operand()
        while (!gaveUp) {
            val op = peekOp() ?: break
            val prec = PRECEDENCE.getValue(op.text)
            if (prec < minPrec) break
            i++
            if (i >= toks.size || toks[i].kind == Kind.CLOSE) throw LogoError("not enough inputs to ${op.text}", op.place)
            val right = expression(prec + 1)
            left = LogoCall(OPERATORS.getValue(op.text), op.text, listOf(left, right), op.place)
        }
        return left
    }

    private fun operand(): LogoExpr {
        val t = toks[i++]
        return when (t.kind) {
            Kind.CONST -> LogoConst(t.value!!, t.place)
            Kind.VAR -> LogoVar(t.text.lowercase(), t.text, t.place)
            Kind.OP -> {
                if (t.text != "-" || i >= toks.size) throw LogoError("not enough inputs to ${t.text}", t.place)
                val x = operand()
                if (x is LogoConst && x.value is Double) LogoConst(-x.value, t.place) else LogoCall("minus", "-", listOf(x), t.place)
            }
            Kind.OPEN -> parenthesized(t)
            Kind.CLOSE -> throw LogoError("unexpected ')'", t.place)
            Kind.NAME -> call(t)
        }
    }

    private fun closed(open: Tok, value: LogoExpr): LogoExpr {
        if (gaveUp) return value
        val t = toks.getOrNull(i) ?: throw LogoError("no ) for the ( here", open.place)
        if (t.kind != Kind.CLOSE) throw LogoError("too much inside ()'s", t.place)
        i++
        return value
    }

    private fun parenthesized(open: Tok): LogoExpr {
        val t = toks.getOrNull(i) ?: throw LogoError("no ) for the ( here", open.place)
        val infixNext = toks.getOrNull(i + 1)?.let { it.kind == Kind.OP && !isUnaryMinus(it) } == true
        val a = if (t.kind == Kind.NAME) arity(t.text.lowercase()) else null
        if (t.kind != Kind.NAME || infixNext || slotNumber(t.text) != null || a == null) return closed(open, expression(0))
        i++
        // `(sum 1 2 3)`: every expression up to the closing parenthesis is an input.
        val args = ArrayList<LogoExpr>()
        while (i < toks.size && toks[i].kind != Kind.CLOSE && !gaveUp) args += expression(0)
        if (!gaveUp) {
            if (args.size < a.min) throw LogoError("not enough inputs to ${t.text}", t.place)
            if (a.max >= 0 && args.size > a.max) throw LogoError("too much inside ()'s", args[a.max].place ?: t.place)
        }
        return closed(open, LogoCall(t.text.lowercase(), t.text, args, t.place))
    }

    private fun call(t: Tok): LogoExpr {
        val name = t.text.lowercase()
        slotNumber(name)?.let { return LogoCall("?", t.text, listOf(LogoConst(it.toDouble(), t.place)), t.place) }
        val a = arity(name)
        if (a == null) {
            // How the rest of the line reads depends on this procedure's inputs, so stop here; running it says so.
            gaveUp = true
            return LogoCall(name, t.text, emptyList(), t.place)
        }
        val args = ArrayList<LogoExpr>()
        while (args.size < a.usual) {
            if (gaveUp) return LogoCall(name, t.text, args, t.place)
            val next = toks.getOrNull(i)
            if (next == null || next.kind == Kind.CLOSE || (next.kind == Kind.OP && next.text != "-")) throw LogoError("not enough inputs to ${t.text}", t.place)
            args += expression(0)
        }
        // `if :a = 1 [this] [that]`: a second list cannot be a new instruction, so it is the other branch.
        if (name == "if" && !gaveUp && toks.getOrNull(i)?.let { it.kind == Kind.CONST && it.value is LogoList } == true) args += operand()
        return LogoCall(name, t.text, args, t.place)
    }

    private fun slotNumber(s: String): Int? = if (s.length > 1 && s[0] == '?') s.substring(1).toIntOrNull() else null

    private companion object {
        val NUMBER_AT = Regex("(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?")
        val PRECEDENCE = mapOf("=" to 1, "<" to 1, ">" to 1, "<=" to 1, ">=" to 1, "<>" to 1, "+" to 2, "-" to 2, "*" to 3, "/" to 3)
        val OPERATORS = mapOf("=" to "equalp", "<" to "lessp", ">" to "greaterp", "<=" to "lessequalp", ">=" to "greaterequalp",
            "<>" to "notequalp", "+" to "sum", "-" to "difference", "*" to "product", "/" to "quotient")
    }
}
