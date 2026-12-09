# Field Document: gpu_demo_fur

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 1 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. shell fur

<!-- field-box id="gpu_demo_fur" index="0" -->

### Narrative

From `code`

The controls; each push constant reads its variable every frame.

```edn [field-box id="gpu_demo_fur" role="properties"]
{"id" "gpu_demo_fur" "index" 0 "name" "shell fur" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "shell fur" "_tombstone" false "frame" #afield/rect [320.0 80.0 320.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "gpu_demo_fur_vertex_.glsl" "lines" 41 "characters" 1876 "sha256" "63fc821f955420e0db7308d17f8ddf863c91fe6eb562713a6adfeb1fb1d8fed2"} {"name" "fragment" "language" "glsl" "path" "gpu_demo_fur_fragment_.glsl" "lines" 52 "characters" 2019 "sha256" "c0d140b455cb4c1cc0a6719e423e2a14b3afa9452944d2dad8484f9f4c122f39"} {"name" "code" "language" "kotlin" "path" "gpu_demo_fur_code_.kt" "lines" 93 "characters" 3652 "sha256" "34bcd857a703ebca282ae93c6c0bffd7fec27139e9578b243bc503e526bb2352"}]}
```

```glsl [field-property box="gpu_demo_fur" name="vertex" path="gpu_demo_fur_vertex_.glsl"]
#version 450
layout(location = 0) in vec3 pos;
layout(location = 1) in vec3 nor;
layout(location = 2) in vec2 uv;
layout(location = 3) in float shell; // which copy of the surface this vertex belongs to, 0 is the skin; -1 a fin
layout(location = 4) in vec2 fin; // for a fin: x along its edge in uv units, y 0 at its foot and 1 at its top

layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye; // the camera's position, xyz
    float shells; // how many shells to draw, of the mesh's 64
    float furLength; // distance from the skin to the outermost shell
    float density; // strands per unit of uv
    float gravity; // how far the tips droop
    float fins; // 0 no fins; 1 fins; 2 fins on the right half only, to compare
} pc;

layout(location = 0) out vec3 fnor;
layout(location = 1) out vec2 fuv;
layout(location = 2) out float h;
layout(location = 3) out float edgeOn; // for a fin: 1 where its edge is on the silhouette, 0 face-on

void main() {
    bool isFin = shell < 0.0;
    bool hidden = isFin ? (pc.fins < 0.5 || (pc.fins > 1.5 && pos.x < 0.0)) : shell >= pc.shells;
    if (hidden) {
        // Put it outside the clip volume so it draws nothing.
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    // h runs 0 at the skin to 1 at the outermost shell drawn, or up a fin from foot to top.
    h = isFin ? fin.y : shell / max(pc.shells - 1.0, 1.0);
    // Each shell is the skin pushed out along its normal, and pulled down a little more the
    // further out it is, so the strands bend under gravity. A fin's top follows the same curve.
    vec3 p = pos + nor * pc.furLength * h - vec3(0.0, pc.gravity * pc.furLength * h * h, 0.0);
    edgeOn = isFin ? 1.0 - abs(dot(nor, normalize(pc.eye.xyz - pos))) : -1.0;
    fnor = nor;
    fuv = isFin ? vec2(fin.x, 0.0) : uv;
    gl_Position = pc.p * pc.m * vec4(p, 1.0);
}
```

```glsl [field-property box="gpu_demo_fur" name="fragment" path="gpu_demo_fur_fragment_.glsl"]
#version 450
layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye;
    float shells;
    float furLength;
    float density;
    float gravity;
    float fins;
} pc;

layout(location = 0) in vec3 fnor;
layout(location = 1) in vec2 fuv;
layout(location = 2) in float h;
layout(location = 3) in float edgeOn;
layout(location = 0) out vec4 outColor;

float hash(vec2 c) {
    return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453);
}

void main() {
    float strandLength;
    vec2 cell;
    if (edgeOn < 0.0) {
        // A shell. The uv plane is cut into cells, one strand per cell. A strand is a disc
        // around a jittered point in its cell, and it gets thinner towards its tip.
        vec2 g = fuv * vec2(2.0, 1.0) * pc.density;
        cell = floor(g);
        vec2 centre = vec2(hash(cell), hash(cell + 17.0)) * 0.6 + 0.2;
        strandLength = 0.4 + 0.6 * hash(cell + 3.0); // strands are not all the same length
        float radius = 0.45 * (1.0 - h / strandLength);
        if (h > 0.0 && (h > strandLength || distance(fract(g), centre) > radius)) discard;
    }
    else {
        // A fin: the same strands seen from the side, as tapering lines up from the fin's foot.
        // Fins only show near the silhouette, where the shells' slices turn edge-on and gap.
        float g = fuv.x * pc.density * 2.0;
        cell = vec2(floor(g), 7.0);
        strandLength = 0.4 + 0.6 * hash(cell + 3.0);
        float width = 0.4 * (1.0 - h / strandLength);
        if (h > strandLength || abs(fract(g) - 0.5) > width || edgeOn < 0.6 + 0.3 * hash(cell)) discard;
    }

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
var shells = 24.0
var furLength = 0.12
var density = 120.0
var gravity = 0.6
var fins = 2.0

slider("shells", min = 1.0, max = 64.0, step = 1.0, initialValue = shells) { shells = it }
slider("fur length", min = 0.0, max = 0.3, step = 0.005, initialValue = furLength) { furLength = it }
slider("strand density", min = 10.0, max = 300.0, step = 1.0, initialValue = density) { density = it }
slider("gravity", min = 0.0, max = 2.0, step = 0.05, initialValue = gravity) { gravity = it }
slider("fins: none, all, right half", min = 0.0, max = 2.0, step = 1.0, initialValue = fins) { fins = it }

var module = moduleHere()
var m = Mesh()
module += "fur" to m
renderer += "shell fur" to module

val camera = Camera()
camera.at = vec(0.0, 1.25, 1.95)
camera.target = vec(0.0, 0.0, 0.0)
m.p = camera.p
m.m = camera.m
// The vertex shader needs to know where we are, to show fins only along the silhouette.
m.eye = { Vec4(camera.at.x.f, camera.at.y.f, camera.at.z.f, 1f) }
m.shells = { shells.toFloat() }
m.furLength = { furLength.toFloat() }
m.density = { density.toFloat() }
m.gravity = { gravity.toFloat() }
m.fins = { fins.toFloat() }

// A torus, u around the ring and v around the tube, copied 64 times: copy `s` is shell `s`.
// After the shells come the fins: a quad standing up on every edge of the grid, shell -1.
val maxShells = 64
val nu = 96
val nv = 48
val ring = 0.75
val tube = 0.32
val perShell = (nu + 1) * (nv + 1)
val edges = nu * (nv + 1) + (nu + 1) * nv
fun point(i: Int, j: Int): Pair<Vec3, Vec3> {
    val u = 2 * PI * i / nu
    val v = 2 * PI * j / nv
    val n = vec(cos(v) * cos(u), sin(v), cos(v) * sin(u))
    return vec(ring * cos(u) + tube * n.x, tube * n.y, ring * sin(u) + tube * n.z) to n
}
m.set(perShell * maxShells + edges * 4, nu * nv * 2 * maxShells + edges * 2) {
    for (s in 0 until maxShells) {
        for (i in 0..nu) {
            for (j in 0..nv) {
                val (at, n) = point(i, j)
                pos.add(at.x, at.y, at.z)
                nor.add(n.x, n.y, n.z)
                uv.add(i / nu.toDouble(), j / nv.toDouble())
                shell.add(s.toDouble())
                fin.add(0.0, 0.0)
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
    // One fin from grid point (i0, j0) to (i1, j1); `from` and `to` are its ends in uv units
    // along the edge, so strands are spaced as they are on the shells.
    var next = perShell * maxShells
    fun addFin(i0: Int, j0: Int, i1: Int, j1: Int, from: Double, to: Double) {
        for ((i, j, t) in [Triple(i0, j0, from), Triple(i1, j1, to)]) {
            val (at, n) = point(i, j)
            for (up in 0..1) {
                pos.add(at.x, at.y, at.z)
                nor.add(n.x, n.y, n.z)
                uv.add(i / nu.toDouble(), j / nv.toDouble())
                shell.add(-1.0)
                fin.add(t, up.toDouble())
            }
        }
        tri.add(next, next + 2, next + 1)
        tri.add(next + 2, next + 3, next + 1)
        next += 4
    }
    for (i in 0 until nu) for (j in 0..nv) addFin(i, j, i + 1, j, i / nu.toDouble(), (i + 1) / nu.toDouble())
    for (i in 0..nu) for (j in 0 until nv) addFin(i, j, i, j + 1, j * 0.5 / nv, (j + 1) * 0.5 / nv)
}

// Keyboard control over the camera, read from the renderer window (R resets it).
var kc by keyCamera(camera = camera)
```

