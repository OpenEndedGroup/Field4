# Field Document: gpu_demo_hatching

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 1 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. tonal art map hatching

<!-- field-box id="gpu_demo_hatching" index="0" -->

### Narrative

From `code`

The controls; each push constant reads its variable every frame.

```edn [field-box id="gpu_demo_hatching" role="properties"]
{"id" "gpu_demo_hatching" "index" 0 "name" "tonal art map hatching" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "tonal art map hatching" "_tombstone" false "frame" #afield/rect [320.0 80.0 320.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "gpu_demo_hatching_vertex_.glsl" "lines" 22 "characters" 591 "sha256" "2cbb39fb5edcd5ea3fcede88e21ac9bc76d94c11737658b09d99823d86939f95"} {"name" "fragment" "language" "glsl" "path" "gpu_demo_hatching_fragment_.glsl" "lines" 59 "characters" 2684 "sha256" "f2212dbb8ae4896e2e1c2c9cd4d2012ac585c28e76dd6b6fd45b0f76258915d8"} {"name" "code" "language" "kotlin" "path" "gpu_demo_hatching_code_.kt" "lines" 56 "characters" 1825 "sha256" "57459ee7a729c499a975641fe9b3eeed575c996aff5170049572b7339953ccd9"}]}
```

```glsl [field-property box="gpu_demo_hatching" name="vertex" path="gpu_demo_hatching_vertex_.glsl"]
#version 450
layout(location = 0) in vec3 pos;
layout(location = 1) in vec3 nor;
layout(location = 2) in vec2 uv;

layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    float spacing; // stroke rows per unit of uv
    float strokeWidth; // stroke width in window pixels
    float lightAngle; // the light's direction around the vertical, radians
    float gamma; // tone curve: above 1 darkens the midtones
} pc;

layout(location = 0) out vec3 fnor;
layout(location = 1) out vec2 fuv;

void main() {
    fnor = nor;
    fuv = uv;
    gl_Position = pc.p * pc.m * vec4(pos, 1.0);
}
```

```glsl [field-property box="gpu_demo_hatching" name="fragment" path="gpu_demo_hatching_fragment_.glsl"]
#version 450
layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    float spacing;
    float strokeWidth;
    float lightAngle;
    float gamma;
} pc;

layout(location = 0) in vec3 fnor;
layout(location = 1) in vec2 fuv;
layout(location = 0) out vec4 outColor;

float hash(vec2 c) {
    return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453);
}

// One family of strokes: rows of coordinate `across`, `offset` of a row apart from the family
// before it, broken into dashes along `along`. Each row is nudged and bent a little by a hash
// of its index, so they read as drawn by hand. The width is in window pixels, whatever the
// distance, which is what a TAM's mip levels keep constant.
float strokes(float across, float along, float offset, float seed) {
    float c = across - offset;
    float row = floor(c + 0.5);
    float wobble = (hash(vec2(row, seed)) - 0.5) * 0.25 + 0.06 * sin(along * 0.4 + 6.28 * hash(vec2(row, seed + 1.0)));
    float d = abs(c - row - wobble) / max(fwidth(c), 1e-5);
    // Dashes: each row is cut into pieces of random length, a few of them left out.
    float piece = floor(along * 0.35 + hash(vec2(row, seed + 2.0)) * 7.0);
    float keep = step(0.12, hash(vec2(row * 13.0 + piece, seed + 3.0)));
    return keep * (1.0 - smoothstep(pc.strokeWidth * 0.5 - 0.6, pc.strokeWidth * 0.5 + 0.6, d));
}

// Tone k of the six, 0 is bare paper. The tones nest: every stroke of tone k is in tone k + 1
// too, so blending between neighbouring tones only ever adds strokes.
float tam(float k, vec2 g) {
    float ink = 0.0;
    if (k >= 1.0) ink = max(ink, strokes(g.y, g.x, 0.0, 1.0));
    if (k >= 2.0) ink = max(ink, strokes(g.y, g.x, 0.5, 2.0));
    if (k >= 3.0) ink = max(ink, max(strokes(g.y, g.x, 0.25, 3.0), strokes(g.y, g.x, 0.75, 4.0)));
    if (k >= 4.0) ink = max(ink, strokes(g.x, g.y, 0.0, 5.0));
    if (k >= 5.0) ink = max(ink, strokes(g.x, g.y, 0.5, 6.0));
    if (k >= 6.0) ink = max(ink, strokes((g.x + g.y) * 0.7071, (g.x - g.y) * 0.7071, 0.25, 7.0));
    return ink;
}

void main() {
    vec3 light = normalize(vec3(cos(pc.lightAngle), 0.35, sin(pc.lightAngle)));
    // A little ambient light, so only the side facing away reaches the darkest tone.
    float lit = clamp(dot(normalize(fnor), light) * 0.8 + 0.2, 0.0, 1.0);
    // Darkness 0..6 picks two neighbouring tones; the fraction blends them.
    float tone = 6.0 * pow(1.0 - lit, 1.0 / pc.gamma);
    float k = floor(tone);
    vec2 g = fuv * vec2(3.0, 1.0) * pc.spacing;
    float ink = mix(tam(k, g), tam(k + 1.0, g), tone - k);
    vec3 paper = vec3(0.96, 0.93, 0.85);
    vec3 pen = vec3(0.015, 0.012, 0.01);
    outColor = vec4(mix(paper, pen, ink), 1.0);
}
```

```kotlin [field-property box="gpu_demo_hatching" name="code" path="gpu_demo_hatching_code_.kt"]
// The controls; each push constant reads its variable every frame.
var spacing = 32.0
var strokeWidth = 3.0
var lightAngle = 2.6
var gamma = 1.0

slider("stroke spacing", min = 4.0, max = 80.0, step = 1.0, initialValue = spacing) { spacing = it }
slider("stroke width (px)", min = 0.5, max = 8.0, step = 0.1, initialValue = strokeWidth) { strokeWidth = it }
slider("light angle", min = 0.0, max = 2 * PI, step = 0.01, initialValue = lightAngle) { lightAngle = it }
slider("tone curve", min = 0.3, max = 3.0, step = 0.05, initialValue = gamma) { gamma = it }

var module = moduleHere()
var m = Mesh()
module += "torus" to m
renderer += "hatching" to module

val camera = Camera()
camera.at = vec(0.0, 1.1, 1.7)
camera.target = vec(0.0, 0.0, 0.0)
m.p = camera.p
m.m = camera.m
m.spacing = { spacing.toFloat() }
m.strokeWidth = { strokeWidth.toFloat() }
m.lightAngle = { lightAngle.toFloat() }
m.gamma = { gamma.toFloat() }

// A torus, u around the ring and v around the tube.
val nu = 128
val nv = 64
val ring = 0.75
val tube = 0.32
m.set((nu + 1) * (nv + 1), nu * nv * 2) {
    for (i in 0..nu) {
        for (j in 0..nv) {
            val u = 2 * PI * i / nu
            val v = 2 * PI * j / nv
            val nx = cos(v) * cos(u)
            val ny = sin(v)
            val nz = cos(v) * sin(u)
            pos.add(ring * cos(u) + tube * nx, tube * ny, ring * sin(u) + tube * nz)
            nor.add(nx, ny, nz)
            uv.add(i / nu.toDouble(), j / nv.toDouble())
        }
    }
    for (i in 0 until nu) {
        for (j in 0 until nv) {
            val a = i * (nv + 1) + j
            val b = a + nv + 1
            tri.add(a, b, a + 1)
            tri.add(b, b + 1, a + 1)
        }
    }
}

// Keyboard control over the camera, read from the renderer window (R resets it).
var kc by keyCamera(camera = camera)
```

