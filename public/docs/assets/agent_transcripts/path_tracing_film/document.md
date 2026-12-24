# Field Document: path_tracing_film

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="film_renderer" index="0" -->

```edn [field-box id="film_renderer" role="properties"]
{"id" "film_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["film_room"] "properties" {"children" #{#afield/box "film_room"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "film_renderer_code_.kt" "lines" 11 "characters" 266 "sha256" "7b77b36ff96161764e5ccc9fca58296a6f31e27d3d8497deb186a8794ef2551a"}]}
```

```kotlin [field-property box="film_renderer" name="code" path="film_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
once.renderer {
    window = Window("Field · a room lit by a film", false, Rect(0.0, 0.0, 640.0, 400.0))
    Renderer(window)
}
start(renderer::run)
```

## 2. a dark room with a screen in it

<!-- field-box id="film_room" index="1" -->

```edn [field-box id="film_room" role="properties"]
{"id" "film_room" "index" 1 "name" "a dark room with a screen in it" "parents" ["root" "film_renderer"] "children" ["film_projector" "film_leaves"] "properties" {"children" #{#afield/box "film_projector" #afield/box "film_leaves"} "parents" #{#afield/box "root" #afield/box "film_renderer"} "name" "a dark room with a screen in it" "_tombstone" false "frame" #afield/rect [240.0 170.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "film_room_code_.kt" "lines" 72 "characters" 2842 "sha256" "212cd57f504c4709f2dd2bfde3c48b90686a8b6bc57ec3957ac62287dc1f2efb"}]}
```

```kotlin [field-property box="film_room" name="code" path="film_room_code_.kt"]
import afield.geometry.mesh.decimate
import afield.graphics.scene.fabricated.*
import afield.graphics.scene.meshFromAnyFile
import afield.graphics.vulkan.util.Camera
import afield.math.linalg.Matrix4f

prop<PathTracingRenderer>(tracer)
prop<PathTraceScreen>(screen)

val scene = PathTraceScene()

// Colours are linear RGB; plastic ends with roughness.
val ground = scene.material(PathTraceMaterial.plastic(0.10f, 0.10f, 0.11f, 0.18f))
val plaster = scene.material(PathTraceMaterial.diffuse(0.75f, 0.73f, 0.70f))
val porcelain = scene.material(PathTraceMaterial.plastic(0.82f, 0.80f, 0.78f, 0.35f))
val gold = scene.material(PathTraceMaterial.metal(0.95f, 0.70f, 0.32f, 0.30f))

// The room: floor, back wall, left wall. The open sides are black.
scene.quad(Vector3f(-4.2f, 0f, -3f), Vector3f(-4.2f, 0f, 7f), Vector3f(8f, 0f, 7f), Vector3f(8f, 0f, -3f), ground)
scene.quad(Vector3f(-4.2f, 0f, -3f), Vector3f(8f, 0f, -3f), Vector3f(8f, 6f, -3f), Vector3f(-4.2f, 6f, -3f), plaster)
scene.quad(
    Vector3f(-4.2f, 0f, 7f),
    Vector3f(-4.2f, 0f, -3f),
    Vector3f(-4.2f, 6f, -3f),
    Vector3f(-4.2f, 6f, 7f),
    plaster,
)

// The screen is the only light. Every picture shown on it has to be 400 by 252.
screen = scene.screen(
    bottomLeft = Vector3f(-3.2f, 0.6f, -2.9f),
    bottomRight = Vector3f(3.2f, 0.6f, -2.9f),
    topRight = Vector3f(3.2f, 4.632f, -2.9f),
    topLeft = Vector3f(-3.2f, 4.632f, -2.9f),
    width = 400,
    height = 252,
    brightness = 6f,
)

// The audience: one laser scan, cut down to a few thousand triangles, in two rows facing the screen.
val rabbit = meshFromAnyFile("public/docs/assets/spectral_geometry/bun_zipper.ply").decimate(4000)
fun sit(x: Float, z: Float, size: Float, turn: Float, material: Int) {
    val place = Matrix4f().translate(x, -0.033f * size, z).rotateY(turn - PI.toFloat() / 2).scale(size)
    scene.importTriMesh(rabbit, material, place)
}
sit(-2.3f, -0.6f, 7.5f, 0.10f, porcelain)
sit(-0.4f, -0.9f, 8.5f, -0.05f, porcelain)
sit(1.7f, -0.5f, 7.5f, -0.20f, gold)
sit(-1.3f, 1.3f, 9.0f, 0.12f, porcelain)
sit(1.0f, 1.4f, 7.5f, -0.10f, porcelain)

val camera = Camera(renderer).also {
    it.at.set(4.9f, 1.7f, 3.6f)
    it.target.set(-0.9f, 1.55f, -1.4f)
    it.p.fov = 0.95
}
tracer = PathTracingRenderer(renderer, scene, PathTraceEnvironment.constant(0f), 640, 400, camera, name = "film-room")
tracer.maxBounces = 3
tracer.samplesPerFrame = 1

// Blend the light over this many samples when the picture changes. Zero shows each picture's light alone.
tracer.lightHistory = 16

// Radiance of the lines drawn around the pieces of the picture; zero hides them.
tracer.leafOverlay = 0.6f

tracer.exposure = 1.4f
tracer.showEnvironment = false
tracer.background = Vector4f(0f, 0f, 0f, 1f)
tracer.install()
tracer.blitToScreen()
println("${tracer.triangleCount} triangles, one light")
```

## 3. where the light samples go

<!-- field-box id="film_leaves" index="2" -->

### Narrative

From `code`

The picture showing at this moment, with an edge drawn wherever two pixels belong to different pieces.

```edn [field-box id="film_leaves" role="properties"]
{"id" "film_leaves" "index" 2 "name" "where the light samples go" "parents" ["root" "film_room"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "film_room"} "name" "where the light samples go" "_tombstone" false "frame" #afield/rect [780.0 300.0 340.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "film_leaves_code_.kt" "lines" 13 "characters" 630 "sha256" "e001c6cd30ae7c34b39bfcd74b998dea73fd310649ab4ebc77c2df75130093f6"}]}
```

```kotlin [field-property box="film_leaves" name="code" path="film_leaves_code_.kt"]
// The picture showing at this moment, with an edge drawn wherever two pixels belong to different pieces.
val picture = screen.picture
val leaves = picture.leaves
val scale = 3
val large = picture.image.resize(400 * scale, 252 * scale)
fun leafAt(x: Int, y: Int) = leaves.leafAt((x + 0.5f) / large.width, (y + 0.5f) / large.height)
val cut = large.mapIndexed { x, y, _, value ->
    val here = leafAt(x, y)
    val edge = here != leafAt(minOf(x + 1, large.width - 1), y) || here != leafAt(x, minOf(y + 1, large.height - 1))
    if (edge) 0.45f + 0.55f * value else value
}
display("leaves", cut)
println("${leaves.count} pieces")
```

## 4. run the film

<!-- field-box id="film_projector" index="3" -->

```edn [field-box id="film_projector" role="properties"]
{"id" "film_projector" "index" 3 "name" "run the film" "parents" ["root" "film_room"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "film_room"} "name" "run the film" "_tombstone" false "frame" #afield/rect [440.0 300.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "film_projector_code_.kt" "lines" 21 "characters" 869 "sha256" "ebe55e89f55db691455c72597375c9b4f55ff68f406aa8f3efd38fd179822516"}]}
```

```kotlin [field-property box="film_projector" name="code" path="film_projector_code_.kt"]
import afield.media.video.videoFrames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Annabelle Whitford's serpentine dance, filmed for Edison in 1895 and tinted by hand.
val film = "python/fieldcv/samples/annabelle_serpentine_dance.mp4"
val picturesPerSecond = 10.0
val projector = screen

frames {
    // Decoding and cutting up the picture happen on a worker; the tracer takes the newest one each frame.
    withContext(Dispatchers.Default) {
        while (true) {
            for (picture in videoFrames(film, width = 480, fps = picturesPerSecond, start = 7.8, duration = 13.3)) {
                // Keep the dancer and the dark behind her, not the bright stage under her feet.
                projector.show(picture.crop(40, 12, 400, 252))
                delay((1000 / picturesPerSecond).toLong())
            }
        }
    }
}
```

