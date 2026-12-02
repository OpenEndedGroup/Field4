# Elastic waveform morphing

A pitched recording can be read as a stack of cycles. Put every cycle on the same phase axis and
the stack becomes a surface. One axis is time through the recording, the other is phase within a
cycle. The surface holds shape. Pitch tells the oscillator how fast to read across a row, and the
envelope tells it how loud to play that row. You can borrow any of the three from a different
recording.

## Make a blend

[Open the nine studies](agent_transcripts.md#waveform_morph_studies) to run and edit them in Field, or start by [listening to the three scores](#play-the-blends).

Paste this into a Kotlin box. It plays a blend of a recorded trumpet and clarinet. Change the
deformation weight to move the peaks and troughs across the cycle while leaving the blend of
their sample values fixed.

```diffstatic_runner {data-lang=kotlin screenshot="assets/waveform_morph/player.png" capture="box" open-outputs="true" embed=true wait="1.5" timeout="120" w="760" h="140" name="waveform-morph-player" alt="Field audio player with a waveform for the trumpet and clarinet blend"}
import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformMix
import afield.examples.audio.WaveformMorphStudies

val pair = WaveformMorphStudies.instrumentPair("trumpet", "clarinet")
val middle = doubleArrayOf(0.5, 0.5)
val weights = WaveformMix(shape = middle, deformation = doubleArrayOf(0.15, 0.85))
val morph = BakedWaveformMorph.bake(pair, weights)
val rate = WaveformMorphStudies.sampleRate
displayAudioSamples(morph.render(rate), rate, label = "Trumpet and clarinet")
```

For your own sounds, load mono WAV files with `WavFloatArrayLoader.loadWavToFloatArray(path)`
and pass each file's samples and sample rate to `WaveformSurface.analyze`. Set
`WaveformAnalysis(minHz = …, maxHz = …)` to the range you expect to hear. Pass the analyzed sounds
to `WaveformRegistration.fit` once. Keep that result around while you change `WaveformMix` and
rebake. The example above loads a registration with those steps already done.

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

For a two-source mix, `doubleArrayOf(0.25, 0.75)` gives the second source three quarters of
the weight. Each weight array sums to one. The geometry and time weights are nonnegative so
their maps keep going forward. Sample values can extrapolate with signed `shape` weights.
`phaseStretch` scales the log speed of the phase placement map before integrating. The map
keeps going forward, and the original correspondence still selects which source samples to pair.

## 01 · Recover a known deformation

Start with a generated cycle, distort it with a known phase map, then fit the map using only
the two rows. The comparison is a circular shift, which moves every feature by the same amount.
The graph shows where each phase of the reference lands in the distorted waveform.
On this fixture, waveform RMSE falls from 0.260 with rotation alone to 0.034 with elastic
registration. The fitted map is about 0.007 cycles RMS from the known map.

```diffstatic_runner {data-lang=kotlin screenshot="assets/waveform_morph/recovery.png" capture="box" open-outputs="true" embed=true wait="1.5" timeout="120" w="780" h="360" name="waveform-morph-recovery" alt="A fitted phase map closely follows the known phase map over a full cycle"}
import afield.examples.audio.WaveformMorphStudies

val recovery = WaveformMorphStudies.syntheticRecovery()
val u = (0..128).map { it / 128.0 }
val known = recovery.known.phaseMap()
val fitted = recovery.fitted.phaseMap()
showSignals(
    "Known" to u.map { known.at(it) - it },
    "Fitted" to u.map { fitted.at(it) - it },
    x = u,
    xTitle = "Reference phase (cycles)",
    yTitle = "Displacement (cycles)",
    height = 285,
)
```

## 02 · Change the number of zero crossings

A sine has two zero crossings in a cycle. Add a strong third harmonic at the other endpoint
and it has six. The phase map preserves the order of points around the cycle. The interpolation
of their **values** can still create or remove crossings. In the listening clip one row of the
blend plays per note, all at the same pitch.

**Changing zero crossings**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/02-topology.wav" audio-spec="02-topology" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-02-topology"}
afield.examples.audio.WaveformMorphStudies.clip("02-topology")
```

## 03 · Reconstruct a variable-pitch source

The flute phrase has five pitches, unequal note lengths and short rests. Its original and
periodic layer are close enough to sound alike. Subtract the periodic layer and the difference
sits 35 dB below the original in RMS. The third player boosts that difference by 32 dB so you
can hear the note edges, breaths and errors the oscillator left behind.

**Flute phrase, original**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/03-original.wav" audio-spec="03-original" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-03-original"}
afield.examples.audio.WaveformMorphStudies.clip("03-original")
```

**Periodic layer**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/03-periodic.wav" audio-spec="03-periodic" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-03-periodic"}
afield.examples.audio.WaveformMorphStudies.clip("03-periodic")
```

**What the oscillator left behind · boosted 32 dB**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/03-residual.wav" audio-spec="03-residual" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-03-residual"}
afield.examples.audio.WaveformMorphStudies.clip("03-residual")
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
import afield.audio.analysis.waveform.WaveformSurface
import afield.examples.audio.WaveformMorphStudies

val source = WaveformMorphStudies.longSource(0)
val rate = WaveformMorphStudies.sampleRate
val surface = WaveformSurface.analyze(source, rate, WaveformMorphStudies.analysis)
val columns =
    List(280) { i ->
        val row = surface.slice(i * surface.durationSeconds / 279)
        row.shape.map { it * row.rms }
    }
showHeatmap(columns, transpose = true, width = 720, height = 300, colormap = "gray")
```

## 04 · Compare four blends of one note

These use the held portion of a trumpet and clarinet at about 588 Hz. All four take the midpoint between the
sources. The three oscillator clips share a 587.33 Hz frequency, duration, and nominal gain. Their RMS
can differ when the values cancel. The audio crossfade preserves the sources' own pitch and
phase, so beat frequencies there are part of the comparison.

**Audio crossfade**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/04-audio.wav" audio-spec="04-audio" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-04-audio"}
afield.examples.audio.WaveformMorphStudies.clip("04-audio")
```

**Direct waveform blend**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/04-waveform.wav" audio-spec="04-waveform" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-04-waveform"}
afield.examples.audio.WaveformMorphStudies.clip("04-waveform")
```

**Fourier blend**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/04-fourier.wav" audio-spec="04-fourier" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-04-fourier"}
afield.examples.audio.WaveformMorphStudies.clip("04-fourier")
```

**Elastic blend**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/04-elastic.wav" audio-spec="04-elastic" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-04-elastic"}
afield.examples.audio.WaveformMorphStudies.clip("04-elastic")
```

The order is raw audio crossfade, pitch-normalized waveform blend, Fourier magnitude and
shortest-arc phase blend, and elastic blend. The last three use Field's `WavetableOsc` on the
same pair of representative cycles after circular alignment.

These two sources sound similar through all three oscillators. The direct and elastic versions
differ by about 26 dB below the note in the sustain. Hear direct, elastic, direct, elastic,
then the difference amplified 16 times. The subtraction contains changes in harmonic amplitude
and phase, including phase changes that can be hard to hear in a held tone.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/04-waveform-elastic.wav" audio-spec="04-waveform-elastic" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-04-waveform-elastic"}
afield.examples.audio.WaveformMorphStudies.clip("04-waveform-elastic")
```


## 05 · Blend across instruments

The next three clips run an evolving oscillator through the fitted surfaces. Hear flute to
cello section, cello section to sung vowels, and trumpet to clarinet, each at the midpoint.
The vowel source is Field's [formant synth](reference/synthesis.md#filters-kt-formantfilter), driven at
a known pitch. The cello and vowels share a C4 base so the changes in the vowel can be heard
against a held bowed note.

**Flute and cello**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-flute-cello.wav" audio-spec="05-flute-cello" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-flute-cello"}
afield.examples.audio.WaveformMorphStudies.clip("05-flute-cello")
```

**Cello and sung vowels**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-cello-voice.wav" audio-spec="05-cello-voice" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-cello-voice"}
afield.examples.audio.WaveformMorphStudies.clip("05-cello-voice")
```

**Trumpet and clarinet**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-trumpet-clarinet.wav" audio-spec="05-trumpet-clarinet" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-trumpet-clarinet"}
afield.examples.audio.WaveformMorphStudies.clip("05-trumpet-clarinet")
```

The cello sample is a unison section. Differences between players can leak into the residual.
That makes it a useful edge case for a monophonic model.

### Piano and prepared piano

Field's physical [piano model](sound.md#preparing-the-piano) lets you strike the same A4 twice, with a loose bolt on
one of its strings for the second strike. The other strings keep a pitched component while the
bolt shifts partials and adds a rattle. Listen in order to **piano → elastic midpoint → prepared
piano**. All three strikes share the same listening gain. The automatic midpoint has a strong
octave: between 0.18 and 0.58 seconds into the strike, the 880 Hz partial is about 9 dB above
the 440 Hz partial. The pitch estimate and the strongest partial can tell you different things.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-piano-prepared.wav" audio-spec="05-piano-prepared" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-piano-prepared"}
afield.examples.audio.WaveformMorphStudies.pianoPreparationComparison()
```

For a pitch check, play F4 on the plain piano and keep A4 on the prepared piano.
The pitch control would give G4 halfway between those frequencies. With automatic analysis,
YIN finds a stable pitch in the plain strike and rejects every window in the measured sustain
of the prepared strike. With the full residual mixed in, it reports a pitch in only 4% of the
midpoint's sustain windows. Listen in order to
**F4 → automatic blend → prepared A4**.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-piano-pitch-gap.wav" audio-spec="05-piano-pitch-gap" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-piano-pitch-gap"}
afield.examples.audio.WaveformMorphStudies.pianoPreparationComparison(midi = 69, plainMidi = 65)
```

A second pass supplies the two scheduled MIDI pitches to the analysis and turns down the
untransposed residual in the blend to 18%. The midpoint measures 391.1 Hz over the sustain,
with every window voiced. In two sustain windows, the component near G4 is 4–11 dB stronger
than its octave. The two source strikes are the same in both examples.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-piano-score-pitch.wav" audio-spec="05-piano-score-pitch" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-piano-score-pitch"}
afield.examples.audio.WaveformMorphStudies.pianoPreparationComparison(
    midi = 69,
    plainMidi = 65,
    midpointResidualGain = 0.18f,
    useScorePitch = true,
)
```

To change the pitches or the preparation, render the comparison in a Kotlin box.
`midi` sets the prepared key and `plainMidi` sets the first key. The mass is in grams.

```diffstatic {data-lang=kotlin}
import afield.examples.audio.WaveformMorphStudies

val comparison = WaveformMorphStudies.pianoPreparationComparison(midi = 69, boltGrams = 1.8, plainMidi = 65)
displayAudioSamples(comparison, WaveformMorphStudies.sampleRate, label = "Piano · elastic · prepared")
```

### Prepared cello

The cello recording and the prepared piano D5 are both near 588 Hz. Hear **bowed cello →
midpoint → prepared piano**. The prepared source uses the same loose bolt as the A4 study.
The blend follows the pitch of the cello and the scheduled D5 on the piano. It brings in the
piano strike and half the raw remainder, which carries some of the bolt's rattle.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/05-prepared-cello.wav" audio-spec="05-prepared-cello" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-05-prepared-cello"}
afield.examples.audio.WaveformMorphStudies.clip("05-prepared-cello")
```

## 06 · Align two evolving phrases

The flute and clarinet play the same five intervals with different note lengths. Listen to
the clarinet source alongside the flute in study 03. Compare the same midpoint mix with timing
matched in proportion to source duration and with timing fitted by dynamic time warping (DTW).

**Clarinet phrase, original**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/06-second.wav" audio-spec="06-second" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-06-second"}
afield.examples.audio.WaveformMorphStudies.clip("06-second")
```

**Linear timing**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/06-linear-time.wav" audio-spec="06-linear-time" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-06-linear-time"}
afield.examples.audio.WaveformMorphStudies.clip("06-linear-time")
```

**DTW timing**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/06-dtw.wav" audio-spec="06-dtw" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-06-dtw"}
afield.examples.audio.WaveformMorphStudies.clip("06-dtw")
```

The clock plot lets you see how far corresponding notes move. A horizontal stretch means
the second recording moves more slowly over that part of the reference. At the four interior
onsets, mean timing error drops from 442 ms with linear timing to 22 ms with DTW.

```diffstatic_runner {data-lang=kotlin screenshot="assets/waveform_morph/timing.png" capture="box" open-outputs="true" embed=true wait="1.5" timeout="120" w="780" h="360" name="waveform-morph-timing" alt="The clarinet time map bends away from a linear mapping as note lengths change"}
import afield.examples.audio.WaveformMorphStudies

val aligned = WaveformMorphStudies.longRegistration()
val clocks = (0 until aligned.timeRows).map(aligned::sourceTimes)
val flute = clocks.map { it[0] }
val clarinet = clocks.map { it[1] }
val linear = flute.map { it * clarinet.last() / flute.last() }
showSignals(
    "Linear time" to linear,
    "DTW" to clarinet,
    x = flute,
    xTitle = "Flute (s)",
    yTitle = "Clarinet (s)",
    height = 285,
)
```

## 07 · Move the residual to another sound

Start with the cello's periodic layer. Add the flute's attack and residual at the same source time to keep
the cello pitch and borrow what its periodic model left behind. The final clip sends that
residual through [`LpcWhiten`](reference/audio.md#lpc-kt-lpcwhiten) first, so its
broad spectral envelope is reduced. The solo residual is amplified for listening.

**Cello periodic layer**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/07-cello.wav" audio-spec="07-cello" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-07-cello"}
afield.examples.audio.WaveformMorphStudies.clip("07-cello")
```

**Solo flute residual**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/07-flute-residual.wav" audio-spec="07-flute-residual" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-07-flute-residual"}
afield.examples.audio.WaveformMorphStudies.clip("07-flute-residual")
```

**Residual transfer**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/07-transfer.wav" audio-spec="07-transfer" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-07-transfer"}
afield.examples.audio.WaveformMorphStudies.clip("07-transfer")
```

**LPC-whitened transfer**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/07-lpc.wav" audio-spec="07-lpc" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-07-lpc"}
afield.examples.audio.WaveformMorphStudies.clip("07-lpc")
```

The additive remainder can contain anything the oscillator missed, including a pitched
component. If you hear two pitches when you move it, use less of the residual or tighten the
pitch analysis. The LPC prediction residual and the subtraction residual answer different
questions. LPC removes a predictable spectral envelope, while the waveform model removes a
tracked periodic signal.

## 08 · Navigate four recordings

Each corner of the pad represents an instrument. The two coordinates give bilinear weights
for flute, cello, trumpet, and clarinet. The player under the pad renders a fixed position.
The listening clip below sweeps continuously around the same four sources on a single note.

**Four way path**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/08-four-way.wav" audio-spec="08-four-way" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-08-four-way"}
afield.examples.audio.WaveformMorphStudies.clip("08-four-way")
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/waveform_morph/pad.png" capture="box" open-outputs="true" embed=true wait="1.5" timeout="120" w="760" h="380" name="waveform-morph-pad" alt="Field XY control for blending flute, cello, trumpet and clarinet, with a Render blend button"}
import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformMix
import afield.examples.audio.WaveformMorphStudies

val registration = WaveformMorphStudies.fourWay
var x = 0.5
var y = 0.5
fun audition() {
    val cornerWeights = doubleArrayOf((1 - x) * (1 - y), x * (1 - y), (1 - x) * y, x * y)
    val mix = WaveformMix(cornerWeights)
    val sound = BakedWaveformMorph.bake(registration, mix, relativePitch = true)
    val rate = WaveformMorphStudies.sampleRate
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
import afield.examples.audio.WaveformMorphStudies

val x = Param(0.5f)
val y = Param(0.5f)
controlGroup("performance") {
    vec2Control("Source position") {
        x.base = 0.5f + 0.5f * it.x
        y.base = 0.5f - 0.5f * it.y
    }
}
audio(WaveformMorphStudies.fourWayGrid.voice(x, y, baseHz = 261.626), gain = 0.8f)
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
afield.examples.audio.WaveformMorphStudies.clip("09-interior")
```

**Extrapolated shape and phase**

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/09-extrapolated.wav" audio-spec="09-extrapolated" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-09-extrapolated"}
afield.examples.audio.WaveformMorphStudies.clip("09-extrapolated")
```

The signed weights change the values. Separately, more than doubling the log-speed coefficients bends the
phase placement while preserving the correspondence between the source cycles. The map repeats
its stretch on each half of the cycle, so it keeps the half-cycle symmetry after cancellation.
The clips have equal RMS. Listen for the octave.

## Play the blends

### Hammer and bow

A D-minor phrase begins each note near the prepared piano and moves into the bowed cello. The
piano contributes the transient, while the cello supplies most of the level and pitch
trajectory. Hear the shorter notes answer against a low cello line.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/music-hammer-and-bow.wav" audio-spec="music-hammer-and-bow" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-music-hammer-and-bow"}
afield.examples.audio.WaveformMorphStudies.clip("music-hammer-and-bow")
```

### Sung strings

One line moves from bow to vowel and back against a lower open fifth. Listen for the vowel
colour changing inside the sustained notes. Pitch, envelope and phase move independently.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/music-sung-strings.wav" audio-spec="music-sung-strings" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-music-sung-strings"}
afield.examples.audio.WaveformMorphStudies.clip("music-sung-strings")
```

### Octave switches

A short repeating score uses the two cycles from study 09 at several pitches. Some notes
change which harmonic dominates midway through. The bass holds the fundamental cycle
underneath them.

```diffstatic_runner {data-lang=kotlin audio="assets/waveform_morph/music-octave-switches.wav" audio-spec="music-octave-switches" audio-renderer="afield.examples.audio.WaveformMorphStudies" embed=true hidden=true name="wave-morph-music-octave-switches"}
afield.examples.audio.WaveformMorphStudies.clip("music-octave-switches")
```

The scores use Field's mini-notation for note onsets, durations and MIDI pitches. At each onset
the graph gets its own oscillator phase. Here is a compact way to replay one in a Field box.

```diffstatic {data-lang=kotlin}
import afield.examples.audio.WaveformMorphMusic
import afield.examples.audio.WaveformMorphStudies

val score = WaveformMorphMusic.render("music-hammer-and-bow")
displayAudioSamples(score, WaveformMorphStudies.sampleRate, label = "Hammer and bow")
```

The note patterns and their per-note controls are in
[`WaveformMorphMusic.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/examples/audio/WaveformMorphMusic.kt).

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
println(alignment?.path)
```

Audio registration compares relative pitch, log RMS, change in level, voicedness and the first
few harmonic magnitudes. It averages the matches for each reference row and adds a small linear
component so the resulting clock can be inverted. Use
`WaveformRegistrationSettings(timeRadius = 0.0)` to hear proportionally scaled timing. Increase
`timeRows` when a long recording has short articulations that fall between the timing samples.
The fit assumes events are in the same order. The distance expresses a particular idea of
similarity, so a smooth path can still pair different events.

### Phase correspondence for periodic data

[`PhaseWarp`](reference/audio.md#phasewarp-kt-phasewarp) and [`fitPhaseWarp`](reference/audio.md#phasewarp-kt--fitphasewarp)
work directly with periodic arrays. A map `g` is defined by a circular shift and a short Fourier
series for log speed. Exponentiation makes speed positive, and dividing the integral by its
value at one full turn makes `g(u + 1) = g(u) + 1`. The public `phaseMap()` gives the sampled map
and its inverse, both in cycles. The fitter starts with a circular shift and minimizes sample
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
