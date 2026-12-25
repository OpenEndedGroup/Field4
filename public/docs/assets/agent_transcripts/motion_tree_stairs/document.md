# Field Document: motion_tree_stairs

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 1 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Ballet Mécanique · missing poses

<!-- field-box id="motion_tree_stairs" index="0" -->

```edn [field-box id="motion_tree_stairs" role="properties"]
{"id" "motion_tree_stairs" "index" 0 "name" "Ballet Mécanique · missing poses" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Ballet Mécanique · missing poses" "_tombstone" false "frame" #afield/rect [60.0 60.0 380.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "motion_tree_stairs_code_.kt" "lines" 77 "characters" 2744 "sha256" "8628f2a0340bb75876e5b2f6a993ab5edf02005562159a145967e269b1caa4ff"}]}
```

```kotlin [field-property box="motion_tree_stairs" name="code" path="motion_tree_stairs_code_.kt"]
import afield.animation.mocap.*
import java.io.File

val poses =
    File("public/docs/assets/motion_recordings/stairs.txt").readLines().map { line ->
        line
            .split(" ")
            .filter { it != "-" }
            .associate {
                val (id, x, y) = it.split(",")
                id.toInt() to vec(x.toFloat(), y.toFloat(), 0)
            }
    }
val tree = MotionTree<Int>()
val inner = MotionTree<Long>()
val stepSeconds = 1.0 / 16
val replay = poses.map { pose ->
    val first = tree.update(pose, stepSeconds)
    first to inner.update(first, stepSeconds)
}

// Solve in recording order once. Scrubbing only reads snapshots.
var startTime = AnimationClock.nowSeconds()
var stopped = -1
var previous = -1
controlGroup(columns = 2) {
    slider("Frame · drag to pause", 1.0, replay.size.toDouble(), 1.0, 1.0) { stopped = it.toInt() - 1 }
    button("Play from here") {
        if (stopped >= 0) startTime = AnimationClock.nowSeconds() - stopped * stepSeconds
        stopped = -1
    }
}
loop {
    val elapsed = AnimationClock.nowSeconds() - startTime
    val index = if (stopped >= 0) stopped else (elapsed / stepSeconds).toInt() % replay.size
    if (index != previous) {
        previous = index
        val i = index
        val (body, child) = replay[i]
        val held = body.terminalIds.filterKeys { it !in poses[i] }.values.map { body.vertices.getValue(it) }
        fun place(path: FLine, offset: Int) = path.transform { vec(it.x - 244 + offset, 180 - it.y, 0) }
        three(width = 950, height = 500) {
            helpers(false)
            camera(yaw = 0.0, pitch = 0.0, distance = 3.0)
            fitTo(vec(-440, -218, -1), vec(440, 218, 1))
            lines(
                place(body.branches(), -220).apply {
                    color = vec(.9, .9, .9, 1)
                    thickness = 3.0
                },
            )
            lines(
                place(body.marks(5.0, held), -220).apply {
                    color = vec(1, .6, .2, 1)
                    thickness = 4.0
                },
            )
            lines(
                place(child.branches(), 220).apply {
                    color = vec(.45, .84, 1, 1)
                    thickness = 3.0
                },
            )
            lines(
                place(child.marks(3.0), 220).apply {
                    color = vec(1, 1, 1, 1)
                    thickness = 3.0
                },
            )
            label(vec(-220, -205, 0), "Body    " + poses[i].size + " seen    " + held.size + " predicted")
            label(vec(220, -205, 0), "Second tree")
            title("Ballet Mécanique   /   " + (i + 1) + " of " + replay.size)
        }
        displayOpen("main")
    }
    delay(12)
}
```

