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
    fun paperOrientationPicksTheGradientAxis() {
        // A vertical edge: the gradient is along x, so the normal is 0 or π.
        val tone = Tone.of(40, 40) { x, _ -> if (x < 20) 0.0 else 1.0 }
        val field = HolderEngraving.paperOrientation(tone, directions = 30, radius = 6.0)
        assertEquals(0.0, Math.floorMod(Math.round(field[18, 20] / PI * 1000).toInt(), 1000).toDouble(), eps)
        // Flat: every contrast is 0, the first candidate is kept.
        assertEquals(0.0, HolderEngraving.paperOrientation(Tone.of(8, 8) { _, _ -> 0.5 })[3, 3], eps)
    }

    @Test
    fun structureTensorFollowsARadialGradient() {
        // A radial gradient: the gradient axis at each point is the direction from the centre.
        val tone = Tone.of(80, 80) { x, y -> kotlin.math.hypot(x - 40.0, y - 40.0) / 60 }
        val field = HolderEngraving.structureTensorOrientation(tone, tensorRadius = 2)
        for ((x, y) in listOf(70 to 40, 40 to 70, 61 to 61, 19 to 61)) {
            val want = kotlin.math.atan2(y - 40.0 + 0.0, x - 40.0)
            val diff = abs(sin(field[x, y] - want))
            assertTrue(diff < 0.1, "axis at $x,$y off by $diff")
        }
        // Lines run along the tangent: perpendicular to the radius.
        val (tx, ty) = field.tangent(70.5, 40.5)
        assertTrue(abs(tx) < 0.1 && abs(ty) > 0.99)
        val q = field.quantized(4)
        assertEquals(0.0, Math.IEEEremainder(q[61, 61], PI / 4), 1e-9)
    }

    @Test
    fun singlePencilStrokeWidthFollowsTone() {
        // Fig. 12: a single pencil on constant a leaves black bands (1 - a) T wide.
        val pencil = listOf(Pencil(0.0, 20.0))
        for (a in listOf(0.3, 0.5, 0.8)) {
            val ink = HolderDither.inkFraction(HolderDither.dither(Tone.of(100, 4) { _, _ -> a }, 1.0, pencil))
            assertEquals(1 - a, ink, 0.03)
        }
    }

    @Test
    fun streamlinesBendWithTheFieldAndKeepTheirSpacing() {
        // Circles about the centre: normals radial, lines tangential.
        val size = 120
        val field = OrientationField(size, size, DoubleArray(size * size) {
            kotlin.math.atan2(it / size + 0.5 - 60.0, it % size + 0.5 - 60.0)
        })
        val lines = HolderEngraving.streamlines(field, spacing = 6.0)
        assertTrue(lines.size > 10)
        // Along the longest line the distance from the centre barely changes: it bends round.
        val longest = lines.maxBy { it.nodes.size }
        val radii = longest.nodes.map { kotlin.math.hypot(it.to.x - 60.0, it.to.y - 60.0) }
        assertTrue(radii.max() - radii.min() < 2.0, "radius ranges ${radii.min()}..${radii.max()}")
        assertTrue(HolderDither.length(listOf(longest)) > 60)
        // No two points of different lines closer than half the spacing.
        val pts = lines.mapIndexed { i, l -> l.nodes.map { Triple(i, it.to.x.toDouble(), it.to.y.toDouble()) } }.flatten()
        val sample = pts.filterIndexed { i, _ -> i % 7 == 0 }
        for (a in sample) for (b in sample) if (a.first != b.first) {
            assertTrue(kotlin.math.hypot(a.second - b.second, a.third - b.third) >= 2.9)
        }
    }

    @Test
    fun engravingWidthsTrackTone() {
        val field = OrientationField(100, 100, DoubleArray(100 * 100) { PI / 2 })
        val lines = HolderEngraving.streamlines(field, spacing = 8.0)
        val dark = HolderDither.inkFraction(HolderEngraving.engrave(Tone.of(100, 100) { _, _ -> 0.2 }, lines, 8.0))
        val light = HolderDither.inkFraction(HolderEngraving.engrave(Tone.of(100, 100) { _, _ -> 0.7 }, lines, 8.0))
        assertTrue(dark > light && light > 0.15, "dark $dark light $light")
        assertEquals(0.0, HolderDither.inkFraction(HolderEngraving.engrave(Tone.of(100, 100) { _, _ -> 1.0 }, lines, 8.0)), eps)
        // The plotter version adds parallel passes where it is darker.
        val pen = { t: Double -> HolderDither.length(listOf(HolderEngraving.engraveLines(Tone.of(100, 100) { _, _ -> t }, lines, 8.0, 1.0))) }
        assertTrue(pen(0.1) > 3 * pen(0.8), "dark ${pen(0.1)} light ${pen(0.8)}")
        assertEquals(0.0, pen(1.0), eps)
    }

    @Test
    fun cmykSeparatesAndCompositesSubtractively() {
        fun rgb(r: Double, g: Double, b: Double) =
            RgbTone(Tone.of(1, 1) { _, _ -> r }, Tone.of(1, 1) { _, _ -> g }, Tone.of(1, 1) { _, _ -> b })
        val grey = CmykTone.from(rgb(0.4, 0.4, 0.4))
        assertEquals(0.6, grey.black.values[0], eps)
        assertEquals(0.0, grey.cyan.values[0], eps)
        val noBlack = CmykTone.from(rgb(0.4, 0.4, 0.4), blackGeneration = 0.0)
        assertEquals(0.6, noBlack.cyan.values[0], eps)
        assertEquals(0.0, noBlack.black.values[0], eps)
        val red = CmykTone.from(rgb(1.0, 0.0, 0.0))
        assertEquals(listOf(0.0, 1.0, 1.0, 0.0), Ink.entries.map { red[it].values[0] })
        val white = 0xffffffff.toInt()
        val px = HolderEngraving.composite(3, mapOf(Ink.CYAN to booleanArrayOf(false, true, false), Ink.YELLOW to booleanArrayOf(true, true, false)))
        assertEquals(Ink.CYAN.argb, px[0])
        assertEquals(white, px[1])
        // Cyan over yellow is green: red gone, green and some blue kept.
        assertEquals(0, px[2] shr 16 and 255)
        assertTrue((px[2] shr 8 and 255) > 150 && (px[2] and 255) < 10)
        // A full CMYK dither of a mid grey prints only black, on the 45 degree screen.
        val image = CmykTone.from(RgbTone(Tone.of(64, 64) { _, _ -> 0.5 }, Tone.of(64, 64) { _, _ -> 0.5 }, Tone.of(64, 64) { _, _ -> 0.5 }))
        val out = HolderEngraving.ditherCmyk(image, 1.0, HolderEngraving.screens(6.0))
        assertTrue(out.all { it == white || it == Ink.BLACK.argb })
        assertTrue(out.count { it == Ink.BLACK.argb } in 1500..2600)
        val oriented = HolderEngraving.orientedScreens(OrientationField(4, 4, DoubleArray(16)), 5.0)
        assertEquals(Ink.MAGENTA.screenAngle, oriented(Ink.MAGENTA, 1, 1)[0].angle, eps)
    }

    @Test
    fun levelsAddGreyAndNoise() {
        val pencils = HolderDither.pencils(2, spacing = 6.0)
        val tone = Tone.of(60, 60) { _, _ -> 0.45 }
        // One layer at A = 2 without noise is the binary dither.
        val binary = HolderEngraving.levels(tone, 1.0) { _, _ -> pencils }
        val bits = HolderDither.dither(tone, 1.0, pencils)
        assertTrue(binary.values.indices.all { (binary.values[it] == 1.0) == bits[it] })
        // Four layers give intermediate greys; noise moves some pixels but keeps the mean.
        val four = HolderEngraving.levels(tone, 1.0, layers = 4.0) { _, _ -> pencils }
        assertTrue(four.values.toSet().size >= 3)
        val noisy = HolderEngraving.levels(tone, 1.0, noise = 0.4) { _, _ -> pencils }
        assertTrue(noisy.values.indices.count { noisy.values[it] != binary.values[it] } > 50)
        assertEquals(binary.values.average(), noisy.values.average(), 0.08)
        assertTrue(HolderEngraving.hash(3, 4) in 0.0..1.0)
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
