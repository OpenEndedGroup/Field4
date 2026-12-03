package afield.audio.analysis.waveform

import afield.audio.synth.FFT
import afield.audio.synth.Signal
import afield.audio.synth.SynthContext
import afield.audio.synth.renderSignalsOffline
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln

/**
 * Independent weights for a registration. Each array has one entry per source and sums to one.
 * Only [shape] accepts negative values. [deformation] weights stay convex to prevent folds;
 * values outside the source range can be reached with [phaseStretch], which scales log speed.
 */
class WaveformMix(
    val shape: DoubleArray,
    val deformation: DoubleArray = shape,
    val pitch: DoubleArray = shape,
    val envelope: DoubleArray = shape,
    val time: DoubleArray = shape,
    val attack: DoubleArray = shape,
    val residual: DoubleArray = shape,
    val phaseStretch: Double = 1.0,
) {
    companion object {
        /** Use the same source balance across all seven components. */
        fun pair(amount: Double): WaveformMix = WaveformMix(doubleArrayOf(1 - amount, amount))
    }

    internal fun check(count: Int) {
        require(phaseStretch.isFinite())
        for ((index, weights) in listOf(shape, deformation, pitch, envelope, time, attack, residual).withIndex()) {
            require(weights.size == count && weights.all { it.isFinite() && (index == 0 || it >= 0.0) })
            require(abs(weights.sum() - 1) < 1e-8) { "Source weights must sum to one" }
        }
    }
}

/**
 * Immutable, reusable playback data. Construct with [bake] off the audio thread. Create a fresh
 * [voice] per note. The output rate comes from Field's audio context; source rates may differ.
 */
class BakedWaveformMorph private constructor(
    private val sources: List<WaveformSurface>,
    private val frames: List<Frame>,
    private val times: DoubleArray,
    private val attack: DoubleArray,
    private val residual: DoubleArray,
    val relativePitch: Boolean,
) {
    private class Frame(val sourceTimes: DoubleArray, val logHz: Double, val rms: Double, val bands: List<FloatArray>)

    val durationSeconds: Double get() = times.last()
    internal val lastRow: Int get() = times.lastIndex
    internal val lastBand: Int get() = frames[0].bands.lastIndex

    internal fun logPitch(row: Int, fraction: Double): Double =
        mix(frames[row].logHz, frames[row + 1].logHz, fraction)

    internal fun sample(
        row: Int,
        fraction: Double,
        phase: Double,
        bands: HarmonicBands,
        attackGain: Float,
        residualGain: Float,
    ): Double {
        val a = frames[row]
        val b = frames[row + 1]
        var output = 0.0
        if (bands.gain > 0.0) {
            val rms = mix(a.rms, b.rms, fraction)
            val first = bands.sample(a.bands, phase)
            val second = bands.sample(b.bands, phase)
            output = mix(first, second, fraction) * rms * bands.gain
        }
        for (k in sources.indices) {
            val t = mix(a.sourceTimes[k], b.sourceTimes[k], fraction)
            if (attackGain != 0f && attack[k] != 0.0) output += attackGain * attack[k] * sources[k].attackAt(t)
            if (residualGain != 0f && residual[k] != 0.0) output += residualGain * residual[k] * sources[k].residualAt(t)
        }
        return output
    }

    /**
     * A one-shot Field signal. Supply [baseHz] to keep relative pitch contours and transpose them
     * to a common base. Remainder layers follow time but retain their original pitch.
     */
    fun voice(baseHz: Double? = null, attackGain: Float = 1f, residualGain: Float = 1f): Signal {
        require(baseHz == null || (baseHz.isFinite() && baseHz > 0))
        require(relativePitch == (baseHz != null)) { "Provide a base frequency for relative-pitch bakes" }
        require(attackGain.isFinite() && residualGain.isFinite())
        return object : Signal() {
            private var elapsed = 0.0
            private var phase = 0.0
            private var row = 0
            private val bands = HarmonicBands(lastBand)

            override fun generate(output: FloatArray, numFrames: Int, ctx: SynthContext) {
                val dt = 1.0 / ctx.sampleRate
                for (i in 0 until numFrames) {
                    if (elapsed >= durationSeconds) {
                        output[i] = 0f
                        continue
                    }
                    while (row + 1 < times.lastIndex && elapsed >= times[row + 1]) row++
                    val fraction = (elapsed - times[row]) / (times[row + 1] - times[row])
                    val hz = exp(logPitch(row, fraction)) * (baseHz ?: 1.0)
                    bands.update(ctx.sampleRate / hz)
                    output[i] = sample(row, fraction, phase, bands, attackGain, residualGain).toFloat()
                    phase += hz * dt
                    phase -= floor(phase)
                    elapsed += dt
                }
            }
        }
    }

    /** Offline audition through the same signal graph used for real-time playback. */
    fun render(
        sampleRate: Int,
        baseHz: Double? = null,
        attackGain: Float = 1f,
        residualGain: Float = 1f,
    ): FloatArray = renderSignalsOffline(durationSeconds, voice(baseHz, attackGain, residualGain), sampleRate = sampleRate)[0]

    companion object {
        /**
         * Construct and bandlimit the completed morphed rows. Set [relativePitch] to bake each
         * voice's ratio to its median F0. In that mode supply a base frequency to [voice] or [render].
         */
        fun bake(registration: WaveformRegistration, weights: WaveformMix, relativePitch: Boolean = false): BakedWaveformMorph {
            weights.check(registration.sourceCount)
            val count = registration.sourceCount
            val sources = registration.sources
            val size = sources[0].phaseSamples
            val fft = FFT(size)
            val times = DoubleArray(registration.timeRows)
            val defaultPitch = sources.firstOrNull { it.referenceHz > 0.0 }?.referenceHz ?: 100.0
            val identity = PhaseWarp().phaseMap(size)
            val frames = List(registration.timeRows) { row ->
                val sourceTimes = registration.sourceTimes(row)
                times[row] = sourceTimes.indices.sumOf { weights.time[it] * sourceTimes[it] }
                val slices = registration.slices.map { it[row] }
                val active = slices.indices.filter { slices[it].rms > 1e-7 }
                val logHz = if (active.isEmpty()) ln(if (relativePitch) 1.0 else defaultPitch) else {
                    val total = active.sumOf { weights.pitch[it] }
                    val available = if (total > 1e-8) weights.pitch else DoubleArray(count) { 1.0 }
                    active.sumOf {
                        val reference = if (relativePitch) sources[it].referenceHz else 1.0
                        available[it] * ln(slices[it].hz / reference)
                    } / active.sumOf { available[it] }
                }
                val rms = slices.indices.sumOf { weights.envelope[it] * slices[it].rms }
                fun phaseMap(source: Int, stretch: Double): PhaseMap {
                    if (source == 0 && registration.reference == WaveformReference.FIRST_SOURCE) return identity
                    val warp = registration.phaseWarp(row, source)
                    return if (stretch == 1.0) warp.phaseMap(size) else warp.scaled(stretch).phaseMap(size)
                }

                val maps = slices.indices.map { phaseMap(it, 1.0) }
                val placement = if (weights.phaseStretch == 1.0) maps else
                    slices.indices.map { phaseMap(it, weights.phaseStretch) }
                // A source with no cyclic component contributes a zero row. Its sound is in the
                // attack and residual layers, which have separate weights.
                val shapes = slices.map { if (it.rms > 1e-7) it.shape else FloatArray(size) }
                val shape = blendWaveforms(shapes, maps, weights.shape, weights.deformation, placement)
                val mean = shape.average()
                for (i in shape.indices) shape[i] = (shape[i] - mean).toFloat()
                Frame(sourceTimes, logHz, rms, bandlimit(shape, fft))
            }
            return BakedWaveformMorph(sources, frames, times, weights.attack.copyOf(), weights.residual.copyOf(), relativePitch)
        }
    }
}

/** Per-voice scratch state for interpolating between harmonic limits without exceeding the budget. */
internal class HarmonicBands(private val last: Int) {
    private var lower = 0
    private var upper = 0
    private var fraction = 0.0
    var gain = 0.0
        private set

    fun update(samplesPerCycle: Double) {
        val allowed = 0.45 * samplesPerCycle
        gain = (allowed - 1.0).coerceIn(0.0, 1.0)
        if (gain == 0.0) return
        val position = ln(allowed) / LN2
        val octave = position.toInt()
        lower = (octave - 1).coerceIn(0, last)
        upper = octave.coerceIn(0, last)
        fraction = position - floor(position)
    }

    fun sample(rows: List<FloatArray>, phase: Double): Double {
        val first = periodicSample(rows[lower], phase)
        return if (upper == lower) first else mix(first, periodicSample(rows[upper], phase), fraction)
    }
}

private val LN2 = ln(2.0)

internal fun bandlimit(row: FloatArray, fft: FFT): List<FloatArray> {
    val spectrum = FloatArray(2 * row.size)
    fft.realToComplex(row, spectrum)
    fft.forward(spectrum)
    val scratch = FloatArray(spectrum.size)
    return List(row.size.countTrailingZeroBits()) { band ->
        val cutoff = 1 shl band
        spectrum.copyInto(scratch)
        for (k in cutoff + 1 until row.size - cutoff) {
            scratch[2 * k] = 0f
            scratch[2 * k + 1] = 0f
        }
        fft.inverse(scratch)
        FloatArray(row.size) { scratch[2 * it] }
    }
}
