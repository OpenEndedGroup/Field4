# Field Document: closures_brush_strokes

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 7 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="strokes_renderer" index="0" -->

```edn [field-box id="strokes_renderer" role="properties"]
{"id" "strokes_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["strokes_painting"] "properties" {"children" #{#afield/box "strokes_painting"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "strokes_renderer_code_.kt" "lines" 13 "characters" 286 "sha256" "f14d4b2f17c7e685f41e847e627afdd7da54b81b137110e1ca5264ff0ee0ca51"}]}
```

```kotlin [field-property box="strokes_renderer" name="code" path="strokes_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
Options.profiling = false

once.renderer {
    window = Window("Field", initialDimensions = Rect(80.0, 80.0, 1200.0, 750.0))
    Renderer(window)
}
start(renderer::run)
```

## 2. the painting: a list of closures

<!-- field-box id="strokes_painting" index="1" -->

### Narrative

From `code`

The canvas. It starts empty; the three boxes beneath it paint on it, and the shader in "canvas" looks at
it. x runs from -1.6 to 1.6 and y from -1 to 1.

```edn [field-box id="strokes_painting" role="properties"]
{"id" "strokes_painting" "index" 1 "name" "the painting: a list of closures" "parents" ["root" "strokes_renderer"] "children" ["strokes_sky" "strokes_hills" "strokes_wheat" "strokes_canvas" "strokes_glsl"] "properties" {"children" #{#afield/box "strokes_sky" #afield/box "strokes_hills" #afield/box "strokes_wheat" #afield/box "strokes_canvas" #afield/box "strokes_glsl"} "parents" #{#afield/box "root" #afield/box "strokes_renderer"} "name" "the painting: a list of closures" "_tombstone" false "frame" #afield/rect [40.0 200.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "strokes_painting_code_.kt" "lines" 8 "characters" 259 "sha256" "d9fdbeec34b9b3d84b2861bfbc2a4859a626440704e17ceacc699ef06c72ce94"}]}
```

```kotlin [field-property box="strokes_painting" name="code" path="strokes_painting_code_.kt"]
/*
The canvas. It starts empty; the three boxes beneath it paint on it, and the shader in "canvas" looks at
it. x runs from -1.6 to 1.6 and y from -1 to 1.
*/
import afield.graphics.closures.*

prop<Closures2D>(painting)
painting = closures2DHere("painting")
```

## 3. hills

<!-- field-box id="strokes_hills" index="2" -->

### Narrative

From `code`

Three ridges, the furthest first. Nothing here moves, so `still = true` draws them once: after that they cost
no time on the CPU until the box is run again.

```edn [field-box id="strokes_hills" role="properties"]
{"id" "strokes_hills" "index" 2 "name" "hills" "parents" ["root" "strokes_painting"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "strokes_painting"} "name" "hills" "_tombstone" false "frame" #afield/rect [40.0 520.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "strokes_hills_code_.kt" "lines" 28 "characters" 1356 "sha256" "b7e6918a821e51f58d8d4267e3044824aa79d52718878246172196ba2e764acc"}]}
```

```kotlin [field-property box="strokes_hills" name="code" path="strokes_hills_code_.kt"]
/*
Three ridges, the furthest first. Nothing here moves, so `still = true` draws them once: after that they cost
no time on the CPU until the box is run again.
*/
import afield.graphics.closures.*

fun stroke(at: Vec2, angle: Double, long: Double, wide: Double): (GVec2) -> GFloat = { p ->
    val q = rotate(p - at, -angle)
    length(vec(max(abs(q.x) - long / 2, 0), q.y)) - wide / 2
}
fun bristles(at: Vec2, angle: Double, wide: Double, paint: Vec3, seed: Double): (GVec2) -> GVec3 = { p ->
    val q = rotate(p - at, -angle)
    paint * (0.95 + 0.17 * sin(q.y * (19 / wide) + seed) + q.y * (0.35 * cos(angle) / wide))
}

fun ridge(k: Int, x: Double) = 0.02 - 0.11 * k + 0.07 * sin(x * (1.7 + k) + k * 2.1) + 0.03 * sin(x * 5.3 + k)
val paints = [vec(0.035, 0.10, 0.20), vec(0.016, 0.06, 0.11), vec(0.010, 0.04, 0.045)]

drawInto(painting, order = 1, still = true) {
    for (k in 0 until 3) for (i in 0 until 900) {
        val x = (i * 0.618034) % 1.0 * 3.5 - 1.75
        val seed = (i * 0.7548777) % 1.0
        val at = vec(x, ridge(k, x) - 0.012 - 0.34 * i / 900)
        val angle = atan2(ridge(k, x + 0.01) - ridge(k, x - 0.01), 0.02) + 0.3 * (seed - 0.5)
        val paint = Vec3(paints[k]) * (0.75 + 0.6 * seed * seed).f
        draw(stroke(at, angle, 0.10, 0.02), bristles(at, angle, 0.02, paint, seed * 40), within = ball(at, 0.07))
    }
}
```

## 4. wheat

<!-- field-box id="strokes_wheat" index="3" -->

### Narrative

From `code`

Six thousand stalks, the far ones first, so that the near ones cover them. `gust` bends them; make it 0.9
for a storm. One stalk in sixty is a poppy.

```edn [field-box id="strokes_wheat" role="properties"]
{"id" "strokes_wheat" "index" 3 "name" "wheat" "parents" ["root" "strokes_painting"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "strokes_painting"} "name" "wheat" "_tombstone" false "frame" #afield/rect [40.0 680.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "strokes_wheat_code_.kt" "lines" 58 "characters" 2584 "sha256" "4f4018165b907e261f3558b75c93146e81b75b89deabb910b923d344e3286d6c"}]}
```

```kotlin [field-property box="strokes_wheat" name="code" path="strokes_wheat_code_.kt"]
/*
Six thousand stalks, the far ones first, so that the near ones cover them. `gust` bends them; make it 0.9
for a storm. One stalk in sixty is a poppy.
*/
import afield.graphics.closures.*

val stalks = 6000
val gust = 0.45
val gold = vec(0.90, 0.52, 0.07)
val pale = vec(1.0, 0.80, 0.34)
val umber = vec(0.30, 0.13, 0.03)
val poppy = vec(0.80, 0.05, 0.02)

// a blade from `foot`, leaning further the higher it goes and narrowing to a point
fun blade(foot: Vec2, tall: Double, wide: Double, lean: Double): (GVec2) -> GFloat = { p ->
    val q = p - foot
    val up = clamp(q.y / tall, 0, 1)
    length(vec(q.x - up * up * (lean * tall), q.y - up * tall)) - (1.05 - up) * (wide / 2)
}
fun straw(foot: Vec2, tall: Double, wide: Double, lean: Double, base: Vec3, tip: Vec3): (GVec2) -> GVec3 = { p ->
    val up = clamp((p.y - foot.y) / tall, 0, 1)
    val across = (p.x - foot.x - up * up * (lean * tall)) / wide
    mix(base, tip, up) * (0.95 + across * 0.5 + 0.12 * sin(across * 17))
}

drawInto(painting, order = 2) {
    val seconds = renderer.frameCounter / 60.0
    for (i in 0 until stalks) {
        val near = (i / stalks.toDouble()).pow(1.3) // more of them far away, where they are small
        val seed = (i * 0.7548777) % 1.0
        val foot = vec((i * 0.618034) % 1.0 * 3.6 - 1.8, -0.24 - 0.98 * near)
        val tall = (0.07 + 0.24 * near) * (0.8 + 0.5 * seed)
        val wide = 0.007 + 0.017 * near
        // the wind crosses the field in waves
        val wave = sin(foot.x * 2.4 + foot.y * 5 - seconds * 1.7) + 0.5 * sin(foot.x * 7 - seconds * 2.9 + seed * 2)
        val lean = gust * (0.5 + 0.45 * wave) + 0.35 * (seed - 0.5)
        val light = 0.35 + 0.5 * near
        val tip = Vec3(gold).lerp(pale, ((0.5 + 0.35 * wave) * seed).coerceIn(0.0, 1.0).f)
        draw(
            blade(foot, tall, wide, lean),
            straw(foot, tall, wide, lean, Vec3(umber) * light.f, Vec3(tip) * light.f),
            within = ball(foot + vec(lean * tall / 2, tall / 2), tall / 2 * sqrt(1 + lean * lean) + wide),
        )
        if ((i * 0.4142136) % 1.0 < 1 / 60.0) {
            val top = foot + vec(lean * tall, tall)
            val round = (0.010 + 0.022 * near) * (0.8 + 0.5 * seed)
            draw(
                { p -> length((p - top) * vec(1, 1.3)) - round },
                { p ->
                    Vec3(poppy) *
                        light.f *
                        (0.25 + 1.1 * smoothstep(0.1, 0.5, length(p - top) / round) + 14 * (p.y - top.y))
                },
                within = ball(top, round),
            )
        }
    }
}
```

## 5. canvas: the shader that paints them

<!-- field-box id="strokes_canvas" index="4" -->

### Narrative

From `code`

Paints the window. Open the fragment property: it asks for the strokes near each pixel, the top one first,
and stops when nothing underneath could still be seen.

```edn [field-box id="strokes_canvas" role="properties"]
{"id" "strokes_canvas" "index" 4 "name" "canvas: the shader that paints them" "parents" ["root" "strokes_painting"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "strokes_painting"} "name" "canvas: the shader that paints them" "_tombstone" false "frame" #afield/rect [440.0 40.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "strokes_canvas_code_.kt" "lines" 16 "characters" 441 "sha256" "241c099ca7989e9ebb17419763a0df4f1d45ef1217f93e8d4b15892972c20eef"} {"name" "vertex" "language" "glsl" "path" "strokes_canvas_vertex_.glsl" "lines" 8 "characters" 257 "sha256" "15b26b6640f33f072ec45f44dc5c5032497145f00b475e66d80fd5c5fca2edfd"} {"name" "fragment" "language" "glsl" "path" "strokes_canvas_fragment_.glsl" "lines" 24 "characters" 831 "sha256" "6e4f1d43ed3443b7c52b401b9c5edb4f92b48c3bf2b24e28b0749279407a9526"}]}
```

```kotlin [field-property box="strokes_canvas" name="code" path="strokes_canvas_code_.kt"]
/*
Paints the window. Open the fragment property: it asks for the strokes near each pixel, the top one first,
and stops when nothing underneath could still be seen.
*/
val module = moduleHere {
    depthTest = false
    depthWrite = false
    blend = false
}
val sheet = fullscreenTriangle(module)
module += "sheet" to sheet
renderer += "painting" to module

loop {
    if (renderer.frameCounter % 30 == 0L) markdown("scene", "$painting")
}
```

```glsl [field-property box="strokes_canvas" name="vertex" path="strokes_canvas_vertex_.glsl"]
#version 450
// one triangle that covers the window; uv is 0..1 across it, y up
layout(location = 0) out vec2 uv;
void main() {
    vec2 p = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    uv = p;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
```

```glsl [field-property box="strokes_canvas" name="fragment" path="strokes_canvas_fragment_.glsl"]
#version 450
#include "closures/painting"

layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

void main() {
    vec2 size = 1.0 / fwidth(uv);
    vec2 p = (uv * 2.0 - 1.0) * vec2(size.x / size.y, 1.0);
    float pixel = 2.0 / size.y;

    vec3 c = vec3(0.0);
    float bare = 1.0; // how much of what is underneath still shows
    ivec2 at;
    for (int i = painting_last(p, 0.01, at); i >= 0 && bare > 0.004; i = painting_previous(p, 0.01, at)) {
        float d = painting_shape(i, p);
        float cover = smoothstep(pixel, -pixel, d);
        c += bare * cover * painting_shade(i, p);
        // thick paint: its edge shades what it lies on
        bare *= (1.0 - cover) * (1.0 - 0.5 * exp(-400.0 * max(d, 0.0)));
    }
    c += bare * vec3(0.01, 0.02, 0.06);
    color = vec4(1.0 - exp(-1.7 * c), 1.0);
}
```

## 6. sky

<!-- field-box id="strokes_sky" index="5" -->

### Narrative

From `code`

Nine thousand strokes that follow the wind. `lights` are the moon and the stars: the wind circles each of
them, and the paint near them is brighter. Add one, or move one, and run the box.

```edn [field-box id="strokes_sky" role="properties"]
{"id" "strokes_sky" "index" 5 "name" "sky" "parents" ["root" "strokes_painting"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "strokes_painting"} "name" "sky" "_tombstone" false "frame" #afield/rect [40.0 360.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "strokes_sky_code_.kt" "lines" 84 "characters" 3464 "sha256" "56458b119e550fe2222caedecd5d3987ee79582dbd26c97e4218d89f80ad490a"}]}
```

```kotlin [field-property box="strokes_sky" name="code" path="strokes_sky_code_.kt"]
/*
Nine thousand strokes that follow the wind. `lights` are the moon and the stars: the wind circles each of
them, and the paint near them is brighter. Add one, or move one, and run the box.
*/
import afield.graphics.closures.*

// a line `long` by `wide` through `at`, bent like a bow
fun stroke(at: Vec2, angle: Double, long: Double, wide: Double, bend: Double): (GVec2) -> GFloat = { p ->
    val q = rotate(p - at, -angle)
    length(vec(max(abs(q.x) - long / 2, 0), q.y + bend * q.x * q.x)) - wide / 2
}

// streaks along it where the bristles went, and more light on its upper edge
fun bristles(at: Vec2, angle: Double, wide: Double, paint: Vec3, seed: Double): (GVec2) -> GVec3 = { p ->
    val q = rotate(p - at, -angle)
    val hairs = sin(q.y * (19 / wide) + seed) * sin(q.y * (11 / wide) + q.x * 9 + seed * 3)
    paint * (0.95 + 0.17 * hairs + q.y * (0.35 * cos(angle) / wide))
}

class Light(val at: Vec2, val size: Double, val colour: Vec3, val turn: Double)
val lights = [
    Light(vec(1.08, 0.62), 0.22, vec(1.0, 0.55, 0.08), 1.0),
    Light(vec(-1.22, 0.70), 0.12, vec(0.95, 0.68, 0.20), -1.0),
    Light(vec(-0.62, 0.34), 0.09, vec(0.90, 0.80, 0.38), 1.0),
    Light(vec(-0.16, 0.80), 0.09, vec(0.95, 0.66, 0.20), -1.0),
    Light(vec(0.56, 0.20), 0.08, vec(0.85, 0.82, 0.42), -1.0),
]
val swirl = Light(vec(0.22, 0.52), 0.34, vec(0.16, 0.42, 0.55), 1.6)

// which way the wind goes at `at`
fun wind(at: Vec2): Vec2 {
    var x = 1.0
    var y = 0.35 * sin(at.x * 2.6 + 0.5)
    for (l in lights + swirl) {
        val dx = at.x.d - l.at.x
        val dy = at.y.d - l.at.y
        val pull = 5 * l.turn * exp(-(dx * dx + dy * dy) / (l.size * l.size * 1.6))
        x -= dy / l.size * pull
        y += dx / l.size * pull
    }
    return vec(x, y)
}

val midnight = vec(0.006, 0.014, 0.085)
val blue = vec(0.014, 0.065, 0.24)
val teal = vec(0.07, 0.24, 0.34)

fun skyColour(at: Vec2, seed: Double): Vec3 {
    val height = ((at.y + 0.3) / 1.3).coerceIn(0.0, 1.0)
    var c = Vec3(teal).lerp(blue, (height * 1.7).coerceAtMost(1.0).f).lerp(midnight, (height * height * 0.8).f)
    c = c.lerp(teal, (0.45 * seed * seed).f)
    for (l in lights + swirl) {
        val d = at.distance(l.at) / l.size
        // a bright middle, then rings
        val glow = exp(-d * d * 1.6) + 0.45 * exp(-(d - 1.35) * (d - 1.35) * 9)
        c = c.lerp(l.colour, (glow * (0.75 + 0.5 * seed)).coerceIn(0.0, 1.0).f)
    }
    return c
}

val strokes = 9000

drawInto(painting, order = 0) {
    val seconds = renderer.frameCounter / 60.0
    for (i in 0 until strokes) {
        // spread evenly, in no visible order
        val home = vec((i * 0.7548777) % 1.0 * 3.5 - 1.75, (i * 0.5698403) % 1.0 * 1.45 - 0.38)
        val seed = (i * 0.618034) % 1.0
        // each stroke is laid down, drifts with the wind and is painted over
        val age = (seconds * 0.10 + seed) % 1.0
        val way = wind(home)
        val angle = atan2(way.y, way.x).d
        val at = home + vec(cos(angle), sin(angle)) * (0.10 * (age - 0.5))
        val long = 0.085 + 0.05 * seed
        val wide = (0.016 + 0.008 * seed) * sqrt(sin(PI * age))
        val ahead = wind(at + vec(cos(angle), sin(angle)) * (long / 2))
        val bend = -sin(atan2(ahead.y, ahead.x).d - angle) / long
        draw(
            stroke(at, angle, long, wide, bend),
            bristles(at, angle, wide, skyColour(home, seed), seed * 40),
            within = ball(at, long / 2 + wide),
        )
    }
}
```

## 7. the shader, written out

<!-- field-box id="strokes_glsl" index="6" -->

### Narrative

From `code` tags: `#include`

The GLSL behind `#include "closures/painting"`. Field writes it from the closures. The strokes share four
shapes and four shades, and "canvas" calls them through `painting_shape` and `painting_shade`. Change a
lambda in "sky" or "wheat", run that box, and read what it became here.

```edn [field-box id="strokes_glsl" role="properties"]
{"id" "strokes_glsl" "index" 6 "name" "the shader, written out" "parents" ["root" "strokes_painting"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "strokes_painting"} "name" "the shader, written out" "_tombstone" false "frame" #afield/rect [1040.0 40.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "strokes_glsl_code_.kt" "lines" 16 "characters" 574 "sha256" "3c0cdc2138b8b6037eda9c1135af1ed1be25e15dd8f5be4ef87ab81bfb447f9e"}]}
```

```kotlin [field-property box="strokes_glsl" name="code" path="strokes_glsl_code_.kt"]
/*
The GLSL behind `#include "closures/painting"`. Field writes it from the closures. The strokes share four
shapes and four shades, and "canvas" calls them through `painting_shape` and `painting_shade`. Change a
lambda in "sky" or "wheat", run that box, and read what it became here.
*/
var shown = ""

loop {
    val glsl = painting.glsl()
    if (glsl != shown) {
        val listing = "<pre>${highlightSyntax(glsl)}</pre>"
        display("GLSL", "<div style='width:900px;height:560px;overflow:auto'>$listing</div>")
        displayOpen("GLSL")
    }
    shown = glsl
}
```

