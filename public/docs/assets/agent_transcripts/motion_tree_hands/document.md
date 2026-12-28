# Field Document: motion_tree_hands

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 1 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. CMU · between two hands

<!-- field-box id="motion_tree_hands" index="0" -->

```edn [field-box id="motion_tree_hands" role="properties"]
{"id" "motion_tree_hands" "index" 0 "name" "CMU · between two hands" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "CMU · between two hands" "_tombstone" false "frame" #afield/rect [60.0 60.0 380.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "motion_tree_hands_code_.kt" "lines" 69 "characters" 2628 "sha256" "e5c9820db2c2532452872dfa6a7810397c15b50b3be0bfa4ef829215c1ab6e35"}]}
```

```kotlin [field-property box="motion_tree_hands" name="code" path="motion_tree_hands_code_.kt"]
import afield.animation.mocap.*
import afield.io.mocap.Bvh

val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/05_02.bvh.gz")
val hands =
    dance.joints
        .filter { j ->
            ("Hand" in j.name || "Thumb" in j.name) && j.offset.any { it != 0.0 }
        }
        .map { it.name }
        .toSet()
val span = 6f
val tree = MotionTree<String>(MotionTreeConfig(attack = .025, rigidity = 1.0))
val joint = icosphereMesh(2, .027).coloredBy { vec(.46, .86, 1) }
val tip = icosphereMesh(2, .019).coloredBy { vec(1, .62, .22) }

val stepSeconds = 5 * dance.frameTime
val replay =
    (dance.restPoseFrames until dance.frameCount step 5).map { i ->
        val pose = dance.trackedPoints(i, scale = .056, center = true)
        val points =
            pose
                .filterKeys { it in hands }
                .mapValues { (key, p) ->
                    val wrist = pose.getValue(if (key.startsWith("L")) "LeftHand" else "RightHand")
                    Vec3(p).sub(wrist).mul(span).add(wrist)
                }
        val t = tree.update(points, stepSeconds)
        points to t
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
        val (points, t) = replay[index]
        val bones =
            t.edges.mapNotNull { e ->
                val a = e.a.position
                val b = e.b.position
                if (a.distance(b) < .0001f) null
                else tubeMesh([a, b], radius = .011, sides = 12).coloredBy { vec(.96, .93, .83) }
            }
        val knots = t.junctions.map { joint.translated(it.position) }
        val ends = points.values.map { tip.translated(it) }
        val solid = (bones + knots + ends).reduce { a, b -> a + b }
        three(width = 900, height = 670) {
            helpers(false)
            camera(yaw = .33, pitch = .06, distance = 3.6)
            fitTo(vec(-1.1, -.12, -.4), vec(1.1, 2.35, .4))
            mesh(solid, wireframe = false)
            title("CMU 05_02   /   hands ×$span")
        }
        displayOpen("main")
    }
    delay(12)
}
```

