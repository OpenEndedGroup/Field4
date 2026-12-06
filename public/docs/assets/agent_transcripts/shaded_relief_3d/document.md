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
(slope light, cast shadows, ambient occlusion and the hypsometric colours) at twice its true
steepness. Drag in the window to orbit, scroll to zoom; "turn" spins it on its own, and the sun
sliders re-light the texture. Needs the renderer box as its parent.

```edn [field-box id="srb_block" role="properties"]
{"id" "srb_block" "index" 1 "name" "relief block" "parents" ["root" "srb_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "srb_renderer"} "name" "relief block" "_tombstone" false "frame" #afield/rect [40.0 200.0 300.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "srb_block_vertex_.glsl" "lines" 16 "characters" 353 "sha256" "3dfe4c607acd99d8e3304c43cb5bb41422a7554677374210e1e9ac05a2b5569a"} {"name" "fragment" "language" "glsl" "path" "srb_block_fragment_.glsl" "lines" 35 "characters" 1148 "sha256" "7067e4234d7cc6c4c43a980011ec41b6576944715ae9faffb8ed410325c2afda"} {"name" "code" "language" "kotlin" "path" "srb_block_code_.kt" "lines" 84 "characters" 3090 "sha256" "bdb22b24606eea00e729ab9b0ea1850ad1f324689a938df8df690ea98a0165f0"}]}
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
    float e = 0.02;
    if (world.y < -pc.base + e) {
        // the floor
        fragColor = vec4(0.18, 0.15, 0.13, 1);
        return;
    }
    bool wallX = abs(abs(world.x) - half_.x) < e;
    bool wallZ = abs(abs(world.z) - half_.y) < e;
    if (wallX || wallZ) {
        // the walls: earth below the sea line, a paler band above it, each face lit a little differently
        float face = wallZ ? (world.z > 0.0 ? 0.95 : 0.55) : (world.x > 0.0 ? 0.7 : 0.8);
        vec3 earth = world.y < 0.0 ? mix(vec3(0.30, 0.24, 0.19), vec3(0.45, 0.37, 0.29), (world.y + pc.base) / pc.base)
        : vec3(0.62, 0.55, 0.44);
        fragColor = vec4(earth * face, 1);
        return;
    }
    // the top: the shaded relief, one texel per half sample
    vec2 uv = world.xz / pc.size + 0.5;
    fragColor = vec4(texture(reliefTexture, uv).rgb, 1);
}
```

```kotlin [field-property box="srb_block" name="code" path="srb_block_code_.kt"]
/*
relief block: Corsica as a solid block under the renderer, its top textured with the shaded relief
(slope light, cast shadows, ambient occlusion and the hypsometric colours) at twice its true
steepness. Drag in the window to orbit, scroll to zoom; "turn" spins it on its own, and the sun
sliders re-light the texture. Needs the renderer box as its parent.
*/
import afield.geometry.terrain.*
import afield.graphics.vulkan.util.Camera
import afield.graphics.vulkan.util.OrbitControls

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(1)
val zScale = map.trueZScale(2.0)

// the shaded relief, two texels a sample, into a buffer the texture re-reads when it changes
var relief = Relief(map, ReliefStyle(sunAzimuth = 315.0, sunAltitude = 30.0, zScale = zScale))
var picture = relief.image(ReliefLayer.SHADED, pixelsPerSample = 2.0)
val texels = picture.rgba()
val stream = StreamingTexture(texels, picture.width, picture.height)
// bound by name to the fragment shader's `sampler2D reliefTexture`
prop<LoadedTexture>(reliefTexture) = stream
stream.transferNow()

// the block: surface, walls and floor, 30 units below the sea
val block = map.reliefBlock(zScale, base = 30.0)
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

// looking at the island from the south-east, north away from the eye
val camera = Camera()
camera.at = vec(250, 160, 400)
camera.target = vec(0, -20, 0)
// the block is hundreds of units across: a near plane of 10 keeps the depth buffer fine enough
// that the sea does not fight the floor below it
camera.p.zNear = 10.0
camera.p.zFar = 4000.0
m.p = camera.p
m.m = camera.m
val size = vec(map.width - 1.0, map.height - 1.0)
m.size = { size }
m.base = { 30.0f }
val controls = OrbitControls(camera = camera)

var turn = 0.0
var dirty = false
// re-light: shadows and slope light only, the ambient occlusion is kept
fun relight(azimuth: Double, altitude: Double) {
    relief = relief.withSun(azimuth, altitude)
    relief.image(ReliefLayer.SHADED, pixelsPerSample = 2.0).rgba(texels)
    dirty = true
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

