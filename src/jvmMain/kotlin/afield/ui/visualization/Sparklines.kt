package afield.ui.visualization

import afield.document.graph.Marker
import afield.runtime.bytecode.StackAware
import afield.runtime.lifecycle.RateLimiter
import afield.ui.output.RawDecoration
import afield.ui.output.anchoredLocation
import afield.ui.output.decorationState
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Sparklines as text: [sparkline] turns numbers into a string that draws as a small chart wherever
 * Field sets text in Iosevka (`println` output, output panes, the editor, AI4's replies), and
 * [Marker.sparkline] keeps a rolling one at the end of the line of code that feeds it.
 *
 * The glyphs come from Field Spark, a small font that `tools/fonts/build_field_spark.py` generates
 * and `iosevka.css` registers inside the 'Iosevka Web' family for two Private Use Area blocks. The
 * string is ordinary text, so it can be printed, joined and copied; outside Field the codepoints
 * have no glyphs and show as boxes. Each glyph is half a character wide, so 40 values take 20
 * columns.
 */

/** How [sparkline] draws: a bar per value, or a line through the values. */
enum class SparkStyle { BARS, LINE }

internal const val SPARK_BAR_BASE = 0xE900
internal const val SPARK_BAR_LEVELS = 32
internal const val SPARK_GAP = SPARK_BAR_BASE + SPARK_BAR_LEVELS + 1
internal const val SPARK_LINE_BASE = 0xEA00
internal const val SPARK_LINE_LEVELS = 16

/**
 * [values] as a sparkline string: one bar per value, or with [SparkStyle.LINE] a line through
 * them (one glyph per step between values). The chart spans [min]..[max], by default the
 * smallest and largest of [values]. A null or non-finite value leaves a gap.
 *
 * ```kotlin
 * println(sparkline([3, 1, 4, 1, 5, 9, 2, 6, 5, 3, 5]))
 * ```
 */
fun sparkline(
    values: Iterable<Number?>,
    style: SparkStyle = SparkStyle.BARS,
    min: Number? = null,
    max: Number? = null
): String {
    val xs = values.map { it?.toDouble()?.takeIf { v -> v.isFinite() } }
    val finite = xs.filterNotNull()
    if (finite.isEmpty()) return String(Character.toChars(SPARK_GAP)).repeat(xs.size)
    val lo = min?.toDouble() ?: finite.min()
    val hi = max?.toDouble() ?: finite.max()
    fun level(v: Double, levels: Int): Int =
        if (hi <= lo) levels / 2 else (((v - lo) / (hi - lo)) * levels).roundToInt().coerceIn(0, levels)

    val out = StringBuilder()
    when (style) {
        SparkStyle.BARS -> for (x in xs) {
            out.appendCodePoint(if (x == null) SPARK_GAP else SPARK_BAR_BASE + level(x, SPARK_BAR_LEVELS))
        }
        SparkStyle.LINE -> {
            val top = SPARK_LINE_LEVELS - 1
            if (xs.size == 1) xs[0]!!.let { out.appendCodePoint(SPARK_LINE_BASE + (SPARK_LINE_LEVELS + 1) * level(it, top)) }
            for (i in 0 until xs.size - 1) {
                val a = xs[i]
                val b = xs[i + 1]
                out.appendCodePoint(
                    if (a == null || b == null) SPARK_GAP
                    else SPARK_LINE_BASE + SPARK_LINE_LEVELS * level(a, top) + level(b, top)
                )
            }
        }
    }
    return out.toString()
}

private class MarkerSparkState {
    val values = ArrayDeque<Double?>()
    val limiter = RateLimiter(15.0, 0.2)
}

/**
 * Add [value] to a rolling sparkline of the last [size] values and draw it after the end of the
 * line that called this, followed by the latest value. Returns [value].
 *
 * ```kotlin
 * var t = 0.0
 * loop {
 *     __m("wave").sparkline(sin(t) + 0.3 * sin(3.1 * t))
 *     t += 0.1
 *     frame()
 * }
 * ```
 *
 * The chart is drawn after the code, so the code does not move. It spans the range of the values
 * it currently holds unless [min] and [max] fix it.
 */
@StackAware
fun Marker.sparkline(
    value: Number,
    size: Int = 40,
    style: SparkStyle = SparkStyle.LINE,
    color: String = "#0af",
    min: Number? = null,
    max: Number? = null
): Double {
    val v = value.toDouble()
    val location = anchoredLocation(box, "sparkline", ".sparkline(", end = true, offset = 1)
    val state = properties.computeIfAbsent("__sparkline__") { MarkerSparkState() } as MarkerSparkState
    synchronized(state) {
        state.values.addLast(v.takeIf { it.isFinite() })
        while (state.values.size > size.coerceAtLeast(1)) state.values.removeFirst()
    }
    if (location == null) return v
    val line = box.code?.split("\n")?.getOrNull(location.line - 1) ?: return v
    val chart = synchronized(state) { sparkline(state.values.toList(), style, min, max) }
    val decoration = sparklineDecoration(name, location.line, line.length, chart, formatSparkValue(v), color)
    state.limiter.submit { box.decorationState["__sparkline__$name"] = decoration }
    return v
}

/** Take down the sparkline [Marker.sparkline] drew, and forget its values. */
fun Marker.clearSparkline() {
    (properties["__sparkline__"] as? MarkerSparkState)?.let { synchronized(it) { it.values.clear() } }
    box.decorationState.remove("__sparkline__$name")
}

internal fun formatSparkValue(v: Double): String = when {
    !v.isFinite() -> v.toString()
    v != 0.0 && (kotlin.math.abs(v) >= 1e5 || kotlin.math.abs(v) < 1e-3) -> String.format(Locale.ROOT, "%.2e", v)
    else -> String.format(Locale.ROOT, "%.3f", v).trimEnd('0').trimEnd('.')
}

/**
 * The decoration [Marker.sparkline] draws: [chart] and [label] after the last character of
 * line [line] ([lineLength] characters long), positioned so the line's own text does not move.
 */
internal fun sparklineDecoration(name: String, line: Int, lineLength: Int, chart: String, label: String, color: String): RawDecoration {
    val className = "spark_$name".map { if (it.isLetterOrDigit()) it else '_' }.joinToString("")
    val col = lineLength.coerceAtLeast(1)
    // The label is digits, signs and 'e'; the chart is Private Use Area characters. Neither can
    // carry a quote, which matters because the decoration payload is hand-built JSON.
    val text = "$chart $label".filter { it != '\'' && it != '"' && it != '\\' }
    val css = ".$className { position: relative; } " +
        ".$className::after { content: '$text'; position: absolute; left: 100%; margin-left: 2ch; " +
        "white-space: pre; color: $color; pointer-events: none; }"
    return RawDecoration(line, col, line, col + 1, className, mapOf(className to css))
}
