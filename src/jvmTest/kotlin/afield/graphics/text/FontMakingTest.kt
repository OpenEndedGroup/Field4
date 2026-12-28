package afield.graphics.text

import afield.geometry.path.FLine
import afield.graphics.render.fline
import afield.graphics.render.thickness
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class FontMakingTest {
    private fun box(w: Number, h: Number): FLine = fline { moveTo(40, 0); lineTo(40 + w.toDouble(), 0); lineTo(40 + w.toDouble(), -h.toDouble()); lineTo(40, -h.toDouble()); lineTo(40, 0) }

    private fun adder(places: Int) = makeFont("Sum$places") {
        val digit = glyphs('0'..'9', 500) { box(100, 50 + 30 * (it - '0')) }
        val plus = glyph('+', listOf(box(300, 20)))
        val equals = glyph('=', listOf(box(300, 40)))
        val slot = blank("slot")
        val pad = blank("pad")
        val column = glyphs("sum", 19, 400) { box(50, 100 + 20 * it) }
        val settled = digit.again("settled")
        val carrying = digit.again("carrying")
        val hidden = blank("hidden")
        step("open") {
            for (b in 1..places) leave(equals) after digit * (places + 1) + plus + digit * b
            leave(equals) after digit * (places + 1)
            for (b in 1..places) equals becomes equals + slot * (places + 1) after digit + plus + digit * b
        }
        step("pad") { for (b in 1 until places) plus becomes plus + pad * (places - b) before digit * b + equals + slot }
        step("second") {
            slot becomes column[0] after equals
            for (p in 0 until places) {
                val behind = (digit or pad) * p + equals + column * (places - p)
                for (d in 0..9) slot becomes column[d] after digit[d] + behind
                slot becomes column[0] after pad + behind
            }
        }
        step("first") {
            for (p in 0 until places) for (d in 1..9)
                column[0..9] becomes column[d..d + 9] after digit[d] + digit * p + plus + (digit or pad) * places + equals + column * (places - p)
        }
        step("carry", fromEnd = true) {
            for (s in 0..18) {
                fun result(n: Int) = if (n > 9) carrying[n - 10] else settled[n]
                column[s] becomes result(s + 1) before carrying
                column[s] becomes result(s)
            }
        }
        step("zeros") { settled[0] becomes hidden after (equals or hidden) before (settled or carrying) }
    }

    @Test
    fun probeWrite() {
        val dir = File(System.getProperty("fontprobe") ?: ".nightly-tmp/fonts").also { it.mkdirs() }
        for (n in listOf(4, 8, 12, 20, 30)) {
            val f = adder(n)
            println(f)
            File(dir, "sum$n.ttf").writeBytes(f.bytes)
            println(f.trace("27+58="))
            val face = f.typeface(64)
            println(face.layout("27+58=").glyphs.map { f.glyphNames[it.glyph.glyphCode] })
        }
        assertEquals(1, 1)
    }
}
