# Field Document: gpu_demo_car_paint

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 1 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. layered car paint

<!-- field-box id="gpu_demo_car_paint" index="0" -->

### Narrative

From `code`

The controls; each push constant reads its variable every frame.

```edn [field-box id="gpu_demo_car_paint" role="properties"]
{"id" "gpu_demo_car_paint" "index" 0 "name" "layered car paint" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "layered car paint" "_tombstone" false "frame" #afield/rect [320.0 80.0 320.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "gpu_demo_car_paint_vertex_.glsl" "lines" 25 "characters" 696 "sha256" "c26aa1482d3b374bcf912430e5a1c36e950e2cf0252b035e6d1b83e2d57d8678"} {"name" "fragment" "language" "glsl" "path" "gpu_demo_car_paint_fragment_.glsl" "lines" 69 "characters" 2815 "sha256" "2a2ebd5ee2c3cb45a3f0576e90f4a15cff8516de77ae21ffcd0adbc2b6f05e3d"} {"name" "code" "language" "kotlin" "path" "gpu_demo_car_paint_code_.kt" "lines" 60 "characters" 1979 "sha256" "0cbbbaeae4240d6d2e0191832428b27a5e77675baaa5e7fc5439dd00d7750264"}]}
```

```glsl [field-property box="gpu_demo_car_paint" name="vertex" path="gpu_demo_car_paint_vertex_.glsl"]
#version 450
layout(location = 0) in vec3 pos;
layout(location = 1) in vec3 nor;
layout(location = 2) in vec2 uv;

layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye; // the camera's position, xyz
    float stage; // 0 the three stages side by side; 1 base coat; 2 with flakes; 3 with clear coat
    float flakeSize; // flakes per unit of uv, across the tube
    float sparkle; // how bright the flakes glint
    float coat; // clear-coat strength
} pc;

layout(location = 0) out vec3 fpos;
layout(location = 1) out vec3 fnor;
layout(location = 2) out vec2 fuv;

void main() {
    fpos = pos;
    fnor = nor;
    fuv = uv;
    gl_Position = pc.p * pc.m * vec4(pos, 1.0);
}
```

```glsl [field-property box="gpu_demo_car_paint" name="fragment" path="gpu_demo_car_paint_fragment_.glsl"]
#version 450
layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye;
    float stage;
    float flakeSize;
    float sparkle;
    float coat;
} pc;

layout(location = 0) in vec3 fpos;
layout(location = 1) in vec3 fnor;
layout(location = 2) in vec2 fuv;
layout(location = 0) out vec4 outColor;

float hash(vec2 c) {
    return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453);
}

// What the clear coat reflects: a studio of a bright sky, a dark floor, and two long soft boxes.
vec3 environment(vec3 r) {
    vec3 sky = mix(vec3(0.02), vec3(0.7, 0.75, 0.8), smoothstep(-0.2, 0.6, r.y));
    float strip = smoothstep(0.92, 0.97, 1.0 - abs(r.x - 0.5)) * step(0.1, r.y);
    float strip2 = smoothstep(0.95, 0.98, 1.0 - abs(r.x + 0.6)) * step(0.0, r.y);
    return sky + vec3(4.0) * (strip + strip2);
}

void main() {
    vec3 n = normalize(fnor);
    vec3 v = normalize(pc.eye.xyz - fpos);
    vec3 l = normalize(vec3(-0.4, 0.8, 0.5));
    vec3 h = normalize(l + v);

    // Which stages to draw: all on one torus, split left to right, or the one the slider names.
    float stage = pc.stage > 0.5 ? pc.stage : (fpos.x < -0.3 ? 1.0 : (fpos.x < 0.3 ? 2.0 : 3.0));

    // 1. The base coat: a deep red, darker where it faces away from the light and from us (the
    // pigment looks richer at grazing angles in real paint, so the colour shifts too).
    float ndl = max(dot(n, l), 0.0);
    float ndv = max(dot(n, v), 0.0);
    vec3 base = mix(vec3(0.25, 0.0, 0.04), vec3(0.6, 0.02, 0.05), ndv);
    vec3 colour = base * (0.08 + ndl);

    // 2. Metallic flakes: a cell of the uv grid is one flake, a tiny mirror tilted at random.
    // Each glints when its own tilted normal reflects the light towards us.
    if (stage >= 2.0) {
        vec2 g = fuv * vec2(3.0, 1.0) * pc.flakeSize;
        vec2 cell = floor(g);
        vec3 tilt = vec3(hash(cell), hash(cell + 5.0), hash(cell + 11.0)) * 2.0 - 1.0;
        vec3 fn = normalize(n + 0.35 * tilt);
        float glint = pow(max(dot(fn, h), 0.0), 120.0);
        // The flakes also brighten the paint around the highlight, broadly, the way metallic
        // paint does even where no single flake is resolved.
        float sheen = pow(max(dot(n, h), 0.0), 12.0);
        colour += pc.sparkle * glint * vec3(1.0, 0.9, 0.8) + sheen * base * 1.5;
    }

    // 3. The clear coat: varnish over everything, a mirror whose strength follows Fresnel
    // (Schlick's approximation): a few percent face-on, nearly all of it at grazing angles.
    if (stage >= 3.0) {
        float fresnel = 0.04 + 0.96 * pow(1.0 - ndv, 5.0);
        vec3 r = reflect(-v, n);
        float highlight = pow(max(dot(n, h), 0.0), 800.0) * 20.0;
        colour = mix(colour, environment(r), pc.coat * fresnel) + pc.coat * highlight;
    }

    outColor = vec4(colour, 1.0);
}
```

```kotlin [field-property box="gpu_demo_car_paint" name="code" path="gpu_demo_car_paint_code_.kt"]
// The controls; each push constant reads its variable every frame.
var stage = 0.0
var flakeSize = 400.0
var sparkle = 3.0
var coat = 1.0

slider("stage: side by side, base, flakes, clear coat", min = 0.0, max = 3.0, step = 1.0, initialValue = stage) {
    stage = it
}
slider("flakes per tube", min = 20.0, max = 600.0, step = 1.0, initialValue = flakeSize) { flakeSize = it }
slider("flake sparkle", min = 0.0, max = 10.0, step = 0.1, initialValue = sparkle) { sparkle = it }
slider("clear coat", min = 0.0, max = 1.0, step = 0.01, initialValue = coat) { coat = it }

var module = moduleHere()
var m = Mesh()
module += "torus" to m
renderer += "car paint" to module

val camera = Camera()
camera.at = vec(0.0, 1.1, 1.7)
camera.target = vec(0.0, 0.0, 0.0)
m.p = camera.p
m.m = camera.m
// The fragment shader needs to know where we are, for the reflection and the Fresnel term.
m.eye = { Vec4(camera.at.x.f, camera.at.y.f, camera.at.z.f, 1f) }
m.stage = { stage.toFloat() }
m.flakeSize = { flakeSize.toFloat() }
m.sparkle = { sparkle.toFloat() }
m.coat = { coat.toFloat() }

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

