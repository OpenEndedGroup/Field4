# Field Document: hinged_photo_cube

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="photo_cube_renderer" index="0" -->

```edn [field-box id="photo_cube_renderer" role="properties"]
{"id" "photo_cube_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["photo_cube_trace"] "properties" {"children" #{#afield/box "photo_cube_trace"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [420.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "photo_cube_renderer_code_.kt" "lines" 10 "characters" 218 "sha256" "559e52880ce591ab8afb430219a6fcc2ea47bb4623d7bf2a99d1aa10802ccf0f"}]}
```

```kotlin [field-property box="photo_cube_renderer" name="code" path="photo_cube_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
once.renderer {
    window = Window("Field · Photo cube")
    Renderer(window)
}
start(renderer::run)
```

## 2. photo cube path traced

<!-- field-box id="photo_cube_trace" index="1" -->

```edn [field-box id="photo_cube_trace" role="properties"]
{"id" "photo_cube_trace" "index" 1 "name" "photo cube path traced" "parents" ["root" "photo_cube_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "photo_cube_renderer"} "name" "photo cube path traced" "_tombstone" false "frame" #afield/rect [420.0 200.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "photo_cube_trace_code_.kt" "lines" 99 "characters" 4441 "sha256" "8e09c5cbfc16cc366ac50c418fa4fc119ea12df5541563691e50c3271ea7a691"}]}
```

```kotlin [field-property box="photo_cube_trace" name="code" path="photo_cube_trace_code_.kt"]
import afield.geometry.kinematics.*
import afield.graphics.scene.fabricated.*
import afield.graphics.vulkan.util.Camera
import kotlin.math.abs

val cube = MagicPhotoCube.cells()
val route = MagicPhotoCube.redGreenBlue(cube)
val scene = PathTraceScene()

// Polished metals, one per cell; colours are linear RGB.
val metals = [
    PathTraceMaterial.metal(0.95f, 0.64f, 0.54f, 0.18f), // copper
    PathTraceMaterial.metal(1.0f, 0.78f, 0.34f, 0.15f), // gold
    PathTraceMaterial.metal(0.56f, 0.57f, 0.58f, 0.25f), // steel
    PathTraceMaterial.metal(0.97f, 0.96f, 0.91f, 0.12f), // silver
    PathTraceMaterial.metal(0.91f, 0.92f, 0.92f, 0.35f), // brushed aluminium
    PathTraceMaterial.metal(0.80f, 0.45f, 0.20f, 0.20f), // bronze
    PathTraceMaterial.metal(0.93f, 0.80f, 0.45f, 0.30f), // brass
    PathTraceMaterial.metal(0.62f, 0.58f, 0.55f, 0.18f), // titanium
].map { scene.material(it) }

// A grey studio sweep: a floor that curves up into a back wall, so there is no horizon behind the cubes.
val sweep = scene.material(PathTraceMaterial.diffuse(0.12f, 0.12f, 0.13f))
// Its profile, as (height, depth) pairs: flat from the front, a quarter circle, then straight up.
val profile =
    (-8..14).map { s ->
        val a = (s.coerceIn(0, 8) / 8.0) * Math.PI / 2
        val lift = maxOf(s - 8, 0)
        if (s <= 0) 0f to 4f - 2f * (s + 4)
        else (3.0 * (1 - Math.cos(a)) + lift).toFloat() to (-4.0 - 3.0 * Math.sin(a)).toFloat()
    }
for ((near, far) in profile.zipWithNext()) for (x in -12 until 12 step 2) {
    val (x0, x1) = x.toFloat() to x + 2f
    scene.quad(
        Vector3f(x0, near.first, near.second),
        Vector3f(x1, near.first, near.second),
        Vector3f(x1, far.first, far.second),
        Vector3f(x0, far.first, far.second),
        sweep,
    )
}

// The fold at its start, half-way through the green stage, and folded; both the model and the tracer are y-up.
for ((slot, progress) in [0.0, 1.5, 3.0].withIndex()) {
    val shape = route.at(progress)
    val lowest = cube.cells.minOf { c -> CubeFace.entries.minOf { f -> shape.faceCorners(c.index, f).minOf { it.y } } }
    val shift = (slot - 1) * 3.7f
    fun place(p: Vector3d) = Vector3f(p.x.toFloat() + shift, (p.y - lowest).toFloat(), p.z.toFloat())
    for (c in cube.cells) for (face in CubeFace.entries) {
        val (a, b, cc, d) = shape.faceCorners(c.index, face).map { place(it) }
        scene.quad(a, b, cc, d, metals[c.index])
    }
}

// Two softboxes behind the camera, a broad one to the left and a strip to the right: the bright
// bands the metal faces turned towards you reflect.
val softbox = scene.material(PathTraceMaterial.emissive(6f, 6f, 5.6f))
scene.quad(
    Vector3f(-8f, 0.4f, 15f),
    Vector3f(-2f, 0.4f, 15f),
    Vector3f(-2f, 4.5f, 15f),
    Vector3f(-8f, 4.5f, 15f),
    softbox,
)
scene.quad(Vector3f(3f, 1.2f, 15f), Vector3f(7f, 1.2f, 15f), Vector3f(7f, 2.0f, 15f), Vector3f(3f, 2.0f, 15f), softbox)

// A studio environment for the metal to reflect: a dim gradient, with a broad softbox above and in
// front of the cubes, a tall strip light to each side and a soft light overhead.
val (envWidth, envHeight) = 256 to 128
val studio = FloatArray(envWidth * envHeight * 4)
for (row in 0 until envHeight) for (column in 0 until envWidth) {
    val elevation = 90.0 - 180.0 * (row + 0.5) / envHeight
    val longitude = 360.0 * (column + 0.5) / envWidth - 180.0
    val up = (elevation + 90.0) / 180.0
    val key = elevation in 25.0..60.0 && abs(longitude - 90.0) < 40.0
    val strip = elevation in 0.0..50.0 && (abs(longitude - 20.0) < 6.0 || abs(longitude - 165.0) < 6.0)
    val radiance = if (key) 4.0 else if (strip) 3.0 else if (elevation > 75.0) 1.5 else 0.02 + 0.25 * up * up
    for (channel in 0..2) studio[(row * envWidth + column) * 4 + channel] = radiance.toFloat()
    studio[(row * envWidth + column) * 4 + 3] = 1f
}
val environment = PathTraceEnvironment(envWidth, envHeight, studio)

val camera = Camera(renderer).also {
    it.at.set(0.0f, 2.4f, 14.0f)
    it.target.set(0f, 1.0f, 0f)
    it.p.fov = 0.52
}
val tracer = PathTracingRenderer(renderer, scene, environment, width = 1280, height = 786, camera = camera).install()
tracer.samplesPerFrame = 4
tracer.maxBounces = 8
tracer.indirectClamp = 10f
tracer.blitToScreen()
frames {
    while (tracer.samples < 768) {
        frame()
    }
    tracer.paused = true
    println("photo cube trace converged: ${tracer.samples} samples")
}
```

## 3. photo cube fold

<!-- field-box id="photo_cube_fold" index="2" -->

```edn [field-box id="photo_cube_fold" role="properties"]
{"id" "photo_cube_fold" "index" 2 "name" "photo cube fold" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "photo cube fold" "_tombstone" false "frame" #afield/rect [40.0 200.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "photo_cube_fold_code_.kt" "lines" 72 "characters" 2500 "sha256" "e5e015957f5c28f1e57135de0527c58a24100f608372b7437f8a3dbc796c7569"}]}
```

```kotlin [field-property box="photo_cube_fold" name="code" path="photo_cube_fold_code_.kt"]
import afield.geometry.kinematics.*

val cube = MagicPhotoCube.cells()
val routes = [MagicPhotoCube.redGreenBlue(cube), MagicPhotoCube.blueRedGreen(cube)]
var route = 0
// How far each stage of the chosen route is made, 0 to 1.
val made = doubleArrayOf(1.0, 0.5, 0.0)

// One polished metal cube per cell, each tinted so a reader can follow it through the folds.
val block = boxMesh(0.96, 0.96, 0.96)
val tints = [
    [0.95f, 0.64f, 0.54f],
    [0.95f, 0.78f, 0.34f],
    [0.56f, 0.57f, 0.58f],
    [0.91f, 0.92f, 0.92f],
    [0.95f, 0.93f, 0.88f],
    [0.72f, 0.45f, 0.20f],
    [0.62f, 0.75f, 0.85f],
    [0.80f, 0.50f, 0.62f],
]
val hingeColours =
    mapOf("red" to vec(1.0, 0.25, 0.2, 1.0), "green" to vec(0.3, 0.9, 0.35, 1.0), "blue" to vec(0.3, 0.55, 1.0, 1.0))

fun draw() {
    val now = routes[route].at(made)
    three(name = "photo-cube-fold", width = 760, height = 460) {
        for (cell in cube.cells) {
            val metal =
                ThreeSurfaceMaterial(color = tints[cell.index].toFloatArray(), roughness = 0.35f, metalness = 0.3f)
            mesh(block, id = cell.name, wireframe = false, material = metal, transform = now.cellTransform(cell.index))
        }
        // Hinges drawn where they are now, in their family's colour.
        lines(
            cube.hinges.map { h ->
                val (a, b) = now.hingeLine(h.index)
                fline {
                    moveTo(a.x, a.y, a.z)
                    lineTo(b.x, b.y, b.z)
                    color = hingeColours.getValue(h.family)
                    thickness = 4.0
                }
            },
        )
        // Frame the space the fold sweeps, so the view holds still while the sliders move.
        val swept = ThreeBounds(floatArrayOf(-3f, -3.5f, -3f), floatArrayOf(3f, 3.5f, 3f))
        panel(
            bounds = swept,
            fitBounds = true,
            camera = ThreeCameraSpec(35.0, 25.0, 2.2, 40.0, 1.06, ThreeUpAxis.Y, false),
        )
        studio()
    }
}

controlGroup("Photo cube") {
    slider(
        "route: 0 red-green-blue, 1 blue-red-green",
        min = 0.0,
        max = 1.0,
        step = 1.0,
        initialValue = route.toDouble(),
    ) {
        route = it.toInt()
        draw()
    }
    for (k in 0..2) slider("stage ${k + 1}", min = 0.0, max = 1.0, initialValue = made[k]) {
        made[k] = it
        draw()
    }
}
draw()
println("route ${route}: ${routes[route].stages.map { it.name }}, compact = ${routes[route].at(made).isCompact()}")
```

## 4. kaleidocycle

<!-- field-box id="kaleidocycle_turn" index="3" -->

```edn [field-box id="kaleidocycle_turn" role="properties"]
{"id" "kaleidocycle_turn" "index" 3 "name" "kaleidocycle" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "kaleidocycle" "_tombstone" false "frame" #afield/rect [40.0 360.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "kaleidocycle_turn_code_.kt" "lines" 47 "characters" 1514 "sha256" "4462fce99e068aa0f53e60e2c981467050dda999e577e78b60692b0b0d0ff40c"}]}
```

```kotlin [field-property box="kaleidocycle_turn" name="code" path="kaleidocycle_turn_code_.kt"]
import afield.geometry.kinematics.*

val ring = Kaleidocycle()
var turn = 40.0
val tints = [
    [0.9f, 0.45f, 0.3f],
    [0.95f, 0.8f, 0.35f],
    [0.4f, 0.75f, 0.45f],
    [0.35f, 0.65f, 0.9f],
    [0.6f, 0.45f, 0.85f],
    [0.9f, 0.5f, 0.7f],
]

fun draw() {
    val shape = ring.at(turn)
    three(name = "kaleidocycle", width = 760, height = 460) {
        for (i in 0 until 6) {
            val positions =
                shape.facePolygons(i).flatMap { f -> f.flatMap { p -> [p.x.toFloat(), p.y.toFloat(), p.z.toFloat()] } }
            mesh(
                TriMesh(positions.toFloatArray(), IntArray(positions.size / 3) { it }),
                id = "t$i",
                wireframe = false,
                flatShading = true,
                material = ThreeSurfaceMaterial(color = tints[i].toFloatArray(), roughness = 0.3f, metalness = 0.5f),
            )
        }
        panel(
            bounds = ThreeBounds(floatArrayOf(-1.6f, -1.6f, -1.6f), floatArrayOf(1.6f, 1.6f, 1.6f)),
            fitBounds = true,
            camera = ThreeCameraSpec(30.0, 28.0, 2.2, 40.0, 1.06, ThreeUpAxis.Y, false),
        )
        studio()
    }
}

// One parameter drives the whole closed ring.
controlGroup("Kaleidocycle") {
    slider("turn (degrees)", min = 0.0, max = 360.0, step = 1.0, initialValue = turn) {
        turn = it
        draw()
    }
}
draw()
println(
    "turn $turn°: joint angles ${ring.jointAngles(turn).map { Math.toDegrees(it).toInt() }}, closing gap ${ring.at(turn).maxHingeGap()}",
)
```

