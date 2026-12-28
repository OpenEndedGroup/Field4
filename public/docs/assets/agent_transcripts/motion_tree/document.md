# Field Document: motion_tree

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 1 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Living tree · catch a branch

<!-- field-box id="motion_tree" index="0" -->

```edn [field-box id="motion_tree" role="properties"]
{"id" "motion_tree" "index" 0 "name" "Living tree · catch a branch" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Living tree · catch a branch" "_tombstone" false "frame" #afield/rect [60.0 60.0 380.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "motion_tree_code_.kt" "lines" 205 "characters" 8551 "sha256" "c04843dd4cf13a0ff8f6dc7942bc1e8373c9d3af10bcce2a91b75244594372e5"}]}
```

```kotlin [field-property box="motion_tree" name="code" path="motion_tree_code_.kt"]
import afield.animation.mocap.*
import afield.io.mocap.Bvh
import java.util.concurrent.atomic.AtomicReference

val takeNames: List<String> = ["05_02", "05_07", "05_09", "05_12", "05_14", "05_18"]
val takes = takeNames.map { Bvh.read("public/docs/assets/temporal_memory/cmu_05/$it.bvh.gz") }
// Zero-offset joints rotate their children but would put two leaves at the same point.
val leaves = takes.first().joints.filter { j -> j.parent < 0 || j.offset.any { it != 0.0 } }.map { it.name }.toSet()
val hands = leaves.filter { "Hand" in it || "Thumb" in it }.toSet()
val clip = MotionRecording("%docs/assets/motion_recordings/ardy-somersault-seed0.f4motion".path).clip()
prop<afield.animation.mocap.MotionTree<String>>(firstTree)
prop<afield.animation.mocap.MotionTree<Long>>(secondTree)
once.firstTree { MotionTree<String>() }
once.secondTree { MotionTree<Long>() }
val traces = MotionTreeTrails(32)
var showInk = false
val target = MotionTreeTarget(.13)
val cursor = AtomicReference(vec(.54, 1, 0))
var score = 0
var selection = 0
var handsOnly = false
var gaps = false
var twice = false
var showSource = false
var branches = true
var buds = true
var ghosts = true
var labels = false
var playGame = true
var tuning = MotionTreeConfig(attack = .035)
var clear = false

controlGroup(columns = 2) {
    slider("Take · 0 all / 1–6 CMU / 7 flip / 8 cloud", 0.0, 8.0, 1.0, selection.toDouble()) { selection = it.toInt() }
    slider("Rigidity", 0.0, 1.0, initialValue = tuning.rigidity) { tuning = tuning.copy(rigidity = it) }
    checkbox("CMU hands only", handsOnly) { handsOnly = it }
    checkbox("Dropouts", gaps) { gaps = it }
    checkbox("Second tree", twice) {
        twice = it
        traces.reset()
        target.reset()
    }
    checkbox("Source", showSource) { showSource = it }
    checkbox("Trails", showInk) { showInk = it }
    checkbox("Branches", branches) { branches = it }
    checkbox("Junctions", buds) { buds = it }
    checkbox("Ghosts", ghosts) { ghosts = it }
    checkbox("IDs", labels) { labels = it }
    checkbox("Catch", playGame) {
        playGame = it
        target.reset()
    }
    button("Reset") { clear = true }
}
controlGroup("timing", columns = 2) {
    slider("Grace", 0.0, 1.0, initialValue = tuning.grace) { tuning = tuning.copy(grace = it) }
    slider("Fade", .01, 1.0, initialValue = tuning.fade) { tuning = tuning.copy(fade = it) }
    slider("Attack", .005, .5, .005, tuning.attack) { tuning = tuning.copy(attack = it) }
    slider("Response", .01, .6, initialValue = tuning.response) { tuning = tuning.copy(response = it) }
    slider("Scan interval", .02, 1.0, initialValue = tuning.mutationPeriod) {
        tuning = tuning.copy(mutationPeriod = it)
    }
    slider("Gain", 0.0, .3, initialValue = tuning.gain) { tuning = tuning.copy(gain = it) }
    slider("Collapse", .01, .8, initialValue = tuning.collapseTime) { tuning = tuning.copy(collapseTime = it) }
    slider("Afterlife", 0.0, 5.0, initialValue = tuning.vestigeLifetime) { tuning = tuning.copy(vestigeLifetime = it) }
    slider("Log epsilon", -8.0, -2.0, initialValue = -6.0) { tuning = tuning.copy(epsilon = 10.0.pow(it)) }
}

displayClose("timing")

var started = AnimationClock.nowSeconds()
var last = started
var takeIndex = 0
var previousSelection = -1
var previousHands = false
var event = ""
loop {
    val now = AnimationClock.nowSeconds()
    val choice = selection
    val justHands = handsOnly && choice <= 6
    val changed = choice != previousSelection || justHands != previousHands
    val current = takes[takeIndex]
    val duration = when (choice) {
        8 -> Double.POSITIVE_INFINITY
        7 -> clip.endTime - clip.startTime
        else -> (current.frameCount - current.restPoseFrames) * current.frameTime
    }
    if (clear || changed || now - started >= duration) {
        takeIndex = when {
            choice != 0 -> (choice - 1).coerceAtMost(takes.lastIndex)
            clear || changed -> 0
            else -> (takeIndex + 1) % takes.size
        }
        firstTree.reset()
        secondTree.reset()
        traces.reset()
        target.reset()
        if (clear || changed) score = 0
        clear = false
        event = ""
        started = now
        previousSelection = choice
        previousHands = justHands
    }
    val seconds = now - started
    val dt = (now - last).coerceIn(.001, 1.0)
    last = now
    val take = takes[takeIndex]
    val labelText = when (choice) {
        8 -> "Cloud"
        7 -> "Somersault"
        else -> "CMU " + takeNames[takeIndex] + if (justHands) " · hands" else ""
    }
    val bones = FLine()
    val source = when (choice) {
        8 ->
            (0 until 24).associate {
                val t = seconds + .8 * it
                "p$it" to vec(.65 * cos(t), 1 + .68 * sin(1.3 * t), .46 * sin(.7 * t))
            }
        7 -> {
            val pose = clip.sample(clip.startTime + seconds).frame.executed
            val origin = vec(pose.root[0], 0, pose.root[2])
            if (showSource)
                clip.skeleton.parents.forEachIndexed { i, p ->
                    if (p >= 0) bones.moveTo(pose.position(p).sub(origin)).lineTo(pose.position(i).sub(origin))
                }
            pose.trackedPoints(clip.skeleton).mapValues { it.value.sub(origin) }
        }
        else -> {
            val index = take.restPoseFrames + (seconds / take.frameTime).toInt()
            val pose = take.trackedPoints(index.coerceAtMost(take.frameCount - 1), scale = .056, center = true)
            if (showSource)
                for ((a, b) in take.bones) {
                    val parent = take.joints[a].name
                    val child = take.joints[b].name
                    if (!justHands || child in hands && !child.endsWith("Hand"))
                        bones.moveTo(pose.getValue(parent)).lineTo(pose.getValue(child))
                }
            val keys = if (justHands) hands else leaves
            pose.filterKeys { it in keys }
        }
    }
    val observed =
        source.entries.filterIndexed { i, _ -> !gaps || (seconds + i * .17) % 5 > 1 }.associate { it.toPair() }
    firstTree.config = tuning
    secondTree.config = tuning.copy(response = tuning.response * .6)
    val first = firstTree.update(observed, dt)
    val second = secondTree.update(first, dt)
    val frame = if (twice) second else first
    val ink = traces.update(frame)
    val center = cursor.get()
    if (playGame && target.update(frame, center, .4) == MotionContact.ENTER) score++
    frame.events.lastOrNull()?.let { event = it.kind + " " + it.ids.joinToString(" ") }

    three(channel = "tree", name = "living", height = 540, width = 710) {
        helpers(false)
        fitTo(vec(-.65, .05, -.45), vec(.65, 1.95, .45))
        if (showSource) {
            for (p in observed.values) bones.moveTo(p.x - .025, p.y, p.z).lineTo(p.x + .025, p.y, p.z)
            lines(bones.apply { color = vec(.53, .55, .58, .8) })
        }
        if (branches)
            lines(
                frame.branches().apply {
                    color = vec(.68, .82, .88, 1)
                    thickness = 3.0
                },
            )
        if (showInk)
            lines(
                ink.apply {
                    color = vec(.96, .74, .44, .95)
                    thickness = 2.0
                },
            )
        if (buds)
            lines(
                frame.marks(.025).apply {
                    color = vec(1, 1, 1, 1)
                    thickness = 3.0
                },
            )
        if (ghosts) lines(frame.marks(.04, frame.ghosts).apply { color = vec(.88, .42, .35, 1) })
        if (labels) frame.junctions.forEach { label(it.position, it.id.toString()) }
        if (playGame) {
            handle("catch", at = center, color = "#f6bd70") { cursor.set(it.position) }
            lines(
                fline {
                    for (i in 0..48) {
                        val angle = i * PI / 24
                        val p =
                            vec(center.x + target.radius * cos(angle), center.y + target.radius * sin(angle), center.z)
                        if (i == 0) moveTo(p) else lineTo(p)
                    }
                    color = if (target.touching) vec(.3, 1, .66, 1) else vec(1, .73, .36, 1)
                },
            )
        }
        title(if (playGame) "Catch a branch  ·  $score" else "Living tree")
        caption("$labelText  ·  ${frame.junctions.size} junctions  ·  ${frame.ghosts.size} ghosts  ·  $event")
    }
    displayOpen("tree")
    delay(32)
}
```

