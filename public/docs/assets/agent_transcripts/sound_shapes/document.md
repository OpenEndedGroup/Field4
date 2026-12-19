# Field Document: sound_shapes

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 2 - a tabla stroke and a piano note

<!-- field-box id="sound_shapes_instruments" index="0" -->

```edn [field-box id="sound_shapes_instruments" role="properties"]
{"id" "sound_shapes_instruments" "index" 0 "name" "2 - a tabla stroke and a piano note" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - a tabla stroke and a piano note" "_tombstone" false "frame" #afield/rect [520.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "sound_shapes_instruments_code_.kt" "lines" 17 "characters" 841 "sha256" "bdd55b0731a32774ffea0c1a54a659f5ac3356f65e2d4dae0cbee0f12442395b"}]}
```

```kotlin [field-property box="sound_shapes_instruments" name="code" path="sound_shapes_instruments_code_.kt"]
import afield.audio.engine.WavFloatArrayLoader

fun shape(file: String, lag: Int, count: Int, channel: String) {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("public/docs/assets/$file")
    val sound = TopoSplats.takens(wav.samples, lag = lag, count = count, start = TopoSplats.loudest(wav.samples, count))
    val layout = TopoSplats.normalized(TopoSplats.pca(sound.high))
    val fit = TopoSplats.fit(sound.high, layout, TopoSplats.knn(sound.high, 6, window = 4), surface = 0.0, scale = 0.7)
    showImage(
        TopoSplats.render(TopoSplats.pack(fit, sound.t), sound.size, Vector3f(0f, 0f, 3.4f), 480, 400),
        480,
        400,
        channel = channel,
    )
}

shape("eigendrum/disk-syahi.wav", lag = 10, count = 3000, channel = "tabla")
shape("sound_piano/piano-close.wav", lag = 60, count = 3000, channel = "piano")
```

## 2. 1 - a drum stroke's shape (drag the lag)

<!-- field-box id="sound_shapes_lag" index="1" -->

```edn [field-box id="sound_shapes_lag" role="properties"]
{"id" "sound_shapes_lag" "index" 1 "name" "1 - a drum stroke's shape (drag the lag)" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - a drum stroke's shape (drag the lag)" "_tombstone" false "frame" #afield/rect [60.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "sound_shapes_lag_code_.kt" "lines" 21 "characters" 862 "sha256" "dbd6dfc86c373d76e390311c364b1f3279adeecb8186db33869b0a7bb77614b5"}]}
```

```kotlin [field-property box="sound_shapes_lag" name="code" path="sound_shapes_lag_code_.kt"]
import afield.audio.engine.WavFloatArrayLoader

// Point this at any .wav; the loudest 3000 samples are drawn.
val clip = "public/docs/assets/eigendrum/disk-syahi.wav"
val wav = WavFloatArrayLoader.loadWavToFloatArray(clip)
val count = 3000
val start = TopoSplats.loudest(wav.samples, count)

fun draw(lag: Int) {
    val sound = TopoSplats.takens(wav.samples, lag = lag, count = count, start = start)
    val layout = TopoSplats.normalized(TopoSplats.pca(sound.high))
    val fit = TopoSplats.fit(sound.high, layout, TopoSplats.knn(sound.high, 6, window = 4), surface = 0.0, scale = 0.7)
    showImage(
        TopoSplats.render(TopoSplats.pack(fit, sound.t), sound.size, Vector3f(0f, 0f, 3.4f), 720, 540),
        720,
        540,
        channel = "shape",
    )
}
slider("lag (samples)", 1.0, 48.0, 1.0, 10.0, channel = "lag") { draw(it.toInt()) }
draw(10)
```

