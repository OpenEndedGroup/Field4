package afield.graphics.paint

import afield.geometry.path.FLine
import afield.graphics.render.rect
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

/** The colours `pigmentsHere` and [WaterPaint.over] give, against the paint engine's own. */
class ShaderPigmentsTest {
    @Test
    fun `random layers of random pigments are the engine's to within a float`() {
        requirePaintLibrary()
        val case = PigmentCases.mixtures(100_000, 12, Random(12))
        val engine = PaintNative.legacy.kmLayers(case.optics, case.grounds)
        val worst = case.worst(engine) { ks, ground -> layer(ks, ground) }
        // the usual slip, light crossing a dye once and not twice, is a hundred thousand times further off
        val wrong = case.worst(engine) { ks, ground -> layer(DoubleArray(4) { if (it < 3) ks[it] / 2 else ks[it] }, ground) }
        println("pigments: Kotlin against the engine, worst of ${engine.size} channels $worst; with half the absorption $wrong")
        assertTrue(worst < 5e-5, "$worst")
        assertTrue(wrong > 0.1, "a wrong formula has to show: $wrong")
    }

    @Test
    fun `a dried wash is the colour its amount says`() {
        requirePaintLibrary()
        PaintCanvas.paper(160, aspect = 1.0, paper = Paper.HotPress, sizeMm = 40.0, seed = 3).use { sheet ->
            val paint = Watercolors.quinacridoneRose * 3.0
            val bare = sheet.render()
            sheet.wet(FLine().rect(200, 200, 600, 600), microns = 100.0, paint = paint)
            sheet.dry()
            val done = sheet.render()
            val amounts = sheet.waterMap(WaterMap.Pigment)!!
            var worst = 0.0
            for (y in 40 until 120) for (x in 40 until 120) {
                val expected = paint.over(rgb(bare[y * 160 + x]), microns = 1000.0 * amounts[y * 160 + x] / 3.0)
                val got = rgb(done[y * 160 + x])
                worst = maxOf(worst, abs(expected.x - got.x).toDouble(), abs(expected.y - got.y).toDouble(), abs(expected.z - got.z).toDouble())
            }
            println("pigments: a dried wash against its amounts, worst ${worst * 255} of 255")
            assertTrue(worst < 2.5 / 255, "$worst")
        }
    }

    @Test
    fun `gouache shows its colour on black, and watercolour does not`() {
        requirePaintLibrary()
        val black = afield.math.linalg.Vec4(0f, 0f, 0f, 1f)
        for (name in Gouaches.names) {
            val thick = (Gouaches[name] * 200.0).over(black)
            val again = Gouaches.of(name, thick)
            assertTrue(abs(again.s - 4.0) < 1e-3, "$name scatters ${again.s}")
            val light = (Gouaches[name] * 1.0).over(black)
            assertTrue(abs(light.x - thick.x) < 0.16 && abs(light.y - thick.y) < 0.16 && abs(light.z - thick.z) < 0.16, "$name: $light, thick $thick")
        }
        val coral = (Gouaches.coral * 200.0).over(black)
        assertTrue(abs(coral.x - 1f) < 0.05 && abs(coral.y - 0.36f) < 0.01 && abs(coral.z - 0.32f) < 0.01, "$coral")
        val rose = (Watercolors.quinacridoneRose * 1.0).over(black)
        assertTrue(maxOf(rose.x, rose.y, rose.z) < 0.35, "$rose")
    }

    private fun rgb(v: Int) = afield.math.linalg.Vec4((v shr 16 and 255) / 255f, (v shr 8 and 255) / 255f, (v and 255) / 255f, 1f)
}
