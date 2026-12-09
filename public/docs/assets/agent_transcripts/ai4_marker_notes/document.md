# Field Document: ai4_marker_notes

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Wave markers · run me

<!-- field-box id="ai4_marker_wave" index="0" -->

```edn [field-box id="ai4_marker_wave" role="properties"]
{"id" "ai4_marker_wave" "index" 0 "name" "Wave markers · run me" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Wave markers · run me" "_tombstone" false "frame" #afield/rect [80.0 80.0 300.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ai4_marker_wave_code_.kt" "lines" 14 "characters" 319 "sha256" "8d1a7bf92a926c60c9603d7fed42e286ff90e4286312ffa37bc9a6c24dfc0672"}]}
```

```kotlin [field-property box="ai4_marker_wave" name="code" path="ai4_marker_wave_code_.kt"]
var t = 0.0
var step = 0
val steps = __m("steps").bop("x . x x . x . .")
loop {
    __m("lfo").sparkline(sin(t) + 0.3 * sin(3.1 * t))
    __m("spread").histogram(sin(t) * sin(t))
    if (step % 10 == 0) {
        steps.clear()
        steps.bop((step / 10) % steps.s.length)
    }
    t += 0.1
    step++
    frame()
}
```

## 2. What AI4 hears

<!-- field-box id="ai4_marker_heard" index="1" -->

```edn [field-box id="ai4_marker_heard" role="properties"]
{"id" "ai4_marker_heard" "index" 1 "name" "What AI4 hears" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "What AI4 hears" "_tombstone" false "frame" #afield/rect [80.0 200.0 300.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ai4_marker_heard_code_.kt" "lines" 1 "characters" 32 "sha256" "ffb2a0aadb2dcf5a60b451b30c7f462c220ced76bf01b25ef0c2009490f41a60"}]}
```

```kotlin [field-property box="ai4_marker_heard" name="code" path="ai4_marker_heard_code_.kt"]
println(agentOutputAreaLines())
```

