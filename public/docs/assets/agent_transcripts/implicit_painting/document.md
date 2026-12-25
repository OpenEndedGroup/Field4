# Field Document: implicit_painting

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 7 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole" "coast" "paints"]}
```

## 1. press

<!-- field-box id="implicit_painting_press" index="0" -->

```edn [field-box id="implicit_painting_press" role="properties"]
{"id" "implicit_painting_press" "index" 0 "name" "press" "parents" ["root"] "children" ["implicit_painting_currents"] "properties" {"children" #{#afield/box "implicit_painting_currents"} "parents" #{#afield/box "root"} "name" "press" "_tombstone" false "frame" #afield/rect [45.0 45.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "implicit_painting_press_code_.kt" "lines" 8 "characters" 187 "sha256" "b72162144f5061ff1af4b0fd2631d26c122c8707934f6d2de680007b5020964a"}]}
```

```kotlin [field-property box="implicit_painting_press" name="code" path="implicit_painting_press_code_.kt"]
prop<Window>(window)
prop<Renderer>(renderer)

once.renderer {
    window = Window("Implicit Painting", false, Rect(60.0, 80.0, 900.0, 600.0))
    Renderer(window)
}
start(renderer::run)
```

## 2. coastlines

<!-- field-box id="implicit_painting_coastlines" index="1" -->

### Narrative

From `coast`

--- RectSL SDF prelude -------------------------------------------------
Exact signed distance to an axis-aligned box of half-extent b, centred at
the origin: positive outside, negative inside, gradient of unit length
everywhere outside.

```edn [field-box id="implicit_painting_coastlines" role="properties"]
{"id" "implicit_painting_coastlines" "index" 1 "name" "coastlines" "parents" ["root"] "children" ["implicit_painting_currents"] "properties" {"children" #{#afield/box "implicit_painting_currents"} "parents" #{#afield/box "root"} "name" "coastlines" "_tombstone" false "frame" #afield/rect [320.0 45.0 210.0 68.0]} "blockProperties" [{"name" "coast" "language" "text" "lines" 78 "characters" 2517 "sha256" "c02423a76ce4efec921be3781b94352e69842928605fcf17bb6a75abfc922894"} {"name" "code" "language" "kotlin" "path" "implicit_painting_coastlines_code_.kt" "lines" 17 "characters" 602 "sha256" "567f572170266c645cc2ec486014b3e868223b1557496b47c68f55f92e81b2fd"}]}
```

```text [field-property box="implicit_painting_coastlines" name="coast"]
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

```kotlin [field-property box="implicit_painting_coastlines" name="code" path="implicit_painting_coastlines_code_.kt"]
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

## 3. currents

<!-- field-box id="implicit_painting_currents" index="2" -->

```edn [field-box id="implicit_painting_currents" role="properties"]
{"id" "implicit_painting_currents" "index" 2 "name" "currents" "parents" ["root" "implicit_painting_press" "implicit_painting_coastlines"] "children" ["implicit_painting_deposits" "implicit_painting_printmaking"] "properties" {"children" #{#afield/box "implicit_painting_deposits" #afield/box "implicit_painting_printmaking"} "parents" #{#afield/box "root" #afield/box "implicit_painting_press" #afield/box "implicit_painting_coastlines"} "name" "currents" "_tombstone" false "frame" #afield/rect [180.0 170.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "implicit_painting_currents_code_.kt" "lines" 34 "characters" 1025 "sha256" "119e2eb52f8e94d7ddf92d03ca01c9a03de13750a71e606ea1bdb9c814e03cbc"} {"name" "compute" "language" "glsl" "path" "implicit_painting_currents_compute_.glsl" "lines" 58 "characters" 1894 "sha256" "3570e436a7c6bf0bfd5bfb4c611116f6388fde43c700a43af192a92e35e5f8bf"}]}
```

```kotlin [field-property box="implicit_painting_currents" name="code" path="implicit_painting_currents_code_.kt"]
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

prop<FrameBufferGroup>(wind) = defaultBuffer { size = count.vec4s }.buffer
val flow = computeModuleHere {}
val stepper = ComputeMesh()
flow += "step" to stepper
flow += "publish" to computeBarrier(graphics = true)
renderer += "flow" to flow
var tick = 0
var phase = 2.3
stepper.paths = { paths }
stepper.wind = { wind }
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

```glsl [field-property box="implicit_painting_currents" name="compute" path="implicit_painting_currents_compute_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 64) in;

// 25 samples per stroke. xy in wall units, z age in steps, w ink load.
layout(std430, buffer_reference) buffer Paths {
    vec4 point[];
};
layout(push_constant) uniform Push {
    Paths paths;
    Paths wind;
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
    // One sample per invocation for a 128 by 64 streamline lookup grid.
    vec2 uv = (vec2(i % 128u, i / 128u) + 0.5) / vec2(128,64);
    pc.wind.point[i] = vec4(velocity((uv - 0.5) * vec2(9,6)), 0, 0);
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

## 4. deposits

<!-- field-box id="implicit_painting_deposits" index="3" -->

```edn [field-box id="implicit_painting_deposits" role="properties"]
{"id" "implicit_painting_deposits" "index" 3 "name" "deposits" "parents" ["root" "implicit_painting_currents"] "children" ["implicit_painting_wash"] "properties" {"children" #{#afield/box "implicit_painting_wash"} "parents" #{#afield/box "root" #afield/box "implicit_painting_currents"} "name" "deposits" "_tombstone" false "frame" #afield/rect [45.0 310.0 210.0 68.0]} "blockProperties" [{"name" "paints" "language" "text" "lines" 3 "characters" 314 "sha256" "a4d1a0c6cbaed0838d54ed03e9a9d8b63e7fb2a0850fabb89cf91cd347a87b5e"} {"name" "code" "language" "kotlin" "path" "implicit_painting_deposits_code_.kt" "lines" 36 "characters" 1071 "sha256" "33035cfa33a84d52b91f02040cb1cdcf6976ba89af8bf979c1a2c25695adfb10"} {"name" "vertex" "language" "glsl" "path" "implicit_painting_deposits_vertex_.glsl" "lines" 29 "characters" 1137 "sha256" "6576046f09081b9221a28ad720181576e77194d16d24f50e7e36b96f25d65eb6"} {"name" "fragment" "language" "glsl" "path" "implicit_painting_deposits_fragment_.glsl" "lines" 9 "characters" 311 "sha256" "c91e80e50fa8664051d547d8fa7e2b32de9a095fa6922d76e3fca1d4caa7bf39"}]}
```

```text [field-property box="implicit_painting_deposits" name="paints"]
const vec4 blue = vec4(7.594442844390869,1.2029345035552979,0.2026229351758957,7.670960621908307E-4);
const vec4 gold = vec4(0.0022960519418120384,0.020844729617238045,1.7768592834472656,0.025901736691594124);
const vec4 rose = vec4(0.04365753009915352,4.192869663238525,0.5634731650352478,0.0034926023799926043);
```

```kotlin [field-property box="implicit_painting_deposits" name="code" path="implicit_painting_deposits_code_.kt"]
import org.lwjgl.vulkan.VK10.*
import afield.graphics.paint.Watercolors
import afield.graphics.paint.WaterPigment

// One channel per pigment. Overlapping ribbons add their loads.
prop<RenderToTexture>(loads) = RenderToTexture {
    width = 1620
    height = 1080
    format = VK_FORMAT_R16G16B16A16_SFLOAT
    useDepth = false
    clearFirst = true
    clearColor = vec(0, 0, 0, 0)
}
renderer.renderList += "loads" to loads
val dab = moduleHere {
    +loads
    primitiveType = triangles
    depthTest = false
    depthWrite = false
    blend = true
    srcColor = VK_BLEND_FACTOR_ONE
    dstColor = VK_BLEND_FACTOR_ONE
}
val ribbons = Mesh()
dab += "ribbons" to ribbons
loads += "paint" to dab
ribbons.paths = { paths }
ribbons.aspectRatio = { 1.5f }
ribbons.set(nStrokes * 24 * 6, 0) {}

fun optics(p: WaterPigment) = "vec4(" + p.k.joinToString(",") + "," + p.s + ")"
prop<String>(paints) = """
const vec4 blue = ${optics(Watercolors.phthaloBlue)};
const vec4 gold = ${optics(Watercolors.cadmiumYellow)};
const vec4 rose = ${optics(Watercolors.quinacridoneRose)};
"""
```

```glsl [field-property box="implicit_painting_deposits" name="vertex" path="implicit_painting_deposits_vertex_.glsl"]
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
    float width = (0.009 + 0.019 * p.w * p.w) * (0.35 + taper);
    vec2 pos = p.xy + normal * side * width;
    gl_Position = vec4(pos / (3.0 * vec2(pc.aspectRatio, 1)), 0, 1);
    brush = vec3(side, taper * smoothstep(0, 32, 300.0 - pc.paths.point[b].z), p.w);
    vec2 head = pc.paths.point[b].xy;
    brush.z = sin(head.x * 1.8 + head.y * 1.3 + sin(head.y * 3.0)) + (p.w - 0.5) * 1.25;
}
```

```glsl [field-property box="implicit_painting_deposits" name="fragment" path="implicit_painting_deposits_fragment_.glsl"]
#version 450
layout(location = 0) in vec3 brush;
layout(location = 0) out vec4 loadOut;
void main() {
    float a = (1.0 - smoothstep(0.12, 1.0, abs(brush.x))) * brush.y;
    vec3 dye = brush.z < -0.25 ? vec3(1,0,0) :
               brush.z < 0.53 ? vec3(0,1,0) : vec3(0,0,1);
    loadOut = vec4(a * dye, 1);
}
```

## 5. wash

<!-- field-box id="implicit_painting_wash" index="4" -->

### Narrative

From `code`

Follow the flow both ways, averaging quantities before resolving the wash.

```edn [field-box id="implicit_painting_wash" role="properties"]
{"id" "implicit_painting_wash" "index" 4 "name" "wash" "parents" ["root" "implicit_painting_deposits"] "children" ["implicit_painting_compare"] "properties" {"children" #{#afield/box "implicit_painting_compare"} "parents" #{#afield/box "root" #afield/box "implicit_painting_deposits"} "name" "wash" "_tombstone" false "frame" #afield/rect [45.0 445.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "implicit_painting_wash_code_.kt" "lines" 31 "characters" 1060 "sha256" "72adcdfd9af41c434c17a2b668a8b104fe6fc33f7bc19f066c43c5e11e48705d"} {"name" "vertex" "language" "glsl" "path" "implicit_painting_wash_vertex_.glsl" "lines" 6 "characters" 171 "sha256" "f39c5701c666bbed29df2953c4339e598ae2adcc7ce0a5af2bc0ada47a8ba7e5"} {"name" "fragment" "language" "glsl" "path" "implicit_painting_wash_fragment_.glsl" "lines" 76 "characters" 2785 "sha256" "af7d0c5f273bb1012410a385bb92ff4ca9a5ce3833867c3720ab57d096b3088b"}]}
```

```kotlin [field-property box="implicit_painting_wash" name="code" path="implicit_painting_wash_code_.kt"]
// Follow the flow both ways, averaging quantities before resolving the wash.
var reach = 0.28
var strength = 0.86
var body = 1.7
var mixing = 1.0
controlGroup("watercolor") {
    slider("reach", 0.0, 0.9, step = 0.01, initialValue = reach) { reach = it }
    slider("filter", 0.0, 1.0, step = 0.01, initialValue = strength) { strength = it }
    slider("paint", 0.0, 6.0, step = 0.05, initialValue = body) { body = it }
    slider("mix", 0.0, 1.0, step = 0.01, initialValue = mixing) { mixing = it }
}

prop<RenderToTexture>(sourcePaint) = loads
prop<BooleanArray>(splitView) = BooleanArray(1)
val washPass = moduleHere {
    primitiveType = triangles
    depthTest = false
    depthWrite = false
    blend = false
}
val sheet = Mesh()
washPass += "sheet" to sheet
renderer += "wash" to washPass
sheet.compare = { if (splitView[0]) 1f else 0f }
sheet.wind = { wind }
sheet.reach = { reach.f }
sheet.strength = { strength.f }
sheet.body = { body.f }
sheet.mixing = { mixing.f }
sheet.aspectRatio = { window.width / window.height.toFloat() }
sheet.set(3, 0) {}
```

```glsl [field-property box="implicit_painting_wash" name="vertex" path="implicit_painting_wash_vertex_.glsl"]
#version 450
layout(location = 0) out vec2 uv;
void main() {
    uv = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(uv * 2.0 - 1.0, 0, 1);
}
```

```glsl [field-property box="implicit_painting_wash" name="fragment" path="implicit_painting_wash_fragment_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;
layout(set = 0, binding = 0) uniform sampler2D sourcePaint;
layout(std430, buffer_reference) readonly buffer Grid {
    vec4 v[];
};
layout(push_constant) uniform Push {
    Grid wind;
    float reach;
    float strength;
    float body;
    float mixing;
    float aspectRatio;
    float compare;
} pc;

{% property "deposits.paints" %}

vec2 direction(vec2 p) {
    vec2 q = clamp(p * vec2(128,64) - 0.5, vec2(0), vec2(126.999,62.999));
    int i = int(q.x) + 128 * int(q.y);
    vec2 f = fract(q);
    vec2 d = mix(mix(pc.wind.v[i].xy, pc.wind.v[i+1].xy, f.x),
                 mix(pc.wind.v[i+128].xy, pc.wind.v[i+129].xy, f.x), f.y);
    return d / max(0.04, length(d)) / vec2(9,6);
}

// Triangular kernel, integrated in both directions in wall units.
vec3 filterPaint(vec2 p) {
    vec3 raw = textureLod(sourcePaint, p, 0).rgb;
    if (pc.strength == 0 || pc.reach == 0) return raw;
    vec3 sum = raw;
    float weight = 1;
    for (int signum = -1; signum <= 1; signum += 2) {
        vec2 q = p;
        float h = float(signum) * pc.reach / 10.0;
        for (int j = 1; j <= 10; j++) {
            q += h * direction(q);
            if (any(greaterThan(abs(q - 0.5), vec2(0.5)))) break;
            float w = 1.0 - float(j)/11.0;
            sum += w * textureLod(sourcePaint, q, 0).rgb;
            weight += w;
        }
    }
    return mix(raw, sum / weight, pc.strength);
}

// Field paint's aqueous km_layer, evaluated in RGB over warm paper.
// ks is integrated absorption (rgb) and scattering (w).
vec3 layer(vec4 ks) {
    vec3 ground = vec3(0.93, 0.89, 0.79);
    if (ks.w < 0.00001) return ground * exp(-2.0 * ks.rgb);
    vec3 a = 1.0 + ks.rgb / ks.w;
    vec3 b = sqrt(max(a*a - 1.0, vec3(0)));
    vec3 c = b / max(tanh(b * ks.w), vec3(1e-8));
    return (1.0 - ground * (a - c)) / (a - ground + c);
}

void main() {
    vec2 p = (uv - 0.5) * vec2(pc.aspectRatio / 1.5, 1) + 0.5;
    // Repeat the middle third so the three treatments see identical paint.
    int panel = pc.compare > 0.5 ? int(uv.x * 3.0) : -1;
    if (panel >= 0) p.x = 0.5 + (fract(uv.x * 3.0) - 0.5) * pc.aspectRatio / 4.5;
    float mixAmount = panel == 1 ? 0.0 : pc.mixing;
    vec3 m = vec3(0);
    if (abs(p.x - 0.5) <= 0.5) m = pc.body * (panel == 0 ? textureLod(sourcePaint, p, 0).rgb : filterPaint(p)) * vec3(0.42,1.4,0.65);
    vec3 result = layer(blue*m.r + gold*m.g + rose*m.b);
    float total = m.r + m.g + m.b;
    if (mixAmount < 1 && total > 0.00001) {
        vec3 separate = (m.r*layer(blue*total) + m.g*layer(gold*total) + m.b*layer(rose*total)) / total;
        result = mix(separate, result, mixAmount);
    }
    color = vec4(result, 1);
}
```

## 6. compare

<!-- field-box id="implicit_painting_compare" index="5" -->

### Narrative

From `code`

Launch again to return to the whole sheet.

```edn [field-box id="implicit_painting_compare" role="properties"]
{"id" "implicit_painting_compare" "index" 5 "name" "compare" "parents" ["root" "implicit_painting_wash"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "implicit_painting_wash"} "name" "compare" "_tombstone" false "frame" #afield/rect [45.0 575.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "implicit_painting_compare_code_.kt" "lines" 2 "characters" 75 "sha256" "c34f7084bd817e6cf75dbac2c83a0300372d1800a1adb195ccb5a16c334f8b31"}]}
```

```kotlin [field-property box="implicit_painting_compare" name="code" path="implicit_painting_compare_code_.kt"]
// Launch again to return to the whole sheet.
splitView[0] = !splitView[0]
```

## 7. printmaking

<!-- field-box id="implicit_painting_printmaking" index="6" -->

```edn [field-box id="implicit_painting_printmaking" role="properties"]
{"id" "implicit_painting_printmaking" "index" 6 "name" "printmaking" "parents" ["root" "implicit_painting_currents"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "implicit_painting_currents"} "name" "printmaking" "_tombstone" false "frame" #afield/rect [340.0 310.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "implicit_painting_printmaking_code_.kt" "lines" 75 "characters" 2878 "sha256" "c2d1eaf4dbb139e3e497eb8b8ef0e9defc315724d443d47905e773655a4b47d8"}]}
```

```kotlin [field-property box="implicit_painting_printmaking" name="code" path="implicit_painting_printmaking_code_.kt"]
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import afield.graphics.paint.*

// Launch once per impression. Freeze the same velocity grid the filter follows.
val fieldSample = FloatArray(128 * 64 * 4)
wind.read { get(fieldSample) }
check(fieldSample.any { abs(it) > 0.0001f }) { "Launch currents and give the flow some speed." }

fun velocityAt(x: Double, y: Double): Pair<Double, Double> {
    val u = (x * 0.128 - 0.5).coerceIn(0.0, 126.999)
    val v = (y * 0.096 - 0.5).coerceIn(0.0, 62.999)
    val i = 4 * (u.toInt() + 128 * v.toInt())
    val fx = u - u.toInt()
    val fy = v - v.toInt()
    fun row(j: Int) = fieldSample[j] * (1 - fx) + fieldSample[j + 4] * fx
    fun part(j: Int) = row(j) * (1 - fy) + row(j + 512) * fy
    return part(i) to part(i + 1)
}

fun trace(x0: Double, y0: Double, steps: Int): FLine {
    val path = FLine().moveTo(x0, y0)
    var x = x0
    var y = y0
    for (i in 0 until steps) {
        val d = velocityAt(x, y)
        val mid = velocityAt(x + 2 * d.first, y + 2 * d.second)
        x += 4 * mid.first
        y += 4 * mid.second
        if (x !in 24.0..976.0 || y !in 24.0..642.0) break
        path.lineTo(x, y)
    }
    return path
}

frames {
    val proof = withContext(Dispatchers.Default) {
        val page = PaintCanvas.paper(630, aspect = 1.5, paper = Paper.ColdPress, sizeMm = 170.0, seed = 31)
        val broad = page.waterBrush(width = 60.0)
        val nib = page.waterBrush(width = 11.0)
        val random = kotlin.random.Random(18)
        try {
            page.wet(FLine().rect(30, 30, 940, 606), microns = 10.0)
            for (i in 0 until 15) {
                ensureActive()
                val x = 120.0 + 760 * random.nextDouble()
                val y = 105.0 + 450 * random.nextDouble()
                val paint = when {
                    x + y * 0.4 < 495 -> Watercolors.phthaloBlue * 3.4
                    x + y * 0.4 < 730 -> Watercolors.cadmiumYellow * 5.0
                    else -> Watercolors.quinacridoneRose * 4.3
                }
                broad.load(paint)
                page.wash(trace(x, y, 94), broad, pressure = [0.13, 0.86, 0.55, 0.04], speed = 275.0)
            }
            page.waitSeconds(0.65)
            for (i in 0 until 16) {
                ensureActive()
                val x = 130.0 + 730 * random.nextDouble()
                val y = 125.0 + 410 * random.nextDouble()
                nib.load(Watercolors.sumi * 8.0, fill = 0.86)
                page.wash(trace(x, y, 128), nib, pressure = [0.12, 0.7, 0.18, 0.03], speed = 285.0)
            }
            page.waitSeconds(0.4)
            page.png(wet = true)
        } finally {
            broad.close()
            nib.close()
            page.close()
        }
    }
    display("impression", proof)
    displayOpen("impression")
}
```

