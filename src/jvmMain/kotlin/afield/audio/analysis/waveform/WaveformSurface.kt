package afield.audio.analysis.waveform

import afield.audio.synth.PatF0Frame
import afield.audio.synth.patF0Frames
import afield.audio.synth.patHzToMidi
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Parameters for pitch-synchronous analysis of a monophonic buffer. */
data class WaveformAnalysis(
    val minHz: Double = 75.0,
    val maxHz: Double = 1_500.0,
    val phaseSamples: Int = 128,
    val pitchHopSeconds: Double = 0.01,
    val minimumPeriodicity: Double = 0.72,
    val attackSeconds: Double = 0.04,
)

/** One slice through a waveform surface. The shape is zero-mean and approximately unit RMS. */
data class WaveformSlice(val hz: Double, val rms: Double, val shape: FloatArray)

/** Additive snapshots of the non-periodic part of a waveform surface, on its original clock. */
data class WaveformRemainder(val transients: FloatArray, val bed: FloatArray)

private data class Cycle(
    val center: Double,
    val rotation: Double,
    val rms: Double,
    val shape: FloatArray,
)

/**
 * Offline decomposition of mono audio into pitch, normalized cycles, and two additive remainder
 * layers. Query times are in seconds and phases in cycles. Array accessors return copies.
 */
class WaveformSurface private constructor(
    val sampleRate: Int,
    val phaseSamples: Int,
    private val length: Int,
    pitchFrames: List<PatF0Frame>,
    private val tracked: List<PatF0Frame>,
    private val cycles: List<Cycle>,
    private val periodicSignal: FloatArray,
    private val onset: FloatArray,
    private val remainder: FloatArray,
) {
    val pitchFrames: List<PatF0Frame> = java.util.Collections.unmodifiableList(pitchFrames)
    val durationSeconds: Double get() = length.toDouble() / sampleRate
    val cycleCount: Int get() = cycles.size
    val voicedFraction: Double get() = pitchFrames.count { it.voiced }.toDouble() / maxOf(1, pitchFrames.size)
    val referenceHz: Double = tracked.filter { it.voiced }.map { it.hz }.sorted().let {
        if (it.isEmpty()) 0.0 else it[it.size / 2]
    }

    fun periodic(): FloatArray = periodicSignal.copyOf()
    fun attack(): FloatArray = onset.copyOf()
    fun residual(): FloatArray = remainder.copyOf()

    /**
     * Split the entire remainder at caller-supplied attacks, even within a long phrase.
     * Each window starts at an entry in [onsetsSeconds], spans [attackSeconds], and tapers
     * at each edge. Overlapping windows take their maximum so the split still adds back.
     * Resynthesize [WaveformRemainder.bed] with a noise source to remove the original waveform phase.
     */
    fun splitRemainder(
        onsetsSeconds: List<Double>,
        attackSeconds: Double = 0.10,
        taperSeconds: Double = 0.006,
    ): WaveformRemainder {
        require(attackSeconds.isFinite() && attackSeconds > 0)
        require(taperSeconds.isFinite() && taperSeconds in 0.0..(attackSeconds * 0.5))
        require(onsetsSeconds.all { it.isFinite() && it >= 0 && it < durationSeconds })
        val size = (attackSeconds * sampleRate).roundToInt().coerceIn(1, length)
        val ramp = (taperSeconds * sampleRate).roundToInt()
        val mask = FloatArray(length)
        for (seconds in onsetsSeconds) {
            val start = (seconds * sampleRate).roundToInt().coerceAtMost(length - 1)
            for (i in 0 until minOf(size, length - start)) {
                val edge = minOf(i, size - 1 - i)
                val t = if (ramp == 0) 1f else (edge.toFloat() / ramp).coerceAtMost(1f)
                mask[start + i] = maxOf(mask[start + i], t * t * (3f - 2f * t))
            }
        }
        val transients = FloatArray(length)
        val bed = FloatArray(length)
        for (i in 0 until length) {
            val excess = onset[i] + remainder[i]
            transients[i] = excess * mask[i]
            bed[i] = excess - transients[i]
        }
        return WaveformRemainder(transients, bed)
    }

    /** Native timing and phase; the additive layers can be auditioned separately. */
    fun reconstruct(attackGain: Float = 1f, residualGain: Float = 1f): FloatArray =
        FloatArray(length) { periodicSignal[it] + attackGain * onset[it] + residualGain * remainder[it] }

    /** Estimate pitch, gated RMS, and periodic shape at a source time. */
    fun slice(seconds: Double): WaveformSlice {
        require(seconds.isFinite())
        val x = (seconds * sampleRate).coerceIn(0.0, (length - 1).toDouble())
        val evidence = pitchAt(tracked, x)
        if (cycles.isEmpty()) return WaveformSlice(evidence.first, 0.0, FloatArray(phaseSamples))
        val index = lowerCycle(cycles, x)
        val first = cycles[index]
        val second = cycles[minOf(index + 1, cycles.lastIndex)]
        val t = cycleFraction(first, second, x)
        val shape = FloatArray(phaseSamples) { i -> mix(first.shape[i].toDouble(), second.shape[i].toDouble(), t).toFloat() }
        val rms = evidence.second * mix(first.rms, second.rms, t)
        return WaveformSlice(evidence.first, rms, shape)
    }

    internal fun attackAt(seconds: Double): Double = sampleAt(onset, seconds * sampleRate)
    internal fun residualAt(seconds: Double): Double = sampleAt(remainder, seconds * sampleRate)

    companion object {
        /**
         * Run Field's YIN on the source, integrate the voiced pitch, and resample each cycle.
         * Circular alignment removes phase drift between adjacent tables. During native reconstruction
         * the unwrapped rotation is subtracted from the oscillator clock to preserve source phase.
         * The difference between input and periodic synthesis is split at a smoothly tapered attack.
         */
        fun analyze(samples: FloatArray, sampleRate: Int, settings: WaveformAnalysis = WaveformAnalysis()): WaveformSurface =
            analyzeFrames(samples, sampleRate, settings) { hop ->
                val longestPeriod = (sampleRate / settings.minHz).toInt()
                if (longestPeriod > samples.size / 3) emptyList() else {
                    patF0Frames(samples, sampleRate, settings.minHz, settings.maxHz, hop = hop,
                        periodicity = settings.minimumPeriodicity)
                }
            }

        /**
         * Analyze a waveform against a pitch contour from a score or another detector.
         * [pitchHzAt] is evaluated at the configured pitch hop, with time in seconds. Return
         * a positive frequency below Nyquist for a pitched region and null for a rest. The
         * supplied contour governs the analysis even when the recording is inharmonic.
         */
        fun analyzeWithPitch(
            samples: FloatArray,
            sampleRate: Int,
            settings: WaveformAnalysis = WaveformAnalysis(),
            pitchHzAt: (Double) -> Double?,
        ): WaveformSurface = analyzeFrames(samples, sampleRate, settings) { hop ->
            (samples.indices step hop).map { i ->
                val hz = pitchHzAt(i.toDouble() / sampleRate)
                require(hz == null || (hz > 0 && hz < sampleRate / 2.0)) { "Invalid guided pitch at sample $i: $hz" }
                val start = (i - hop / 2).coerceAtLeast(0)
                val end = (i + (hop + 1L) / 2).coerceAtMost(samples.size.toLong()).toInt()
                var energy = 0.0
                for (j in start until end) energy += samples[j].toDouble() * samples[j]
                PatF0Frame(start, i, end - start, hz ?: 0.0, patHzToMidi(hz ?: 0.0),
                    confidence = if (hz == null) 0.0 else 1.0,
                    rms = sqrt(energy / (end - start)), voiced = hz != null)
            }
        }

        private fun analyzeFrames(
            samples: FloatArray,
            sampleRate: Int,
            settings: WaveformAnalysis,
            pitchFrames: (hop: Int) -> List<PatF0Frame>,
        ): WaveformSurface {
            require(sampleRate > 0 && samples.isNotEmpty() && samples.all { it.isFinite() })
            require(settings.minHz.isFinite() && settings.minHz > 0 && settings.maxHz > settings.minHz && settings.maxHz < sampleRate / 2.0)
            require(settings.phaseSamples >= 16 && settings.phaseSamples.countOneBits() == 1)
            require(settings.pitchHopSeconds.isFinite() && settings.pitchHopSeconds > 0)
            require(settings.minimumPeriodicity in 0.0..1.0)
            require(settings.attackSeconds.isFinite() && settings.attackSeconds >= 0)
            val hop = (sampleRate * settings.pitchHopSeconds).toInt().coerceAtLeast(1)
            val frames = pitchFrames(hop)
            // A changing lag changes the position measured by YIN. Sort actual centres before interpolation.
            val tracked = frames.sortedBy { it.measuredCenterSample }.distinctBy { it.measuredCenterSample }
            val period = FloatArray(samples.size)
            val cycles = ArrayList<Cycle>()
            if (tracked.any { it.voiced }) {
                val phase = DoubleArray(samples.size)
                val gate = DoubleArray(samples.size)
                var clockHz = tracked.first { it.voiced }.hz
                for (i in samples.indices) {
                    val (hz, wet) = pitchAt(tracked, i.toDouble())
                    if (hz > 0.0) clockHz = hz
                    if (i < phase.lastIndex) phase[i + 1] = phase[i] + clockHz / sampleRate
                    gate[i] = wet
                }
                var start = 0.0
                var turn = 1
                for (i in 1 until phase.size) {
                    if (phase[i] < turn) continue
                    val end = i - (phase[i] - turn) / (phase[i] - phase[i - 1])
                    val center = (start + end) * 0.5
                    if (gate[center.toInt()] > 0.0 || gate[start.toInt()] > 0.0 || gate[end.toInt()] > 0.0) {
                        val shape = FloatArray(settings.phaseSamples) { k ->
                            sampleAt(samples, mix(start, end, k.toDouble() / settings.phaseSamples)).toFloat()
                        }
                        val dc = shape.average()
                        val rms = sqrt(shape.sumOf { (it - dc) * (it - dc) } / shape.size)
                        for (k in shape.indices) shape[k] = if (rms > 1e-8) ((shape[k] - dc) / rms).toFloat() else 0f
                        val previous = cycles.lastOrNull()
                        var rotation = 0.0
                        if (previous != null && start <= previous.center + 1.5 * (end - start) && rms > 1e-8 && previous.rms > 1e-8) {
                            rotation = circularWaveformShift(previous.shape, shape)
                            rotation += round(previous.rotation - rotation)
                        }
                        val aligned = FloatArray(shape.size) { k ->
                            periodicSample(shape, k.toDouble() / shape.size + rotation).toFloat()
                        }
                        cycles.add(Cycle(center, rotation, rms, aligned))
                    }
                    start = end
                    turn++
                }
                var row = 0
                if (cycles.isNotEmpty()) for (i in samples.indices) {
                    if (gate[i] == 0.0) continue
                    while (row < cycles.lastIndex && cycles[row + 1].center < i) row++
                    val first = cycles[row]
                    val second = cycles[minOf(row + 1, cycles.lastIndex)]
                    val t = cycleFraction(first, second, i.toDouble())
                    val p = phase[i] - mix(first.rotation, second.rotation, t)
                    val a = first.rms * periodicSample(first.shape, p)
                    val b = second.rms * periodicSample(second.shape, p)
                    period[i] = (gate[i] * mix(a, b, t)).toFloat()
                }
            }
            val attackLength = settings.attackSeconds * sampleRate
            val attack = FloatArray(samples.size)
            val residual = FloatArray(samples.size)
            for (i in samples.indices) {
                val difference = samples[i] - period[i]
                val amount = if (attackLength == 0.0) 0.0 else (2.0 - 2 * i / attackLength).coerceIn(0.0, 1.0)
                attack[i] = (difference * amount * amount * (3 - 2 * amount)).toFloat()
                residual[i] = difference - attack[i]
            }
            return WaveformSurface(sampleRate, settings.phaseSamples, samples.size, frames, tracked, cycles, period, attack, residual)
        }
    }
}

private fun lowerCycle(cycles: List<Cycle>, sample: Double): Int {
    val found = cycles.binarySearch { it.center.compareTo(sample) }
    return if (found >= 0) found else (-found - 2).coerceAtLeast(0)
}

private fun cycleFraction(a: Cycle, b: Cycle, sample: Double): Double =
    if (a === b) 0.0 else ((sample - a.center) / (b.center - a.center)).coerceIn(0.0, 1.0)

private fun pitchAt(frames: List<PatF0Frame>, x: Double): Pair<Double, Double> {
    if (frames.isEmpty()) return 0.0 to 0.0
    val found = frames.binarySearch { it.measuredCenterSample.toDouble().compareTo(x) }
    val lower = if (found >= 0) found else (-found - 2).coerceAtLeast(0)
    val a = frames[lower]
    val b = frames[minOf(lower + 1, frames.lastIndex)]
    val t = if (a === b) 0.0 else ((x - a.measuredCenterSample) / (b.measuredCenterSample - a.measuredCenterSample)).coerceIn(0.0, 1.0)
    val hz = when {
        a.voiced && b.voiced -> exp(mix(ln(a.hz), ln(b.hz), t))
        a.voiced -> a.hz
        b.voiced -> b.hz
        else -> a.hz
    }
    return hz to mix(if (a.voiced) 1.0 else 0.0, if (b.voiced) 1.0 else 0.0, t)
}

private fun sampleAt(data: FloatArray, at: Double): Double {
    if (at < 0 || at >= data.size) return 0.0
    val i = floor(at).toInt()
    return mix(data[i].toDouble(), data.getOrElse(i + 1) { 0f }.toDouble(), at - i)
}
