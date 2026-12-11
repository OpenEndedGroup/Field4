# Render Field music, then analyse it

Write a Pat pattern in a box, render twelve cycles of it, and there is a finite WAV file on disk
before you have heard it play. That file is all Field Audio ever sees of the music. Pat, Dirt,
Dough and Faust render faster than real time and Sonic Pi records a real-time performance, but
every one of them hands back the same `RenderedAudioFile`. Pass it to
`FieldAudioClient.analyzeRenderedAudio(...)`, which uploads the file, starts the analysis jobs,
reports their progress and returns the results.

*To run the examples on this page, open the [audio_render_analysis](agent_transcripts.md#audio_render_analysis) starting point.*

The loop:

```diffstatic {data-lang=text}
Field code (Pat / Dirt / Dough / Faust / Sonic Pi)
    → finite WAV + Field-owned render provenance
    → content-addressed Field Audio asset
    → beat, pYIN and Basic Pitch jobs
    → synchronized waveform and analysis views
    → revise the generating code
```

The source code stays in its box and the render's `provenance` map stays in Field; the server
only sees the WAV. Two programs that render identical audio therefore share one uploaded asset
and its cached analyses.

## Rendering a Pat pattern and analysing it

This box renders twelve cycles of a Pat pattern through the Dirt samples, sends the file for
analysis and shows each job's progress, then the combined view. Swap `renderDirtWav` for any
renderer in the table below and the rest stays the same.

```diffstatic {data-lang=kotlin}
import java.nio.file.Path

val client = FieldAudioClient()
display("all jobs", fieldAudioJobMonitor(heightPixels = 330))

val music = (pat("{60 64 67 71, bd ~ sd ~, hh*8}") with gain(sine().range(0.22, 0.72)) with pan("0.2 0.8"))

val render = renderDirtWav(
    Path.of(System.getProperty("java.io.tmpdir"), "field-audio-renders", "pat-study.wav"),
    music,
    cycles = 12,
    cps = 1.6,
    provenance = mapOf("field_box" to "pat-study"),
)

client
    .analyzeRenderedAudio(
        render,
        requests = { region ->
            standardAudioAnalyses(region, requestedBy = "field:pat-study")
        },
        onAccepted = { named, accepted ->
            display("${named.label} job", fieldAudioJobStatusHtml(accepted))
        },
        onProgress = { named, accepted, event ->
            display("${named.label} job", fieldAudioJobStatusHtml(accepted, event))
        },
    )
    .thenAccept { completed ->
        display("analysis", completed.visualizationHtml(panelHeight = 230))
    }
    .exceptionally { error ->
        display("analysis error", error.cause?.message ?: error.message ?: error.toString())
        null
    }
```

This captured drum pattern uses `pat("{bd ~ sd ~, hh*8}")` with the pinned Dirt samples. Its
7.5-second render goes through the real beat, pYIN and Basic Pitch workers.

```diffstatic_runner {data-lang=kotlin screenshot="assets/audio_render_analysis/pat_analysis.png" capture="box" open-outputs="true" wait="4" padding="16" timeout="180" w="1120" h="1100" hidden=true embed=true name="elsewhere-pat" alt="Actual Pat Dirt render waveform, beat grid, pYIN and Basic Pitch lanes on a shared cursor"}
:::static
import afield.audio.engine.WavFloatArrayLoader
import java.io.File

val json = FieldAudioClient.json
val folder = File("public/docs/assets/audio_render_analysis")
val wav = WavFloatArrayLoader.loadWavToFloatArray(File(folder, "pat-dirt-study.wav").absolutePath)
val previews = ["beats", "pitch_mono", "pitch_poly"].map {
    json.decodeFromString<AnalysisPreview>(File(folder, "$it-preview.json").readText())
}
val sync = "docs-real-pat"
val source = AudioVisualizer.renderSamplesHtml(
    wav.samples,
    wav.sampleRate,
    options = AudioVisualizerOptions(width = 1040, waveformHeight = 130, syncGroup = sync),
    wavBytes = File(folder, "pat-dirt-study.wav").readBytes(),
    label = "Pat through pinned Dirt samples · 12 cycles at 1.6 cps",
)
display(
    "analysis",
    source + analysisPreviewDashboardHtml(previews, width = 1040, panelHeight = 210, syncGroup = sync),
)
```

Listen to the Dirt render while comparing the analysis lanes.

<audio controls preload="metadata" src="assets/audio_render_analysis/pat-dirt-study.wav"></audio>


The lanes share one cursor: playing the audio moves every lane's cursor, hovering a pitch or beat
lane moves the waveform cursor, clicking any lane seeks the player, and zoom and pan apply to all
of them.

## Renderers

<div class="field-data-table field-call-table" data-code-lang="kotlin" markdown>

| Source in Field | Finite-file entry point | Execution |
| --- | --- | --- |
| Pat's deterministic voice | `renderPatWav(path, pattern, cycles, cps)` | Renders offline and returns the completed file synchronously. `cycles` sets the pattern span; `cps` sets cycles per second. |
| Pat through Dirt samples | `renderDirtWav(path, pattern, cycles, cps)` | Renders offline using the available Dirt samples and returns synchronously. The render provenance records which samples matched. |
| Dough mono signal | `renderDoughWav(path, signal, seconds)` | Evaluates a mono signal for the requested duration and returns the completed WAV synchronously. Use it for a finite study of a continuous signal. |
| Dough stereo node | `renderDoughStereoWav(path, node, seconds)` | Renders a stereo node offline for the requested duration. Left and right channels remain separate in the returned file. |
| compiled Faust program | `renderFaustWav(path, program, seconds)` | Renders an already compiled program offline and returns synchronously. Reuse the compiled program when varying render parameters. |
| Faust source text | `renderFaustWavAsync(path, name, source, seconds)` | Compiles and renders in the background, returning a future for the completed file. Chain analysis with `thenCompose` to avoid blocking on compiler warm-up. |
| Sonic Pi source text | `recordSonicPiWav(sonicPi(), path, source, seconds)` | Records a real-time performance and returns a future. Completion waits for recording to stop and the WAV to stabilize. |
| any existing Field WAV | `RenderedAudioFile.existing(path, generator, provenance)` | Wraps an existing WAV with its generator name and provenance. It performs no synthesis; use it to send an earlier render through the same analysis pipeline. |

</div>

Every renderer writes to the path you give it. The example above uses the system temporary
directory, since the uploaded copy is kept by the server; write beside your document instead when
you want to keep the WAV yourself.

## Choosing analyses and regions

`standardAudioAnalyses(region)` requests multi-scale beats, monophonic pYIN and polyphonic Basic
Pitch. Turn off the ones you do not need to make a run faster. This call analyses twelve seconds
starting at 4 s, beats only:

```diffstatic {data-lang=kotlin}
client.analyzeRenderedAudio(
    render,
    startSeconds = 4.0,
    durationSeconds = 12.0,
    requests = { region ->
        standardAudioAnalyses(
            region,
            requestedBy = "field:rhythm-only",
            includeMonophonicPitch = false,
            includePolyphonicPitch = false,
        )
    },
)
```

To request your own set of analyses, return `NamedAudioAnalysis(label, operation)` values from
`requests`. The result's `analyses` list keeps each label with its accepted job and final
`AnalysisResult`. Asking again for the same audio with the same parameters returns the cached
result.

## Asynchronous renderers

Faust source compilation and Sonic Pi capture return `CompletableFuture<RenderedAudioFile>`, so they
chain straight into analysis without blocking Field. Here a Faust program is compiled, rendered
for 18 seconds and analysed:

```diffstatic {data-lang=kotlin}
renderFaustWavAsync(path, "voice", faustSource, seconds = 18.0)
    .thenCompose { render -> client.analyzeRenderedAudio(render) }
    .thenAccept { result -> display("analysis", result.visualizationHtml()) }
```

Sonic Pi's helper starts the recorder, evaluates the Ruby program, captures for the requested time,
stops its jobs, waits for the saved file to stabilize, and only then imports it. It does not close
the shared Sonic Pi daemon.

## The service waveform

This view requests the same render through Field Audio's
[waveform-summary endpoint](field_audio_service_reference.md#http-operations).

```diffstatic_runner {data-lang=kotlin screenshot="assets/audio_render_analysis/service_waveform.png" capture="box" open-outputs="true" wait="4" padding="16" timeout="180" w="1120" h="1100" hidden=true embed=true name="elsewhere-waveform" alt="Real service waveform envelopes of a Pat Dirt render" capture-profile="linux-nvidia"}
:::static
import java.io.File

val json = FieldAudioClient.json
val asset = json.decodeFromString<AudioAsset>(File("public/docs/assets/audio_render_analysis/asset.json").readText())
val audio = asset.representations.first { it.mediaType == "audio/wav" }
display(
    "waveform",
    audio.audioVisualizerHtml(
        label = "Pat through Dirt · service waveform envelope",
        options = AudioVisualizerOptions(width = 1040, waveformHeight = 170),
    ),
)
```

## From a mix back to pat

The loop above ends with you revising the code by ear. `patTranscribeSong` writes the revision's
starting point for you: it hears a mix of drums, bass and chords and returns one `pat(...)` per part,
on a sixteen-step grid, ready to paste into a box and keep editing. It generalises `patTranscribe`,
which reads one monophonic line and refuses chords.

It does not separate sources. It fits one grid from the tempo, then asks each step a few narrow
questions a mix can still answer:

- did energy arrive below 75 Hz? That is a kick.
- did noise arrive between 1 and 4 kHz, much brighter there than above 7 kHz? That is a snare.
- did noise arrive above 7 kHz? That is a hat.
- what is the strongest spectral peak between D2 and A3 in a low-passed copy? That is the bass note.

Each bar's chroma is matched against the 24 major and minor triads for the chord, and the whole
window's chroma against the Krumhansl key profiles for the key. Each part is shortened with
`patCondense` and comes back with the voice that plays it.

This box renders a known five-part song with `patSongPart`, transcribes the mix without being told
the tempo, and draws kick, bass and chords as written above the same parts as heard.

```diffstatic_runner {data-lang=kotlin screenshot="assets/audio_render_analysis/song_round_trip.png" capture="box" open-outputs="true" wait="2" padding="16" timeout="180" w="1000" h="800" embed=true name="song-round-trip" alt="Piano roll lanes of kick, snare, hat, bass and chords as written, above the same five lanes as transcribed from the rendered mix"}
val kick = "bd ~ ~ ~ ~ ~ ~ ~ bd ~ bd ~ ~ ~ ~ ~"
val snare = "~ ~ ~ ~ sd ~ ~ ~ ~ ~ ~ ~ sd ~ ~ ~"
val hat = "~ ~ hh ~ ~ ~ hh ~ ~ ~ hh ~ ~ ~ hh ~"
val written = [
    patSongPart("kick", [kick, kick]),
    patSongPart("snare", [snare, snare]),
    patSongPart("hat", [hat, hat]),
    patSongPart("bass", ["43 ~ ~ 43 ~ ~ 46 ~ 48 ~ ~ 48 ~ ~ 46 ~", "41 ~ ~ 41 ~ ~ 45 ~ 48 ~ ~ 48 ~ ~ 45 ~"]),
    patSongPart("chords", ["[60,64,67]", "[65,69,72]"]),
]
// Two bars at 120 BPM, with 50 ms of silence in front so the grid has to be found.
val mix = FloatArray(2205) + patRenderSongParts(written.map { it.pattern to it.voice }, cycles = 2, cps = 0.5)
val song = patTranscribeSong(mix)

// Three of the five parts, to keep the figure short: snare and hat come back the same way.
val shown = written.filter { it.name in ["kick", "bass", "chords"] }
val lanes = shown.flatMap { w -> [w.name to w.pattern, "→ heard" to song.part(w.name).pattern] }
showPatRollOf(
    *lanes.toTypedArray(),
    title = "written, then heard",
    subtitle = song.describe().lines().first(),
    cycles = 2,
)
println(song.code)
```

Listen to the song as written, then as heard: the mix transcribed and played back from the code
the transcriber wrote.

```diffstatic_runner {data-lang=kotlin audio="assets/audio_render_analysis/song-written.wav" audio-spec="written" audio-renderer="afield.audio.synth.PatSongTranscriptionDocs" embed=true hidden=true name="song-written-audio"}
// Offline-rendered by PatSongTranscriptionDocs.renderWav("written").
```

```diffstatic_runner {data-lang=kotlin audio="assets/audio_render_analysis/song-heard.wav" audio-spec="heard" audio-renderer="afield.audio.synth.PatSongTranscriptionDocs" embed=true hidden=true name="song-heard-audio"}
// Offline-rendered by PatSongTranscriptionDocs.renderWav("heard").
```

The box prints the code it would hand you:

```diffstatic {data-lang=kotlin}
// 119.8 BPM, C major, 2 bar(s): C F
val kick = pat("bd ~!7 bd ~ bd ~!5")
val snare = pat("sd(2,16,4)") with cutoff(1800)
val hat = pat("hh(4,16,2)")
val bass =
    pat("<[43(k4) 46(1,4,2) 48(k4) 46(1,4,2)] [41(k4) 45(1,4,2) 48(k4) 45(1,4,2)]>") with cutoff(500) with gain(0.6)
val chords = pat("<[60,64,67] [65,69,72]>") with gain(0.25)
val song = kick.stack(snare.stack(hat.stack(bass.stack(chords))))

// cps = 0.4993 (one cycle is one bar)
```

Paste it into a box, add `showPatAudio(song, cycles = 2, cps = 0.5)`, and it plays. Every event of
every part matches the song that made the mix. `PatSongTranscriptionTest` checks this step by step,
part by part.

`patTranscribeSongWindows(audio, windowSeconds = 4.0)` transcribes each window on its own. When the
song changes, so does the code: a kick on every eighth turns `bd ~!7 bd ~ bd ~!5` into `[bd ~]*8`,
and an A minor pad turns the chord line into `[69,72,76]`. The windows are offline buffers, not a
microphone. Nothing here listens live yet.

### The easy case: a Field render through real Dirt samples

`pat-dirt-study.wav`, from the top of this page, is not a recording. It is a 7.5-second Field render
of drums only: twelve cycles of `{bd ~ sd ~, hh*8}` at 1.6 cps, played through real Dirt samples.
With no tempo given it reads 96 BPM, one cycle per beat. The hats fall on thirty-seconds, so the grid
has eight steps per beat. No bar holds a chord, so it reports no key. This box draws the first bar as
written above the same bar as heard.

```diffstatic_runner {data-lang=kotlin screenshot="assets/audio_render_analysis/song_real_dirt.png" capture="box" open-outputs="true" wait="2" padding="16" timeout="180" w="1000" h="700" embed=true name="song-real-dirt" alt="Kick, snare and hat lanes of the Dirt-sample render as written, above the same lanes as transcribed: kick and snare match, most hats are missing"}
import afield.audio.engine.WavFloatArrayLoader

val wav = WavFloatArrayLoader.loadWavToFloatArray("public/docs/assets/audio_render_analysis/pat-dirt-study.wav")
val song = patTranscribeSong(wav.samples, wav.sampleRate)

// One bar of 96 BPM is four cycles of the pattern, on thirty-two steps.
val written = [
    "kick" to pat("[bd ~ ~ ~ ~ ~ ~ ~]*4"),
    "snare" to pat("[~ ~ ~ ~ sd ~ ~ ~]*4"),
    "hat" to pat("hh*32"),
]
val lanes = written.flatMap { (name, p) -> [name to p, "→ heard" to song.part(name).pattern] }
showPatRollOf(
    *lanes.toTypedArray(),
    title = "pat-dirt-study.wav, written then heard",
    subtitle = song.describe().lines().first(),
    cycles = 1,
)
```

Kick and snare come back. Most hats do not: above 7 kHz this file is a continuous wash, with a peak
every 4 to 8 ms at a third to a half of the loudest. Most hats arrive with no rise to detect. Every
hat that is reported is real.

### A real track

"[hiphop1 85BPM C#min](https://freesound.org/people/Jghoffman418/sounds/710123/)" by
Jghoffman418 is licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). It is a
22.6-second hip-hop beat produced in FL Studio: drums, an 808 bass, piano chords and a xylophone
melody, stated as 85 BPM in C♯ minor. The copy here is the site's preview MP3, converted to 32 kHz
mono WAV.

<audio controls preload="metadata" src="assets/audio_render_analysis/freesound-710123-hiphop1-85bpm.wav"></audio>

Nothing here says where every hit falls, so only the stated facts can be checked:

- **Tempo:** 85.0 BPM with no hint, against the stated 85.
- **Key:** C♯ major, against the stated C♯ minor. The tonic is right and the mode is wrong. The
  bars alternate C♯m and C♯, and six of the eight read major.
- **Drums:** the snare is found on beats 2 and 4 from bar 5 on, and nowhere in the first four bars.
  Kicks and hats come out irregular, and nothing here can say whether they are right.
- **Bass:** C♯2 (37) and D2 (38) from bar 5. The 808's long tail is written as a few notes.

This box transcribes the track with its tempo given and draws all five parts across the eight bars:

```diffstatic_runner {data-lang=kotlin screenshot="assets/audio_render_analysis/song_real_track.png" capture="box" open-outputs="true" wait="2" padding="16" timeout="180" w="1000" h="700" embed=true name="song-real-track" alt="Kick, snare, hat, bass and chord lanes transcribed from an 85 BPM CC BY hip-hop beat over eight bars"}
import afield.audio.engine.WavFloatArrayLoader

val wav = WavFloatArrayLoader.loadWavToFloatArray(
    "public/docs/assets/audio_render_analysis/freesound-710123-hiphop1-85bpm.wav",
)
val song = patTranscribeSong(wav.samples, wav.sampleRate, bpm = 85.0)
showPatRollOf(
    *song.parts.map { it.name to it.pattern }.toTypedArray(),
    title = "hiphop1 85BPM C#min (Jghoffman418, CC BY 4.0), as heard",
    subtitle = song.describe().lines().first(),
    cycles = song.bars,
)
```

To compare by ear, open the
[pat_song_transcription](agent_transcripts.md#pat_song_transcription) starting point and run its
fourth box. It plays the track, then the transcription.

### What fails

| Material | Kick | Snare | Hat | Bass | Chords | Tempo, no hint |
| --- | --- | --- | --- | --- | --- | --- |
| Field voices, five parts (round trip above) | 1.00 | 1.00 | 1.00 | 1.00 | 1.00 | 120.0 of 120 |
| Field render through Dirt `bd`/`sd`/`hh` samples, synth bass and pad | 1.00 | 1.00 | 1.00 | 1.00 | 1.00 | — |
| `pat-dirt-study.wav`, a Field render through Dirt samples | 0.96 | 1.00 | recall 0.26 | — | — | 96.0 of 96 |
| CC BY hip-hop beat (no ground truth) | ? | ? | ? | ? | key C♯ major, stated C♯ minor | 85.0 of 85 |

Figures are note-level F with step-exact matching, where there is a score to match against.

- **Dense hats are missed**, as above. A shorter high-band window and percentile scaling were both
  tried, and both were worse.
- **The tempo comes from a grid fit.** Onsets come from the detector in `PatOnsetDetection.kt`, the
  one used for rendered patterns. Each candidate from 60 to 200 BPM is scored by how close the
  onsets land to its sixteenth grid, and the slowest that fits wins. A grid faster than 140 BPM is
  read as half the tempo with thirty-second steps. Pass `bpm =` when you know the tempo.
- **Bar 1 is wherever the grid starts.** Downbeats are not detected, so a transcription can begin
  on beat 3.
- **Mode is fragile.** The key profile gets the tonic and can miss major against minor.
- **A pitched snare body can read as a bass note.** Lead lines, swing and anything that is not a
  triad are not attempted.

Every one of these limits is also listed in `song.warnings`.

## See also

- [Beat and pitch analysis](audio_ai_analysis.md)
- [The audio visualizer](visualizers.md#recorded-audio-waveform-player-playhead-and-navigation)
- [Every sound path in Field](sound_paths.md)
