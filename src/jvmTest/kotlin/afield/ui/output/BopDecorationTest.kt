package afield.ui.output

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * `BoppableString.bop` draws a glyph above one character of the string literal that follows
 * `__m("…").bop(`. These pin the two pure halves: finding where the literal's text starts, and the
 * decoration that draws above a character without taking space in the line.
 */
class BopDecorationTest {

    @Test
    fun `the text column skips spaces and the opening quote`() {
        val line = """val steps = __m("steps").bop("x . x x")"""
        // locationInSource(then = ".bop(") reports the 1-based column just after `.bop(`.
        val afterParen = line.indexOf(".bop(") + ".bop(".length + 1
        val start = bopTextColumn(line, afterParen)!!
        assertEquals('x', line[start - 1])
        assertEquals(" . x x", line.substring(start, start + 6))

        assertEquals('a', "f(  \"abc\")".let { it[bopTextColumn(it, 3)!! - 1] })
        assertEquals('a', "f(\"\"\"abc\"\"\")".let { it[bopTextColumn(it, 3)!! - 1] })
        assertNull(bopTextColumn("f(text)", 3), "a variable is not a literal to draw over")
    }

    @Test
    fun `the glyph sits above one character and takes no space`() {
        val d = bopGlyphDecoration("steps", line = 2, col = 14, index = 3, color = "#0af", filled = false)
        assertEquals(listOf(2, 14, 2, 15), listOf(d.lineStart, d.colStart, d.lineEnd, d.colEnd))
        val css = d.classDef.getValue(d.classname)
        assertTrue("position: absolute" in css, css)
        assertTrue("content: '🞅'" in css && "color: #0af" in css, css)
        // The decoration payload is hand-built JSON: the CSS must not carry a double quote.
        assertTrue('"' !in css)
    }
}
