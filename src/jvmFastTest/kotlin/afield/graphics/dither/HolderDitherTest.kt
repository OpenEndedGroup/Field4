package afield.graphics.dither

import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.thickness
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

    @Test
    fun constantTonePatternsHaveThePapersCoverage() {
        // Fig. 15: two perpendicular pencils on a flat 0.5. White where 0.5 > g: the maximum leaves a
        // square of a² = 1/4 per cell, the arithmetic mean a diamond of 1/2, the minimum 1 − (1 − a)² = 3/4.
        val flat = Tone.of(200, 200) { _, _ -> 0.5 }
        val pencils = HolderDither.pencils(2, angle = 0.0, spacing = 20.0, originX = 100.0, originY = 100.0)
        fun white(p: Double) = 1 - HolderDither.inkFraction(HolderDither.dither(flat, p, pencils))
        assertEquals(0.25, white(Double.POSITIVE_INFINITY), 0.02)
        assertEquals(0.5, white(1.0), 0.02)
        assertEquals(0.75, white(Double.NEGATIVE_INFINITY), 0.02)
        // Coverage is ordered by p (Eq. 4): more white as p falls.
        val sweep = listOf(Double.POSITIVE_INFINITY, 2.0, 1.0, 0.0, -1.0, Double.NEGATIVE_INFINITY).map(::white)
        assertTrue(sweep.zipWithNext().all { (a, b) -> a <= b + 1e-9 })
        // One line of every pencil passes through the reference point.
        for (pencil in HolderDither.pencils(6, spacing = 13.0, originX = 37.0, originY = -5.0)) {
            assertEquals(0.0, pencil.at(37.0, -5.0), 1e-9)
        }
    }

    @Test
    fun fallbackReplacesUnsureDirections() {
        // Left half flat, right half a vertical edge: the paper's rule is unsure on the left only.
        val tone = Tone.of(40, 20) { x, _ -> if (x < 20) 0.5 else if (x < 30) 0.2 else 0.8 }
        val raw = HolderEngraving.paperOrientation(tone, directions = 8, radius = 3.0)
        assertEquals(0.0, raw.confidence!![5 * 40 + 5], eps)
        assertTrue(raw.confidence[5 * 40 + 29] > 0.5)
        val fallback = OrientationField.constant(40, 20, PI / 2)
        val clean = raw.withFallback(fallback, low = 0.05, high = 0.1)
        assertEquals(PI / 2, abs(clean[5, 5]), 1e-9)
        assertEquals(cos(2 * raw[29, 5]), cos(2 * clean[29, 5]), 1e-9)
        // Quantizing and turning keep the confidence; a field without one is returned unchanged.
        assertSame(raw.confidence, clean.quantized(8).rotated(0.3).confidence)
        val bare = OrientationField(2, 2, DoubleArray(4))
        assertSame(bare, bare.withFallback(fallback, 0.1))
        val tensor = HolderEngraving.structureTensorOrientation(tone, tensorRadius = 2)
        assertTrue(tensor.confidence!![5 * 40 + 29] > tensor.confidence[5 * 40 + 5])
    }

    @Test
    fun blackStartKeepsMidtonesInTheColourInks() {
        fun grey(v: Double) = RgbTone(Tone.of(1, 1) { _, _ -> v }, Tone.of(1, 1) { _, _ -> v }, Tone.of(1, 1) { _, _ -> v })
        val soft = CmykTone.from(grey(0.5), blackGeneration = 1.0, blackStart = 0.6)
        assertEquals(0.0, soft.black.values[0], eps)
        assertEquals(0.5, soft.cyan.values[0], eps)
        assertEquals(0.5, CmykTone.from(grey(0.2), blackStart = 0.6).black.values[0], 1e-9)
    }

    @Test
    fun colourLevelsDrawInThePicturesOwnColour() {
        // A pure red picture: red is always lit, blue and green never, so every mark is red or black.
        val red = RgbTone(Tone.of(30, 30) { _, _ -> 1.0 }, Tone.of(30, 30) { _, _ -> 0.0 }, Tone.of(30, 30) { _, _ -> 0.0 })
        val pencils = HolderDither.pencils(2, spacing = 5.0)
        val out = HolderEngraving.levelsRgb(red, 2.0, layers = 3.0) { _, _ -> pencils }
        assertTrue(out.all { it and 0xffff == 0 })
        // Mid grey with one layer is the binary dither on every channel.
        val mid = Tone.of(30, 30) { _, _ -> 0.5 }
        val bits = HolderDither.dither(mid, 2.0, pencils)
        val grey = HolderEngraving.levelsRgb(RgbTone(mid, mid, mid), 2.0) { _, _ -> pencils }
        assertTrue(grey.indices.all { (grey[it] == 0xffffffff.toInt()) == bits[it] })
    }

    @Test
    fun minMaxCompositeMovesBetweenTheTwoExtremes() {
        val tone = Tone.of(60, 60) { _, _ -> 0.5 }
        val pencils = HolderDither.pencils(3, spacing = 8.0)
        val atMin = HolderEngraving.ditherMinMax(tone, { _, _ -> pencils }, weight = Tone.of(60, 60) { _, _ -> 0.0 })
        val atMax = HolderEngraving.ditherMinMax(tone, { _, _ -> pencils }, weight = Tone.of(60, 60) { _, _ -> 1.0 })
        assertContentEquals(HolderDither.dither(tone, Double.NEGATIVE_INFINITY, pencils), atMin)
        assertContentEquals(HolderDither.dither(tone, Double.POSITIVE_INFINITY, pencils), atMax)
    }

    @Test
    fun variableStreamlinesCrowdIntoTheShadows() {
        // Top half dark, bottom half light; horizontal lines everywhere.
        val tone = Tone.of(80, 80) { _, y -> if (y < 40) 0.0 else 1.0 }
        val field = OrientationField.constant(80, 80, PI / 2)
        val lines = HolderEngraving.streamlines(field, 2.0, HolderEngraving.toneSpacing(tone, 2.0, 8.0, blur = 0), step = 1.0)
        val ys = lines.map { it.nodes[0].to.y.toDouble() }
        assertTrue(ys.count { it < 38 } > 2 * ys.count { it > 42 })
        // Strokes are cut where the tone is lighter than the cutoff.
        val cut = HolderEngraving.toneStrokes(tone, lines, cutoff = 0.5)
        assertTrue(cut.nodes.all { it.to.y.toDouble() < 40.5 })
    }

    @Test
    fun supersampledCmykKeepsSubpixelLineWidths() {
        // A 25% cyan line screen 4 pixels apart: each line is one pixel wide, which a binary
        // dither can only draw as whole pixels; at 4 x 4 points per pixel the mean stays 25%.
        val n = 32
        val flat = Tone.of(n, n) { _, _ -> 0.0 }
        val image = CmykTone(Tone.of(n, n) { _, _ -> 0.25 }, flat, flat, flat)
        val screen = HolderEngraving.screens(4.0, count = 1)
        val fine = HolderEngraving.ditherCmyk(image, 1.0, screen, supersample = 4)
        val red = fine.map { (it shr 16 and 255) / 255.0 }.average()
        assertEquals(0.75, red, 0.03)
        // Partly inked pixels exist only with supersampling.
        assertTrue(fine.any { val r = it shr 16 and 255; r in 1..254 })
        assertContentEquals(HolderEngraving.ditherCmyk(image, 1.0, screen), HolderEngraving.ditherCmyk(image, 1.0, screen, supersample = 1))
    }

    @Test
    fun plotMultipliesPensOntoWhite() {
        fun pen(ink: Ink, y: Double) = FLine().moveTo(0.0, y).lineTo(20.0, y).also {
            it.color = HolderEngraving.penColor(ink)
            it.thickness = 4.0
        }
        val px = HolderEngraving.plot(listOf(pen(Ink.CYAN, 10.0), pen(Ink.YELLOW, 10.0)), 20, 20, scale = 2.0)
        assertEquals(40 * 40, px.size)
        // Bare paper is white; cyan over yellow is green.
        assertEquals(0xffffffff.toInt(), px[0])
        val mid = px[20 * 40 + 20]
        assertTrue((mid shr 16 and 255) < 10 && (mid shr 8 and 255) > 140 && (mid and 255) < 10)
    }
}
