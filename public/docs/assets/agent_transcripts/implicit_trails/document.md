# Field Document: implicit_trails

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole" "coast"]}
```

## 1. coastlines

<!-- field-box id="implicit_trails_coastlines" index="0" -->

### Narrative

From `coast`

--- RectSL SDF prelude -------------------------------------------------
Exact signed distance to an axis-aligned box of half-extent b, centred at
the origin: positive outside, negative inside, gradient of unit length
everywhere outside.

```edn [field-box id="implicit_trails_coastlines" role="properties"]
{"id" "implicit_trails_coastlines" "index" 0 "name" "coastlines" "parents" ["root"] "children" ["implicit_trails_currents"] "properties" {"children" #{#afield/box "implicit_trails_currents"} "parents" #{#afield/box "root"} "name" "coastlines" "_tombstone" false "frame" #afield/rect [320.0 45.0 210.0 68.0]} "blockProperties" [{"name" "coast" "language" "text" "lines" 78 "characters" 2517 "sha256" "c02423a76ce4efec921be3781b94352e69842928605fcf17bb6a75abfc922894"} {"name" "code" "language" "kotlin" "path" "implicit_trails_coastlines_code_.kt" "lines" 17 "characters" 602 "sha256" "567f572170266c645cc2ec486014b3e868223b1557496b47c68f55f92e81b2fd"}]}
```

```text [field-property box="implicit_trails_coastlines" name="coast"]
// --- RectSL SDF prelude -------------------------------------------------
// Exact signed distance to an axis-aligned box of half-extent b, centred at
// the origin: positive outside, negative inside, gradient of unit length
// everywhere outside.
float rectslBox(vec2 p, vec2 b) {
    vec2 d = abs(p) - b;
    return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0);
}

// A rect in world space: undo the rotation about its centre, then measure.
float rectslRect(vec2 p, vec2 centre, vec2 halfExtent, float rot) {
    vec2 q = p - centre;
    float c = cos(rot);
    float s = sin(rot);
    return rectslBox(vec2(c * q.x + s * q.y, -s * q.x + c * q.y), halfExtent);
}

// Polynomial smooth minimum (Quilez). At k = 0 this is exactly min(); above it
// the two fields fuse over a band of width k instead of creasing.
float rectslSmin(float a, float b, float k) {
    if (k <= 0.0) return min(a, b);
    float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}

// forward declarations: the track graph is a DAG, not a tree
float rectslTrack0(float t);

float rectslTrack0(float t) {
    if (t <= 0.0) return 0.0;
    if (t >= 12.0) return 6.283185;
    if (t < 12.0) {
        float u = clamp((t - 0.0) / 12.0, 0.0, 1.0);
        float u2 = u * u;
        float u3 = u2 * u;
        return (2.0 * u3 - 3.0 * u2 + 1.0) * 0.0 + (u3 - 2.0 * u2 + u) * 3.1415925 + (-2.0 * u3 + 3.0 * u2) * 6.283185 + (u3 - u2) * 3.1415925;
    }
    return 6.283185;
}

// west
float rectslShape0(vec2 p, float t) {
    vec2 c = vec2(0.0);
    float rot = 0.0;
    c += vec2(-1.65, -0.35);
    rot += -0.54;
    return rectslRect(p, c, abs(0.5 * vec2(0.62, 2.4)), rot);
}

// pivot
float rectslShape1(vec2 p, float t) {
    float rot = 0.0;
    rot += rectslTrack0(t);
    return rectslRect(p, vec2(0.0), abs(0.5 * vec2(0.55, 2.8)), rot);
}

// east
float rectslShape2(vec2 p, float t) {
    vec2 c = vec2(0.0);
    float rot = 0.0;
    c += vec2(1.85, 0.38);
    rot += 0.72;
    return rectslRect(p, c, abs(0.5 * vec2(0.85, 1.6)), rot);
}

float rectslUnion0(vec2 p, float t) {
    float d = rectslShape0(p, t);
    { float e = rectslShape1(p, t);
      d = (d > 1e8 || e > 1e8) ? min(d, e) : rectslSmin(d, e, 0.95); }
    { float e = rectslShape2(p, t);
      d = (d > 1e8 || e > 1e8) ? min(d, e) : rectslSmin(d, e, 0.95); }
    return d;
}

// 3 rect(s), smooth-unioned over 0.95 wall unit(s). Positive outside, negative inside.
float scene(vec2 p, float t) {
    return rectslUnion0(p, t);
}
```

```kotlin [field-property box="implicit_trails_coastlines" name="code" path="implicit_trails_coastlines_code_.kt"]
import afield.lang.rectsl.RectAnimationOracle
import afield.lang.rectsl.RectSLGlsl
import afield.lang.rectsl.RectSLSdfOptions

// Edit the three bars and relaunch. The compute shader imports scene(p,t).
val score = """
#rectsl
->wall 9 6 abstract
->duration 12
->fps 30

"west" rect 0.62 ->w 2.4 ->h -1.65 ->x -0.35 ->y -0.54 ->rot ;
"pivot" rect 0.55 ->w 2.8 ->h '( 0=0 12=6.283185 ) ->rot ;
"east" rect 0.85 ->w 1.6 ->h 1.85 ->x 0.38 ->y 0.72 ->rot ;
"""
val program = RectAnimationOracle.compile(score).program
prop<String>(coast) = RectSLGlsl.emitSdf(program, "scene", RectSLSdfOptions(0.95)).glsl
```

## 2. press

<!-- field-box id="implicit_trails_press" index="1" -->

```edn [field-box id="implicit_trails_press" role="properties"]
{"id" "implicit_trails_press" "index" 1 "name" "press" "parents" ["root"] "children" ["implicit_trails_currents"] "properties" {"children" #{#afield/box "implicit_trails_currents"} "parents" #{#afield/box "root"} "name" "press" "_tombstone" false "frame" #afield/rect [45.0 45.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "implicit_trails_press_code_.kt" "lines" 8 "characters" 185 "sha256" "f6520ce841e40716d7df77b0264483efb0d19f8f4b8c729ef8294158170154b4"}]}
```

```kotlin [field-property box="implicit_trails_press" name="code" path="implicit_trails_press_code_.kt"]
prop<Window>(window)
prop<Renderer>(renderer)

once.renderer {
    window = Window("Implicit Trails", false, Rect(60.0, 80.0, 900.0, 600.0))
    Renderer(window)
}
start(renderer::run)
```

## 3. currents

<!-- field-box id="implicit_trails_currents" index="2" -->

```edn [field-box id="implicit_trails_currents" role="properties"]
{"id" "implicit_trails_currents" "index" 2 "name" "currents" "parents" ["root" "implicit_trails_press" "implicit_trails_coastlines"] "children" ["implicit_trails_ink"] "properties" {"children" #{#afield/box "implicit_trails_ink"} "parents" #{#afield/box "root" #afield/box "implicit_trails_press" #afield/box "implicit_trails_coastlines"} "name" "currents" "_tombstone" false "frame" #afield/rect [180.0 170.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "implicit_trails_currents_code_.kt" "lines" 32 "characters" 926 "sha256" "69441100fed5ac6a48018e441c45eadd48d457d6fec38b33d9ad4032dca25963"} {"name" "compute" "language" "glsl" "path" "implicit_trails_currents_compute_.glsl" "lines" 54 "characters" 1673 "sha256" "b319d95ba9fdb24294bf24dae02435084f68c2d91cd4c3df82ef04a4855a61e7"}]}
```

```kotlin [field-property box="implicit_trails_currents" name="code" path="implicit_trails_currents_code_.kt"]
var across = 0.32
var along = 1.1
var turn = 0.22
controlGroup("flow") {
    slider("across", -1.0, 1.0, step = 0.01, initialValue = across) { across = it }
    slider("along", -2.0, 2.0, step = 0.01, initialValue = along) { along = it }
    slider("turn", -1.0, 1.0, step = 0.01, initialValue = turn) { turn = it }
}

// 128 by 64 invocations, one per particle.
val count = 128 * 64
prop<Int>(nStrokes) = count
prop<FrameBufferGroup>(paths) = defaultBuffer { size = (count * 25).vec4s }.buffer

val flow = computeModuleHere {}
val stepper = ComputeMesh()
flow += "step" to stepper
flow += "publish" to computeBarrier(graphics = true)
renderer += "flow" to flow
var tick = 0
var phase = 2.3
stepper.paths = { paths }
stepper.tick = { tick++ }
stepper.across = { across.f }
stepper.along = { along.f }
stepper.phase = {
    phase = (phase + turn / 60 + 12) % 12
    phase.f
}
stepper.x = count / 64
stepper.y = 1
stepper.z = 1
```

```glsl [field-property box="implicit_trails_currents" name="compute" path="implicit_trails_currents_compute_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 64) in;

// 25 samples per stroke. xy in wall units, z age in steps, w ink load.
layout(std430, buffer_reference) buffer Paths {
    vec4 point[];
};
layout(push_constant) uniform Push {
    Paths paths;
    uint tick;
    float across;
    float along;
    float phase;
} pc;

{% property "coastlines.coast" %}

float noise01(uint x) {
    x ^= x >> 16;
    x *= 0x7feb352du;
    x ^= x >> 15;
    x *= 0x846ca68bu;
    return float(x ^ (x >> 16)) / 4294967296.0;
}

vec2 velocity(vec2 p) {
    vec2 e = vec2(0.008, 0);
    float t = pc.phase;
    vec2 g = vec2(scene(p + e.xy, t) - scene(p - e.xy, t),
                  scene(p + e.yx, t) - scene(p - e.yx, t)) / (2.0 * e.x);
    vec2 n = g / max(length(g), 0.12);
    // Pull from either side toward the zero contour. Rotate the normal for circulation.
    return -pc.across * tanh(2.0 * scene(p, t)) * n + pc.along * vec2(-n.y, n.x);
}

void main() {
    uint i = gl_GlobalInvocationID.x;
    uint b = i * 25u;
    vec4 s = pc.paths.point[b];
    if (pc.tick < 6u || s.z >= 300.0 || any(greaterThan(abs(s.xy), vec2(5, 3.5)))) {
        uint k = i * 4u + pc.tick * 32771u;
        s.xy = (vec2(noise01(k), noise01(k+1u)) - 0.5) * vec2(9, 6);
        s.z = pc.tick < 6u ? noise01(k+2u) * 300.0 : 0.0;
        s.w = noise01(k+3u);
        for (uint j = 0u; j < 25u; ++j) pc.paths.point[b+j] = s;
        return;
    }
    for (uint j = 24u; j > 0u; --j) pc.paths.point[b+j] = pc.paths.point[b+j-1u];
    float dt = 0.012 + 0.012 * s.w;
    s.xy += dt * velocity(s.xy + 0.5 * dt * velocity(s.xy));
    s.z += 1.0;
    pc.paths.point[b] = s;
}
```

## 4. ink

<!-- field-box id="implicit_trails_ink" index="3" -->

### Narrative

From `code`

Each pair of consecutive positions becomes a tapered ribbon segment.

```edn [field-box id="implicit_trails_ink" role="properties"]
{"id" "implicit_trails_ink" "index" 3 "name" "ink" "parents" ["root" "implicit_trails_currents"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "implicit_trails_currents"} "name" "ink" "_tombstone" false "frame" #afield/rect [180.0 310.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "implicit_trails_ink_code_.kt" "lines" 12 "characters" 364 "sha256" "96c09738d414354d931a615eb941758ce5500a0cf31f1c3ffbd6001590a7db3d"} {"name" "vertex" "language" "glsl" "path" "implicit_trails_ink_vertex_.glsl" "lines" 27 "characters" 1010 "sha256" "4d6f8f22ac42d717c920c5c1bfb3a64d38370f3653a8f42c79c55425d13dc6e5"} {"name" "fragment" "language" "glsl" "path" "implicit_trails_ink_fragment_.glsl" "lines" 8 "characters" 281 "sha256" "1c415a73259e752d1c19e4db344bc7286af9f9c7c1ea0f11323a8c2752adbcb9"}]}
```

```kotlin [field-property box="implicit_trails_ink" name="code" path="implicit_trails_ink_code_.kt"]
// Each pair of consecutive positions becomes a tapered ribbon segment.
val ink = moduleHere {
    primitiveType = triangles
    depthTest = false
    depthWrite = false
}
val paper = Mesh()
ink += "strokes" to paper
renderer += "ink" to ink
paper.paths = { paths }
paper.aspectRatio = { window.width / window.height.toFloat() }
paper.set(nStrokes * 24 * 6, 0) {}
```

```glsl [field-property box="implicit_trails_ink" name="vertex" path="implicit_trails_ink_vertex_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require
layout(std430, buffer_reference) buffer Paths {
    vec4 point[];
};
layout(push_constant) uniform Push {
    Paths paths;
    float aspectRatio;
} pc;
layout(location = 0) out vec3 brush;

void main() {
    int segment = gl_VertexIndex / 6;
    int j = segment % 24;
    int b = segment / 24 * 25;
    int corner = gl_VertexIndex % 6;
    int k = j + int(corner == 1 || corner == 2 || corner == 4);
    float side = corner == 0 || corner == 1 || corner == 3 ? -1.0 : 1.0;
    vec4 p = pc.paths.point[b+k];
    vec2 d = pc.paths.point[b+max(0,k-1)].xy - pc.paths.point[b+min(24,k+1)].xy;
    vec2 normal = vec2(-d.y, d.x) / max(length(d), 0.0001);
    float taper = 1.0 - float(k)/24.0;
    float width = (0.004 + 0.009 * p.w * p.w) * (0.35 + taper);
    vec2 pos = p.xy + normal * side * width;
    gl_Position = vec4(pos / (3.0 * vec2(pc.aspectRatio, 1)), 0, 1);
    brush = vec3(side, taper * smoothstep(0, 32, 300.0 - pc.paths.point[b].z), p.w);
}
```

```glsl [field-property box="implicit_trails_ink" name="fragment" path="implicit_trails_ink_fragment_.glsl"]
#version 450
layout(location = 0) in vec3 brush;
layout(location = 0) out vec4 color;
void main() {
    float a = (1.0 - smoothstep(0.15, 1.0, abs(brush.x))) * brush.y;
    vec3 pigment = mix(vec3(0.32,0.66,0.8), vec3(1,0.94,0.76), brush.z);
    color = vec4(pigment, a * 0.64);
}
```

