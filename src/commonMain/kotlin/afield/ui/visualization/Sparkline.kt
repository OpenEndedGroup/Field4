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
 * `[sparkline: 40 bars]`, `[sparkline: line through 40 values]`. The chart's numbers are not in
 * its glyphs (only coarse heights are), so the description says what was drawn rather than
 * pretending to recover the values.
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
        out.append(if (lineGlyphs > n / 2) "[sparkline: line through ${n + 1} values]" else "[sparkline: $n bars]")
        i = j
    }
    return out.toString()
}
