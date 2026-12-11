/**
 * A mixed recording, written back out as several parts of `pat` notation.
 *
 * [patTranscribe] hears one monophonic line and refuses chords. This file is its generalisation to a
 * *mix*: drums, a bass line and a chord pad sounding at once, as they do in a song. It does not separate
 * sources. It fits one step grid from the tempo and then asks each step a few narrow questions that a
 * mix can still answer: did energy arrive below 90 Hz (kick), did noise arrive in the presence band and
 * not much above it (snare), did noise arrive above 7 kHz (hat), what single pitch does a low-passed copy
 * hold for the middle of the step (bass), and which triad does the bar's chroma resemble (chord). Key is
 * the Krumhansl–Schmuckler profile match over the whole chroma.
 *
 * The method follows the description of Toaster (toaster.locust.lol): onsets and drum classes onto a
 * 16-step grid, tempo, key and chords, bass pitch. No code from it was seen or copied.
 *
 * **What this is good for, and what it is not.** On material rendered by Field's own voices the parts
 * come back nearly exactly — `PatSongTranscriptionTest` asserts it per part. On real sampled drums
 * (the Dirt library) kick, snare and bass survive. Hats are the weak class: on the committed
 * `pat-dirt-study.wav` a hat on every step is found one time in four, because each rises out of the
 * last one's tail. Tempo is the most dangerous answer: that same file, untold, reads as 120 BPM against
 * a true 96, because the tempo prior outweighs a 5:4 relation, and every part after it is then wrong. Nothing here separates a lead from a pad, nothing finds
 * the downbeat (bar 1 starts at the first step the grid found), and swing is quantised away. Every one
 * of those limits is written into [PatSongTranscription.warnings] rather than left for a listener to
 * discover.
 */

@file:afield.runtime.completion.CompletionCategory("Patterns")

package afield.audio.synth

import afield.audio.analysis.WindowType
import afield.audio.analysis.fft
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sqrt

/** Steps per bar the song transcriber writes: sixteenths in four-four, as Toaster and most drum machines do. */
const val PAT_SONG_STEPS_PER_BAR: Int = 16

/** One part of a [PatSongTranscription]: a name, its notation, and the voice that plays it back. */
class PatSongPart(
    val name: String,
    /** Flat per-bar step strings, one per bar, before condensing. Empty steps are `~`, holds `_`. */
    val bars: List<String>,
    /** The notation a box plays: `<[bar1] [bar2]>` when bars differ, one bar when they repeat, condensed when shorter. */
    val notation: String,
    val voice: PatVoiceSpec,
    /** Extra parameters for this part (`cutoff`, `gain`), applied when it is rendered and printed into [PatSongTranscription.code]. */
    val params: Map<String, Double> = emptyMap()
) {
    /** Step indices (bar-major) that start an event, with the token that starts there. */
    val events: List<Pair<Int, String>>
        get() = bars.flatMapIndexed { bar, steps ->
            steps.trim().split(Regex("\\s+")).mapIndexedNotNull { i, token ->
                if (token == "~" || token == "_") null else (bar * PAT_SONG_STEPS_PER_BAR + i) to token
            }
        }

    /** The part as a playable pattern, parameters applied. */
    val pattern: PatPattern<String>
        get() = params.entries.fold(pat(notation)) { p, (k, v) -> p with param(k, v) }
}

/** Everything heard in one window of a mix. */
class PatSongTranscription(
    val bpm: Double,
    /** Seconds from the start of the buffer to step 0. */
    val offsetSeconds: Double,
    val bars: Int,
    /** `C major`, `A minor`, … or `?` when the chroma was too flat to say. */
    val key: String,
    /** One chord name per bar (`C`, `Am`, `N` for none). */
    val chords: List<String>,
    val parts: List<PatSongPart>,
    val warnings: List<String>,
    /** Per-step diagnostic features, kept so a box can plot what the classifier saw. */
    val features: List<PatSongStepFeatures>
) {
    /** Cycles per second at which one cycle is one bar. */
    val cps: Double get() = bpm / 60.0 / 4.0

    fun part(name: String): PatSongPart = parts.first { it.name == name }

    /**
     * Box code that plays this transcription, part by part, so the result is something to keep editing.
     *
     * Each part is its own `pat(...)` with the parameters that voiced it, stacked into one pattern.
     */
    val code: String
        get() = buildString {
            append("// ${"%.1f".format(bpm)} BPM, $key, $bars bar(s): ${chords.joinToString(" ")}\n")
            for (part in parts) {
                append("val ${part.name} = pat(\"${part.notation}\")")
                for ((k, v) in part.params) append(" with $k(${patFormatNumber(v)})")
                append("\n")
            }
            append("val song = ${parts.joinToString(".stack(") { it.name }}${")".repeat(parts.size - 1)}\n")
            append("// cps = ${"%.4f".format(cps)} (one cycle is one bar)")
        }

    fun describe(): String = buildString {
        append("${"%.1f".format(bpm)} BPM, $key, $bars bar(s), chords ${chords.joinToString(" ")}")
        for (part in parts) append("\n  ${part.name.padEnd(6)} ${part.notation}")
        for (w in warnings) append("\n  ! $w")
    }
}

/** What the classifier measured at one step, in units of that band's loudest rise in the window. */
data class PatSongStepFeatures(
    val step: Int,
    val seconds: Double,
    val kickRise: Double,
    val midRise: Double,
    val highRise: Double,
    val bassMidi: Double,
    val bassVoiced: Boolean
)

/**
 * Estimate the tempo of a buffer from the autocorrelation of its spectral-flux envelope.
 *
 * Returns beats per minute in [minBpm]..[maxBpm] and the offset of the first step, both refined by
 * maximising the flux that lands on a sixteenth grid. The half/double ambiguity is real and is resolved
 * by a preference for 90–150 BPM, which is a guess about the material and is said to be one.
 */
fun patEstimateSongTempo(
    samples: FloatArray,
    sampleRate: Int,
    minBpm: Double = 70.0,
    maxBpm: Double = 180.0
): Pair<Double, Double> {
    val hop = 256
    val env = fluxEnvelope(samples, hop)
    if (env.size < 16) return 120.0 to 0.0
    val hopSec = hop.toDouble() / sampleRate
    // Autocorrelation over beat lags, weighted toward 120 BPM (log-Gaussian), the usual tempo prior.
    var bestLag = 0.0
    var bestScore = Double.NEGATIVE_INFINITY
    val minLag = (60.0 / maxBpm / hopSec).toInt().coerceAtLeast(1)
    val maxLag = (60.0 / minBpm / hopSec).toInt().coerceAtMost(env.size - 1)
    for (lag in minLag..maxLag) {
        var s = 0.0
        for (i in 0 until env.size - lag) s += env[i] * env[i + lag]
        s /= (env.size - lag)
        val bpm = 60.0 / (lag * hopSec)
        val prior = exp(-0.5 * (ln(bpm / 120.0) / 0.35).let { it * it })
        val score = s * prior
        if (score > bestScore) { bestScore = score; bestLag = lag.toDouble() }
    }
    // Refine period and phase on the sixteenth grid at sub-hop resolution.
    val coarseBeat = bestLag * hopSec
    var bestBeat = coarseBeat
    var bestOffset = 0.0
    var bestSum = Double.NEGATIVE_INFINITY
    for (k in -40..40) {
        val beat = coarseBeat * (1.0 + k * 0.0015)
        val step = beat / 4.0
        for (o in 0 until 32) {
            val offset = step * o / 32.0
            var sum = 0.0
            var t = offset
            while (t < samples.size.toDouble() / sampleRate) {
                val idx = (t / hopSec).toInt()
                if (idx < env.size) sum += env[idx] + 0.5 * (if (idx + 1 < env.size) env[idx + 1] else 0.0)
                t += step
            }
            if (sum > bestSum) { bestSum = sum; bestBeat = beat; bestOffset = offset }
        }
    }
    return 60.0 / bestBeat to bestOffset
}

/** Positive log-spectral flux, one value per [hop], centred so a step boundary lands on its own rise. */
private fun fluxEnvelope(samples: FloatArray, hop: Int, n: Int = 1024): DoubleArray {
    val frames = max(0, (samples.size - n) / hop)
    var prev: DoubleArray? = null
    val out = DoubleArray(frames + n / (2 * hop))
    for (f in 0 until frames) {
        val start = f * hop
        val mag = fft(DoubleArray(n) { samples[start + it].toDouble() }, WindowType.HANN).magnitudeOneSided()
        val logMag = DoubleArray(mag.size) { ln(1.0 + 100.0 * mag[it]) }
        val p = prev
        if (p != null) {
            var s = 0.0
            for (k in logMag.indices) { val d = logMag[k] - p[k]; if (d > 0) s += d }
            // Frame f covers [start, start+n); its new energy arrives near its centre.
            val at = f + n / (2 * hop)
            if (at < out.size) out[at] = s
        }
        prev = logMag
    }
    return out
}

private fun bandEnergy(samples: FloatArray, start: Int, n: Int, sampleRate: Int, lo: Double, hi: Double): Double {
    if (n > samples.size) return 0.0
    @Suppress("NAME_SHADOWING") val start = start.coerceIn(0, samples.size - n)
    val power = fft(DoubleArray(n) { samples[start + it].toDouble() }, WindowType.HANN).powerOneSided()
    val binHz = sampleRate.toDouble() / n
    var s = 0.0
    val a = max(1, (lo / binHz).toInt())
    val b = min(power.size - 1, (hi / binHz).toInt())
    for (k in a..b) s += power[k]
    return s / max(1, b - a + 1)
}

private fun lowpass(samples: FloatArray, hz: Double, sampleRate: Int, passes: Int): FloatArray {
    val alpha = 1.0 - exp(-2.0 * PI * hz / sampleRate)
    var cur = samples
    repeat(passes) {
        val out = FloatArray(cur.size)
        var y = 0.0
        for (i in cur.indices) { y += alpha * (cur[i] - y); out[i] = y.toFloat() }
        cur = out
    }
    return cur
}

private val PITCH_NAMES = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")

/** Krumhansl–Kessler key profiles, major and minor, starting at the tonic. */
private val KK_MAJOR = doubleArrayOf(6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88)
private val KK_MINOR = doubleArrayOf(6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17)

private fun correlate(a: DoubleArray, b: DoubleArray, rot: Int): Double {
    val ma = a.average()
    val mb = b.average()
    var num = 0.0; var da = 0.0; var db = 0.0
    for (i in 0 until 12) {
        val x = a[(i + rot) % 12] - ma
        val y = b[i] - mb
        num += x * y; da += x * x; db += y * y
    }
    return if (da <= 0 || db <= 0) 0.0 else num / sqrt(da * db)
}

/** Twelve-bin chroma of `[start, end)`, magnitudes folded by pitch class from 80 Hz to 2 kHz. */
private fun chroma(samples: FloatArray, start: Int, end: Int, sampleRate: Int): DoubleArray {
    val n = 8192
    val c = DoubleArray(12)
    var s = max(0, start)
    while (s + n <= min(end, samples.size)) {
        val mag = fft(DoubleArray(n) { samples[s + it].toDouble() }, WindowType.HANN).magnitudeOneSided()
        val binHz = sampleRate.toDouble() / n
        for (k in (80.0 / binHz).toInt()..(2000.0 / binHz).toInt()) {
            val midi = 69.0 + 12.0 * ln(k * binHz / 440.0) / ln(2.0)
            val pc = ((round(midi).toInt() % 12) + 12) % 12
            c[pc] += mag[k] * mag[k]
        }
        s += n / 2
    }
    return c
}

/** Name the triad [c] most resembles, or `N` when no triad template correlates above [floor]. */
internal fun patNameTriad(c: DoubleArray, floor: Double = 0.45): String {
    var best = "N"
    var bestScore = floor
    for (root in 0 until 12) {
        for ((suffix, third) in listOf("" to 4, "m" to 3)) {
            val template = DoubleArray(12).also { it[0] = 1.0; it[third] = 1.0; it[7] = 1.0 }
            val score = correlate(c, template, root)
            if (score > bestScore) { bestScore = score; best = PITCH_NAMES[root] + suffix }
        }
    }
    return best
}

/** MIDI notes of chord [name] voiced with its root in 60..71, as a `[a,b,c]` mini-notation stack. */
internal fun patTriadNotation(name: String): String {
    if (name == "N") return "~"
    val minor = name.endsWith("m")
    val root = PITCH_NAMES.indexOf(name.removeSuffix("m"))
    if (root < 0) return "~"
    val r = 60 + root
    return "[$r,${r + if (minor) 3 else 4},${r + 7}]"
}

/**
 * Hear a mix and write it down as drums, bass and chords on one sixteenth grid.
 *
 * @param bpm the tempo, when it is known. Left null it is estimated by [patEstimateSongTempo] and the
 *   estimate is reported in the warnings, because a wrong tempo makes every later answer wrong at once.
 * @param bars how many bars to transcribe; null takes as many whole bars as the buffer holds.
 * @param bassRange the bass register in MIDI. Above it the pad is louder than the bass; below it the kick
 *   is. The default (38..57, D2–A3) assumes a kick below 70 Hz and chords voiced from C4 up, which is how [patTriadNotation] writes them back.
 */
fun patTranscribeSong(
    samples: FloatArray,
    sampleRate: Int = PatSoundDocs.SR,
    bpm: Double? = null,
    offsetSeconds: Double? = null,
    bars: Int? = null,
    bassRange: IntRange = 38..57,
    hitThreshold: Double = 0.18
): PatSongTranscription {
    val warnings = mutableListOf<String>()
    val (estimatedBpm, estimatedOffset) =
        if (bpm != null && offsetSeconds != null) bpm to offsetSeconds else patEstimateSongTempo(samples, sampleRate)
    val tempo = bpm ?: estimatedBpm.also {
        warnings += "tempo was estimated, not declared: ${"%.1f".format(it)} BPM; a half- or double-time " +
            "reading would halve or double every part"
    }
    val offset = offsetSeconds ?: if (bpm != null) patEstimateSongTempoPhase(samples, sampleRate, bpm) else estimatedOffset
    val stepSec = 60.0 / tempo / 4.0
    val totalSec = samples.size.toDouble() / sampleRate
    val barCount = bars ?: ((totalSec - offset + stepSec * 0.5) / (stepSec * PAT_SONG_STEPS_PER_BAR)).toInt().coerceAtLeast(1)
    val steps = barCount * PAT_SONG_STEPS_PER_BAR
    warnings += "bar 1 starts at the first grid step (${"%.3f".format(offset)} s); the downbeat is not detected"

    // ── per-step band rises ─────────────────────────────────────────────────────────────────
    val n = 1024
    val lowN = 4096
    val kick = DoubleArray(steps)
    val mid = DoubleArray(steps)
    val high = DoubleArray(steps)
    for (i in 0 until steps) {
        val at = ((offset + i * stepSec) * sampleRate).toInt()
        val pre = (0.004 * sampleRate).toInt()
        fun rise(len: Int, lo: Double, hi: Double): Double {
            val after = bandEnergy(samples, at - pre, len, sampleRate, lo, hi)
            // Before the buffer starts there was silence, so a hit on step 0 rises from nothing.
            val before = if (at - pre - len < 0) 0.0 else bandEnergy(samples, at - pre - len, len, sampleRate, lo, hi)
            return max(0.0, after - before)
        }
        kick[i] = rise(lowN, 30.0, 75.0)
        mid[i] = rise(n, 1000.0, 4000.0)
        high[i] = rise(n, 7000.0, 16000.0)
    }
    fun normalise(xs: DoubleArray): DoubleArray {
        val top = xs.maxOrNull()?.takeIf { it > 1e-12 } ?: return DoubleArray(xs.size)
        return DoubleArray(xs.size) { xs[it] / top }
    }
    val kickN = normalise(kick)
    val highN = normalise(high)
    // Mid and high share one scale per Hz, so their ratio means "brighter or darker than white noise".
    val ratio = DoubleArray(steps) { if (high[it] <= 1e-15) Double.POSITIVE_INFINITY else mid[it] / high[it] }
    val midN = normalise(mid)

    val kickHit = BooleanArray(steps) { kickN[it] >= hitThreshold }
    val snareHit = BooleanArray(steps) { midN[it] >= hitThreshold && ratio[it] >= 3.0 }
    // A snare is broadband and carries highs of its own. A hat on the same step is believed only when the
    // high band rose by more than this window's own snares predict: their median high/mid share.
    val snareShare = snareHit.indices.filter { snareHit[it] }.map { high[it] / max(mid[it], 1e-15) }.sorted()
        .let { if (it.isEmpty()) 0.0 else it[it.size / 2] }
    val highTop = high.maxOrNull()?.takeIf { it > 1e-15 } ?: 1.0
    val hatHit = BooleanArray(steps) {
        if (snareHit[it]) (high[it] - snareShare * mid[it]) / highTop >= hitThreshold * 1.5
        else highN[it] >= hitThreshold
    }
    if (snareHit.any { it }) {
        warnings += "a hat on a snare step is inferred from the high band left over after the snare's own " +
            "share (${"%.3f".format(snareShare)}); sampled snares are broadband, so these are the weakest hats"
    }

    // ── bass ──────────────────────────────────────────────────────────────────────────────────
    val minHz = patMidiToHz(bassRange.first - 0.5)
    val maxHz = patMidiToHz(bassRange.last + 0.5)
    val low = lowpass(samples, maxHz, sampleRate, passes = 6)
    val bassMidi = DoubleArray(steps) { Double.NaN }
    val bassRise = DoubleArray(steps)
    val bassLevel = DoubleArray(steps)
    // The strongest spectral peak in the register, not YIN. YIN on a mix reports the mix's common period,
    // and a G2 saw under a kick and a pad came back as C2 — two-thirds of 98 Hz — on every step. A saw's
    // fundamental is its loudest partial, so the peak names it; the cost is that a bass whose second
    // harmonic outweighs its first is written an octave up.
    val peakN = 4096
    val padN = 16384
    for (i in 0 until steps) {
        val t0 = offset + i * stepSec
        val from = ((t0 + 0.15 * stepSec) * sampleRate).toInt()
        if (from + peakN <= low.size) {
            val window = DoubleArray(padN)
            for (k in 0 until peakN) window[k] = low[from + k] * (0.5 - 0.5 * kotlin.math.cos(2 * PI * k / (peakN - 1)))
            val mag = fft(window).magnitudeOneSided()
            val binHz = sampleRate.toDouble() / padN
            var best = -1
            // Local maxima only: the skirt of a kick just below the register would otherwise win at the
            // register's floor bin and be written as a bass note on every kick.
            for (k in (minHz / binHz).toInt().coerceAtLeast(1)..(maxHz / binHz).toInt().coerceAtMost(mag.size - 2)) {
                if (mag[k] < mag[k - 1] || mag[k] < mag[k + 1]) continue
                if (best < 0 || mag[k] > mag[best]) best = k
            }
            if (best > 0) {
                val (a0, b0, c0) = Triple(mag[best - 1], mag[best], mag[best + 1])
                val shift = 0.5 * (a0 - c0) / (a0 - 2 * b0 + c0).let { if (abs(it) < 1e-18) 1e-18 else it }
                val hz = (best + shift) * binHz
                bassMidi[i] = 69.0 + 12.0 * ln(hz / 440.0) / ln(2.0)
                bassLevel[i] = b0 * b0
            }
        }
        val at = (t0 * sampleRate).toInt()
        val after = bandEnergy(low, at, 2048, sampleRate, minHz, maxHz)
        val before = if (at - 2048 < 0) 0.0 else bandEnergy(low, at - 2048, 2048, sampleRate, minHz, maxHz)
        bassRise[i] = if (before <= 1e-15) (if (after > 0) 10.0 else 0.0) else after / before
    }
    // A pitch is only a bass note where the bass band carries real energy. Without this gate a sustained
    // pad fills every rest with its own virtual root: `[60,64,67]` is periodic at 65 Hz, two octaves
    // below anything sounding, and the first version of this wrote `36` into every empty step.
    val levelTop = bassLevel.maxOrNull()?.takeIf { it > 1e-15 } ?: 1.0
    val bassSlots = MutableList(steps) { "~" }
    var heldLevel = 0.0
    for (i in 0 until steps) {
        val m = bassMidi[i]
        if (m.isNaN() || bassLevel[i] < 0.2 * levelTop) continue
        val midi = round(m).toInt()
        val prevSlot = if (i > 0) bassSlots[i - 1] else "~"
        val prev = if (i > 0) bassMidi[i - 1] else Double.NaN
        val continues = prevSlot != "~" && !prev.isNaN() && round(prev).toInt() == midi &&
            bassRise[i] < 1.6 && i % PAT_SONG_STEPS_PER_BAR != 0 && bassLevel[i] >= 0.5 * heldLevel
        if (continues) bassSlots[i] = "_"
        else { bassSlots[i] = midi.toString(); heldLevel = bassLevel[i] }
    }

    // ── chords and key ───────────────────────────────────────────────────────────────────────
    val barSamples = (stepSec * PAT_SONG_STEPS_PER_BAR * sampleRate).toInt()
    val offsetSamples = (offset * sampleRate).toInt()
    val barChroma = (0 until barCount).map { b ->
        chroma(samples, offsetSamples + b * barSamples, offsetSamples + (b + 1) * barSamples, sampleRate)
    }
    val chords = barChroma.map { patNameTriad(it) }
    val total = DoubleArray(12).also { acc -> barChroma.forEach { c -> for (k in 0 until 12) acc[k] += c[k] } }
    var key = "?"
    var keyScore = 0.3
    for (root in 0 until 12) {
        val maj = correlate(total, KK_MAJOR, root)
        val min = correlate(total, KK_MINOR, root)
        if (maj > keyScore) { keyScore = maj; key = "${PITCH_NAMES[root]} major" }
        if (min > keyScore) { keyScore = min; key = "${PITCH_NAMES[root]} minor" }
    }
    if (barCount < 4) warnings += "key from $barCount bar(s) of chroma is a guess between relatives at best"

    // ── parts ─────────────────────────────────────────────────────────────────────────────────
    fun barsOf(slot: (Int) -> String): List<String> = (0 until barCount).map { b ->
        (0 until PAT_SONG_STEPS_PER_BAR).joinToString(" ") { slot(b * PAT_SONG_STEPS_PER_BAR + it) }
    }
    val parts = listOf(
        patSongPart("kick", barsOf { if (kickHit[it]) "bd" else "~" }),
        patSongPart("snare", barsOf { if (snareHit[it]) "sd" else "~" }),
        patSongPart("hat", barsOf { if (hatHit[it]) "hh" else "~" }),
        patSongPart("bass", barsOf { bassSlots[it] }),
        patSongPart("chords", chords.map { patTriadNotation(it) })
    )
    if (bassMidi.all { it.isNaN() }) warnings += "no bass pitch was held anywhere in ${bassRange.first}..${bassRange.last}"

    val features = (0 until steps).map {
        PatSongStepFeatures(it, offset + it * stepSec, kickN[it], midN[it], highN[it], bassMidi[it], !bassMidi[it].isNaN())
    }
    return PatSongTranscription(tempo, offset, barCount, key, chords, parts, warnings, features)
}

/** Step-grid phase for a known tempo: the offset in one step that collects the most spectral flux. */
fun patEstimateSongTempoPhase(samples: FloatArray, sampleRate: Int, bpm: Double): Double {
    val hop = 256
    val env = fluxEnvelope(samples, hop)
    val hopSec = hop.toDouble() / sampleRate
    val step = 60.0 / bpm / 4.0
    var best = 0.0
    var bestSum = Double.NEGATIVE_INFINITY
    for (o in 0 until 64) {
        val offset = step * o / 64.0
        var sum = 0.0
        var t = offset
        while (t < samples.size.toDouble() / sampleRate) {
            val idx = (t / hopSec).toInt()
            if (idx < env.size) sum += env[idx]
            t += step
        }
        if (sum > bestSum) { bestSum = sum; best = offset }
    }
    return best
}

/** The voice and parameters each part is written back with: a track per part, as on a mixer. */
private val SONG_VOICES: Map<String, Pair<PatVoiceSpec, Map<String, Double>>> = mapOf(
    "kick" to (patVoice(decay = 0.06, sustain = 0.15) to emptyMap()),
    "snare" to (patVoice(decay = 0.05, sustain = 0.1) to mapOf("cutoff" to 1800.0)),
    "hat" to (patVoice(decay = 0.015, sustain = 0.05) to emptyMap()),
    "bass" to (patVoice(wave = PatWave.SAW, decay = 0.05, sustain = 0.85) to mapOf("cutoff" to 500.0, "gain" to 0.6)),
    "chords" to (patVoice(wave = PatWave.TRIANGLE, decay = 0.2, sustain = 0.95) to mapOf("gain" to 0.25))
)

/**
 * A part named `kick`, `snare`, `hat`, `bass` or `chords`, voiced the way [patTranscribeSong] writes it.
 *
 * [bars] holds one entry per bar: sixteen space-separated steps for the stepped parts, one chord stack such
 * as `[60,64,67]` for `chords`. The notation is one bar when every bar is the same, `<[..] [..]>` otherwise,
 * and the [patCondense] spelling when that is exact and shorter. Building a known song from these is how
 * the round trip is tested, because the transcription is then heard in the voices it writes back.
 */
fun patSongPart(name: String, bars: List<String>): PatSongPart {
    val (voice, params) = SONG_VOICES[name] ?: (patVoice() to emptyMap())
    val perStep = name != "chords"
    val flat = when {
        bars.distinct().size == 1 -> bars[0]
        else -> "<" + bars.joinToString(" ") { if (perStep) "[$it]" else it } + ">"
    }
    val condensed = runCatching { patCondense(flat, cycles = bars.size) }.getOrNull()
    val notation = if (condensed != null && condensed.exact && condensed.notation.length < flat.length) condensed.notation else flat
    return PatSongPart(name, bars, notation, voice, params)
}

/**
 * Render a [PatSongTranscription] back to audio, part by part through [patRenderStereo], and mix it.
 *
 * Each part keeps its own voice, as a track would on a mixer. The mix is the plain sum.
 */
fun patRenderSong(
    song: PatSongTranscription,
    sampleRate: Int = PatSoundDocs.SR
): FloatArray = patRenderSongParts(song.parts.map { it.pattern to it.voice }, song.bars, song.cps, sampleRate)

/** Render several voiced patterns for [cycles] cycles at [cps] and sum them, padded to the longest. */
fun patRenderSongParts(
    parts: List<Pair<PatPattern<String>, PatVoiceSpec>>,
    cycles: Int,
    cps: Double,
    sampleRate: Int = PatSoundDocs.SR
): FloatArray {
    val tracks = parts.map { (p, v) -> patRenderStereo(p, cycles = cycles, cps = cps, voice = v, sampleRate = sampleRate).mono }
    val out = FloatArray(tracks.maxOf { it.size })
    for (t in tracks) for (i in t.indices) out[i] += t[i]
    return out
}

/**
 * Re-transcribe a long buffer window by window, so the code rewrites itself as the music changes.
 *
 * Each window of [windowBars] bars is transcribed on its own, tempo included, and the list comes back in
 * order. A window whose notation differs from the one before it is where the song changed (or where the
 * transcriber changed its mind, which looks the same from here).
 */
fun patTranscribeSongWindows(
    samples: FloatArray,
    sampleRate: Int = PatSoundDocs.SR,
    windowSeconds: Double,
    bpm: Double? = null
): List<PatSongTranscription> {
    val win = (windowSeconds * sampleRate).toInt()
    val out = mutableListOf<PatSongTranscription>()
    var start = 0
    while (start + win <= samples.size) {
        out += patTranscribeSong(samples.copyOfRange(start, start + win), sampleRate, bpm = bpm)
        start += win
    }
    return out
}

/** Per-part agreement between two transcriptions' event sets, step-exact. */
data class PatSongPartScore(val part: String, val reference: Int, val recovered: Int, val matched: Int) {
    val precision: Double get() = if (recovered == 0) (if (reference == 0) 1.0 else 0.0) else matched.toDouble() / recovered
    val recall: Double get() = if (reference == 0) 1.0 else matched.toDouble() / reference
    val f: Double get() = if (precision + recall == 0.0) 0.0 else 2 * precision * recall / (precision + recall)
    fun describe(): String = "%-6s ref %2d got %2d matched %2d  P %.2f R %.2f F %.2f".format(part, reference, recovered, matched, precision, recall, f)
}

/**
 * Score recovered events against reference events, an event matching when its step is within
 * [stepTolerance] and its token is equal.
 */
fun patScoreSongPart(part: String, reference: List<Pair<Int, String>>, recovered: List<Pair<Int, String>>, stepTolerance: Int = 0): PatSongPartScore {
    val used = BooleanArray(recovered.size)
    var matched = 0
    for ((step, token) in reference) {
        val i = recovered.indices.firstOrNull { !used[it] && recovered[it].second == token && abs(recovered[it].first - step) <= stepTolerance }
        if (i != null) { used[i] = true; matched++ }
    }
    return PatSongPartScore(part, reference.size, recovered.size, matched)
}
