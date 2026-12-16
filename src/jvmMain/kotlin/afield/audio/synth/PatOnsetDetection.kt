@file:afield.runtime.completion.CompletionCategory("Patterns")
/**
 * Where a rendered pattern's notes actually start, measured from the audio.
 *
 * One detector, so that two renderers can be measured with the same instrument. Field renders a
 * pattern offline through `patRenderStereo`; Sonic Pi renders it through SuperCollider after
 * `SonicPiPatterns` lowers it. Either can be checked against the pattern's exact rational schedule,
 * and the comparison only means anything if the measuring device is shared, since two detectors tuned
 * separately would each agree with their own renderer.
 *
 * The signal processing is ordinary: an energy envelope, half-wave rectified flux, a local-maximum
 * test and a refractory gap. That is adequate because the question is *when* rather than *what*, and
 * these are bare percussive trains with nothing else in the mix.
 *
 * Two details decide whether the answer means anything.
 *
 * **Resolution.** A flux peak in a 256-sample window can only say which *frame* something happened
 * in, and a measurement whose resolution is coarser than the error it is looking for reports zero
 * whatever the truth is. So every coarse hit is walked back to the first sample that crosses a
 * fraction of the local peak, and [patDetectOnsetSamples] returns *samples* rather than frames.
 *
 * **The refractory gap, applied after refinement.** `bd_haus` has a secondary energy rise 129 ms into
 * its decay. A first-past-the-post refractory on the coarse stage reports that shoulder and
 * suppresses the real attack behind it, which reads as a timing error rather than the detection error
 * it is. So the gap is the pattern's own smallest interval, and deduplication happens after the
 * onsets are exact.
 */

package afield.audio.synth

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Analysis hop, in samples. 32 at 48 kHz is 0.67 ms — finer than anything being asserted. */
const val PAT_ONSET_HOP: Int = 32

/** Analysis window, in samples. */
const val PAT_ONSET_WINDOW: Int = 256

/** RMS per hop — a plain energy envelope, which is all a percussive train needs. */
fun patEnergyEnvelope(
    samples: FloatArray,
    hop: Int = PAT_ONSET_HOP,
    window: Int = PAT_ONSET_WINDOW
): DoubleArray {
    val frames = max(1, (samples.size - window) / hop)
    val env = DoubleArray(frames)
    for (f in 0 until frames) {
        val start = f * hop
        var sum = 0.0
        for (i in start until min(start + window, samples.size)) {
            sum += samples[i].toDouble() * samples[i]
        }
        env[f] = sqrt(sum / window)
    }
    return env
}

/**
 * Where each note starts, to the sample.
 *
 * [minGapSeconds] is the smallest interval the *pattern* can produce, not a tuning constant: the
 * detector is told what it is allowed to resolve and refuses to report anything closer. Deriving it
 * from the pattern rather than from taste is what keeps this a measurement.
 *
 * @param sensitivity where the adaptive threshold sits between the flux median and its 99.5th
 *   percentile. Nearer the floor admits a note struck during the tail of the previous one; nearer
 *   the top drops it, which reads as a timing failure rather than the detection failure it is.
 * @param onsetStrength a ready-made onset-strength curve, one value per [PAT_ONSET_HOP], used instead of
 *   the rectified difference of [envelope]. A mix passes [patSpectralFluxEnvelope] here: in a mix the
 *   plain energy difference fires on every wobble of a saw bass.
 * @param refine walk each hit back to the first sample above 5% of its local peak. Right for a bare
 *   train; wrong in a mix, where a sustained bass is always above 5% and the walk lands 30 ms early.
 */
fun patDetectOnsetSamples(
    samples: FloatArray,
    sampleRate: Int,
    minGapSeconds: Double,
    envelope: DoubleArray = patEnergyEnvelope(samples),
    sensitivity: Double = 0.30,
    onsetStrength: DoubleArray? = null,
    refine: Boolean = true
): List<Int> {
    val flux = onsetStrength ?: DoubleArray(envelope.size).also { f ->
        for (i in 1 until envelope.size) f[i] = max(0.0, envelope[i] - envelope[i - 1])
    }
    if (flux.size < 8) return emptyList()

    val sorted = flux.sortedArray()
    val median = sorted[sorted.size / 2]
    val high = sorted[(sorted.size * 0.995).toInt().coerceAtMost(sorted.size - 1)]
    val threshold = median + sensitivity * (high - median)

    val refractoryFrames = (minGapSeconds * 0.45 * sampleRate / PAT_ONSET_HOP).toInt().coerceAtLeast(1)
    val coarse = mutableListOf<Int>()
    var lastFrame = -refractoryFrames * 2
    for (i in 3 until flux.size - 3) {
        if (flux[i] < threshold) continue
        if (flux[i] < flux[i - 1] || flux[i] < flux[i + 1]) continue
        if (i - lastFrame < refractoryFrames) continue
        coarse += i * PAT_ONSET_HOP
        lastFrame = i
    }

    // Walk each coarse hit back to the attack itself. Without this the reported error can never be
    // smaller than a hop, whatever the renderer actually did.
    val backS = (0.030 * sampleRate).toInt()
    val forwardS = (0.010 * sampleRate).toInt()
    val refined = if (!refine) coarse else coarse.map { at ->
        val lo = max(0, at - backS)
        val hi = min(samples.size, at + forwardS)
        var peak = 0.0f
        for (i in lo until hi) if (abs(samples[i]) > peak) peak = abs(samples[i])
        val trigger = 0.05f * peak
        var found = lo
        for (i in lo until hi) if (abs(samples[i]) > trigger) { found = i; break }
        found
    }.sorted()

    val gapSamples = (minGapSeconds * 0.5 * sampleRate).toInt()
    val out = mutableListOf<Int>()
    for (at in refined) if (out.isEmpty() || at - out.last() >= gapSamples) out += at
    return out
}

/** How an observed onset train compared with the schedule it was supposed to realise. */
data class PatOnsetMatch(
    val observed: Int,
    val scheduled: Int,
    val matched: Int,
    /** Worst |observed − scheduled| in seconds, after the constant offset is removed. */
    val worstError: Double,
    val meanError: Double,
    val recall: Double,
    /** The constant lag removed before measuring — reported, never judged. */
    val offset: Double
) {
    fun describe(label: String): String =
        "$label: $observed observed, $scheduled scheduled, $matched matched; " +
            "recall ${"%.3f".format(recall)}, mean |error| ${"%.3f".format(meanError * 1000)} ms, " +
            "worst ${"%.3f".format(worstError * 1000)} ms " +
            "(constant offset removed: ${"%+.1f".format(offset * 1000)} ms)"
}

/**
 * Compare an onset train against the schedule it should have realised.
 *
 * Two things are not judged. Neither renderer controls its own zero — a Sonic Pi
 * recording starts before the music and an offline render starts exactly at it — so the train is
 * anchored on its earliest onset and then cross-correlated against the schedule. Candidate shifts
 * come from every observed/scheduled pair; the shift that produces the most one-to-one matches wins,
 * with total error and then the smallest shift breaking ties. This has to be independent of the
 * final tolerance test: deriving a shift only from points already inside that window cannot recover
 * a constant lag larger than the window. The constant lag removed is reported rather than asserted:
 * a sequencer whose events all arrive 40 ms late is still a correct sequencer. What is measured is
 * the *shape* — the intervals, and whether they drift.
 */
fun patMatchOnsets(
    observedSeconds: List<Double>,
    scheduledSeconds: List<Double>,
    tolerance: Double
): PatOnsetMatch {
    if (observedSeconds.isEmpty() || scheduledSeconds.isEmpty()) {
        return PatOnsetMatch(observedSeconds.size, scheduledSeconds.size, 0, Double.NaN, Double.NaN, 0.0, 0.0)
    }
    val anchored = observedSeconds.map { it - observedSeconds.first() }

    data class Alignment(val residuals: List<Double>)

    fun align(train: List<Double>, schedule: List<Double>): Alignment {
        val residuals = mutableListOf<Double>()
        var observedIndex = 0
        var scheduledIndex = 0
        while (observedIndex < train.size && scheduledIndex < schedule.size) {
            val residual = train[observedIndex] - schedule[scheduledIndex]
            when {
                abs(residual) <= tolerance -> {
                    residuals += residual
                    observedIndex++
                    scheduledIndex++
                }
                residual < 0.0 -> observedIndex++
                else -> scheduledIndex++
            }
        }
        return Alignment(residuals)
    }

    val candidates = sequenceOf(0.0) + anchored.asSequence().flatMap { observed ->
        scheduledSeconds.asSequence().map { scheduled -> observed - scheduled }
    }
    data class Candidate(val offset: Double, val alignment: Alignment)
    val offset = candidates.map { candidate ->
        Candidate(candidate, align(anchored.map { observed -> observed - candidate }, scheduledSeconds))
    }.minWithOrNull(
        compareBy<Candidate>(
            { -it.alignment.residuals.size },
            // A periodic train can have equally exact alignments one whole period apart. Its zero
            // is already anchored above, so retain the smallest correction in that ambiguity.
            { abs(it.offset) },
            { it.alignment.residuals.sumOf(::abs) }
        )
    )?.offset ?: 0.0
    val shifted = anchored.map { it - offset }

    val considered = scheduledSeconds.count { it <= shifted.last() + tolerance }
    val errors = align(shifted, scheduledSeconds.take(considered)).residuals.map { abs(it) }
    return PatOnsetMatch(
        observed = shifted.size,
        scheduled = considered,
        matched = errors.size,
        worstError = errors.maxOrNull() ?: Double.NaN,
        meanError = if (errors.isEmpty()) Double.NaN else errors.average(),
        recall = if (considered == 0) 0.0 else errors.size.toDouble() / considered,
        offset = offset
    )
}

// ── per-band onsets and the grid they imply, for mixes ──────────────────────────────────────────
//
// [patTranscribeSong] hears a mix rather than a bare train, so it asks the questions above per band and
// per grid step. They live here so there stays one onset instrument in the package.

/** Mean power per FFT bin between [lo] and [hi] Hz over `[start, start + n)`, clamped into the buffer. */
fun patBandEnergy(samples: FloatArray, start: Int, n: Int, sampleRate: Int, lo: Double, hi: Double): Double {
    if (n > samples.size) return 0.0
    val from = start.coerceIn(0, samples.size - n)
    val power = afield.audio.analysis.fft(
        DoubleArray(n) { samples[from + it].toDouble() }, afield.audio.analysis.WindowType.HANN
    ).powerOneSided()
    val binHz = sampleRate.toDouble() / n
    var s = 0.0
    val a = max(1, (lo / binHz).toInt())
    val b = min(power.size - 1, (hi / binHz).toInt())
    for (k in a..b) s += power[k]
    return s / max(1, b - a + 1)
}

/**
 * How much energy arrived in one band at sample [at]: the band's power in the [window] after it minus
 * the [window] before it, floored at zero. Before the buffer starts there was silence, so a hit on the
 * first sample rises from nothing rather than being compared with itself.
 */
fun patBandRise(samples: FloatArray, at: Int, window: Int, sampleRate: Int, lo: Double, hi: Double): Double {
    val after = patBandEnergy(samples, at, window, sampleRate, lo, hi)
    val before = if (at - window < 0) 0.0 else patBandEnergy(samples, at - window, window, sampleRate, lo, hi)
    return max(0.0, after - before)
}

/**
 * Positive log-spectral flux, one value per [hop], placed three quarters into the window that produced it.
 * The onset-strength curve for a mix, where energy alone cannot separate a new hit from a held note.
 */
fun patSpectralFluxEnvelope(samples: FloatArray, hop: Int = PAT_ONSET_HOP, window: Int = 1024): DoubleArray {
    val frames = max(0, (samples.size - window) / hop)
    val out = DoubleArray(frames + 3 * window / (4 * hop))
    var prev: DoubleArray? = null
    for (f in 0 until frames) {
        val start = f * hop
        val mag = afield.audio.analysis.fft(
            DoubleArray(window) { samples[start + it].toDouble() }, afield.audio.analysis.WindowType.HANN
        ).magnitudeOneSided()
        val logMag = DoubleArray(mag.size) { kotlin.math.ln(1.0 + 100.0 * mag[it]) }
        val p = prev
        if (p != null) {
            var sum = 0.0
            for (k in logMag.indices) { val d = logMag[k] - p[k]; if (d > 0) sum += d }
            // Three quarters in, not the centre: the flux of a Hann window peaks before the attack reaches
            // the middle, and placing it at the centre read every onset of a rendered song 8 ms early.
            val at = f + 3 * window / (4 * hop)
            if (at < out.size) out[at] = sum
        }
        prev = logMag
    }
    return out
}

/**
 * Onsets of a mix: [patDetectOnsetSamples] on [patSpectralFluxEnvelope], unrefined. A pass on the plain
 * energy envelope fired every 30 ms on a saw bass, and a second pass on a high-passed copy every 25 ms.
 */
fun patDetectMixOnsetSamples(samples: FloatArray, sampleRate: Int, minGapSeconds: Double = 0.06): List<Int> =
    patDetectOnsetSamples(
        samples, sampleRate, minGapSeconds,
        sensitivity = 0.12, onsetStrength = patSpectralFluxEnvelope(samples), refine = false
    )

/** A tempo chosen by fitting a grid to onsets: [fit] is the mean closeness of each onset to its line, 0..1. */
data class PatGridTempo(val bpm: Double, val offsetSeconds: Double, val fit: Double)

/**
 * The tempo whose sixteenth grid the onsets fall on, scored candidate by candidate.
 *
 * Every candidate from [minBpm] to [maxBpm] is fitted with its best phase, scoring each onset by how
 * close it lands to a grid line. A grid twice as fine always fits at least as well, so the answer is
 * the **slowest** candidate within [slack] of the best fit, the same Occam rule as
 * [patEstimateStepGrid]. This replaced an autocorrelation peak under a 120 BPM prior, which read
 * `pat-dirt-study.wav` (96 BPM, hats at 192) as 120: a 5:4 error that no octave correction reaches.
 */
fun patEstimateGridTempo(
    onsetSamples: List<Int>,
    sampleRate: Int,
    minBpm: Double = 60.0,
    maxBpm: Double = 200.0,
    stepsPerBeat: Int = 4,
    slack: Double = 0.98,
    fixedBpm: Double? = null
): PatGridTempo {
    if (onsetSamples.size < 2) return PatGridTempo(fixedBpm ?: 120.0, 0.0, 0.0)
    val times = onsetSamples.map { it.toDouble() / sampleRate }
    fun fitAt(bpm: Double): PatGridTempo {
        val step = 60.0 / bpm / stepsPerBeat
        var best = PatGridTempo(bpm, 0.0, -1.0)
        for (o in 0 until 48) {
            val offset = step * o / 48.0
            var s = 0.0
            for (t in times) {
                val u = (t - offset) / step
                val r = abs(u - Math.round(u))
                s += kotlin.math.exp(-(r / 0.1) * (r / 0.1))
            }
            val fit = s / times.size
            // A phase just under a whole step is the grid starting slightly *before* zero, not a step late.
            if (fit > best.fit) best = PatGridTempo(bpm, if (offset > step / 2) max(0.0, offset - step) else offset, fit)
        }
        return best
    }
    if (fixedBpm != null) return fitAt(fixedBpm)
    val candidates = generateSequence(minBpm) { it + 0.05 }.takeWhile { it <= maxBpm }.map { fitAt(it) }.toList()
    val top = candidates.maxOf { it.fit }
    val coarse = candidates.first { it.fit >= slack * top }
    // Refine around the slowest acceptable candidate, which the 0.05 BPM sweep only brackets.
    return generateSequence(coarse.bpm - 0.5) { it + 0.005 }.takeWhile { it <= coarse.bpm + 0.5 }
        .map { fitAt(it) }.maxBy { it.fit }
}
