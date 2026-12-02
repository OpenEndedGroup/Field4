# Field Document: gpu_demo_fur

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 1 "persistentProperties" ["contents" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. shell fur

<!-- field-box id="gpu_demo_fur" index="0" -->

### Narrative

From `code`

The controls; each push constant reads its variable every frame.

```edn [field-box id="gpu_demo_fur" role="properties"]
{"id" "gpu_demo_fur" "index" 0 "name" "shell fur" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "shell fur" "_tombstone" false "frame" #afield/rect [320.0 80.0 320.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "gpu_demo_fur_vertex_.glsl" "lines" 34 "characters" 1253 "sha256" "36e5e40b8b13e7075cb5e0aca15d3f6fed096178dff878d8797fb6957e565012"} {"name" "fragment" "language" "glsl" "path" "gpu_demo_fur_fragment_.glsl" "lines" 36 "characters" 1352 "sha256" "14cadd95ceb3204bf4c2dc335d0efd0b744286ae5dd27f2d0a9b6cabe17b1f22"} {"name" "code" "language" "kotlin" "path" "gpu_demo_fur_code_.kt" "lines" 63 "characters" 2116 "sha256" "51c2e79724e90fab4b497c8611a822eb13ef0910d41fb2cf3d60b89737075a16"}]}
```

```glsl [field-property box="gpu_demo_fur" name="vertex" path="gpu_demo_fur_vertex_.glsl"]
#version 450
layout(location = 0) in vec3 pos;
layout(location = 1) in vec3 nor;
layout(location = 2) in vec2 uv;
layout(location = 3) in float shell; // which copy of the surface this vertex belongs to, 0 is the skin

layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    float shells; // how many shells to draw, of the mesh's 64
    float furLength; // distance from the skin to the outermost shell
    float density; // strands per unit of uv
    float gravity; // how far the tips droop
} pc;

layout(location = 0) out vec3 fnor;
layout(location = 1) out vec2 fuv;
layout(location = 2) out float h;

void main() {
    if (shell >= pc.shells) {
        // A shell beyond the slider: put it outside the clip volume so it draws nothing.
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    // h runs 0 at the skin to 1 at the outermost shell drawn.
    h = shell / max(pc.shells - 1.0, 1.0);
    // Each shell is the skin pushed out along its normal, and pulled down a little more the
    // further out it is, so the strands bend under gravity.
    vec3 p = pos + nor * pc.furLength * h - vec3(0.0, pc.gravity * pc.furLength * h * h, 0.0);
    fnor = nor;
    fuv = uv;
    gl_Position = pc.p * pc.m * vec4(p, 1.0);
}
```

```glsl [field-property box="gpu_demo_fur" name="fragment" path="gpu_demo_fur_fragment_.glsl"]
#version 450
layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    float shells;
    float furLength;
    float density;
    float gravity;
} pc;

layout(location = 0) in vec3 fnor;
layout(location = 1) in vec2 fuv;
layout(location = 2) in float h;
layout(location = 0) out vec4 outColor;

float hash(vec2 c) {
    return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453);
}

void main() {
    // The uv plane is cut into cells, one strand per cell. A strand is a disc around a jittered
    // point in its cell, and it gets thinner towards its tip.
    vec2 g = fuv * vec2(2.0, 1.0) * pc.density;
    vec2 cell = floor(g);
    vec2 centre = vec2(hash(cell), hash(cell + 17.0)) * 0.6 + 0.2;
    float strandLength = 0.4 + 0.6 * hash(cell + 3.0); // strands are not all the same length
    float radius = 0.45 * (1.0 - h / strandLength);
    if (h > 0.0 && (h > strandLength || distance(fract(g), centre) > radius)) discard;

    // Light from the upper left. Roots are darker than tips: self-shadowing inside the coat.
    vec3 n = normalize(fnor);
    float diffuse = clamp(dot(n, normalize(vec3(-0.5, 0.8, 0.6))) * 0.7 + 0.3, 0.0, 1.0);
    float occlusion = mix(0.25, 1.0, h);
    vec3 tint = mix(vec3(0.35, 0.18, 0.08), vec3(0.95, 0.72, 0.45), hash(cell + 9.0) * 0.4 + h * 0.6);
    outColor = vec4(tint * diffuse * occlusion, 1.0);
}
```

```kotlin [field-property box="gpu_demo_fur" name="code" path="gpu_demo_fur_code_.kt"]
// The controls; each push constant reads its variable every frame.
var shells = 32.0
var furLength = 0.12
var density = 120.0
var gravity = 0.6

slider("shells", min = 1.0, max = 64.0, step = 1.0, initialValue = shells) { shells = it }
slider("fur length", min = 0.0, max = 0.3, step = 0.005, initialValue = furLength) { furLength = it }
slider("strand density", min = 10.0, max = 300.0, step = 1.0, initialValue = density) { density = it }
slider("gravity", min = 0.0, max = 2.0, step = 0.05, initialValue = gravity) { gravity = it }

var module = moduleHere()
var m = Mesh()
module += "fur" to m
renderer += "shell fur" to module

val camera = Camera()
camera.at = vec(0.0, 1.1, 1.7)
camera.target = vec(0.0, 0.0, 0.0)
m.p = camera.p
m.m = camera.m
m.shells = { shells.toFloat() }
m.furLength = { furLength.toFloat() }
m.density = { density.toFloat() }
m.gravity = { gravity.toFloat() }

// A torus, u around the ring and v around the tube, copied 64 times: copy `s` is shell `s`.
val maxShells = 64
val nu = 96
val nv = 48
val ring = 0.75
val tube = 0.32
val perShell = (nu + 1) * (nv + 1)
m.set(perShell * maxShells, nu * nv * 2 * maxShells) {
    for (s in 0 until maxShells) {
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
                shell.add(s.toDouble())
            }
        }
    }
    for (s in 0 until maxShells) {
        for (i in 0 until nu) {
            for (j in 0 until nv) {
                val a = s * perShell + i * (nv + 1) + j
                val b = a + nv + 1
                tri.add(a, b, a + 1)
                tri.add(b, b + 1, a + 1)
            }
        }
    }
}

// Keyboard control over the camera, read from the renderer window (R resets it).
var kc by keyCamera(camera = camera)
```

