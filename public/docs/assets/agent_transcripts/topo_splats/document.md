# Field Document: topo_splats

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 2 - Lorenz: trajectory against surface regime

<!-- field-box id="topo_splats_lorenz" index="0" -->

```edn [field-box id="topo_splats_lorenz" role="properties"]
{"id" "topo_splats_lorenz" "index" 0 "name" "2 - Lorenz: trajectory against surface regime" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - Lorenz: trajectory against surface regime" "_tombstone" false "frame" #afield/rect [520.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "topo_splats_lorenz_code_.kt" "lines" 9 "characters" 541 "sha256" "abb67582ea9c8f6d0c1769062d46c6de0b394167d21b3349568ddc051f969b4d"}]}
```

```kotlin [field-property box="topo_splats_lorenz" name="code" path="topo_splats_lorenz_code_.kt"]
val path = TopoSplats.lorenz(1500)
val layout = TopoSplats.pca(path.high)
val neighbours = TopoSplats.knn(path.high, 8)
val eye = Vector3f(0.3f, 0.6f, 4.2f)

val needles = TopoSplats.fit(path.high, layout, neighbours, surface = 0.0)
val discs = TopoSplats.fit(path.high, layout, neighbours, surface = 1.0)
showImage(TopoSplats.render(TopoSplats.pack(needles, path.t), path.size, eye), 420, 320, channel = "trajectory regime")
showImage(TopoSplats.render(TopoSplats.pack(discs, path.t), path.size, eye), 420, 320, channel = "surface regime")
```

## 2. 3 - metrics before and after

<!-- field-box id="topo_splats_metrics" index="1" -->

```edn [field-box id="topo_splats_metrics" role="properties"]
{"id" "topo_splats_metrics" "index" 1 "name" "3 - metrics before and after" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 - metrics before and after" "_tombstone" false "frame" #afield/rect [980.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "topo_splats_metrics_code_.kt" "lines" 13 "characters" 753 "sha256" "f8da45dc81296351d9538bfd62bd36a0d73b98ad3c1aeffbdeb7f72c1be2c747"}]}
```

```kotlin [field-property box="topo_splats_metrics" name="code" path="topo_splats_metrics_code_.kt"]
val rows =
    mutableListOf("| Data | Layout | Trustworthiness | Continuity | Stress-1 |", "| --- | --- | --- | --- | --- |")
for ((name, data) in ["Swiss roll" to TopoSplats.swissRoll(1000), "Lorenz" to TopoSplats.lorenz(1000)]) {
    val before = TopoSplats.jitteredPca(data, jitter = 0.08)
    val after = TopoSplats.fit(data.high, before, TopoSplats.knn(data.high, 12)).centres
    for ((label, layout) in ["PCA + jitter" to before, "after fit" to after]) {
        val t = TopoSplats.trustworthiness(data.high, layout, 12)
        val c = TopoSplats.continuity(data.high, layout, 12)
        val s = TopoSplats.stress1(data.high, layout)
        rows += "| $name | $label | ${t.f3} | ${c.f3} | ${s.f3} |"
    }
}
markdown(rows.joinToString("\n"))
```

## 3. 1 - Swiss roll: points and fitted splats

<!-- field-box id="topo_splats_roll" index="2" -->

```edn [field-box id="topo_splats_roll" role="properties"]
{"id" "topo_splats_roll" "index" 2 "name" "1 - Swiss roll: points and fitted splats" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - Swiss roll: points and fitted splats" "_tombstone" false "frame" #afield/rect [60.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "topo_splats_roll_code_.kt" "lines" 10 "characters" 600 "sha256" "ee2f38a19061a539348f77c503c20c3fea9ef713a6466e1005d71f0f21bf51f6"}]}
```

```kotlin [field-property box="topo_splats_roll" name="code" path="topo_splats_roll_code_.kt"]
val roll = TopoSplats.swissRoll(1500) // 1,500 samples in 10 dimensions
val layout = TopoSplats.jitteredPca(roll, jitter = 0.04)
val neighbours = TopoSplats.knn(roll.high, 12) // neighbours in the original space
val fit = TopoSplats.fit(roll.high, layout, neighbours, surface = 1.0, scale = 0.7)

val eye = Vector3f(0.6f, 2.0f, 3.6f)
val points = TopoSplats.render(TopoSplats.packPoints(layout, roll.t), roll.size, eye)
val splats = TopoSplats.render(TopoSplats.pack(fit, roll.t), roll.size, eye)
showImage(points, 420, 320, channel = "points")
showImage(splats, 420, 320, channel = "fitted splats")
```

## 4. 4 - regime slider

<!-- field-box id="topo_splats_regime" index="3" -->

```edn [field-box id="topo_splats_regime" role="properties"]
{"id" "topo_splats_regime" "index" 3 "name" "4 - regime slider" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "4 - regime slider" "_tombstone" false "frame" #afield/rect [1440.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "topo_splats_regime_code_.kt" "lines" 12 "characters" 564 "sha256" "5aa87988a319ee25245ffbc732c5e4c5998940ef0e64f995d5db465edffc4f91"}]}
```

```kotlin [field-property box="topo_splats_regime" name="code" path="topo_splats_regime_code_.kt"]
val path = TopoSplats.lorenz(1500)
val layout = TopoSplats.pca(path.high)
val neighbours = TopoSplats.knn(path.high, 8)
val eye = Vector3f(0.3f, 0.6f, 4.2f)

// 0 = trajectory (needles along the path), 1 = surface (discs in the local plane).
fun draw(surface: Double) {
    val fit = TopoSplats.fit(path.high, layout, neighbours, surface = surface)
    showImage(TopoSplats.render(TopoSplats.pack(fit, path.t), path.size, eye), 420, 320, channel = "splats")
}
slider("regime: trajectory to surface", 0.0, 1.0, 0.05, 0.0, channel = "regime") { draw(it) }
draw(0.0)
```

