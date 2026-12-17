package afield.graphics.nile

import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.filled
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * [SvgStream] against [GeziraSvg.parse]: the Ghostscript tiger, fed in random chunks down to one
 * character, must come out as the same FLines in the same order as the whole document read at once.
 */
class SvgStreamTest {

    private fun signature(f: FLine) = f.nodes.joinToString(";") { "${it::class.simpleName} ${it.toOrNull}" } + "|${f.color}|${f.filled}"

    @Test
    fun tigerInRandomChunksMatchesWholeParse() {
        val svg = GeziraSvg.tiger()
        val whole = GeziraSvg.parse(svg).lines.map(::signature)
        for (seed in 0..2) {
            val r = Random(seed)
            val s = SvgStream()
            val seen = ArrayList<FLine>()
            var i = 0
            while (i < svg.length) {
                val n = if (seed == 0) 1 else 1 + r.nextInt(200)
                seen.addAll(s.feed(svg.substring(i, minOf(svg.length, i + n))))
                i += n
            }
            assertTrue(s.finished)
            assertEquals(whole.size, seen.size, "seed $seed")
            assertEquals(whole, seen.map(::signature), "seed $seed")
            assertEquals(whole.size, s.lines.size)
        }
    }

    @Test
    fun elementsArriveOnlyWhenTheirTagCloses() {
        val s = SvgStream()
        assertEquals(0, s.feed("<svg viewBox=\"0 0 10 10\"><g transform=\"translate(5 0)\" fill=\"red\"><path d=\"M0 0 L1 1").size)
        assertEquals(10.0, s.viewBox!![2])
        val got = s.feed("\"/><!-- a > b --><defs><path d=\"M9 9\"/></defs>")
        assertEquals(1, got.size)
        assertEquals(5.0, got[0].nodes[0].to.x.toDouble(), 1e-6)
        assertEquals(0, s.feed("</g></svg><path d=\"M0 0L1 1\"/>").size)
        assertTrue(s.finished)
    }

    @Test
    fun savedDecodeReplaysIntoTheStream() {
        val f = kotlin.io.path.createTempFile("decode", ".jsonl").toFile()
        f.writeText(
            """[0.5, "<svg viewBox=\"0 0 4 4\"><path fill=\"#e60000\" d=\"M0 0"]
            |[0.7, "H4V4Z\"/>\n</svg>"]
            |{"stats": {"tokens": 2}}
            |""".trimMargin(),
        )
        val chunks = UnlimitedSvg.read(f)
        assertEquals(listOf(0.5, 0.7), chunks.map { it.seconds })
        val s = SvgStream()
        assertEquals(0, s.feed(chunks[0].text).size)
        assertEquals(1, s.feed(chunks[1].text).size)
        assertTrue(UnlimitedSvg.stats(f).contains("tokens"))
        f.delete()
    }
}
