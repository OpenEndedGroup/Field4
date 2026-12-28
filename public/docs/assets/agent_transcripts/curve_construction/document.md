# Field Document: curve_construction

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Presentation

<!-- field-box id="cc_slide" index="0" -->

```edn [field-box id="cc_slide" role="properties"]
{"id" "cc_slide" "index" 0 "name" "Presentation" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Presentation" "_tombstone" false "frame" #afield/rect [1030.0 20.0 220.0 70.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "cc_slide_code_.kt" "lines" 11 "characters" 396 "sha256" "e4d67a0c6da85666ec79397e08540315d5e2e67186db8e326c47437d6089ea19"}]}
```

```kotlin [field-property box="cc_slide" name="code" path="cc_slide_code_.kt"]
presentation(title = "How many curves?") {
    step("The first cut") {
        audience {
            figureBeside("Construction", "figure") {
                +"## Where would you cut?".md
                +"Move **Depth** back to zero, then add one level at a time. Watch the turns where the white lines give way to orange arcs."
                    .md
            }
        }
    }
}.present()
```

## 2. Construction

<!-- field-box id="cc_drawing" index="1" -->

```edn [field-box id="cc_drawing" role="properties"]
{"id" "cc_drawing" "index" 1 "name" "Construction" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Construction" "_tombstone" false "frame" #afield/rect [20.0 20.0 220.0 70.0] "autorun" true} "blockProperties" [{"name" "code" "language" "kotlin" "path" "cc_drawing_code_.kt" "lines" 5 "characters" 148 "sha256" "df5f3c4448c27e41d3689cbafe13d5ef1d06ed7a9353f5cf2b3ce6ef0b2bc458"}]}
```

```kotlin [field-property box="cc_drawing" name="code" path="cc_drawing_code_.kt"]
import afield.geometry.path.curveConstructionFigure
import afield.ui.output.showFigure

val drawing = curveConstructionFigure()
showFigure(drawing)
```

## 3. Refinement

<!-- field-box id="cc_refine" index="2" -->

```edn [field-box id="cc_refine" role="properties"]
{"id" "cc_refine" "index" 2 "name" "Refinement" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Refinement" "_tombstone" false "frame" #afield/rect [20.0 830.0 220.0 70.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "cc_refine_code_.kt" "lines" 36 "characters" 1145 "sha256" "ac3c3c2d7a48f9efd6eb35a9e215e08cd25ff3063d606331ba86f1a871404881"}]}
```

```kotlin [field-property box="cc_refine" name="code" path="cc_refine_code_.kt"]
import afield.geometry.path.*

// The same 361 samples as Stroke. Compare Depth 2 with Depth 3.
val ink =
    (0..360).map { i ->
        val t = i / 360.0
        val y = 32 * StrictMath.sin(10 * t) + 12 * StrictMath.sin(27 * t) + 2 * StrictMath.sin(91 * t)
        vec(i, y, 0)
    }
val drawingTree = ink.fitCurveTree(CurveFit(1.5))
val change = drawingTree.refinement(2)
val bands = change.shapes().onEach {
    it.filled = true
    it.stroked = false
    it.color = vec(0.4, 0.7, 1, 0.4)
}
val edges = change.blend(0.0).apply { color = vec(0.6, 0.8, 1, 0.7) }
val marks =
    change.coarse.errors(96).map { e ->
        fline {
            moveTo(e.approximation)
            lineTo(e.source)
            color = if ((e.lateral ?: 0.0) > 0) vec(1, 0.6, 0.2, 0.8) else vec(0.5, 0.8, 1, 0.8)
        }
    }
fun redraw(amount: Double) {
    val stroke = change.blend(amount).apply {
        color = vec(1, 1, 1, 1)
        thickness = 1.8
    }
    lines(bands + edges + marks + stroke, w = 720.0, h = 250.0, fitToSize = true)
}
redraw(1.0)
controlGroup {
    slider("refinement", -1.0, 2.0, step = 0.01, initialValue = 1.0) { redraw(it) }
}
```

