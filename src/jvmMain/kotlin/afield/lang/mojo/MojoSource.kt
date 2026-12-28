package afield.lang.mojo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * From a Mojo box's text to a module Mojo can compile, and from Mojo's diagnostics back to the box's lines.
 *
 * [MojoSource.translate] does the first. [MojoSource.exports] reads the `@export` functions a Kotlin
 * box can call. [MojoSource.parseDiagnostics] reads `mojo build --diagnostic-format json`.
 */

/** One `@export("name") def f(...) abi(.c) -> R` in a box: what Kotlin needs to call it. */
data class MojoExport(
    /** The exported symbol. */
    val symbol: String,
    /** The Mojo function's own name. */
    val function: String,
    /** Parameter types as written (`Int`, `Float32`, `Buffer`, ...). */
    val parameters: List<Pair<String, String>>,
    /** The return type as written, or `None`. */
    val returns: String,
    /** The box line (1-based) of the `def`. */
    val line: Int,
)

/** One compiler diagnostic, already moved onto the box's own lines. */
data class MojoDiagnostic(
    val kind: String,
    val message: String,
    /** The box line, 1-based, or -1 when it falls outside the box's text (the prelude, generated code). */
    val line: Int,
    val column: Int,
    val endColumn: Int,
)

/**
 * A translated box: [text] is the module; [lineMap] maps each module line (index 0 is line 1) to
 * the box line it came from, 0 for generated lines.
 */
class MojoModule(
    val text: String,
    val lineMap: IntArray,
    /** Whether the box defines `update` — Launch calls it every frame. */
    val hasUpdate: Boolean,
    /** Whether `update` takes the frame's `dt`. */
    val updateTakesDt: Boolean,
    /** The box's `@export` functions. */
    val exports: List<MojoExport>,
) {
    /** The box line that brings in GPU kernels (`from field_gpu import *`, or Modular's `max.gpu` itself), or -1. */
    val gpuImportLine: Int = text.split("\n").indexOfFirst { GPU_IMPORT.containsMatchIn(it) }.let { if (it < 0) -1 else boxLine(it + 1) }

    /** Whether the box has GPU kernels. */
    val usesGpu: Boolean = GPU_IMPORT.containsMatchIn(text)

    /** The box line for module line [moduleLine] (1-based), or -1. */
    fun boxLine(moduleLine: Int): Int = lineMap.getOrNull(moduleLine - 1)?.takeIf { it > 0 } ?: -1

    private companion object {
        val GPU_IMPORT = Regex("""^\s*(from|import)\s+(field_gpu|max\.gpu)\b""", RegexOption.MULTILINE)
    }
}

object MojoSource {

    /** What starts a top-level declaration; anything else at column 0 is a statement of the box's `main`. */
    private val DECLARATION = Regex(
        """^(def|fn|struct|trait|enum|union|comptime|alias|from|import|extension)\b|^@|^(\"\"\"|''')"""
    )

    private val UPDATE = Regex("""^def\s+update\s*\(([^)]*)\)""")
    private val MAIN = Regex("""^def\s+main\s*\(\s*\)""")
    private val EXPORT = Regex("""^@export\s*\(\s*"([A-Za-z_]\w*)"""")

    /** The names the generated code calls in the prelude, which `import *` does not bring in. */
    const val PRELUDE_IMPORTS = "from field import *\nfrom field import _field_attach, _report_error"

    /**
     * Translate [code], a box's text, into a module.
     *
     * A box's text is Mojo with one liberty: statements may stand at the top level, as in a Python
     * script or a notebook cell. Top-level declarations (`def`, `struct`, `from`, `comptime`,
     * decorators, ...) stay where they are; the statements, with the lines indented under them, go
     * in order into the body of a generated `def __field_main() raises`, so `var` at the top level
     * is local to the run. A `def` with a capture list (`def f[w: Int](i: Int) {var b}:`) closes over
     * those locals, so it goes into `main` with them. A box with no top-level statements that defines `main()` runs `main()`.
     *
     * The generated entry points are `field_run(table)` and, when the box defines `update`,
     * `field_update(table, dt)`; both report a raised error through the prelude and return 1.
     *
     * When [asExpression] is true, [code] is a selection: a single line that is not a declaration or
     * statement keyword is printed as a value. [context] then holds the rest of the box, whose
     * declarations the selection can call.
     */
    fun translate(code: String, asExpression: Boolean = false, context: String? = null): MojoModule {
        val out = ArrayList<String>()
        val map = ArrayList<Int>()
        fun emit(text: String, boxLine: Int) { out += text; map += boxLine }
        PRELUDE_IMPORTS.split("\n").forEach { emit(it, 0) }

        val ownLines = code.replace("\r\n", "\n").split("\n")
        val declarations = ArrayList<Pair<String, Int>>()
        val statements = ArrayList<Pair<String, Int>>()

        if (context != null) {
            // The rest of the box, for its declarations only; its lines are not the selection's.
            val (decls, _) = split(context.replace("\r\n", "\n").split("\n"))
            decls.forEach { (t, _) -> declarations += t to 0 }
        }
        val (decls, stmts) = split(ownLines)
        declarations += decls
        statements += stmts

        if (asExpression && stmts.size == 1 && decls.isEmpty() && looksLikeExpression(stmts[0].first)) {
            val (text, line) = stmts[0]
            statements.clear()
            statements += "print(${text.trim()})" to line
        }

        declarations.forEach { (t, l) -> emit(t, l) }

        val topLevel = declarations.map { it.first }
        val update = topLevel.firstNotNullOfOrNull { UPDATE.find(it) }
        val definesMain = topLevel.any { MAIN.containsMatchIn(it) }

        emit("def __field_main() raises:", 0)
        when {
            statements.isNotEmpty() -> statements.forEach { (t, l) -> emit(if (t.isBlank()) "" else "    $t", l) }
            definesMain && context == null -> emit("    main()", 0)
            else -> emit("    pass", 0)
        }
        emit("", 0)
        ENTRY_RUN.split("\n").forEach { emit(it, 0) }
        if (update != null && !asExpression) {
            val takesDt = update.groupValues[1].isNotBlank()
            ENTRY_UPDATE.replace("UPDATE_CALL", if (takesDt) "update(dt)" else "update()").split("\n").forEach { emit(it, 0) }
        }

        return MojoModule(
            text = out.joinToString("\n") + "\n",
            lineMap = map.toIntArray(),
            hasUpdate = update != null && !asExpression,
            updateTakesDt = update?.groupValues?.get(1)?.isNotBlank() == true,
            exports = if (asExpression) emptyList() else exports(code),
        )
    }

    private val ENTRY_RUN = """
        |@export("field_run")
        |def __field_run(table: Int) abi(.c) -> Int:
        |    _field_attach(table)
        |    try:
        |        __field_main()
        |        return 0
        |    except e:
        |        _report_error(String(e))
        |        return 1
        |""".trimMargin()

    private val ENTRY_UPDATE = """
        |@export("field_update")
        |def __field_update(table: Int, dt: Float64) abi(.c) -> Int:
        |    _field_attach(table)
        |    try:
        |        UPDATE_CALL
        |        return 0
        |    except e:
        |        _report_error(String(e))
        |        return 1
        |""".trimMargin()

    private val STATEMENT_KEYWORDS = setOf(
        "var", "for", "while", "if", "elif", "else", "try", "except", "finally", "with", "return",
        "raise", "pass", "break", "continue", "guard", "match", "case", "del", "assert",
    )

    private fun looksLikeExpression(line: String): Boolean {
        val t = line.trim()
        if (t.isEmpty() || t.endsWith(":")) return false
        val first = t.takeWhile { it.isLetterOrDigit() || it == '_' }
        if (first in STATEMENT_KEYWORDS) return false
        if (t.startsWith("print(")) return false
        // `x = 1` and `x += 1` are statements; `x == 1` is an expression.
        val assign = Regex("""^[A-Za-z_][\w.\[\]]*\s*([+\-*/%&|^@]|//|\*\*|<<|>>)?=(?!=)""")
        return !assign.containsMatchIn(t)
    }

    /**
     * Split [lines] into top-level declarations and statements, each with its 1-based line. A
     * top-level item owns every following line that is indented, blank, or inside an open bracket or
     * a triple-quoted string.
     */
    private fun split(lines: List<String>): Pair<List<Pair<String, Int>>, List<Pair<String, Int>>> {
        val decls = ArrayList<Pair<String, Int>>()
        val stmts = ArrayList<Pair<String, Int>>()
        var current: ArrayList<Pair<String, Int>>? = null
        var depth = 0
        var inTriple: String? = null
        // A decorator line belongs to the declaration below it.
        for ((i, line) in lines.withIndex()) {
            val n = i + 1
            val continuing = depth > 0 || inTriple != null
            val startsItem = !continuing && line.isNotBlank() && !line[0].isWhitespace() && !line.trimStart().startsWith("#")
            if (startsItem) {
                current = if (DECLARATION.containsMatchIn(line) && !capturesFromTheRun(lines, i)) decls else stmts
            } else if (current == null) {
                current = decls
            }
            current += line to n
            // Track brackets and triple-quoted strings so a multi-line call or docstring stays whole.
            var j = 0
            while (j < line.length) {
                if (inTriple != null) {
                    if (line.startsWith(inTriple, j)) { j += 3; inTriple = null; continue }
                    j++; continue
                }
                val c = line[j]
                when {
                    line.startsWith("\"\"\"", j) || line.startsWith("'''", j) -> { inTriple = line.substring(j, j + 3); j += 3; continue }
                    c == '#' -> break
                    c == '"' || c == '\'' -> {
                        j++
                        while (j < line.length && line[j] != c) { if (line[j] == '\\') j++; j++ }
                    }
                    c == '(' || c == '[' || c == '{' -> depth++
                    c == ')' || c == ']' || c == '}' -> depth = maxOf(0, depth - 1)
                }
                j++
            }
            // A comment or blank line at the top level between statements stays with the statements,
            // so the generated `main`'s indentation is not broken by a dedented comment.
        }
        // Blank and comment-only lines carried into decls are harmless; drop trailing ones from stmts.
        return decls to stmts
    }

    /** A `def` header with a capture list, `def f[w: Int](i: Int) {var b}:`. */
    private val CAPTURING_DEF = Regex("""^def\b[^#]*\)[^:#]*\{[^}]*\}""")

    /**
     * Whether the item starting at [index] is a nested function that captures the run's variables
     * — a `def` with a capture list, or decorators directly above one. It closes over top-level
     * `var`s, which live in the generated `main`, so it has to be defined there too.
     */
    private fun capturesFromTheRun(lines: List<String>, index: Int): Boolean {
        var k = index
        while (k < lines.size && lines[k].startsWith("@")) k++
        return k < lines.size && CAPTURING_DEF.containsMatchIn(lines[k])
    }

    /** The `@export("name") def f(a: T, ...) abi(.c) -> R:` functions in [code]. */
    fun exports(code: String): List<MojoExport> {
        val lines = code.replace("\r\n", "\n").split("\n")
        val found = ArrayList<MojoExport>()
        var i = 0
        while (i < lines.size) {
            val m = EXPORT.find(lines[i])
            if (m == null) { i++; continue }
            var j = i + 1
            while (j < lines.size && lines[j].trimStart().startsWith("@")) j++
            if (j >= lines.size || !lines[j].startsWith("def ")) { i = j; continue }
            // The signature can run over several lines: read to the `:` that closes it.
            val sig = StringBuilder()
            var k = j
            var depth = 0
            loop@ while (k < lines.size) {
                for (c in lines[k]) {
                    if (c == '(' || c == '[') depth++
                    if (c == ')' || c == ']') depth--
                    sig.append(c)
                    if (c == ':' && depth == 0 && sig.contains(")")) break@loop
                }
                sig.append(' ')
                k++
            }
            parseSignature(sig.toString())?.let { (name, params, ret) ->
                found += MojoExport(m.groupValues[1], name, params, ret, j + 1)
            }
            i = k + 1
        }
        return found
    }

    private fun parseSignature(sig: String): Triple<String, List<Pair<String, String>>, String>? {
        val name = Regex("""^def\s+([A-Za-z_]\w*)""").find(sig)?.groupValues?.get(1) ?: return null
        val open = sig.indexOf('(')
        var depth = 0
        var close = -1
        for (k in open until sig.length) {
            if (sig[k] == '(' || sig[k] == '[') depth++
            if (sig[k] == ')' || sig[k] == ']') { depth--; if (depth == 0) { close = k; break } }
        }
        if (open < 0 || close < 0) return null
        val params = splitTopLevel(sig.substring(open + 1, close)).mapNotNull { p ->
            val t = p.trim()
            if (t.isEmpty()) return@mapNotNull null
            val colon = t.indexOf(':')
            if (colon < 0) return@mapNotNull null
            t.substring(0, colon).trim().removePrefix("var ").removePrefix("mut ").trim() to
                t.substring(colon + 1).substringBefore('=').trim()
        }
        val ret = Regex("""->\s*([^:]+):\s*$""").find(sig.trim())?.groupValues?.get(1)?.trim() ?: "None"
        return Triple(name, params, ret)
    }

    private fun splitTopLevel(s: String): List<String> {
        val parts = ArrayList<String>()
        var depth = 0
        val cur = StringBuilder()
        for (c in s) {
            if (c == '(' || c == '[') depth++
            if (c == ')' || c == ']') depth--
            if (c == ',' && depth == 0) { parts += cur.toString(); cur.clear() } else cur.append(c)
        }
        parts += cur.toString()
        return parts
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * Read `mojo build --diagnostic-format json` output (one JSON object a line, other lines are
     * plain text) into diagnostics on [module]'s box lines. Diagnostics in another file — the
     * prelude — keep line -1 and say which file. `note` diagnostics are folded into the error before them.
     */
    fun parseDiagnostics(output: String, module: MojoModule, moduleFile: String): List<MojoDiagnostic> {
        val out = ArrayList<MojoDiagnostic>()
        for (raw in output.lineSequence()) {
            val line = raw.trim()
            if (!line.startsWith("{")) continue
            val obj = runCatching { json.parseToJsonElement(line).jsonObject }.getOrNull() ?: continue
            val kind = obj["kind"]?.jsonPrimitive?.contentOrNull ?: "error"
            val message = obj["message"]?.jsonPrimitive?.contentOrNull ?: continue
            val d = obj["diagnostic"] as? JsonObject
            val file = d?.get("file")?.jsonPrimitive?.contentOrNull
            val loc = d?.get("location") as? JsonObject
            val ml = loc?.get("line")?.jsonPrimitive?.intOrNull
            val col = loc?.get("column")?.jsonPrimitive?.intOrNull ?: -1
            val range = (d?.get("ranges") as? kotlinx.serialization.json.JsonArray)?.firstOrNull() as? JsonObject
            val endCol = range?.get("end")?.jsonPrimitive?.intOrNull ?: -1
            val inModule = file != null && (file == moduleFile || file.endsWith("/" + moduleFile.substringAfterLast('/')))
            val boxLine = if (inModule && ml != null) module.boxLine(ml) else -1
            val where = if (file != null && !inModule && ml != null) " (${file.substringAfterLast('/')}:$ml)" else ""
            if (kind == "note" && out.isNotEmpty()) {
                val last = out.removeAt(out.size - 1)
                out += last.copy(message = last.message + "\n  note: " + message + where)
                continue
            }
            if (message == "failed to parse the provided Mojo source module" && out.isNotEmpty()) continue
            out += MojoDiagnostic(kind, message + where, boxLine, col, endCol)
        }
        return out
    }
}
