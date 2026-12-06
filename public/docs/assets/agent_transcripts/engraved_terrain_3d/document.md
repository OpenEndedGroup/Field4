# Field Document: engraved_terrain_3d

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 5 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="eat_renderer" index="0" -->

```edn [field-box id="eat_renderer" role="properties"]
{"id" "eat_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["eat_layers"] "properties" {"children" #{#afield/box "eat_layers"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "eat_renderer_code_.kt" "lines" 14 "characters" 245 "sha256" "8e3a2670b232906acd2bc4c2da767445c4657fa09638013bc561bf05bc85dbdb"}]}
```

```kotlin [field-property box="eat_renderer" name="code" path="eat_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
Options.profiling = false

once.renderer {
    window = Window("Engraved terrain")
    Renderer(window)
}

start(renderer::run)
```

## 2. atlas layers

<!-- field-box id="eat_layers" index="1" -->

### Narrative

From `code`

atlas layers: the parent of the terrain and the draped plate. It owns the FLineLayers the plate is
drawn into and the Camera both boxes share, publishes them to the boxes beneath it, and uploads
the lines once a frame. Needs the renderer box as its parent.

```edn [field-box id="eat_layers" role="properties"]
{"id" "eat_layers" "index" 1 "name" "atlas layers" "parents" ["root" "eat_renderer"] "children" ["eat_strokes" "eat_terrain" "eat_plate"] "properties" {"children" #{#afield/box "eat_strokes" #afield/box "eat_terrain" #afield/box "eat_plate"} "parents" #{#afield/box "root" #afield/box "eat_renderer"} "name" "atlas layers" "_tombstone" false "frame" #afield/rect [40.0 200.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "eat_layers_code_.kt" "lines" 33 "characters" 1210 "sha256" "6690f6febd10a7de261e545eba783f5d2c5f989cd609c6319383bca2eb3a5c5e"}]}
```

```kotlin [field-property box="eat_layers" name="code" path="eat_layers_code_.kt"]
/*
atlas layers: the parent of the terrain and the draped plate. It owns the FLineLayers the plate is
drawn into and the Camera both boxes share, publishes them to the boxes beneath it, and uploads
the lines once a frame. Needs the renderer box as its parent.
*/
import afield.graphics.vulkan.util.Camera

prop<FLineLayers>(flineLayers)
prop<Camera>(flineCamera)

once.flineLayers { FLineLayers(renderer, samplesPerCubic = 16) }

// The plate's x and y become the ground plane; height is up (+y). Looking down on the island from
// the south-west, high enough to see over the ridges.
once.flineCamera {
    Camera(renderer).apply {
        at = vec(95, 125, 300)
        target = vec(95, 0, 175)
        up = vec(0, 1, 0)
        /*
        the default near plane (0.001) leaves the depth buffer a couple of units coarse
        out at the island, more than the strokes' lift; a near plane of 1 makes it a
        few thousandths, so a draped stroke wins against the slope it lies on
        */
        p.zNear = 1.0
        p.zFar = 4000.0
    }
}

// WASD/arrows move, E/C rise and fall, R resets, while the renderer window has focus.
var kc by keyCamera(camera = flineCamera)

loop { flineLayers.upload() }
```

## 3. draped plate

<!-- field-box id="eat_plate" index="2" -->

### Narrative

From `code`

draped plate: the engraving of the same heightmap, lifted onto the terrain and drawn by the
strokes box into the shared FLineLayers. Needs "atlas layers" as its parent.

```edn [field-box id="eat_plate" role="properties"]
{"id" "eat_plate" "index" 2 "name" "draped plate" "parents" ["root" "eat_layers"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "eat_layers"} "name" "draped plate" "_tombstone" false "frame" #afield/rect [480.0 360.0 200.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "eat_plate_code_.kt" "lines" 17 "characters" 808 "sha256" "76b569cb8c19efd3a58d8d5b603b1ee372d48e652a6b99c9de5f0309fcb955b4"}]}
```

```kotlin [field-property box="eat_plate" name="code" path="eat_plate_code_.kt"]
/*
draped plate: the engraving of the same heightmap, lifted onto the terrain and drawn by the
strokes box into the shared FLineLayers. Needs "atlas layers" as its parent.
*/
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(2)

// in 3D the shading already shows the light, so hachure every slope that is not flat, the
// shadowed side still heavier, a little closer together than on the flat plate
val plate = engrave(map, EngravingStyle(crossHatchSlope = 1.2, minDarkness = 0.06, hatchSpacing = 1.2))
val draped = drape(plate.all(), map, zScale = 40.0)

flineLayers.lines.clear()
flineLayers.lines += draped
print("${draped.size} strokes draped over the terrain")
```

## 4. terrain

<!-- field-box id="eat_terrain" index="3" -->

### Narrative

From `code`

terrain: the heightmap as a triangle mesh under the shared camera, every vertex coloured by
terrainColour (the wash style, lit from the north-west). The "colour" slider runs from bare paper
to the full style. Needs "atlas layers" as its parent.

```edn [field-box id="eat_terrain" role="properties"]
{"id" "eat_terrain" "index" 3 "name" "terrain" "parents" ["root" "eat_layers"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "eat_layers"} "name" "terrain" "_tombstone" false "frame" #afield/rect [260.0 360.0 200.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "eat_terrain_code_.kt" "lines" 45 "characters" 1442 "sha256" "39b1bfd305502962a9728d297369383899f8c7ed998f4658ec461dadf95e574e"} {"name" "vertex" "language" "glsl" "path" "eat_terrain_vertex_.glsl" "lines" 16 "characters" 412 "sha256" "80c1dc6f5270523b6151f44192efc30acdf4388a20e9c7b9f3bf7ef1527cf9da"} {"name" "fragment" "language" "glsl" "path" "eat_terrain_fragment_.glsl" "lines" 7 "characters" 130 "sha256" "0d9ef806f590a339e7d9b750d7dd70064a3355e5bd95a92ee08d2ad9ec88cbd3"}]}
```

```kotlin [field-property box="eat_terrain" name="code" path="eat_terrain_code_.kt"]
/*
terrain: the heightmap as a triangle mesh under the shared camera, every vertex coloured by
terrainColour (the wash style, lit from the north-west). The "colour" slider runs from bare paper
to the full style. Needs "atlas layers" as its parent.
*/
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(2)
val zScale = 40.0
var style = WashStyle.HEIGHTENED
var colour = 1.0

var m = Mesh()
var module = moduleHere()
module += "terrain" to m
renderer += "atlas terrain" to module

m.p = flineCamera.p
m.m = flineCamera.m

// One vertex per sample, two triangles per grid cell; the sea is held flat at sea level.
fun build() {
    val w = map.width
    val h = map.height
    m.set(w * h, 2 * (w - 1) * (h - 1)) {
        for (j in 0 until h) for (i in 0 until w) {
            val height = maxOf(map[i, j], map.seaLevel) - map.seaLevel
            pos.add(i, height * zScale, j)
            val c = terrainColour(map, i.toDouble(), j.toDouble(), style, colour)
            col.add(c.x, c.y, c.z, 1.0)
        }
        for (j in 0 until h - 1) for (i in 0 until w - 1) {
            val k = j * w + i
            tri.add(k, k + 1, k + w)
            tri.add(k + 1, k + w + 1, k + w)
        }
    }
}

slider("colour", min = 0.0, max = 1.0, initialValue = colour) {
    colour = it
    build()
}
build()
```

```glsl [field-property box="eat_terrain" name="vertex" path="eat_terrain_vertex_.glsl"]
#version 450
layout(location = 0) in vec3 pos; // plate x, height (up), plate y
layout(location = 1) in vec4 col; // the ground's washed and lit colour, 0..1

layout(location = 0) out vec4 fcol;

// The shared camera, supplied by the box through `m.p` and `m.m`
layout(push_constant) uniform matrices {
    mat4 p;
    mat4 m;
} pc;

void main() {
    gl_Position = pc.p * pc.m * vec4(pos, 1);
    fcol = col;
}
```

```glsl [field-property box="eat_terrain" name="fragment" path="eat_terrain_fragment_.glsl"]
#version 450
layout(location = 0) in vec4 fcol;
layout(location = 0) out vec4 uFragColor;

void main() {
    uFragColor = fcol;
}
```

## 5. strokes

<!-- field-box id="eat_strokes" index="4" -->

### Narrative

From `code`

strokes: every stroked line in the parent's FLineLayers, in one draw.

The vertex shader reads the stroke layer by buffer address and turns each segment (six
vertices) into a screen-space rectangle `thickness` pixels wide; the fragment shader cuts
a capsule out of it. Open them with the property switcher (`f1` or `ctrl-P`). Needs
"FLine layers" as its parent.

```edn [field-box id="eat_strokes" role="properties"]
{"id" "eat_strokes" "index" 4 "name" "strokes" "parents" ["root" "eat_layers"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "eat_layers"} "name" "strokes" "_tombstone" false "frame" #afield/rect [40.0 360.0 200.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "eat_strokes_vertex_.glsl" "lines" 98 "characters" 3601 "sha256" "fdf353f0758ebb1b3ae83e558fc0492c0bcb2766c7973d9e989f1c3633b7ab92"} {"name" "fragment" "language" "glsl" "path" "eat_strokes_fragment_.glsl" "lines" 20 "characters" 764 "sha256" "bb8aaf7551509978bd6b225ffc6a1233f6c64ae4d4c26f9410807867abdc7a9a"} {"name" "code" "language" "kotlin" "path" "eat_strokes_code_.kt" "lines" 42 "characters" 1427 "sha256" "a4d29928a5adfbf5e1e0966ec6f49ac4adf1e3df8694980cd09200acad47c218"}]}
```

```glsl [field-property box="eat_strokes" name="vertex" path="eat_strokes_vertex_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require

// One FLineLayers vertex, 32 bytes. In the stroke layer, vertex i and i + 1 make a
// segment unless i + 1 starts a new run, which it says with a negative w.
struct FLineVertex {
    vec4 position; // xyz: world position; w: thickness in pixels, negated on a run's first vertex
    vec4 color; // straight-alpha RGBA, 0..1
};

layout(std430, buffer_reference, buffer_reference_align = 16) readonly buffer FLineVertices {
    FLineVertex v[];
};

layout(push_constant) uniform StrokePC {
    mat4 p; // projection
    mat4 m; // model-view
    FLineVertices vertices;
    uint count; // vertices in the layer
    vec2 viewport; // framebuffer size, pixels
    float widthScale; // multiplies every thickness
    float depthBias; // fraction of its distance each stroke is pulled towards the eye
} pc;

layout(location = 0) out vec4 color;
layout(location = 1) out vec2 local; // pixels: x along the segment from its start, y across it
layout(location = 2) flat out vec2 lengthRadius; // pixels: segment length, half the stroke width

// Two triangles over a unit square; x runs along the segment, y across it.
const vec2 corners[6] = vec2[6](vec2(0, 0), vec2(1, 0), vec2(1, 1), vec2(0, 0), vec2(1, 1), vec2(0, 1));

void collapse() {
    gl_Position = vec4(0, 0, 2, 1); // outside the clip volume: the triangle is dropped
    color = vec4(0);
    local = vec2(0);
    lengthRadius = vec2(0);
}

void main() {
    uint s = uint(gl_VertexIndex) / 6u;
    vec2 corner = corners[gl_VertexIndex % 6];
    if (s + 1u >= pc.count) {
        collapse();
        return;
    }

    FLineVertex a = pc.vertices.v[s];
    FLineVertex b = pc.vertices.v[s + 1u];
    // b begins the next run.
    if (b.position.w < 0.0) {
        collapse();
        return;
    }

    // Polygon offset: slide each end a little along its line of sight, towards the eye.
    // It lands on the same pixel but in front of the surface it lies on, by an amount that
    // grows with distance, as depth precision shrinks.
    vec4 ea = pc.m * vec4(a.position.xyz, 1);
    vec4 eb = pc.m * vec4(b.position.xyz, 1);
    ea.xyz *= 1.0 - pc.depthBias;
    eb.xyz *= 1.0 - pc.depthBias;

    // Clip both ends, then pull an end that is behind the camera onto the near side.
    vec4 ca = pc.p * ea;
    vec4 cb = pc.p * eb;
    const float nearW = 1e-4;
    if (ca.w < nearW && cb.w < nearW) {
        collapse();
        return;
    }
    if (ca.w < nearW) ca = mix(ca, cb, (nearW - ca.w) / (cb.w - ca.w));
    if (cb.w < nearW) cb = mix(cb, ca, (nearW - cb.w) / (ca.w - cb.w));

    // Into pixels.
    vec2 sa = (ca.xy / ca.w * 0.5 + 0.5) * pc.viewport;
    vec2 sb = (cb.xy / cb.w * 0.5 + 0.5) * pc.viewport;
    vec2 d = sb - sa;
    float len = length(d);
    vec2 along = len > 1e-6 ? d / len : vec2(1, 0);
    vec2 across = vec2(-along.y, along.x);

    // A rectangle around the segment, one radius past each end for the round caps, plus a
    // pixel for the antialiased edge.
    float radius = 0.5 * max(abs(a.position.w), abs(b.position.w)) * pc.widthScale;
    float extent = radius + 1.0;
    float u = mix(-extent, len + extent, corner.x);
    float v = mix(-extent, extent, corner.y);
    vec2 pixel = sa + along * u + across * v;

    // Depth and colour follow the nearest point on the segment.
    float k = len > 1e-6 ? clamp(u / len, 0.0, 1.0) : 0.0;
    vec4 c = mix(ca, cb, k);

    gl_Position = vec4(pixel / pc.viewport * 2.0 - 1.0, c.z / c.w, 1.0);
    color = mix(a.color, b.color, k);
    local = vec2(u, v);
    lengthRadius = vec2(len, radius);
}
```

```glsl [field-property box="eat_strokes" name="fragment" path="eat_strokes_fragment_.glsl"]
#version 450

layout(location = 0) in vec4 color;
layout(location = 1) in vec2 local;
layout(location = 2) flat in vec2 lengthRadius;

layout(location = 0) out vec4 fragColor;

void main() {
    // Distance in pixels from the segment (a capsule, so joins and ends come out round).
    float len = lengthRadius.x;
    float radius = max(lengthRadius.y, 0.5); // thinner than a pixel draws a pixel, fainter
    float x = clamp(local.x, 0.0, len);
    float d = length(vec2(local.x - x, local.y));

    float coverage = clamp(radius + 0.5 - d, 0.0, 1.0) * min(1.0, lengthRadius.y / 0.5);
    if (coverage <= 0.0) discard;
    // Translucent strokes overlap at their joins, so a join reads a little darker there.
    fragColor = vec4(color.rgb, color.a * coverage);
}
```

```kotlin [field-property box="eat_strokes" name="code" path="eat_strokes_code_.kt"]
/*
strokes: every stroked line in the parent's FLineLayers, in one draw.

The vertex shader reads the stroke layer by buffer address and turns each segment (six
vertices) into a screen-space rectangle `thickness` pixels wide; the fragment shader cuts
a capsule out of it. Open them with the property switcher (`f1` or `ctrl-P`). Needs
"FLine layers" as its parent.
*/
val layers = flineLayers

var module = moduleHere {
    primitiveType = triangles
    depthWrite = false
}
var m = Mesh()
module += m named "strokes"
// Registered under the name every stroke box uses, so launching another one replaces
// this drawing rather than adding to it.
renderer += "fline strokes" to module

// Push constants, matched by name to StrokePC.
m.p = flineCamera.p
m.m = flineCamera.m
m.vertices = { layers.strokes.buffer }
m.count = { layers.strokes.count }
m.viewport = {
    val extent = renderer.swapChain.swapChainExtent
    vec(extent.width(), extent.height())
}
// the plate's hairlines are under a pixel wide, so draw them heavier
var widthScale = 3.5f
m.widthScale = { widthScale }
// pull every stroke 0.4% of its distance towards the eye, so the terrain it is draped on
// cannot hide it
var depthBias = 0.004f
m.depthBias = { depthBias }

// Six vertices for every segment, i.e. for every vertex but the last. The shader drops
// the ones that would join two runs.
loop {
    m.resize(6 * maxOf(0, layers.strokes.count - 1))
}
```

