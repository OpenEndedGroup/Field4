# Field Document: flag_complex_explorer

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 2 - Contractible but stuck

<!-- field-box id="flag_g14" index="0" -->

```edn [field-box id="flag_g14" role="properties"]
{"id" "flag_g14" "index" 0 "name" "2 - Contractible but stuck" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - Contractible but stuck" "_tombstone" false "frame" #afield/rect [560.0 60.0 420.0 120.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "flag_g14_code_.kt" "lines" 18 "characters" 732 "sha256" "e86b770f87ca93af074ca986f4f2ca8250dafcce4096ef935615dc86f3b4afb4"}]}
```

```kotlin [field-property box="flag_g14" name="code" path="flag_g14_code_.kt"]
import afield.geometry.topology.flag.*

// G14a and G14a + edge 0-1, from Table 1 of arXiv:2611.37649 (CC BY 4.0).
val g = FlagExamples.g14a
val plus = FlagExamples.g14aPlus
val at = circleLayout(g, 100.0, 100.0, 80.0)
val black = Img(200, 200, 3, FloatArray(200 * 200 * 3))
showImgGrid(
    "G14a: Betti F2 ${g.homology(2)}, ${FlagReducer.candidates(g).size} deletions possible" to
        black.drawFLines(g.toFLines(at, pointSize = 7.0), scale = 2.0),
    "plus edge 0-1: ${FlagReducer.reduce(plus).steps.size} steps to a point" to
        black.drawFLines(
            plus.toFLines(at, highlight = plus.edgeLink(0, 1), mark = [0, 1], pointSize = 7.0),
            scale = 2.0,
        ),
    columns = 2,
    cellSide = 420,
)
```

## 2. 1 - Reducing a graph step by step

<!-- field-box id="flag_steps" index="1" -->

```edn [field-box id="flag_steps" role="properties"]
{"id" "flag_steps" "index" 1 "name" "1 - Reducing a graph step by step" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - Reducing a graph step by step" "_tombstone" false "frame" #afield/rect [60.0 60.0 420.0 120.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "flag_steps_code_.kt" "lines" 34 "characters" 1465 "sha256" "902df0ad8fbb1c76e136e6a1449b458b6975019e799bc4991ef1fc0f79a1f6db"}]}
```

```kotlin [field-property box="flag_steps" name="code" path="flag_steps_code_.kt"]
import afield.geometry.topology.flag.*

// A wheel: hub 6 joined to a rim of six; then 7 joined to rim vertices 0 and 1, and 8 to 1 and 7.
val rim = (0 until 6).map { it to (it + 1) % 6 } + (0 until 6).map { it to 6 }
val graph = FlagGraph.of(9, rim + listOf(0 to 7, 1 to 7, 1 to 8, 7 to 8))
val trace = FlagReducer.reduce(graph)
val positions =
    circleLayout(FlagGraph.cycle(6), 100.0, 100.0, 60.0) +
        mapOf(6 to doubleArrayOf(100.0, 100.0), 7 to doubleArrayOf(170.0, 25.0), 8 to doubleArrayOf(185.0, 85.0))
val black = Img(200, 200, 3, FloatArray(200 * 200 * 3))

fun show(i: Int) {
    val panel = if (i < trace.steps.size) {
        val s = trace.steps[i]
        "step ${i + 1}: " +
            (if (s.vertex != null) "vertex ${s.vertex}" else "edge ${s.edge!!.first}-${s.edge!!.second}") to
            black.drawFLines(
                s.before.toFLines(
                    positions,
                    highlight = s.link,
                    mark = listOfNotNull(s.vertex) + (s.edge?.toList() ?: emptyList()),
                ),
                scale = 2.0,
            )
    } else {
            "done: ${trace.end.vertices.size} vertex left" to
                black.drawFLines(trace.end.toFLines(positions), scale = 2.0)
        }
    showImgGrid(panel, columns = 1, cellSide = 420)
}
controlGroup("reduction") {
    slider("step", min = 0.0, max = trace.steps.size.toDouble(), step = 1.0, initialValue = 0.0) { show(it.toInt()) }
}
show(0)
```

