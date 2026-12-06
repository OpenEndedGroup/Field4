# Field Document: shaded_relief_3d

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="srb_renderer" index="0" -->

```edn [field-box id="srb_renderer" role="properties"]
{"id" "srb_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["srb_block"] "properties" {"children" #{#afield/box "srb_block"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "srb_renderer_code_.kt" "lines" 14 "characters" 241 "sha256" "e3d447585b6f55259a4f6218eb636c9669ba40e3edf7d31ea361e55860e0b355"}]}
```

```kotlin [field-property box="srb_renderer" name="code" path="srb_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
Options.profiling = false

once.renderer {
    window = Window("Relief block")
    Renderer(window)
}

start(renderer::run)
```

## 2. relief block

<!-- field-box id="srb_block" index="1" -->

### Narrative

From `code`

relief block: Corsica as a solid block under the renderer, its top textured with the shaded relief
(slope light, cast shadows, ambient occlusion and the hypsometric colours) from the zoom 11 tiles,
about 57 m a sample, at four times its true steepness. Drag in the window to orbit, scroll to
zoom; "turn" spins it on its own, and the sun sliders re-light the texture (a few seconds a move,
worked out off the render loop). Needs the renderer box as its parent.

```edn [field-box id="srb_block" role="properties"]
{"id" "srb_block" "index" 1 "name" "relief block" "parents" ["root" "srb_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "srb_renderer"} "name" "relief block" "_tombstone" false "frame" #afield/rect [40.0 200.0 300.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "srb_block_vertex_.glsl" "lines" 16 "characters" 353 "sha256" "3dfe4c607acd99d8e3304c43cb5bb41422a7554677374210e1e9ac05a2b5569a"} {"name" "fragment" "language" "glsl" "path" "srb_block_fragment_.glsl" "lines" 39 "characters" 1370 "sha256" "55b14c1b575b4af029a0401ba8010827e2342e49f9cc53883342016298ee7d79"} {"name" "code" "language" "kotlin" "path" "srb_block_code_.kt" "lines" 98 "characters" 3540 "sha256" "1c61e05c301ec714476bc719bd1ef86d7b15d17666a6690610c25cc586f09385"}]}
```

```glsl [field-property box="srb_block" name="vertex" path="srb_block_vertex_.glsl"]
#version 450
layout(location = 0) in vec3 pos;

layout(location = 0) out vec3 world;

layout(push_constant) uniform matrices {
    mat4 p;
    mat4 m;
    vec2 size; // the block's extent in x and z, grid units
    float base; // how far the floor sits below the sea
} pc;

void main() {
    gl_Position = pc.p * pc.m * vec4(pos, 1);
    world = pos;
}
```

```glsl [field-property box="srb_block" name="fragment" path="srb_block_fragment_.glsl"]
#version 450
layout(location = 0) in vec3 world;
layout(location = 0) out vec4 fragColor;

layout(set = 0, binding = 0) uniform sampler2D reliefTexture;

layout(push_constant) uniform matrices {
    mat4 p;
    mat4 m;
    vec2 size;
    float base;
} pc;

void main() {
    vec2 half_ = pc.size * 0.5;
    float e = 0.1;
    if (world.y < -pc.base + e) {
        // the floor
        fragColor = vec4(0.16, 0.13, 0.11, 1);
        return;
    }
    bool wallX = abs(abs(world.x) - half_.x) < e;
    bool wallZ = abs(abs(world.z) - half_.y) < e;
    if (wallX || wallZ) {
        // the walls: wavy strata of earth, darker with depth, each face lit a little differently
        float along = wallZ ? world.x : world.z;
        float depth = clamp(-world.y / pc.base, 0.0, 1.0);
        float band = fract(world.y * 0.045 + 0.35 * sin(along * 0.0105) + 0.15 * sin(along * 0.0335));
        vec3 light = vec3(0.70, 0.60, 0.47);
        vec3 dark = vec3(0.47, 0.38, 0.29);
        vec3 earth = mix(light, dark, smoothstep(0.35, 0.65, band)) * (1.0 - 0.35 * depth);
        float face = wallZ ? (world.z > 0.0 ? 1.0 : 0.6) : (world.x > 0.0 ? 0.78 : 0.86);
        fragColor = vec4(earth * face, 1);
        return;
    }
    // the top: the shaded relief, one texel a sample
    vec2 uv = world.xz / pc.size + 0.5;
    fragColor = vec4(texture(reliefTexture, uv).rgb, 1);
}
```

```kotlin [field-property box="srb_block" name="code" path="srb_block_code_.kt"]
/*
relief block: Corsica as a solid block under the renderer, its top textured with the shaded relief
(slope light, cast shadows, ambient occlusion and the hypsometric colours) from the zoom 11 tiles,
about 57 m a sample, at four times its true steepness. Drag in the window to orbit, scroll to
zoom; "turn" spins it on its own, and the sun sliders re-light the texture (a few seconds a move,
worked out off the render loop). Needs the renderer box as its parent.
*/
import afield.geometry.terrain.*
import afield.graphics.vulkan.util.Camera
import afield.graphics.vulkan.util.OrbitControls

// lighting the whole island at zoom 11 takes several seconds, longer on a busy machine
watchdog = 180

val map =
    Heightmap.terrariumArea(zoom = 11, west = 8.50, south = 41.33, east = 9.60, north = 43.05)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
val zScale = map.trueZScale(4.0)

// the shaded relief, one texel a sample, into a buffer the texture re-reads when it changes
var relief = Relief(map, ReliefStyle(sunAzimuth = 315.0, sunAltitude = 30.0, zScale = zScale, aoRadius = 60.0))
val picture = relief.image(ReliefLayer.SHADED)
val texels = picture.rgba()
val stream = StreamingTexture(texels, picture.width, picture.height)
// bound by name to the fragment shader's `sampler2D reliefTexture`
prop<LoadedTexture>(reliefTexture) = stream
stream.transferNow()

// the block: surface (every fourth sample each way), walls and floor, 120 units below the sea
val base = 120.0
val block = map.reliefBlock(zScale, base = base, step = 4)
var m = Mesh()
var module = moduleHere()
module += "block" to m
renderer += "relief block" to module

m.set(block.vertexCount, block.triangleCount) {
    for (k in 0 until block.vertexCount) pos.add(block.x(k), block.y(k), block.z(k))
    for (t in 0 until block.triangleCount) tri.add(
        block.indices[3 * t],
        block.indices[3 * t + 1],
        block.indices[3 * t + 2],
    )
}

// low over the south end, the near wall in front, the mountains in profile; north away from the eye
val camera = Camera()
camera.at = vec(250, 420, 1750)
camera.target = vec(20, -400, 700)
// the block is hundreds of units across: a near plane of 10 keeps the depth buffer fine enough
// that the sea does not fight the floor below it
camera.p.zNear = 20.0
camera.p.zFar = 12000.0
m.p = camera.p
m.m = camera.m
val size = vec(map.width - 1.0, map.height - 1.0)
m.size = { size }
m.base = { base.toFloat() }
val controls = OrbitControls(camera = camera)

var turn = 0.0
var dirty = false
var lighting = false
// re-light on another thread: shadows and slope light only, the ambient occlusion is kept
fun relight(azimuth: Double, altitude: Double) {
    if (lighting) return
    lighting = true
    Thread {
        relief = relief.withSun(azimuth, altitude)
        relief.image(ReliefLayer.SHADED).rgba(texels)
        dirty = true
        lighting = false
    }.start()
}

var azimuth = 315.0
var altitude = 30.0
controlGroup("Relief block") {
    slider("sun azimuth", min = 0.0, max = 360.0, initialValue = azimuth) {
        azimuth = it
        relight(azimuth, altitude)
    }
    slider("sun altitude", min = 3.0, max = 80.0, initialValue = altitude) {
        altitude = it
        relight(azimuth, altitude)
    }
    slider("turn (degrees a frame)", min = 0.0, max = 1.0, initialValue = turn) { turn = it }
}

loop {
    if (dirty) {
        dirty = false
        stream.uploadNow()
    }
    if (turn > 0.0) camera.rotateAroundTarget(Math.toRadians(turn), vec(0, 1, 0))
}
```

