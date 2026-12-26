# Field Document: plane_maps_gpu

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 7 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="pmg_renderer" index="0" -->

```edn [field-box id="pmg_renderer" role="properties"]
{"id" "pmg_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["pmg_map" "pmg_film"] "properties" {"children" #{#afield/box "pmg_map" #afield/box "pmg_film"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pmg_renderer_code_.kt" "lines" 13 "characters" 285 "sha256" "ae82b917e3e655c60f4ef32027d5d5d2c87984e591de7d7edaa7ee312309faef"}]}
```

```kotlin [field-property box="pmg_renderer" name="code" path="pmg_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
Options.profiling = false

once.renderer {
    window = Window("Field", initialDimensions = Rect(80.0, 60.0, 720.0, 800.0))
    Renderer(window)
}
start(renderer::run)
```

## 2. the film

<!-- field-box id="pmg_film" index="1" -->

```edn [field-box id="pmg_film" role="properties"]
{"id" "pmg_film" "index" 1 "name" "the film" "parents" ["root" "pmg_renderer"] "children" ["pmg_inside"] "properties" {"children" #{#afield/box "pmg_inside"} "parents" #{#afield/box "root" #afield/box "pmg_renderer"} "name" "the film" "_tombstone" false "frame" #afield/rect [840.0 200.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pmg_film_code_.kt" "lines" 26 "characters" 808 "sha256" "d589ec520a3829011bb114ebf1ad8e96298c8cd97226d4dd7e82b9acbf7a83b6"} {"name" "vertex" "language" "glsl" "path" "pmg_film_vertex_.glsl" "lines" 6 "characters" 175 "sha256" "378c003650b664682738f55fcf93754dbffab2fdd912106a4315d76db91f7893"} {"name" "fragment" "language" "glsl" "path" "pmg_film_fragment_.glsl" "lines" 10 "characters" 316 "sha256" "f5d8ba2bde75cc309b0e14de0fa72b03dd7dcd79558b3a92c3f0933034e4b3a7"}]}
```

```kotlin [field-property box="pmg_film" name="code" path="pmg_film_code_.kt"]
import afield.graphics.texture.video.*

// a hand-coloured serpentine dance, 1896
prop<VideoTexture>(film) = VideoTexture(renderer, pixelFormat = VideoDecodeFormat.RGBA8)
film.load("public/docs/assets/particle_video/source.mp4")
film.play()
renderer.renderList += "film" to film

// Drawn into a texture that has smaller copies of itself, for the boxes beneath to read.
prop<RenderToTexture>(screen) = RenderToTexture {
    width = 1024
    height = 768
    mipLevels = 11
    useDepth = false
}
screen.setDefaultSampler()
renderer.renderList += "screen" to screen.after(film)

val module = moduleHere { +screen }
module += "frame" to fullscreenTriangle(module)
screen += "film" to module

// back to the start just before the last frame
loop {
    if (film.timestamp > film.duration - 0.1) film.seek(0.0)
}
```

```glsl [field-property box="pmg_film" name="vertex" path="pmg_film_vertex_.glsl"]
#version 450
layout(location = 0) out vec2 uv;
void main() {
    uv = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
}
```

```glsl [field-property box="pmg_film" name="fragment" path="pmg_film_fragment_.glsl"]
#version 450
layout(set = 0, binding = 0) uniform sampler2D film;
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

void main() {
    // trim the ragged edges of the print
    vec2 at = mix(vec2(0.03, 0.04), vec2(0.96, 0.98), uv);
    color = vec4(pow(texture(film, at).rgb, vec3(2.2)), 1.0);
}
```

## 3. the map

<!-- field-box id="pmg_map" index="2" -->

```edn [field-box id="pmg_map" role="properties"]
{"id" "pmg_map" "index" 2 "name" "the map" "parents" ["root" "pmg_renderer"] "children" ["pmg_painting" "pmg_drawing"] "properties" {"children" #{#afield/box "pmg_painting" #afield/box "pmg_drawing"} "parents" #{#afield/box "root" #afield/box "pmg_renderer"} "name" "the map" "_tombstone" false "frame" #afield/rect [40.0 200.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pmg_map_code_.kt" "lines" 53 "characters" 1822 "sha256" "a9b6912669f964de5196efbe3b5154604f2b55f6ab0587948a76ee1ce215d042"}]}
```

```kotlin [field-property box="pmg_map" name="code" path="pmg_map_code_.kt"]
import afield.geometry.marbling.*
import afield.graphics.closures.*
import afield.graphics.vulkan.util.*

// The painting is 544 across and 640 down. The window shows this much of the plane around it.
prop<Vector4f>(shown) = vec(-40, -27, 624, 694)
prop<ShaderMap>(warp)

var pull = 34.0
var spacing = 60.0
var twist = 2.5
controlGroup("bath") {
    slider("pull", min = 0.0, max = 120.0, initialValue = pull) { pull = it }
    slider("spacing", min = 8.0, max = 200.0, initialValue = spacing) { spacing = it }
    slider("twist", min = -8.0, max = 8.0, initialValue = twist) { twist = it }
}

// what you do by hand, oldest first
var byHand: PlaneMap = Affine2D.IDENTITY

// Run once a frame. Shaders beneath this box get it from #include "maps/warp".
warp = mapHere("warp") {
    val seconds = renderer.frameCounter / 60.0
    val comb = Comb(vec(0, pull * sin(seconds * 0.8)), spacing)
    val swirl = Swirl(vec(405, 130), angle = twist * sin(seconds * 0.5), radius = 110.0)
    comb then swirl then byHand
}

// Drag to pull a stick through the paint. Right-click to drop ink.
fun place(at: Vec2) = vec(shown.x + at.x * shown.z, shown.y + at.y * shown.w)
val inks = [hexColor("#e4572e"), hexColor("#f2b134"), hexColor("#f6efdf"), hexColor("#2e86ab")]
var path = listOf<Vec2>()
var before = byHand
var drops = 0
val mouse = MouseEvents(renderer)
mouse.onDown("left", "bath") { e: MouseEvent ->
    before = byHand
    path = [place(e.uv)]
    DownResult.Keep
}
mouse.onDrag("left", "bath") { e ->
    path += place(e.uv)
    byHand = before then Stylus(path, radius = 22.0)
    true
}
mouse.onDown("right", "bath") { e: MouseEvent ->
    byHand = byHand then Drop(place(e.uv), radius = 30.0, inks[drops++ % inks.size])
    DownResult.Keep
}

loop {
    if (renderer.frameCounter % 30 == 0L) markdown("warp", "$warp")
}
```

## 4. the painting

<!-- field-box id="pmg_painting" index="3" -->

```edn [field-box id="pmg_painting" role="properties"]
{"id" "pmg_painting" "index" 3 "name" "the painting" "parents" ["root" "pmg_map"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "pmg_map"} "name" "the painting" "_tombstone" false "frame" #afield/rect [40.0 360.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pmg_painting_code_.kt" "lines" 19 "characters" 489 "sha256" "759b8b8e1dd41cb926bc20954e0628e1a9b08c20a76f0582be237564ff728865"} {"name" "vertex" "language" "glsl" "path" "pmg_painting_vertex_.glsl" "lines" 7 "characters" 242 "sha256" "7d039eb927c1b1b4d915acea23ebeae5e3602304d00f319e6d8b9f5b0b8728ca"} {"name" "fragment" "language" "glsl" "path" "pmg_painting_fragment_.glsl" "lines" 29 "characters" 1171 "sha256" "121f2828dc40fdca344bf81977804d818004ac947bb50f63e0200838bdeeff5b"}]}
```

```kotlin [field-property box="pmg_painting" name="code" path="pmg_painting_code_.kt"]
prop<LoadedTexture>(photo) =
    LoadedTexture.fromFile(
        "public/docs/assets/holder_dither/vermeer_face.jpg",
        renderer,
        requestedMipLevels = 0, // as many as there are
        generateMipmaps = true,
    )
photo.setDefaultSampler()
photo.transferNow()

val module = moduleHere {
    depthTest = false
    depthWrite = false
    blend = false
}
val sheet = fullscreenTriangle(module)
sheet.view = { shown }
module += "sheet" to sheet
renderer += "picture" to module
```

```glsl [field-property box="pmg_painting" name="vertex" path="pmg_painting_vertex_.glsl"]
#version 450
// one triangle that covers the window; uv is 0..1 across it, y up
layout(location = 0) out vec2 uv;
void main() {
    uv = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
}
```

```glsl [field-property box="pmg_painting" name="fragment" path="pmg_painting_fragment_.glsl"]
#version 450
#include "maps/warp"

layout(set = 0, binding = 0) uniform sampler2D photo;
layout(push_constant) uniform Push { vec4 view; } pc;
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

void main() {
    // where this pixel is on the plane, and how far it is to the next one across and down
    vec2 p = pc.view.xy + vec2(uv.x, 1.0 - uv.y) * pc.view.zw;
    mat2 d = mat2(dFdx(p), dFdy(p));

    // run the map backwards: p becomes the place the paint came from, and d the size of the pixel there
    vec4 ink = warp_ink(p, d);

    vec2 size = vec2(textureSize(photo, 0));
    vec3 paint = textureGrad(photo, p / size, d[0] / size, d[1] / size).rgb;

    // the edge of the painting, one pixel soft
    vec2 pixel = vec2(length(vec2(d[0].x, d[1].x)), length(vec2(d[0].y, d[1].y)));
    vec2 inside = clamp(0.5 - (abs(p - size / 2.0) - size / 2.0) / pixel, 0.0, 1.0);
    vec3 paper = vec3(0.86, 0.80, 0.68);
    vec3 c = mix(paper, paint, inside.x * inside.y);

    // ink colours are as they look on the screen, and a shader mixes light
    vec3 wet = pow(ink.rgb / max(ink.a, 1e-4), vec3(2.2));
    color = vec4(mix(c, wet, ink.a), 1.0);
}
```

## 5. the drawing

<!-- field-box id="pmg_drawing" index="4" -->

```edn [field-box id="pmg_drawing" role="properties"]
{"id" "pmg_drawing" "index" 4 "name" "the drawing" "parents" ["root" "pmg_map"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "pmg_map"} "name" "the drawing" "_tombstone" false "frame" #afield/rect [440.0 360.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pmg_drawing_code_.kt" "lines" 37 "characters" 1272 "sha256" "06a50fba5b2d14c79afaf7f4e5beeb3643d4906b85ed4c50612c3ea40a7499bc"} {"name" "vertex" "language" "glsl" "path" "pmg_drawing_vertex_.glsl" "lines" 43 "characters" 1678 "sha256" "cf5594da2a6c660137ccf99436141f9af7032dfd302544fa74856111a1cb50b8"} {"name" "fragment" "language" "glsl" "path" "pmg_drawing_fragment_.glsl" "lines" 12 "characters" 432 "sha256" "3adf7bd02b85d65ad34ceee6fcff730eb583985df3e1cdbcbaa32edfe097d138"}]}
```

```kotlin [field-property box="pmg_drawing" name="code" path="pmg_drawing_code_.kt"]
import afield.media.image.*

// Lines of equal brightness in the painting, and its edge.
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg", 3)
val soft = girl.luma().gaussianBlur(4.0)
val source =
    [0.25, 0.4, 0.6].flatMap { soft.isoContourFLines(it, cells = 130) }.filter { it.nodes.size > 26 } +
        fline { rect(0.0, 0.0, 544.0, 640.0) }
for (line in source) {
    line.color = vec(1.0, 0.85, 0.35, 1.0)
    line.thickness = 1.5
}

// Carried through the map as the frame is made, with the numbers the shader will use.
val layers = FLineLayers(renderer, samplesPerCubic = 6)
renderer.geometryProducers["the drawing"] = { layers.upload(source.through(warp, tolerance = 0.2)) }

val module = moduleHere {
    depthTest = false
    depthWrite = false
}
val strokes = Mesh()
module += "strokes" to strokes
strokes.vertices = { layers.strokes.buffer }
strokes.count = { layers.strokes.count }
strokes.view = { shown }
strokes.viewport = {
    val size = renderer.swapChain.swapChainExtent
    vec(size.width(), size.height())
}
renderer += "lines" to module

loop {
    // two triangles for each segment
    strokes.resize(6 * max(0, layers.strokes.count - 1))
    if (renderer.frameCounter % 30 == 0L) markdown("lines", "${layers.stats}")
}
```

```glsl [field-property box="pmg_drawing" name="vertex" path="pmg_drawing_vertex_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require

struct FLineVertex {
    vec4 position; // w: thickness in pixels, negative on the first vertex of a line
    vec4 color;
};
layout(std430, buffer_reference, buffer_reference_align = 16) readonly buffer FLineVertices { FLineVertex v[]; };
layout(push_constant) uniform Push {
    FLineVertices vertices;
    uint count;
    vec4 view;
    vec2 viewport;
} pc;

layout(location = 0) out vec4 color;
layout(location = 1) out vec2 local; // pixels along the segment, and across it
layout(location = 2) flat out vec2 lengthRadius;

const vec2 corners[6] = vec2[6](vec2(0, 0), vec2(1, 0), vec2(1, 1), vec2(0, 0), vec2(1, 1), vec2(0, 1));

vec2 toPixels(vec2 p) { return (p - pc.view.xy) / pc.view.zw * pc.viewport; }

void main() {
    uint s = uint(gl_VertexIndex) / 6u;
    vec2 corner = corners[gl_VertexIndex % 6];
    gl_Position = vec4(0, 0, 2, 1); // out of sight
    if (s + 1u >= pc.count) return;
    FLineVertex a = pc.vertices.v[s];
    FLineVertex b = pc.vertices.v[s + 1u];
    if (b.position.w < 0.0) return; // b starts another line

    vec2 from = toPixels(a.position.xy);
    vec2 along = toPixels(b.position.xy) - from;
    float len = length(along);
    along = len > 1e-6 ? along / len : vec2(1, 0);
    float radius = 0.5 * abs(a.position.w);
    local = vec2(mix(-radius - 1.0, len + radius + 1.0, corner.x), mix(-radius - 1.0, radius + 1.0, corner.y));
    vec2 pixel = from + along * local.x + vec2(-along.y, along.x) * local.y;
    gl_Position = vec4(pixel.x / pc.viewport.x * 2.0 - 1.0, 1.0 - pixel.y / pc.viewport.y * 2.0, 0.0, 1.0);
    color = a.color;
    lengthRadius = vec2(len, radius);
}
```

```glsl [field-property box="pmg_drawing" name="fragment" path="pmg_drawing_fragment_.glsl"]
#version 450
layout(location = 0) in vec4 color;
layout(location = 1) in vec2 local;
layout(location = 2) flat in vec2 lengthRadius;
layout(location = 0) out vec4 fragColor;

void main() {
    // how far this pixel is from the segment
    float d = length(vec2(local.x - clamp(local.x, 0.0, lengthRadius.x), local.y));
    float cover = clamp(lengthRadius.y + 0.5 - d, 0.0, 1.0);
    fragColor = vec4(color.rgb, color.a * cover);
}
```

## 6. inside itself

<!-- field-box id="pmg_inside" index="5" -->

```edn [field-box id="pmg_inside" role="properties"]
{"id" "pmg_inside" "index" 5 "name" "inside itself" "parents" ["root" "pmg_film"] "children" ["pmg_screens"] "properties" {"children" #{#afield/box "pmg_screens"} "parents" #{#afield/box "root" #afield/box "pmg_film"} "name" "inside itself" "_tombstone" false "frame" #afield/rect [840.0 360.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pmg_inside_code_.kt" "lines" 27 "characters" 907 "sha256" "e222707be7cadcd75bf626dbc4faf077f8b83e27a89b85e1d244bd91b609d87d"}]}
```

```kotlin [field-property box="pmg_inside" name="code" path="pmg_inside_code_.kt"]
import afield.graphics.closures.*

var turns = 1.0
var size = 0.45
controlGroup("spiral") {
    slider("turns", min = -2.0, max = 2.0, step = 1.0, initialValue = turns) { turns = it }
    slider("size", min = 0.1, max = 0.7, initialValue = size) { size = it }
}

prop<ShaderMap>(spiral)
spiral = mapHere("spiral") {
    val step = ln(size)
    val lean = Complexd(1.0, turns * step / (2 * PI))
    val zoom = size.pow((renderer.frameCounter / 400.0) % 1.0)
    // where on the screen each place in the window comes from
    val back = gpuComplexMap { z ->
        val p = (z.ln() * lean).exp() * zoom
        // each screen is `size` times the last, so step out to the one that covers this place
        val reach = max(abs(p.re) * 0.75, abs(p.im))
        p / exp(floor(ln(reach) / step) * step)
    }
    back.reversed()
}

loop {
    if (renderer.frameCounter % 30 == 0L) markdown("spiral", "$spiral")
}
```

## 7. the screens

<!-- field-box id="pmg_screens" index="6" -->

```edn [field-box id="pmg_screens" role="properties"]
{"id" "pmg_screens" "index" 6 "name" "the screens" "parents" ["root" "pmg_inside"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "pmg_inside"} "name" "the screens" "_tombstone" false "frame" #afield/rect [840.0 520.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pmg_screens_code_.kt" "lines" 10 "characters" 312 "sha256" "cccc1e905dd977536ae5682062e060db7f6c2ca33862a86bdcde6875dc380e94"} {"name" "vertex" "language" "glsl" "path" "pmg_screens_vertex_.glsl" "lines" 6 "characters" 175 "sha256" "378c003650b664682738f55fcf93754dbffab2fdd912106a4315d76db91f7893"} {"name" "fragment" "language" "glsl" "path" "pmg_screens_fragment_.glsl" "lines" 18 "characters" 691 "sha256" "ce761948c81c8938aed082cbe4d5bd32d86cf532eaca355d6e064652acacea08"}]}
```

```kotlin [field-property box="pmg_screens" name="code" path="pmg_screens_code_.kt"]
val module = moduleHere {
    depthTest = false
    depthWrite = false
    blend = false
}
module += "sheet" to fullscreenTriangle(module)

// This takes the place of "the painting" and "the drawing"; run those again to have them back.
renderer.renderList.modules.remove("lines")
renderer += "picture" to module
```

```glsl [field-property box="pmg_screens" name="vertex" path="pmg_screens_vertex_.glsl"]
#version 450
layout(location = 0) out vec2 uv;
void main() {
    uv = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
}
```

```glsl [field-property box="pmg_screens" name="fragment" path="pmg_screens_fragment_.glsl"]
#version 450
#include "maps/spiral"

layout(set = 0, binding = 0) uniform sampler2D screen;
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

void main() {
    // 0 in the middle of the window and 1 at its top edge, y up
    vec2 p = (uv * 2.0 - 1.0) * vec2(dFdy(uv.y) / dFdx(uv.x), 1.0);
    mat2 d = mat2(dFdx(p), dFdy(p));
    if (!spiral_pull(p, d)) discard;

    // The screen is 8 across and 6 high. The film is minified more and more towards the middle, and the
    // slope says by how much, even across the edge of a screen, where the map jumps.
    vec2 scale = vec2(0.375, 0.5);
    color = textureGrad(screen, p * scale + 0.5, d[0] * scale, d[1] * scale);
}
```

