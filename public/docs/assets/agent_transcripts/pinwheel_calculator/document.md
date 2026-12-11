# Field Document: pinwheel_calculator

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 79 x 123

<!-- field-box id="pinwheel_multiply" index="0" -->

```edn [field-box id="pinwheel_multiply" role="properties"]
{"id" "pinwheel_multiply" "index" 0 "name" "79 x 123" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "79 x 123" "_tombstone" false "frame" #afield/rect [40.0 360.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pinwheel_multiply_code_.kt" "lines" 16 "characters" 548 "sha256" "e23b02dd7fe47330aa310b5ed8815cf7c8ee05f32dc51e0bfcccc9efbe897133"}]}
```

```kotlin [field-property box="pinwheel_multiply" name="code" path="pinwheel_multiply_code_.kt"]
import afield.simulation.machines.*

val multiplicand = 79L
// Each pair shifts the carriage by this many columns, then turns the crank.
val shiftAndTurns = [0 to 3, 1 to 2, 1 to 1]

val calc = PinwheelCalculator()
calc.setInput(multiplicand)
val stages = shiftAndTurns.map { (shift, turns) ->
    calc.shiftCarriage(shift)
    calc.crank(turns)
    pinwheelDrawing(calc)
}

lines(pinwheelGrid(stages), w = 760.0, h = 160.0, fitToSize = true)
println("$multiplicand × ${calc.counterValue} = ${calc.accumulatorValue}, counter ${calc.counterValue}")
```

## 2. crank 9999 + 1

<!-- field-box id="pinwheel_crank" index="1" -->

```edn [field-box id="pinwheel_crank" role="properties"]
{"id" "pinwheel_crank" "index" 1 "name" "crank 9999 + 1" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "crank 9999 + 1" "_tombstone" false "frame" #afield/rect [40.0 200.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pinwheel_crank_code_.kt" "lines" 22 "characters" 579 "sha256" "a6ff53e66758101183ededbf68830e35923afbb387792be60bc020c04fc48bf2"}]}
```

```kotlin [field-property box="pinwheel_crank" name="code" path="pinwheel_crank_code_.kt"]
import afield.simulation.machines.*

var start = 9999L
var add = 1L

fun at(angle: Double): PinwheelCalculator {
    // Replay the turn up to this angle, so dragging back works too.
    val calc = PinwheelCalculator()
    calc.setAccumulator(start)
    calc.setInput(add)
    calc.beginTurn()
    calc.advanceTo(angle)
    return calc
}

fun draw(angle: Double) = lines(pinwheelDrawing(at(angle)), w = 640.0, h = 300.0, fitToSize = true)

controlGroup("Crank") {
    slider("crank angle", min = 0.0, max = 360.0, initialValue = 0.0) { draw(it) }
}
displayOpen("Crank")
draw(0.0)
```

