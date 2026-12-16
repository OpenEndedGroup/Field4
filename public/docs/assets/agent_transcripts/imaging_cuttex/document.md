# Field Document: imaging_cuttex

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. CutTex — 128 kernels with and without cuts

<!-- field-box id="cuttex_compare" index="0" -->

```edn [field-box id="cuttex_compare" role="properties"]
{"id" "cuttex_compare" "index" 0 "name" "CutTex — 128 kernels with and without cuts" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "CutTex — 128 kernels with and without cuts" "_tombstone" false "frame" #afield/rect [80.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "cuttex_compare_code_.kt" "lines" 24 "characters" 866 "sha256" "9d92cb828efe49d7b4da0c60e248285f57ca8148335ac06a239688a3419ff6bd"}]}
```

```kotlin [field-property box="cuttex_compare" name="code" path="cuttex_compare_code_.kt"]
val card = cutTexTestCard(64, 64) // barcode, square, disc and a diagonal, 64x64
val opts = CutTexOptions(kernels = 128, iterations = 600)

val plain = card.fitCutTex(opts.copy(cuts = false))
val cut = card.fitCutTex(opts)

showImgGrid(
    "the reference" to cutTexTestCard(256, 256),
    "no cuts ${plain.render().psnr(card).f1} dB" to plain.render(4.0),
    "cuts ${cut.render().psnr(card).f1} dB" to cut.render(4.0),
    "kernels and cuts" to cut.render().drawFLines(cut.kernelFLines(), scale = 4.0, thickness = 1.0),
    columns = 2,
    cellSide = 300,
)
showSignals(
    "no cuts" to plain.losses,
    "cuts" to cut.losses,
    channel = "loss",
    title = "squared error per Adam step",
    xTitle = "step",
    width = 600,
    height = 260,
)
println("edge band: no cuts ${plain.render().edgePsnr(card).f1} dB, cuts ${cut.render().edgePsnr(card).f1} dB")
```

## 2. CutTex — watch the cuts find the edges

<!-- field-box id="cuttex_live" index="1" -->

```edn [field-box id="cuttex_live" role="properties"]
{"id" "cuttex_live" "index" 1 "name" "CutTex — watch the cuts find the edges" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "CutTex — watch the cuts find the edges" "_tombstone" false "frame" #afield/rect [700.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "cuttex_live_code_.kt" "lines" 12 "characters" 456 "sha256" "6c804dad1ebbce534e593c735854e2fd9083f7f3b4df29792eccb4bbe1ee3346"}]}
```

```kotlin [field-property box="cuttex_live" name="code" path="cuttex_live_code_.kt"]
val card = cutTexTestCard(64, 64)
card.fitCutTex(CutTexOptions(kernels = 128, iterations = 600)) { step, fit ->
    if (step % 25 == 0 || step == fit.options.iterations - 1) {
        showImgGrid(
            "step $step: ${fit.render().psnr(card).f1} dB" to fit.render(4.0),
            "kernels" to fit.render().drawFLines(fit.kernelFLines(), scale = 4.0, thickness = 1.0),
            columns = 2,
            cellSide = 300,
        )
    }
    true
}
```

