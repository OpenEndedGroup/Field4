# Field Document: busy_beaver

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. BB(2), BB(3), BB(4)

<!-- field-box id="bb_champions" index="0" -->

```edn [field-box id="bb_champions" role="properties"]
{"id" "bb_champions" "index" 0 "name" "BB(2), BB(3), BB(4)" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "BB(2), BB(3), BB(4)" "_tombstone" false "frame" #afield/rect [40.0 200.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bb_champions_code_.kt" "lines" 17 "characters" 470 "sha256" "33d819c08b56efae37670ae888418437a887e381444cc475b2b0a8ee9e470948"}]}
```

```kotlin [field-property box="bb_champions" name="code" path="bb_champions_code_.kt"]
import afield.simulation.machines.*

val champions = [BusyBeavers.bb2, BusyBeavers.bb3, BusyBeavers.bb4]
for (k in champions) {
    val r = runTuring(k.machine)
    println(k.notation + ": halts after " + r.steps + " steps with " + r.ones + " ones")
}

showImg(
    montage(
        champions.map { it.name to it.machine.spaceTimeImg(it.steps!!.toInt(), cellPixels = 8) },
        columns = 3,
        cellSide = 900,
        textScale = 3,
    ),
    maxSide = 1000,
)
```

## 2. BB(5), 47,176,870 steps

<!-- field-box id="bb_five" index="1" -->

```edn [field-box id="bb_five" role="properties"]
{"id" "bb_five" "index" 1 "name" "BB(5), 47,176,870 steps" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "BB(5), 47,176,870 steps" "_tombstone" false "frame" #afield/rect [40.0 360.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bb_five_code_.kt" "lines" 17 "characters" 545 "sha256" "2250ff1d8387b67695093627d08a46e462c7ebd823e2b2d5e0eda03c2954894e"}]}
```

```kotlin [field-property box="bb_five" name="code" path="bb_five_code_.kt"]
import afield.simulation.machines.*

val bb5 = BusyBeavers.bb5.machine
val fast = runTuringAccelerated(bb5, blockSize = 3)
println("macro run: " + fast.steps + " steps, " + fast.ones + " ones, in " + fast.macroSteps + " moves")

val history = spaceTimeHistory(bb5, 50_000_000, rows = 700, columns = 520)
showImg(
    montage(
        [
            "47,176,870 steps" to history.img,
            "26,528 macro moves" to macroHistory(bb5, blockSize = 3, rows = 700, columns = 520),
        ],
        columns = 2,
        cellSide = 700,
    ),
)
```

## 3. edit the table

<!-- field-box id="bb_edit" index="2" -->

```edn [field-box id="bb_edit" role="properties"]
{"id" "bb_edit" "index" 2 "name" "edit the table" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "edit the table" "_tombstone" false "frame" #afield/rect [40.0 520.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bb_edit_code_.kt" "lines" 26 "characters" 931 "sha256" "d89ec349eeb35cf3fb5f27755838780a34650aede63db939ab6b69ea90bc70c2"}]}
```

```kotlin [field-property box="bb_edit" name="code" path="bb_edit_code_.kt"]
import afield.simulation.machines.*

// Paste any machine in bbchallenge notation here, or edit a state's field below.
var machine = turingMachine("1RB1LB_1LA0LC_1RZ1LD_1RD0RA")

fun draw() {
    val r = runTuring(machine, 2000)
    val shown = minOf(r.steps, 300).toInt()
    val verdict =
        if (r.halted) "halts after " + r.steps + " steps with " + r.ones + " ones" else "still running after 2000 steps"
    showImg(machine.spaceTimeImg(shown, cellPixels = 6), caption = machine.notation + ": " + verdict)
}

controlGroup("Table") {
    for (s in 0 until machine.states) {
        val label = "" + ('A' + s)
        text(label, machine.transitionText(s, 0) + machine.transitionText(s, 1)) { v ->
            if (v.length == 6) {
                machine = machine.withTransition(s, 0, v.substring(0, 3)).withTransition(s, 1, v.substring(3))
                draw()
            }
        }
    }
}
displayOpen("Table")
draw()
```

