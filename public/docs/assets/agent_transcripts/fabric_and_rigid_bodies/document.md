# Field Document: fabric_and_rigid_bodies

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. a rope hammock

<!-- field-box id="rope_hammock" index="0" -->

```edn [field-box id="rope_hammock" role="properties"]
{"id" "rope_hammock" "index" 0 "name" "a rope hammock" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a rope hammock" "_tombstone" false "frame" #afield/rect [80.0 80.0 360.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rope_hammock_code_.kt" "lines" 58 "characters" 2131 "sha256" "7fd750ba523638da6429e9274f8c673d1e65c9a01c42e43d832826bdd3bff325"}]}
```

```kotlin [field-property box="rope_hammock" name="code" path="rope_hammock_code_.kt"]
import afield.simulation.physics.*

val sim = SimdVerlet(SimdVerlet.State3.empty())
val scene = Dyn4jScene()
val bridge = SimdVerletDyn4jBridge(sim, scene)

// A rope hung between two nails, with some slack in it. Things land on every node of it.
val hammock = sim.addStrand(
    count = 41,
    spacing = 0.2f,
    stiffness = 2880f,
    mass = 0.1f,
    position = { n -> vec(-3.5 + n * 0.175, 1.6 * sin(n * PI / 40), 0) },
    pinned = { it == 0 || it == 40 },
)
bridge.nominate(hammock)

// Crates and balls, each drawn about the origin, and the handle of the body it is.
val dropped = ArrayList<Pair<DynBodyHandle, FLine>>()

fun drop(x: Double, size: Double) {
    val round = dropped.size % 2 == 1
    val shape = if (round) DynShapeDef.Circle(size / 2) else DynShapeDef.Box(size, size)
    val line =
        if (round) FLine().circle(0, 0, size / 2).moveTo(0, 0).lineTo(size / 2, 0)
        else FLine().rect(-size / 2, -size / 2, size, size)
    line.color = okhsl(dropped.size * 67.0, 0.8, 0.7, 1.0)
    line.thickness = 2.5
    dropped += scene.addBody(DynBodyDef(DynBodyKind.DYNAMIC, shape, x = x, y = -4.5, density = 2.0)) to line
}
controlGroup("hammock") {
    button("drop another") { down -> if (down) drop(random() * 3 - 1.5, 0.5 + random() * 0.6) }
}

var frame = 0
var shown = 0.0
val clock = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (shown < now && catchUp++ < 4) {
        if (frame % 50 == 0 && dropped.size < 9) drop(1.6 * sin(frame * 0.7), 0.6 + 0.5 * abs(sin(frame * 1.3)))
        repeat(4) { bridge.step(dt = 1f / 240f, damping = 0.998f, gravity = 9.8f, iterations = 1) }
        frame++
        shown += 1.0 / 60
    }
    shown = maxOf(shown, now - 0.1)

    val bodies = dropped.map { (body, line) ->
        val now = scene.getBodyState(body)!!
        line * Quat().rotateZ(now.angleRad.f) + now.position
    }
    val rope = hammock.lines().onEach {
        it.color = vec(1.0, 0.55, 0.2, 1.0)
        it.thickness = 3.0
    }
    showPlane(bodies + rope, window = Rect(-4.2, -3.4, 8.4, 6.4), width = 720, height = 549)
}
```

## 2. a plank on two ropes

<!-- field-box id="hanging_plank" index="1" -->

```edn [field-box id="hanging_plank" role="properties"]
{"id" "hanging_plank" "index" 1 "name" "a plank on two ropes" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a plank on two ropes" "_tombstone" false "frame" #afield/rect [860.0 80.0 360.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "hanging_plank_code_.kt" "lines" 97 "characters" 3143 "sha256" "7637b2e362eee9b16af674e8fd156eeb8bbc354c96a3bb9d6b04eb7f4b8bfc15"}]}
```

```kotlin [field-property box="hanging_plank" name="code" path="hanging_plank_code_.kt"]
import afield.simulation.physics.*

class Swing {
    val sim = SimdVerlet(SimdVerlet.State3.empty())
    val scene = Dyn4jScene()
    val bridge = SimdVerletDyn4jBridge(sim, scene)

    val plank = FLine().rect(-2, -0.12, 4, 0.24)
    val swing = scene.addBody(
        DynBodyDef(
            DynBodyKind.DYNAMIC,
            DynShapeDef.Box(4.0, 0.24),
            y = 1.12,
            density = 4.0,
            linearDamping = 0.3,
            angularDamping = 0.3,
        ),
    )

    // Two ropes nailed up above. The last node of each is at the plank's top edge, and is tied there.
    val ropes =
        [-1.8, 1.8].map { x ->
            sim.addStrand(
                count = 21,
                spacing = 0.2f,
                stiffness = 11520f,
                mass = 0.1f,
                position = { n -> vec(x, -3 + n * 0.2, 0) },
                pinned = { it == 0 },
            )
        }
    val knots = ropes.map { rope ->
        bridge.nominate(rope) // so that crates cannot slip out past a rope
        bridge.attach(rope[20], swing)
    }

    init {
        // A rope breaks where it is stretched by more than this.
        sim.addTearing(threshold = 0.2f)
    }

    val crates = ArrayList<Pair<DynBodyHandle, FLine>>()

    fun drop() {
        val size = 0.5 + 0.06 * crates.size
        val line = FLine().rect(-size / 2, -size / 2, size, size)
        line.color = okhsl(crates.size * 40.0, 0.8, 0.7, 1.0)
        line.thickness = 2.5
        val x = [-0.7, 0.7, 0.0][crates.size % 3]
        crates +=
            scene.addBody(
                DynBodyDef(DynBodyKind.DYNAMIC, DynShapeDef.Box(size, size), x = x, y = -2.2, density = 6.0),
            ) to line
    }

    fun lines(): List<FLine> {
        val bodies =
            (crates + (swing to plank)).map { (body, line) ->
                val now = scene.getBodyState(body)!!
                line * Quat().rotateZ(now.angleRad.f) + now.position
            }
        // The simulation's own constraints, so that a break shows.
        return bodies + sim.debugLines(points = false, edgeColor = vec(1.0, 0.55, 0.2, 1.0), thickness = 3.0)
    }
}

var world = Swing()
var frame = 0
var shown = 0.0
var brokenAt = 0
val clock = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (shown < now && catchUp++ < 4) {
        // A crate every second, each heavier than the last, until something gives. Then start again.
        if (world.sim.liveEdgeCount() == 40) {
            if (frame % 60 == 40) world.drop()
            brokenAt = frame
        } else if (frame > brokenAt + 180) {
            world = Swing()
        }
        repeat(8) { world.bridge.step(dt = 1f / 480f, damping = 0.999f, gravity = 9.8f, iterations = 1) }
        frame++
        shown += 1.0 / 60
    }
    shown = maxOf(shown, now - 0.1)

    val (left, right) = world.knots.map { it.tension }
    showPlane(
        world.lines(),
        window = Rect(-3.4, -3.3, 6.8, 6.8),
        width = 640,
        height = 640,
        caption = "left knot carries ${left.f0} · right knot carries ${right.f0}",
    )
}
```

## 3. a sheet and a heavy ball

<!-- field-box id="torn_sheet" index="2" -->

```edn [field-box id="torn_sheet" role="properties"]
{"id" "torn_sheet" "index" 2 "name" "a sheet and a heavy ball" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a sheet and a heavy ball" "_tombstone" false "frame" #afield/rect [1640.0 80.0 360.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "torn_sheet_code_.kt" "lines" 79 "characters" 2278 "sha256" "8877d3e672ce16a579757c66fdc992e70ef334b9df4259c0caaffd2ced74669e"}]}
```

```kotlin [field-property box="torn_sheet" name="code" path="torn_sheet_code_.kt"]
import afield.simulation.physics.*

val radius = 0.55
var mass = 30.0

class Net {
    val sim = SimdVerlet(SimdVerlet.State3.empty())
    val scene = Dyn4jScene()
    val bridge = SimdVerletDyn4jBridge(sim, scene)

    // A sheet seen face on, nailed down both sides. Every node of it is solid.
    val sheet = sim.addCloth(
        width = 27,
        height = 12,
        spacing = 0.25f,
        stiffness = 1920f,
        mass = 0.1f,
        curvatureStrength = 0f,
        position = { col, row -> vec(-3.25 + col * 0.25, row * 0.25, 0) },
        pinned = { col, _ -> col == 0 || col == 26 },
    )
    var ball: DynBodyHandle? = null

    init {
        bridge.nominate(sheet)
        sheet.enableTearing(threshold = 0.3f)
    }

    fun drop(mass: Double) {
        ball?.let { scene.removeBody(it) }
        ball = scene.addBody(
            DynBodyDef(
                DynBodyKind.DYNAMIC,
                DynShapeDef.Circle(radius),
                x = 0.3,
                y = -2.2,
                density = mass / (PI * radius * radius),
            ),
        )
    }

    fun lines(): List<FLine> {
        val now = scene.getBodyState(ball!!)!!
        val round =
            FLine().circle(0, 0, radius).moveTo(0, 0).lineTo(radius, 0) * Quat().rotateZ(now.angleRad.f) + now.position
        round.color = vec(1.0, 0.6, 0.25, 1.0)
        round.thickness = 3.0
        return sim.debugLines(points = false) + round
    }
}

var net = Net()
var frame = 0
var shown = 0.0
val clock = AnimationClock.nowSeconds()

controlGroup("second ball") {
    slider("mass", min = 1.0, max = 50.0, step = 1.0, initialValue = mass) { mass = it }
}

loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (shown < now && catchUp++ < 4) {
        // A ball of mass 2 first, then the heavy one, then a new sheet.
        when (frame++ % 420) {
            0 -> {
                net = Net()
                net.drop(2.0)
            }
            180 -> net.drop(mass)
        }
        repeat(4) { net.bridge.step(dt = 1f / 240f, damping = 0.998f, gravity = 9.8f, iterations = 1) }
        shown += 1.0 / 60
    }
    shown = maxOf(shown, now - 0.1)

    showPlane(net.lines(), window = Rect(-3.6, -3.0, 7.2, 7.2), width = 640, height = 640)
}
```

