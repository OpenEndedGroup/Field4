# Field Document: lines_into_pictures

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 6 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="lip_renderer" index="0" -->

```edn [field-box id="lip_renderer" role="properties"]
{"id" "lip_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["lip_map"] "properties" {"children" #{#afield/box "lip_map"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lip_renderer_code_.kt" "lines" 13 "characters" 285 "sha256" "defadbe3aab50fa28141a1cc62e803901e5cff4401e781a225e37f1cce10e9cc"}]}
```

```kotlin [field-property box="lip_renderer" name="code" path="lip_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
Options.profiling = false

once.renderer {
    window = Window("Field", initialDimensions = Rect(80.0, 60.0, 720.0, 848.0))
    Renderer(window)
}
start(renderer::run)
```

## 2. the map

<!-- field-box id="lip_map" index="1" -->

```edn [field-box id="lip_map" role="properties"]
{"id" "lip_map" "index" 1 "name" "the map" "parents" ["root" "lip_renderer"] "children" ["lip_lines"] "properties" {"children" #{#afield/box "lip_lines"} "parents" #{#afield/box "root" #afield/box "lip_renderer"} "name" "the map" "_tombstone" false "frame" #afield/rect [40.0 200.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lip_map_code_.kt" "lines" 63 "characters" 2119 "sha256" "bca639f87317d1917b9d573e131c37f81e8f501e41516918a0040ab0487001fa"}]}
```

```kotlin [field-property box="lip_map" name="code" path="lip_map_code_.kt"]
import afield.geometry.marbling.*
import afield.graphics.closures.*
import afield.graphics.vulkan.util.*
import afield.media.image.*

// The picture is 384 across and 452 down, and the window shows a little more than that.
prop<Vector4f>(shown) = vec(-12, -14, 408, 480)
prop<ShaderMap>(into)

fun face(name: String) = imgFromFile("public/docs/assets/holder_dither/$name.jpg").toLinear()

// From an even sheet of light to each face. This takes a few seconds.
val girl = transportDensity(face("vermeer_face").resize(384, 452))
val lincoln = transportDensity(face("lincoln").resize(384, 518).crop(0, 40, 384, 452))

var hold = false
var part = 1.0
var comb = 0.0
controlGroup("map") {
    checkbox("hold", initialValue = hold) { hold = it }
    slider("part", min = 0.0, max = 1.0, initialValue = part) { part = it }
    slider("comb", min = 0.0, max = 40.0, initialValue = comb) { comb = it }
}

// what you do by hand, oldest first
var byHand = listOf<Stylus>()

into = mapHere("into") {
    // ten seconds each: out to the picture, wait there, and back
    val seconds = renderer.frameCounter / 60.0
    val turn = (seconds / 10.0) % 2.0
    val along = turn % 1.0
    val rise = (1.6 * sin(PI * along)).coerceIn(0.0, 1.0)
    val t = if (hold) part else rise * rise * (3 - 2 * rise)
    val picture = if (turn < 1.0) girl else lincoln
    var map = picture.partWay(t) then Comb(vec(0, comb), spacing = 48.0)
    for (s in byHand) map = map then s
    map
}

// Drag to pull a stick through the lines. Right-click takes the last one back.
fun place(at: Vec2) = vec(shown.x + at.x * shown.z, shown.y + at.y * shown.w)
var path = listOf<Vec2>()
var before = byHand
val mouse = MouseEvents(renderer)
mouse.onDown("left", "stick") { e: MouseEvent ->
    before = byHand
    path = [place(e.uv)]
    DownResult.Keep
}
mouse.onDrag("left", "stick") { e ->
    path += place(e.uv)
    byHand = before + Stylus(path, radius = 16.0)
    true
}
mouse.onDown("right", "stick") { e: MouseEvent ->
    byHand = byHand.dropLast(1)
    DownResult.Keep
}

loop {
    if (renderer.frameCounter % 30 == 0L) markdown("into", "$into")
}
```

## 3. the lines

<!-- field-box id="lip_lines" index="2" -->

```edn [field-box id="lip_lines" role="properties"]
{"id" "lip_lines" "index" 2 "name" "the lines" "parents" ["root" "lip_map"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "lip_map"} "name" "the lines" "_tombstone" false "frame" #afield/rect [660.0 200.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lip_lines_code_.kt" "lines" 23 "characters" 764 "sha256" "b95fc599f1b9141791985dfc0724e140f7d51a07b4698d7d9df99cef998bd4d2"} {"name" "vertex" "language" "glsl" "path" "lip_lines_vertex_.glsl" "lines" 7 "characters" 242 "sha256" "7d039eb927c1b1b4d915acea23ebeae5e3602304d00f319e6d8b9f5b0b8728ca"} {"name" "fragment" "language" "glsl" "path" "lip_lines_fragment_.glsl" "lines" 50 "characters" 1877 "sha256" "22029fa912b55307f8a7bac55834f2cb76867054419f6c0f3c11da95dac03f65"}]}
```

```kotlin [field-property box="lip_lines" name="code" path="lip_lines_code_.kt"]
val module = moduleHere {
    depthTest = false
    depthWrite = false
    blend = false
}

// 0 for rows, 1 for rings, 2 for a spiral
var pattern = 2.0
var gap = 3.6
var width = 0.8
var speed = 0.5
controlGroup("lines") {
    slider("pattern", min = 0.0, max = 2.0, step = 1.0, initialValue = pattern) { pattern = it }
    slider("gap", min = 2.0, max = 12.0, initialValue = gap) { gap = it }
    slider("width", min = 0.1, max = 3.0, initialValue = width) { width = it }
    slider("speed", min = 0.0, max = 3.0, initialValue = speed) { speed = it }
}

val sheet = fullscreenTriangle(module)
sheet.view = { shown }
sheet.ruling = { vec(pattern, gap, width, (renderer.frameCounter / 60.0 * speed) % 1.0) }
module += "sheet" to sheet
renderer += "lines" to module
```

```glsl [field-property box="lip_lines" name="vertex" path="lip_lines_vertex_.glsl"]
#version 450
// one triangle that covers the window; uv is 0..1 across it, y up
layout(location = 0) out vec2 uv;
void main() {
    uv = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
}
```

```glsl [field-property box="lip_lines" name="fragment" path="lip_lines_fragment_.glsl"]
#version 450
#include "maps/into"

layout(push_constant) uniform Push {
    vec4 view;
    vec4 ruling; // pattern, gap, width, and how far the lines have moved, in gaps
} pc;
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

void main() {
    // where this pixel is on the plane, and how far it is to the next one across and down
    vec2 p = pc.view.xy + vec2(uv.x, 1.0 - uv.y) * pc.view.zw;
    mat2 d = mat2(dFdx(p), dFdy(p));
    float pixel = abs(determinant(d));
    vec3 paper = vec3(0.004, 0.004, 0.007);
    color = vec4(paper, 1.0);

    // back to where the light came from, on the sheet of even lines
    if (!into_pull(p, d)) return;

    // u counts lines, and across is how it grows from place to place
    float gap = pc.ruling.y;
    vec2 q = p - vec2(192.0, 226.0);
    float r = max(length(q), 1e-3);
    vec2 across = vec2(0.0, 1.0) / gap;
    float u = p.y / gap;
    if (pc.ruling.x > 0.5) {
        across = q / (r * gap);
        u = r / gap;
    }
    if (pc.ruling.x > 1.5) {
        across -= vec2(-q.y, q.x) / (6.2831853 * r * r);
        u -= atan(q.y, q.x) / 6.2831853;
    }
    u -= pc.ruling.w;

    // A pixel holds this many times the paper it would have without the map, and so this many times the ink.
    float crowd = abs(determinant(d)) / pixel;
    float ink = pc.ruling.z / gap * crowd;

    // How much of the pixel is under a line, when lines are `wide` pixels apart and `ink` of that is covered.
    float wide = 1.0 / max(length(across * d), 1e-6);
    float from = abs(fract(u + 0.5) - 0.5) * wide;
    float half_ = 0.5 * min(ink, 1.0) * wide;
    float cover = clamp(min(from + 0.5, half_) - max(from - 0.5, -half_), 0.0, 1.0);
    // too close together to see one by one
    cover = mix(min(ink, 1.0), cover, smoothstep(1.0, 2.5, wide));
    color = vec4(mix(paper, vec3(1.0, 0.88, 0.70), cover), 1.0);
}
```

## 4. after another map

<!-- field-box id="lip_then" index="3" -->

```edn [field-box id="lip_then" role="properties"]
{"id" "lip_then" "index" 3 "name" "after another map" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "after another map" "_tombstone" false "frame" #afield/rect [2160.0 40.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lip_then_code_.kt" "lines" 40 "characters" 1280 "sha256" "63d856e17a6b795251bee6478ac19d0e965ece923a2fd0a5b47a73f6ff7a31ad"}]}
```

```kotlin [field-property box="lip_then" name="code" path="lip_then_code_.kt"]
import afield.geometry.marbling.*
import afield.media.image.*

val girl =
    transportDensity(imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear().resize(384, 452))
val rows =
    (0 until 150).map { k ->
        fline {
            moveTo(0, (k + 0.5) * 452 / 150)
            lineTo(384, (k + 0.5) * 452 / 150)
            color = vec(1.0, 0.94, 0.84, 1.0)
        }
    }

var twist = 2.4
var pull = 26.0
fun draw() {
    // The picture is one map among others: wind up her turban, then draw a comb down through everything.
    val swirl = Swirl(vec(235, 70), angle = twist, radius = 70.0)
    val comb = Comb(vec(0, pull), spacing = 64.0)
    val drawn = rows.inkThrough(girl then swirl then comb, width = 0.62, tolerance = 0.15)
    val sheet = fline {
        rect(-10.0, -40.0, 404.0, 532.0)
        filled = true
        stroked = false
        color = vec(0.04, 0.04, 0.06, 1.0)
    }
    showPlane([sheet] + drawn, window = Rect(-10.0, -40.0, 404.0, 532.0), width = 760, height = 1000, padding = 0.0)
}
controlGroup("then") {
    slider("twist", min = -6.0, max = 6.0, initialValue = twist) {
        twist = it
        draw()
    }
    slider("pull", min = 0.0, max = 60.0, initialValue = pull) {
        pull = it
        draw()
    }
}
draw()
```

## 5. on paper

<!-- field-box id="lip_paper" index="4" -->

```edn [field-box id="lip_paper" role="properties"]
{"id" "lip_paper" "index" 4 "name" "on paper" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "on paper" "_tombstone" false "frame" #afield/rect [1300.0 40.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lip_paper_code_.kt" "lines" 31 "characters" 1326 "sha256" "5c10e78ac46f422c3b861854c3024e373704fedba072298b11d6404b756d5762"}]}
```

```kotlin [field-property box="lip_paper" name="code" path="lip_paper_code_.kt"]
import afield.media.image.*

// Dark ink on light paper has to crowd where the picture is dark, so turn the picture's light round.
val photo = imgFromFile("public/docs/assets/holder_dither/lincoln.jpg").toLinear().luma().resize(384, 518)
val lincoln = transportDensity(photo.map { 1 - it })

// one line from the middle to beyond the corners
val gap = 3.0
val start = lincoln.inverse(vec(174, 282))!! // the place that will land on the tip of his nose
val spiral = fline {
    val step = PI / 4
    val z = { a: Double -> Complexd(start.x, start.y) + Complexd(0.0, a).exp() * (gap * a / (2 * PI)) }
    val slope = { a: Double -> Complexd(0.0, a).exp() * Complexd(1.0, a) * (gap / (2 * PI)) }
    moveTo(start.x, start.y)
    for (k in 0 until 1200) {
        val a = z(k * step) + slope(k * step) * (step / 3)
        val b = z((k + 1) * step) - slope((k + 1) * step) * (step / 3)
        val c = z((k + 1) * step)
        cubicTo(a.re, a.im, b.re, b.im, c.re, c.im)
    }
}

val drawn = spiral.inkThrough(lincoln, width = 1.4, tolerance = 0.15)
drawn.color = vec(0.08, 0.07, 0.1, 1.0)
val sheet = fline {
    rect(0.0, 0.0, 384.0, 518.0)
    filled = true
    stroked = false
    color = vec(0.96, 0.94, 0.9, 1.0)
}
showPlane([sheet, drawn], window = Rect(0.0, 0.0, 384.0, 518.0), width = 760, height = 1026, padding = 0.0)
```

## 6. a page of words

<!-- field-box id="lip_words" index="5" -->

```edn [field-box id="lip_words" role="properties"]
{"id" "lip_words" "index" 5 "name" "a page of words" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a page of words" "_tombstone" false "frame" #afield/rect [3020.0 40.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lip_words_code_.kt" "lines" 25 "characters" 975 "sha256" "58115862b8f5ea4d5bb77f7fd45b826ba682c38bf4ab9e57931685322734f35b"}]}
```

```kotlin [field-property box="lip_words" name="code" path="lip_words_code_.kt"]
import afield.ai.learning.pen.HersheyFont
import afield.media.image.*

val girl =
    transportDensity(imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear().resize(384, 452))

// A page set solid in an engraver's alphabet, where every letter is a few strokes of a pen.
val font = HersheyFont.load("futural")
val words = "SHE TURNS AND LOOKS AT YOU AND THE LIGHT IS ON HER CHEEK "
val size = 6.0
val lines =
    (0 until 76).map { k ->
        val from = (k * 17) % words.length
        font.text(words.repeat(4).substring(from, from + 120), size = size, at = vec(1, 5 + k * 6, 0))
    }

val drawn = lines.inkThrough(girl, width = 0.62, tolerance = 0.1)
for (line in drawn) line.color = vec(1.0, 0.94, 0.84, 1.0)
val sheet = fline {
    rect(0.0, 0.0, 384.0, 452.0)
    filled = true
    stroked = false
    color = vec(0.04, 0.04, 0.06, 1.0)
}
showPlane([sheet] + drawn, window = Rect(0.0, 0.0, 384.0, 452.0), width = 760, height = 895, padding = 0.0)
```

