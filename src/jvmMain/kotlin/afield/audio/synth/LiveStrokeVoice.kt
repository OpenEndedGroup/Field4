package afield.audio.synth

import afield.math.linalg.Vec2
import afield.ui.notation.PlayheadTrack
import afield.ui.notation.PolylinePath
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/**
 * The live mode of a stroke playhead: one [PlayheadTrack]'s playhead looping along its stroke on the
 * audio thread, sounding the stroke's height as pitch, for as long as the patch plays.
 *
 * Make one with [PlayheadTrack.liveVoice] and play it with `audio(voice)`. Redraw the stroke with
 * [StrokePlayheads.restroke][afield.ui.notation.StrokePlayheads.restroke] (or [restroke] here) from
 * box code at any time: the new geometry is handed over as an immutable path through one volatile
 * field, and the audio thread picks it up at the start of its next block, keeping the playhead at
 * the same fraction of the way along. The oscillator's phase runs on through the swap and its pitch
 * glides to the new height over [glideSeconds], so a restroke is heard as a glide, never a click.
 *
 * Nothing on the Runloop renders or advances this signal. What box code may read is [at] and
 * [position], a snapshot the audio thread publishes once per block.
 */
class LiveStrokeVoice(
    points: List<Vec2>,
    /** Seconds per trip along the stroke. */
    val passSeconds: Double = 4.0,
    /** The canvas heights mapped to [highMidi] and [lowMidi]: canvas y grows downwards, so [top] is high. */
    val top: Double,
    val bottom: Double,
    val lowMidi: Double = 48.0,
    val highMidi: Double = 72.0,
    /** Time constant of the pitch glide, in seconds. */
    val glideSeconds: Double = 0.03,
    /** Peak amplitude. */
    val gain: Double = 0.3,
    start: Double = 0.0,
    /** +1 runs from the stroke's first point to its last, -1 back. */
    val direction: Int = 1,
) : Signal() {
    init {
        require(passSeconds > 0) { "passSeconds must be > 0" }
        require(top != bottom) { "top and bottom must differ" }
        require(direction == 1 || direction == -1) { "direction is +1 or -1" }
    }

    // Written by any thread, read by the audio thread at the start of a block.
    @Volatile private var pending: PolylinePath? = PolylinePath(points)
    // Audio-thread state.
    private var path: PolylinePath = pending!!
    private var u = start.coerceIn(0.0, 1.0)
    private var phase = 0.0
    private var logFreq = Double.NaN
    /** Blocks in which a new stroke was taken up; for tests and the docs. */
    @Volatile var swaps: Int = 0
        private set

    /** Where the playhead is, as a fraction 0..1 of the stroke, as of the last block rendered. */
    @Volatile var at: Double = u
        private set

    /** The playhead's position on the canvas, as of the last block rendered. */
    @Volatile var position: Vec2 = path.at(u)
        private set

    /** Replaces the stroke; safe from any thread. Taken up at the audio thread's next block. */
    fun restroke(points: List<Vec2>) {
        pending = PolylinePath(points)
    }

    /** MIDI pitch for canvas height [y]. */
    fun midiAt(y: Double): Double = lowMidi + (highMidi - lowMidi) * ((bottom - y) / (bottom - top)).coerceIn(0.0, 1.0)

    override fun generate(output: FloatArray, numFrames: Int, ctx: SynthContext) {
        val next = pending
        if (next != null && next !== path) {
            path = next
            swaps++
        }
        pending = null
        val sr = ctx.sampleRate.toDouble()
        val du = direction / (passSeconds * sr)
        val k = 1.0 - exp(-1.0 / (glideSeconds * sr))
        for (i in 0 until numFrames) {
            val target = ln2Freq(midiAt(path.at(u).y.toDouble()))
            logFreq = if (logFreq.isNaN()) target else logFreq + k * (target - logFreq)
            output[i] = (gain * sin(2 * PI * phase)).toFloat()
            phase += 2.0.pow(logFreq) / sr
            phase -= floor(phase)
            u += du
            u -= floor(u)
        }
        at = u
        position = path.at(u)
    }

    private fun ln2Freq(midi: Double) = kotlin.math.log2(440.0) + (midi - 69.0) / 12.0
}

/**
 * This track's playhead as a [LiveStrokeVoice] at [bpm], starting where the playhead is now. The
 * track remembers it, so [StrokePlayheads.restroke][afield.ui.notation.StrokePlayheads.restroke]
 * redraws the voice's stroke along with the simulation's.
 */
fun PlayheadTrack.liveVoice(
    top: Double,
    bottom: Double,
    bpm: Double = 120.0,
    lowMidi: Double = 48.0,
    highMidi: Double = 72.0,
    gain: Double = 0.3,
): LiveStrokeVoice =
    LiveStrokeVoice(
        points, passSeconds = passBeats * 60.0 / bpm, top = top, bottom = bottom,
        lowMidi = lowMidi, highMidi = highMidi, gain = gain, start = at, direction = direction,
    ).also { liveVoices += it }
