package afield.ui.visualization

import afield.ai.conversation.aiChatHistoryHtml
import afield.runtime.lifecycle.binMaxMs
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `sparkline` maps numbers onto Field Spark's codepoints, which `tools/fonts/build_field_spark.py`
 * generates. These pin the mapping, and check the codepoints against the generator's own constants:
 * a drift between the two would draw the wrong heights, or boxes, with nothing else noticing.
 */
class SparklinesTest {

    private fun String.codePointList() = codePoints().toArray().toList()

    @Test
    fun `bars span the values from the floor to the full height`() {
        val cps = sparkline(listOf(0, 5, 10)).codePointList()
        assertEquals(listOf(SPARK_BAR_BASE, SPARK_BAR_BASE + 16, SPARK_BAR_BASE + 32), cps)
        // Fixed bounds clamp what lies outside them.
        assertEquals(SPARK_BAR_BASE + 32, sparkline(listOf(50), min = 0, max = 10).codePointAt(0))
        // A flat series sits at mid height instead of dividing by zero.
        assertEquals(listOf(SPARK_BAR_BASE + 16, SPARK_BAR_BASE + 16), sparkline(listOf(3, 3)).codePointList())
    }

    @Test
    fun `missing values leave gaps`() {
        assertEquals(listOf(SPARK_BAR_BASE, SPARK_GAP, SPARK_BAR_BASE + 32), sparkline(listOf(0, null, 1)).codePointList())
        assertEquals(SPARK_GAP, sparkline(listOf(0.0, Double.NaN, 1.0)).codePointList()[1])
        assertEquals(listOf(SPARK_GAP, SPARK_GAP), sparkline(listOf(null, null)).codePointList())
    }

    @Test
    fun `a line has one segment per step and each starts where the last ended`() {
        val cps = sparkline(listOf(0, 15, 5, 5), SparkStyle.LINE).codePointList()
        assertEquals(3, cps.size)
        val pairs = cps.map { (it - SPARK_LINE_BASE) / SPARK_LINE_LEVELS to (it - SPARK_LINE_BASE) % SPARK_LINE_LEVELS }
        assertEquals(listOf(0 to 15, 15 to 5, 5 to 5), pairs)
        assertEquals(1, sparkline(listOf(7), SparkStyle.LINE).codePointList().size, "one value draws one flat segment")
    }

    @Test
    fun `the codepoints are the ones the font generator makes`() {
        val script = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "tools/fonts/build_field_spark.py") }.first { it.exists() }.readText()
        fun constant(name: String) = Regex("^$name = (\\w+)", RegexOption.MULTILINE).find(script)!!.groupValues[1].let {
            if (it.startsWith("0x")) it.removePrefix("0x").toInt(16) else it.toInt()
        }
        assertEquals(constant("BAR_BASE"), SPARK_BAR_BASE)
        assertEquals(constant("BAR_LEVELS"), SPARK_BAR_LEVELS)
        assertEquals(constant("LINE_BASE"), SPARK_LINE_BASE)
        assertEquals(constant("LINE_LEVELS"), SPARK_LINE_LEVELS)
        assertTrue("GAP = BAR_BASE + BAR_LEVELS + 1" in script)
    }

    @Test
    fun `the editor chart is drawn after the line and carries no quotes`() {
        val d = sparklineDecoration("wave", line = 3, lineLength = 24, chart = sparkline(listOf(1, 2, 3)), label = "0.42", color = "#0af")
        assertEquals(listOf(3, 24, 3, 25), listOf(d.lineStart, d.colStart, d.lineEnd, d.colEnd))
        val css = d.classDef.getValue(d.classname)
        assertTrue("::after" in css && "position: absolute" in css && "0.42" in css, css)
        assertTrue('"' !in css)
        assertEquals("0.42", formatSparkValue(0.42))
        assertEquals("-3", formatSparkValue(-3.0))
        assertEquals("1.23e+06", formatSparkValue(1_234_567.0))
    }

    @Test
    fun `a model reads a sparkline as a description, not as glyphs`() {
        val bars = sparkline((1..40).toList())
        val line = sparkline((1..40).toList(), SparkStyle.LINE)
        assertEquals("cpu [sparkline: 40 bars, shape 0 1 2 3 4 5 6 7 8 9, rising, latest 1 of its range] ok", sparklinesAsText("cpu $bars ok"))
        assertEquals("[sparkline: line through 40 values, shape 0 1 2 3 4 5 6 7 8 9, rising, latest 1 of its range]", sparklinesAsText(line))
        // The glyphs decode back to their heights: a hump reads as one.
        val hump = sparkline(listOf(0, 2, 5, 9, 10, 9, 5, 2, 0))
        assertEquals("[sparkline: 9 bars, shape 0 2 5 8 9 8 5 2 0, rising then falling, latest 0 of its range]", sparklinesAsText(hump))
        assertEquals(listOf(0.0, 8.0 / 15, 1.0), sparkLevels(sparkline(listOf(0, 1, 2), SparkStyle.LINE)))
        assertEquals("plain text", sparklinesAsText("plain text"))
        assertTrue(sparklinesAsText("$bars\n$line").none(::isSparkChar))
    }

    @Test
    fun `the JavaScript twin uses the generator's codepoints`() {
        val js = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "src/commonMain/resources/sparkline.js") }.first { it.exists() }.readText()
        fun constant(name: String) = Regex("export const $name = (\\w+);").find(js)!!.groupValues[1].let {
            if (it.startsWith("0x")) it.removePrefix("0x").toInt(16) else it.toInt()
        }
        assertEquals(SPARK_BAR_BASE, constant("SPARK_BAR_BASE"))
        assertEquals(SPARK_BAR_LEVELS, constant("SPARK_BAR_LEVELS"))
        assertEquals(SPARK_LINE_BASE, constant("SPARK_LINE_BASE"))
        assertEquals(SPARK_LINE_LEVELS, constant("SPARK_LINE_LEVELS"))
        assertTrue("export const SPARK_GAP = SPARK_BAR_BASE + SPARK_BAR_LEVELS + 1;" in js)
    }

    @Test
    fun `the runloop's recent history keeps each slice's worst tick, in time order`() {
        val ns = LongArray(96) { 1_000_000L }.also { it[10] = 20_000_000L; it[95] = 5_000_000L }
        val bins = binMaxMs(ns, 48)
        assertEquals(48, bins.size)
        assertEquals(20.0, bins[5])
        assertEquals(5.0, bins.last())
        assertEquals(1.0, bins[20])
        assertEquals(listOf(2.0, 3.0), binMaxMs(longArrayOf(2_000_000L, 3_000_000L), 48), "fewer samples than bins: one per sample")
    }

    @Test
    fun `a chat round shows each tool call's time as bars`() {
        val history = "<<you>>\nbuild it\n" +
            listOf(120, 2400, 80).joinToString("") { "<<progress>>\nRunBoxRequest finished ($it ms)\nran\n" } +
            "<<ai>>\nDone."
        val html = aiChatHistoryHtml(history, null)
        val spark = Regex("class=\"ai-chat-round-spark\"[^>]*>([^<]*)<").find(html)?.groupValues?.get(1)
        assertEquals(sparkline(listOf(120, 2400, 80), min = 0), spark, html)
    }
}
