# Field Document: glass_that_throws_a_picture

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 6 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. glass for a painting

<!-- field-box id="glass_painting" index="0" -->

```edn [field-box id="glass_painting" role="properties"]
{"id" "glass_painting" "index" 0 "name" "glass for a painting" "parents" ["root"] "children" ["glass_wall" "glass_rays"] "properties" {"children" #{#afield/box "glass_wall" #afield/box "glass_rays"} "parents" #{#afield/box "root"} "name" "glass for a painting" "_tombstone" false "frame" #afield/rect [40.0 40.0 320.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "glass_painting_code_.kt" "lines" 19 "characters" 749 "sha256" "35fee45e760e02601d8954ab3f9d09952f6e56ae47f852f50079a8e488ef5c90"}]}
```

```kotlin [field-property box="glass_painting" name="code" path="glass_painting_code_.kt"]
import afield.media.image.*
import afield.simulation.optics.*

prop<CausticGlass>(glass)

// a photograph's numbers are for a screen; toLinear() turns them into amounts of light
val painting = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear()

// a pane 100 mm wide, for a wall 200 mm away
glass = causticGlass(painting, width = 100.0, distance = 200.0, resolution = 384)
println(glass)

// light from a source a fifth of the sun's size, traced through the finished pane
val light = glass.picture(pixels = 420, beam = glass.shine(rays = 4_000_000, spread = 0.1))
showImgGrid(
    "the glass: brighter is thicker" to glass.thickness.normalized(),
    "the light it throws" to (light * 0.35f).toSrgb(),
    cellSide = 420,
)
```

## 2. move the wall, launch me

<!-- field-box id="glass_wall" index="1" -->

### Narrative

From `code`

Launch it (Alt-R). The wall travels away from the glass and back until you drag the slider.

```edn [field-box id="glass_wall" role="properties"]
{"id" "glass_wall" "index" 1 "name" "move the wall, launch me" "parents" ["root" "glass_painting"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "glass_painting"} "name" "move the wall, launch me" "_tombstone" false "frame" #afield/rect [40.0 720.0 320.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "glass_wall_code_.kt" "lines" 22 "characters" 870 "sha256" "2b5d2e18fafa18f09efa155c1810034659eb98abfea28d1109c72907ece052cb"}]}
```

```kotlin [field-property box="glass_wall" name="code" path="glass_wall_code_.kt"]
// Launch it (Alt-R). The wall travels away from the glass and back until you drag the slider.
import afield.media.image.*
import afield.simulation.optics.*

val beam = glass.shine(rays = 3_000_000, spread = 0.1)
var wall = 200.0
var travelling = true
controlGroup("wall", restoreValues = false) {
    checkbox("travelling", true) { travelling = it }
    slider("distance (mm)", 20.0, 480.0, 1.0, wall) {
        wall = it
        // taking hold of the wall stops it travelling, and clears the checkbox
        travelling = false
        setControl("travelling", false, channel = "wall")
    }
}

loop {
    val distance = if (travelling) 250 - 230 * cos(AnimationClock.nowSeconds() * 0.45) else wall
    val light = glass.picture(distance, pixels = 420, margin = 0.12, beam = beam)
    showImg((light * 0.35f).clamp().toSrgb(), caption = "wall at ${distance.f0} mm")
}
```

## 3. renderer for the lamp

<!-- field-box id="glass_renderer" index="2" -->

```edn [field-box id="glass_renderer" role="properties"]
{"id" "glass_renderer" "index" 2 "name" "renderer for the lamp" "parents" ["root"] "children" ["glass_lamp"] "properties" {"children" #{#afield/box "glass_lamp"} "parents" #{#afield/box "root"} "name" "renderer for the lamp" "_tombstone" false "frame" #afield/rect [1880.0 40.0 320.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "glass_renderer_code_.kt" "lines" 10 "characters" 285 "sha256" "95c346a73967ef0fdcd7ad23c5e7b03a6c97815331e4011aa690d158dae6d5af"}]}
```

```kotlin [field-property box="glass_renderer" name="code" path="glass_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
once.renderer {
    window = Window("Field · Glass in front of a lamp", initialDimensions = Rect(80.0, 80.0, 1280.0, 720.0))
    Renderer(window)
}
start(renderer::run)
```

## 4. glass for a drawing

<!-- field-box id="glass_drawing" index="3" -->

```edn [field-box id="glass_drawing" role="properties"]
{"id" "glass_drawing" "index" 3 "name" "glass for a drawing" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "glass for a drawing" "_tombstone" false "frame" #afield/rect [960.0 720.0 320.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "glass_drawing_code_.kt" "lines" 26 "characters" 890 "sha256" "38eb885ae1c698de51d0b78cada9b453938334b79951c63b6ef8d87ba68ec96a"}]}
```

```kotlin [field-property box="glass_drawing" name="code" path="glass_drawing_code_.kt"]
import afield.media.image.*
import afield.simulation.optics.*

// any lines will do: here a ten-petalled rose in a ring
fun polar(radius: (Double) -> Double) =
    FLine().also { line ->
        for (i in 0..1440) {
            val a = i * PI / 360
            val x = 256 + radius(a) * cos(a)
            val y = 256 + radius(a) * sin(a)
            if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
    }
val rose = polar { 190 * cos(2.5 * it) }
val ring = polar { 225.0 }

val drawing = Img.zeros(512, 512).drawFLines([rose, ring], color = Vec4(1f, 1f, 1f, 1f), thickness = 12.0)
val pane = causticGlass(drawing, resolution = 512)
println(pane)

val light = pane.picture(pixels = 420, beam = pane.shine(rays = 4_000_000, spread = 0.1))
showImgGrid(
    "the glass" to pane.thickness.normalized(),
    "the light it throws" to (light * 0.12f).toSrgb(),
    cellSide = 420,
)
```

## 5. follow the rays

<!-- field-box id="glass_rays" index="4" -->

```edn [field-box id="glass_rays" role="properties"]
{"id" "glass_rays" "index" 4 "name" "follow the rays" "parents" ["root" "glass_painting"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "glass_painting"} "name" "follow the rays" "_tombstone" false "frame" #afield/rect [960.0 40.0 320.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "glass_rays_code_.kt" "lines" 22 "characters" 726 "sha256" "b732959e2de1307eb15cceade3a1ecffa73337846eb278070996240faacfd8be"}]}
```

```kotlin [field-property box="glass_rays" name="code" path="glass_rays_code_.kt"]
import afield.simulation.optics.*

// 60,000 rays leave the glass; draw where they all land, and the whole path of a few hundred
val beam = glass.shine(rays = 60_000)
val landed = FLine()
for (ray in beam.toFLines(glass.distance, 60_000)) landed.moveTo(ray.nodes.last().to)
landed.pointed = true
landed.stroked = false
landed.pointSize = 0.5
landed.color = Vec4(1f, 0.95f, 0.8f, 0.8f)

val paths = beam.toFLines(glass.distance, 400)
paths.forEach { it.color = Vec4(1f, 0.8f, 0.35f, 0.25f) }

three {
    background("#0b0b0e")
    mesh(glass.mesh, wireframe = false, opacity = 0.55)
    lines(landed)
    lines(paths)
    fitTo(Vec3(-55f, -60f, -200f), Vec3(55f, 60f, 0f))
    camera(yaw = 52.0, pitch = 12.0, padding = 0.8)
}
```

## 6. a real lamp

<!-- field-box id="glass_lamp" index="5" -->

### Narrative

From `code`

Needs the renderer above running. The picture settles over the first minute.

```edn [field-box id="glass_lamp" role="properties"]
{"id" "glass_lamp" "index" 5 "name" "a real lamp" "parents" ["root" "glass_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "glass_renderer"} "name" "a real lamp" "_tombstone" false "frame" #afield/rect [1880.0 220.0 320.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "glass_lamp_code_.kt" "lines" 78 "characters" 3401 "sha256" "aafb5a045559ebd7a3e13c54054c9283ce3a970cd6a810e9a9877764b0d7de10"}]}
```

```kotlin [field-property box="glass_lamp" name="code" path="glass_lamp_code_.kt"]
// Needs the renderer above running. The picture settles over the first minute.
import afield.graphics.scene.fabricated.*
import afield.graphics.vulkan.util.Camera
import afield.media.image.*
import afield.simulation.optics.*

prop<PathTracingRenderer>(tracer)

// this pane is for a small lamp 400 mm behind it, not for the sun
val painting = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear()
val pane = causticGlass(painting, resolution = 384, light = LightSource.Point(400.0))

// one unit in the scene is 100 mm
val scene = PathTraceScene()
val plaster = PathTraceMaterial.diffuse(0.8f, 0.78f, 0.74f)
val table = scene.material(PathTraceMaterial.diffuse(0.32f, 0.2f, 0.12f))
val card = scene.material(PathTraceMaterial.diffuse(0.05f, 0.05f, 0.055f))
val filament = scene.material(PathTraceMaterial.emissive(5200f, 4600f, 3600f))
scene.importTriMesh(pane.mesh, scene.material(PathTraceMaterial.glass(1.49f)), Matrix4f().scale(0.01f))

fun at(x: Number, y: Number, z: Number) = Vector3f(x.f, y.f, z.f)
fun upright(x0: Number, y0: Number, x1: Number, y1: Number, z: Number, material: Int) =
    scene.quad(at(x0, y0, z), at(x1, y0, z), at(x1, y1, z), at(x0, y1, z), material)

upright(-30, -1.2, 12, 9, -2, scene.material(plaster))
scene.quad(at(-30, -1.2, -2), at(-30, -1.2, 12), at(12, -1.2, 12), at(12, -1.2, -2), table)

// traceLight follows the lamp's light through the pane, and the wall glows where it lands.
// The lamp is 8 mm across, 1.15 degrees as seen from the pane.
val light = pane.picture(pixels = 400, margin = 0.1, beam = pane.shine(rays = 8_000_000, spread = 1.15))
val lit = scene.liveImage(light.width, light.height)
lit.show(light, linear = true)
val glow = scene.material(
    plaster.copy(emissionRed = 0.42f, emissionGreen = 0.36f, emissionBlue = 0.27f, emissionTexture = lit.index),
)
val pw = pane.pictureWidth * 0.6 / 100
val ph = pw * light.height / light.width
scene.texturedQuad(at(-pw, -ph, -1.9995), at(pw, -ph, -1.9995), at(pw, ph, -1.9995), at(-pw, ph, -1.9995), glow)

// the card the pane is mounted in: four strips around it
val w = pane.width / 200
val h = pane.height / 200
upright(-0.9, -1.2, -w, 0.9, 0, card)
upright(w, -1.2, 0.9, 0.9, 0, card)
upright(-w, h, w, 0.9, 0, card)
upright(-w, -1.2, w, -h, 0, card)

// the lamp: a bright disc 8 mm across, at the back of a dark tube
for (i in 0 until 24) {
    fun rim(k: Int, r: Double, z: Double) = at(r * cos(k * PI / 12), r * sin(k * PI / 12), z)
    scene.triangle(at(0, 0, 4), rim(i, 0.04, 4.0), rim(i + 1, 0.04, 4.0), filament)
    scene.triangle(at(0, 0, 4.1), rim(i, 0.17, 4.1), rim(i + 1, 0.17, 4.1), card)
    scene.quad(rim(i, 0.17, 3.0), rim(i + 1, 0.17, 3.0), rim(i + 1, 0.17, 4.1), rim(i, 0.17, 4.1), card)
}

val camera = Camera(renderer).also {
    it.at.set(4.4f, 0.7f, 2.5f)
    it.target.set(0.1f, -0.15f, -1.1f)
    it.p.fov = 0.52
}
tracer = PathTracingRenderer(
    renderer,
    scene,
    PathTraceEnvironment.constant(0.014f),
    width = 1280,
    height = 720,
    camera = camera,
).install()
tracer.maxBounces = 6
tracer.exposure = 5f
// a path that finds the lamp through the glass by luck repeats what traceLight has already counted
tracer.indirectClamp = 0.3f
tracer.blitToScreen()
println("${tracer.backend}: ${tracer.triangleCount} triangles")
frames {
    while (tracer.samples < 300) frame()
    println("lamp scene: ${tracer.samples} samples")
}
```

