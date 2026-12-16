# Field Document: gpu_reaction_diffusion

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 5 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="rd_renderer" index="0" -->

```edn [field-box id="rd_renderer" role="properties"]
{"id" "rd_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["rd_rule" "rd_gallery"] "properties" {"children" #{#afield/box "rd_rule" #afield/box "rd_gallery"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rd_renderer_code_.kt" "lines" 11 "characters" 296 "sha256" "7a0930c551c283f97d1451e3bc552874a4fff48bb6d8191241d1be204437145b"}]}
```

```kotlin [field-property box="rd_renderer" name="code" path="rd_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
Options.profiling = false
once.renderer {
    window = Window("Reaction-diffusion", initialDimensions = Rect(80.0, 80.0, 960.0, 640.0))
    Renderer(window)
}
start(renderer::run)
```

## 2. a rule, with sliders and a brush

<!-- field-box id="rd_rule" index="1" -->

### Narrative

From `code`

One rule from the GPU reaction-diffusion catalogue. Change the first line to another:
RD_GRAY_SCOTT, RD_BRUSSELATOR, RD_BARKLEY, RD_SCHNAKENBERG, RD_GIERER_MEINHARDT,
RD_FITZHUGH_NAGUMO or RD_GINZBURG_LANDAU. Hold the left button over the window to stamp.

```edn [field-box id="rd_rule" role="properties"]
{"id" "rd_rule" "index" 1 "name" "a rule, with sliders and a brush" "parents" ["root" "rd_renderer"] "children" ["rd_measure" "rd_search"] "properties" {"children" #{#afield/box "rd_measure" #afield/box "rd_search"} "parents" #{#afield/box "root" #afield/box "rd_renderer"} "name" "a rule, with sliders and a brush" "_tombstone" false "frame" #afield/rect [40.0 200.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rd_rule_code_.kt" "lines" 15 "characters" 630 "sha256" "cea2b525504c4d01d8f3e0a4f714cd21ef237ddc02cc5a95f825d93b2ee2a9bd"}]}
```

```kotlin [field-property box="rd_rule" name="code" path="rd_rule_code_.kt"]
/*
One rule from the GPU reaction-diffusion catalogue. Change the first line to another:
RD_GRAY_SCOTT, RD_BRUSSELATOR, RD_BARKLEY, RD_SCHNAKENBERG, RD_GIERER_MEINHARDT,
RD_FITZHUGH_NAGUMO or RD_GINZBURG_LANDAU. Hold the left button over the window to stamp.
*/
val rule = RD_GRAY_SCOTT

rdClear()
val rd = ReactionDiffusionGpu(rule, width = 384, height = 256)
rd.autoSubsteps = true // as many steps a frame as keep the frame rate up
rd.installInto()
rd.followPointer()
rdControls(rd)
prop<ReactionDiffusionGpu>(rdEngine) = rd
println(rule.name + ", parameters " + rule.params.map { it.name } + ", presets " + rule.presets.keys)
```

## 3. read it back and measure

<!-- field-box id="rd_measure" index="2" -->

### Narrative

From `code`

pauses the GPU for a few frames, reads the state and measures the rule's primary field;
inside frames { } so the renderer keeps running while this waits for it

```edn [field-box id="rd_measure" role="properties"]
{"id" "rd_measure" "index" 2 "name" "read it back and measure" "parents" ["root" "rd_rule"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "rd_rule"} "name" "read it back and measure" "_tombstone" false "frame" #afield/rect [40.0 360.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rd_measure_code_.kt" "lines" 7 "characters" 358 "sha256" "9dd772ebf35f02f313c2f18ec22e026cc8acddab012145c1f189615a234206e0"}]}
```

```kotlin [field-property box="rd_measure" name="code" path="rd_measure_code_.kt"]
// pauses the GPU for a few frames, reads the state and measures the rule's primary field;
// inside frames { } so the renderer keeps running while this waits for it
frames {
    val s = snapshot(rdEngine)
    println(s.toString() + ", " + rdEngine.substeps + " steps a frame: " + s.morphology())
    showImg(s.field().colormap("magma").upscaleNearest(2))
}
```

## 4. search the parameters

<!-- field-box id="rd_search" index="3" -->

### Narrative

From `code`

Random search over the rule's first two parameters: each sample restarts the rule, lets the
GPU take 3000 steps, reads it back and scores it from morphology(). Blank, saturated and
exploded fields score zero. The engine is left on the best sample.

```edn [field-box id="rd_search" role="properties"]
{"id" "rd_search" "index" 3 "name" "search the parameters" "parents" ["root" "rd_rule"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "rd_rule"} "name" "search the parameters" "_tombstone" false "frame" #afield/rect [380.0 360.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rd_search_code_.kt" "lines" 16 "characters" 651 "sha256" "4ac32381f2b4607527ffe9f0b193c05497152b1ad3470cd178452c003456e06c"}]}
```

```kotlin [field-property box="rd_search" name="code" path="rd_search_code_.kt"]
/*
Random search over the rule's first two parameters: each sample restarts the rule, lets the
GPU take 3000 steps, reads it back and scores it from morphology(). Blank, saturated and
exploded fields score zero. The engine is left on the best sample.
*/
val vary = rdEngine.rule.params.take(2).map { it.name }
frames {
    val results = rdSearch(rdEngine, samples = 12, steps = 3000, vary = vary) { n, r -> println("" + n + ": " + r) }
    showImg(
        montage(
            results.take(8).map { r -> ("score " + r.score.f2) to r.field.colormap("magma").upscaleNearest(1) },
            columns = 4,
            cellSide = 200,
        ),
    )
}
```

## 5. or: the whole catalogue at once

<!-- field-box id="rd_gallery" index="4" -->

### Narrative

From `code`

every rule, one tile each; this replaces the single rule above (run that box to go back)

```edn [field-box id="rd_gallery" role="properties"]
{"id" "rd_gallery" "index" 4 "name" "or: the whole catalogue at once" "parents" ["root" "rd_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "rd_renderer"} "name" "or: the whole catalogue at once" "_tombstone" false "frame" #afield/rect [380.0 200.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rd_gallery_code_.kt" "lines" 4 "characters" 192 "sha256" "050d1ba6805e0ecb497ae684a41aedd4c6b7233c79de1d214bb6fa6c38bdbd62"}]}
```

```kotlin [field-property box="rd_gallery" name="code" path="rd_gallery_code_.kt"]
// every rule, one tile each; this replaces the single rule above (run that box to go back)
rdClear()
val engines = rdGallery(columns = 4, substeps = 48)
println(engines.map { it.rule.name })
```

