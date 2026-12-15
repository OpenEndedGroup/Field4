# Field Document: cosserat_rod_contact

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. a rod dropped onto a ball

<!-- field-box id="dropped_rod" index="0" -->

```edn [field-box id="dropped_rod" role="properties"]
{"id" "dropped_rod" "index" 0 "name" "a rod dropped onto a ball" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a rod dropped onto a ball" "_tombstone" false "frame" #afield/rect [80.0 80.0 360.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dropped_rod_code_.kt" "lines" 62 "characters" 1854 "sha256" "4f6317184b9f0b560daad288f611eefbe625bf8d3a0cad8ce30b77bf982d32e7"}]}
```

```kotlin [field-property box="dropped_rod" name="code" path="dropped_rod_code_.kt"]
import afield.simulation.physics.*

var stiffness = 2e6
var friction = 0.5
var height = 0.45

fun drop() = CosseratRod(
    length = 0.6,
    radius = 0.01,
    youngsModulus = stiffness,
    segments = 24,
    degree = 4,
    clamped = false,
    basePosition = vec(-0.25, height, 0),
    baseDirection = vec(1, -0.25, 0),
).also {
    it.obstacles += CosseratRod.Obstacle.ground()
    it.obstacles += CosseratRod.Obstacle.ball(0.1, 0.12, 0, 0.12)
    it.friction = friction
    it.damping = 0.002
}
var rod = drop()

controlGroup("rod") {
    slider("Young's modulus (MPa)", min = 0.5, max = 20.0, step = 0.5, initialValue = stiffness / 1e6) {
        stiffness = it * 1e6
        rod = drop()
    }
    slider("friction", min = 0.0, max = 1.5, step = 0.05, initialValue = friction) {
        friction = it
        rod = drop()
    }
    slider("drop height (m)", min = 0.3, max = 0.65, step = 0.05, initialValue = height) {
        height = it
        rod = drop()
    }
    button("drop again") { down -> if (down) rod = drop() }
}

val ground = FLine().moveTo(-0.6, 0.0).lineTo(0.6, 0.0)
val ball = FLine().circle(0.1, 0.12, 0.12).also { it.color = vec(0.74, 0.82, 0.94, 0.8) }
val clock = AnimationClock.nowSeconds()
var simulated = 0.0
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (simulated < now && catchUp++ < 8) {
        rod.step()
        simulated += rod.h
    }
    simulated = maxOf(simulated, now - 0.1)
    showPlane(
        listOf(ground, ball) + rod.lines().onEach { it.thickness = 4.0 },
        window = Rect(-0.6, -0.05, 1.2, 0.75),
        width = 600,
        height = 375,
        yUp = true,
        title = "a rod dropped onto a ball",
        caption =
            "kinetic energy ${(rod.kineticEnergy() * 1000).f2} mJ · deepest sphere ${(rod.penetration() * 1000).f2} mm",
    )
}
```

## 2. an arm driven by two cables

<!-- field-box id="tendon_arm" index="1" -->

```edn [field-box id="tendon_arm" role="properties"]
{"id" "tendon_arm" "index" 1 "name" "an arm driven by two cables" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "an arm driven by two cables" "_tombstone" false "frame" #afield/rect [800.0 80.0 360.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "tendon_arm_code_.kt" "lines" 47 "characters" 1611 "sha256" "3dfaaf7aff24e953c411cbd5154ab819c89b8100ce87597bcdd7f8768f9cab05"}]}
```

```kotlin [field-property box="tendon_arm" name="code" path="tendon_arm_code_.kt"]
import afield.simulation.physics.*

// A rod clamped upright, a cable threaded 8 mm to each side of its centreline.
val arm = CosseratRod(
    length = 0.4,
    radius = 0.01,
    youngsModulus = 1e7,
    segments = 20,
    degree = 4,
    baseDirection = vec(0, 1, 0),
)
val left = arm.addTendon(offsetY = 0.008)
val right = arm.addTendon(offsetY = -0.008)
arm.tendonStiffness = 1e6
arm.damping = 0.01

var pull = 0.02
controlGroup("arm") {
    slider("cable pull (cm)", min = 0.0, max = 3.5, step = 0.1, initialValue = pull * 100) { pull = it / 100 }
}

val ground = FLine().moveTo(-0.4, 0.0).lineTo(0.4, 0.0)
val clock = AnimationClock.nowSeconds()
var simulated = 0.0
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (simulated < now && catchUp++ < 8) {
        val s = sin(simulated * 1.6)
        left.targetLength = arm.length - pull * maxOf(0.0, s)
        right.targetLength = arm.length - pull * maxOf(0.0, -s)
        arm.step()
        simulated += arm.h
    }
    simulated = maxOf(simulated, now - 0.1)
    val cables = listOf(left.line(), right.line()).onEach { it.color = vec(1.0, 0.55, 0.2, 1.0) }
    showPlane(
        listOf(ground) + arm.lines().onEach { it.thickness = 4.0 } + arm.sectionTicks() + cables,
        window = Rect(-0.4, -0.05, 0.8, 0.55),
        width = 600,
        height = 412,
        yUp = true,
        title = "an arm driven by two cables",
        caption =
            "left ${(left.length() * 100).f2} of ${(left.targetLength * 100).f2} cm · right ${(right.length() * 100).f2} of ${(right.targetLength * 100).f2} cm",
    )
}
```

