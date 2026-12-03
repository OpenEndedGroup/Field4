package afield.audio.analysis.waveform

import afield.audio.synth.Const
import afield.audio.synth.Signal
import afield.audio.synth.SynthContext
import kotlin.math.exp
import kotlin.math.floor

/**
 * An XY grid of baked elastic blends that can be swept while a note is sounding. Each voice uses
 * one phase accumulator and one shared progress coordinate across the grid, avoiding the beating
 * produced by crossfading independently clocked oscillators.
 */
class WaveformMorphGrid private constructor(
    private val cells: List<BakedWaveformMorph>,
    val resolution: Int,
    val durationSeconds: Double,
    val relativePitch: Boolean,
) {
    /**
     * Read both axes as Field signals in the interval 0 to 1. Controls can be wired to Params,
     * sequenced, or modulated. The duration stays fixed while navigating. Each source follows its
     * registered clock, indexed by common progress. Supply [baseHz] for a relative-pitch grid.
     */
    fun voice(
        x: Signal = Const(0.5f),
        y: Signal = Const(0.5f),
        baseHz: Double? = null,
        attackGain: Float = 1f,
        residualGain: Float = 1f,
    ): Signal {
        require(baseHz == null || (baseHz.isFinite() && baseHz > 0))
        require(relativePitch == (baseHz != null)) { "Provide a base frequency for a relative-pitch grid" }
        require(attackGain.isFinite() && residualGain.isFinite())
        return object : Signal() {
            private var elapsed = 0.0
            private var phase = 0.0
            private val bands = HarmonicBands(cells[0].lastBand)
            private var xBuffer = FloatArray(0)
            private var yBuffer = FloatArray(0)

            override fun generate(output: FloatArray, numFrames: Int, ctx: SynthContext) {
                if (xBuffer.size < numFrames) {
                    xBuffer = FloatArray(ctx.bufferSize)
                    yBuffer = FloatArray(ctx.bufferSize)
                }
                x.render(xBuffer, numFrames, ctx)
                y.render(yBuffer, numFrames, ctx)
                val dt = 1.0 / ctx.sampleRate
                val steps = resolution - 1
                val lastRow = cells[0].lastRow
                for (i in 0 until numFrames) {
                    if (elapsed >= durationSeconds) {
                        output[i] = 0f
                        continue
                    }
                    val px = steps * boundedControl(xBuffer[i])
                    val py = steps * boundedControl(yBuffer[i])
                    val ix = px.toInt().coerceAtMost(steps - 1)
                    val iy = py.toInt().coerceAtMost(steps - 1)
                    val u = px - ix
                    val v = py - iy
                    val offset = iy * resolution + ix
                    val a = cells[offset]
                    val b = cells[offset + 1]
                    val c = cells[offset + resolution]
                    val d = cells[offset + resolution + 1]

                    val progress = elapsed * lastRow / durationSeconds
                    val row = progress.toInt().coerceAtMost(lastRow - 1)
                    val t = progress - row
                    val logHz = bilinear(a.logPitch(row, t), b.logPitch(row, t), c.logPitch(row, t), d.logPitch(row, t), u, v)
                    val hz = exp(logHz) * (baseHz ?: 1.0)
                    bands.update(ctx.sampleRate / hz)
                    output[i] = bilinear(
                        a.sample(row, t, phase, bands, attackGain, residualGain),
                        b.sample(row, t, phase, bands, attackGain, residualGain),
                        c.sample(row, t, phase, bands, attackGain, residualGain),
                        d.sample(row, t, phase, bands, attackGain, residualGain),
                        u, v,
                    ).toFloat()
                    phase += hz * dt
                    phase -= floor(phase)
                    elapsed += dt
                }
            }
        }
    }

    companion object {
        /**
         * Precompute a grid using a caller-supplied weight mapping. Coordinates range from 0 to 1.
         * The default fixed duration is the mean source duration. Larger grids track the exact
         * elastic blend more closely between cells, with quadratic growth in bake time and space.
         */
        fun bake(
            registration: WaveformRegistration,
            resolution: Int = 5,
            relativePitch: Boolean = false,
            durationSeconds: Double = registration.sources.map { it.durationSeconds }.average(),
            weights: (x: Double, y: Double) -> WaveformMix,
        ): WaveformMorphGrid {
            require(resolution in 2..64 && durationSeconds.isFinite() && durationSeconds > 0)
            val cells = List(resolution * resolution) { i ->
                val x = (i % resolution).toDouble() / (resolution - 1)
                val y = (i / resolution).toDouble() / (resolution - 1)
                BakedWaveformMorph.bake(registration, weights(x, y), relativePitch)
            }
            return WaveformMorphGrid(cells, resolution, durationSeconds, relativePitch)
        }
    }
}

private fun boundedControl(value: Float): Double =
    if (value.isFinite()) value.toDouble().coerceIn(0.0, 1.0) else 0.5

private fun bilinear(a: Double, b: Double, c: Double, d: Double, x: Double, y: Double): Double =
    mix(mix(a, b, x), mix(c, d, x), y)
