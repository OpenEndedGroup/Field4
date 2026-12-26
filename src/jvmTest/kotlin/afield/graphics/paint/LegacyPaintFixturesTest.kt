package afield.graphics.paint

import afield.geometry.path.FLine
import afield.math.linalg.Vec4
import java.io.File
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Paintings and tools saved by the engine 5 library before engine 10 was added, reopened and painted
 * on: each has to give the pixels that library gave. The files are in `/afield/paint/legacy5`;
 * `AFIELD_PAINT_CAPTURE_FIXTURES=<dir>` writes a new set there instead of checking (only ever from a
 * build whose engine 5 is known good, and copied in by hand).
 */
class LegacyPaintFixturesTest {
    private val captureTo: File? = System.getenv("AFIELD_PAINT_CAPTURE_FIXTURES")?.takeIf { it.isNotBlank() }?.let(::File)
    private val expected = Properties().also { p ->
        javaClass.getResourceAsStream("/afield/paint/legacy5/expected.properties")?.use(p::load)
    }

    private fun line(vararg p: Double) = FLine().apply { moveTo(p[0], p[1]); for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1]) }
    private fun sha(px: IntArray): String = MessageDigest.getInstance("SHA-256").digest(
        java.nio.ByteBuffer.allocate(px.size * 4).also { b -> px.forEach { b.putInt(it) } }.array()).joinToString("") { "%02x".format(it) }

    private fun file(name: String, make: () -> ByteArray): ByteArray {
        captureTo?.let { d -> d.mkdirs(); File(d, "$name.gz").outputStream().use { o -> GZIPOutputStream(o).use { it.write(make()) } }
            return GZIPInputStream(File(d, "$name.gz").inputStream()).use { it.readBytes() } }
        return GZIPInputStream(javaClass.getResourceAsStream("/afield/paint/legacy5/$name.gz")!!).use { it.readBytes() }
    }

    private fun pixels(key: String, px: IntArray) {
        val got = sha(px)
        captureTo?.let { d -> File(d, "expected.properties").appendText("$key=$got\n"); return }
        assertEquals(expected.getProperty(key), got, "$key paints what the engine 5 library painted")
    }

    private fun saved(c: PaintCanvas): ByteArray {
        val f = kotlin.io.path.createTempFile("paint", ".state").toFile()
        try { c.saveState(f.path); return f.readBytes() } finally { f.delete() }
    }
    private fun open(bytes: ByteArray): PaintCanvas {
        val f = kotlin.io.path.createTempFile("paint", ".state").toFile()
        try { f.writeBytes(bytes); return PaintCanvas.load(f.path, seed = 9) } finally { f.delete() }
    }

    private val blue = Vec4(0.15f, 0.3f, 0.7f, 1f)
    private val ochre = Vec4(0.8f, 0.6f, 0.2f, 1f)

    /** A wet oil canvas two colours have been dragged through each other on. */
    private fun wetCanvas(): PaintCanvas = PaintCanvas(64, aspect = 1.6, ground = PaintGround.Oil, seed = 11).also { c ->
        c.stroke(line(80.0, 200.0, 900.0, 220.0), c.brush(BrushKind.HogFlat, 90.0).load(ochre))
        c.stroke(line(400.0, 60.0, 460.0, 560.0), c.brush(BrushKind.Filbert, 70.0).load(blue, stiff = 0.5))
    }

    @Test fun wetCanvasAndPartlyLoadedToolsCarryOn() {
        requirePaintLibrary()
        val canvas = file("wet_canvas") { wetCanvas().use(::saved) }
        val tools = file("tools") {
            wetCanvas().use { c ->
                val box = PaintToolbox()
                box["brush"] = c.brush(BrushKind.Filbert, 60.0).load(mapOf("lead white" to 2.0, "ultramarine blue" to 1.0), amount = 0.6)
                box["knife"] = c.knife(80.0).load(ochre, amount = 0.4)
                box["rag"] = c.rag(70.0)
                box["hairs"] = c.dynamicBrush(BrushKind.Round, 50.0, hairs = 16, seed = 5).load(blue)
                c.stroke(line(100.0, 420.0, 700.0, 430.0), box.brush("brush"))
                c.knife(line(500.0, 300.0, 800.0, 310.0), box.knife("knife"))
                c.wipe(line(100.0, 200.0, 500.0, 215.0), box.rag("rag"))
                c.stroke(line(150.0, 520.0, 500.0, 500.0), box.dynamicBrush("hairs"), seed = 6)
                java.io.ByteArrayOutputStream().also { o -> java.io.DataOutputStream(o).use(box::write); box.close() }.toByteArray()
            }
        }
        open(canvas).use { c ->
            assertEquals(5, c.paintEngine)
            pixels("wet_canvas.reopened", c.render(wet = true))
            PaintToolbox.read(java.io.DataInputStream(tools.inputStream())).use { box ->
                c.copy().use { it.stroke(line(100.0, 150.0, 900.0, 480.0), box.brush("brush"), seed = 21); pixels("brush.next_stroke", it.render()) }
                c.copy().use { it.knife(line(200.0, 220.0, 800.0, 200.0), box.knife("knife"), seed = 22); pixels("knife.next_stroke", it.render()) }
                c.copy().use { it.wipe(line(200.0, 210.0, 900.0, 230.0), box.rag("rag"), seed = 23); pixels("rag.next_wipe", it.render()) }
                c.copy().use { it.stroke(line(100.0, 100.0, 900.0, 300.0), box.dynamicBrush("hairs"), seed = 24); pixels("hairs.next_stroke", it.render()) }
            }
            c.fold(500.0, 300.0, 1.0, 0.2, seed = 25)
            c.rub(line(100.0, 210.0, 600.0, 260.0), radius = 40.0, seed = 26)
            pixels("wet_canvas.fold_rub", c.render())
        }
    }

    @Test fun editableStrokesRepaintAndUndo() {
        requirePaintLibrary()
        val text = file("strokes") {
            PaintStrokes(96, aspect = 1.4, seed = 3).apply {
                add(listOf(100.0, 200.0, 800.0, 260.0), "#c08020", BrushKind.HogFlat, 80.0, group = "ground")
                add(listOf(300.0, 100.0, 420.0, 600.0), "#2040a0", BrushKind.Filbert, 60.0)
            }.toJson().toByteArray()
        }
        val s = PaintStrokes.fromJson(String(text), 96, 1.4, 3)
        pixels("strokes.repainted", s.render().use { it.render() })
        s.apply("""[{"op": "recolor", "at": "@ground", "color": "#208040"}]""")
        pixels("strokes.recoloured", s.render().use { it.render() })
        s.undo()
        pixels("strokes.undone", s.render().use { it.render() })
    }

    @Test fun stereoPairAndWatercolourCarryOn() {
        requirePaintLibrary()
        for (eye in 0..1) {
            val shift = eye * 14.0
            val bytes = file("stereo_$eye") {
                PaintCanvas(64, aspect = 1.6, ground = PaintGround.Oil, seed = 4).use { c ->
                    c.stroke(line(100.0 + shift, 200.0, 880.0 - shift, 300.0), c.brush(BrushKind.HogFlat, 80.0, seed = 31).load(blue), seed = 32); saved(c)
                }
            }
            open(bytes).use { c ->
                c.stroke(line(200.0 + shift, 480.0, 800.0, 120.0), c.brush(BrushKind.HogFlat, 60.0, seed = 33).load(ochre, stiff = 1.0), seed = 34)
                pixels("stereo_$eye.next_stroke", c.render())
            }
        }
        val sheet = file("watercolour") {
            PaintCanvas.paper(64, seed = 8).use { c ->
                c.wash(line(150.0, 200.0, 850.0, 240.0), c.waterBrush(90.0).load(WaterPaint(mapOf(Watercolors[Watercolors.names.first()] to 0.05))), seed = 41); saved(c)
            }
        }
        open(sheet).use { c -> c.waitSeconds(20.0); pixels("watercolour.waited", c.render()) }
    }
}
