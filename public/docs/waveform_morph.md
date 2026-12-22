# Elastic waveform morphing

<!-- capture-sources: src/jvmMain/kotlin/afield/audio/analysis/waveform/ src/jvmMain/kotlin/afield/examples/audio/WaveformMorphMusic.kt src/jvmMain/kotlin/afield/examples/audio/WaveformMorphLongScores.kt src/jvmMain/kotlin/afield/examples/audio/WaveformFollowupStudies.kt -->

What happens if we play the waveform of a cello with the timing and pitch of a sung phrase?
Think of a pitched recording as a stack of cycles. Put them on a common phase axis and you have
a surface: one axis is time through the recording, the other is phase within a cycle. A row of
this surface gives us the shape of one cycle. Pitch tells the oscillator how fast to read that
row and the amplitude envelope tells it how loud to play it. We can borrow each of these from
a different recording.

## Make a blend

[Open the nine studies](agent_transcripts.md#waveform_morph_studies) to run and edit them in Field, or start by [listening to the scores](#play-the-blends).

Paste this into a Kotlin box to hear a blend of a recorded trumpet and clarinet. Leave the
`shape` weights at 0.5 each and vary the `deformation` weights to shift the peaks and troughs
around the cycle without changing the blend of their sample values.

```diffstatic_runner {data-lang=kotlin screenshot="assets/waveform_morph/player.png" capture="box" open-outputs="true" embed=true wait="1.5" timeout="120" w="760" h="140" name="waveform-morph-player" alt="Field audio player with a waveform for the trumpet and clarinet blend"}
import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import kotlin.math.abs

val rate = 22_050
fun recording(name: String): FloatArray {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val peak = wav.samples.maxOf { abs(it) }
    val gain = (0.4f / peak).coerceAtMost(12f)
    return FloatArray(wav.samples.size) { wav.samples[it] * gain }
}

val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
fun analyzed(name: String): WaveformSurface = WaveformSurface.analyze(recording(name), rate, settings)

val fit = WaveformRegistration.fit(["trumpet", "clarinet"].map(::analyzed))
val weights = WaveformMix(
    shape = [0.5, 0.5].toDoubleArray(),
    deformation = [0.15, 0.85].toDoubleArray(),
)
val sound = BakedWaveformMorph.bake(fit, weights)
displayAudioSamples(sound.render(rate), rate, label = "Trumpet and clarinet")
```

For your own sounds, load mono WAV files with `WavFloatArrayLoader.loadWavToFloatArray(path)`
and pass each file's samples and sample rate to `WaveformSurface.analyze`. Set
`WaveformAnalysis(minHz = …, maxHz = …)` to the range you expect to hear. Pass the analyzed sounds
to `WaveformRegistration.fit` once. Keep that result around while you change `WaveformMix` and
rebake. The box above shows all three steps from the source recordings.

In a launched audio box, call `audio(morph.voice())` as you would with any other
[Field signal](sound.md). For a note at a chosen pitch, bake with `relativePitch = true` and
use `morph.voice(baseHz = 220.0)`. Each source then contributes its variations around its own
median pitch. Make a fresh voice for each note. A baked morph holds read-only tables and can be
shared across voices. Use `render(rate)` to audition the same signal offline.

| Weight in `WaveformMix` | What it moves |
| --- | --- |
| `shape` | The waveform values at corresponding points in the cycle |
| `deformation` | The phase positions of those points |
| `pitch` | The fundamental frequency, interpolated in log Hz |
| `envelope` | The cycle RMS, interpolated linearly |
| `time` | Articulation and duration, interpolated in seconds on the registered clocks |
| `attack` | The early part of the difference between the input and the periodic model |
| `residual` | The rest of that difference, including noise and any errors in the periodic model |

For a two-source mix, `[0.25, 0.75].toDoubleArray()` gives the second source three quarters of
the weight. Each weight array sums to one. The geometry and time weights are nonnegative so
their maps keep going forward. Sample values can extrapolate with signed `shape` weights.
`phaseStretch` scales the log speed of the phase placement map before integrating. The map
keeps going forward, and the original correspondence still selects which source samples to pair.

## 01 · Recover a known deformation

Take one generated cycle, distort it with a known phase map and see how close you can get to
that map using just the two cycles. A circular shift moves every feature around the cycle by
the same amount. Elastic registration can move each feature a different amount. In the graph
you can trace where points on the reference cycle land on the distorted cycle. For this example,
the root mean square waveform error falls from 0.260 with rotation alone to 0.034 with elastic
registration. The fitted map is about 0.007 cycles RMS from the known map.

```diffstatic_runner {data-lang=kotlin screenshot="assets/waveform_morph/recovery.png" capture="box" open-outputs="true" embed=true wait="1.5" timeout="120" w="780" h="360" name="waveform-morph-recovery" alt="A fitted phase map closely follows the known phase map over a full cycle"}
import afield.audio.analysis.waveform.PhaseWarp
import afield.audio.analysis.waveform.fitPhaseWarp
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

:::fold Periodic interpolation
fun readCycle(table: FloatArray, phase: Double): Float {
    val index = (phase - floor(phase)) * table.size
    val i = index.toInt()
    val fraction = (index - i).toFloat()
    return table[i] + (table[(i + 1) % table.size] - table[i]) * fraction
}
:::endfold

val n = 256
val reference = FloatArray(n) { i ->
    val p = 2 * PI * i / n
    (sin(p) + 0.43 * sin(2 * p + 0.7) + 0.28 * sin(4 * p + 0.1)).toFloat()
}
val known = PhaseWarp(0.09, [0.46, -0.18, 0.12, 0.2, 0.0, 0.0].toDoubleArray()).phaseMap(n)
val moving = FloatArray(n) { i -> readCycle(reference, known.inverse(i.toDouble() / n)) }
val fitted = fitPhaseWarp(reference, moving, harmonics = 3, regularization = 0.001).phaseMap(n)
val phase = (0..128).map { it / 128.0 }
showSignals(
    "Known" to phase.map { known.at(it) - it }, "Fitted" to phase.map { fitted.at(it) - it },
    x = phase, xTitle = "Reference phase (cycles)", yTitle = "Displacement (cycles)", height = 285,
)
```

## 02 · Change the number of zero crossings

A sine has two zero crossings in a cycle. Add a strong third harmonic at the other endpoint
and it has six. The phase map preserves the order of points around the cycle. The interpolation
of their **values** can still create or remove crossings. In the listening clip one row of the
blend plays per note, all at the same pitch.

Move the blend amount through about 0.8 and follow the new pair of lobes as it appears.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.elasticWaveform
import afield.audio.analysis.waveform.fitPhaseWarp
import kotlin.math.PI
import kotlin.math.sin

val amount = 0.8
val a = FloatArray(128) { i -> sin(2 * PI * i / 128 + 0.08).toFloat() }
val b =
    FloatArray(128) { i ->
        val phase = 2 * PI * i / 128
        (sin(phase + 0.08) + 1.15 * sin(3 * phase + 0.43)).toFloat()
    }
val warp = fitPhaseWarp(a, b)
val blend = elasticWaveform(a, b, warp, amount)
showSignals("First" to a.toList(), "Blend" to blend.toList(), "Last" to b.toList())
val note = renderSignalsOffline(0.7, WavetableOsc(blend, Param(150f)) * 0.22f, sampleRate = 22_050)[0]
displayAudioSamples(note, 22_050, channel = "note")
```

**Changing zero crossings**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/02-topology.wav" audio-spec="02-topology" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-02-topology"}
Unit // The audio-renderer attribute builds this listening asset.
```

## 03 · Reconstruct a variable-pitch source

Listen to a flute phrase with five pitches, unequal note lengths and short rests, then listen
to its periodic layer. If they sound very similar, the third clip lets you hear what the
oscillator missed. The difference sits 35 dB below the original in RMS, and we’ve boosted it
by 32 dB so you can hear the note edges, breaths and errors.

**Flute phrase, original**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/03-original.wav" audio-spec="03-original" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-03-original"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Periodic layer**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/03-periodic.wav" audio-spec="03-periodic" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-03-periodic"}
Unit // The audio-renderer attribute builds this listening asset.
```

**What the oscillator left behind · boosted 32 dB**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/03-residual.wav" audio-spec="03-residual" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-03-residual"}
Unit // The audio-renderer attribute builds this listening asset.
```

Adding the two remainder layers back reproduces every sample of the published original WAV.
The periodic-only error measures how much of this phrase the oscillator captured. You can inspect `surface.pitchFrames` to tell where YIN lost pitch
and line up the result with `periodic()`, `attack()` and `residual()`, which all share the
source's sample clock. The fit uses the centre of the samples that actually contributed to each
YIN estimate.

This plot reads a cycle at each time in the phrase. The horizontal axis is time through the
phrase and the vertical axis is phase within one cycle. The flat bands show where the periodic
layer has little energy.

```diffstatic_runner {data-lang=kotlin screenshot="assets/waveform_morph/surface.png" capture="box" open-outputs="true" embed=true wait="1.5" timeout="120" w="730" h="350" name="waveform-morph-surface" alt="The flute phrase as a phase-by-time image, with breaks between notes"}
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import kotlin.math.abs
import kotlin.math.pow

:::fold Cut five notes from a recording
val rate = 22_050
fun recording(name: String): FloatArray {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val peak = wav.samples.maxOf { abs(it) }
    val gain = (0.4f / peak).coerceAtMost(12f)
    return FloatArray(wav.samples.size) { wav.samples[it] * gain }
}

fun taper(samples: FloatArray, start: Int, length: Int, seconds: Double) {
    val span = (seconds * rate).toInt().coerceAtMost(length / 2)
    for (i in 0 until span) {
        val gain = i.toFloat() / span
        samples[start + i] *= gain
        samples[start + length - 1 - i] *= gain
    }
}

fun phrase(name: String, lengths: List<Double>): FloatArray {
    val source = StereoAudioSample(recording(name), sampleRate = rate.toFloat())
    val pitches = [0.0, 5.0, 2.0, -2.0, 4.0]
    val gains = [0.48, 0.92, 0.57, 1.0, 0.73]
    val gap = (rate * 0.045).toInt()
    val sizes = lengths.map { (it * rate).toInt() }
    val samples = FloatArray(sizes.sum() + gap * (sizes.size - 1))
    var offset = 0
    for (note in sizes.indices) {
        val ratio = 2.0.pow(pitches[note] / 12)
        for (i in 0 until sizes[note]) samples[offset + i] = (source.readLeft(i * ratio) * gains[note]).toFloat()
        taper(samples, offset, sizes[note], 0.035)
        offset += sizes[note] + gap
    }
    return samples
}
:::endfold

val source = phrase("flute", [0.9, 1.5, 0.62, 1.6, 0.85])
val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
val surface = WaveformSurface.analyze(source, rate, settings)
val periodic = surface.periodic()
val difference = FloatArray(source.size) { (source[it] - periodic[it]) * 40f }
val columns = List(280) { i ->
    val row = surface.slice(i * surface.durationSeconds / 279)
    row.shape.map { it * row.rms }
}
displayAudioSamples(difference, rate, channel = "Remainder ×40")
showHeatmap(columns, transpose = true, width = 720, height = 300, colormap = "gray")
displayOpen("output")
```

## 04 · Compare four blends of one note

These use the held portion of a trumpet and clarinet at about 588 Hz. All four take the midpoint between the
sources. The three oscillator clips share a 587.33 Hz frequency, duration, and nominal gain. Their RMS
can differ when the values cancel. The audio crossfade preserves the sources' own pitch and
phase, so beat frequencies there are part of the comparison.

Take a cycle from the middle of each held note and try the four ways of blending them in code:

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.analysis.waveform.circularWaveformShift
import afield.audio.analysis.waveform.elasticWaveform
import afield.audio.analysis.waveform.fitPhaseWarp
import afield.audio.analysis.waveform.spectralWaveformBlend
import afield.audio.engine.WavFloatArrayLoader
import afield.audio.synth.FFT
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

:::fold Loading, periodic reads and spectral cutoff
val rate = 22_050
fun recording(name: String): FloatArray {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val peak = wav.samples.maxOf { abs(it) }
    val gain = (0.4f / peak).coerceAtMost(12f)
    return FloatArray(wav.samples.size) { wav.samples[it] * gain }
}

val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
fun analyzed(name: String): WaveformSurface = WaveformSurface.analyze(recording(name), rate, settings)

fun readCycle(table: FloatArray, phase: Double): Float {
    val index = (phase - floor(phase)) * table.size
    val i = index.toInt()
    val fraction = (index - i).toFloat()
    return table[i] + (table[(i + 1) % table.size] - table[i]) * fraction
}

fun limitHarmonics(cycle: FloatArray, harmonics: Int): FloatArray {
    val n = cycle.size
    val fft = FFT(n)
    val spectrum = FloatArray(2 * n)
    fft.realToComplex(cycle, spectrum)
    fft.forward(spectrum)
    for (bin in harmonics + 1 until n - harmonics) {
        spectrum[2 * bin] = 0f
        spectrum[2 * bin + 1] = 0f
    }
    fft.inverse(spectrum)
    return FloatArray(n) { spectrum[2 * it] }
}

fun rms(values: FloatArray): Double = sqrt(values.sumOf { it.toDouble() * it } / values.size)
:::endfold

val start = (0.48 * rate).toInt()
val trumpet = recording("trumpet").copyOfRange(start, start + rate)
val clarinet = recording("clarinet").copyOfRange(start, start + rate)
val a = WaveformSurface.analyze(trumpet, rate, settings).slice(0.35).shape
val b = WaveformSurface.analyze(clarinet, rate, settings).slice(0.35).shape
val shift = circularWaveformShift(a, b)
val aligned = FloatArray(b.size) { i -> readCycle(b, i.toDouble() / b.size + shift) }
val warp = fitPhaseWarp(a, aligned)
val gain = (0.5 * (rms(trumpet) + rms(clarinet))).toFloat()

fun play(table: FloatArray): FloatArray {
    val note = WavetableOsc(limitHarmonics(table, 16), Param(587.33f)) * gain
    return renderSignalsOffline(1.0, note, sampleRate = rate)[0]
}

val crossfade = FloatArray(rate) { i -> (trumpet[i] + clarinet[i]) * 0.5f }
val direct = play(FloatArray(a.size) { i -> (a[i] + aligned[i]) * 0.5f })
val fourier = play(spectralWaveformBlend(a, aligned, 0.5))
val elastic = play(elasticWaveform(a, aligned, warp, 0.5))
displayAudioSamples(crossfade, rate, channel = "Audio")
displayAudioSamples(direct, rate, channel = "Direct")
displayAudioSamples(fourier, rate, channel = "Fourier")
displayAudioSamples(elastic, rate, channel = "Elastic")
```

**Audio crossfade**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/04-audio.wav" audio-spec="04-audio" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-04-audio"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Direct waveform blend**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/04-waveform.wav" audio-spec="04-waveform" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-04-waveform"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Fourier blend**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/04-fourier.wav" audio-spec="04-fourier" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-04-fourier"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Elastic blend**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/04-elastic.wav" audio-spec="04-elastic" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-04-elastic"}
Unit // The audio-renderer attribute builds this listening asset.
```

The order is raw audio crossfade, pitch-normalized waveform blend, Fourier magnitude and
shortest-arc phase blend, and elastic blend. The last three use Field's `WavetableOsc` on the
same pair of representative cycles after circular alignment.

These two sources sound similar through all three oscillators. The direct and elastic versions
differ by about 26 dB below the note in the sustain. Hear direct, elastic, direct, elastic,
then the difference amplified 16 times. The subtraction contains changes in harmonic amplitude
and phase, including phase changes that can be hard to hear in a held tone.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/04-waveform-elastic.wav" audio-spec="04-waveform-elastic" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-04-waveform-elastic"}
Unit // The audio-renderer attribute builds this listening asset.
```


## 05 · Blend across instruments

Now let the oscillator read along the fitted surfaces over time. Listen to a blend of flute
and cello section, cello section and sung vowels, and trumpet and clarinet, each at the midpoint.
The vowel source is Field's [formant synth](reference/synthesis.md#filters-kt-formantfilter), driven at
a known pitch. The cello and vowels share a C4 base so the changes in the vowel can be heard
against a held bowed note.

Change the two names, or switch one side to a sung vowel. Give both sides a C4 base pitch
while keeping the rise and fall of the pitch in each.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import kotlin.math.abs

:::fold Recording and vowel sources
val rate = 22_050
fun recording(name: String): FloatArray {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val peak = wav.samples.maxOf { abs(it) }
    val gain = (0.4f / peak).coerceAtMost(12f)
    return FloatArray(wav.samples.size) { wav.samples[it] * gain }
}

val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
fun analyzed(name: String): WaveformSurface = WaveformSurface.analyze(recording(name), rate, settings)

fun taper(samples: FloatArray, start: Int, length: Int, seconds: Double) {
    val span = (seconds * rate).toInt().coerceAtMost(length / 2)
    for (i in 0 until span) {
        val gain = i.toFloat() / span
        samples[start + i] *= gain
        samples[start + length - 1 - i] *= gain
    }
}

fun vowelVoice(pitch: Param, vowel: Param): Signal {
    val buzz = Impulse(pitch) * 4f + WhiteNoise(3L) * 0.02f
    return buzz / FormantFilter(vowel)
}

fun sungVowels(): WaveformSurface {
    val hz = 174.614
    val vowel = Param(0f).also { it.mod = Phasor(Param(0.4f)) * 4f }
    val voice = vowelVoice(Param(hz.toFloat()), vowel)
    val samples = renderSignalsOffline(2.6, voice, sampleRate = rate)[0]
    val gain = (0.4f / samples.maxOf { abs(it) }).coerceAtMost(12f)
    taper(samples, 0, samples.size, 0.11)
    for (i in samples.indices) samples[i] *= gain
    return WaveformSurface.analyzeWithPitch(samples, rate, settings) { hz }
}
:::endfold

val first = analyzed("cello")
val second = sungVowels()  // Try analyzed("flute") or analyzed("clarinet").
val fit = WaveformRegistration.fit([first, second])
val weights = WaveformMix([0.5, 0.5].toDoubleArray())
val blend = BakedWaveformMorph.bake(fit, weights, relativePitch = true)
displayAudioSamples(blend.render(rate, baseHz = 261.626, residualGain = 0.18f), rate)
```

**Flute and cello**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-flute-cello.wav" audio-spec="05-flute-cello" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-flute-cello"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Cello and sung vowels**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-cello-voice.wav" audio-spec="05-cello-voice" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-cello-voice"}
Unit // The audio-renderer attribute builds this listening asset.
```

Each row of this little score gives a start, end, MIDI pitch, vowel position, and level. The same pitch array drives the glottal oscillator and guides the waveform analysis.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

:::fold Audio sources, interpolation and score row
val rate = 22_050
fun recording(name: String): FloatArray {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val peak = wav.samples.maxOf { abs(it) }
    val gain = (0.4f / peak).coerceAtMost(12f)
    return FloatArray(wav.samples.size) { wav.samples[it] * gain }
}

val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
fun analyzed(name: String): WaveformSurface = WaveformSurface.analyze(recording(name), rate, settings)

fun vowelVoice(pitch: Param, vowel: Param): Signal {
    val buzz = Impulse(pitch) * 4f + WhiteNoise(3L) * 0.02f
    return buzz / FormantFilter(vowel)
}

fun lerp(a: Double, b: Double, fraction: Double): Double = a + (b - a) * fraction

fun smooth(value: Double): Double {
    val t = value.coerceIn(0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)
}

data class Syllable(val start: Double, val end: Double, val midi: Double, val vowel: Double, val level: Double)
:::endfold

val notes = [
    Syllable(0.0, 0.63, 57.0, 3.8, 0.8),
    Syllable(0.63, 1.08, 60.0, 3.0, 0.83),
    Syllable(1.08, 1.82, 62.0, 0.25, 1.0),
    Syllable(1.82, 2.28, 65.0, 0.9, 0.91),
    Syllable(2.28, 2.65, 64.0, 1.8, 0.83),
    Syllable(2.65, 3.24, 62.0, 0.48, 0.89),
    Syllable(3.43, 3.95, 57.0, 3.6, 0.77),
    Syllable(3.95, 4.39, 60.0, 1.8, 0.83),
    Syllable(4.39, 5.65, 62.0, 0.16, 0.94),
]
val seconds = 5.65
val count = (seconds * rate).roundToInt()
val hz = FloatArray(count)
val vowel = FloatArray(count)
val level = FloatArray(count)
var note = 0
for (i in 0 until count) {
    val time = i.toDouble() / rate
    while (note < notes.lastIndex && time >= notes[note + 1].start) note++
    val current = notes[note]
    val previous = notes[maxOf(0, note - 1)]
    val held = time - current.start
    val glide = smooth(held / 0.12)
    val startPitch = if (previous.end == current.start) previous.midi else current.midi - 0.7
    val vibrato = 0.23 * smooth((held - 0.12) / 0.4) * sin(2 * PI * 5.2 * time)
    hz[i] = patMidiToHz(lerp(startPitch, current.midi, glide) + vibrato).toFloat()
    vowel[i] = lerp(previous.vowel, current.vowel, smooth(held / 0.16)).toFloat()
    val beginsPhrase = note == 0 || previous.end < current.start
    val endsPhrase = note == notes.lastIndex || notes[note + 1].start > current.end
    val rise = smooth(held / if (beginsPhrase) 0.075 else 0.035)
    val fall = smooth((current.end - time) / if (endsPhrase) 0.16 else 0.04)
    val envelope = lerp(if (beginsPhrase) 0.0 else 0.72, 1.0, rise) *
        lerp(if (endsPhrase) 0.0 else 0.72, 1.0, fall)
    level[i] = if (time >= current.end) 0f else (current.level * envelope).toFloat()
}
fun control(samples: FloatArray) = Param(0f).also { it.mod = SamplesSignal(samples) }
val source = vowelVoice(control(hz), control(vowel)) * SamplesSignal(level)
val sung = renderSignalsOffline(seconds, source, sampleRate = rate)[0]
val gain = 0.52f / sung.maxOf { abs(it) }.coerceAtLeast(1e-5f)
for (i in sung.indices) sung[i] *= gain
val voice = WaveformSurface.analyzeWithPitch(sung, rate, settings) { time ->
    val index = (time * rate).roundToInt().coerceIn(sung.indices)
    hz[index].toDouble().takeIf { level[index] > 0.025f }
}

val fit = WaveformRegistration.fit(
    [analyzed("cello"), voice],
    WaveformRegistrationSettings(timeRows = 210, timeRadius = 0.0),
)
val singing = [0.0, 1.0].toDoubleArray()
val weights = WaveformMix(
    shape = [0.38, 0.62].toDoubleArray(), deformation = [0.58, 0.42].toDoubleArray(),
    pitch = singing, envelope = singing, time = singing, attack = singing, residual = singing,
)
val blend = BakedWaveformMorph.bake(fit, weights).render(rate, attackGain = 0.30f, residualGain = 0.10f)
displayAudioSamples(sung, rate, channel = "Voice")
displayAudioSamples(blend, rate, channel = "Cello and voice")
```

**Sung phrase, unblended**

The same voice sings a short D-minor phrase with a breath, slides between notes, and vibrato
that grows during longer vowels. The cello blend below follows its exact pitch and timing
while borrowing the bowed cycle shape.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-sung-phrase.wav" audio-spec="05-sung-phrase" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-sung-phrase"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Cello and sung phrase**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-cello-song.wav" audio-spec="05-cello-song" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-cello-song"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Trumpet and clarinet**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-trumpet-clarinet.wav" audio-spec="05-trumpet-clarinet" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-trumpet-clarinet"}
Unit // The audio-renderer attribute builds this listening asset.
```

The cello sample is a unison section. Differences between players can leak into the residual.
This is a good example of why a model that follows a single pitch can leave behind pitched
sound too.

### Piano and prepared piano

Field's physical [piano model](sound.md#preparing-the-piano) lets you strike the same A4 twice, with a loose bolt on
one of its strings for the second strike. The other strings keep a pitched component while the
bolt shifts partials and adds a rattle. Listen in order to **piano → elastic midpoint → prepared
piano**. All three strikes share the same listening gain. The automatic midpoint has a strong
octave: between 0.18 and 0.58 seconds into the strike, the 880 Hz partial is about 9 dB above
the 440 Hz partial. The pitch estimate and the strongest partial can tell you different things.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-piano-prepared.wav" audio-spec="05-piano-prepared" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-piano-prepared"}
Unit // The audio-renderer attribute builds this listening asset.
```

For a pitch check, play F4 on the plain piano and keep A4 on the prepared piano.
The pitch control would give G4 halfway between those frequencies. With automatic analysis,
YIN finds a stable pitch in the plain strike and rejects every window in the measured sustain
of the prepared strike. With the full residual mixed in, it reports a pitch in only 4% of the
midpoint's sustain windows. Listen in order to
**F4 → automatic blend → prepared A4**.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-piano-pitch-gap.wav" audio-spec="05-piano-pitch-gap" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-piano-pitch-gap"}
Unit // The audio-renderer attribute builds this listening asset.
```

A second pass supplies the two scheduled MIDI pitches to the analysis and turns down the
untransposed residual in the blend to 18%. The midpoint measures 391.1 Hz over the sustain,
with every window voiced. In two sustain windows, the component near G4 is 4–11 dB stronger
than its octave. The two source strikes are the same in both examples.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-piano-score-pitch.wav" audio-spec="05-piano-score-pitch" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-piano-score-pitch"}
Unit // The audio-renderer attribute builds this listening asset.
```

Set the two keys, play them through the piano model, and feed their MIDI frequencies back into
the analyzer. Set `guidePitch = false` to hear what the automatic detector keeps.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.analysis.waveform.WaveformSurface

:::fold Piano strike and loose bolt
val rate = 22_050

fun pianoStrike(key: Int, preparations: List<PianoPreparation>): FloatArray =
    pianoRender(
        2.1,
        Piano(sampleRate = rate, room = Param(0f), thump = Param(0.5f), preparations = preparations),
    ) {
        noteOn(key, 0.73, atFrame = (rate * 0.035).toLong())
        noteOff(key, atFrame = (rate * 1.56).toLong())
    }.mono

fun looseBolt(key: Int, grams: Double = 1.8): PianoPreparation = PianoPreparation(
    key..key, position = Param(0.30f), mass = Param(grams.toFloat()),
    rattle = Param(0.75f), gap = Param(0.12f), string = 1,
)
:::endfold

val plainKey = 65
val preparedKey = 69
val guidePitch = true
val dry = pianoStrike(plainKey, [])
val prepared = pianoStrike(preparedKey, [looseBolt(preparedKey)])
fun analyze(samples: FloatArray, key: Int): WaveformSurface {
    val hz = patMidiToHz(key.toDouble())
    val settings = WaveformAnalysis(minHz = hz * 0.55, maxHz = hz * 1.4, attackSeconds = 0.13)
    if (!guidePitch) return WaveformSurface.analyze(samples, rate, settings)
    return WaveformSurface.analyzeWithPitch(samples, rate, settings) { time ->
        hz.takeIf { time in 0.035..1.68 }
    }
}

val fit = WaveformRegistration.fit(
    [analyze(dry, plainKey), analyze(prepared, preparedKey)],
    WaveformRegistrationSettings(timeRadius = 0.10),
)
val morph = BakedWaveformMorph.bake(fit, WaveformMix([0.5, 0.5].toDoubleArray()))
displayAudioSamples(morph.render(rate, residualGain = if (guidePitch) 0.18f else 1f), rate)
```

### Prepared cello

The cello recording and the prepared piano D5 are both near 588 Hz. Hear **bowed cello →
midpoint → prepared piano**. The prepared source uses the same loose bolt as the A4 study.
The blend follows the pitch of the cello and the scheduled D5 on the piano. It brings in the
piano strike and half the raw remainder, which carries some of the bolt's rattle.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-prepared-cello.wav" audio-spec="05-prepared-cello" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-prepared-cello"}
Unit // The audio-renderer attribute builds this listening asset.
```

For the bowed version, keep the D5 preparation and exchange the plain piano for the recorded cello.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import kotlin.math.abs

:::fold Recorded cello and piano model
val rate = 22_050
fun recording(name: String): FloatArray {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val peak = wav.samples.maxOf { abs(it) }
    val gain = (0.4f / peak).coerceAtMost(12f)
    return FloatArray(wav.samples.size) { wav.samples[it] * gain }
}

val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
fun analyzed(name: String): WaveformSurface = WaveformSurface.analyze(recording(name), rate, settings)

fun pianoStrike(key: Int, preparations: List<PianoPreparation>): FloatArray =
    pianoRender(
        2.1,
        Piano(sampleRate = rate, room = Param(0f), thump = Param(0.5f), preparations = preparations),
    ) {
        noteOn(key, 0.73, atFrame = (rate * 0.035).toLong())
        noteOff(key, atFrame = (rate * 1.56).toLong())
    }.mono

fun looseBolt(key: Int, grams: Double = 1.8): PianoPreparation = PianoPreparation(
    key..key, position = Param(0.30f), mass = Param(grams.toFloat()),
    rattle = Param(0.75f), gap = Param(0.12f), string = 1,
)
:::endfold

val key = 74
val piano = pianoStrike(key, [looseBolt(key)])
val prepared = WaveformSurface.analyzeWithPitch(piano, rate, settings) { time ->
    patMidiToHz(key.toDouble()).takeIf { time in 0.035..1.68 }
}
val fit = WaveformRegistration.fit([analyzed("cello"), prepared], WaveformRegistrationSettings(timeRadius = 0.12))
val morph = BakedWaveformMorph.bake(fit, WaveformMix([0.5, 0.5].toDoubleArray()))
displayAudioSamples(morph.render(rate, residualGain = 0.5f), rate)
```

## 06 · Align two evolving phrases

The flute and clarinet play the same five intervals with different note lengths. Listen to
the clarinet source alongside the flute in study 03. Compare the same midpoint mix with timing
matched in proportion to source duration and with timing fitted by dynamic time warping (DTW).

**Clarinet phrase, original**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/06-second.wav" audio-spec="06-second" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-06-second"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Linear timing**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/06-linear-time.wav" audio-spec="06-linear-time" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-06-linear-time"}
Unit // The audio-renderer attribute builds this listening asset.
```

**DTW timing**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/06-dtw.wav" audio-spec="06-dtw" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-06-dtw"}
Unit // The audio-renderer attribute builds this listening asset.
```

The clock plot lets you see how far corresponding notes move. A horizontal stretch means
the second recording moves more slowly over that part of the reference. At the four interior
onsets, mean timing error drops from 442 ms with linear timing to 22 ms with DTW.

```diffstatic_runner {data-lang=kotlin screenshot="assets/waveform_morph/timing.png" capture="box" open-outputs="true" embed=true wait="1.5" timeout="120" w="780" h="360" name="waveform-morph-timing" alt="The clarinet time map bends away from a linear mapping as note lengths change"}
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import kotlin.math.abs
import kotlin.math.pow

:::fold Cut five notes from a recording
val rate = 22_050
fun recording(name: String): FloatArray {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val peak = wav.samples.maxOf { abs(it) }
    val gain = (0.4f / peak).coerceAtMost(12f)
    return FloatArray(wav.samples.size) { wav.samples[it] * gain }
}

fun taper(samples: FloatArray, start: Int, length: Int, seconds: Double) {
    val span = (seconds * rate).toInt().coerceAtMost(length / 2)
    for (i in 0 until span) {
        val gain = i.toFloat() / span
        samples[start + i] *= gain
        samples[start + length - 1 - i] *= gain
    }
}

fun phrase(name: String, lengths: List<Double>): FloatArray {
    val source = StereoAudioSample(recording(name), sampleRate = rate.toFloat())
    val pitches = [0.0, 5.0, 2.0, -2.0, 4.0]
    val gains = [0.48, 0.92, 0.57, 1.0, 0.73]
    val gap = (rate * 0.045).toInt()
    val sizes = lengths.map { (it * rate).toInt() }
    val samples = FloatArray(sizes.sum() + gap * (sizes.size - 1))
    var offset = 0
    for (note in sizes.indices) {
        val ratio = 2.0.pow(pitches[note] / 12)
        for (i in 0 until sizes[note]) samples[offset + i] = (source.readLeft(i * ratio) * gains[note]).toFloat()
        taper(samples, offset, sizes[note], 0.035)
        offset += sizes[note] + gap
    }
    return samples
}
:::endfold

val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
val a = phrase("flute", [0.9, 1.5, 0.62, 1.6, 0.85])
val b = phrase("clarinet", [1.48, 0.66, 1.18, 0.75, 1.54])
val sources = [a, b].map { WaveformSurface.analyze(it, rate, settings) }
val aligned = WaveformRegistration.fit(sources, WaveformRegistrationSettings(timeRows = 132, timeRadius = 0.27))
val clocks = (0 until aligned.timeRows).map(aligned::sourceTimes)
val flute = clocks.map { it[0] }
val clarinet = clocks.map { it[1] }
val linear = flute.map { it * clarinet.last() / flute.last() }
showSignals("Linear time" to linear, "DTW" to clarinet, x = flute, xTitle = "Flute (s)", yTitle = "Clarinet (s)", height = 285)
```

## 07 · Move the residual to another sound

Start with the cello's periodic layer. Add the flute's attack and residual at the same source time to keep
the cello pitch and borrow what its periodic model left behind. The final clip sends that
residual through [`LpcWhiten`](reference/audio.md#lpc-kt-lpcwhiten) first, so its
broad spectral envelope is reduced. The solo residual is amplified for listening.

Toggle `whiten` in the following example to hear what LPC does to the flute’s remainder
before you add it to the cello.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import kotlin.math.abs
import kotlin.math.sqrt

:::fold Recording and analysis
val rate = 22_050
fun recording(name: String): FloatArray {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val peak = wav.samples.maxOf { abs(it) }
    val gain = (0.4f / peak).coerceAtMost(12f)
    return FloatArray(wav.samples.size) { wav.samples[it] * gain }
}

val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
fun analyzed(name: String): WaveformSurface = WaveformSurface.analyze(recording(name), rate, settings)

fun rms(values: FloatArray): Double = sqrt(values.sumOf { it.toDouble() * it } / values.size)
:::endfold

val whiten = true
val donor = recording("flute")
val periodicFlute = WaveformSurface.analyze(donor, rate, settings).periodic()
val cello = analyzed("cello").periodic()
val remainder = FloatArray(donor.size) { donor[it] - periodicFlute[it] }
val carrier = if (whiten) {
    val filtered = SamplesSignal(remainder) / LpcWhiten(order = 20, frameSize = 512, hop = 128)
    renderSignalsOffline(donor.size.toDouble() / rate, filtered, sampleRate = rate)[0]
} else remainder
val available = carrier.copyOf(cello.size)
val gain = 0.25 * rms(cello) / rms(available).coerceAtLeast(0.0001)
val result = FloatArray(cello.size) { i -> (cello[i] + gain * available[i]).toFloat() }
displayAudioSamples(result, rate)
```

**Cello periodic layer**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/07-cello.wav" audio-spec="07-cello" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-07-cello"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Solo flute residual**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/07-flute-residual.wav" audio-spec="07-flute-residual" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-07-flute-residual"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Residual transfer**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/07-transfer.wav" audio-spec="07-transfer" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-07-transfer"}
Unit // The audio-renderer attribute builds this listening asset.
```

**LPC-whitened transfer**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/07-lpc.wav" audio-spec="07-lpc" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-07-lpc"}
Unit // The audio-renderer attribute builds this listening asset.
```

The additive remainder can contain anything the oscillator missed, including a pitched
component. If you hear two pitches when you move it, use less of the residual or tighten the
pitch analysis. The LPC prediction residual and the subtraction residual answer different
questions. LPC removes a predictable spectral envelope, while the waveform model removes a
tracked periodic signal.

## 08 · Navigate four recordings

Put four instruments in the corners of a pad. The two coordinates give bilinear weights
for flute, cello, trumpet and clarinet. The player under the pad renders the sound at one
position. In the clip below we sweep around the pad on a single note.
[Give the pad a shared centre](#give-the-pad-a-shared-centre) compares different reference choices.

**Four way path**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/08-four-way.wav" audio-spec="08-four-way" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-08-four-way"}
Unit // The audio-renderer attribute builds this listening asset.
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/waveform_morph/pad.png" capture="box" open-outputs="true" embed=true wait="1.5" timeout="120" w="760" h="380" name="waveform-morph-pad" alt="Field XY control for blending flute, cello, trumpet and clarinet, with a Render blend button"}
import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import kotlin.math.abs

:::fold Load and analyze the four sources
val rate = 22_050
fun recording(name: String): FloatArray {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val peak = wav.samples.maxOf { abs(it) }
    val gain = (0.4f / peak).coerceAtMost(12f)
    return FloatArray(wav.samples.size) { wav.samples[it] * gain }
}

val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
fun analyzed(name: String): WaveformSurface = WaveformSurface.analyze(recording(name), rate, settings)
:::endfold

val registration = WaveformRegistration.fit(["flute", "cello", "trumpet", "clarinet"].map(::analyzed))
var x = 0.5
var y = 0.5
fun audition() {
    val cornerWeights = [(1 - x) * (1 - y), x * (1 - y), (1 - x) * y, x * y].toDoubleArray()
    val mix = WaveformMix(cornerWeights)
    val sound = BakedWaveformMorph.bake(registration, mix, relativePitch = true)
    displayAudioSamples(sound.render(rate, baseHz = 261.626), rate, channel = "blend", label = "Four-way blend")
}

controlGroup("mix") {
    vec2Control(
        "Source position",
        hoverText = "Upper left flute, upper right cello. Lower left trumpet, lower right clarinet.",
    ) {
        x = (0.5 + 0.5 * it.x).coerceIn(0.0, 1.0)
        y = (0.5 - 0.5 * it.y).coerceIn(0.0, 1.0)
    }
    button("Render blend") { down -> if (down) audition() }
}
audition()
displayOpen("mix")
```

To steer a sounding note, put the following in a Kotlin box and launch it. The pad drives
two Field `Param` signals. The grid interpolates between baked blends with one shared
oscillator phase and a fixed four-second clock. Relaunch the box to play another note.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformMorphGrid
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import kotlin.math.abs

:::fold Load and analyze the four sources
val rate = 22_050
fun recording(name: String): FloatArray {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val peak = wav.samples.maxOf { abs(it) }
    val gain = (0.4f / peak).coerceAtMost(12f)
    return FloatArray(wav.samples.size) { wav.samples[it] * gain }
}

val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
fun analyzed(name: String): WaveformSurface = WaveformSurface.analyze(recording(name), rate, settings)
:::endfold

val fit = WaveformRegistration.fit(["flute", "cello", "trumpet", "clarinet"].map(::analyzed))
val morph = WaveformMorphGrid.bake(fit, resolution = 5, relativePitch = true, durationSeconds = 4.0) { x, y ->
    val weights = [(1 - x) * (1 - y), x * (1 - y), (1 - x) * y, x * y]
    WaveformMix(weights.toDoubleArray())
}
val x = Param(0.5f)
val y = Param(0.5f)
controlGroup("performance") {
    vec2Control("Source position") {
        x.base = 0.5f + 0.5f * it.x
        y.base = 0.5f - 0.5f * it.y
    }
}
audio(morph.voice(x, y, baseHz = 261.626), gain = 0.8f)
```

The first source supplies the common time and phase axes. Each new source needs one fit against
that reference. A different reference can change the intermediate blends, even with the same
endpoints and weights.

## 09 · Extrapolate shape and phase

The two source cycles have first-harmonic amplitudes of 1.0 and 0.6, with stronger even harmonics
in the second. Inside the blend, you hear the oscillator's 165 Hz fundamental. With shape weights
−1.5 and 2.5, the first harmonic cancels: `−1.5 × 1.0 + 2.5 × 0.6 = 0`. The second harmonic
survives at 330 Hz. The oscillator keeps running at 165 Hz.

**Inside the blend**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/09-interior.wav" audio-spec="09-interior" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-09-interior"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Extrapolated shape and phase · continuous sweep**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/09-extrapolated.wav" audio-spec="09-extrapolated" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-09-extrapolated"}
Unit // The audio-renderer attribute builds this listening asset.
```

The sweep starts inside the blend and approaches the cancellation at 2.6 seconds. For the next
two seconds the shape weights stay there while the phase stretch increases. Listen to the
octave change colour as its upper partials move. The sweep then continues past cancellation,
bringing the 165 Hz component back with reversed polarity, before returning to the starting
shape. The oscillator runs at 165 Hz throughout. Each table is level-matched, and playback
interpolates between the tables without restarting the note.

Edit the shape and stretch control points to change the sweep. The bake makes a new warped
cycle 160 times a second, and the audio-rate oscillator interpolates between the two
surrounding cycles at the current phase.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.PhaseWarp
import afield.audio.analysis.waveform.elasticWaveform
import afield.audio.synth.FFT
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

:::fold Build the two source cycles and filter high harmonics
fun lerp(a: Double, b: Double, fraction: Double): Double = a + (b - a) * fraction

fun rms(values: FloatArray): Double = sqrt(values.sumOf { it.toDouble() * it } / values.size)

fun readCycle(table: FloatArray, phase: Double): Float {
    val index = (phase - floor(phase)) * table.size
    val i = index.toInt()
    val fraction = (index - i).toFloat()
    return table[i] + (table[(i + 1) % table.size] - table[i]) * fraction
}

fun limitHarmonics(cycle: FloatArray, harmonics: Int): FloatArray {
    val n = cycle.size
    val fft = FFT(n)
    val spectrum = FloatArray(2 * n)
    fft.realToComplex(cycle, spectrum)
    fft.forward(spectrum)
    for (bin in harmonics + 1 until n - harmonics) {
        spectrum[2 * bin] = 0f
        spectrum[2 * bin + 1] = 0f
    }
    fft.inverse(spectrum)
    return FloatArray(n) { spectrum[2 * it] }
}

fun extrapolationRow(shapeMix: Double, phaseStretch: Double): FloatArray {
    val size = 256
    val a = FloatArray(size) { i ->
        val p = 2 * PI * i / size
        (sin(p) + 0.14 * sin(2 * p) + 0.06 * sin(4 * p)).toFloat()
    }
    val correspondingB = FloatArray(size) { i ->
        val p = 2 * PI * i / size
        (0.6 * sin(p) + 0.38 * sin(2 * p) - 0.08 * sin(4 * p)).toFloat()
    }
    val warp = PhaseWarp(rotation = 0.035, coefficients = [0.0, 0.0, 0.45, -0.20].toDoubleArray())
    val map = warp.phaseMap(size)
    val b = FloatArray(size) { i -> readCycle(correspondingB, map.inverse(i.toDouble() / size)) }
    return elasticWaveform(a, b, warp, shapeMix, phaseMix = 0.65, phaseStretch = phaseStretch)
}
:::endfold

// At weight 2.5 all surviving harmonics are even. Sweep phase stretch here before
// bringing the fundamental back with opposite polarity, then return to the first table.
val times = [0.0, 1.0, 2.6, 4.5, 5.05, 6.4, 8.0, 8.2]
val shapeWeights = [0.65, 1.1, 2.5, 2.5, 2.75, 4.8, 0.65, 0.65]
val phaseStretches = [1.0, 1.3, 1.4, 6.4, 3.8, 2.9, 1.0, 1.0]
val framesPerSecond = 160.0
var segment = 0
val tables = Array((times.last() * framesPerSecond).toInt() + 1) { row ->
    val second = row / framesPerSecond
    while (segment < times.lastIndex - 1 && second > times[segment + 1]) segment++
    val t = (second - times[segment]) / (times[segment + 1] - times[segment])
    val progress = t * t * (3.0 - 2.0 * t)
    val shape = lerp(shapeWeights[segment], shapeWeights[segment + 1], progress)
    val stretch = lerp(phaseStretches[segment], phaseStretches[segment + 1], progress)
    val cycle = extrapolationRow(shape, stretch)
    val wave = limitHarmonics(cycle, 32)
    val gain = (0.18 / rms(wave)).toFloat()
    FloatArray(wave.size) { wave[it] * gain }
}
val voice = object : Signal() {
    private var tablePosition = 0.0
    private var phase = 0.0

    override fun generate(output: FloatArray, numFrames: Int, ctx: SynthContext) {
        val tableStep = framesPerSecond / ctx.sampleRate
        val phaseStep = 165.0 / ctx.sampleRate
        for (i in 0 until numFrames) {
            val row = tablePosition.toInt().coerceAtMost(tables.lastIndex - 1)
            val a = readCycle(tables[row], phase).toDouble()
            val b = readCycle(tables[row + 1], phase).toDouble()
            output[i] = lerp(a, b, tablePosition - row).toFloat()
            tablePosition = (tablePosition + tableStep).coerceAtMost(tables.lastIndex.toDouble())
            phase += phaseStep
            phase -= floor(phase)
        }
    }
}

val rate = 22_050
displayAudioSamples(renderSignalsOffline(times.last(), voice, sampleRate = rate)[0], rate)
```

## Play the blends

[MARF lanterns](#marf-lanterns) · [Crosscurrent](#crosscurrent) · [Fault line](#fault-line)

### Hammer and bow

A D-minor phrase begins with a freshly modelled piano strike at each played key, then
crossfades into the bowed waveform over about 230 ms. The strike plays on its own time
axis, and the morph supplies the pitched body. Hear the short notes answer against a
low cello line.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/music-hammer-and-bow.wav" audio-spec="music-hammer-and-bow" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-music-hammer-and-bow"}
Unit // The audio-renderer attribute builds this listening asset.
```

Watch the two ramps. The first moves through the shape mix and the second drives deformation. Each short piano sample starts at the actual MIDI key and hands off to the moving wavetable.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformMorphGrid
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

:::fold Schedule pattern events and mix their notes
val rate = 22_050

fun play(
    score: FloatArray,
    pattern: PatPattern<String>,
    cps: Double,
    gain: Float,
    attack: Double,
    tail: Double = 0.07,
    voice: (hz: Double, duration: Double, index: Int) -> Signal,
) {
    val duration = score.size.toDouble() / rate
    for ((index, event) in pattern.scheduled(cps = cps, clock = null).takeWhile { it.start < duration - 0.40 }.withIndex()) {
        val key = event.value.toDoubleOrNull() ?: continue
        val length = (event.end - event.start + tail).coerceAtMost(2.6)
        val source = renderSignalsOffline(length, voice(patMidiToHz(key), length, index), sampleRate = rate)[0]
        val start = (event.start * rate).roundToInt()
        val count = min(score.size - start, source.size)
        val rise = (attack * rate).coerceAtLeast(1.0)
        val fall = (tail * rate).coerceAtLeast(1.0)
        for (i in 0 until count) {
            val edge = min(i / rise, (count - 1 - i) / fall).coerceIn(0.0, 1.0)
            val window = edge * edge * (3 - 2 * edge)
            score[start + i] += (gain * window * source[i]).toFloat()
        }
    }
}

fun finish(score: FloatArray, echo: Float, delay: Float): FloatArray {
    val mix = SamplesSignal(score) / Delay(delayTime = Param(delay), feedback = Param(0.36f), mix = Param(echo))
    val result = renderSignalsOffline(score.size.toDouble() / rate, mix, sampleRate = rate)[0]
    val gain = 0.62f / result.maxOf { abs(it) }.coerceAtLeast(1e-5f)
    val fade = rate / 4
    return FloatArray(result.size) { i ->
        val tail = ((result.lastIndex - i).toFloat() / fade).coerceIn(0f, 1f)
        result[i] * gain * tail
    }
}

fun recording(name: String): FloatArray {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val peak = wav.samples.maxOf { abs(it) }
    val gain = (0.4f / peak).coerceAtMost(12f)
    return FloatArray(wav.samples.size) { wav.samples[it] * gain }
}

val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
fun analyzed(name: String): WaveformSurface = WaveformSurface.analyze(recording(name), rate, settings)

fun pianoStrike(key: Int, preparations: List<PianoPreparation>): FloatArray =
    pianoRender(
        2.1,
        Piano(sampleRate = rate, room = Param(0f), thump = Param(0.5f), preparations = preparations),
    ) {
        noteOn(key, 0.73, atFrame = (rate * 0.035).toLong())
        noteOff(key, atFrame = (rate * 1.56).toLong())
    }.mono

fun looseBolt(key: Int, grams: Double = 1.8): PianoPreparation = PianoPreparation(
    key..key, position = Param(0.30f), mass = Param(grams.toFloat()),
    rattle = Param(0.75f), gap = Param(0.12f), string = 1,
)

fun hammerStrike(key: Int): FloatArray {
    val preparation = PianoPreparation(
        key..key, position = Param(0.30f), mass = Param(0.65f), damping = Param(5f), string = 1,
    )
    val samples = pianoRender(
        0.26,
        Piano(sampleRate = rate, room = Param(0f), thump = Param(0.15f), preparations = [preparation]),
    ) { noteOn(key, 0.69, atFrame = 0) }.mono
    val gain = 0.22f / samples.maxOf { abs(it) }.coerceAtLeast(1e-5f)
    return FloatArray(samples.size) { samples[it] * gain }
}

fun pair(x: Double) = [1 - x, x].toDoubleArray()
:::endfold

val key = 74
val piano = pianoStrike(key, [looseBolt(key)])
val prepared = WaveformSurface.analyzeWithPitch(piano, rate, settings) { t ->
    patMidiToHz(key.toDouble()).takeIf { t in 0.035..1.68 }
}

val registration = WaveformRegistration.fit(
    [analyzed("cello"), prepared],
    WaveformRegistrationSettings(timeRows = 76, timeRadius = 0.12),
)
val bank = WaveformMorphGrid.bake(registration, resolution = 5, relativePitch = true, durationSeconds = 2.6) { x, y ->
    WaveformMix(
        shape = pair(x),
        deformation = pair(y),
        pitch = pair(0.0),
        envelope = pair(0.20),
        time = pair(0.35),
        phaseStretch = 1 + y * 0.65,
    )
}

val duration = 11.6
val score = FloatArray((duration * rate).roundToInt())

val strikes = HashMap<Int, FloatArray>()
// D minor up to the ninth, then a descending answer. A keyed strike opens into the bow.
play(score, pat("<50 [57 ~] 62 [60 57] 53 [57 55] 52 [48 ~]>"), cps = 0.88, gain = 0.8f, attack = 0.004) { hz, length, i ->
    val finalShape = if (i % 5 == 3) 0.68f else 0.16f
    val shape = Line(0.96f, finalShape, (length * 0.62).toFloat())
    val geometry = Line(0.25f, 0.83f, (length * 0.65).toFloat())
    val key = patHzToMidi(hz).roundToInt()
    val hammer = SamplesSignal(strikes.getOrPut(key) { hammerStrike(key) })
    val bow = bank.voice(shape, geometry, hz, attackGain = 0f, residualGain = 0f)
    val bowMix = Line(0f, 1f, min(0.23, length * 0.58).toFloat())
    hammer * (Const(1f) - bowMix) + bow * bowMix
}
play(score, pat("<38 ~ 45 ~ 41 ~ 40 ~>"), cps = 0.88, gain = 0.52f, attack = 0.13) { hz, _, _ ->
    bank.voice(Const(0.20f), Const(0.15f), hz, attackGain = 0f, residualGain = 0f)
}
val result = finish(score, echo = 0.18f, delay = 0.29f)

displayAudioSamples(result, rate)
```

### Sung strings

One line moves from bow to vowel and back against a lower open fifth. Listen for the vowel
colour changing inside the sustained notes. Pitch, envelope and phase move independently.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/music-sung-strings.wav" audio-spec="music-sung-strings" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-music-sung-strings"}
Unit // The audio-renderer attribute builds this listening asset.
```

Reverse the direction of every other lead voice, then give the lower fifth a much slower ramp.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformMorphGrid
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

:::fold Schedule pattern events and mix their notes
val rate = 22_050

fun play(
    score: FloatArray,
    pattern: PatPattern<String>,
    cps: Double,
    gain: Float,
    attack: Double,
    tail: Double = 0.07,
    voice: (hz: Double, duration: Double, index: Int) -> Signal,
) {
    val duration = score.size.toDouble() / rate
    for ((index, event) in pattern.scheduled(cps = cps, clock = null).takeWhile { it.start < duration - 0.40 }.withIndex()) {
        val key = event.value.toDoubleOrNull() ?: continue
        val length = (event.end - event.start + tail).coerceAtMost(2.6)
        val source = renderSignalsOffline(length, voice(patMidiToHz(key), length, index), sampleRate = rate)[0]
        val start = (event.start * rate).roundToInt()
        val count = min(score.size - start, source.size)
        val rise = (attack * rate).coerceAtLeast(1.0)
        val fall = (tail * rate).coerceAtLeast(1.0)
        for (i in 0 until count) {
            val edge = min(i / rise, (count - 1 - i) / fall).coerceIn(0.0, 1.0)
            val window = edge * edge * (3 - 2 * edge)
            score[start + i] += (gain * window * source[i]).toFloat()
        }
    }
}

fun finish(score: FloatArray, echo: Float, delay: Float): FloatArray {
    val mix = SamplesSignal(score) / Delay(delayTime = Param(delay), feedback = Param(0.36f), mix = Param(echo))
    val result = renderSignalsOffline(score.size.toDouble() / rate, mix, sampleRate = rate)[0]
    val gain = 0.62f / result.maxOf { abs(it) }.coerceAtLeast(1e-5f)
    val fade = rate / 4
    return FloatArray(result.size) { i ->
        val tail = ((result.lastIndex - i).toFloat() / fade).coerceIn(0f, 1f)
        result[i] * gain * tail
    }
}

fun recording(name: String): FloatArray {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val peak = wav.samples.maxOf { abs(it) }
    val gain = (0.4f / peak).coerceAtMost(12f)
    return FloatArray(wav.samples.size) { wav.samples[it] * gain }
}

val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
fun analyzed(name: String): WaveformSurface = WaveformSurface.analyze(recording(name), rate, settings)

fun taper(samples: FloatArray, start: Int, length: Int, seconds: Double) {
    val span = (seconds * rate).toInt().coerceAtMost(length / 2)
    for (i in 0 until span) {
        val gain = i.toFloat() / span
        samples[start + i] *= gain
        samples[start + length - 1 - i] *= gain
    }
}

fun vowelVoice(pitch: Param, vowel: Param): Signal {
    val buzz = Impulse(pitch) * 4f + WhiteNoise(3L) * 0.02f
    return buzz / FormantFilter(vowel)
}

fun sungVowels(): WaveformSurface {
    val hz = 174.614
    val vowel = Param(0f).also { it.mod = Phasor(Param(0.4f)) * 4f }
    val voice = vowelVoice(Param(hz.toFloat()), vowel)
    val samples = renderSignalsOffline(2.6, voice, sampleRate = rate)[0]
    val gain = (0.4f / samples.maxOf { abs(it) }).coerceAtMost(12f)
    taper(samples, 0, samples.size, 0.11)
    for (i in samples.indices) samples[i] *= gain
    return WaveformSurface.analyzeWithPitch(samples, rate, settings) { hz }
}

fun pair(x: Double) = [1 - x, x].toDoubleArray()
:::endfold

val registration = WaveformRegistration.fit(
    [analyzed("cello"), sungVowels()],
    WaveformRegistrationSettings(timeRows = 84, timeRadius = 0.0),
)
val bank = WaveformMorphGrid.bake(registration, resolution = 5, relativePitch = true, durationSeconds = 2.6) { x, y ->
    WaveformMix(
        shape = pair(x),
        deformation = pair(y),
        pitch = pair(0.28),
        envelope = pair(0.42),
        time = pair(0.5),
        attack = pair(0.12),
        residual = pair(x),
        phaseStretch = 0.65 + 1.1 * y,
    )
}

val duration = 13.8
val score = FloatArray((duration * rate).roundToInt())

// Alternating A and E above an open lower fifth. The voices move in opposing timbre directions.
play(score, pat("<57 64 65 [62 60] 57 60 55 57>"), cps = 0.69, gain = 0.86f, attack = 0.08, tail = 0.47) { hz, length, i ->
    val start = if (i % 2 == 0) 0.06f else 0.93f
    val shape = Line(start, 1f - start, (length * 0.84).toFloat())
    val geometry = Line(0.18f, 0.90f, (length * 0.55).toFloat())
    bank.voice(shape, geometry, hz, attackGain = 0.22f, residualGain = 0.07f)
}
play(score, pat("<[45,52] [45,55] [41,53] [43,55]>"), cps = 0.345, gain = 0.24f, attack = 0.32, tail = 0.50) { hz, _, _ ->
    bank.voice(Line(0.12f, 0.45f, 2.3f), Const(0.28f), hz, attackGain = 0f, residualGain = 0.06f)
}
val result = finish(score, echo = 0.23f, delay = 0.37f)

displayAudioSamples(result, rate)
```

### Octave switches

A short repeating score uses the two cycles from study 09 at several pitches. Some notes
change which harmonic dominates midway through. The bass holds the fundamental cycle
underneath them.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/music-octave-switches.wav" audio-spec="music-octave-switches" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-music-octave-switches"}
Unit // The audio-renderer attribute builds this listening asset.
```

The bass repeats in the original register while the upper line switches which harmonic
carries the note. Watch `share`: it holds low, rises during a note, holds high, then falls. Both
oscillators start at the same phase and use the same score pitch. Shortening the ascending ramp
changes the accent without changing when the next MIDI note lands.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.PhaseWarp
import afield.audio.analysis.waveform.elasticWaveform
import afield.audio.synth.FFT
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

:::fold Schedule pattern events and mix their notes
val rate = 22_050

fun play(
    score: FloatArray,
    pattern: PatPattern<String>,
    cps: Double,
    gain: Float,
    attack: Double,
    tail: Double = 0.07,
    voice: (hz: Double, duration: Double, index: Int) -> Signal,
) {
    val duration = score.size.toDouble() / rate
    for ((index, event) in pattern.scheduled(cps = cps, clock = null).takeWhile { it.start < duration - 0.40 }.withIndex()) {
        val key = event.value.toDoubleOrNull() ?: continue
        val length = (event.end - event.start + tail).coerceAtMost(2.6)
        val source = renderSignalsOffline(length, voice(patMidiToHz(key), length, index), sampleRate = rate)[0]
        val start = (event.start * rate).roundToInt()
        val count = min(score.size - start, source.size)
        val rise = (attack * rate).coerceAtLeast(1.0)
        val fall = (tail * rate).coerceAtLeast(1.0)
        for (i in 0 until count) {
            val edge = min(i / rise, (count - 1 - i) / fall).coerceIn(0.0, 1.0)
            val window = edge * edge * (3 - 2 * edge)
            score[start + i] += (gain * window * source[i]).toFloat()
        }
    }
}

fun finish(score: FloatArray, echo: Float, delay: Float): FloatArray {
    val mix = SamplesSignal(score) / Delay(delayTime = Param(delay), feedback = Param(0.36f), mix = Param(echo))
    val result = renderSignalsOffline(score.size.toDouble() / rate, mix, sampleRate = rate)[0]
    val gain = 0.62f / result.maxOf { abs(it) }.coerceAtLeast(1e-5f)
    val fade = rate / 4
    return FloatArray(result.size) { i ->
        val tail = ((result.lastIndex - i).toFloat() / fade).coerceIn(0f, 1f)
        result[i] * gain * tail
    }
}

fun readCycle(table: FloatArray, phase: Double): Float {
    val index = (phase - floor(phase)) * table.size
    val i = index.toInt()
    val fraction = (index - i).toFloat()
    return table[i] + (table[(i + 1) % table.size] - table[i]) * fraction
}

fun limitHarmonics(cycle: FloatArray, harmonics: Int): FloatArray {
    val n = cycle.size
    val fft = FFT(n)
    val spectrum = FloatArray(2 * n)
    fft.realToComplex(cycle, spectrum)
    fft.forward(spectrum)
    for (bin in harmonics + 1 until n - harmonics) {
        spectrum[2 * bin] = 0f
        spectrum[2 * bin + 1] = 0f
    }
    fft.inverse(spectrum)
    return FloatArray(n) { spectrum[2 * it] }
}

fun extrapolationRow(shapeMix: Double, phaseStretch: Double): FloatArray {
    val size = 256
    val a = FloatArray(size) { i ->
        val p = 2 * PI * i / size
        (sin(p) + 0.14 * sin(2 * p) + 0.06 * sin(4 * p)).toFloat()
    }
    val correspondingB = FloatArray(size) { i ->
        val p = 2 * PI * i / size
        (0.6 * sin(p) + 0.38 * sin(2 * p) - 0.08 * sin(4 * p)).toFloat()
    }
    val warp = PhaseWarp(rotation = 0.035, coefficients = [0.0, 0.0, 0.45, -0.20].toDoubleArray())
    val map = warp.phaseMap(size)
    val b = FloatArray(size) { i -> readCycle(correspondingB, map.inverse(i.toDouble() / size)) }
    return elasticWaveform(a, b, warp, shapeMix, phaseMix = 0.65, phaseStretch = phaseStretch)
}
:::endfold

val score = FloatArray((10.2 * rate).roundToInt())
val inside = extrapolationRow(0.65, 1.0)
val outside = extrapolationRow(2.5, 2.2)
fun normalized(table: FloatArray): FloatArray {
    val limited = limitHarmonics(table, 16)
    val scale = 0.19 / sqrt(limited.sumOf { it.toDouble() * it } / limited.size)
    return FloatArray(limited.size) { (limited[it] * scale).toFloat() }
}
val low = normalized(inside)
val high = normalized(outside)
// The central controls change which partial carries the riff. Both oscillators use the same pitch.
play(score, pat("<[45 48 52 ~] [55 52 48 45] [48 ~ 52 57] [55 52 48 ~]>"), cps = 0.57, gain = 0.9f, attack = 0.015) { hz, length, i ->
    val pitch = Param(hz.toFloat())
    val share: Signal = when (i % 4) {
        0 -> Const(0f)
        1 -> Line(0f, 1f, (length * 0.40).toFloat())
        2 -> Const(1f)
        else -> Line(1f, 0f, (length * 0.72).toFloat())
    }
    WavetableOsc(low, pitch) * (Const(1f) - share) + WavetableOsc(high, pitch) * share
}
play(score, pat("<[33 ~ ~ 33] [36 ~ 31 ~] [29 ~ ~ 29] [31 ~ 33 ~]>"), cps = 0.57, gain = 0.52f, attack = 0.015, tail = 0.12) { hz, _, _ ->
    WavetableOsc(low, Param(hz.toFloat()))
}
val result = finish(score, echo = 0.27f, delay = 0.219f)

displayAudioSamples(result, rate)
```



### MARF lanterns

Two MARF readers move independently over a clarinet–trumpet grid. One changes the waveform values
and the other changes their positions within a cycle. Around 0:23 the opening melody comes back at
the same pitches. It now reads a grid that can subtract either source and compress the phase map
much harder. Listen for the clarinet’s hollow tone turning into a brighter, pinched voice before
the original grid comes back around 0:34.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/music-marf-lanterns.wav" audio-spec="music-marf-lanterns" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-music-marf-lanterns"}
Unit // The audio-renderer attribute builds this listening asset.
```

Both readers use `STAGES`, so one element of each angle-bracket pattern supplies one stage. The
same voltages read the ordinary grid or the larger one. Extend `shapeRange` beyond 0 and 1 to
let a negative weight cancel partials with different levels in the two recordings. `stretchRange`
changes the strength of the phase map while pitch and envelope continue to blend with
nonnegative weights. The plot shows the controls over the first twelve bars.
[The MARF guide](marf.md) covers the field clocks.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformMorphGrid
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import afield.audio.synth.Const
import afield.audio.synth.Delay
import afield.audio.synth.Line
import afield.audio.synth.MarfFieldClock
import afield.audio.synth.Param
import afield.audio.synth.SamplesSignal
import afield.audio.synth.Signal
import afield.audio.synth.SineOsc
import afield.audio.synth.StereoAudioSample
import afield.audio.synth.curves
import afield.audio.synth.marf
import afield.audio.synth.nums
import afield.audio.synth.pat
import afield.audio.synth.patMidiToHz
import afield.audio.synth.renderSignalsOffline
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

:::fold Load the recordings, bake the grid and render the score
val rate = 22_050
val controlRate = 240

fun loadSurface(name: String): WaveformSurface {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val gain = (0.4f / wav.samples.maxOf { abs(it) }).coerceAtMost(12f)
    val samples = FloatArray(wav.samples.size) { i -> wav.samples[i] * gain }
    val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
    return WaveformSurface.analyze(samples, rate, settings)
}

fun pair(x: Double) = [1 - x, x].toDoubleArray()

fun registration(first: String, second: String): WaveformRegistration {
    val sources = [first, second].map(::loadSurface)
    return WaveformRegistration.fit(sources, WaveformRegistrationSettings(timeRows = 74, timeRadius = 0.08))
}

fun bank(
    fit: WaveformRegistration,
    shapeRange: ClosedFloatingPointRange<Double> = 0.0..1.0,
    stretchRange: ClosedFloatingPointRange<Double> = 0.85..2.0,
    resolution: Int = 7,
): WaveformMorphGrid {
    val stretchLimit = (0 until fit.timeRows).minOf { fit.phaseWarp(it, 1).maxStretchMagnitude } * 0.999
    val lowStretch = min(stretchRange.start, stretchLimit)
    val highStretch = min(stretchRange.endInclusive, stretchLimit)
    return WaveformMorphGrid.bake(fit, resolution = resolution, relativePitch = true, durationSeconds = 3.1) { shape, phase ->
        val share = shapeRange.start + (shapeRange.endInclusive - shapeRange.start) * shape
        val stretch = lowStretch + (highStretch - lowStretch) * phase
        WaveformMix(
            shape = pair(share),
            deformation = pair(phase),
            pitch = pair(0.32),
            envelope = pair(0.4),
            time = pair(0.45),
            attack = pair(shape),
            residual = pair(shape),
            phaseStretch = stretch,
        )
    }
}

data class Note(val start: Double, val end: Double, val key: Double) {
    val hz get() = patMidiToHz(key)
}

fun notes(source: String, cps: Double, bars: Int, offset: Double = 0.0): List<Note> =
    pat(source.trimIndent()).scheduled(cps = cps, clock = null)
        .takeWhile { it.start + offset < bars / cps }
        .mapNotNull { event ->
            event.value.toDoubleOrNull()?.let { Note(event.start + offset, min(event.end + offset, bars / cps), it) }
        }.toList()

fun contour(seconds: Double, value: (Double) -> Double): StereoAudioSample {
    val samples = FloatArray((seconds * controlRate).roundToInt() + 2) { i -> value(i.toDouble() / controlRate).toFloat() }
    return StereoAudioSample(samples, sampleRate = controlRate.toFloat())
}

// A note reads its own window of an arrangement-wide control lane.
fun lane(source: StereoAudioSample, start: Double, length: Double, low: Double = 0.0, high: Double = 1.0): Signal {
    val samples = FloatArray((length * rate).roundToInt() + 1) { i ->
        val t = start + i.toDouble() / rate
        (low + (high - low) * source.readLeft(t * controlRate)).toFloat()
    }
    return SamplesSignal(samples)
}

fun add(
    score: FloatArray, note: Note, voice: Signal, level: Float,
    attack: Double = 0.025, release: Double = 0.12,
) {
    val length = (note.end - note.start + release).coerceAtMost(3.1)
    val buffer = renderSignalsOffline(length, voice, sampleRate = rate)[0]
    val start = (note.start * rate).roundToInt()
    val count = min(score.size - start, buffer.size)
    for (i in 0 until count) {
        val edge = min(i / (rate * attack), (count - 1 - i) / (rate * release)).coerceIn(0.0, 1.0)
        score[start + i] += (buffer[i] * level * edge * edge * (3 - 2 * edge)).toFloat()
    }
}

fun tone(hz: Double, secondHarmonic: Float = 0f): Signal =
    SineOsc(Param(hz.toFloat())) + SineOsc(Param((hz * 2).toFloat())) * secondHarmonic

fun finish(score: FloatArray, delay: Float, wet: Float): FloatArray {
    val voice = SamplesSignal(score) / Delay(delayTime = Param(delay), feedback = Param(0.32f), mix = Param(wet))
    val result = renderSignalsOffline(score.size.toDouble() / rate, voice, sampleRate = rate)[0]
    val gain = 0.70f / result.maxOf { abs(it) }.coerceAtLeast(1e-5f)
    return FloatArray(result.size) { i ->
        val fade = ((result.lastIndex - i).toFloat() / (rate * 0.24f)).coerceIn(0f, 1f)
        result[i] * gain * fade
    }
}
:::endfold

val cps = 0.70
val bars = 36
val seconds = bars / cps + 1.6
val score = FloatArray((seconds * rate).roundToInt())
val fit = registration("clarinet", "trumpet")
val morph = bank(fit)
val outside = bank(fit, shapeRange = -0.55..2.15, stretchRange = 0.9..5.5, resolution = 9)

val shape = marf(
    value = pat("<.08 .92 .34 .76 .17 .59 1 .12>").nums(),
    duration = pat("<1.5 .75 2.25 .5 1 1.75 .25 2>").nums(),
    curve = curves("<smooth exp:2 osc:0.5 linear exp:0.5 smooth linear osc:1>"),
    fields = MarfFieldClock.STAGES,
    initial = 0.10,
    name = "shape",
)
val deformation = marf(
    value = pat("<.22 .83 .06 .66 .32 1 .18>").nums(),
    duration = pat("<.75 1.25 .375 2.125 .5 1.875 .625>").nums(),
    curve = curves("<linear smooth linear exp:2 osc:0.5 smooth osc:1>"),
    fields = MarfFieldClock.STAGES,
    initial = 0.28,
    name = "phase",
)
val x = contour(seconds) { shape.atSeconds(it, cps).value }
val y = contour(seconds) { deformation.atSeconds(it, cps).value }

val lead = notes(
    """
    <
      [~ 69 72 74] 77 [76 72] [69 ~] [~ 67 69 72] 74 [72 67] ~
      [~ 69 72 74] [77 81] 79 [76 ~] [~ 74 72] 67 [69 72 69] ~
      [~ 69 72 74] 77 [76 72] [69 ~] [~ 67 69 72] 74 [72 67] ~
      [67 72] 76 [~ 77 76] 74 [~ 72 69] 67 [69 65] ~
      [~ 69 72 74] [77 72] 69 ~
    >
    """, cps, bars,
)
for ((index, note) in lead.withIndex()) {
    val length = note.end - note.start + 0.22
    val bar = (note.start * cps + 1e-6).toInt()
    val beyond = bar in 16..23
    val grid = if (beyond) outside else morph
    val shapeLane = lane(x, note.start, length)
    val phaseLane = if (beyond) lane(y, note.start, length, 0.45, 1.0) else lane(y, note.start, length)
    val synth = grid.voice(shapeLane, phaseLane, note.hz, 0.08f, 0.12f)
    val accent = if (index % 5 == 0) 1.2f else 1f
    add(score, note, synth, accent * if (beyond) 0.42f else 0.58f, attack = 0.065, release = 0.22)
}

// The bass plays through the MARF reader's changes. The horn-like chords enter in the middle.
val bass = notes(
    "<[38 ~] 38 [41 45] ~ [36 ~] 36 [43 41] ~ [38 ~] 38 [41 45] ~ [36 ~] 36 [43 41] ~ " +
        "[34 ~] 34 [41 45] ~ [36 ~] 36 [43 41] ~ [40 ~] 40 [43 47] ~ [38 ~] 38 [45 41] ~ 38 41 38 ~>",
    cps, bars,
)
for (note in bass) add(score, note, tone(note.hz, 0.18f), 0.13f, attack = 0.035, release = 0.18)
val harmony = notes(
    "<~ ~ ~ ~ ~ ~ ~ ~ ~ ~ [53,60,64] ~ [52,57,62] ~ [55,60,65] ~ " +
        "[53,60,64] ~ [53,60,65] ~ [52,55,62] ~ [55,59,64] ~ [55,59,64] ~ [57,60,64] ~ [53,57,62] ~ [55,60,64] ~ ~ [53,57,62] ~ ~>",
    cps, bars,
)
for (note in harmony) {
    val length = note.end - note.start + 0.36
    val synth = morph.voice(lane(x, note.start, length, 0.16, 0.62), Const(0.26f), note.hz, 0f, 0.03f)
    add(score, note, synth, 0.20f, attack = 0.18, release = 0.36)
}
val result = finish(score, delay = (0.25 / cps).toFloat(), wet = 0.24f)

val plotTime = (0..12 * 48).map { it / (48 * cps) }
showSignals(
    "Shape" to plotTime.map { x.readLeft(it * controlRate) },
    "Phase" to plotTime.map { y.readLeft(it * controlRate) },
    x = plotTime, xTitle = "Time (s)", yTitle = "Blend weight",
)

displayAudioSamples(result, rate, label = "MARF lanterns")
```


### Crosscurrent

The same eight-bar melody and accent rhythm return at 0:19. For that pass the waveform weights are
fixed and the short pulses move phase alone. At 0:29 the accents cross to a grid with signed shape
weights, and the slower counter rhythm takes the shape axis. The little wood ticks drop out in
that section. Listen for the notes to flutter and change colour from the inside.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/music-crosscurrent.wav" audio-spec="music-crosscurrent" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-music-crosscurrent"}
Unit // The audio-renderer attribute builds this listening asset.
```

Each rhythm hit makes a 16 ms attack followed by a short decay. In bars 17–24 the main accent
drives phase stretch as well as the phase weight. In bars 25–32 the two rhythms trade jobs. Edit
the ranges or the switch points in `when (bar)` to change the transitions without moving any note
onsets.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformMorphGrid
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import afield.audio.synth.Const
import afield.audio.synth.Delay
import afield.audio.synth.Line
import afield.audio.synth.Param
import afield.audio.synth.SamplesSignal
import afield.audio.synth.Signal
import afield.audio.synth.SineOsc
import afield.audio.synth.StereoAudioSample
import afield.audio.synth.pat
import afield.audio.synth.patMidiToHz
import afield.audio.synth.renderSignalsOffline
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

:::fold Load the recordings, bake the grid and render the score
val rate = 22_050
val controlRate = 240

fun loadSurface(name: String): WaveformSurface {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val gain = (0.4f / wav.samples.maxOf { abs(it) }).coerceAtMost(12f)
    val samples = FloatArray(wav.samples.size) { i -> wav.samples[i] * gain }
    val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
    return WaveformSurface.analyze(samples, rate, settings)
}

fun pair(x: Double) = [1 - x, x].toDoubleArray()

fun registration(first: String, second: String): WaveformRegistration {
    val sources = [first, second].map(::loadSurface)
    return WaveformRegistration.fit(sources, WaveformRegistrationSettings(timeRows = 74, timeRadius = 0.08))
}

fun bank(
    fit: WaveformRegistration,
    shapeRange: ClosedFloatingPointRange<Double> = 0.0..1.0,
    stretchRange: ClosedFloatingPointRange<Double> = 0.85..2.0,
    resolution: Int = 7,
): WaveformMorphGrid {
    val stretchLimit = (0 until fit.timeRows).minOf { fit.phaseWarp(it, 1).maxStretchMagnitude } * 0.999
    val lowStretch = min(stretchRange.start, stretchLimit)
    val highStretch = min(stretchRange.endInclusive, stretchLimit)
    return WaveformMorphGrid.bake(fit, resolution = resolution, relativePitch = true, durationSeconds = 3.1) { shape, phase ->
        val share = shapeRange.start + (shapeRange.endInclusive - shapeRange.start) * shape
        val stretch = lowStretch + (highStretch - lowStretch) * phase
        WaveformMix(
            shape = pair(share),
            deformation = pair(phase),
            pitch = pair(0.32),
            envelope = pair(0.4),
            time = pair(0.45),
            attack = pair(shape),
            residual = pair(shape),
            phaseStretch = stretch,
        )
    }
}

data class Note(val start: Double, val end: Double, val key: Double) {
    val hz get() = patMidiToHz(key)
}

fun notes(source: String, cps: Double, bars: Int, offset: Double = 0.0): List<Note> =
    pat(source.trimIndent()).scheduled(cps = cps, clock = null)
        .takeWhile { it.start + offset < bars / cps }
        .mapNotNull { event ->
            event.value.toDoubleOrNull()?.let { Note(event.start + offset, min(event.end + offset, bars / cps), it) }
        }.toList()

// A note reads its own window of an arrangement-wide control lane.
fun lane(source: StereoAudioSample, start: Double, length: Double, low: Double = 0.0, high: Double = 1.0): Signal {
    val samples = FloatArray((length * rate).roundToInt() + 1) { i ->
        val t = start + i.toDouble() / rate
        (low + (high - low) * source.readLeft(t * controlRate)).toFloat()
    }
    return SamplesSignal(samples)
}

fun add(
    score: FloatArray, note: Note, voice: Signal, level: Float,
    attack: Double = 0.025, release: Double = 0.12,
) {
    val length = (note.end - note.start + release).coerceAtMost(3.1)
    val buffer = renderSignalsOffline(length, voice, sampleRate = rate)[0]
    val start = (note.start * rate).roundToInt()
    val count = min(score.size - start, buffer.size)
    for (i in 0 until count) {
        val edge = min(i / (rate * attack), (count - 1 - i) / (rate * release)).coerceIn(0.0, 1.0)
        score[start + i] += (buffer[i] * level * edge * edge * (3 - 2 * edge)).toFloat()
    }
}

fun tone(hz: Double, secondHarmonic: Float = 0f): Signal =
    SineOsc(Param(hz.toFloat())) + SineOsc(Param((hz * 2).toFloat())) * secondHarmonic

fun finish(score: FloatArray, delay: Float, wet: Float): FloatArray {
    val voice = SamplesSignal(score) / Delay(delayTime = Param(delay), feedback = Param(0.32f), mix = Param(wet))
    val result = renderSignalsOffline(score.size.toDouble() / rate, voice, sampleRate = rate)[0]
    val gain = 0.70f / result.maxOf { abs(it) }.coerceAtLeast(1e-5f)
    return FloatArray(result.size) { i ->
        val fade = ((result.lastIndex - i).toFloat() / (rate * 0.24f)).coerceIn(0f, 1f)
        result[i] * gain * fade
    }
}
:::endfold

val cps = 0.84
val bars = 40
val seconds = bars / cps + 1.5
val score = FloatArray((seconds * rate).roundToInt())
val fit = registration("cello", "trumpet")
val morph = bank(fit)
val phaseOnly = bank(fit, shapeRange = 0.34..0.34, stretchRange = 0.75..6.2)
val beyond = bank(fit, shapeRange = -0.38..1.92, stretchRange = 0.85..4.5, resolution = 9)
val accents = notes("<[1 ~ .5 ~ ~ .8 ~ .35] [1 ~ .4 ~ .8 ~ ~ .55]>", cps, bars)
val counter = notes("<[~ .6 ~ 1 ~ .45] [~ .55 ~ .85 .4 ~]>", cps, bars, offset = 0.035)

// Turn each rhythmic event into a 16 ms ramp followed by a decaying accent.
fun rhythm(hits: List<Note>, decay: Double): StereoAudioSample {
    val samples = FloatArray((seconds * controlRate).roundToInt() + 2)
    val attack = 0.016
    for (hit in hits) {
        val first = (hit.start * controlRate).roundToInt()
        val frames = (decay * 4.8 * controlRate).roundToInt()
        for (i in 0 until min(frames, samples.size - first)) {
            val t = i.toDouble() / controlRate
            val pulse = if (t < attack) t / attack else exp(-(t - attack) / decay)
            samples[first + i] = (samples[first + i] + pulse * hit.key).toFloat().coerceAtMost(1f)
        }
    }
    return StereoAudioSample(samples, sampleRate = controlRate.toFloat())
}
val shape = rhythm(accents, decay = 0.057)
val deformation = rhythm(counter, decay = 0.118)

val melody = notes(
    """
    <
      62 [65 69] 72 [69 67] 65 [~ 62 65] 69 [64 ~]
      62 [65 69] 74 [72 69] 67 [~ 65] 62 ~
      62 [65 69] 72 [69 67] 65 [~ 62 65] 69 [64 ~]
      [~ 76] 79 [77 74] 72 [~ 69] 65 [67 64] ~
      62 [65 69] 72 [74 69] 65 [67 64] 62 ~
    >
    """, cps, bars,
)
for (note in melody) {
    val length = note.end - note.start + 0.19
    val bar = (note.start * cps + 1e-6).toInt()
    val accent = lane(shape, note.start, length, 0.11, 0.97)
    val counterAccent = lane(deformation, note.start, length, 0.11, 0.91)
    // The same rhythm changes jobs halfway through the piece.
    val voice = when (bar) {
        in 16..23 -> phaseOnly.voice(Const(0f), accent, note.hz, 0.03f, 0.07f)
        in 24..31 -> beyond.voice(counterAccent, accent, note.hz, 0.03f, 0.07f) * 0.78f
        else -> morph.voice(accent, counterAccent, note.hz, 0.03f, 0.07f)
    }
    add(score, note, voice, 0.79f, release = 0.19)
}

val bass = notes("<[38 ~ 38 ~] [~ 38 45 ~] [36 ~ 36 ~] [~ 36 43 ~] " +
    "[34 ~ 34 ~] [~ 34 41 ~] [36 ~ 36 ~] [~ 36 43 ~]>", cps, bars)
for (note in bass) add(score, note, tone(note.hz, 0.22f), 0.14f, attack = 0.014, release = 0.09)
for ((i, hit) in accents.withIndex()) {
    // Let the listener hear the rhythm as light wood ticks before it disappears into the melody.
    val at = hit.start * cps
    if (at in 8.0..15.99 || at in 24.0..31.99) continue
    val hz = if (i % 3 == 0) 468.0 else 742.0
    add(score, hit.copy(end = hit.start + 0.015), tone(hz, 0.22f), (hit.key * 0.049).toFloat(), 0.003, 0.039)
}
val result = finish(score, delay = (0.375 / cps).toFloat(), wet = 0.19f)

displayAudioSamples(result, rate, label = "Crosscurrent")
```


### Fault line

A six-note arpeggio and a five-note arpeggio run on the same bar clock, with the second voice
slightly behind. When their starts land within 65 ms, the difference between their frequencies
supplies a bass note, folded down and snapped to the white-note collection around D. At about 0:15
some of these notes start to ring. Around 0:41 the ringing bass returns under the full arpeggios.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/music-faultline.wav" audio-spec="music-faultline" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-music-faultline"}
Unit // The audio-renderer attribute builds this listening asset.
```

The ringing notes use the two cycles from study 09. At shape weight 2.5 the fundamental cancels.
Hold the weight there while stretching phase, then go past cancellation and bring the fundamental
back. The oscillator advances at the same pitch through the whole move. The resulting octave and
change in colour come from the waveform. Change `offset` to move the collisions or `shapes` and
`stretches` to change the bell.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.PhaseWarp
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformMorphGrid
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.analysis.waveform.elasticWaveform
import afield.audio.engine.WavFloatArrayLoader
import afield.audio.synth.Const
import afield.audio.synth.Delay
import afield.audio.synth.FFT
import afield.audio.synth.Line
import afield.audio.synth.Param
import afield.audio.synth.SamplesSignal
import afield.audio.synth.Signal
import afield.audio.synth.SineOsc
import afield.audio.synth.SynthContext
import afield.audio.synth.pat
import afield.audio.synth.patHzToMidi
import afield.audio.synth.patMidiToHz
import afield.audio.synth.renderSignalsOffline
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

:::fold Load the recordings, bake the grid and render the score
val rate = 22_050

fun loadSurface(name: String): WaveformSurface {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val gain = (0.4f / wav.samples.maxOf { abs(it) }).coerceAtMost(12f)
    val samples = FloatArray(wav.samples.size) { i -> wav.samples[i] * gain }
    val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
    return WaveformSurface.analyze(samples, rate, settings)
}

fun pair(x: Double) = [1 - x, x].toDoubleArray()

fun registration(first: String, second: String): WaveformRegistration {
    val sources = [first, second].map(::loadSurface)
    return WaveformRegistration.fit(sources, WaveformRegistrationSettings(timeRows = 74, timeRadius = 0.08))
}

fun bank(
    fit: WaveformRegistration,
    shapeRange: ClosedFloatingPointRange<Double> = 0.0..1.0,
    stretchRange: ClosedFloatingPointRange<Double> = 0.85..2.0,
    resolution: Int = 7,
): WaveformMorphGrid {
    val stretchLimit = (0 until fit.timeRows).minOf { fit.phaseWarp(it, 1).maxStretchMagnitude } * 0.999
    val lowStretch = min(stretchRange.start, stretchLimit)
    val highStretch = min(stretchRange.endInclusive, stretchLimit)
    return WaveformMorphGrid.bake(fit, resolution = resolution, relativePitch = true, durationSeconds = 3.1) { shape, phase ->
        val share = shapeRange.start + (shapeRange.endInclusive - shapeRange.start) * shape
        val stretch = lowStretch + (highStretch - lowStretch) * phase
        WaveformMix(
            shape = pair(share),
            deformation = pair(phase),
            pitch = pair(0.32),
            envelope = pair(0.4),
            time = pair(0.45),
            attack = pair(shape),
            residual = pair(shape),
            phaseStretch = stretch,
        )
    }
}

data class Note(val start: Double, val end: Double, val key: Double) {
    val hz get() = patMidiToHz(key)
}

fun notes(source: String, cps: Double, bars: Int, offset: Double = 0.0): List<Note> =
    pat(source.trimIndent()).scheduled(cps = cps, clock = null)
        .takeWhile { it.start + offset < bars / cps }
        .mapNotNull { event ->
            event.value.toDoubleOrNull()?.let { Note(event.start + offset, min(event.end + offset, bars / cps), it) }
        }.toList()

fun add(
    score: FloatArray, note: Note, voice: Signal, level: Float,
    attack: Double = 0.025, release: Double = 0.12,
) {
    val length = (note.end - note.start + release).coerceAtMost(3.1)
    val buffer = renderSignalsOffline(length, voice, sampleRate = rate)[0]
    val start = (note.start * rate).roundToInt()
    val count = min(score.size - start, buffer.size)
    for (i in 0 until count) {
        val edge = min(i / (rate * attack), (count - 1 - i) / (rate * release)).coerceIn(0.0, 1.0)
        score[start + i] += (buffer[i] * level * edge * edge * (3 - 2 * edge)).toFloat()
    }
}

fun tone(hz: Double, secondHarmonic: Float = 0f): Signal =
    SineOsc(Param(hz.toFloat())) + SineOsc(Param((hz * 2).toFloat())) * secondHarmonic

fun finish(score: FloatArray, delay: Float, wet: Float): FloatArray {
    val voice = SamplesSignal(score) / Delay(delayTime = Param(delay), feedback = Param(0.32f), mix = Param(wet))
    val result = renderSignalsOffline(score.size.toDouble() / rate, voice, sampleRate = rate)[0]
    val gain = 0.70f / result.maxOf { abs(it) }.coerceAtLeast(1e-5f)
    return FloatArray(result.size) { i ->
        val fade = ((result.lastIndex - i).toFloat() / (rate * 0.24f)).coerceIn(0f, 1f)
        result[i] * gain * fade
    }
}


fun limitHarmonics(cycle: FloatArray, harmonics: Int, fft: FFT): FloatArray {
    val n = cycle.size
    val spectrum = FloatArray(2 * n)
    fft.realToComplex(cycle, spectrum)
    fft.forward(spectrum)
    for (bin in harmonics + 1 until n - harmonics) {
        spectrum[2 * bin] = 0f
        spectrum[2 * bin + 1] = 0f
    }
    fft.inverse(spectrum)
    return FloatArray(n) { spectrum[2 * it] }
}

fun extrapolationRow(shapeMix: Double, phaseStretch: Double): FloatArray {
    val size = 256
    val a = FloatArray(size) { i ->
        val p = 2 * PI * i / size
        (sin(p) + 0.14 * sin(2 * p) + 0.06 * sin(4 * p)).toFloat()
    }
    val correspondingB = FloatArray(size) { i ->
        val p = 2 * PI * i / size
        (0.6 * sin(p) + 0.38 * sin(2 * p) - 0.08 * sin(4 * p)).toFloat()
    }
    val warp = PhaseWarp(rotation = 0.035, coefficients = [0.0, 0.0, 0.45, -0.20].toDoubleArray())
    val map = warp.phaseMap(size)
    val b = FloatArray(size) { i -> periodicSample(correspondingB, map.inverse(i.toDouble() / size)).toFloat() }
    return elasticWaveform(a, b, warp, shapeMix, phaseMix = 0.65, phaseStretch = phaseStretch)
}

fun periodicSample(table: FloatArray, phase: Double): Double {
    val x = (phase - floor(phase)) * table.size
    val index = x.toInt() % table.size
    val first = table[index].toDouble()
    val next = table[(index + 1) % table.size].toDouble()
    return first + (next - first) * (x - floor(x))
}

fun collisionBell(tables: List<FloatArray>, hz: Double, sweepSeconds: Double): Signal =
    object : Signal() {
        private var phase = 0.0
        private var elapsed = 0.0

        override fun generate(output: FloatArray, numFrames: Int, ctx: SynthContext) {
            val phaseStep = hz / ctx.sampleRate
            val rowStep = 1.0 / (sweepSeconds * ctx.sampleRate)
            for (i in 0 until numFrames) {
                val position = elapsed.coerceAtMost(1.0) * tables.lastIndex
                val row = position.toInt().coerceAtMost(tables.lastIndex - 1)
                val first = periodicSample(tables[row], phase)
                val next = periodicSample(tables[row + 1], phase)
                output[i] = (first + (next - first) * (position - row)).toFloat()
                phase += phaseStep
                phase -= floor(phase)
                elapsed += rowStep
            }
        }
    }
:::endfold

fun collisionTables(): List<FloatArray> {
    // The shoulder holds shape at cancellation while phase stretch keeps moving.
    val times = [0.0, 0.22, 0.59, 0.79, 1.0]
    val shapes = [0.65, 2.5, 2.5, 3.6, 0.65]
    val stretches = [1.0, 1.4, 5.7, 3.2, 1.0]
    val fft = FFT(256)
    return List(97) { index ->
        val time = index / 96.0
        val segment = (times.indexOfLast { it <= time }).coerceAtMost(times.lastIndex - 1)
        val fraction = (time - times[segment]) / (times[segment + 1] - times[segment])
        val t = fraction * fraction * (3.0 - 2.0 * fraction)
        val shape = shapes[segment] + (shapes[segment + 1] - shapes[segment]) * t
        val stretch = stretches[segment] + (stretches[segment + 1] - stretches[segment]) * t
        val cycle = extrapolationRow(shape, stretch)
        val row = limitHarmonics(cycle, 32, fft)
        val gain = (0.22 / sqrt(row.sumOf { it.toDouble() * it } / row.size)).toFloat()
        FloatArray(row.size) { i -> row[i] * gain }
    }
}

val cps = 0.78
val bars = 40
val seconds = bars / cps + 1.5
val score = FloatArray((seconds * rate).roundToInt())
val morph = bank(registration("trumpet", "clarinet"))
val ring = collisionTables()
val a = notes("<[62 65 69 72 69 65] [60 64 67 71 67 64] [58 62 65 69 65 62] [60 64 67 72 67 64]>", cps, bars)
val b = notes("<[74 81 77 72 76] [76 79 74 71 72] [77 81 72 69 74] [79 83 76 72 74]>", cps, bars, offset = 0.054)
    .filterIndexed { index, note -> note.start * cps !in 20.0..27.99 || index % 2 == 0 }

for ((index, note) in a.withIndex()) {
    val level = if (index % 6 == 0) 0.10f else 0.065f
    add(score, note.copy(end = note.start + 0.085), tone(note.hz, 0.21f), level, 0.012, 0.14)
}
for (note in b) {
    val osc = tone(note.hz, 0.08f) + tone(note.hz * 3.0) * 0.09f
    add(score, note.copy(end = note.start + 0.080), osc, 0.058f, 0.025, 0.18)
}

data class Strike(val note: Note, val side: Int)
val strikes = (a.map { Strike(it, 0) } + b.map { Strike(it, 1) }).sortedBy { it.note.start }
val sounding = arrayOfNulls<Note>(2)
val scale = (28..47).filter { it % 12 in [0, 2, 4, 5, 7, 9, 11] }

fun subKey(midi: Double): Double {
    var key = midi
    while (key > 45) key -= 12
    while (key < 32) key += 12
    return scale.minBy { abs(it - key) }.toDouble()
}

var index = 0
var lastBass = -1.0
while (index < strikes.size) {
    val start = strikes[index].note.start
    val struck = BooleanArray(2)
    var latest = strikes[index]
    // Fuse note starts within 65 ms. On the rest of the grid the newer arpeggio answers.
    while (index < strikes.size && strikes[index].note.start <= start + 0.065) {
        latest = strikes[index++]
        sounding[latest.side] = latest.note
        struck[latest.side] = true
    }
    val left = sounding[0] ?: continue
    val right = sounding[1] ?: continue
    val collision = struck[0] && struck[1]
    val bar = start * cps + 1e-6
    if (!collision && (bar < 4 || bar in 20.0..27.99 || bar > 36 || start - lastBass < 0.20)) continue
    if (!collision && min(left.end, right.end) + 0.095 < start) continue
    val difference = abs(left.hz - right.hz)
    val key = if (collision && difference >= 18.0) subKey(patHzToMidi(difference)) else subKey(latest.note.key)
    val firstBeat = bar - floor(bar) < 0.14
    val bell = collision && firstBeat && (bar in 12.0..<24.0 || bar in 32.0..<40.0)
    val hold = when {
        bell -> 0.76
        collision -> 0.27
        else -> 0.105
    }
    val note = Note(start, start + hold, key)
    val voice = if (bell) {
        // Stay on the collision pitch. The second harmonic reveals the octave inside it.
        collisionBell(ring, note.hz, hold)
    } else {
        val from = if (collision) 0.93f else if (latest.side == 0) 0.16f else 0.56f
        val shape = Line(from, if (collision) 0.18f else from * 0.5f, if (collision) 0.21f else 0.09f)
        val phase = Line(if (collision) 0.95f else 0.38f, 0.14f, 0.16f)
        morph.voice(shape, phase, note.hz, 0.04f, 0.07f) * 0.62f + tone(note.hz, 0.12f) * 0.24f
    }
    add(score, note, voice, if (collision) 0.89f else 0.52f, attack = 0.017, release = 0.115)
    lastBass = start
}
val result = finish(score, delay = (0.1875 / cps).toFloat(), wet = 0.14f)

displayAudioSamples(result, rate, label = "Fault line")
```


## Compose a phase map

Take one clarinet cycle and play the same melody three times. In the first take the cycle stays
fixed. In the second take the first, second, and fourth Fourier modes of the phase map run on
different clocks. The second takes over during the middle repeat and the fourth adds shorter
changes inside each cycle. The back half of the last repeat returns to the original cycle.
The two versions share the pitches, note envelopes, bass and gain. The warped rows are matched to
the original cycle's RMS before bandlimiting.

**Fixed clarinet cycle**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/phase-field-fixed.wav" audio-spec="phase-field-fixed" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-phase-field-fixed"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Composed phase map**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/phase-field-composed.wav" audio-spec="phase-field-composed" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-phase-field-composed"}
Unit // The audio-renderer attribute builds this listening asset.
```

Change the periods of `opening`, `counter` and `shimmer` in the box. Each cosine and sine pair
moves a different pattern of compression around the cycle. The first pair moves one region
per turn. The fourth moves four. `PhaseWarpSweep.bake` samples the map on the score's clock,
then the note voices read different windows of that shared trajectory. Set `composed` to
`false` to hear the fixed-cycle take.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.PhaseWarp
import afield.audio.analysis.waveform.PhaseWarpSweep
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

:::fold Load one cycle and schedule the notes
val rate = 22_050

fun loadCycleSource(name: String): WaveformSurface {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val peak = wav.samples.maxOf { abs(it) }
    val gain = (0.4f / peak).coerceAtMost(12f)
    val samples = FloatArray(wav.samples.size) { i -> wav.samples[i] * gain }
    val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
    return WaveformSurface.analyze(samples, rate, settings)
}

data class Note(val start: Double, val end: Double, val key: Double) {
    val hz get() = patMidiToHz(key)
}

fun notes(source: String, cps: Double, bars: Int, offset: Double = 0.0): List<Note> =
    pat(source.trimIndent()).scheduled(cps = cps, clock = null)
        .takeWhile { it.start + offset < bars / cps }
        .mapNotNull { event ->
            event.value.toDoubleOrNull()?.let { Note(event.start + offset, min(event.end + offset, bars / cps), it) }
        }.toList()

fun add(
    score: FloatArray, note: Note, voice: Signal, level: Float,
    attack: Double = 0.025, release: Double = 0.12,
) {
    val length = (note.end - note.start + release).coerceAtMost(3.1)
    val buffer = renderSignalsOffline(length, voice, sampleRate = rate)[0]
    val start = (note.start * rate).roundToInt()
    val count = min(score.size - start, buffer.size)
    for (i in 0 until count) {
        val edge = min(i / (rate * attack), (count - 1 - i) / (rate * release)).coerceIn(0.0, 1.0)
        score[start + i] += (buffer[i] * level * edge * edge * (3 - 2 * edge)).toFloat()
    }
}

fun tone(hz: Double, secondHarmonic: Float = 0f): Signal =
    SineOsc(Param(hz.toFloat())) + SineOsc(Param((hz * 2).toFloat())) * secondHarmonic
:::endfold

val composed = true
val cps = 0.72
val bars = 24
val duration = bars / cps + 1.1
val score = FloatArray((duration * rate).roundToInt())
val cycle = loadCycleSource("clarinet").slice(0.83).shape

fun ease(x: Double): Double {
    val t = x.coerceIn(0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)
}

val sweep = PhaseWarpSweep.bake(cycle, duration, rowsPerSecond = 36.0) { second ->
    val bar = second * cps
    val arc = if (composed) ease((bar - 4) / 4) * ease((24 - bar) / 4) else 0.0
    val opening = 2 * PI * bar / 7.0
    val counter = 2 * PI * bar / 4.5
    val shimmer = 2 * PI * bar / 2.75
    val turning = ease((bar - 11) / 3)
    PhaseWarp(
        coefficients = [
            arc * 0.95 * cos(opening),
            arc * 0.88 * sin(opening),
            arc * (0.22 + 0.95 * turning) * cos(counter),
            arc * (0.22 + 0.95 * turning) * sin(counter),
            0.0,
            0.0,
            arc * turning * 0.63 * cos(shimmer),
            arc * turning * 0.63 * sin(shimmer),
        ].toDoubleArray(),
    )
}

val melody = "<62 65 [69 ~] [67 64] 62 [65 67] 72 [69 ~]>"
for (note in notes(melody, cps, bars)) {
    add(score, note, sweep.voice(note.hz, startSeconds = note.start), 0.16f, attack = 0.09, release = 0.22)
}
val bass = "<[38 ~] [38 45] [41 ~] ~ [36 ~] [36 43] [38 ~] ~>"
for (note in notes(bass, cps, bars)) {
    add(score, note, tone(note.hz, 0.16f), 0.10f, attack = 0.05, release = 0.16)
}
displayAudioSamples(score, rate, label = "Composing a phase map")
```

## Register two performed phrases

Two singers from VocalSet sing the same verse of “Row, Row, Row Your Boat.” The second
take uses vibrato and gets through its last line faster. Start with the two takes, then
listen to the middle of each blend where the high “merrily” begins and the notes descend.
The automatic blend fits one DTW path over the phrase. The landmarked blends pin nine
shared events and fit a separate path between each pair. See [recording credits](assets/waveform_morph/SOURCES.md).

**Straight take**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/row-straight.wav" audio-spec="row-straight" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-row-straight"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Vibrato take**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/row-vibrato.wav" audio-spec="row-vibrato" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-row-vibrato"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Elastic, automatic timing**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/row-auto.wav" audio-spec="row-auto" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-row-auto"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Direct, landmarked timing**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/row-landmarked-direct.wav" audio-spec="row-landmarked-direct" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-row-landmarked-direct"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Elastic, landmarked timing**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/row-landmarked-elastic.wav" audio-spec="row-landmarked-elastic" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-row-landmarked-elastic"}
Unit // The audio-renderer attribute builds this listening asset.
```

A `WaveformLandmark` lists one time in seconds per source. Enter the rows in performance
order and leave the recording endpoints implicit. You can start with a few clear syllable
or note onsets, then add a row where the blend misses a consonant. Set `timeRadius` to zero
for linear timing between the marks.

Compare the final two takes to hear what elastic phase fitting contributes. They use the
same pitch contour, amplitude envelope, timing, remainder and target RMS. Toggle `elastic`
to run that comparison in a box.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformLandmark
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.analysis.waveform.WaveformSurface
import kotlin.math.sqrt
import afield.audio.engine.WavFloatArrayLoader
import kotlin.math.abs

:::fold Load and level-match the recordings
val rate = 22_050

fun recording(name: String): FloatArray {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val gain = (0.4f / wav.samples.maxOf { abs(it) }).coerceAtMost(12f)
    return FloatArray(wav.samples.size) { i -> wav.samples[i] * gain }
}

fun level(samples: FloatArray): FloatArray {
    val rms = sqrt(samples.sumOf { it.toDouble() * it } / samples.size)
    val gain = 0.10 / rms.coerceAtLeast(1e-6)
    return FloatArray(samples.size) { (samples[it] * gain).toFloat() }
}
:::endfold

val landmarked = true
val elastic = true
val settings = WaveformAnalysis(minHz = 195.0, maxHz = 620.0, attackSeconds = 0.16)
val voices = ["row-straight", "row-vibrato"].map { name ->
    WaveformSurface.analyze(recording(name), rate, settings)
}
val landmarks = [
    WaveformLandmark([0.47, 0.58]),  // Opening voiced onset
    WaveformLandmark([2.74, 2.62]),  // First step up from the repeated notes
    WaveformLandmark([5.36, 5.16]),  // "Stream"
    WaveformLandmark([6.96, 6.85]),  // First "merrily"
    WaveformLandmark([7.96, 7.66]),
    WaveformLandmark([8.74, 8.27]),
    WaveformLandmark([9.57, 9.10]),
    WaveformLandmark([12.19, 11.38]), // Last held note
    WaveformLandmark([13.39, 12.41]), // Release
]
val alignment = WaveformRegistration.fit(
    voices, WaveformRegistrationSettings(timeRows = 184, timeRadius = 0.18, elastic = elastic),
    landmarks = if (landmarked) landmarks else [],
)
val selection = WaveformMix(
    shape = [0.50, 0.50].toDoubleArray(),
    pitch = [0.65, 0.35].toDoubleArray(),
    residual = [0.90, 0.10].toDoubleArray(),
    attack = [0.90, 0.10].toDoubleArray(),
)
val rendering = BakedWaveformMorph.bake(alignment, selection)
displayAudioSamples(level(rendering.render(rate, attackGain = 0.60f, residualGain = 0.36f)), rate)
```

## Play the breaths and attacks

**Orchard** repeats its cello–clarinet melody three times. The first pass uses only the
periodic layer and the bass. At about 0:10, short breaths from the vibrato take enter
on their own rhythm. At about 0:21, small attacks from the same recording enter on
a second rhythm.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/music-remainder-orchard.wav" audio-spec="music-remainder-orchard" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-music-remainder-orchard"}
Unit // The audio-renderer attribute builds this listening asset.
```

`splitRemainder` cuts windows at the supplied times, anywhere in the recording. It
returns their transients and the bed left between them. The score plays the transients
as short samples. For the bed it lets Field's [LPC vocoder](reference/audio.md#lpc-kt-lpcvocoder)
read the changing spectrum from short excerpts and impose it on seeded white noise.
Each rhythm step picks the level of the new sound. Edit `breathCues` to choose a different
part of the voice recording or change `tapRhythm` to move its attacks independently.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformMorphGrid
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

:::fold Load the recordings and prepare the oscillator bank and score
val rate = 22_050

fun recording(name: String): FloatArray {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val gain = (0.4f / wav.samples.maxOf { abs(it) }).coerceAtMost(12f)
    return FloatArray(wav.samples.size) { i -> wav.samples[i] * gain }
}

fun loadSurface(name: String): WaveformSurface {
    val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
    return WaveformSurface.analyze(recording(name), rate, settings)
}

fun pair(x: Double) = [1 - x, x].toDoubleArray()

fun registration(first: String, second: String): WaveformRegistration {
    val sources = [first, second].map(::loadSurface)
    return WaveformRegistration.fit(sources, WaveformRegistrationSettings(timeRows = 74, timeRadius = 0.08))
}

fun bank(
    fit: WaveformRegistration,
    shapeRange: ClosedFloatingPointRange<Double> = 0.0..1.0,
    stretchRange: ClosedFloatingPointRange<Double> = 0.85..2.0,
    resolution: Int = 7,
): WaveformMorphGrid {
    val stretchLimit = (0 until fit.timeRows).minOf { fit.phaseWarp(it, 1).maxStretchMagnitude } * 0.999
    val lowStretch = min(stretchRange.start, stretchLimit)
    val highStretch = min(stretchRange.endInclusive, stretchLimit)
    return WaveformMorphGrid.bake(fit, resolution = resolution, relativePitch = true, durationSeconds = 3.1) { shape, phase ->
        val share = shapeRange.start + (shapeRange.endInclusive - shapeRange.start) * shape
        val stretch = lowStretch + (highStretch - lowStretch) * phase
        WaveformMix(
            shape = pair(share),
            deformation = pair(phase),
            pitch = pair(0.32),
            envelope = pair(0.4),
            time = pair(0.45),
            attack = pair(shape),
            residual = pair(shape),
            phaseStretch = stretch,
        )
    }
}

data class Note(val start: Double, val end: Double, val key: Double) {
    val hz get() = patMidiToHz(key)
}

fun notes(source: String, cps: Double, bars: Int, offset: Double = 0.0): List<Note> =
    pat(source.trimIndent()).scheduled(cps = cps, clock = null)
        .takeWhile { it.start + offset < bars / cps }
        .mapNotNull { event ->
            event.value.toDoubleOrNull()?.let { Note(event.start + offset, min(event.end + offset, bars / cps), it) }
        }.toList()

fun add(
    score: FloatArray, note: Note, voice: Signal, level: Float,
    attack: Double = 0.025, release: Double = 0.12,
) {
    val length = (note.end - note.start + release).coerceAtMost(3.1)
    val buffer = renderSignalsOffline(length, voice, sampleRate = rate)[0]
    val start = (note.start * rate).roundToInt()
    val count = min(score.size - start, buffer.size)
    for (i in 0 until count) {
        val edge = min(i / (rate * attack), (count - 1 - i) / (rate * release)).coerceIn(0.0, 1.0)
        score[start + i] += (buffer[i] * level * edge * edge * (3 - 2 * edge)).toFloat()
    }
}

fun tone(hz: Double, secondHarmonic: Float = 0f): Signal =
    SineOsc(Param(hz.toFloat())) + SineOsc(Param((hz * 2).toFloat())) * secondHarmonic

fun finish(score: FloatArray, delay: Float, wet: Float): FloatArray {
    val voice = SamplesSignal(score) / Delay(delayTime = Param(delay), feedback = Param(0.32f), mix = Param(wet))
    val result = renderSignalsOffline(score.size.toDouble() / rate, voice, sampleRate = rate)[0]
    val gain = 0.70f / result.maxOf { abs(it) }.coerceAtLeast(1e-5f)
    return FloatArray(result.size) { i ->
        val fade = ((result.lastIndex - i).toFloat() / (rate * 0.24f)).coerceIn(0f, 1f)
        result[i] * gain * fade
    }
}
:::endfold

val cps = 0.78
val bars = 24
val duration = bars / cps + 1.6
val score = FloatArray((duration * rate).roundToInt())
val body = bank(registration("cello", "clarinet"))
val donor = WaveformSurface.analyze(
    recording("row-vibrato"), rate,
    WaveformAnalysis(minHz = 195.0, maxHz = 620.0),
)
val attackTimes = [0.44, 2.57, 3.61, 5.02, 6.76, 7.56, 8.15, 8.99, 9.73, 11.32]
val layer = donor.splitRemainder(attackTimes, attackSeconds = 0.13)
fun excerpt(samples: FloatArray, seconds: Double, length: Double): FloatArray {
    val start = (seconds * rate).roundToInt()
    return samples.copyOfRange(start, start + (length * rate).roundToInt())
}

val melody = "<62 [65 69] 72 [69 ~] [67 64] 65 [62 ~] 57>"
for (note in notes(melody, cps, bars)) {
    val voice = body.voice(Const(0.36f), Const(0.42f), note.hz, attackGain = 0f, residualGain = 0f)
    add(score, note, voice, 0.70f, attack = 0.04, release = 0.26)
}
val bass = "<[38 ~] [38 45] [36 ~] ~ [34 ~] [36 43] [38 ~] ~>"
for (note in notes(bass, cps, bars)) {
    add(score, note, tone(note.hz, 0.14f), 0.13f, attack = 0.025, release = 0.17)
}

val breathCues = [6.48, 3.13, 8.51, 12.20, 0.72, 10.24]
val breathRhythm = "<[~ .6 ~ .9] [~ .4 ~ ~ ~ .8] [1 ~ ~ .45] [~ .55 ~ ~]>"
for ((index, hit) in notes(breathRhythm, cps, bars).withIndex()) {
    if (hit.start * cps < 8.0 - 1e-6) continue
    val contour = excerpt(layer.bed, breathCues[index % breathCues.size], 0.37)
    val filter = LpcVocoder(SamplesSignal(contour), order = 24, frameSize = 512, hop = 96, whiten = false)
    val noise = WhiteNoise(821L + index) / filter
    add(score, hit.copy(end = hit.start + 0.31), noise, (6.0 * hit.key).toFloat(), attack = 0.012, release = 0.10)
}

val tapRhythm = "<[1 ~ ~ .7] [~ .55 ~ ~ ~ .8] [~ 1 ~ .5] [~ ~ .7 ~]>"
for ((index, hit) in notes(tapRhythm, cps, bars).withIndex()) {
    if (hit.start * cps < 16.0 - 1e-6) continue
    val attack = excerpt(layer.transients, attackTimes[index % attackTimes.size], 0.13)
    val strike = SamplesSignal(attack)
    add(score, hit.copy(end = hit.start + 0.105), strike, (6.5 * hit.key).toFloat(), attack = 0.005, release = 0.055)
}
displayAudioSamples(finish(score, delay = 0.22f, wet = 0.14f), rate, label = "Orchard")
```

## Give the pad a shared centre

These are three renders at the centre of the four-way pad. All four sources have weight
0.25. Changing which recording supplies the timing and phase reference changes the
first two sounds. The third computes a template from the four sources together.

**Centre with the flute as reference**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/centre-flute-first.wav" audio-spec="centre-flute-first" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-centre-flute-first"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Centre with the clarinet as reference**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/centre-clarinet-first.wav" audio-spec="centre-clarinet-first" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-centre-clarinet-first"}
Unit // The audio-renderer attribute builds this listening asset.
```

**Centre with a shared template**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/centre-shared.wav" audio-spec="centre-shared" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-centre-shared"}
Unit // The audio-renderer attribute builds this listening asset.
```

A shared template compares each clock to the mean of the pitch-relative, level and
harmonic features. At each time row it averages phase-aligned, RMS-normalized cycles
and refits every source to that average. Each source still has its own time and phase map.

The box keeps the pad corners tied to instrument names. Set `reverse` to `true` to reverse
the registration order while leaving the corners in place. Try it with the shared
template, then change `reference` to `FIRST_SOURCE` and repeat.

```diffstatic {data-lang=kotlin}
import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformReference
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.engine.WavFloatArrayLoader
import kotlin.math.abs
import kotlin.math.sqrt

:::fold Load and analyze the four sources
val rate = 22_050
fun recording(name: String): FloatArray {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("%docs/assets/waveform_morph/$name-source.wav")
    require(wav.sampleRate == rate)
    val peak = wav.samples.maxOf { abs(it) }
    val gain = (0.4f / peak).coerceAtMost(12f)
    return FloatArray(wav.samples.size) { wav.samples[it] * gain }
}

val settings = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
fun analyzed(name: String): WaveformSurface = WaveformSurface.analyze(recording(name), rate, settings)
fun level(samples: FloatArray): FloatArray {
    val rms = sqrt(samples.sumOf { it.toDouble() * it } / samples.size)
    val gain = 0.10 / rms.coerceAtLeast(1e-6)
    return FloatArray(samples.size) { (samples[it] * gain).toFloat() }
}
:::endfold

val corners = ["flute", "cello", "trumpet", "clarinet"]
val reverse = false
val order = if (reverse) corners.reversed() else corners
val reference = WaveformReference.SHARED_TEMPLATE
val registrationSettings = WaveformRegistrationSettings(timeRows = 102, timeRadius = 0.16, reference = reference)
val registration = WaveformRegistration.fit(order.map(::analyzed), registrationSettings)

var x = 0.5
var y = 0.5
fun audition() {
    val weights = [(1 - x) * (1 - y), x * (1 - y), (1 - x) * y, x * y]
    val weightsInOrder = order.map { weights[corners.indexOf(it)] }.toDoubleArray()
    val mix = BakedWaveformMorph.bake(registration, WaveformMix(weightsInOrder), relativePitch = true)
    val samples = mix.render(rate, baseHz = 261.626, attackGain = 0.24f, residualGain = 0.12f)
    displayAudioSamples(level(samples), rate, label = "Four-way blend")
}

controlGroup("mix") {
    vec2Control("Source position", hoverText = "Upper left flute, upper right cello. Lower left trumpet, lower right clarinet.") {
        x = (0.5 + 0.5 * it.x).coerceIn(0.0, 1.0)
        y = (0.5 - 0.5 * it.y).coerceIn(0.0, 1.0)
    }
    button("Render blend") { down -> if (down) audition() }
}
audition()
```

## Use the pieces separately

### From samples to a surface

[`WaveformSurface.analyze`](reference/audio.md#waveformsurface-kt--waveformsurface-companion--analyze)
calls Field's [`patF0Frames`](reference/patterns.md#patpitchdetection-kt--patf0frames) for pitch and periodicity. The hop defaults to
10 ms. The lowest allowed pitch also determines the analysis window, so a low minimum obscures
short changes and adds work. Note transitions and unvoiced stretches gradually fade the periodic
component. In the absence of voiced frames the complete signal goes into the additive layers.

Starting from the integrated pitch, the analyzer reads each full cycle onto a uniform phase grid,
removes its mean and saves its RMS separately. It aligns adjacent rows by circular correlation.
Source-clock playback compensates for the accumulated alignment to preserve the timing and phase
of the input. To inspect a surface, sample `slice(seconds).shape` along the time axis and use
[`showHeatmap`](visualizers.md) with phase along the horizontal axis. Use `hz` and `rms` from
those same slices to plot pitch and level. If you know the note schedule, use `WaveformSurface.analyzeWithPitch` and return the expected
frequency at each time in seconds. Return `null` for a rest. This also accepts a contour
from an external tracker. A guide is useful for a prepared piano or other pitched,
inharmonic source, where periodicity alone can reject whole notes. Warping still works
on the periodic component and the remainder still carries energy at its original
frequencies.

The model works on a single fundamental. For chords or
room bleed, isolate a voice or supply a cleaner input.

### Time correspondence for any sampled sequence

[`dynamicTimeWarp`](reference/math.md#dynamictimewarp-kt--dynamictimewarp)
takes two lengths and a function that returns the cost of pairing their indexes. It returns a
monotone path and the total cost. Consecutive matches may repeat an index on one side, which is
how a long note can correspond to a short one. Use a normalized diagonal band to limit drift and
a step penalty to discourage repetitions. Positive infinity excludes a pair. The result is
`null` when the path is blocked. A caller can use the same function for drawn gesture samples.

```diffstatic {data-lang=kotlin}
import afield.math.sequence.dynamicTimeWarp
import kotlin.math.abs

val first = [0.0, 0.2, 0.8, 0.2, 0.0]
val second = [0.0, 0.2, 0.2, 0.8, 0.2, 0.0]
val alignment =
    dynamicTimeWarp(first.size, second.size, radius = 0.3) { i, j ->
        abs(first[i] - second[j])
    }
println(alignment?.path?.toString() ?: "No alignment inside this band")
```

Audio registration compares relative pitch, log RMS, change in level, voicedness and the first
few harmonic magnitudes. It averages the matches for each reference row and adds a small linear
component so the resulting clock can be inverted. Use
`WaveformRegistrationSettings(timeRadius = 0.0)` to hear proportionally scaled timing. Increase
`timeRows` when a long recording has short articulations that fall between the timing samples.
The fit assumes events are in the same order. The cost function determines what counts as
similar, so a smooth path can still pair the wrong notes or syllables.

### Phase correspondence for periodic data

[`PhaseWarp`](reference/audio.md#phasewarp-kt-phasewarp) and [`fitPhaseWarp`](reference/audio.md#phasewarp-kt--fitphasewarp)
work directly with periodic arrays. A map `g` is defined by a circular shift and a short Fourier
series for log speed. Exponentiation makes speed positive, and dividing the integral by its
value at one full turn makes `g(u + 1) = g(u) + 1`. The public `phaseMap()` gives the sampled map
and its inverse, both in cycles. Before stretching a set of fitted maps, take the minimum
`maxStretchMagnitude` across its rows and leave a small margin. The bound keeps both
rotation and the magnitude of the log-speed coefficients within range.
The fitter starts with a circular shift and minimizes sample
error with penalties on log speed, higher modes, and changes from the prior row.

At each canonical phase `u`, read the first row at `u` and the second at `g(u)`. To give
the second row 70% of the geometry, write the blended value at `0.30 u + 0.70 g(u)`.
[`elasticWaveform`](reference/audio.md#phasewarp-kt--elasticwaveform)
inverts that blended phase map to put the result back on a uniform grid. With both mix values
at zero or both at one, you recover the corresponding input cycle up to interpolation error.
With four inputs, replace the two terms by a weighted sum in the same reference coordinates.

### Playback and bandlimiting

[`BakedWaveformMorph`](reference/audio.md#waveformmorph-kt-bakedwaveformmorph)
warps and blends the rows, removes DC, and builds harmonic-limited versions with Field's FFT.
Compression can add harmonics, so the filtering comes after deformation. At playback, the
current pitch selects levels that fit beneath 45% of the output sample rate. The oscillator
crossfades the levels and advances phase independent of the slow-time clock. The phase bank
reduces aliasing from the periodic layer. Fast timbre motion and resampling the raw attack and
residual can still introduce sidebands or aliasing. Analysis, DTW, phase fitting, and FFT bakes
are CPU work done before starting a voice. For a live two-dimensional mix,
[`WaveformMorphGrid.bake`](reference/audio.md#waveformmorphgrid-kt--waveformmorphgrid-companion--bake)
precomputes a grid from your weight function. Higher resolution preserves more of the
nonlinear shape changes between grid points and uses more memory. The grid fixes the overall
duration and follows registered source times within it. Use a single bake when you want
precise interpolation for one set of weights and its own duration.

The four instrument excerpts come from [VSCO 2 Community Edition](https://versilian-studios.com/vsco-community/)
by Versilian Studios, CC0. [Source recordings and preparation](assets/waveform_morph/SOURCES.md)
lists the original files. The listening clips and the quantitative checks can be reproduced with
[`WaveformMorphStudies`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/examples/audio/WaveformMorphStudies.kt).

### Further reading

- Yizhar Lavner and Gidon Porat, [Voice Morphing Using 3D Waveform Interpolation Surfaces and Lossless Tube Area Functions](https://doi.org/10.1155/ASP.2005.1174).
- Hiroaki Sakoe and Seibi Chiba, [Dynamic Programming Algorithm Optimization for Spoken Word Recognition](https://doi.org/10.1109/TASSP.1978.1163055).
