package afield.ui.visualization

import afield.document.graph.Marker
import afield.runtime.bytecode.StackAware
import afield.runtime.lifecycle.RateLimiter
import afield.ui.output.RawDecoration
import afield.ui.output.anchoredLocation
import afield.ui.output.decorationState
import afield.ui.output.describeMarker
import java.util.Locale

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
    describeMarker("sparkline") { synchronized(state) { sparklineNote(state.values.toList()) } }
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

/**
 * What a [Marker.sparkline] tells the agent: how many samples it holds, the latest, the range and the
 * trend, from the values themselves rather than the glyphs. Null once [Marker.clearSparkline] has
 * emptied it.
 */
internal fun sparklineNote(values: List<Double?>): String? {
    val xs = values.filterNotNull()
    if (xs.isEmpty()) return null
    return "sparkline: ${xs.size} sample" + (if (xs.size == 1) "" else "s") + ", latest ${formatSparkValue(xs.last())}" +
        (if (xs.size > 1) ", range ${formatSparkValue(xs.min())}..${formatSparkValue(xs.max())}, ${sparkTrend(xs)}" else "")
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
