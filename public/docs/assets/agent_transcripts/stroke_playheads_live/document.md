# Field Document: stroke_playheads_live

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. live

<!-- field-box id="spl_live" index="0" -->

### Narrative

From `code`

The wave's playhead, looping on the audio thread; its height is its pitch.

```edn [field-box id="spl_live" role="properties"]
{"id" "spl_live" "index" 0 "name" "live" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "live" "_tombstone" false "frame" #afield/rect [20.0 500.0 190.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "spl_live_code_.kt" "lines" 13 "characters" 569 "sha256" "85720889ab42a57e7960bd57a58e2b8a700fea2683fed120b287446661faf132"}]}
```

```kotlin [field-property box="spl_live" name="code" path="spl_live_code_.kt"]
// The wave's playhead, looping on the audio thread; its height is its pitch.
val wave = StrokePlayheadsDocs.tracks(StrokePlayheadsDocs.readStrokes(thisBox)).first { it.name == "wave" }
val seq = StrokePlayheads([wave], MeetingRule.Crossing(windowBeats = 1.0))
val voice = wave.liveVoice(top = 40.0, bottom = 440.0, bpm = 120.0)
controlGroup {
    checkbox("redrawn") { on ->
        seq.restroke(
            "wave",
            if (on) StrokePlayheadsDocs.redrawnWave() else StrokePlayheadsDocs.strokes().getValue("wave"),
        )
    }
}
audio(voice, gain = 0.5f)
```

## 2. measured

<!-- field-box id="spl_measured" index="1" -->

### Narrative

From `code`

The same voice rendered block by block, redrawn at 4 s: pitch heard against pitch drawn.

```edn [field-box id="spl_measured" role="properties"]
{"id" "spl_measured" "index" 1 "name" "measured" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "measured" "_tombstone" false "frame" #afield/rect [300.0 500.0 190.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "spl_measured_code_.kt" "lines" 16 "characters" 546 "sha256" "a4108129c8f1f04b064880c2f97d17e71f438176eaecb69490c3df02ae9f189b"}]}
```

```kotlin [field-property box="spl_measured" name="code" path="spl_measured_code_.kt"]
// The same voice rendered block by block, redrawn at 4 s: pitch heard against pitch drawn.
val live = StrokePlayheadsDocs.liveRestroke()
showSignals(
    "heard" to live.heard,
    "drawn" to live.drawn,
    x = live.seconds,
    marks = ["restroke" to live.restrokeAt],
    title = "the live wave, redrawn at 4 s",
    xTitle = "seconds",
    yTitle = "MIDI pitch",
    channel = "heard",
)
println(
    "swaps %d, largest sample step %.4f (a sine's bound %.4f), rms %.3f"
        .format(live.swaps, live.maxJump, live.jumpBound, live.rms),
)
```

## 3. strokes

<!-- field-box id="spl_strokes" index="2" -->

### Narrative

From `code`

Three crossing strokes in a frame named "anima": wave, rise and arc.

```edn [field-box id="spl_strokes" role="properties"]
{"id" "spl_strokes" "index" 2 "name" "strokes" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "strokes" "_tombstone" false "frame" #afield/rect [20.0 40.0 190.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "spl_strokes_code_.kt" "lines" 3 "characters" 150 "sha256" "89ac0117698371668bd5dc5455bcac9b9462a2bd8e29afffda61bc6f2c1b419c"}]}
```

```kotlin [field-property box="spl_strokes" name="code" path="spl_strokes_code_.kt"]
// Three crossing strokes in a frame named "anima": wave, rise and arc.
notation { threeStrokes() }
println("${notation.strokes.size} strokes drawn")
```

