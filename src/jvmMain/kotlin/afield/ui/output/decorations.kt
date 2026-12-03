@file:Suppress("MemberVisibilityCanBePrivate", "ReplaceJavaStaticMethodWithKotlinAnalog")

package afield.ui.output

import afield.app.protocol.handle
import afield.data.table.div
import afield.data.table.get
import afield.data.table.minus
import afield.data.table.plus
import afield.data.table.rem
import afield.data.table.times
import afield.document.graph.gather
import afield.document.graph.layers
import afield.document.graph.nested
import afield.runtime.execution.plus
import afield.runtime.lifecycle.frames
import afield.runtime.lifecycle.gather
import afield.runtime.lifecycle.map
import afield.runtime.lifecycle.plus
import afield.runtime.lifecycle.rem
import afield.ui.notation.Mark
import afield.ui.notation.double
import afield.ui.notation.notation
import afield.ui.notation.string
import afield.ui.notation.with
import afield.ui.visualization.chart
import afield.ui.visualization.flipbox
import afield.ui.visualization.table

import afield.app.protocol.Message
import afield.app.protocol.Set_string
import afield.app.protocol._send
import afield.app.protocol.computeIfAbsent
import afield.app.protocol.payload
import afield.app.protocol.put
import afield.app.server.sessions
import afield.audio.synth.*
import afield.document.graph.Box
import afield.document.graph.actionTable
import afield.document.graph.box
import afield.graphics.vulkan.*
import afield.media.stream.*
import afield.media.video.*
import afield.runtime.lifecycle.RateLimiter
import afield.runtime.lifecycle.end
import afield.runtime.lifecycle.inMain
import afield.runtime.lifecycle.then
import afield.ui.output.templates.filter
import afield.ui.visualization.h
import afield.runtime.bytecode.CallSites
import afield.runtime.bytecode.StackAware

import afield.app.diagnostics.logging.lprintln
import afield.document.properties.Delegation
import afield.document.graph.Marker
import afield.math.statistics.SummaryStats
import afield.math.statistics.SummaryStatsBuffer
import afield.math.statistics.SummaryStatsBox
import afield.math.statistics.summaryStatsBoxToHtml
import afield.ui.visualization.formatSparkValue
import afield.ui.visualization.sparkTrend
import kotlinx.coroutines.yield
import java.util.*
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Editor decorations driven from running code: [RawDecoration] marks a span of a box's source in
 * Monaco, and the `Marker` extensions here — [histogram], [history], [stats], [liveNumber], [toggle],
 * [beep], [bop] — attach live values and clickable widgets to the line that called them.
 */



/**
 * A single Monaco decoration payload for a box.
 *
 * Coordinates are 1-based line/column pairs. The decoration is applied on the client by the
 * `decorations.js` bridge, which expects a class name and optional CSS class definitions.
 *
 * If [clickCallback] is provided, a synthetic action id is generated and wired so Monaco can
 * dispatch a click on this decoration back to the server.
 */
data class RawDecoration(
    val lineStart: Int,
    val colStart: Int,
    val lineEnd: Int,
    val colEnd: Int,
    val classname: String,
    val classDef: Map<String, String> = emptyMap(),
    val clickCallback: (() -> Unit)? = null
) {
    /**
     * Convenience constructor that decorates exactly one character at [l].
     */
    constructor(
        l: Location, className: String, classDef: Map<String, String> = emptyMap(), clickCallback: (() -> Unit)? = null
    ) : this(
        l.line, l.col, l.line, l.col + 1, className, classDef, clickCallback
    )
}

/**
 * Serialized decoration payload cached on the box and pushed to clients.
 */
var Box.code_decorationState by Delegation<String>()
/**
 * Per-decoration callback table keyed by generated action ids.
 */
var Box.code_decorationCallbackTable by Delegation<MutableMap<String, () -> Unit>>(defaultValue = { HashMap() })
/**
 * High-level decoration state for a box.
 *
 * Whenever this map is read, it schedules a decoration update on the UI thread.
 */
val Box.decorationState by Delegation<MutableMap<String, RawDecoration>>(
    defaultValue = { mutableMapOf() },
    onGet = { inside, v ->
        inMain {
            yield()
            setDecorations(inside as Box, v.values.toList())
        }
 })

/*
need to gather this from a map and some fancy delegation tricks
 */
/**
 * Push a set of decorations for [box] to all active sessions.
 *
 * This:
 * 1. Flattens class definitions into a single CSS string.
 * 2. Registers click callbacks and maps them to action ids.
 * 3. Builds the inline decoration payload consumed by the JS bridge.
 *
 * Callers typically update [Box.decorationState] and let the delegate invoke this.
 */
@OptIn(ExperimentalUuidApi::class)
fun setDecorations(box: Box, decor: List<RawDecoration>) {

    box.code_decorationCallbackTable.clear()

    val defs = "\"definition\":\"" + decor.flatMap { it.classDef.entries }
        .associateBy { (key, value) -> key }.values.joinToString(separator = " ") { it.value } + "\""

    val callbacks = "\"callbacks\":{" + decor.mapNotNull {
        if (it.clickCallback != null) {
            val uid = Uuid.random().toString()
            box.code_decorationCallbackTable.put(uid, it.clickCallback)
            actionTable[uid] = { selected ->
                it.clickCallback()
            }
            it.classname to uid
        } else null
    }.joinToString(separator = ",") { "\"${it.first}\":\"${it.second}\"" } + "}"

    val inline =
        "\"inline\":[" + decor.joinToString(separator = ",") { "[${it.lineStart},${it.colStart},${it.lineEnd},${it.colEnd},\"${it.classname}\"]" } + "]"
    val r = "{${defs}, ${callbacks}, ${inline}}"


    val message = Message("set-string").payload(Set_string(box.id, "code_decorationState", r))
    box.inside.sessions.forEach { _send(it, message) }

    box.code_decorationState = r
}

/**
 * A precise source location inside a box property.
 *
 * The coordinates are 1-based and refer to the *current* code string in the box.
 */
data class Location(val inside: Box, val property: String, val line: Int, val col: Int)

/**
 * Where this marker's `__m("uid")` text is in its box's code, or, with [then], where [then] first
 * follows it (`.flipbox(`), positioned the way [locationForTextStringOnStack] positions its
 * `end = true, offset = 1` results. Null when the text is not in the code.
 *
 * The editor's "Insert Stack Mark" command (Cmd+Shift+.) inserts `__m("<fresh uid>")` at the
 * cursor and draws it as a single rune. The uid makes that text unique in the box, so it is a
 * firmer handle on the source than a stack trace: it survives edits above it, and it can be found
 * again with no box frame on the stack — from a click callback, say. Decorations that must redraw
 * on such an event (`flipbox`) anchor here.
 */
fun Marker.locationInSource(then: String? = null): Location? {
    val lines = box.code?.split("\n") ?: return null
    val mark = "__m(\"$name\")"
    lines.forEachIndexed { i, line ->
        val m = line.indexOf(mark)
        if (m < 0) return@forEachIndexed
        if (then == null) return Location(box, "code", i + 1, m)
        val t = line.indexOf(then, m + mark.length)
        return if (t < 0) null else Location(box, "code", i + 1, t + then.length + 1)
    }
    return null
}

/**
 * Update a map entry by computing or inserting a default, then applying [u].
 *
 * @return The updated value.
 */
fun <K, V> MutableMap<K, in V>.update(key: K, d: V, u: (V) -> V): V {
    @Suppress("UNCHECKED_CAST")
    val v = u(computeIfAbsent(key) { d } as V)
    put(key, v)
    return v
}

/**
 * Attach a clickable "toggle" decoration to the call site.
 *
 * The decoration is anchored to the `.toggle(` text in the current stack frame.
 * Clicking the decoration invokes [cb].
 */
@StackAware
fun Marker.toggle(cb: () -> Unit) {
    val location = anchoredLocation(this.box, "toggle", ".toggle(", end = true, offset = 1)
    if (location != null) this.box.decorationState.put(
        this.name + "toggle", RawDecoration(
            location, "toggle${this.name}", mapOf(
                "toggle${this.name}" to """
                .toggle${this.name} { border-bottom: 0px solid white; }
                .toggle${this.name}:before {content:'X'; color:white;position:relative; left:-0px; font-size:100%}
                .toggle${this.name}:hover::before {content:'X'; color:red;position:relative; left:-0px; font-size:100%}""".replace(
                    "\n", " "
                )
            ), clickCallback = {
                lprintln("info,decorations", "clicked ${this.name}")
                cb()
            })
    )
}

/**
 * Attach an alternating glyph decoration to the call site.
 *
 * Used as a lightweight "I was here" visual pulse when re-running code.
 */
@StackAware
fun Marker.beep(
    tick: Int = properties.update("beep", 0) { it + 1 }
) {
    val location = anchoredLocation(this.box, "beep", ".beep(", end = true, offset = 1)
    val color = if (tick % 2 == 0) "white" else "white"
    val glyph = if (tick % 2 == 0) "🞊" else "🞅"
    val q = tick % 2
    lprintln("debug,decorations", "$location -> ${q + 1}")
    if (location != null) this.box.decorationState.put(
        this.name + "_beep",
        RawDecoration(
            location,
            "d$q",
            mapOf("d$q" to ".d$q { border-bottom: 0px solid ${color};} .d${q}:before {content:'${glyph}'; color:${color};position:relative; left:-0px; font-size:100%}")
        ),
    )
}

/**
 * A string whose characters can carry glyphs drawn just above them in the editor.
 *
 * Made by [Marker.bop] from the string literal that follows the marker's `__m("…").bop(` text.
 * `bop(i)` puts a glyph above character `i` of that literal, so a step string can show which step
 * is playing:
 *
 * ```kotlin
 * val steps = __m("steps").bop("x . x x . x . .")
 * var step = 0
 * loop {
 *     steps.clear()
 *     steps.bop(step % steps.s.length)
 *     step++
 *     for (i in 0 until 10) frame()
 * }
 * ```
 *
 * The glyph is positioned over the character, so the text does not move. Each index keeps its own
 * glyph until [clear]. The marker's `__m("…")` text locates the string, so `bop` must be
 * written directly after it (`__m("steps").bop("…")`); otherwise nothing is drawn.
 */
class BoppableString(val s: String, val inside: Marker) : () -> String {
    /**
     * Draw a glyph above character [index] of the string: filled (🞊) or hollow (🞅), in [color].
     */
    fun bop(index: Int, color: String = "white", filled: Boolean = true) {
        val at = inside.locationInSource(then = ".bop(") ?: return
        val line = inside.box.code?.split("\n")?.getOrNull(at.line - 1) ?: return
        val textStart = bopTextColumn(line, at.col) ?: return
        val i = index.coerceIn(0, (s.length - 1).coerceAtLeast(0))
        inside.box.decorationState[bopKey(inside.name, index)] =
            bopGlyphDecoration(inside.name, at.line, textStart + i, index, color, filled)
        synchronized(bopped) { bopped.add(i) }
        inside.describeMarker("bop") { bopNote(s, synchronized(bopped) { bopped.toSortedSet() }) }
    }

    /** The indices that carry a glyph now, for the agent's note ([bopNote]). */
    private val bopped = mutableSetOf<Int>()

    /** Remove the glyph above [index], or every glyph this string has drawn. */
    fun clear(index: Int? = null) {
        val state = inside.box.decorationState
        if (index != null) state.remove(bopKey(inside.name, index))
        else state.keys.removeAll { it.startsWith(bopKey(inside.name, null)) }
        synchronized(bopped) { if (index != null) bopped.remove(index.coerceIn(0, (s.length - 1).coerceAtLeast(0))) else bopped.clear() }
    }

    override fun invoke(): String {
        return s
    }
}

/**
 * What a [BoppableString] tells the agent: the string, and which characters carry a glyph
 * (`"x . x x" with glyphs over index 2 ('x')`). Null when none does.
 */
internal fun bopNote(s: String, indices: Set<Int>): String? {
    if (indices.isEmpty()) return null
    val shown = indices.take(8).joinToString(", ") { i -> "$i" + (s.getOrNull(i)?.let { " '$it'" } ?: "") }
    val more = (indices.size - 8).takeIf { it > 0 }?.let { " and $it more" }.orEmpty()
    return "bop string \"${s.take(80)}\" (${s.length} characters): glyph over index " + shown + more
}

private fun bopKey(name: String, index: Int?) = "__bop__${name}__" + (index?.toString() ?: "")

/**
 * The 1-based column of the first character inside the string literal that starts at [col]
 * (1-based) on [line], skipping spaces and the opening `"` or `"""`. Null when no literal starts
 * there.
 */
internal fun bopTextColumn(line: String, col: Int): Int? {
    var i = col - 1
    while (i < line.length && line[i] == ' ') i++
    return when {
        line.startsWith("\"\"\"", i) -> i + 3 + 1
        line.startsWith("\"", i) -> i + 1 + 1
        else -> null
    }
}

/**
 * The decoration [BoppableString.bop] draws: one character at ([line], [col]) carrying a glyph
 * positioned above it, so it takes no space in the line.
 */
internal fun bopGlyphDecoration(name: String, line: Int, col: Int, index: Int, color: String, filled: Boolean): RawDecoration {
    val glyph = if (filled) "🞊" else "🞅"
    val className = "bop_${index}_$name".map { if (it.isLetterOrDigit()) it else '_' }.joinToString("")
    val css = ".$className { position: relative; } " +
        ".$className::before { content: '$glyph'; position: absolute; left: 50%; top: -0.7em; " +
        "transform: translateX(-50%); font-size: 65%; line-height: 1; color: $color; pointer-events: none; }"
    return RawDecoration(line, col, line, col + 1, className, mapOf(className to css))
}

/**
 * A [BoppableString] for [text], which must be the string literal written directly after this
 * marker's `__m("…")` text: `__m("steps").bop("x . x x")`.
 */
fun Marker.bop(
    text: String
): BoppableString {
    return BoppableString(text, this)
}


/**
 * Minimal rolling history for histogram and time-series sketches.
 *
 * The class also rate-limits SVG output to avoid flooding the editor output.
 */
class LittleHistory {
    private val buffer = SummaryStatsBuffer(maxSize = 100)
    private var previousHistogramStats: SummaryStats? = null
    private var previousHistoryStats: SummaryStats? = null
    private var previousSummary: SummaryStatsBox? = null

    var outputRateLimiter = RateLimiter(10.0, 0.2)
    /**
     * Append a value and cap history length.
     */
    fun add(v: Number?, size: Int = 100) = buffer.setWindow(size).add(v)

    /**
     * Render a histogram SVG for the current history.
     */
    fun histogram(): String {
        val current = buffer.snapshot()
        val html = buffer.histogramSvg(
            previousStats = previousHistogramStats,
            widthPx = 480,
            heightPx = 100,
            padTop = 20,
            padBottom = 15,
            decimals = 2
        )
        previousHistogramStats = current
        return html
    }

    /**
     * Render a line chart SVG for the current history.
     */
    fun history(): String {
        val current = buffer.snapshot()
        val html = buffer.seriesSvg(
            previousStats = previousHistoryStats,
            widthPx = 480,
            heightPx = 100,
            padTop = 20,
            padLeft = 50,
            padRight = 80,
            padBottom = 15,
            decimals = 2
        )
        previousHistoryStats = current
        return html
    }

    /**
     * What the panel of [kind] (`histogram`, `history` or `stats`) tells the agent, from the same
     * values it draws: null while the window is empty.
     */
    internal fun note(kind: String): String? {
        val xs = buffer.values()
        if (xs.isEmpty()) return null
        val n = "${xs.size} sample" + if (xs.size == 1) "" else "s"
        val range = "range ${formatSparkValue(xs.min())}..${formatSparkValue(xs.max())}"
        return when (kind) {
            "histogram" -> {
                val h = buffer.histogram()
                val mode = h.modeBin
                val skew = buffer.snapshot().skewness
                val shape = when {
                    xs.size < 3 || !skew.isFinite() -> null
                    skew > 0.5 -> "skewed right"
                    skew < -0.5 -> "skewed left"
                    else -> "roughly symmetric"
                }
                "histogram: $n in ${h.bins.size} bin" + (if (h.bins.size == 1) "" else "s") + ", $range" +
                    (mode?.let { ", mode ${formatSparkValue(it.start)}..${formatSparkValue(it.end)} (${it.count})" } ?: "") +
                    ", median ${formatSparkValue(h.median)}" + (shape?.let { ", $it" } ?: "")
            }
            "history" -> "history: $n, latest ${formatSparkValue(xs.last())}, $range, ${sparkTrend(xs)}"
            else -> {
                val s = buffer.snapshot()
                "stats: $n, mean ${formatSparkValue(s.mean)}, sd ${formatSparkValue(s.sampleStdDev)}, median ${formatSparkValue(s.median)}, $range"
            }
        }
    }

    /**
     * Render a summary statistics panel (metrics + histogram + series).
     */
    fun stats(): String {
        val current = buffer.summaryBox()
        val html = summaryStatsBoxToHtml(
            summary = current,
            previousSummary = previousSummary,
            widthPx = 480,
            chartHeightPx = 100,
            decimals = 2
        )
        previousSummary = current
        return html
    }
}

private fun Marker.summaryBuffer(): LittleHistory =
    this.properties.computeIfAbsent("__histogram__") { LittleHistory() } as LittleHistory


/**
 * Track a rolling histogram and emit it into the editor output.
 *
 * The call site is used as the output anchor, so the histogram appears next to the code line.
 */
@StackAware
fun <T> Marker.histogram(value: T, dur: Int = 100): T {
    val location = anchoredLocation(this.box, "histogram", "histogram", end = true, offset = 1)
    val h = summaryBuffer()
    h.add(value as? Number, size = dur)
    describeMarker("histogram") { h.note("histogram") }
    h.outputRateLimiter {
        location?.let { this.box._printHere(it.line, h.histogram()) }
    }
    return value
}

/**
 * Track a rolling time series and emit it into the editor output.
 *
 * The call site is used as the output anchor, so the chart appears next to the code line.
 */
@StackAware
fun <T> Marker.history(value: T, dur: Int = 100): T {
    val location = anchoredLocation(this.box, "history", "history", end = true, offset = 1)
    val h = summaryBuffer() // intentional shared state
    h.add(value as? Number, size = dur)
    describeMarker("history") { h.note("history") }
    h.outputRateLimiter {
        location?.let { this.box._printHere(it.line, h.history()) }
    }
    return value
}

/**
 * Track rolling summary stats and emit a compact summary panel next to the call site.
 */
@StackAware
fun <T> Marker.stats(value: T, dur: Int = 100): T {
    val location = anchoredLocation(this.box, "stats", "stats", end = true, offset = 1)
    val h = summaryBuffer()
    h.add(value as? Number, size = dur)
    describeMarker("stats") { h.note("stats") }
    h.outputRateLimiter {
        location?.let { this.box._printHere(it.line, h.stats()) }
    }
    return value
}


/**
 * Where the [StackAware] helper [name] was called from in [box]'s code: from the call-site slot box
 * bytecode armed for this call ([CallSites.take]), else by searching the stack
 * ([locationForTextStringOnStack]) for callers the anchor pass did not rewrite (library helpers,
 * Python, the pass switched off, a line edited since it was compiled). Both position the column the
 * same way: at [code]'s occurrence on the line, past its end when [end], plus [offset].
 *
 * Call it first thing in the helper: it also clears the slot.
 */
fun anchoredLocation(box: Box?, name: String, code: String, end: Boolean = true, offset: Int = 1): Location? =
    CallSites.take(box, name, code, end, offset) ?: locationForTextStringOnStack(code, box, end = end, offset = offset)

/**
 * Locate the call site of [code] inside a box's current source text.
 *
 * This inspects the stack trace, filters to frames belonging to [box], and then searches
 * the corresponding source line for [code]. It returns a [Location] pointing to the match.
 *
 * @param code The snippet to search for (e.g. ".liveNumber(").
 * @param box The box whose source should be searched.
 * @param st Stack trace to inspect (defaults to current stack).
 * @param end If true, the returned column points to the end of the match.
 * @param offset Additional column offset applied after [end].
 */
fun locationForTextStringOnStack(
    code: String,
    box: Box? = null,
    st: Array<StackTraceElement> = Exception().stackTrace,
    end: Boolean = false,
    offset: Int = 0
): Location? {
    val found = st.filter {
        val inside = if (box != null) (it.fileName?.contains(box.id) ?: false) else false
        if (box != null && inside) {
            true
        } else {
            false
        }
    }
    // `firstNotNullOfOrNull`, not `firstNotNullOf`: the function is declared to return `Location?`
    // and every caller null-checks, but `firstNotNullOf` *throws* NoSuchElementException when the
    // anchor text is not on any frame of the box's own code. That happens whenever the call is made
    // from a library helper rather than written literally in the box — `chords("c'maj7")` calling
    // `pat(...)` internally hit it, and so would `Marker.toggle` invoked from a helper function.
    return found.firstNotNullOfOrNull {
        val ln = it.lineNumber
        // A native, synthetic or otherwise line-less frame reports a *non-positive* line number, and
        // `drop(ln - 1)` throws IllegalArgumentException on it rather than returning null. The whole
        // contract of this helper is "a source hint, or null", so throwing from it turns a missing
        // hint into a failed call several layers up: `pat("0 1 2 3")` evaluated inside a box died
        // here with "Requested element count -2 is less than zero", and RectSL's bare-string pattern
        // coercion — which asks `pat` whether a string is a rhythm at all — swallowed that into "a
        // String is read as mini-notation only when it contains numbers", about a string made
        // entirely of numbers.
        if (ln <= 0) return@firstNotNullOfOrNull null
        val lines = box?.code?.split("\n")
        val index = lines?.drop(ln - 1)?.indexOfFirst { it.contains(code) }
        if (index != null && index != -1) {
            Location(
                box,
                "code",
                index + (ln - 1) + 1,
                lines[index + ln - 1].indexOf(code) + (if (end) code.length else 0) + offset
            )
        } else null
    }
}

/**
 * Returns a "live number" - a number that is read directly from the source code at this marker's location.
 * When the source code changes, the returned value changes immediately without recompilation or reevaluation.
 *
 * The function stores the last successfully extracted value in the marker's properties. If extraction fails
 * (e.g., during editing or if the source is temporarily invalid), it returns the stored value instead of
 * the default. This provides stability during interactive editing.
 *
 * **Important**: The argument must be a literal numeric value (e.g., `10.0`, `42`, `1e-5`).
 * Expressions like `1 + 2`, `Math.PI`, or variable references are not supported and will cause
 * the function to return the stored value (or defaultValue on first call).
 *
 * Usage example:
 * ```
 * val m = __m("myMarker")
 * val speed = m.liveNumber(10.0)  // Initially returns 10.0
 * // When user changes "10.0" to "20.0" in the code editor, next call returns 20.0 without recompilation
 * // If editing causes temporary parse failure, returns the last known value (20.0) until editing is complete
 * ```
 *
 * @param defaultValue The initial value to use on first call if source cannot be found or parsed
 * @return The numeric value extracted from the source code, or the last known good value if extraction fails
 */
@StackAware
fun Marker.liveNumber(defaultValue: Number = 0.0): Double {
    // Find the location where liveNumber was called in the source code
    val location = anchoredLocation(this.box, "liveNumber", ".liveNumber(", end = true, offset = 0)

    // Create a unique key for this specific liveNumber call based on its location
    // This allows multiple liveNumber calls on the same marker to maintain separate cached values
    val cacheKey = if (location != null) {
        "__liveNumber__${location.line}:${location.col}__"
    } else {
        "__liveNumber__default__"
    }

    // Get or initialize the cached previous value from the marker's properties
    // Use safe cast to handle potential type mismatches in the properties map
    val cachedValue = (this.properties.computeIfAbsent(cacheKey) {
        defaultValue.toDouble()
    } as? Double) ?: defaultValue.toDouble()

    val errorKey = "${cacheKey}__error__"
    val errorClass = "liveNumberError"
    val errorCss = """
        .${errorClass} {
            color: #ff6b6b;
            background: rgba(255, 80, 80, 0.18);
            border-bottom: 1px solid rgba(255, 80, 80, 0.95);
        }
    """.trimIndent().replace("\n", " ")

    fun clearLiveNumberError() {
        this.box.decorationState.remove(errorKey)
    }

    fun setLiveNumberError(lineNumber: Int, startPos: Int, endPos: Int, lineText: String) {
        var startCol = startPos + 1
        var endCol = endPos + 1
        if (endCol <= startCol) {
            if (startPos < lineText.length) {
                endCol = startCol + 1
            } else {
                return
            }
        }
        this.box.decorationState[errorKey] = RawDecoration(
            lineNumber,
            startCol,
            lineNumber,
            endCol,
            errorClass,
            mapOf(errorClass to errorCss)
        )
    }

    if (location == null) {
        lprintln("warn,decorations", "liveNumber: Could not find location for marker ${this.name}, using cached value: $cachedValue")
        clearLiveNumberError()
        return cachedValue
    }

    // Get the source code and split it into lines
    val lines = this.box.code?.split("\n") ?: return cachedValue

    // Get the line where liveNumber is called
    val lineIndex = location.line - 1
    if (lineIndex < 0 || lineIndex >= lines.size) {
        lprintln("warn,decorations", "liveNumber: Line index out of bounds: $lineIndex, using cached value: $cachedValue")
        clearLiveNumberError()
        return cachedValue
    }

    val line = lines[lineIndex]

    // Use the column information from location to find the exact position
    // location.col points to just after ".liveNumber(" due to end=true in locationForTextStringOnStack
    val startPos = location.col

    // Verify we're at the expected position (column is 0-based)
    if (startPos < 0 || startPos > line.length) {
        lprintln("warn,decorations", "liveNumber: Column position out of bounds: ${location.col}, using cached value: $cachedValue")
        clearLiveNumberError()
        return cachedValue
    }

    var endPos = startPos
    var parenDepth = 1

    // Find the matching closing parenthesis, handling nested parentheses
    while (endPos < line.length && parenDepth > 0) {
        when (line[endPos]) {
            '(' -> parenDepth++
            ')' -> parenDepth--
        }
        if (parenDepth > 0) endPos++
    }

    if (parenDepth != 0) {
        lprintln("warn,decorations", "liveNumber: Could not find matching closing parenthesis, using cached value: $cachedValue")
        setLiveNumberError(location.line, startPos, endPos, line)
        return cachedValue
    }

    // Extract the argument text and trim whitespace
    val argText = line.substring(startPos, endPos).trim()

    // If argument is empty, return cached value
    if (argText.isEmpty()) {
        setLiveNumberError(location.line, startPos, endPos, line)
        return cachedValue
    }

    // Try to parse the argument as a double
    // This handles integers, floats, and scientific notation (e.g., 1.0, 42, 1e-5)
    val parsedValue = argText.toDoubleOrNull()
    if (parsedValue == null) {
        lprintln("warn,decorations", "liveNumber: Could not parse argument as number: '$argText' - only literal numeric values are supported, using cached value: $cachedValue")
        setLiveNumberError(location.line, startPos, endPos, line)
        return cachedValue
    }

    // Store the successfully parsed value for future use
    this.properties[cacheKey] = parsedValue
    clearLiveNumberError()

    lprintln("debug,decorations", "liveNumber: Extracted value $parsedValue from source (marker: ${this.name})")
    return parsedValue
}
