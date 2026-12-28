# Field Document: shader_line_counts

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="slc_renderer" index="0" -->

```edn [field-box id="slc_renderer" role="properties"]
{"id" "slc_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["slc_stones" "slc_sum" "slc_pixels"] "properties" {"children" #{#afield/box "slc_stones" #afield/box "slc_sum" #afield/box "slc_pixels"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "slc_renderer_code_.kt" "lines" 12 "characters" 260 "sha256" "e7b02a6c1356c50a81ffbb4add32bf1e4d1a01fc0125d7fb6521c36574fdcfe5"}]}
```

```kotlin [field-property box="slc_renderer" name="code" path="slc_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false

once.renderer {
    window = Window("Field", initialDimensions = Rect(760.0, 80.0, 960.0, 540.0))
    Renderer(window)
}
start(renderer::run)
```

## 2. the stones

<!-- field-box id="slc_stones" index="1" -->

### Narrative

From `code`

Everything is in this box's fragment property. Open it, press F1 and choose Toggle Live Line Heat.

```edn [field-box id="slc_stones" role="properties"]
{"id" "slc_stones" "index" 1 "name" "the stones" "parents" ["root" "slc_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "slc_renderer"} "name" "the stones" "_tombstone" false "frame" #afield/rect [40.0 200.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "slc_stones_code_.kt" "lines" 25 "characters" 750 "sha256" "f1e976b054a29987c10f1bcfa182b525aeb78c5b1d5113567ffdd4d319cc8277"} {"name" "vertex" "language" "glsl" "path" "slc_stones_vertex_.glsl" "lines" 7 "characters" 242 "sha256" "7d039eb927c1b1b4d915acea23ebeae5e3602304d00f319e6d8b9f5b0b8728ca"} {"name" "fragment" "language" "glsl" "path" "slc_stones_fragment_.glsl" "lines" 122 "characters" 4282 "sha256" "646b56718a5d0a5909a2f9f130e1b8a257649fe31e6c2242f7674ece9fe248af"} {"name" "notes" "language" "markdown" "path" "slc_stones_notes_.md" "lines" 13 "characters" 797 "sha256" "9b32d93729f45660b53ce136574dce84cc2ce68b0c277fbc8214a78122029eff"}]}
```

```kotlin [field-property box="slc_stones" name="code" path="slc_stones_code_.kt"]
// Everything is in this box's fragment property. Open it, press F1 and choose Toggle Live Line Heat.
var steps = 45
var turning = 0.05
controlGroup("walk") {
    slider("steps", min = 10.0, max = 200.0, initialValue = steps.toDouble()) { steps = it.toInt() }
    slider("turning", min = 0.0, max = 0.5, initialValue = turning) { turning = it }
}

val module = moduleHere {
    depthTest = false
    depthWrite = false
    blend = false
}
val view = fullscreenTriangle(module)
var angle = 2.5
view.angle = { angle.toFloat() }
view.aspect = {
    val size = renderer.swapChain.swapChainExtent
    size.width().toFloat() / size.height()
}
view.steps = { steps }
module += "view" to view
renderer += "stones" to module

loop { angle += turning / 60.0 }
```

```glsl [field-property box="slc_stones" name="vertex" path="slc_stones_vertex_.glsl"]
#version 450
// one triangle that covers the window; uv is 0..1 across it, y up
layout(location = 0) out vec2 uv;
void main() {
    uv = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
}
```

```glsl [field-property box="slc_stones" name="fragment" path="slc_stones_fragment_.glsl"]
#version 450
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;
layout(push_constant) uniform Push {
    float angle; // of the camera around the ring, in radians
    float aspect;
    int steps; // the most a ray may take
} pc;

const float MISSED = -1.0;
const float GAVE_UP = -2.0;
const float SECTOR = 6.2831853 / 9.0; // nine stones to the ring
const float MISSING = 3.0; // gaps with no lintel
const float FALLEN = 6.0;
const vec3 SUN = normalize(vec3(-0.75, 0.24, -0.55));

float block(vec3 p, vec3 size, float corner) {
    vec3 d = abs(p) - size + corner;
    return length(max(d, 0.0)) + min(max(d.x, max(d.y, d.z)), 0.0) - corner;
}

// The distance from p to the nearest stone. Metres, more or less, with the water at y = 0.
float stones(vec3 p) {
    float ball = length(p - vec3(0.0, 0.8, 0.0)) - 4.4;
    if (ball > 0.4) {
        return ball;
    }

    float around = atan(p.z, p.x);
    float n = round(around / SECTOR);
    float turn = n * SECTOR;
    vec3 q = vec3(cos(turn) * p.x + sin(turn) * p.z, p.y, cos(turn) * p.z - sin(turn) * p.x);
    float d = block(q - vec3(3.4, 0.8, 0.0), vec3(0.26, 1.1, 0.5), 0.1);

    // a lintel across every gap but two, where the nearest is a neighbour's
    float gap = floor(around / SECTOR);
    if (gap == MISSING) {
        gap += around > (MISSING + 0.5) * SECTOR ? 1.0 : -1.0;
    }
    if (gap == FALLEN) {
        gap += around > (FALLEN + 0.5) * SECTOR ? 1.0 : -1.0;
    }
    float middle = (gap + 0.5) * SECTOR;
    vec3 r = vec3(cos(middle) * p.x + sin(middle) * p.z, p.y, cos(middle) * p.z - sin(middle) * p.x);
    return min(d, block(r - vec3(3.25, 2.04, 0.0), vec3(0.28, 0.16, 1.18), 0.07));
}

float walk(vec3 from, vec3 along) {
    float t = 0.03;
    for (int i = 0; i < pc.steps; i++) {
        vec3 p = from + along * t;
        if (p.y > 2.3 && along.y > 0.0) {
            return MISSED; // over the top, and climbing
        }
        float d = stones(p);
        if (d < -0.02) {
            return t; // inside a stone: a step was too long
        }
        if (d < 0.0006 * t + 0.0004) {
            return t;
        }
        t += 0.8 * d;
        if (t > 30.0) {
            return MISSED;
        }
    }
    return GAVE_UP;
}

vec3 sky(vec3 along) {
    float up = max(along.y, 0.0);
    vec3 c = mix(vec3(0.98, 0.52, 0.26), vec3(0.13, 0.20, 0.42), pow(up, 0.45));
    float sun = max(dot(along, SUN), 0.0);
    return c + vec3(1.0, 0.55, 0.25) * (0.35 * pow(sun, 12.0) + 3.0 * pow(sun, 900.0));
}

float slope(vec3 p, vec3 e) {
    return stones(p + e) - stones(p - e);
}

vec3 stone(vec3 p, vec3 along) {
    vec2 e = vec2(0.002, 0.0);
    vec3 n = normalize(vec3(slope(p, e.xyy), slope(p, e.yxy), slope(p, e.yyx)));
    vec3 light = vec3(0.10, 0.13, 0.22) * (0.7 + 0.5 * n.y);
    float facing = dot(n, SUN);
    if (facing > 0.0) {
        // turned to the sun, so ask whether another stone is in the way
        if (walk(p + n * 0.01, SUN) == MISSED) {
            light += vec3(1.5, 0.82, 0.42) * facing;
        }
    }
    return light * vec3(0.72, 0.68, 0.62);
}

void main() {
    vec2 s = (uv * 2.0 - 1.0) * vec2(pc.aspect, 1.0);
    vec3 eye = vec3(cos(pc.angle) * 8.2, 1.35, sin(pc.angle) * 8.2);
    vec3 ahead = normalize(vec3(0.0, 0.75, 0.0) - eye);
    vec3 side = normalize(cross(ahead, vec3(0.0, 1.0, 0.0)));
    vec3 along = normalize(ahead * 2.1 + side * s.x + cross(side, ahead) * s.y);

    float water = along.y < 0.0 ? -eye.y / along.y : 1e9;
    float t = walk(eye, along);
    vec3 c;
    if (t > 0.0 && t < water) {
        c = stone(eye + along * t, along);
    }
    else if (water < 1e9) {
        vec3 p = eye + along * water;
        float ripple = 0.012 / (1.0 + 0.003 * water * water); // smaller than a pixel in the distance
        vec3 n = normalize(vec3(ripple * sin(p.x * 9.0 + p.z * 4.0), 1.0, ripple * sin(p.z * 11.0 - p.x * 3.0)));
        vec3 bounced = reflect(along, n);
        float again = walk(p, bounced);
        vec3 seen = again > 0.0 ? stone(p + bounced * again, bounced) : sky(bounced);
        float mirror = 0.12 + 0.88 * pow(1.0 - max(-dot(along, n), 0.0), 4.0);
        c = mix(vec3(0.02, 0.05, 0.07), seen, mirror);
    }
    else {
        c = sky(along);
    }
    color = vec4(c / (1.0 + 0.35 * c), 1.0);
}
```

```markdown [field-property box="slc_stones" name="notes" path="slc_stones_notes_.md"]
Launch the renderer, then this box. Open the fragment property, press F1 and choose Toggle Live Line Heat. The
number after each line is how many times one frame reaches it.

Three lines to look at.

The grey one is a mistake. Two lintels should be missing from the ring and only one is: `gap == FALLEN` never
happens, because atan runs from -pi to pi and so numbers the gaps from -5 to 4. Change FALLEN to -3.0.

`return t; // inside a stone` should never run, and does for a hundred pixels or so. Put the cursor on it, press
F1 and choose Light the Pixels That Reach This Line. They are along the waterline, where the first step of a
reflected ray, 0.03, is already inside the stone it stands beside.

`return GAVE_UP` is a ray that ran out of steps. Light its pixels and move the steps slider.
```

## 3. which pixels, from code

<!-- field-box id="slc_pixels" index="2" -->

```edn [field-box id="slc_pixels" role="properties"]
{"id" "slc_pixels" "index" 2 "name" "which pixels, from code" "parents" ["root" "slc_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "slc_renderer"} "name" "which pixels, from code" "_tombstone" false "frame" #afield/rect [40.0 360.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "slc_pixels_code_.kt" "lines" 16 "characters" 546 "sha256" "a52e65e33af8542af88a039d81e75203f175cc26a44f027049e032bb255b2440"} {"name" "notes" "language" "markdown" "path" "slc_pixels_notes_.md" "lines" 2 "characters" 180 "sha256" "83abfefdc95fcc3c2ade78d3067df63c1027b43bd003f99833f21e46c6b58267"}]}
```

```kotlin [field-property box="slc_pixels" name="code" path="slc_pixels_code_.kt"]
import afield.graphics.shader.*

// Light the pixels of "the stones" that reach this line of its shader. Try "inside a stone", or "light +=".
val find = "return GAVE_UP"

val stones = named("the stones")
val line = stones.fragment!!.lines().indexOfFirst { find in it } + 1
val counts = stones.shaderLineCountsHere(highlights = true)
reloadShader(stones)
counts.highlight(line)

loop {
    if (renderer.frameCounter % 30 == 0L) {
        markdown("reached", "`$find` is reached **${counts.count(line)}** times by ${counts.runs()} pixels")
    }
}
```

```markdown [field-property box="slc_pixels" name="notes" path="slc_pixels_notes_.md"]
The same as Light the Pixels That Reach This Line, from a box. To put the picture back, run
named("the stones").shaderLineCountsHere(LineCounting.OFF) and launch the stones again.
```

## 4. a sum you can check

<!-- field-box id="slc_sum" index="3" -->

```edn [field-box id="slc_sum" role="properties"]
{"id" "slc_sum" "index" 3 "name" "a sum you can check" "parents" ["root" "slc_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "slc_renderer"} "name" "a sum you can check" "_tombstone" false "frame" #afield/rect [440.0 200.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "slc_sum_code_.kt" "lines" 45 "characters" 1163 "sha256" "25a534ac61ed6ca3a906986e2f11fb2a5d218ad4ee51bf96a29adb507eef22ae"} {"name" "compute" "language" "glsl" "path" "slc_sum_compute_.glsl" "lines" 14 "characters" 247 "sha256" "5ce77e7883cb11c02cbfc416a3d9208cdcf1ca09985bf9ce1b1e933304e79460"} {"name" "notes" "language" "markdown" "path" "slc_sum_notes_.md" "lines" 3 "characters" 210 "sha256" "98f864fbaacfe9425e2446677f34ee0f42e6a7221e9737bd14ff66b81231c318"}]}
```

```kotlin [field-property box="slc_sum" name="code" path="slc_sum_code_.kt"]
import afield.graphics.shader.*

// Halve an even number, triple an odd one and add one, until it is 1. How often does each happen?
val numbers = 65536
val counts = shaderLineCountsHere()

val module = computeModuleHere {}
val everyNumber = ComputeMesh()
module += "every number" to everyNumber
everyNumber.x = numbers / 64
everyNumber.y = 1
everyNumber.z = 1
renderer += "collatz" to module

// the same, one number at a time
var halved = 0L
var tripled = 0L
for (start in 1..numbers) {
    var n = start.toLong()
    while (n != 1L) {
        if (n % 2L == 0L) {
            n /= 2L
            halved++
        } else {
            n = 3L * n + 1L
            tripled++
        }
    }
}

fun reached(text: String) = counts.count(compute!!.lines().indexOfFirst { text in it } + 1, "compute")

loop {
    if (renderer.frameCounter % 30 == 0L) {
        markdown(
            "counts",
            """
            | line | in the shader, each frame | in Kotlin |
            |---|---|---|
            | `n = n / 2u` | ${reached("n = n / 2u")} | $halved |
            | `n = 3u * n + 1u` | ${reached("n = 3u * n")} | $tripled |
            """,
        )
    }
}
```

```glsl [field-property box="slc_sum" name="compute" path="slc_sum_compute_.glsl"]
#version 450
layout(local_size_x = 64) in;

void main() {
    uint n = gl_GlobalInvocationID.x + 1u;
    while (n != 1u) {
        if (n % 2u == 0u) {
            n = n / 2u;
        }
        else {
            n = 3u * n + 1u;
        }
    }
}
```

```markdown [field-property box="slc_sum" name="notes" path="slc_sum_notes_.md"]
Counting from box code. shaderLineCountsHere() switches it on for this box's shaders, and
counts.count(line, "compute") says how often a line was reached in the last whole frame. The two columns agree
exactly.
```

