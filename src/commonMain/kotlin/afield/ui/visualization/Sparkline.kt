package afield.ui.visualization

import kotlin.math.roundToInt

/**
 * Sparklines as text, shared by the JVM and the browser: [sparkline] maps numbers onto the
 * codepoints of Field Spark, the small font `tools/fonts/build_field_spark.py` generates and
 * `iosevka.css` registers inside the 'Iosevka Web' family. The string draws as a chart wherever
 * Field sets text in Iosevka. Every codepoint is in the Basic Multilingual Plane, one `Char` each.
 *
 * A model reading text cannot see the chart, so text bound for one goes through
 * [sparklinesAsText] first. The plain-JS twin for pages that do not load Kotlin is
 * `src/commonMain/resources/sparkline.js`; `SparklinesTest` holds both to the generator's constants.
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
    if (finite.isEmpty()) return SPARK_GAP.toChar().toString().repeat(xs.size)
    val lo = min?.toDouble() ?: finite.min()
    val hi = max?.toDouble() ?: finite.max()
    fun level(v: Double, levels: Int): Int =
        if (hi <= lo) levels / 2 else (((v - lo) / (hi - lo)) * levels).roundToInt().coerceIn(0, levels)

    val out = StringBuilder()
    fun put(codepoint: Int) {
        out.append(codepoint.toChar())
    }
    when (style) {
        SparkStyle.BARS -> for (x in xs) put(if (x == null) SPARK_GAP else SPARK_BAR_BASE + level(x, SPARK_BAR_LEVELS))
        SparkStyle.LINE -> {
            val top = SPARK_LINE_LEVELS - 1
            if (xs.size == 1) put(SPARK_LINE_BASE + (SPARK_LINE_LEVELS + 1) * level(xs[0]!!, top))
            for (i in 0 until xs.size - 1) {
                val a = xs[i]
                val b = xs[i + 1]
                put(if (a == null || b == null) SPARK_GAP else SPARK_LINE_BASE + SPARK_LINE_LEVELS * level(a, top) + level(b, top))
            }
        }
    }
    return out.toString()
}

/** Whether [c] is one of Field Spark's sparkline characters. */
fun isSparkChar(c: Char): Boolean =
    c.code in SPARK_BAR_BASE..SPARK_GAP || c.code in SPARK_LINE_BASE until SPARK_LINE_BASE + SPARK_LINE_LEVELS * SPARK_LINE_LEVELS

/**
 * [text] with each run of sparkline characters replaced by a plain description a model can read:
 * `[sparkline: 40 bars, shape 0 1 3 5 8 9 9 7 4 2, rising then falling, latest 0.2 of its range]`.
 * The glyphs hold only heights relative to the chart's own range (33 for a bar, 16 for a line), not
 * the numbers, so the description gives those heights, from 0 (the chart's floor) to 9 (its top),
 * sampled down to [SHAPE_POINTS] points, and the trend they make.
 */
fun sparklinesAsText(text: String): String {
    if (text.none(::isSparkChar)) return text
    val out = StringBuilder()
    var i = 0
    while (i < text.length) {
        if (!isSparkChar(text[i])) {
            out.append(text[i++])
            continue
        }
        var j = i
        var lineGlyphs = 0
        while (j < text.length && isSparkChar(text[j])) {
            if (text[j].code >= SPARK_LINE_BASE) lineGlyphs++
            j++
        }
        val n = j - i
        val run = text.substring(i, j)
        val isLine = lineGlyphs > n / 2
        val head = if (isLine) "line through ${n + 1} values" else "$n bars"
        val shape = describeShape(sparkLevels(run))
        out.append("[sparkline: ").append(head).append(if (shape.isEmpty()) "" else ", $shape").append(']')
        i = j
    }
    return out.toString()
}

/**
 * The heights a run of sparkline glyphs draws, each 0..1 of the chart's range, or null for a gap: one
 * per bar, or one per value a line passes through.
 */
fun sparkLevels(run: String): List<Double?> {
    val out = mutableListOf<Double?>()
    var lastWasLine = false
    for (c in run) {
        val code = c.code
        when {
            code in SPARK_BAR_BASE..SPARK_BAR_BASE + SPARK_BAR_LEVELS -> { out += (code - SPARK_BAR_BASE).toDouble() / SPARK_BAR_LEVELS; lastWasLine = false }
            code in SPARK_LINE_BASE until SPARK_LINE_BASE + SPARK_LINE_LEVELS * SPARK_LINE_LEVELS -> {
                val a = (code - SPARK_LINE_BASE) / SPARK_LINE_LEVELS
                val b = (code - SPARK_LINE_BASE) % SPARK_LINE_LEVELS
                val top = (SPARK_LINE_LEVELS - 1).toDouble()
                if (!lastWasLine) out += a / top
                out += b / top
                lastWasLine = true
            }
            else -> { out += null; lastWasLine = false }
        }
    }
    return out
}

/** How many points [describeShape] samples a chart down to. */
const val SHAPE_POINTS = 10

/**
 * [levels] (each 0..1, null for a gap) as words: `shape 0 2 5 9 …` on a 0–9 scale, the trend, and the
 * latest level. Empty when there is nothing finite.
 */
fun describeShape(levels: List<Double?>): String {
    val xs = levels.filterNotNull()
    if (xs.isEmpty()) return ""
    val k = minOf(SHAPE_POINTS, xs.size)
    val shape = (0 until k).map { p ->
        val from = p * xs.size / k
        val to = ((p + 1) * xs.size / k).coerceAtLeast(from + 1)
        xs.subList(from, to).average()
    }
    val digits = shape.joinToString(" ") { (it * 9).roundToInt().coerceIn(0, 9).toString() }
    return "shape $digits, ${sparkTrend(xs)}, latest ${roundTo2(xs.last())} of its range"
}

/**
 * The trend of [xs] in words: `rising`, `falling`, `flat`, `rising then falling`, `falling then
 * rising`, or `oscillating` when it turns more than twice.
 */
fun sparkTrend(xs: List<Double>): String {
    if (xs.size < 2) return "flat"
    val lo = xs.min()
    val hi = xs.max()
    val span = hi - lo
    if (span <= 1e-12) return "flat"
    val tolerance = 0.15 * span
    // Turning points of the series, ignoring wiggles smaller than the tolerance.
    val moves = mutableListOf<Int>()
    var anchor = xs[0]
    for (x in xs.drop(1)) {
        val d = x - anchor
        if (kotlin.math.abs(d) < tolerance) continue
        val dir = if (d > 0) 1 else -1
        if (moves.lastOrNull() != dir) moves += dir
        anchor = x
    }
    return when {
        moves.isEmpty() -> "flat"
        moves.size == 1 -> if (moves[0] > 0) "rising" else "falling"
        moves.size == 2 -> if (moves[0] > 0) "rising then falling" else "falling then rising"
        else -> "oscillating (${moves.size - 1} turns)"
    }
}

private fun roundTo2(v: Double): String {
    val r = (v * 100).roundToInt() / 100.0
    return if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
}
