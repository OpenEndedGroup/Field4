package afield.geometry.path

import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StringArtTest {

    private fun square(size: Double = 100.0): FLine =
        FLine().moveTo(0, 0).lineTo(size, 0).lineTo(size, size).lineTo(0, size).close()

    @Test
    fun pinsSitOnACircleAroundTheTarget() {
        val art = square().stringArt(strings = 0, pins = 40)
        assertEquals(40, art.pins.size)
        val radii = art.pins.map { hypot(it.x - 50.0, it.y - 50.0) }
        assertTrue(radii.all { it > 70.0 && it < 80.0 }, "pins on one circle outside the square: $radii")
        assertEquals(0, art.strings)
    }

    @Test
    fun theStringIsOneUnbrokenPathOfDistinctChords() {
        val art = square().stringArt(strings = 300, pins = 80)
        assertTrue(art.strings > 50, "a square outline should take many chords, got ${art.strings}")
        val chords = art.chords().map { (a, b) -> minOf(a, b) to maxOf(a, b) }
        assertEquals(chords.size, chords.toSet().size, "no chord is wound twice")
        val line = art.string()
        assertEquals(1, line.nodes.count { it is FLine.MoveTo })
        assertEquals(art.strings, line.nodes.count { it is FLine.LineTo })
        assertEquals(art.strings, art.chordLines().size, "one line per chord, so crossings composite")
        assertEquals(10, art.chordLines(upTo = 10).size)
    }

    @Test
    fun windsEveryStringAskedForUnlessToldToStop() {
        assertEquals(500, square().stringArt(strings = 500, pins = 100).strings)
        val stopped = square().stringArt(strings = 5000, pins = 60, stopWhenNoGain = true)
        assertTrue(stopped.strings < 5000, "stopWhenNoGain should end early, wound ${stopped.strings}")
    }

    @Test
    fun moreStringCoversMoreOfTheTarget() {
        val few = square().stringArt(strings = 20, pins = 120)
        val many = square().stringArt(strings = 400, pins = 120)
        assertTrue(many.remaining < few.remaining, "400 strings leave ${many.remaining}, 20 leave ${few.remaining}")
        assertTrue(many.remaining < 0.5, "a square's outline should be mostly covered, ${many.remaining} left")
    }

    @Test
    fun pinsFollowAnArbitraryFrame() {
        val frame = FLine().moveTo(-20, -20).lineTo(120, -20).lineTo(120, 120).lineTo(-20, 120).close()
        val art = square().stringArt(strings = 50, pins = 56, frame = frame)
        for (p in art.pins) {
            val onEdge = listOf(p.x + 20.0, p.x - 120.0, p.y + 20.0, p.y - 120.0).any { kotlin.math.abs(it) < 1e-3 }
            assertTrue(onEdge, "pin $p should lie on the frame")
        }
        // evenly spaced: 560 around, 10 apart
        val d = hypot(art.pins[1].x - art.pins[0].x.toDouble(), art.pins[1].y - art.pins[0].y.toDouble())
        assertEquals(10.0, d, 1e-3)
    }

    @Test
    fun filledTargetsWantChordsInside() {
        val outline = square().stringArt(strings = 200, pins = 100)
        val filled = square().stringArt(strings = 200, pins = 100, filled = true)
        // chord midpoints: a filled square pulls them into its middle, an outline toward its edges
        fun middling(a: StringArt) = a.chords().count { (i, j) ->
            val x = (a.pins[i].x + a.pins[j].x) / 2.0; val y = (a.pins[i].y + a.pins[j].y) / 2.0
            x in 25.0..75.0 && y in 25.0..75.0
        }
        assertTrue(middling(filled) > middling(outline), "filled ${middling(filled)} vs outline ${middling(outline)}")
    }

    @Test
    fun aPinPairAndItsSwapLandOnTheSameStripPoint() {
        val n = 40
        for (a in 0 until n) for (b in 0 until n) {
            if (a == b) continue
            val (m, k) = pinPairToStrip(a, b, n)
            assertEquals(pinPairToStrip(b, a, n), m to k, "{$a,$b} is unordered")
            assertTrue(m >= 0.0 && m < n / 2.0 && k > 0.0 && k < n.toDouble(), "($m, $k) in the domain")
            val (x, y) = stripToPinPair(m, k, n)
            val back = setOf(Math.floorMod(x.roundToInt(), n), Math.floorMod(y.roundToInt(), n))
            assertEquals(setOf(a, b), back, "strip point ($m, $k) maps back to {$a,$b}")
        }
    }

    @Test
    fun theStripsEdgesAreGluedWithAFlip() {
        val n = 60
        for (k in listOf(3.0, 17.5, 30.0, 51.0)) {
            val (a1, b1) = stripToPinPair(n / 2.0, k, n)
            val (a2, b2) = stripToPinPair(0.0, n - k, n)
            assertEquals(setOf(a1, b1), setOf(a2, b2), "(N/2, $k) and (0, N - $k) are one chord")
        }
        // diameters sit on the middle line, short chords near the edges
        assertEquals(n / 2.0, pinPairToStrip(7, 37, n).second, 1e-9)
        val near = pinPairToStrip(7, 9, n).second
        assertTrue(near < 3.0 || near > n - 3.0, "a short chord is near the rim, k = $near")
    }

    @Test
    fun aGeneratrixSamplesItsFamilyRoundTheRing() {
        val n = 100
        val cardioid = Generatrix(offset = 0.0, multiplier = 2.0)
        val chords = cardioid.chords(50, n)
        assertEquals(49, chords.size, "pin 0's chord 0->0 is a point and is dropped")
        assertEquals(2 to 4, chords.first(), "50 chords on 100 pins step t by 2")
        assertEquals(98 to 96, chords.last(), "the far end wraps round the ring")
        // a line on the torus: on the strip the gap grows steadily with the middle for t < N/2
        val gaps = (1 until 20).map { pinPairToStrip(it.toDouble(), 2.0 * it, n).second }
        assertTrue(gaps.zipWithNext().all { (p, q) -> q > p }, "gaps $gaps")
        val wavy = cardioid.copy(amplitude = 5.0, frequency = 3.0)
        val (_, b) = wavy.chordAt(1 / 12.0, n) // t = N / 12, a quarter of the third wave
        assertEquals(2 * n / 12.0 + 5.0, b, 1e-9)
        val arc = Generatrix(offset = 30.0, multiplier = 1.0, start = 10.0, span = 0.25)
        val arcChords = arc.chords(26, n)
        assertEquals(10 to 40, arcChords.first(), "an arc starts at its start pin")
        assertEquals(35 to 65, arcChords.last(), "and covers a quarter of the ring")
        val bent = arc.copy(harmonics = listOf(0.0, 4.0))
        assertEquals(30.0 + 4.0 + 0.25 * n / 4 + 10.0, bent.chordAt(0.25, n).second, 1e-9)
        val curve = wavy.stripCurve(n, 200.0, 200.0, samples = 400)
        assertTrue(curve.nodes.count { it is FLine.MoveTo } >= 1)
        assertTrue(curve.nodes.size >= 400)
    }

    @Test
    fun fittedFamiliesSpendTheBudgetAndCoverTheTarget() {
        val ring = FLine().moveTo(50, 0)
        for (i in 1..64) {
            val a = 2 * Math.PI * i / 64
            ring.lineTo(50 * kotlin.math.cos(a), 50 * kotlin.math.sin(a))
        }
        val fit = ring.stringArtGeneratrix(strings = 240, families = 2, pins = 120, resolution = 120, iterations = 4)
        assertEquals(2, fit.generatrices.size)
        assertTrue(fit.strings in 200..240, "about the budget, got ${fit.strings}")
        assertTrue(fit.remaining < 0.6, "a ring is an envelope of equal chords, ${fit.remaining} left")
        val greedyFew = ring.stringArt(strings = 10, pins = 120, resolution = 120)
        assertTrue(fit.remaining < greedyFew.remaining)
    }
}
