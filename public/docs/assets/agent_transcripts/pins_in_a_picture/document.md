# Field Document: pins_in_a_picture

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 5 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="pin_renderer" index="0" -->

```edn [field-box id="pin_renderer" role="properties"]
{"id" "pin_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["pin_pins"] "properties" {"children" #{#afield/box "pin_pins"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pin_renderer_code_.kt" "lines" 13 "characters" 285 "sha256" "ae82b917e3e655c60f4ef32027d5d5d2c87984e591de7d7edaa7ee312309faef"}]}
```

```kotlin [field-property box="pin_renderer" name="code" path="pin_renderer_code_.kt"]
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

## 2. the pins

<!-- field-box id="pin_pins" index="1" -->

```edn [field-box id="pin_pins" role="properties"]
{"id" "pin_pins" "index" 1 "name" "the pins" "parents" ["root" "pin_renderer"] "children" ["pin_painting" "pin_drawing" "pin_film"] "properties" {"children" #{#afield/box "pin_painting" #afield/box "pin_drawing" #afield/box "pin_film"} "parents" #{#afield/box "root" #afield/box "pin_renderer"} "name" "the pins" "_tombstone" false "frame" #afield/rect [40.0 200.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pin_pins_code_.kt" "lines" 70 "characters" 2571 "sha256" "e7a1bc7ea9f9cba4a3faac9926701c5006987e63fa4cd9ed0cd52f561634075f"}]}
```

```kotlin [field-property box="pin_pins" name="code" path="pin_pins_code_.kt"]
import afield.geometry.conformal.*
import afield.graphics.closures.*
import afield.graphics.vulkan.util.*

// The painting is 544 across and 640 down. The window shows this much of the plane around it.
prop<Vector4f>(shown) = vec(-88, -80, 720, 800)
prop<ShaderMap>(bend)
prop(pinned) = listOf<Pair<Vec2, Vec2>>()
prop<MutableList<FLine>>(traced) = mutableListOf() // lines on the sheet, which "the drawing" fills and draws

// triangles over the painting, and a little way past its edge
val mesh = PlanarMesh.outline([-10.0, 554.0, 554.0, -10.0], [-10.0, -10.0, 650.0, 650.0], h = 16.0)

// where a pin goes into the painting, and where it is now
class Pin(val home: Vec2, var at: Vec2 = home)

// which corners of the triangles the pins hold, and where each of those goes
fun places(pins: List<Pin>) = pins.map { mesh.pin(it.home, it.at) }.reduce { a, b -> a + b }

var pins = [Pin(vec(60, 610)), Pin(vec(500, 610)), Pin(vec(300, 90))]
var sheet = PinnedMesh(mesh, places(pins).keys)
var last: MeshMap? = null

var nod = true
var rounds = 4.0
controlGroup("sheet") {
    checkbox("nod", initialValue = nod) { nod = it }
    slider("rounds", min = 1.0, max = 20.0, step = 1.0, initialValue = rounds) { rounds = it }
}

// Run once a frame. Shaders beneath this box get it from #include "maps/bend".
bend = mapHere("bend") {
    val seconds = renderer.frameCounter / 60.0
    if (nod) pins[2].at = pins[2].home + vec(95 * sin(seconds * 1.1), 34 * sin(seconds * 2.2))
    sheet.rigid(places(pins), rounds.i, from = last).also {
        last = it
        pinned = pins.map { p -> p.home to p.at }
    }
}

fun hold(next: List<Pin>) {
    sheet = PinnedMesh(mesh, places(next).keys)
    pins = next
}

// Drag a pin, or click to put one in. Right-click to take one out.
fun place(at: Vec2) = vec(shown.x + at.x * shown.z, shown.y + at.y * shown.w)
fun pinAt(p: Vec2) = pins.filter { it.at.distance(p) < 24 }.minByOrNull { it.at.distance(p) }
var held: Pin? = null
val mouse = MouseEvents(renderer)
mouse.onDown("left", "pins") { e: MouseEvent ->
    nod = false
    val p = place(e.uv)
    // a new pin goes into the painting where the painting is now
    held = pinAt(p) ?: bend.inverse(p)?.let { home -> Pin(home, p).also { hold(pins + it) } }
    DownResult.Keep
}
mouse.onDrag("left", "pins") { e ->
    held?.at = place(e.uv)
    true
}
mouse.onDown("right", "pins") { e: MouseEvent ->
    nod = false
    pinAt(place(e.uv))?.let { if (pins.size > 1) hold(pins - it) }
    DownResult.Keep
}

loop {
    if (renderer.frameCounter % 30 == 0L) markdown("bend", "$bend")
}
```

## 3. the painting

<!-- field-box id="pin_painting" index="2" -->

```edn [field-box id="pin_painting" role="properties"]
{"id" "pin_painting" "index" 2 "name" "the painting" "parents" ["root" "pin_pins"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "pin_pins"} "name" "the painting" "_tombstone" false "frame" #afield/rect [40.0 360.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pin_painting_code_.kt" "lines" 18 "characters" 450 "sha256" "54ef5c73f19a7c801b0a719a526f447d6d5ba51fc622322021218896b4255d24"} {"name" "vertex" "language" "glsl" "path" "pin_painting_vertex_.glsl" "lines" 7 "characters" 242 "sha256" "7d039eb927c1b1b4d915acea23ebeae5e3602304d00f319e6d8b9f5b0b8728ca"} {"name" "fragment" "language" "glsl" "path" "pin_painting_fragment_.glsl" "lines" 28 "characters" 972 "sha256" "744d50c7478156f8d3a47c464ae5effa6bee62fd893a2ba456425f4f9109a1c2"}]}
```

```kotlin [field-property box="pin_painting" name="code" path="pin_painting_code_.kt"]
prop(photo) = LoadedTexture.fromFile(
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

```glsl [field-property box="pin_painting" name="vertex" path="pin_painting_vertex_.glsl"]
#version 450
// one triangle that covers the window; uv is 0..1 across it, y up
layout(location = 0) out vec2 uv;
void main() {
    uv = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
}
```

```glsl [field-property box="pin_painting" name="fragment" path="pin_painting_fragment_.glsl"]
#version 450
#include "maps/bend"

layout(set = 0, binding = 0) uniform sampler2D photo;
layout(push_constant) uniform Push {
    vec4 view;
} pc;
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

const vec2 size = vec2(544.0, 640.0);

void main() {
    // where this pixel is on the plane, and how far it is to the next one across and down
    vec2 p = pc.view.xy + vec2(uv.x, 1.0 - uv.y) * pc.view.zw;
    mat2 d = mat2(dFdx(p), dFdy(p));
    color = vec4(0.62, 0.55, 0.44, 1.0);

    // find the triangle that has come to lie here, and go back to where it was
    if (!bend_pull(p, d)) return;

    vec3 paint = textureGrad(photo, p / size, d[0] / size, d[1] / size).rgb;

    // the edge of the sheet, one pixel soft
    vec2 pixel = vec2(length(vec2(d[0].x, d[1].x)), length(vec2(d[0].y, d[1].y)));
    vec2 inside = clamp(0.5 - (abs(p - size / 2.0) - size / 2.0) / pixel, 0.0, 1.0);
    color.rgb = mix(color.rgb, paint, inside.x * inside.y);
}
```

## 4. the drawing

<!-- field-box id="pin_drawing" index="3" -->

```edn [field-box id="pin_drawing" role="properties"]
{"id" "pin_drawing" "index" 3 "name" "the drawing" "parents" ["root" "pin_pins"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "pin_pins"} "name" "the drawing" "_tombstone" false "frame" #afield/rect [440.0 360.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pin_drawing_code_.kt" "lines" 73 "characters" 2143 "sha256" "744861c6a03fcbbb83d179d3041858a03a12b3da68700509e2879bb33434911d"} {"name" "vertex" "language" "glsl" "path" "pin_drawing_vertex_.glsl" "lines" 47 "characters" 1686 "sha256" "8fb286de4782b0db3233fe44e3399e7c9dda561f6e9331ad29e6eca48226a8c0"} {"name" "fragment" "language" "glsl" "path" "pin_drawing_fragment_.glsl" "lines" 12 "characters" 432 "sha256" "3adf7bd02b85d65ad34ceee6fcff730eb583985df3e1cdbcbaa32edfe097d138"}]}
```

```kotlin [field-property box="pin_drawing" name="code" path="pin_drawing_code_.kt"]
import afield.geometry.conformal.*
import afield.media.image.*

var triangles = false
controlGroup("drawing") {
    checkbox("triangles", initialValue = triangles) { triangles = it }
}

// lines of equal brightness in the painting
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg", 3)
val soft = girl.luma().gaussianBlur(4.0)
val contours = [0.25, 0.4, 0.6].flatMap { soft.isoContourFLines(it, cells = 130) }.filter { it.nodes.size > 26 }
for (line in contours) {
    line.color = vec(1.0, 0.85, 0.35, 1.0)
    line.thickness = 1.5
}
traced.clear()
traced += contours

fun edges(map: MeshMap) = fline {
    val t = map.mesh.triangles
    for (i in t.indices) {
        val a = t[i]
        val b = t[if (i % 3 == 2) i - 2 else i + 1]
        if (a < b) {
            moveTo(map.u[a], map.v[a])
            lineTo(map.u[b], map.v[b])
        }
    }
    color = vec(1.0, 1.0, 1.0, 0.35)
    thickness = 1.0
}

fun ring(at: Vec2, radius: Double, ink: Vec4) = fline {
    circle(at.x, at.y, radius)
    color = ink
    thickness = 3.0
}

// Carried through the map as the frame is made, with the numbers the shader will use.
val layers = FLineLayers(renderer, samplesPerCubic = 6)
renderer.geometryProducers["the drawing"] = {
    val map = bend.map as MeshMap
    val drawn = ArrayList<FLine>()
    drawn += traced.through(map, tolerance = 0.2)
    if (triangles) drawn += edges(map)
    for ((_, at) in pinned) {
        drawn += ring(at, 7.5, vec(0.1, 0.1, 0.1, 1.0))
        drawn += ring(at, 5.0, vec(1.0, 0.3, 0.2, 1.0))
    }
    layers.upload(drawn)
}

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

```glsl [field-property box="pin_drawing" name="vertex" path="pin_drawing_vertex_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require

struct FLineVertex {
    vec4 position; // w: thickness in pixels, negative on the first vertex of a line
    vec4 color;
};
layout(std430, buffer_reference, buffer_reference_align = 16) readonly buffer FLineVertices {
    FLineVertex v[];
};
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

vec2 toPixels(vec2 p) {
    return (p - pc.view.xy) / pc.view.zw * pc.viewport;
}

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

```glsl [field-property box="pin_drawing" name="fragment" path="pin_drawing_fragment_.glsl"]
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

## 5. a film

<!-- field-box id="pin_film" index="4" -->

```edn [field-box id="pin_film" role="properties"]
{"id" "pin_film" "index" 4 "name" "a film" "parents" ["root" "pin_pins"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "pin_pins"} "name" "a film" "_tombstone" false "frame" #afield/rect [840.0 360.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pin_film_code_.kt" "lines" 26 "characters" 860 "sha256" "ad33e86398588ae6d1e948301c10c771c9979242ff10ac26ecbc26797f3c8574"} {"name" "vertex" "language" "glsl" "path" "pin_film_vertex_.glsl" "lines" 7 "characters" 242 "sha256" "7d039eb927c1b1b4d915acea23ebeae5e3602304d00f319e6d8b9f5b0b8728ca"} {"name" "fragment" "language" "glsl" "path" "pin_film_fragment_.glsl" "lines" 31 "characters" 1135 "sha256" "40a5cd70455cfa24ac0d30e4791022cd49bc5955822bb0ceb684d783886301fc"}]}
```

```kotlin [field-property box="pin_film" name="code" path="pin_film_code_.kt"]
import afield.graphics.texture.video.*

// a hand-coloured serpentine dance, 1896
prop(film) = VideoTexture(renderer, pixelFormat = VideoDecodeFormat.RGBA8, backgroundDecode = true)
film.load("public/docs/assets/particle_video/source.mp4")
film.play()
renderer.renderList += "film" to film

val module = moduleHere {
    depthTest = false
    depthWrite = false
    blend = false
}
val sheet = fullscreenTriangle(module)
sheet.view = { shown }
module += "sheet" to sheet

// This takes the place of "the painting", under the pins. Run "the painting" and "the drawing" again to have her back.
frames {
    // the first frame takes a moment to arrive
    while (!film.hasFrame) frame()
    traced.clear()
    val pins = renderer.renderList.modules.remove("lines")
    renderer += "picture" to module
    pins?.let { renderer.renderList.modules["lines"] = it }
}
```

```glsl [field-property box="pin_film" name="vertex" path="pin_film_vertex_.glsl"]
#version 450
// one triangle that covers the window; uv is 0..1 across it, y up
layout(location = 0) out vec2 uv;
void main() {
    uv = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
}
```

```glsl [field-property box="pin_film" name="fragment" path="pin_film_fragment_.glsl"]
#version 450
#include "maps/bend"

layout(set = 0, binding = 0) uniform sampler2D film;
layout(push_constant) uniform Push {
    vec4 view;
} pc;
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

const vec2 size = vec2(544.0, 640.0);

void main() {
    // where this pixel is on the plane, and how far it is to the next one across and down
    vec2 p = pc.view.xy + vec2(uv.x, 1.0 - uv.y) * pc.view.zw;
    mat2 d = mat2(dFdx(p), dFdy(p));
    color = vec4(0.62, 0.55, 0.44, 1.0);

    // find the triangle that has come to lie here, and go back to where it was
    if (!bend_pull(p, d)) return;

    // the middle of the film, without the ragged edges of the print
    vec2 scale = vec2(0.6, 0.92) / size;
    vec2 at = vec2(0.2, 0.03) + p * scale;
    vec3 paint = pow(textureGrad(film, at, d[0] * scale, d[1] * scale).rgb, vec3(2.2));

    // the edge of the sheet, one pixel soft
    vec2 pixel = vec2(length(vec2(d[0].x, d[1].x)), length(vec2(d[0].y, d[1].y)));
    vec2 inside = clamp(0.5 - (abs(p - size / 2.0) - size / 2.0) / pixel, 0.0, 1.0);
    color.rgb = mix(color.rgb, paint, inside.x * inside.y);
}
```

