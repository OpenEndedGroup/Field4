# Field Document: topo_splats

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 2 - crossings: needles without the time window

<!-- field-box id="topo_splats_crossings" index="0" -->

```edn [field-box id="topo_splats_crossings" role="properties"]
{"id" "topo_splats_crossings" "index" 0 "name" "2 - crossings: needles without the time window" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - crossings: needles without the time window" "_tombstone" false "frame" #afield/rect [520.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "topo_splats_crossings_code_.kt" "lines" 10 "characters" 432 "sha256" "2c540affb7b3952db2ebc611516f560e5e8a127cd2a7036c6fb2c500b9a7dedd"}]}
```

```kotlin [field-property box="topo_splats_crossings" name="code" path="topo_splats_crossings_code_.kt"]
val path = TopoSplats.lorenz()
val layout = TopoSplats.normalized(TopoSplats.pca(path.high))
val spatial = TopoSplats.knn(path.high, 6) // nearest in space only, no time window
val crossed = TopoSplats.fit(path.high, layout, spatial, surface = 0.0, scale = 0.7)
showImage(
    TopoSplats.render(TopoSplats.pack(crossed, path.t), path.size, Vector3f(0f, 0f, 3.4f), 720, 540),
    720,
    540,
    channel = "needles, space only",
)
```

## 2. 1 - the butterfly, tube to sheet (drag the slider)

<!-- field-box id="topo_splats_butterfly" index="1" -->

```edn [field-box id="topo_splats_butterfly" role="properties"]
{"id" "topo_splats_butterfly" "index" 1 "name" "1 - the butterfly, tube to sheet (drag the slider)" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - the butterfly, tube to sheet (drag the slider)" "_tombstone" false "frame" #afield/rect [60.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "topo_splats_butterfly_code_.kt" "lines" 17 "characters" 676 "sha256" "fec9bd0811ed31f7c1d89eda9b24ac49325d933e5d740b88f7da7ea3c4f657b3"}]}
```

```kotlin [field-property box="topo_splats_butterfly" name="code" path="topo_splats_butterfly_code_.kt"]
val path = TopoSplats.lorenz() // about 30 loops, lifted into 10 dimensions
val layout = TopoSplats.normalized(TopoSplats.pca(path.high))
// Neighbours must be close in space and within 4 samples in time.
val neighbours = TopoSplats.knn(path.high, 6, window = 4)
val eye = Vector3f(0f, 0f, 3.4f)

fun draw(surface: Double) {
    val fit = TopoSplats.fit(path.high, layout, neighbours, surface = surface, scale = 0.7)
    showImage(
        TopoSplats.render(TopoSplats.pack(fit, path.t), path.size, eye, 720, 540),
        720,
        540,
        channel = "butterfly",
    )
}
slider("regime: tube to sheet", 0.0, 1.0, 0.05, 0.0, channel = "regime") { draw(it) }
draw(0.0)
```

## 3. 3 - a t-SNE Swiss roll as dots and as splats

<!-- field-box id="topo_splats_roll" index="2" -->

```edn [field-box id="topo_splats_roll" role="properties"]
{"id" "topo_splats_roll" "index" 2 "name" "3 - a t-SNE Swiss roll as dots and as splats" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 - a t-SNE Swiss roll as dots and as splats" "_tombstone" false "frame" #afield/rect [980.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "topo_splats_roll_code_.kt" "lines" 7 "characters" 473 "sha256" "c9398a090acb33946875498c96c5223e17218dca06e0b68a7d95d25fab542072"}]}
```

```kotlin [field-property box="topo_splats_roll" name="code" path="topo_splats_roll_code_.kt"]
val roll = TopoSplats.swissRoll(1500)
val layout = TopoSplats.tsne(roll) // Smile's exact t-SNE, into 3D
val fit = TopoSplats.fit(roll.high, layout, TopoSplats.knn(roll.high, 12), surface = 1.0, scale = 0.7)

val eye = Vector3f(0f, 0f, 3f)
showImage(TopoSplats.render(TopoSplats.packPoints(layout, roll.t), roll.size, eye), 420, 320, channel = "t-SNE as dots")
showImage(TopoSplats.render(TopoSplats.pack(fit, roll.t), roll.size, eye), 420, 320, channel = "fitted splats")
```

