package afield.audio.analysis.waveform

import afield.audio.synth.FFT
import afield.math.sequence.dynamicTimeWarp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Which guide supplies the time and phase coordinates for a group of sources. */
enum class WaveformReference { FIRST_SOURCE, SHARED_TEMPLATE }

/** Slow-time correspondence and fast-phase fitting resolution. */
data class WaveformRegistrationSettings(
    val timeRows: Int = 80,
    val timeRadius: Double = 0.27,
    val phaseHarmonics: Int = 4,
    val elastic: Boolean = true,
    val reference: WaveformReference = WaveformReference.FIRST_SOURCE,
)

/** One shared event, with a timestamp in seconds for each source in registration order. */
data class WaveformLandmark(val sourceSeconds: List<Double>)

/**
 * Registers several analysed sounds to a common time and phase coordinate. Time maps use relative log pitch,
 * relative level, local level change and low harmonic magnitudes. Phase registration then
 * compares the actual normalized waveforms, row by row.
 */
class WaveformRegistration private constructor(
    internal val sources: List<WaveformSurface>,
    internal val times: Array<DoubleArray>,
    internal val slices: Array<List<WaveformSlice>>,
    internal val phases: Array<List<PhaseWarp>>,
    internal val reference: WaveformReference,
) {
    val sourceCount: Int get() = sources.size
    val timeRows: Int get() = times[0].size

    /** Seconds on each source clock at this row in the shared time grid. */
    fun sourceTimes(row: Int): DoubleArray = DoubleArray(sourceCount) { times[it][row] }

    /** The phase map from the reference to [source] at one time row, before any mixing. */
    fun phaseWarp(row: Int, source: Int): PhaseWarp = phases[source][row]

    companion object {
        /**
         * Fit pitch-relative feature clocks and periodic phase maps. The optional interior
         * [landmarks] pin corresponding events. Start and end are implicit. Dynamic time
         * warping runs separately between each pair of landmarks, and a zero time radius
         * reads linear time between them.
         */
        fun fit(
            sources: List<WaveformSurface>,
            settings: WaveformRegistrationSettings = WaveformRegistrationSettings(),
            landmarks: List<WaveformLandmark> = emptyList(),
        ): WaveformRegistration {
            require(sources.size >= 2)
            val n = sources.first().phaseSamples
            require(sources.all { it.phaseSamples == n })
            require(settings.timeRows >= 2 && settings.timeRadius in 0.0..1.0 && settings.phaseHarmonics in 0..minOf(12, n / 4))
            val count = settings.timeRows
            val times = fitClocks(sources, settings, landmarks, FFT(n))
            val slices = Array(sources.size) { source -> times[source].map(sources[source]::slice) }
            val phases = if (settings.elastic && settings.reference == WaveformReference.SHARED_TEMPLATE) {
                fitSharedPhases(slices, settings.phaseHarmonics)
            } else {
                fitFirstSourcePhases(slices, settings)
            }
            return WaveformRegistration(sources.toList(), times, slices, phases, settings.reference)
        }
    }
}

private fun fitFirstSourcePhases(
    slices: Array<List<WaveformSlice>>,
    settings: WaveformRegistrationSettings,
): Array<List<PhaseWarp>> {
    val identity = PhaseWarp()
    return Array(slices.size) { source ->
        var previous: PhaseWarp? = null
        List(slices.first().size) { row ->
            val reference = slices[0][row]
            val moving = slices[source][row]
            if (source == 0 || !settings.elastic || reference.rms <= 1e-7 || moving.rms <= 1e-7) {
                previous ?: identity
            } else {
                fitPhaseWarp(reference.shape, moving.shape, settings.phaseHarmonics, previous = previous)
                    .also { previous = it }
            }
        }
    }
}

private fun fitSharedPhases(slices: Array<List<WaveformSlice>>, harmonics: Int): Array<List<PhaseWarp>> {
    val identity = PhaseWarp()
    val results = Array(slices.size) { mutableListOf<PhaseWarp>() }
    val priors = arrayOfNulls<PhaseWarp>(slices.size)
    var previousTemplate: FloatArray? = null
    for (row in slices.first().indices) {
        val active = slices.indices.filter { slices[it][row].rms > 1e-7 }
            .sortedWith { a, b -> compareCycles(slices[a][row].shape, slices[b][row].shape) }
        if (active.isEmpty()) {
            for (source in results.indices) results[source].add(priors[source] ?: identity)
            continue
        }
        val cycles = active.map { slices[it][row].shape }
        // The medoid seeds the fit. The final template is the mean of the registered cycles.
        val seed = cycles.minBy { candidate -> cycles.sumOf { cycle -> rotationDistance(candidate, cycle) } }
        val rotation = previousTemplate?.let { circularWaveformShift(it, seed) } ?: 0.0
        val initial = FloatArray(seed.size) { i -> periodicSample(seed, i.toDouble() / seed.size + rotation).toFloat() }
        fun fit(template: FloatArray, index: Int): PhaseWarp =
            fitPhaseWarp(template, cycles[index], harmonics, previous = priors[active[index]])

        val maps = cycles.indices.map { fit(initial, it).phaseMap(seed.size) }
        val mean = FloatArray(seed.size) { i ->
            val phase = i.toDouble() / seed.size
            cycles.indices.sumOf { k -> periodicSample(cycles[k], maps[k].at(phase)) }.div(cycles.size).toFloat()
        }
        val dc = mean.average()
        val rms = sqrt(mean.sumOf { (it - dc) * (it - dc) } / mean.size)
        val template = if (rms > 1e-8) FloatArray(mean.size) { i -> ((mean[i] - dc) / rms).toFloat() } else initial
        for (index in cycles.indices) priors[active[index]] = fit(template, index)
        for (source in results.indices) results[source].add(priors[source] ?: identity)
        previousTemplate = template
    }
    return Array(results.size) { results[it] }
}

private fun compareCycles(a: FloatArray, b: FloatArray): Int {
    for (i in a.indices) {
        val order = a[i].compareTo(b[i])
        if (order != 0) return order
    }
    return 0
}

private fun rotationDistance(first: FloatArray, second: FloatArray): Double {
    if (first === second) return 0.0
    val shift = circularWaveformShift(first, second)
    return first.indices.sumOf { i ->
        val diff = first[i] - periodicSample(second, i.toDouble() / first.size + shift)
        diff * diff
    }
}

private fun meanInCanonicalOrder(values: List<Double>): Double = values.sorted().average()

private fun fitClocks(
    sources: List<WaveformSurface>,
    settings: WaveformRegistrationSettings,
    landmarks: List<WaveformLandmark>,
    fft: FFT,
): Array<DoubleArray> {
    val last = settings.timeRows - 1
    require(landmarks.size < last && landmarks.all { it.sourceSeconds.size == sources.size && it.sourceSeconds.all(Double::isFinite) })
    val knots = buildList {
        add(List(sources.size) { 0.0 })
        addAll(landmarks.map { it.sourceSeconds })
        add(sources.map { it.durationSeconds })
    }
    for ((a, b) in knots.zipWithNext()) {
        require(a.indices.all { a[it] < b[it] }) { "Landmark times must increase within every source" }
    }
    val rows = IntArray(knots.size)
    rows[rows.lastIndex] = last
    for (index in 1 until rows.lastIndex) {
        val progress = if (settings.reference == WaveformReference.FIRST_SOURCE) {
            knots[index][0] / sources[0].durationSeconds
        } else {
            meanInCanonicalOrder(sources.indices.map { knots[index][it] / sources[it].durationSeconds })
        }
        val desired = (last * progress).roundToInt()
        rows[index] = desired.coerceIn(rows[index - 1] + 1, last - (rows.lastIndex - index))
    }

    val features = if (settings.timeRadius == 0.0) emptyList() else sources.mapIndexed { index, source ->
        val initial = source.slice(0.0)
        val candidates = MutableList(settings.timeRows) { initial }
        for (interval in 0 until rows.lastIndex) {
            val from = rows[interval]
            val to = rows[interval + 1]
            val startSeconds = knots[interval][index]
            val endSeconds = knots[interval + 1][index]
            for (row in from..to) {
                val seconds = startSeconds + (endSeconds - startSeconds) * (row - from) / (to - from)
                candidates[row] = source.slice(seconds)
            }
        }
        describe(candidates, source.referenceHz, fft)
    }
    val reference = when {
        features.isEmpty() -> emptyList()
        settings.reference == WaveformReference.FIRST_SOURCE -> features.first()
        else -> List(settings.timeRows) { row ->
            DoubleArray(features.first()[row].size) { k ->
                meanInCanonicalOrder(features.map { it[row][k] })
            }
        }
    }
    return Array(sources.size) { source ->
        val times = DoubleArray(settings.timeRows)
        for (interval in 0 until rows.lastIndex) {
            val from = rows[interval]
            val to = rows[interval + 1]
            val startSeconds = knots[interval][source]
            val endSeconds = knots[interval + 1][source]
            val fixedFirst = source == 0 && settings.reference == WaveformReference.FIRST_SOURCE
            val positions = if (fixedFirst || reference.isEmpty()) null else
                alignInterval(reference, features[source], from, to, settings.timeRadius)
            for (row in from..to) {
                val position = positions?.get(row - from) ?: (row - from).toDouble() / (to - from)
                times[row] = when (row) {
                    from -> startSeconds
                    to -> endSeconds
                    else -> mix(startSeconds, endSeconds, position)
                }
            }
        }
        times
    }
}

private fun alignInterval(
    reference: List<DoubleArray>, moving: List<DoubleArray>, from: Int, to: Int, radius: Double,
): DoubleArray {
    val count = to - from + 1
    val path = checkNotNull(dynamicTimeWarp(count, count, radius, stepPenalty = 0.035) { a, b ->
        reference[from + a].indices.sumOf { k ->
            val delta = reference[from + a][k] - moving[from + b][k]
            delta * delta
        }
    }).path
    val sums = DoubleArray(count)
    val sizes = IntArray(count)
    for (match in path) {
        sums[match.first] += match.second
        sizes[match.first]++
    }
    return DoubleArray(count) { row ->
        // Leave a little linear time in the map to keep it strictly invertible.
        mix(sums[row] / sizes[row], row.toDouble(), 0.04) / (count - 1)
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
