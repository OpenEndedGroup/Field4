package afield.audio.synth

import afield.math.linalg.vec
import afield.ui.notation.MeetingRule
import afield.ui.notation.PlayheadTrack
import afield.ui.notation.StrokePlayheads
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * [LiveStrokeVoice] rendered block by block as the audio engine renders it, with a restroke
 * arriving between blocks: the swap is taken up on the rendering side, the waveform stays
 * continuous across it, and the pitch settles on the new stroke's height.
 */
class LiveStrokeVoiceTest {
    private val sr = 48_000f
    private val block = 256

    private fun render(v: LiveStrokeVoice, blocks: Int, at: Int = -1, swap: () -> Unit = {}): FloatArray {
        val ctx = SynthContext(sr, block)
        val out = FloatArray(blocks * block)
        val buf = FloatArray(block)
        for (b in 0 until blocks) {
            if (b == at) swap()
            v.render(buf, block, ctx)
            System.arraycopy(buf, 0, out, b * block, block)
            ctx.advanceCycle()
        }
        return out
    }

    private fun freq(midi: Double) = 440.0 * 2.0.pow((midi - 69.0) / 12.0)

    @Test
    fun restrokeGlidesWithoutADiscontinuity() {
        // A flat stroke at the bottom (MIDI 48), redrawn as a flat stroke at the top (MIDI 72).
        val v = LiveStrokeVoice(listOf(vec(0, 100), vec(100, 100)), passSeconds = 2.0, top = 0.0, bottom = 100.0, gain = 0.3)
        val swapBlock = 188 // ~1.0 s
        val out = render(v, 375, at = swapBlock) { v.restroke(listOf(vec(0, 0), vec(100, 0))) }
        assertEquals(1, v.swaps)
        // A sine of amplitude A at f moves at most 2*pi*f*A/sr per sample; the highest pitch here is MIDI 72.
        val bound = 2 * PI * freq(72.0) * 0.3 / sr
        val s0 = swapBlock * block
        val jumps = (s0 - 2400 until s0 + 4800).map { abs(out[it] - out[it - 1]).toDouble() }
        val maxJump = jumps.max()
        println("live restroke: max sample jump across the swap %.5f, bound %.5f".format(maxJump, bound))
        assertTrue(maxJump <= bound * 1.01, "max jump $maxJump over the sine's own bound $bound")
        // Before: MIDI 48; after the glide: MIDI 72, counted from zero crossings over half a second.
        fun hz(from: Int, n: Int): Double {
            var c = 0
            for (i in from + 1 until from + n) if (out[i - 1] < 0 && out[i] >= 0) c++
            return c * sr / n.toDouble()
        }
        assertEquals(freq(48.0), hz(s0 - 24_000, 24_000), 3.0)
        assertEquals(freq(72.0), hz(s0 + 4_800, 24_000), 3.0)
        // Level is the sine's: A / sqrt 2.
        val rms = sqrt(out.map { it.toDouble() * it }.average())
        assertEquals(0.3 / sqrt(2.0), rms, 0.005)
    }

    @Test
    fun strokePlayheadsRestrokeReachesTheLiveVoiceAndKeepsItsPlace() {
        val track = PlayheadTrack("h", listOf(vec(0, 100), vec(100, 100)), passBeats = 4.0)
        val seq = StrokePlayheads(listOf(track), MeetingRule.Crossing(0.1))
        val v = track.liveVoice(top = 0.0, bottom = 100.0, bpm = 120.0) // 2 s a trip
        render(v, 94) // ~0.5 s: a quarter of the way
        val before = v.at
        seq.restroke("h", listOf(vec(0, 0), vec(100, 0)))
        assertEquals(0, v.swaps, "a restroke is taken up by the audio side, not by the caller")
        render(v, 1)
        assertEquals(1, v.swaps)
        assertEquals(before + block / (2.0 * sr), v.at, 1e-6)
        assertEquals(0.0, v.position.y.toDouble(), 1e-6)
    }

    @Test
    fun aRestrokeIssuedDuringABlockIsTakenUpByTheNext() {
        val v = LiveStrokeVoice(listOf(vec(0, 100), vec(100, 100)), passSeconds = 2.0, top = 0.0, bottom = 100.0)
        var issued = false
        // The restroke lands while block 10 is rendering, after that block has taken up what was pending.
        var block = 0
        v.afterTakeUp = { if (block++ == 10 && !issued) { issued = true; v.restroke(listOf(vec(0, 0), vec(100, 0))) } }
        render(v, 10)
        assertEquals(0, v.swaps)
        render(v, 1)
        assertTrue(issued)
        assertEquals(0, v.swaps, "issued mid-block: not taken up by the block it arrived in")
        assertEquals(100.0, v.position.y.toDouble(), 1e-6)
        render(v, 1)
        assertEquals(1, v.swaps, "the next block takes it up")
        assertEquals(0.0, v.position.y.toDouble(), 1e-6)
    }

    @Test
    fun rerunningTheLiveBoxLeavesOneVoiceOnTheTrack() {
        val track = PlayheadTrack("h", listOf(vec(0, 100), vec(100, 100)), passBeats = 4.0)
        val voices = (1..5).map { track.liveVoice(top = 0.0, bottom = 100.0) }
        assertEquals(1, track.liveVoices.size)
        assertTrue(track.liveVoices.values.single() === voices.last())
        StrokePlayheads(listOf(track), MeetingRule.Crossing(0.1)).restroke("h", listOf(vec(0, 0), vec(100, 0)))
        render(voices.last(), 1)
        assertEquals(1, voices.last().swaps)
        assertEquals(0, voices.first().swaps, "a replaced voice is no longer redrawn")
    }
}
