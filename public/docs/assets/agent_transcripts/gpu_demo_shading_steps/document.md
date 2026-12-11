# Field Document: gpu_demo_shading_steps

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 1 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. six steps of shading

<!-- field-box id="gpu_demo_shading_steps" index="0" -->

### Narrative

From `code`

The controls; each push constant reads its variable every frame.

```edn [field-box id="gpu_demo_shading_steps" role="properties"]
{"id" "gpu_demo_shading_steps" "index" 0 "name" "six steps of shading" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "six steps of shading" "_tombstone" false "frame" #afield/rect [320.0 80.0 320.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "gpu_demo_shading_steps_vertex_.glsl" "lines" 40 "characters" 1453 "sha256" "c248da90f95bfb5156c2e8c5444cdff08b817615c941a5450a7b408c65d1d0ee"} {"name" "fragment" "language" "glsl" "path" "gpu_demo_shading_steps_fragment_.glsl" "lines" 77 "characters" 2850 "sha256" "c222ba9ef526506dc3aa3794a271bd8e6e0762b3961fa2cd9aca1f4659ab3600"} {"name" "code" "language" "kotlin" "path" "gpu_demo_shading_steps_code_.kt" "lines" 63 "characters" 2150 "sha256" "b5f0f535cbf9350bc53dad391fc11b601fa59fd3aecba48c316743590f933291"}]}
```

```glsl [field-property box="gpu_demo_shading_steps" name="vertex" path="gpu_demo_shading_steps_vertex_.glsl"]
#version 450
layout(location = 0) in vec3 pos;
layout(location = 1) in vec3 nor;
layout(location = 2) in vec2 uv;
layout(location = 3) in float which; // which step this torus shows, 1..6

layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye; // the camera's position, xyz
    float step; // 0 all six side by side; 1..6 just that one, in the middle
    float bumps; // bump height for steps 5 and 6
} pc;

layout(location = 0) out vec3 fpos;
layout(location = 1) out vec3 fnor;
layout(location = 2) out vec2 fuv;
layout(location = 3) out vec3 gouraud; // step 3's lighting, worked out here, once per vertex
layout(location = 4) flat out float fwhich;

vec3 light = normalize(vec3(-0.5, 0.7, 0.6));

void main() {
    if (pc.step > 0.5 && abs(which - pc.step) > 0.1) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    // Side by side: three across and two down. One at a time: in the middle, twice the size.
    float k = which - 1.0;
    vec3 offset = pc.step > 0.5 ? vec3(0.0) : vec3((mod(k, 3.0) - 1.0) * 2.3, (k < 3.0 ? 1.0 : -1.0) * 1.25, 0.0);
    vec3 p = pc.step > 0.5 ? pos * 2.0 : pos + offset;
    fpos = p;
    fnor = nor;
    fuv = uv;
    fwhich = which;
    vec3 v = normalize(pc.eye.xyz - p);
    vec3 h = normalize(light + v);
    gouraud = vec3(0.45, 0.16, 0.04) * (0.1 + max(dot(nor, light), 0.0)) + vec3(pow(max(dot(nor, h), 0.0), 40.0));
    gl_Position = pc.p * pc.m * vec4(p, 1.0);
}
```

```glsl [field-property box="gpu_demo_shading_steps" name="fragment" path="gpu_demo_shading_steps_fragment_.glsl"]
#version 450
layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye;
    float step;
    float bumps;
} pc;

layout(location = 0) in vec3 fpos;
layout(location = 1) in vec3 fnor;
layout(location = 2) in vec2 fuv;
layout(location = 3) in vec3 gouraud;
layout(location = 4) flat in float fwhich;
layout(location = 0) out vec4 outColor;

const float PI = 3.14159265;
vec3 light = normalize(vec3(-0.5, 0.7, 0.6));
vec3 albedo = vec3(0.45, 0.16, 0.04);

// A procedural relief, raised rings around the tube, and its slope in u and v.
vec2 bumpSlope(vec2 uv) {
    float a = uv.x * 2.0 * PI * 24.0;
    float b = uv.y * 2.0 * PI * 8.0;
    return vec2(cos(a) * sin(b) * 24.0, sin(a) * cos(b) * 8.0) * pc.bumps;
}

// What the mirror of step 6 sees: a sky over a dark floor, with one bright window.
vec3 environment(vec3 r) {
    vec3 sky = mix(vec3(0.03, 0.02, 0.02), vec3(0.45, 0.6, 0.8), smoothstep(-0.3, 0.5, r.y));
    return sky + vec3(3.0) * smoothstep(0.93, 0.97, dot(r, normalize(vec3(-0.6, 0.6, 0.5))));
}

void main() {
    float which = fwhich;
    vec3 v = normalize(pc.eye.xyz - fpos);
    vec3 n = normalize(fnor);

    // 1. Points: only the vertices, as dots.
    if (which < 1.5) {
        vec2 g = fuv * vec2(32.0, 16.0);
        if (length((fract(g + 0.5) - 0.5) / fwidth(g)) > 2.5) discard;
        outColor = vec4(albedo, 1.0);
        return;
    }
    // 2. Flat: one normal per triangle, from the triangle's own slope on screen.
    if (which < 2.5) {
        vec3 flatN = normalize(cross(dFdx(fpos), dFdy(fpos)));
        if (dot(flatN, v) < 0.0) flatN = -flatN;
        outColor = vec4(albedo * (0.1 + max(dot(flatN, light), 0.0)), 1.0);
        return;
    }
    // 3. Gouraud: lighting worked out at the vertices and blended across each triangle, so the
    // highlight is smeared and the facets still show in it.
    if (which < 3.5) {
        outColor = vec4(gouraud, 1.0);
        return;
    }
    // 5 and 6 tilt the normal by the relief, along the torus's own u and v directions.
    if (which > 4.5) {
        float u = fuv.x * 2.0 * PI;
        float w = fuv.y * 2.0 * PI;
        vec3 tu = vec3(-sin(u), 0.0, cos(u));
        vec3 tv = vec3(-sin(w) * cos(u), cos(w), -sin(w) * sin(u));
        vec2 s = bumpSlope(fuv) * 0.01;
        n = normalize(n - s.x * tu - s.y * tv);
    }
    // 4. Phong: the same lighting worked out per pixel, so the highlight is round and tight.
    vec3 h = normalize(light + v);
    vec3 colour = albedo * (0.1 + max(dot(n, light), 0.0)) + vec3(pow(max(dot(n, h), 0.0), 60.0));
    // 6. Reflection: a mirror term, strongest at grazing angles (Fresnel).
    if (which > 5.5) {
        float fresnel = 0.08 + 0.92 * pow(1.0 - max(dot(n, v), 0.0), 5.0);
        colour = mix(colour, environment(reflect(-v, n)), fresnel + 0.25);
    }
    outColor = vec4(colour, 1.0);
}
```

```kotlin [field-property box="gpu_demo_shading_steps" name="code" path="gpu_demo_shading_steps_code_.kt"]
// The controls; each push constant reads its variable every frame.
var step = 0.0
var bumps = 1.0

slider("step: all, or 1 to 6", min = 0.0, max = 6.0, step = 1.0, initialValue = step) { step = it }
slider("bump height", min = 0.0, max = 3.0, step = 0.05, initialValue = bumps) { bumps = it }

var module = moduleHere()
var m = Mesh()
module += "tori" to m
renderer += "shading steps" to module

val camera = Camera()
camera.at = vec(0.0, 0.0, 4.0)
camera.target = vec(0.0, 0.0, 0.0)
m.p = camera.p
m.m = camera.m
m.eye = { Vec4(camera.at.x.f, camera.at.y.f, camera.at.z.f, 1f) }
m.step = { step.toFloat() }
m.bumps = { bumps.toFloat() }

// Six coarse tori, coarse so that steps 2 and 3 show their triangles, each tipped towards the
// camera. Copy `k` is step `k`; the vertex shader places it.
val nu = 32
val nv = 16
val ring = 0.75
val tube = 0.32
val tip = 1.0
val perTorus = (nu + 1) * (nv + 1)
m.set(perTorus * 6, nu * nv * 2 * 6) {
    for (k in 1..6) {
        for (i in 0..nu) {
            for (j in 0..nv) {
                val u = 2 * PI * i / nu
                val v = 2 * PI * j / nv
                val nx = cos(v) * cos(u)
                val ny = sin(v)
                val nz = cos(v) * sin(u)
                val x = ring * cos(u) + tube * nx
                val y = tube * ny
                val z = ring * sin(u) + tube * nz
                // Tip the ring about x, so it is seen from above at an angle.
                pos.add(x, y * cos(tip) - z * sin(tip), y * sin(tip) + z * cos(tip))
                nor.add(nx, ny * cos(tip) - nz * sin(tip), ny * sin(tip) + nz * cos(tip))
                uv.add(i / nu.toDouble(), j / nv.toDouble())
                which.add(k.toDouble())
            }
        }
    }
    for (k in 0 until 6) {
        for (i in 0 until nu) {
            for (j in 0 until nv) {
                val a = k * perTorus + i * (nv + 1) + j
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

