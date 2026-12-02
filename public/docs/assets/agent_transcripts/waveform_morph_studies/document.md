# Field Document: waveform_morph_studies

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 9 "persistentProperties" ["contents" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 04 Compare four blends

<!-- field-box id="stationary" index="0" -->

```edn [field-box id="stationary" role="properties"]
{"id" "stationary" "index" 0 "name" "04 Compare four blends" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "04 Compare four blends" "_tombstone" false "frame" #afield/rect [80.0 250.0 310.0 105.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "stationary_code_.kt" "lines" 7 "characters" 262 "sha256" "4233718ec74086e0763e5ea386574129a2742109ac316b40125fbea107b5a635"}]}
```

```kotlin [field-property box="stationary" name="code" path="stationary_code_.kt"]
import afield.examples.audio.WaveformMorphStudies

// Try audio, waveform, fourier or elastic.
val method = "elastic"
val rate = WaveformMorphStudies.sampleRate
val blend = WaveformMorphStudies.clip("04-$method")
displayAudioSamples(blend, rate, label = method)
```

## 2. 02 Change zero crossings

<!-- field-box id="topology" index="1" -->

```edn [field-box id="topology" role="properties"]
{"id" "topology" "index" 1 "name" "02 Change zero crossings" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "02 Change zero crossings" "_tombstone" false "frame" #afield/rect [440.0 80.0 310.0 105.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "topology_code_.kt" "lines" 15 "characters" 536 "sha256" "3595044e1bd817e2160c135de905fbc2218bdf5a0a0b01bc0bd17af953f6aaa3"}]}
```

```kotlin [field-property box="topology" name="code" path="topology_code_.kt"]
import afield.examples.audio.WaveformMorphStudies

val amount = 0.8
val rows = WaveformMorphStudies.topologyRows(101)
val phase = rows.first().indices.map { it.toDouble() / rows.first().size }
showSignals(
    "Start" to rows.first().toList(),
    "Blend" to rows[(100 * amount).toInt()].toList(),
    "End" to rows.last().toList(),
    x = phase,
    xTitle = "Phase (cycles)",
    channel = "Cycles",
)
val clip = WaveformMorphStudies.clip("02-topology")
displayAudioSamples(clip, WaveformMorphStudies.sampleRate, channel = "Listen")
```

## 3. 06 Align phrases

<!-- field-box id="timing" index="2" -->

```edn [field-box id="timing" role="properties"]
{"id" "timing" "index" 2 "name" "06 Align phrases" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "06 Align phrases" "_tombstone" false "frame" #afield/rect [800.0 250.0 310.0 105.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "timing_code_.kt" "lines" 14 "characters" 686 "sha256" "0473fe15a2b85778005a86de1c41eaa175dc0228090d7fa51728016ede677abf"}]}
```

```kotlin [field-property box="timing" name="code" path="timing_code_.kt"]
import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformMix
import afield.examples.audio.WaveformMorphStudies

// Set the radius to zero for proportionally scaled time.
val radius = 0.27
val fit = WaveformMorphStudies.longRegistration(radius)
val clocks = (0 until fit.timeRows).map(fit::sourceTimes)
val a = clocks.map { it[0] }
val b = clocks.map { it[1] }
showSignals("Clarinet clock" to b, x = a, xTitle = "Flute (s)", yTitle = "Clarinet (s)", channel = "Time")
val rate = WaveformMorphStudies.sampleRate
val morph = BakedWaveformMorph.bake(fit, WaveformMix.pair(0.5))
displayAudioSamples(morph.render(rate), rate, channel = "Listen")
```

## 4. 03 Reconstruct a flute phrase

<!-- field-box id="reconstruct" index="3" -->

```edn [field-box id="reconstruct" role="properties"]
{"id" "reconstruct" "index" 3 "name" "03 Reconstruct a flute phrase" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "03 Reconstruct a flute phrase" "_tombstone" false "frame" #afield/rect [800.0 80.0 310.0 105.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "reconstruct_code_.kt" "lines" 16 "characters" 666 "sha256" "7d0d7e8df2545caae4df4417bcbed06ff1d2f847a85cb1aff568596d7ee928d5"}]}
```

```kotlin [field-property box="reconstruct" name="code" path="reconstruct_code_.kt"]
import afield.audio.analysis.waveform.WaveformSurface
import afield.examples.audio.WaveformMorphStudies

val attackGain = 0f
val residualGain = 0f
val rate = WaveformMorphStudies.sampleRate
val original = WaveformMorphStudies.longSource(0)
val surface = WaveformSurface.analyze(original, rate, WaveformMorphStudies.analysis)
displayAudioSamples(original, rate, channel = "Original")
displayAudioSamples(surface.reconstruct(attackGain, residualGain), rate, channel = "Reconstructed")

val rows =
    List(144) { i ->
        surface.slice(i * surface.durationSeconds / 143).shape.toList()
    }
showHeatmap(rows, width = 640, height = 280, channel = "Cycle surface")
```

## 5. 07 Transfer a residual

<!-- field-box id="residual" index="4" -->

```edn [field-box id="residual" role="properties"]
{"id" "residual" "index" 4 "name" "07 Transfer a residual" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "07 Transfer a residual" "_tombstone" false "frame" #afield/rect [80.0 420.0 310.0 105.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "residual_code_.kt" "lines" 17 "characters" 927 "sha256" "c0060f56fb2a99e14b5e6f42b1c9df6c73c0821074a8f669a866a5e5da1f876f"}]}
```

```kotlin [field-property box="residual" name="code" path="residual_code_.kt"]
import afield.examples.audio.WaveformMorphStudies

val residualGain = 0.25
val whiten = true
val rate = WaveformMorphStudies.sampleRate
val donor = WaveformMorphStudies.surface("flute")
val attack = donor.attack()
val residual = donor.residual()
val dry = WaveformMorphStudies.surface("cello").periodic()
val carrier = SamplesSignal(FloatArray(dry.size) { attack[it] + residual[it] })
val signal = if (whiten) carrier / LpcWhiten(order = 20, frameSize = 512, hop = 128) else carrier
val remainder = renderSignalsOffline(dry.size.toDouble() / rate, signal, sampleRate = rate)[0]
val dryEnergy = dry.sumOf { it.toDouble() * it }
val residueEnergy = remainder.sumOf { it.toDouble() * it }
val gain = residualGain * sqrt(dryEnergy / residueEnergy.coerceAtLeast(1e-8))
val transferred = FloatArray(dry.size) { (dry[it] + gain * remainder[it]).toFloat() }
displayAudioSamples(transferred, rate, label = "Cello with flute remainder")
```

## 6. 01 Recover a phase map

<!-- field-box id="recovery" index="5" -->

```edn [field-box id="recovery" role="properties"]
{"id" "recovery" "index" 5 "name" "01 Recover a phase map" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "01 Recover a phase map" "_tombstone" false "frame" #afield/rect [80.0 80.0 310.0 105.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "recovery_code_.kt" "lines" 14 "characters" 513 "sha256" "503fe3c953f5bcfcf87aaa224d44f5fe087e932838927624514d8c25333d4840"}]}
```

```kotlin [field-property box="recovery" name="code" path="recovery_code_.kt"]
import afield.examples.audio.WaveformMorphStudies

val recovery = WaveformMorphStudies.syntheticRecovery()
val phase = (0..128).map { it / 128.0 }
val known = recovery.known.phaseMap()
val fitted = recovery.fitted.phaseMap()
showSignals(
    "Known" to phase.map { known.at(it) - it },
    "Fitted" to phase.map { fitted.at(it) - it },
    x = phase,
    xTitle = "Reference phase (cycles)",
    yTitle = "Displacement (cycles)",
)
println("Rotation RMSE: ${recovery.shiftError}, elastic: ${recovery.warpError}")
```

## 7. 09 Extrapolate shape and phase

<!-- field-box id="extrapolate" index="6" -->

```edn [field-box id="extrapolate" role="properties"]
{"id" "extrapolate" "index" 6 "name" "09 Extrapolate shape and phase" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "09 Extrapolate shape and phase" "_tombstone" false "frame" #afield/rect [800.0 420.0 310.0 105.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "extrapolate_code_.kt" "lines" 20 "characters" 703 "sha256" "eddd09f3cf9962a6ad996b628c3d018754037df9db57fca398f1364461f76740"}]}
```

```kotlin [field-property box="extrapolate" name="code" path="extrapolate_code_.kt"]
import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformMix
import afield.examples.audio.WaveformMorphStudies

val shape = 1.35
val phaseStretch = 1.7
val balance = doubleArrayOf(0.15, 0.85)
val fit = WaveformMorphStudies.instrumentPair("trumpet", "clarinet")
val weights = WaveformMix(
    shape = doubleArrayOf(1 - shape, shape),
    deformation = balance,
    pitch = balance,
    envelope = balance,
    time = balance,
    attack = balance,
    residual = balance,
    phaseStretch = phaseStretch,
)
val rate = WaveformMorphStudies.sampleRate
displayAudioSamples(BakedWaveformMorph.bake(fit, weights).render(rate), rate, label = "Extrapolated blend")
```

## 8. 05 Morph across instruments

<!-- field-box id="pairs" index="7" -->

```edn [field-box id="pairs" role="properties"]
{"id" "pairs" "index" 7 "name" "05 Morph across instruments" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "05 Morph across instruments" "_tombstone" false "frame" #afield/rect [440.0 250.0 310.0 105.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pairs_code_.kt" "lines" 12 "characters" 509 "sha256" "759b8f769c42efc1c9ceab28f7d57f1657ef03453fc12458a7eede9c6963b8ec"}]}
```

```kotlin [field-property box="pairs" name="code" path="pairs_code_.kt"]
import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformMix
import afield.examples.audio.WaveformMorphStudies

// Also try cello/voice and trumpet/clarinet.
val first = "flute"
val second = "cello"
val amount = 0.5
val fit = WaveformMorphStudies.instrumentPair(first, second)
val morph = BakedWaveformMorph.bake(fit, WaveformMix.pair(amount))
val rate = WaveformMorphStudies.sampleRate
displayAudioSamples(morph.render(rate), rate, label = "$first and $second")
```

## 9. 08 Four-way XY morph

<!-- field-box id="live" index="8" -->

```edn [field-box id="live" role="properties"]
{"id" "live" "index" 8 "name" "08 Four-way XY morph" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "08 Four-way XY morph" "_tombstone" false "frame" #afield/rect [440.0 420.0 310.0 105.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "live_code_.kt" "lines" 22 "characters" 704 "sha256" "cbcf12ee0a4595774be021470804af178fc1a2b945e884a8e5e002afc0fc9405"}]}
```

```kotlin [field-property box="live" name="code" path="live_code_.kt"]
import afield.examples.audio.WaveformMorphStudies

val live = false
val baseHz = 261.626
if (live) {
    val x = Param(0.5f)
    val y = Param(0.5f)
    controlGroup("performance") {
        vec2Control(
            "Source position",
            hoverText = "Upper left flute, upper right cello. Lower left trumpet, lower right clarinet.",
        ) {
            x.base = 0.5f + 0.5f * it.x
            y.base = 0.5f - 0.5f * it.y
        }
    }
    val note = WaveformMorphStudies.fourWayGrid.voice(x, y, baseHz)
    audio(note, gain = 0.8f)
} else {
    val swept = WaveformMorphStudies.clip("08-four-way")
    displayAudioSamples(swept, WaveformMorphStudies.sampleRate, label = "Four-way sweep")
}
```

