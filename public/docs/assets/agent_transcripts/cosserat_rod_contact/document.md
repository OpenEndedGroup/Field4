# Field Document: cosserat_rod_contact

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. a rod and a cloth on one collider list

<!-- field-box id="shared_colliders" index="0" -->

```edn [field-box id="shared_colliders" role="properties"]
{"id" "shared_colliders" "index" 0 "name" "a rod and a cloth on one collider list" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a rod and a cloth on one collider list" "_tombstone" false "frame" #afield/rect [80.0 260.0 360.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "shared_colliders_code_.kt" "lines" 113 "characters" 4169 "sha256" "622ccdf44a86f246abb78677674fd171615c4bdffc15ebd5c54893b78f67ab60"}]}
```

```kotlin [field-property box="shared_colliders" name="code" path="shared_colliders_code_.kt"]
import afield.simulation.physics.*

// One list of colliders: a rail, a crate and the floor. The rod is kept out of them by the same
// read-only penetration query the implicit cloth's contact energy uses.
val rail = CapsuleCollider(-0.45f, 0.4f, -0.9f, -0.45f, 0.4f, 0.9f, radius = 0.08f)
val crate = BoxCollider(0.1f, 0f, -0.9f, 0.7f, 0.3f, 0.9f, inside = false)
val floor = PlaneCollider(0f, 1f, 0f, offset = 0f)
val world = [rail, crate, floor]

fun dropRod() = CosseratRod(
    length = 1.6,
    radius = 0.015,
    youngsModulus = 3e6,
    segments = 24,
    degree = 6,
    clamped = false,
    basePosition = vec(-1.0, 0.75, -0.5),
    baseDirection = vec(1, -0.12, 0),
).also {
    it.obstacles += world
    it.damping = 0.003
    it.h = 1.0 / 120 // this rod is long: at the default 1/240 s it cannot keep up with the clock
}

fun dropCloth(): Cloth {
    val sim = SimdVerlet(SimdVerlet.State3.empty())
    val c = sim.addCloth(
        width = 14,
        height = 14,
        spacing = 0.08f,
        position = { col, row -> vec(col * 0.08f - 1.0f, 0.9f, row * 0.08f - 0.05f) },
        pinned = { _, _ -> false },
    )
    c.useImplicit(*world.toTypedArray())
    return c
}

var rod = dropRod()
var cloth = dropCloth()
button("drop again") { down ->
    if (down) {
        rod = dropRod()
        cloth = dropCloth()
    }
}

// an oblique view: x to the right, y up, z receding up and to the right
fun sx(x: Double, z: Double) = x + 0.5 * z
fun sy(y: Double, z: Double) = y + 0.3 * z
fun seg(a: Vec3, b: Vec3, line: FLine) {
    line.moveTo(sx(a.x.toDouble(), a.z.toDouble()), sy(a.y.toDouble(), a.z.toDouble()))
    line.lineTo(sx(b.x.toDouble(), b.z.toDouble()), sy(b.y.toDouble(), b.z.toDouble()))
}

val scenery =
    FLine().also { g ->
        val corners = [vec(-1.4, 0, -1), vec(1, 0, -1), vec(1, 0, 1), vec(-1.4, 0, 1)]
        for (k in corners.indices) seg(corners[k], corners[(k + 1) % 4], g)
        g.color = vec(0.55, 0.55, 0.6, 1.0)
    }
val solids =
    FLine().also { g ->
        // the rail: its top and bottom lines and its two end circles
        for (dy in [-0.08, 0.08]) seg(vec(-0.45, 0.4 + dy, -0.9), vec(-0.45, 0.4 + dy, 0.9), g)
        fun rim(k: Int, z: Double) = vec(-0.45 + 0.08 * cos(2 * PI * k / 32), 0.4 + 0.08 * sin(2 * PI * k / 32), z)
        for (z in [-0.9, 0.9]) for (k in 0 until 32) seg(rim(k, z), rim(k + 1, z), g)
        // the crate's twelve edges
        for (y in [0.0, 0.3]) for (z in [-0.9, 0.9]) seg(vec(0.1, y, z), vec(0.7, y, z), g)
        for (x in [0.1, 0.7]) for (z in [-0.9, 0.9]) seg(vec(x, 0, z), vec(x, 0.3, z), g)
        for (x in [0.1, 0.7]) for (y in [0.0, 0.3]) seg(vec(x, y, -0.9), vec(x, y, 0.9), g)
        g.color = vec(1.0, 0.72, 0.28, 1.0)
        g.thickness = 1.5
    }

val clock = AnimationClock.nowSeconds()
var simulated = 0.0
var clothTime = 0.0
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (simulated < now && catchUp++ < 4) {
        rod.step()
        simulated += rod.h
    }
    simulated = maxOf(simulated, now - 0.1)
    clothTime = maxOf(clothTime, simulated - 0.1) // after a pause, skip the missed time
    while (clothTime < simulated) {
        cloth.step(dt = 1f / 60f, damping = 1f, gravity = -9.8f, iterations = 12)
        clothTime += 1.0 / 60
    }

    val sheet = FLine()
    for (r in 0 until 14) for (c in 0 until 14) {
        if (c + 1 < 14) seg(cloth.position(c, r), cloth.position(c + 1, r), sheet)
        if (r + 1 < 14) seg(cloth.position(c, r), cloth.position(c, r + 1), sheet)
    }
    sheet.color = vec(0.35, 0.75, 1.0, 1.0)
    val strand = FLine()
    rod.centreline().zipWithNext().forEach { (a, b) -> seg(a, b, strand) }
    strand.color = vec(0.9, 0.3, 0.35, 1.0)
    strand.thickness = 4.0

    showPlane(
        [scenery, solids, sheet, strand],
        window = Rect(-1.55, -0.45, 2.85, 1.55),
        width = 720,
        height = 450,
        yUp = true,
        title = "a rod and a cloth on one collider list",
        caption =
            "t = ${simulated.f2} s · rod ${(rod.penetration() * 1000).f2} mm deep · cloth contact energy ${cloth.implicit!!.contactEnergy.f2}",
    )
}
```

## 2. a rod dropped onto a ball

<!-- field-box id="dropped_rod" index="1" -->

```edn [field-box id="dropped_rod" role="properties"]
{"id" "dropped_rod" "index" 1 "name" "a rod dropped onto a ball" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a rod dropped onto a ball" "_tombstone" false "frame" #afield/rect [80.0 80.0 360.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dropped_rod_code_.kt" "lines" 62 "characters" 1854 "sha256" "4f6317184b9f0b560daad288f611eefbe625bf8d3a0cad8ce30b77bf982d32e7"}]}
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

## 3. an arm driven by two cables

<!-- field-box id="tendon_arm" index="2" -->

```edn [field-box id="tendon_arm" role="properties"]
{"id" "tendon_arm" "index" 2 "name" "an arm driven by two cables" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "an arm driven by two cables" "_tombstone" false "frame" #afield/rect [800.0 80.0 360.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "tendon_arm_code_.kt" "lines" 47 "characters" 1611 "sha256" "3dfaaf7aff24e953c411cbd5154ab819c89b8100ce87597bcdd7f8768f9cab05"}]}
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

