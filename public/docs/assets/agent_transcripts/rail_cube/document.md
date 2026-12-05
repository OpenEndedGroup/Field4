# Field Document: rail_cube

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. rail cube search

<!-- field-box id="rail_search" index="0" -->

```edn [field-box id="rail_search" role="properties"]
{"id" "rail_search" "index" 0 "name" "rail cube search" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "rail cube search" "_tombstone" false "frame" #afield/rect [40.0 1560.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rail_search_code_.kt" "lines" 34 "characters" 1136 "sha256" "d2d24201a20c6b2a53e93f157a24c48e9cc0fc01d4e29eeeb054ba868ad52a82"}]}
```

```kotlin [field-property box="rail_search" name="code" path="rail_search_code_.kt"]
import afield.geometry.railcube.*

// Every layout of 8 straights, 3 left, 3 right, 4 inside and 2 outside curves and the cross.
val search = RailCubeSearch(RailInventory(8, 3, 3, 4, 2), keep = 64)

fun draw() {
    val partial = RailLayout.parse(search.currentRoute())
    val latest = search.solutions.lastOrNull()?.let { RailLayout.parse(it.route) }
    three(name = "rail-search", width = 900, height = 440) {
        columns(2)
        panel(
            title = "searching: ${partial.letters}",
            caption = "%,d blocks tried".format(search.nodes),
            camera = RailCubeDrawing.camera(),
        )
        railLayout(partial, closeCalls = false, panel = 0)
        panel(
            title = "layouts found: ${search.solutionCount}",
            caption = latest?.letters ?: "none yet",
            camera = RailCubeDrawing.camera(),
        )
        if (latest != null) railLayout(latest, panel = 1)
    }
}

var k = 0
frames {
    while (search.step(400_000)) {
        if (k++ % 15 == 0) draw()
        frame()
    }
    draw()
    println("${search.solutionCount} layouts in ${search.nodes} blocks tried")
}
```

## 2. rail cube trefoil

<!-- field-box id="rail_trefoil" index="1" -->

```edn [field-box id="rail_trefoil" role="properties"]
{"id" "rail_trefoil" "index" 1 "name" "rail cube trefoil" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "rail cube trefoil" "_tombstone" false "frame" #afield/rect [40.0 200.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rail_trefoil_code_.kt" "lines" 30 "characters" 797 "sha256" "7304e76e0f45aa0a275ca0f66dde55346db0bc874a2519c93c6d9044a39424c5"}]}
```

```kotlin [field-property box="rail_trefoil" name="code" path="rail_trefoil_code_.kt"]
import afield.geometry.railcube.*

val layout = RailLayout.parse(RailCube.TREFOIL_47)
val metrics = layout.metrics()
var placed = layout.placed.size

fun draw() {
    three(name = "rail-trefoil", width = 760, height = 520) {
        railLayout(layout, upTo = placed)
        railCamera()
        title(layout.letters.take(placed))
        caption(if (placed == layout.placed.size) "$metrics" else "$placed of ${layout.placed.size} blocks")
    }
}

controlGroup("Rail Cube") {
    slider(
        "blocks placed",
        min = 1.0,
        max = layout.placed.size.toDouble(),
        step = 1.0,
        initialValue = placed.toDouble(),
    ) {
        placed = it.toInt()
        draw()
    }
}
draw()
println(metrics)
println("Alexander polynomial, lowest power first: ${metrics.alexander}")
```

