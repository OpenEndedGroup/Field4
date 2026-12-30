package afield.audio.synth

import afield.audio.modal.drumMesh
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The bowed string judged by its physics: Helmholtz motion, Schelleng's wedge, pitch, sympathy, harmonics, stability. */
class BowedStringsTest {
    private val g = BowedString.violin[0]

    private fun rms(x: FloatArray, a: Int, b: Int) = sqrt((a until b).sumOf { x[it].toDouble() * x[it] } / (b - a))

    /** Level in dB of the sine at [hz] in x[a, b). */
    private fun level(x: FloatArray, hz: Double, a: Int, b: Int, sr: Double = 48_000.0): Double {
        var re = 0.0; var im = 0.0
        for (i in a until b) {
            val w = 0.5 - 0.5 * cos(2 * PI * (i - a) / (b - a)); val p = 2 * PI * hz * i / sr
            re += w * x[i] * cos(p); im += w * x[i] * sin(p)
        }
        return 20 * log10(hypot(re, im) * 4 / (b - a) + 1e-12)
    }

    @Test
    fun anOpenStringSlipsOnceAPeriodForAboutTheBowsShareOfIt() {
        for (rosin in Rosin.entries) for (position in listOf(0.08, 0.13)) {
            val r = bowOneString(g, speed = 0.2, force = 0.5, position = position, rosin = rosin, started = true, seconds = 0.8)
            assertEquals(BowedMotion.Helmholtz, r.motion, "$rosin at $position")
            // Hot rosin lets go twice in the odd period, so its count runs a little over one.
            assertEquals(1.0, r.slipsPerPeriod, 0.12)
            assertEquals(position, r.slipWidth, 0.03, "$rosin at $position")
            // Rounded corners: the hair is off the string for longer than the sharp corner's share.
            assertTrue(r.slipFraction in position..position + 0.09, "$rosin at $position: slip fraction ${r.slipFraction}")
        }
    }

    @Test
    fun aDraggedPointerBowsAndLetsGoWhenItStops() {
        val b = BowedStrings(pitch = Param(55f))
        // A pointer that reports sixty times a second for a second, at 0.2 metres a second.
        var bowing = 0.0; var after = 0L
        bowedRender(2.0, b, blockFrames = 800, eachBlock = {
            val t = it.frame / 48_000.0
            if (t < 1.0) { it.drag(0.2 * t, 0.4); bowing = it.picture?.bowSpeed ?: 0.0 } else if (t > 1.4) after = it.picture?.frame ?: 0L
        })
        assertEquals(0.2, bowing, 0.02)
        assertTrue(after in 48_000..60_000, "the bow lifts within a quarter of a second, not at $after")
    }

    @Test
    fun startsFromRest() {
        val r = bowOneString(g, speed = 0.3, force = BowedStrings.noteForce(0.3, 0.13, g.impedance, 0.5, Rosin.Curve), position = 0.13, seconds = 0.8)
        assertEquals(BowedMotion.Helmholtz, r.motion)
        assertTrue(r.settledAfter < 0.4, "settled after ${r.settledAfter} s")
    }

    @Test
    fun tooHeavyGratesAndTooLightSlipsTwice() {
        fun at(force: Double) = bowOneString(g, speed = 0.2, force = force, position = 0.08, started = true, seconds = 0.6).motion
        assertEquals(BowedMotion.Raucous, at(2 * schellengMost(g, 0.2, 0.08)))
        assertEquals(BowedMotion.Helmholtz, at(0.4))
        assertEquals(BowedMotion.ManySlips, at(0.3 * schellengLeast(g, 0.2, 0.05, BowedBody.violin())))
    }

    @Test
    fun soundsTheNoteAskedFor() {
        for (string in BowedString.violin) for (up in listOf(0, 3, 7)) {
            val midi = string.midi + up
            val r = bowOneString(string, 0.3, BowedStrings.noteForce(0.3, 0.13, string.impedance, 0.5, Rosin.Curve), 0.13, midi = midi, seconds = 1.0)
            assertTrue(abs(r.cents) < 12, "$midi is ${r.cents} cents out")
        }
    }

    @Test
    fun halvingTheStepChangesLittle() {
        val a = bowOneString(g, 0.2, 0.4, 0.13, started = true, seconds = 0.8)
        val b = bowOneString(g, 0.2, 0.4, 0.13, started = true, seconds = 0.8, rate = 192_000.0)
        assertEquals(a.slipFraction, b.slipFraction, 0.01)
        assertEquals(a.cents, b.cents, 1.0)
    }

    @Test
    fun theBlockSizeDoesNotMatter() {
        fun take(block: Int) = bowedRender(
            0.5, BowedStrings(pitch = Param(0f).modulate(SineOsc(freq = Param(6f)) * 0.2f), touch = Param(0f).modulate(SineOsc(freq = Param(3f)) * 0.5f)), block,
        ) {
            noteOn(57, 0.6, 0); noteOn(64, 0.8, 7_001); noteOff(64, 15_003)
            stroke(BowStroke(listOf(BowStroke.Moment(0.0, 0.2, 0.3), BowStroke.Moment(0.1, -0.2, 0.3, 0.1, 2.0))), 17_777)
        }
        val whole = take(256)
        for (block in listOf(1, 64, 500)) assertContentEquals(whole.left, take(block).left, "block $block")
    }

    @Test
    fun nothingBreaksIt() {
        val odd = listOf(0f, -5f, 1e-6f, 3f, 1e4f, Float.NaN, Float.POSITIVE_INFINITY)
        val dice = java.util.Random(4)
        fun any() = Param(odd[dice.nextInt(odd.size)]).modulate(SineOsc(freq = Param(200f * dice.nextFloat())) * (10f * dice.nextFloat()))
        repeat(30) { k ->
            val b = BowedStrings(
                speed = any(), force = any(), position = any(), pitch = Param(60f).modulate(SineOsc(freq = Param(30f)) * 40f), string = any(),
                touch = any(), touchAt = any(), unevenness = any(), rosin = Rosin.entries[k % 2], torsion = k % 3 != 0,
            )
            val r = bowedRender(0.3, b)
            assertTrue(r.left.all { it.isFinite() && abs(it) <= 1f } && r.right.all { it.isFinite() }, "setting $k")
        }
    }

    @Test
    fun itRingsDownWhenTheBowLifts() {
        val r = bowedRender(5.0, BowedStrings(room = Param(0f))) { noteOn(55, 0.6, 0); noteOff(55, 48_000) }.mono
        val playing = rms(r, 36_000, 48_000); val later = rms(r, 96_000, 108_000); val end = rms(r, 220_000, 240_000)
        assertTrue(playing > 0.01, "played at $playing")
        assertTrue(later < playing / 2 && end < later / 2, "$playing, $later, $end")
    }

    @Test
    fun openStringsAnswerTheirOwnNote() {
        // A D played on the G string sets the open D ringing, and a C sharp does not.
        fun openD(midi: Int): Double {
            val b = BowedStrings(room = Param(0f))
            bowedRender(1.0, b) { noteOn(midi, 0.6, 0, onString = 0) }
            return 10 * log10(b.energies[1] / b.energies[0])
        }
        val d = openD(62); val cSharp = openD(61); val dSharp = openD(63)
        assertTrue(d > cSharp + 15 && d > dSharp + 15, "the open D holds $d dB of the G string's energy under a D, $cSharp under C sharp, $dSharp under D sharp")
    }

    @Test
    fun aLightFingerInTheMiddleGivesTheOctave() {
        fun take(touch: Float) = bowedRender(
            1.2, BowedStrings(speed = Param(0.3f), force = Param(0.35f), position = Param(0.09f), pitch = Param(55f), touch = Param(touch), room = Param(0f), unevenness = Param(0f)),
        ).mono
        val plain = take(0f); val light = take(0.3f)
        fun octaveOverNote(x: FloatArray) = level(x, 392.0, 33_600, 57_600) - level(x, 196.0, 33_600, 57_600)
        assertTrue(octaveOverNote(light) > octaveOverNote(plain) + 25, "${octaveOverNote(plain)} dB plain, ${octaveOverNote(light)} dB touched")
    }

    @Test
    fun rosinCoolsAndHardensAgain() {
        val r = RosinContact(Rosin.Thermal, 1 / 96_000.0)
        assertEquals(1.2, r.limit, 0.03)
        repeat(960) { r.warm(1.5, r.mu(1.5)) }
        val hot = r.temperature; val weak = r.limit
        assertTrue(hot in 15.0..70.0 && weak < 0.8, "$hot degrees, limit $weak")
        repeat(9_600) { r.warm(0.0, 0.0) }
        assertTrue(r.temperature < hot / 4 && r.limit > weak + 0.2, "${r.temperature} degrees, limit ${r.limit}")
    }

    @Test
    fun aDrawnOutlineIsABody() {
        val square = drumMesh(doubleArrayOf(0.0, 0.0, 1.0, 0.0, 1.0, 1.3, 0.0, 1.3), 0.12).modes(24)
        val body = BowedBody.drawn(square, 0.4, 0.55)
        assertEquals(270.0, body.hz.first(), 1e-6)
        val r = bowedRender(0.6, BowedStrings(body = body)) { noteOn(62, 0.6, 0) }
        assertTrue(r.peak > 0.001f && r.left.all { it.isFinite() })
    }

    @Test
    fun thePictureIsThePeriodThatWasPlayed() {
        val b = BowedStrings(speed = Param(0.25f), force = Param(0.5f), pitch = Param(55f), unevenness = Param(0f))
        bowedRender(1.0, b)
        val p = assertNotNull(b.picture)
        assertEquals(196.0, p.hz, 0.01)
        assertTrue(p.slipFraction in 0.1..0.22, "slip fraction ${p.slipFraction}")
        // A travelling corner: the place of greatest displacement moves along the string.
        val peaks = (0 until 8).map { p.shape(it / 8.0, 101).let { y -> y.indices.maxByOrNull { i -> abs(y[i]) }!! } }
        assertTrue(peaks.max() - peaks.min() > 40, "peaks at $peaks")
        assertTrue(p.shape(0.3).let { it.first() == 0f && abs(it.last()) < 1e-6 })
    }

    @Test
    fun aPenIsABow() {
        val pen = (0..100).map { afield.ui.visualization.PenSample(it / 100.0, -1 + 2 * it / 100.0, 0.0, pressure = if (it == 100) 0.0 else 0.5) }
        val s = BowStroke.fromPen(pen, metres = 0.3, lightest = 0.1, hardest = 1.0)
        val mid = s.moments[50]
        assertEquals(0.6, mid.speed, 1e-6)
        assertEquals(0.1 * sqrt(10.0), mid.force, 1e-6)
        assertEquals(0.13, mid.position, 1e-6)
        assertEquals(0.0, s.moments.last().force)
        assertTrue(bowedRender(1.0, BowedStrings()) { stroke(s, 0) }.peak > 0.01f)
    }
}
