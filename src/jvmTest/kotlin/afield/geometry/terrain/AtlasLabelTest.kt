package afield.geometry.terrain

import afield.ai.learning.pen.HersheyFont
import afield.geometry.path.FLine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AtlasLabelTest {
    private fun xs(l: FLine) = l.nodes.filter { it !is FLine.Close }.map { it.to.x.toDouble() }

    /** The ink each letter of [text] adds, as (left, right), from labels of growing prefixes. */
    private fun letterInk(text: String, size: Double, font: String): List<Pair<Double, Double>> =
        text.indices.filter { text[it] != ' ' }.map { i ->
            val before = atlasLabel(text.substring(0, i), 0.0, 0.0, size, font).nodes.size
            val all = xs(FLine().also { it.nodes.addAll(atlasLabel(text.substring(0, i + 1), 0.0, 0.0, size, font).nodes.drop(before)) })
            all.min() to all.max()
        }

    @Test
    fun labelAdvancesByTheFontsOwnMetrics() {
        val size = 40.0
        for (font in listOf("timesr", "timesi")) {
            val f = HersheyFont.load(font)
            val text = "Porto-Vecchio"
            val total = text.sumOf { if (it == '-') size * 0.4 else f.advance(it, size) }
            val right = xs(atlasLabel(text, 0.0, 0.0, size, font)).max()
            // the last glyph's right bearing sits a little past its ink; jitter turns glyphs a few degrees
            assertTrue(right <= total + size * 0.1 && right >= total - size * 0.35, "$font: ink ends at $right, advances sum to $total")

            val ink = letterInk(text, size, font)
            for (k in 1 until ink.size) {
                val gap = ink[k].first - ink[k - 1].second
                assertTrue(gap <= 0.35 * size, "$font: gap of $gap before '${text[k]}' is over 0.35 × size")
            }
        }
    }

    @Test
    fun hyphenIsShort() {
        val size = 40.0
        val (l, r) = letterInk("a-b", size, "timesr")[1]
        assertTrue(r - l < 0.3 * size, "hyphen is ${r - l} wide")
    }

    @Test
    fun drapeCutsLongSegmentsSoTheyFollowTheGround() {
        val line = FLine().moveTo(0.0, 0.0).lineTo(10.0, 0.0)
        val d = densified(line, 0.5)
        assertEquals(21, d.nodes.size) // 0.5 apart
        assertEquals(10.0, d.nodes.last().to.x.toDouble(), 1e-6)
    }
}
