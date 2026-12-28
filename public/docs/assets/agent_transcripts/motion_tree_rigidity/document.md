# Field Document: motion_tree_rigidity

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 1 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. CMU · how rigid is a branch?

<!-- field-box id="motion_tree_rigidity" index="0" -->

```edn [field-box id="motion_tree_rigidity" role="properties"]
{"id" "motion_tree_rigidity" "index" 0 "name" "CMU · how rigid is a branch?" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "CMU · how rigid is a branch?" "_tombstone" false "frame" #afield/rect [60.0 60.0 380.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "motion_tree_rigidity_code_.kt" "lines" 96 "characters" 3661 "sha256" "a5676d25e525af0960538dcd057bae45495f1d5ff06acfa5971afb51503b6b4b"}]}
```

```kotlin [field-property box="motion_tree_rigidity" name="code" path="motion_tree_rigidity_code_.kt"]
import afield.animation.mocap.*
import afield.io.mocap.Bvh

val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/05_02.bvh.gz")
val leaves = dance.joints.filter { j -> j.parent < 0 || j.offset.any { it != 0.0 } }.map { it.name }.toSet()
val soft = MotionTreeConfig(attack = .035, rigidity = 0.0)
val rigid = soft.copy(rigidity = 1.0)
val left = MotionTree<String>(soft)
val leftInner = MotionTree<Long>(soft.copy(response = .048))
val right = MotionTree<String>(rigid)
val rightInner = MotionTree<Long>(rigid.copy(response = .048))

// Project all three figures from the same direction before separating them.
fun front(line: FLine, offset: Double) = line.transform { vec(it.x * cos(.35) + it.z * sin(.35) + offset, it.y, 0) }

val stepSeconds = 5 * dance.frameTime
val replay =
    (dance.restPoseFrames until dance.frameCount step 5).map { i ->
        val pose = dance.trackedPoints(i, scale = .056, center = true)
        val points = pose.filterKeys { it in leaves }
        val a = leftInner.update(left.update(points, stepSeconds), stepSeconds)
        val b = rightInner.update(right.update(points, stepSeconds), stepSeconds)
        val dancer = fline {
            for ((parent, child) in dance.bones) {
                moveTo(pose.getValue(dance.joints[parent].name))
                lineTo(pose.getValue(dance.joints[child].name))
            }
        }

        Triple(dancer, a, b)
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
        val (dancer, a, b) = replay[index]
        three(width = 1110, height = 465) {
            helpers(false)
            camera(yaw = 0.0, pitch = 0.0, distance = 2.7)
            fitTo(vec(-2.85, -.12, -.02), vec(2.85, 2.1, .02))
            lines(
                front(dancer, -1.9).apply {
                    color = vec(1, 1, 1, 1)
                    thickness = 3.0
                },
            )
            val offsets: List<Double> = [0.0, 1.9]
            for (offset in offsets) {
                lines(front(dancer, offset).apply { color = vec(.38, .38, .38, .7) })
            }
            lines(
                front(a.branches(), 0.0).apply {
                    color = vec(1, .69, .38, 1)
                    thickness = 3.0
                },
            )
            lines(
                front(a.marks(.018), 0.0).apply {
                    color = vec(1, .89, .68, 1)
                    thickness = 3.0
                },
            )
            lines(
                front(b.branches(), 1.9).apply {
                    color = vec(.46, .85, 1, 1)
                    thickness = 3.0
                },
            )
            lines(
                front(b.marks(.018), 1.9).apply {
                    color = vec(.89, .98, 1, 1)
                    thickness = 3.0
                },
            )
            title("CMU " + dance.name + "   /   second generation")
            label(vec(-1.9, -.1, 0), "Dancer")
            label(vec(0, -.1, 0), "Damped")
            label(vec(1.9, -.1, 0), "Rigid")
        }
        displayOpen("main")
    }
    delay(12)
}
```

