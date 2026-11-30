# Field Document: hinged_photo_cube

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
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
{"id" "photo_cube_trace" "index" 1 "name" "photo cube path traced" "parents" ["root" "photo_cube_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "photo_cube_renderer"} "name" "photo cube path traced" "_tombstone" false "frame" #afield/rect [420.0 200.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "photo_cube_trace_code_.kt" "lines" 62 "characters" 2637 "sha256" "bfbbc54d57902f708020c81e300dc4ee0c4cd5da9db6e786a3d7d771ef73d320"}]}
```

```kotlin [field-property box="photo_cube_trace" name="code" path="photo_cube_trace_code_.kt"]
import afield.geometry.kinematics.*
import afield.graphics.scene.fabricated.*
import afield.graphics.vulkan.util.Camera

val cube = MagicPhotoCube.cells()
val route = MagicPhotoCube.redGreenBlue(cube)
val scene = PathTraceScene()

// Polished metals, one per cell, over a checkerboard their reflections can show; colours are linear RGB.
val dark = scene.material(PathTraceMaterial.diffuse(0.06f, 0.06f, 0.07f))
val light = scene.material(PathTraceMaterial.diffuse(0.45f, 0.45f, 0.45f))
val metals = [
    PathTraceMaterial.metal(0.95f, 0.64f, 0.54f, 0.12f), // copper
    PathTraceMaterial.metal(1.0f, 0.78f, 0.34f, 0.10f), // gold
    PathTraceMaterial.metal(0.56f, 0.57f, 0.58f, 0.20f), // iron
    PathTraceMaterial.metal(0.97f, 0.96f, 0.91f, 0.05f), // silver
    PathTraceMaterial.metal(0.91f, 0.92f, 0.92f, 0.30f), // aluminium
    PathTraceMaterial.metal(0.80f, 0.45f, 0.20f, 0.15f), // bronze
    PathTraceMaterial.plastic(0.05f, 0.18f, 0.55f, 0.08f), // blue lacquer
    PathTraceMaterial.plastic(0.60f, 0.04f, 0.05f, 0.08f), // red lacquer
].map { scene.material(it) }
for (z in -12..6) for (x in -10..10) {
    val (x0, z0) = x.toFloat() to z.toFloat()
    scene.quad(
        Vector3f(x0, 0f, z0),
        Vector3f(x0, 0f, z0 + 1),
        Vector3f(x0 + 1, 0f, z0 + 1),
        Vector3f(x0 + 1, 0f, z0),
        if ((x + z) and 1 == 0) dark else light,
    )
}

// The fold at its start, half-way through the green stage, and folded; both the model and the tracer are y-up.
for ((slot, progress) in [0.0, 1.5, 3.0].withIndex()) {
    val shape = route.at(progress)
    val lowest = cube.cells.minOf { c -> CubeFace.entries.minOf { f -> shape.faceCorners(c.index, f).minOf { it.y } } }
    val shift = (slot - 1) * 4.2f
    fun place(p: Vector3d) = Vector3f(p.x.toFloat() + shift, (p.y - lowest).toFloat(), p.z.toFloat())
    for (c in cube.cells) for (face in CubeFace.entries) {
        val (a, b, cc, d) = shape.faceCorners(c.index, face).map { place(it) }
        scene.quad(a, b, cc, d, metals[c.index])
    }
}

val camera = Camera(renderer).also {
    it.at.set(2.0f, 4.4f, 12.5f)
    it.target.set(0f, 1.0f, 0f)
    it.p.fov = 0.62
}
val environment = PathTraceEnvironment.fromFile("public/docs/assets/fabricate_demo/venice_sunset_1k.exr")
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

