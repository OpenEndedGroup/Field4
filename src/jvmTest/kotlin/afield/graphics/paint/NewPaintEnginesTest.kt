package afield.graphics.paint

import afield.geometry.path.FLine
import afield.math.linalg.Vec4
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Paint engines 7 to 10 beside 1 to 5: which library a canvas, a tool and a file go to, that nothing
 * crosses between them, that a painting carries on exactly after it is saved, and what the newer
 * engines add: pigments kept in the paint, and pastel. Needs `./gradlew buildPaintNative`.
 */
class NewPaintEnginesTest {
    private val white = Vec4(1f, 1f, 1f, 1f)
    private val blue = Vec4(0.1f, 0.2f, 0.6f, 1f)
    private val across = FLine().moveTo(150.0, 250.0).lineTo(850.0, 260.0)
    private val down = FLine().moveTo(500.0, 60.0).lineTo(510.0, 440.0)
    private val square = FLine().moveTo(300.0, 120.0).lineTo(700.0, 120.0).lineTo(700.0, 380.0).lineTo(300.0, 380.0).close()

    private fun canvas(engine: Int?, features: PaintFeatures? = null, ground: PaintGround = PaintGround.Bare) =
        PaintCanvas(240, aspect = 2.0, ground = ground, groundColor = white, seed = 3, engine = engine, features = features)

    private fun paper(engine: Int = 10) = PaintCanvas(300, aspect = 2.0, ground = PaintGround.DrawingPaper, groundColor = white, seed = 3, sizeMm = 100.0, engine = engine)

    private fun dark(px: IntArray): Double = px.sumOf { 255 - ((it shr 8) and 255) }.toDouble() / px.size

    @Test fun everyEnginePaintsAndSaysWhichItIs() {
        requirePaintLibrary()
        assertEquals(5, canvas(null).use { it.paintEngine })
        for (e in PaintCanvas.engines) canvas(e).use { c ->
            assertEquals(e, c.paintEngine)
            assertEquals(e, c.stats.engine)
            c.brush(BrushKind.Filbert, 40.0).use { c.stroke(across, it.load(blue)) }
            assertTrue(dark(c.render()) > 5.0, "engine $e painted nothing")
        }
        for (e in listOf(-1, 6, 11, 99)) assertTrue("$e" in assertFailsWith<IllegalStateException> { canvas(e) }.message!!)
    }

    @Test fun featuresAreTheNewEnginesAndLastWithTheCanvas() {
        requirePaintLibrary()
        assertEquals(null, canvas(5).use { it.features })
        assertFailsWith<IllegalStateException> { canvas(5, PaintFeatures()) }
        assertFailsWith<IllegalStateException> { canvas(8, PaintFeatures(skin = true)) }
        val odd = PaintFeatures(knifeSkim = false, carriedPaint = true, skin = true)
        for (f in listOf(PaintFeatures(), PaintFeatures.Plain, odd)) canvas(10, f).use { c ->
            assertEquals(f, c.features)
            assertEquals(f, reopened(c).use { it.features })
            assertEquals(f, c.copy().use { it.features })
        }
    }

    @Test fun aThinBlackStaysBlackOnEveryEngine() {
        requirePaintLibrary()
        // how far the middle greys of a dry, scant stroke lean to magenta, in levels
        fun cast(engine: Int, black: Vec4): Double = canvas(engine).use { c ->
            c.brush(BrushKind.HogFlat, 120.0).use { c.stroke(across, it.load(black, hiding = 0.65, amount = 0.2)) }
            c.render().map { listOf((it shr 16) and 255, (it shr 8) and 255, it and 255) }
                .filter { (_, g, _) -> g in 60..215 }.also { assertTrue(it.size > 500, "only ${it.size} greys on engine $engine") }
                .map { (r, g, b) -> (r + b) / 2.0 - g }.average()
        }
        for (black in listOf(Vec4(0f, 0f, 0f, 1f), Vec4(0.05f, 0.045f, 0.04f, 1f))) for (e in listOf(5, 10)) {
            val lean = cast(e, black)
            assertTrue(abs(lean) < 8.0, "engine $e thins $black with a cast of $lean")
        }
    }

    private fun reopened(c: PaintCanvas): PaintCanvas {
        val f = File.createTempFile("paint", ".state")
        try { c.saveState(f.path); return PaintCanvas.load(f.path, seed = 3) } finally { f.delete() }
    }

    @Test fun toolsAndCanvasesOfDifferentEnginesDoNotMix() {
        requirePaintLibrary()
        canvas(5).use { old -> canvas(10).use { new -> canvas(9).use { nine ->
            for ((a, b) in listOf(old to new, new to old, new to nine)) {
                val said = assertFailsWith<IllegalStateException> { b.stroke(across, a.brush(width = 20.0).load(blue)) }.message!!
                assertTrue("${b.paintEngine}" in said, said)
                assertFailsWith<IllegalStateException> { b.knife(across, a.knife().load(blue)) }
                assertFailsWith<IllegalStateException> { b.wipe(across, a.rag()) }
                assertFailsWith<IllegalStateException> { b.stroke(across, a.dynamicBrush().load(blue)) }
                assertFailsWith<IllegalStateException> { b.wash(across, a.waterBrush()) }
            }
            // engines 1 to 5 share their tools, as they always have
            canvas(2).use { two -> two.stroke(across, old.brush(width = 20.0).load(blue)) }
        } } }
    }

    // Save the canvas and every tool in the middle of a painting; what is painted next has to be the same either way.
    @Test fun aPaintingCarriesOnExactlyAfterItIsSaved() {
        requirePaintLibrary()
        for (e in listOf(5, 7, 8, 9, 10)) {
            val c = canvas(e)
            val tools = PaintToolbox()
            tools["brush"] = c.brush(BrushKind.HogFlat, 50.0).load(mapOf("ultramarine blue" to 1.0, "lead white" to 1.0))
            tools["knife"] = c.knife(60.0).load(mapOf("yellow ochre" to 1.0))
            tools["rag"] = c.rag(60.0)
            tools["hairs"] = c.dynamicBrush(BrushKind.Round, 30.0, hairs = 12).load(mapOf("vermilion" to 1.0))
            tools["water"] = c.waterBrush(20.0).load(Watercolors["ultramarine"] * 20.0)
            if (e >= 7) tools["stick"] = c.pastel(blue)
            fun paint(c: PaintCanvas, t: PaintToolbox, seed: Long) {
                c.stroke(across, t.brush("brush"), seed = seed)
                c.knife(down, t.knife("knife"), seed = seed + 1)
                c.wipe(across, t.rag("rag"), seed = seed + 2)
                c.stroke(down, t.dynamicBrush("hairs"), seed = seed + 3)
                if (e >= 7) c.stroke(FLine().moveTo(100.0, 80.0).lineTo(400.0, 90.0), t.pastel("stick"), seed = seed + 4)
            }
            paint(c, tools, 10)
            val saved = java.io.ByteArrayOutputStream().also { tools.write(java.io.DataOutputStream(it)) }.toByteArray()
            val again = PaintToolbox.read(java.io.DataInputStream(saved.inputStream()))
            val c2 = reopened(c)
            assertEquals(e, c2.paintEngine)
            assertContentEquals(c.render(wet = true), c2.render(wet = true), "engine $e reopened")
            assertEquals(tools.describe(c), again.describe(c2))
            val before = c.render(wet = true)
            paint(c, tools, 50); paint(c2, again, 50)
            assertFalse(before.contentEquals(c.render(wet = true)))
            assertContentEquals(c.render(wet = true), c2.render(wet = true), "engine $e, the next strokes")
            listOf(c, c2, tools, again).forEach { it.close() }
        }
    }

    @Test fun paintRemembersItsTubes() {
        requirePaintLibrary()
        canvas(10).use { c ->
            val b = c.brush(BrushKind.Filbert, 60.0).load(mapOf("lead white" to 3.0, "ultramarine blue" to 1.0))
            val held = c.carried(b).tubes
            assertEquals(listOf("lead white", "ultramarine blue"), held.keys.toList())
            assertEquals(0.75, held.getValue("lead white"), 0.01)
            c.stroke(across, b)
            assertEquals(0.75, c.pigmentsAt(500.0, 255.0).getValue("lead white"), 0.01)
            // a second colour dragged through it leaves all three there
            c.stroke(down, c.brush(BrushKind.Filbert, 60.0).load(mapOf("yellow ochre" to 1.0)))
            assertEquals(setOf("lead white", "ultramarine blue", "yellow ochre"), c.pigmentsAt(505.0, 255.0).keys)
            assertEquals(emptyMap(), c.pigmentsAt(20.0, 20.0))
            assertEquals(setOf("yellow ochre"), c.carried(c.knife().load(mapOf("yellow ochre" to 2.0))).tubes.keys)
            c.work(square, mapOf("vermilion" to 1.0), clip = true)
            assertTrue("vermilion" in c.pigmentsAt(600.0, 200.0))
        }
        canvas(10, PaintFeatures.Plain).use { c ->
            assertEquals(emptyMap(), c.carried(c.brush().load(mapOf("yellow ochre" to 1.0))).tubes)
        }
        canvas(5).use { c ->
            assertEquals(emptyMap(), c.carried(c.brush().load(mapOf("yellow ochre" to 1.0))).tubes)
            assertFailsWith<IllegalStateException> { c.pigmentsAt(10.0, 10.0) }
        }
    }

    // An engine-10 brush must load the measured pigments, not a colour that matches them: their tint with white differs.
    @Test fun tubesLoadPigmentsRatherThanTheirColour() {
        requirePaintLibrary()
        val pile = mapOf("ultramarine blue" to 1.0, "lead white" to 6.0)
        canvas(10).use { c ->
            fun Vec4.rgb() = listOf(x, y, z)
            val said = c.mix(pile).rgb()
            c.carried(c.brush().load(pile)).color!!.rgb().zip(said).forEach { (a, b) -> assertEquals(b, a, 0.01f) }
            assertTrue(said.zip(Tubes.mix(pile).rgb()).any { (a, b) -> abs(a - b) > 0.01f }, "the measured mixture should differ from Mixbox's")
            assertEquals(said, Tubes.mix(pile, engine = 10).rgb())
        }
        assertFailsWith<IllegalStateException> { Tubes.mix(pile, engine = 6) }
    }

    @Test fun pastelSitsInTheToothAndCanBeSmudgedFixedAndBlownOff() {
        requirePaintLibrary()
        paper().use { c ->
            val stick = c.pastel(blue)
            val r = c.stroke(across, stick, pressure = listOf(0.4))
            assertTrue(r.laidMm3 > 0 && r.lostMm3 == 0.0, "$r")
            assertTrue(stick.lengthMm > 0)
            // (a stroke this light misses some pixels, so feel along it)
            fun felt(c: PaintCanvas) = (300..700 step 20).map { c.feel(it.toDouble(), 255.0) }.filter { "pastel" in it }
            assertTrue(felt(c).isNotEmpty() && felt(c).all { "loose" in it }, "${felt(c)}")
            val fixed = c.copy().fixDrawing()
            assertTrue(felt(fixed).isNotEmpty() && felt(fixed).all { "pastel, fixed" in it }, "${felt(fixed)}")

            // smudged across, loose pastel moves out of the line; fixed, it stays
            val line = c.render()
            assertFalse(line.contentEquals(c.copy().smudge(down).render()))
            fun moved(a: IntArray, b: IntArray) = a.indices.count { a[it] != b[it] }
            val loose = moved(line, c.copy().smudge(down).render())
            val held = moved(fixed.render(), fixed.copy().smudge(down).render())
            assertTrue(held < loose / 4, "fixed pastel moved at $held pixels, loose at $loose")
            assertFalse(line.contentEquals(c.copy().smudgeArea(square).render()))

            assertTrue(c.copy().blowDust(500.0, 255.0, speed = 40.0) >= 0.0)
            val brush = c.brush(BrushKind.HogFlat, 60.0)
            // the brush fills with dust, and stays filled when it is saved: the next sweep keeps less
            val clean = PaintBrush.restore(brush.state())
            assertTrue(c.dust(across, brush) > 0.0)
            val filled = PaintBrush.restore(brush.state())
            c.stroke(across, stick, pressure = listOf(0.8))
            val again = c.copy().dust(across, brush)
            assertEquals(again, c.copy().dust(across, filled))
            assertTrue(again < c.copy().dust(across, clean), "a dusty brush should keep less")
            assertFailsWith<IllegalStateException> { c.dust(across, c.brush().load(blue)) }
        }
        canvas(5).use { c -> assertTrue("engine = 10" in assertFailsWith<IllegalStateException> { c.pastel(blue) }.message!!) }
        assertFailsWith<IllegalStateException> { canvas(5, ground = PaintGround.DrawingPaper) }
    }

    // The crate's own file leaves out the tooth Field gives its watercolour papers, and pastel laid after reopening
    // would come out about half as heavy without it (`field::tooth_tests` compares a sheet with and without).
    @Test fun watercolourPapersHoldPastelAndKeepTheirTooth() {
        requirePaintLibrary()
        fun sheet(p: Paper) = PaintCanvas.paper(240, aspect = 2.0, paper = p, sizeMm = 100.0, seed = 3, engine = 10)
        fun laid(c: PaintCanvas) = c.stroke(across, c.pastel(blue), pressure = listOf(0.4), side = true, seed = 4).laidMm3
        for (p in listOf(Paper.HotPress, Paper.ColdPress, Paper.Rough)) sheet(p).use { c ->
            val again = reopened(c)
            val held = laid(c)
            assertTrue(held > 0.0, "$p held nothing")
            assertEquals(held, laid(again))
            assertContentEquals(c.render(), again.render())
        }
    }

    // Pastel over a dry wash seals it. The wash has to stay under the pastel: not over it, and not gone at the next pass.
    @Test fun aWashStaysUnderThePastelDrawnOverIt() {
        requirePaintLibrary()
        for (f in listOf(PaintFeatures(), PaintFeatures.Plain)) PaintCanvas.paper(240, aspect = 2.0, sizeMm = 100.0, seed = 3, engine = 10, features = f).use { c ->
            fun rgb(p: Int) = listOf((p shr 16) and 255, (p shr 8) and 255, p and 255)
            val bare = c.render(relief = 0.0)
            c.wash(across, c.waterBrush(240.0).load(Watercolors["ultramarine"] * 8.0), pressure = listOf(1.0), speed = 40.0)
            c.dry()
            val washed = c.render(relief = 0.0)
            val gold = c.pastel(Vec4(0.98f, 0.72f, 0.25f, 1f))
            for (pass in 1..3) {
                c.stroke(across, gold, pressure = listOf(0.8))
                val drawn = c.render(relief = 0.0)
                val under = drawn.indices.filter { drawn[it] != washed[it] && rgb(washed[it])[0] < rgb(bare[it])[0] - 40 }
                assertTrue(under.size > 200, "$f: pastel fell on ${under.size} washed pixels")
                val erased = under.count { i -> rgb(drawn[i]).zip(rgb(bare[i])).all { (a, b) -> abs(a - b) < 12 } }
                assertEquals(0, erased, "$f, pass $pass: bare paper where the wash was")
                val redder = under.count { rgb(drawn[it])[0] > rgb(washed[it])[0] }
                assertTrue(redder > under.size * 0.95, "$f, pass $pass: gold should lighten the blue's red at $redder of ${under.size}")
            }
        }
    }

    @Test fun aMaskKeepsThePaperUnderItClean() {
        requirePaintLibrary()
        paper().use { c ->
            val bare = c.render()
            c.mask(square)
            assertTrue(c.hasMask)
            c.stroke(across, c.pastel(blue), pressure = listOf(0.8))
            assertTrue(c.liftMask())
            assertFalse(c.liftMask() || c.hasMask)
            val px = c.render()
            val w = c.widthPx
            // the stroke is about 120 units across: look at a band of it, well inside the mask and beside it
            val rows = (235 * w / 1000)..(275 * w / 1000)
            fun marked(xs: IntRange) = rows.sumOf { y -> xs.count { x -> px[y * w + x] != bare[y * w + x] } }
            assertEquals(0, marked(100..200), "pastel got under the mask")
            assertTrue(marked(60..80) > 20, "only ${marked(60..80)} pixels were drawn beside it")
        }
    }

    // The crumbs of a stroke with a seed follow the stroke, so a stereo pair's two eyes match.
    @Test fun aSeededPastelStrokeDropsTheSameCrumbsAnywhere() {
        requirePaintLibrary()
        fun line(x: Double) = FLine().moveTo(x, 200.0).lineTo(x + 400.0, 200.0)
        fun laid(x: Double, seed: Long?) = paper().use { c -> c.stroke(line(x), c.pastel(blue), seed = seed).laidMm3 }
        // both starts are whole pixels apart on flat paper of the same make, so only the crumbs' own dice differ
        assertEquals(laid(100.0, 7), laid(100.0, 7))
        assertTrue(laid(100.0, 7) != laid(100.0, 8))
    }

    @Test fun strokesKeepTheirEngine() {
        requirePaintLibrary()
        val sheet = PaintStrokes(200, engine = 10)
        sheet.add(across, color = "#224488", width = 40.0)
        assertEquals(10, sheet.render().use { it.paintEngine })
        assertEquals(10, sheet.copy().engine)
        assertEquals(10, PaintStrokes.fromJson(sheet.toJson(), 200).engine)
        assertEquals(5, PaintStrokes.fromJson("""{"next": 1, "strokes": [], "notes": []}""").engine)
        assertEquals(5, PaintStrokes(200).engine)
    }
}
