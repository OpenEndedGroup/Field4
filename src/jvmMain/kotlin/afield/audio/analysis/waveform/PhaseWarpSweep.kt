package afield.audio.analysis.waveform

import afield.audio.synth.FFT
import afield.audio.synth.Signal
import afield.audio.synth.SynthContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * A single cycle placed on a time-varying phase map. The cycle's values are preserved under the
 * map. Each resulting row is centered, level-matched and bandlimited after warping.
 */
class PhaseWarpSweep private constructor(
    private val rows: List<List<FloatArray>>,
    val durationSeconds: Double,
) {
    /**
     * Play the sweep at a fixed oscillator pitch. [startSeconds] is an offset into the warp timeline,
     * so successive notes can share its clock. Each voice starts its own oscillator phase and holds
     * the final warp after the end of the timeline.
     */
    fun voice(hz: Double, startSeconds: Double = 0.0): Signal {
        require(hz.isFinite() && hz > 0)
        require(startSeconds.isFinite() && startSeconds in 0.0..durationSeconds)
        val rowsPerSecond = rows.lastIndex / durationSeconds
        return object : Signal() {
            private var rowPosition = (startSeconds / durationSeconds) * rows.lastIndex
            private var phase = 0.0
            private val bands = HarmonicBands(rows.first().lastIndex)

            override fun generate(output: FloatArray, numFrames: Int, ctx: SynthContext) {
                bands.update(ctx.sampleRate / hz)
                val phaseStep = hz / ctx.sampleRate
                val rowStep = rowsPerSecond / ctx.sampleRate
                for (i in 0 until numFrames) {
                    val row = rowPosition.toInt().coerceAtMost(rows.lastIndex - 1)
                    output[i] = if (bands.gain == 0.0) 0f else {
                        val a = bands.sample(rows[row], phase)
                        val b = bands.sample(rows[row + 1], phase)
                        (mix(a, b, rowPosition - row) * bands.gain).toFloat()
                    }
                    rowPosition = (rowPosition + rowStep).coerceAtMost(rows.lastIndex.toDouble())
                    phase += phaseStep
                    phase -= floor(phase)
                }
            }
        }
    }

    companion object {
        /**
         * Sample an authored [warpAt] in seconds, from zero through [durationSeconds], offline.
         * [cycle] supplies one turn without a duplicated endpoint. [rowsPerSecond] controls
         * temporal resolution. A generous control resolution helps fast changes, whose sidebands
         * can still exceed the playback bandwidth.
         */
        fun bake(
            cycle: FloatArray,
            durationSeconds: Double,
            rowsPerSecond: Double = 64.0,
            warpAt: (Double) -> PhaseWarp,
        ): PhaseWarpSweep {
            require(cycle.size >= 16 && cycle.size.countOneBits() == 1 && cycle.all { it.isFinite() })
            require(durationSeconds.isFinite() && durationSeconds > 0)
            require(rowsPerSecond.isFinite() && rowsPerSecond > 0)
            val segments = ceil(durationSeconds * rowsPerSecond)
            require(segments in 1.0..Int.MAX_VALUE - 1.0)
            val count = segments.toInt()
            val mean = cycle.average()
            val rms = sqrt(cycle.sumOf { (it - mean) * (it - mean) } / cycle.size)
            val fft = FFT(cycle.size)
            val rows = List(count + 1) { row ->
                val map = warpAt(durationSeconds * (row.toDouble() / count)).phaseMap(cycle.size)
                val placed = DoubleArray(cycle.size) { phase ->
                    periodicSample(cycle, map.inverse(phase.toDouble() / cycle.size))
                }
                val center = placed.average()
                val energy = sqrt(placed.sumOf { (it - center) * (it - center) } / placed.size)
                val gain = if (energy > 1e-12) rms / energy else 0.0
                val normalized = FloatArray(cycle.size) { i -> ((placed[i] - center) * gain).toFloat() }
                bandlimit(normalized, fft)
            }
            return PhaseWarpSweep(rows, durationSeconds)
        }
    }
}
