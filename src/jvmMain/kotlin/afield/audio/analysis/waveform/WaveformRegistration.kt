package afield.audio.analysis.waveform

import afield.audio.synth.FFT
import afield.math.sequence.dynamicTimeWarp
import kotlin.math.ln
import kotlin.math.sqrt

/** Slow-time correspondence and fast-phase fitting resolution. */
data class WaveformRegistrationSettings(
    val timeRows: Int = 80,
    val timeRadius: Double = 0.27,
    val phaseHarmonics: Int = 4,
    val elastic: Boolean = true,
)

/**
 * Registers several analysed sounds to the first sound. Time maps use relative log pitch,
 * relative level, local level change and low harmonic magnitudes. Phase registration then
 * compares the actual normalized waveforms, row by row.
 */
class WaveformRegistration private constructor(
    internal val sources: List<WaveformSurface>,
    internal val times: Array<DoubleArray>,
    internal val slices: Array<List<WaveformSlice>>,
    internal val phases: Array<List<PhaseWarp>>,
) {
    val sourceCount: Int get() = sources.size
    val timeRows: Int get() = times[0].size

    /** Seconds on each source clock at this row in the shared time grid. */
    fun sourceTimes(row: Int): DoubleArray = DoubleArray(sourceCount) { times[it][row] }

    /** The phase map from the reference to [source] at one time row, before any mixing. */
    fun phaseWarp(row: Int, source: Int): PhaseWarp = phases[source][row]

    companion object {
        fun fit(
            sources: List<WaveformSurface>,
            settings: WaveformRegistrationSettings = WaveformRegistrationSettings(),
        ): WaveformRegistration {
            require(sources.size >= 2)
            val n = sources.first().phaseSamples
            require(sources.all { it.phaseSamples == n })
            require(settings.timeRows >= 2 && settings.timeRadius in 0.0..1.0 && settings.phaseHarmonics in 0..minOf(12, n / 4))
            val count = settings.timeRows
            val fft = FFT(n)
            val candidates = sources.map { source ->
                List(count) { row -> source.slice(source.durationSeconds * row / (count - 1)) }
            }
            val reference = describe(candidates.first(), sources[0].referenceHz, fft)
            val times = Array(sources.size) { source ->
                val positions = if (source == 0 || settings.timeRadius == 0.0) {
                    DoubleArray(count) { it.toDouble() / (count - 1) }
                } else {
                    val moving = describe(candidates[source], sources[source].referenceHz, fft)
                    val path = checkNotNull(dynamicTimeWarp(count, count, settings.timeRadius, stepPenalty = 0.035) { a, b ->
                        reference[a].indices.sumOf { k ->
                            val delta = reference[a][k] - moving[b][k]
                            delta * delta
                        }
                    }).path
                    val sums = DoubleArray(count)
                    val sizes = IntArray(count)
                    for (match in path) {
                        sums[match.first] += match.second
                        sizes[match.first]++
                    }
                    DoubleArray(count) { row ->
                        when (row) {
                            0 -> 0.0
                            count - 1 -> 1.0
                            // Leave a little linear time in the map to keep it strictly invertible.
                            else -> mix(sums[row] / sizes[row], row.toDouble(), 0.04) / (count - 1)
                        }
                    }
                }
                DoubleArray(count) { row -> positions[row] * sources[source].durationSeconds }
            }
            val slices = Array(sources.size) { source -> times[source].map(sources[source]::slice) }
            val identity = PhaseWarp()
            val phases = Array(sources.size) { source ->
                var previous: PhaseWarp? = null
                List(count) { row ->
                    val ref = slices[0][row]
                    val moving = slices[source][row]
                    if (source == 0 || !settings.elastic || ref.rms <= 1e-7 || moving.rms <= 1e-7) {
                        previous ?: identity
                    } else {
                        fitPhaseWarp(ref.shape, moving.shape, settings.phaseHarmonics, previous = previous).also { previous = it }
                    }
                }
            }
            return WaveformRegistration(sources.toList(), times, slices, phases)
        }
    }
}

private fun describe(slices: List<WaveformSlice>, referenceHz: Double, fft: FFT): List<DoubleArray> {
    val levels = slices.map { it.rms }.sorted()
    val peak = levels[(levels.size * 0.9).toInt()].coerceAtLeast(1e-5)
    val logLevels = slices.map { ln((it.rms / peak).coerceAtLeast(0.01)) }
    val buffer = FloatArray(fft.size * 2)
    return slices.mapIndexed { index, slice ->
        fft.realToComplex(slice.shape, buffer)
        fft.forward(buffer)
        val voiced = slice.rms > peak * 0.025 && referenceHz > 0.0
        DoubleArray(9) { k ->
            when (k) {
                0 -> if (voiced) 0.6 * ln(slice.hz / referenceHz) else 0.0
                1 -> 0.28 * logLevels[index]
                2 -> 0.20 * (logLevels[index] - logLevels[maxOf(0, index - 1)])
                3 -> if (voiced) 0.5 else 0.0
                else -> if (!voiced) 0.0 else {
                    val re = buffer[2 * (k - 3)].toDouble()
                    val im = buffer[2 * (k - 3) + 1].toDouble()
                    0.75 * sqrt(re * re + im * im) / fft.size
                }
            }
        }
    }
}

/**
 * Compare a conventional harmonic-domain morph with phase-domain registration. Interpolate each
 * FFT bin's magnitude and its shortest phase arc, carrying the other endpoint's phase for a
 * vanishing bin. Both rows must have the same power-of-two length.
 */
fun spectralWaveformBlend(first: FloatArray, second: FloatArray, amount: Double): FloatArray {
    require(first.size == second.size && first.size >= 4 && amount in 0.0..1.0)
    val n = first.size
    val fft = FFT(n)
    val a = FloatArray(n * 2)
    val b = FloatArray(n * 2)
    fft.realToComplex(first, a)
    fft.realToComplex(second, b)
    fft.forward(a)
    fft.forward(b)
    for (k in 1 until n / 2) {
        val ar = a[2 * k].toDouble()
        val ai = a[2 * k + 1].toDouble()
        val br = b[2 * k].toDouble()
        val bi = b[2 * k + 1].toDouble()
        val ma = sqrt(ar * ar + ai * ai)
        val mb = sqrt(br * br + bi * bi)
        val pa = if (ma > 1e-7) kotlin.math.atan2(ai, ar) else kotlin.math.atan2(bi, br)
        val pb = if (mb > 1e-7) kotlin.math.atan2(bi, br) else pa
        val delta = pb - pa
        val angle = pa + amount * kotlin.math.atan2(kotlin.math.sin(delta), kotlin.math.cos(delta))
        val mag = mix(ma, mb, amount)
        val re = (mag * kotlin.math.cos(angle)).toFloat()
        val im = (mag * kotlin.math.sin(angle)).toFloat()
        a[2 * k] = re
        a[2 * k + 1] = im
        a[2 * (n - k)] = re
        a[2 * (n - k) + 1] = -im
    }
    a[0] = mix(a[0].toDouble(), b[0].toDouble(), amount).toFloat()
    a[n] = mix(a[n].toDouble(), b[n].toDouble(), amount).toFloat()
    fft.inverse(a)
    return FloatArray(n) { a[2 * it] }
}
