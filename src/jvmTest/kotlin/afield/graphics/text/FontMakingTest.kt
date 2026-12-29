package afield.graphics.text

import afield.geometry.path.outlineDistanceTo
import afield.graphics.render.fline
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.math.linalg.vec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.file.Files
import kotlin.random.Random

/**
 * [makeFont] against the platform's own text engine.
 *
 * [MadeFont.trace] runs the rules in Kotlin and `java.awt.Font` runs the compiled ones, so agreement on
 * random rules and random text is evidence about both.
 */
class FontMakingTest {
    private fun bar(x: Double, w: Double, h: Double) = fline {
        moveTo(x, 0.0); lineTo(x + w, 0.0); lineTo(x + w, -h); lineTo(x, -h); lineTo(x, 0.0)
    }

    /** The glyphs AWT ends up with, by name. */
    private fun MadeFont.shapedByAwt(text: String) = typeface(100).layout(text).glyphs.map { glyphNames[it.glyph.glyphCode] }

    private fun MadeFont.assertAgrees(text: String) = assertEquals("$name on \"$text\"", trace(text).glyphs, shapedByAwt(text))

    private fun adder(places: Int) = makeFont("Sum$places") {
        val digit = glyphs('0'..'9', 500) { bar(40.0, 100.0, 50.0 + 30 * (it - '0')) }
        val plus = glyph('+', listOf(bar(40.0, 300.0, 20.0)))
        val equals = glyph('=', listOf(bar(40.0, 300.0, 40.0)))
        val slot = blank("slot")
        val pad = blank("pad")
        val total = glyphs("sum", 19, 400) { bar(40.0, 50.0, 100.0 + 20 * it) }
        val done = digit.again("done")
        val carry = digit.again("carry")
        val hidden = blank("hidden")
        step("room") {
            for (n in 0..places) leave(equals) after digit * (places + 1) + plus + digit * n
            for (n in 1..places) equals becomes equals + slot * (places + 1) after digit + plus + digit * n
        }
        step("columns") { for (n in 1 until places) plus becomes plus + pad * (places - n) before digit * n + equals + slot }
        step("second") {
            slot becomes total[0] after equals
            for (p in 0 until places) {
                val between = (digit or pad) * p + equals + total * (places - p)
                for (n in digit.indices) slot becomes total[n] after digit[n] + between
                slot becomes total[0] after pad + between
            }
        }
        step("first") {
            for (p in 0 until places) for (n in 1..9)
                total[0..9] becomes total[n..n + 9] after digit[n] + digit * p + plus + (digit or pad) * places + equals + total * (places - p)
        }
        step("carry", fromEnd = true) {
            total[0..18] becomes (done or carry)[1..19] before carry
            total becomes (done or carry)[0..18]
        }
        step("zeros") { done[0] becomes hidden after (equals or hidden) before (done or carry) }
    }

    private val digitNames = "zero one two three four five six seven eight nine".split(" ")

    private fun MadeFont.answer(sum: String): String =
        shapedByAwt(sum).dropWhile { it != "uni003D" }.drop(1).filter { it != "hidden" }.joinToString("") { "${digitNames.indexOf(it.substringAfter('.'))}" }

    @Test
    fun aFontAddsEveryPairOfTwoDigitNumbers() {
        val font = adder(2)
        for (a in 0..99) for (b in 0..99) assertEquals("${a + b}", font.answer("$a+$b="))
    }

    @Test
    fun aFontAddsLongNumbers() {
        val font = adder(20)
        val random = Random(4)
        fun number() = String(CharArray(random.nextInt(1, 21)) { if (random.nextInt(3) == 0) '9' else '0' + random.nextInt(10) })
        repeat(300) {
            val a = number()
            val b = number()
            assertEquals("${a.toBigInteger() + b.toBigInteger()}", font.answer("$a+$b="))
        }
        assertEquals("1" + "0".repeat(20), font.answer("9".repeat(20) + "+1="))
    }

    @Test
    fun aSumThatIsTooLongIsLeftAsTyped() {
        val font = adder(2)
        for (text in listOf("123+1=", "1+123=", "123+123=", "+1=", "1+=", "12=", "1234567")) {
            assertEquals(font.trace(text).stages.first().glyphs, font.shapedByAwt(text))
        }
    }

    /** A font of random rules over the typed letters a to f and as many glyphs that nothing types. */
    private fun randomFont(seed: Int): MadeFont {
        val r = Random(seed)
        return makeFont("Random$seed") {
            val typed = glyphs('a'..'f') { bar(20.0, 100.0 + 10 * (it - 'a'), 300.0) }
            val other = glyphs("other", 6) { bar(20.0, 100.0 + 10 * it, 600.0) }
            val all = typed or other
            fun some(size: Int = r.nextInt(2, 10)) = all[(0 until 12).shuffled(r).take(size)]
            fun context(): GlyphRun = List(r.nextInt(0, 3)) { some() as GlyphRun }.fold(typed * 0) { a, b -> a + b }
            repeat(r.nextInt(1, 5)) { s ->
                val fromEnd = r.nextInt(4) == 0
                step("step $s", fromEnd) {
                    repeat(r.nextInt(1, 6)) {
                        val input = List(if (fromEnd) 1 else r.nextInt(1, 4)) { some(r.nextInt(1, 7)) }
                        val output = List(if (fromEnd) 1 else r.nextInt(1, 4)) { j ->
                            // A class is only unambiguous beside an input of its own size.
                            if (r.nextBoolean() && j < input.size) some(input[j].size) else some(1)
                        }
                        val from = input.reduce<GlyphRun, GlyphRun> { a, b -> a + b }
                        val rule = if (r.nextInt(8) == 0) leave(from) else from becomes output.reduce<GlyphRun, GlyphRun> { a, b -> a + b }
                        rule after context() before context()
                    }
                }
            }
        }
    }

    @Test
    fun randomRulesMeanTheSameHereAndInTheTextEngine() {
        var changed = 0
        repeat(120) { seed ->
            val font = randomFont(seed)
            val r = Random(seed)
            repeat(40) {
                val text = String(CharArray(r.nextInt(1, 15)) { 'a' + r.nextInt(6) })
                font.assertAgrees(text)
                if (font.trace(text).stages.any { it.changed }) changed++
            }
        }
        assertTrue("only $changed of 4800 strings met a rule", changed > 2000)
    }

    @Test
    fun anOutputClassFollowsItsInputWhereverItStands() {
        val font = makeFont("Swap") {
            val letter = glyphs('a'..'e') { bar(20.0, 100.0 + 30 * (it - 'a'), 300.0) }
            val mark = anyOfBars()
            // Trading places is something OpenType cannot say of a whole class at once.
            step("swap") { mark + letter becomes letter + mark }
            step("join") { letter[0..2] + letter[3] + letter[4] becomes letter[2..4] + letter[0] }
        }
        assertEquals(listOf("b", "uni0021"), font.trace("!b").glyphs)
        for (text in listOf("!b", "a!b!!c", "ade", "bde!a", "cdede", "abcde!!abcde")) font.assertAgrees(text)
    }

    private fun FontMaker.anyOfBars() = glyph('!', listOf(bar(20.0, 40.0, 700.0)))

    @Test
    fun lettersSortThemselves() {
        val font = makeFont("Sorted") {
            val letter = glyphs('a'..'g') { bar(20.0, 100.0 + 30 * (it - 'a'), 300.0) }
            // Seven letters in the worst order take eight passes.
            repeat(8) { pass ->
                step("pass $pass") { for (i in 0..5) letter[i + 1..6] + letter[i] becomes letter[i] + letter[i + 1..6] }
            }
        }
        fun orders(word: String): List<String> =
            if (word.length < 2) listOf(word) else word.indices.flatMap { i -> orders(word.removeRange(i, i + 1)).map { word[i] + it } }
        val sorted = "abcdefg".map { it.toString() }
        for (word in orders("abcdefg")) assertEquals(word, sorted, font.shapedByAwt(word))
        assertEquals("aabbccg".map { it.toString() }, font.shapedByAwt("gcbacba"))
    }

    @Test
    fun outlinesSurviveTheTrip() {
        val face = typeface("SansSerif", 1000)
        val ring = fline {
            moveTo(100, -300); cubicTo(100, -700, 700, -700, 700, -300); cubicTo(700, 100, 100, 100, 100, -300)
        }
        val font = makeFont("Trip") {
            take(face, "aegBo%&")
            glyph('(', listOf(ring))
            glyph(')', listOf(ring.copy { thickness = 60.0 }), advance = 800)
        }
        val back = font.typeface(1000)
        for (c in "aegBo%&") {
            val from = face.glyph(c)
            val to = back.glyph(c)
            assertEquals(from.advance, to.advance, 0.51)
            assertEquals("rings of $c", from.contourCount, to.contourCount)
            assertEquals("holes of $c", from.holeCount, to.holeCount)
            assertTrue("$c", from.outline.outlineDistanceTo(to.outline) < 1.2)
        }
        // Half a unit of rounding in x and in y, and 0.3 for the change of curve.
        assertTrue(ring.outlineDistanceTo(back.glyph('(').outline) < 1.01)
        assertEquals(1, back.glyph(')').holeCount)
        assertTrue(back.glyph('(').outline.outlineDistanceTo(font.outline("uni0028")) < 0.2)
        assertEquals(800.0, font.advance("uni0029"), 0.0)
    }

    @Test
    fun aFontMadeAgainUnderItsNameShowsItsNewGlyphs() {
        fun version(width: Double) = makeFont("Twice") { glyph('a', listOf(bar(0.0, width, 500.0)), advance = width) }
        assertEquals(300.0, version(300.0).typeface(1000).glyph('a').bounds.w, 0.5)
        assertEquals(700.0, version(700.0).typeface(1000).glyph('a').bounds.w, 0.5)
        assertArrayEquals(version(300.0).bytes, version(300.0).bytes)
    }

    @Test
    fun theFileIsWellFormed() {
        val font = makeFont("Colours", colour = true) {
            glyph('a', listOf(
                bar(0.0, 300.0, 500.0).apply { color = vec(1, 0, 0, 1) },
                bar(100.0, 300.0, 700.0).apply { color = vec(0, 0, 1, 1) },
            ))
        }
        val file = ByteBuffer.wrap(font.bytes)
        val tags = List(file.getShort(4).toInt()) { String(font.bytes, 12 + 16 * it, 4) }
        assertEquals(tags.sorted(), tags)
        assertTrue(tags.containsAll(listOf("COLR", "CPAL", "OS/2", "cmap", "glyf", "head", "hhea", "hmtx", "loca", "maxp", "name", "post")))
        var sum = 0
        while (file.remaining() >= 4) sum += file.getInt()
        assertEquals(0xB1B0AFBA.toInt(), sum)
        // The two bars overlap, and as one glyph they are one shape.
        assertEquals(1, font.typeface(100).glyph('a').contourCount)

        val saved = font.save(Files.createTempDirectory("fonts").resolve("sub/colours.ttf").toString())
        assertArrayEquals(font.bytes, saved.readBytes())
        assertEquals("Colours", Typefaces.fromFile(saved.path, 20).familyName)
    }

    /** A letter on a painted ground: [grounds] shared by every letter, and an outline to use where there is no colour. */
    private fun onPaper(grounds: Boolean) = makeFont("Paper", colour = true) {
        ascent = 800
        descent = 200
        ('a'..'z').forEachIndexed { i, c ->
            val ground = bar(0.0, if (grounds) 600.0 else 600.0 + i, 800.0).apply { color = vec(0.9, 0.8, 0.7, 1) }
            val letter = bar(100.0 + i, 80.0, 500.0).apply { color = vec(0.1, 0.1, 0.3, 1) }
            glyph(c, listOf(ground, letter), advance = 600, plain = letter)
        }
        step("double") { anyOf("b") becomes anyOf("b") * 2 }
    }

    @Test
    fun aLayerThatGlyphsShareIsInTheFileOnce() {
        fun glyphsInFile(font: MadeFont): Int {
            val file = ByteBuffer.wrap(font.bytes)
            val maxp = (0 until file.getShort(4)).first { String(font.bytes, 12 + 16 * it, 4) == "maxp" }
            return file.getShort(file.getInt(12 + 16 * maxp + 8) + 4).toInt()
        }
        // .notdef, the space and 26 letters, then .notdef's layer and 26 letters' with either one ground or 26.
        assertEquals(28 + 1 + 26 + 1, glyphsInFile(onPaper(true)))
        assertEquals(28 + 1 + 26 + 26, glyphsInFile(onPaper(false)))
    }

    @Test
    fun aColourGlyphHasAPlainOutlineForProgramsWithoutColour() {
        val bounds = onPaper(true).typeface(1000).glyph('c').bounds
        assertEquals(102.0, bounds.x, 0.5)
        assertEquals(80.0, bounds.w, 0.5)
    }

    @Test
    fun textComesBackAsLinesInTheFontsColours() {
        val lines = onPaper(true).toFLines("ab\nc", size = 100)
        // a, b, b and c, each a ground and a letter
        assertEquals(8, lines.size)
        assertEquals(listOf(0.9f, 0.1f, 0.9f, 0.1f, 0.9f, 0.1f, 0.9f, 0.1f), lines.map { it.color.x })
        assertTrue(lines.all { it.filled })
        fun corner(k: Int) = lines[k].fast2DBounds().let { listOf(it.x.toDouble(), it.y.toDouble() + it.h.toDouble()) }
        val expected = listOf(0.0 to 0.0, 10.0 to 0.0, 60.0 to 0.0, 70.1 to 0.0, 120.0 to 0.0, 130.1 to 0.0, 0.0 to 100.0, 10.2 to 100.0)
        expected.forEachIndexed { k, (x, y) ->
            assertEquals("x of line $k", x, corner(k)[0], 0.02)
            assertEquals("y of line $k", y, corner(k)[1], 0.02)
        }
        assertEquals(2, makeFont("Black") { glyph('a', listOf(bar(0.0, 100.0, 500.0)), advance = 200) }.toFLines("a a").size)
    }

    @Test
    fun aLineThatIsChangedBetweenGlyphsIsDrawnAsItStands() {
        val line = bar(0.0, 200.0, 500.0)
        val font = makeFont("Reused") {
            glyph('a', listOf(line), advance = 600)
            glyph('b', listOf(line.apply { thickness = 40.0; stroked = true; filled = true }), advance = 600)
            line.lineTo(-300, 0)
            glyph('c', listOf(line), advance = 600)
        }
        assertEquals(listOf(200L, 240L, 540L), listOf('a', 'b', 'c').map { Math.round(font.typeface(1000).glyph(it).bounds.w) })
    }

    @Test
    fun theTesterTakesALineHeight() {
        assertTrue("line-height:1.3;" in typeTester(onPaper(true) to "a").html)
        assertTrue("line-height:1.2;" in typeTester(onPaper(true) to "a", lineHeight = 1.2).html)
    }

    @Test
    fun theLongestRulesReachAsFarAsTheyMay() {
        val font = makeFont("Far") {
            val (a, b, c) = glyphs('a'..'c') { bar(0.0, 100.0, 100.0) }.let { listOf(it[0], it[1], it[2]) }
            val behind = blank("behind")
            val ahead = blank("ahead")
            val joined = blank("joined")
            step("behind") { b becomes behind after a * 1000 }
            step("ahead") { b becomes ahead before a * 1000 }
            step("joined") { c * 64 becomes joined }
        }
        for (n in listOf(999, 1000)) {
            font.assertAgrees("a".repeat(n) + "b")
            font.assertAgrees("b" + "a".repeat(n))
        }
        assertEquals("behind", font.shapedByAwt("a".repeat(1000) + "b").last())
        assertEquals("ahead", font.shapedByAwt("b" + "a".repeat(1000)).first())
        assertEquals("b", font.shapedByAwt("b" + "a".repeat(999)).first())
        font.assertAgrees("c".repeat(63))
        assertEquals(listOf("joined", "c"), font.shapedByAwt("c".repeat(65)))
    }

    @Test
    fun rulesThatAFontCannotHoldAreRefusedByName() {
        fun refuses(expected: String, rules: FontMaker.(GlyphClass) -> Unit) {
            val e = assertThrows(IllegalArgumentException::class.java) {
                makeFont("Bad") { rules(glyphs('a'..'e') { bar(0.0, 100.0, 100.0) }) }
            }
            assertTrue("${e.message}", expected in e.message!!)
        }
        refuses("blank(") { a -> step("s") { a becomes a * 0 } }
        refuses("from the end") { a -> step("s", fromEnd = true) { a becomes a[0] + a[1] } }
        refuses("Write one rule per glyph") { a -> step("s") { a[0..1] becomes a[2..4] } }
        refuses("text engines stop at 64") { a -> step("s") { a * 65 becomes a[1] } }
        refuses("1000 is the most allowed") { a -> step("s") { a[0] becomes a[1] after a * 1001 } }
        refuses("ways") { a -> step("s") { a * 6 becomes a[0] } }
        refuses("no glyph for 'z'") { step("s") { run("az") becomes run("a") } }
        refuses("already has a glyph") { glyph('a') { } }
        refuses("quotes") { makeFont("it's") { } }
    }

    @Test
    fun figures() {
        val font = adder(2)
        val trace = font.trace("7+5=")
        assertEquals(listOf("as typed", "room", "columns", "second", "first", "carry", "zeros"), trace.stages.map { it.step })
        assertEquals("sum12", trace.stages[4].glyphs.last())
        assertEquals(setOf(7), trace.stages[4].written)
        assertTrue(trace.toFLines().size > 60)
        assertNotEquals(trace.toFLines().size, font.trace("7+5").toFLines(everyStep = true).size)
        val page = typeTester(font to "7+5=").html
        assertTrue(font.css() in page && "7+5=</textarea>" in page)
        assertEquals("Iosevka Field Light", Typefaces.field(12).familyName)
        val shipped = java.util.Base64.getEncoder().encodeToString(Files.readAllBytes(java.nio.file.Path.of("src/commonMain/resources/IosevkaField-Light.ttf")))
        assertTrue("the page carries the Iosevka that Field ships", shipped in page)
        assertTrue("the tester's own labels are set in Field's font", "font:15px \"Field label\"" in page)
    }
}
