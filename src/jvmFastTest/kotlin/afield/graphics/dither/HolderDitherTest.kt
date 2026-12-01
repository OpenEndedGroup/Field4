package afield.graphics.dither

import afield.geometry.path.FLine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.*

class HolderDitherTest {
    private val eps = 1e-9

    @Test
    fun triangleIsZeroOnLinesAndOneBetween() {
        assertEquals(0.0, HolderDither.triangle(3.0), eps)
        assertEquals(1.0, HolderDither.triangle(2.5), eps)
        assertEquals(0.5, HolderDither.triangle(-0.25), eps)
    }

    @Test
    fun pencilMeasuresDistanceAlongItsNormal() {
        val vertical = Pencil(angle = 0.0, spacing = 10.0)
        assertEquals(0.0, vertical.at(20.0, 7.0), eps)
        assertEquals(1.0, vertical.at(25.0, -3.0), eps)
        // distance to the nearest line is spacing * g / 2
        assertEquals(2.0, 10.0 * vertical.at(12.0, 0.0) / 2, eps)
    }

    @Test
    fun holderMeanCoversTheClassicalMeans() {
        val v = doubleArrayOf(0.2, 0.8)
        assertEquals(0.5, HolderDither.holderMean(v, 1.0), eps)
        assertEquals(2 / (1 / 0.2 + 1 / 0.8), HolderDither.holderMean(v, -1.0), eps)
        assertEquals(0.4, HolderDither.holderMean(v, 0.0), eps)
        assertEquals(0.8, HolderDither.holderMean(v, Double.POSITIVE_INFINITY), eps)
        assertTrue(abs(HolderDither.holderMean(v, 200.0) - 0.8) < 0.01)
        // For p <= 0 a zero (a pencil line) forces zero, so lines are never broken.
        assertEquals(0.0, HolderDither.holderMean(doubleArrayOf(0.0, 1.0), -2.0))
        assertEquals(0.0, HolderDither.holderMean(doubleArrayOf(0.0, 1.0), 0.0))
        assertTrue(HolderDither.holderMean(doubleArrayOf(0.0, 1.0), 2.0) > 0.7)
    }

    @Test
    fun pencilsAreSpreadByPiOverN() {
        val three = HolderDither.pencils(3, angle = 0.0, spacing = 5.0)
        assertEquals(3, three.size)
        assertEquals(PI / 3, three[1].angle - three[0].angle, eps)
        assertTrue(three.all { it.spacing == 5.0 })
    }

    @Test
    fun ditherTracksTone() {
        val pencils = HolderDither.pencils(2, spacing = 6.0)
        val fractions = listOf(0.0, 0.25, 0.5, 0.75, 1.0).map { level ->
            HolderDither.inkFraction(HolderDither.dither(Tone.of(64, 64) { _, _ -> level }, 1.0, pencils))
        }
        assertEquals(1.0, fractions.first(), eps)
        assertEquals(0.0, fractions.last(), eps)
        assertTrue(fractions.zipWithNext().all { (a, b) -> b < a }, "ink must fall as tone rises: $fractions")
    }

    @Test
    fun lowPTurnsLinesIntoDots() {
        val pencils = HolderDither.pencils(2, spacing = 8.0)
        val tone = Tone.of(96, 96) { _, _ -> 0.35 }
        val lines = HolderDither.dither(tone, 8.0, pencils)
        val dots = HolderDither.dither(tone, -8.0, pencils)
        // At high p ink runs along every pencil's midlines; at low p only where all midlines cross, so
        // there is less of it and the paper joins up around it.
        assertTrue(HolderDither.inkFraction(dots) < HolderDither.inkFraction(lines))
        val row = 40
        val lineRow = (0 until 96).count { !lines[row * 96 + it] }
        val dotRow = (0 until 96).count { !dots[row * 96 + it] }
        assertTrue(lineRow > 0 && dotRow > 0)
        assertNotEquals(lineRow, dotRow)
        assertTrue(HolderDither.inkFraction(lines) > 0.0 && HolderDither.inkFraction(dots) > 0.0)
    }

    @Test
    fun colourDitherSetsEachChannelOnItsOwn() {
        val red = Tone.of(32, 32) { _, _ -> 1.0 }
        val black = Tone.of(32, 32) { _, _ -> 0.0 }
        val out = HolderDither.ditherRgb(RgbTone(red, black, black), 1.0, HolderDither.pencils(2), channelOffset = 2.0)
        // Green and blue are 0, never above g; red is 1, above g except exactly at its maximum.
        assertTrue(out.all { it == 0xffff0000.toInt() || it == 0xff000000.toInt() })
        assertTrue(out.count { it == 0xffff0000.toInt() } > out.size * 0.95)
        assertEquals(0.67, RgbTone(red, black, red).grey().values[0], 1e-9)
    }

    @Test
    fun orientationFollowsAnEdge() {
        // A vertical edge: the contrast is largest along x, candidate 0.
        val tone = Tone.of(40, 40) { x, _ -> if (x < 20) 0.0 else 1.0 }
        val chosen = HolderDither.orientation(tone, directions = 8, radius = 6.0)
        assertEquals(0, chosen[20 * 40 + 18])
        // Far from the edge nothing reaches minContrast, so candidate 0 is kept.
        val flat = HolderDither.orientation(Tone.of(40, 40) { x, y -> 0.5 + 0.001 * ((x * 7 + y * 3) % 5) }, minContrast = 0.05)
        assertTrue(flat.all { it == 0 })
        val per = HolderDither.gradientPencils(tone, 2, spacing = 6.0)
        assertEquals(0.0, per(18, 20)[0].angle, eps)
    }

    @Test
    fun hatchDrawsOnlyOnMidlinesAndOnlyInInk() {
        val pencil = Pencil(angle = PI / 6, spacing = 7.0)
        val dark = Tone.of(60, 40) { _, _ -> 0.2 }
        val strokes = HolderDither.hatch(dark, 1.0, listOf(pencil))
        assertEquals(1, strokes.size)
        assertTrue(strokes[0].nodes.isNotEmpty())
        for (node in strokes[0].nodes) {
            val n = node.to.x.toDouble() * cos(pencil.angle) + node.to.y.toDouble() * sin(pencil.angle)
            assertEquals(1.0, HolderDither.triangle(n / pencil.spacing), 1e-4)
        }
        // Nothing where the pencil set does not own the pixel.
        assertTrue(HolderDither.hatch(dark, 1.0, listOf(listOf(pencil)), choose = { _, _ -> 1 }).all { it.nodes.isEmpty() })
    }

    @Test
    fun hatchShortensAsPFalls() {
        val pencils = HolderDither.pencils(2, spacing = 8.0)
        val tone = Tone.of(80, 80) { _, _ -> 0.4 }
        val low = HolderDither.length(HolderDither.hatch(tone, -4.0, pencils))
        val high = HolderDither.length(HolderDither.hatch(tone, 6.0, pencils))
        assertTrue(low > 0 && high > 0)
        assertTrue(low < high * 0.8, "p=-4 hatching ($low) should be shorter than p=6 ($high)")
        assertTrue(HolderDither.hatch(tone, 1.0, pencils).all { it is FLine })
    }

    @Test
    fun montageAndMapLayOutResults() {
        val black = IntArray(4) { 0xff000000.toInt() }
        val (pixels, w, h) = HolderDither.montage(listOf(black, black, black), 2, 2, columns = 2, gap = 1)
        assertEquals(5, w)
        assertEquals(5, h)
        assertEquals(0xff000000.toInt(), pixels[0])
        assertEquals(0xffffffff.toInt(), pixels[2])
        assertEquals(0xffffffff.toInt(), pixels[4 * 5 + 4])
        val step = Tone.of(20, 1) { x, _ -> if (x < 10) 0.0 else 1.0 }.blur(2)
        assertEquals(0.0, step[0, 0], eps)
        assertEquals(1.0, step[19, 0], eps)
        assertTrue(step[9, 0] > 0.0 && step[10, 0] < 1.0)
        assertEquals(0.25, Tone.of(1, 1) { _, _ -> 0.5 }.map { it * it }.values[0], eps)
    }
}
