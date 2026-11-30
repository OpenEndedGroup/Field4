package afield.ui.visualization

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
}
