# Field Document: holder_dither_gpu

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 1 "persistentProperties" ["contents" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Hölder dither (GPU)

<!-- field-box id="holder_dither_gpu" index="0" -->

### Narrative

From `code`

The photograph the fragment shader dithers, bound by the shader's name for it.

```edn [field-box id="holder_dither_gpu" role="properties"]
{"id" "holder_dither_gpu" "index" 0 "name" "Hölder dither (GPU)" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Hölder dither (GPU)" "_tombstone" false "frame" #afield/rect [320.0 80.0 320.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "holder_dither_gpu_vertex_.glsl" "lines" 9 "characters" 229 "sha256" "5c5054c337094e5e9a3e42b79d1bfa7e5dc96837feef8e7cc2c7bd4638e80c4f"} {"name" "fragment" "language" "glsl" "path" "holder_dither_gpu_fragment_.glsl" "lines" 85 "characters" 3302 "sha256" "bcf65e0c7a822e8f8d665a7caca274a09a944b59eb7935ebbe459817c6ea5209"} {"name" "code" "language" "kotlin" "path" "holder_dither_gpu_code_.kt" "lines" 36 "characters" 1344 "sha256" "9bac49df539f1a81d6f8229cd412ec1c4941e97087e40160966933bbf9b12e1d"}]}
```

```glsl [field-property box="holder_dither_gpu" name="vertex" path="holder_dither_gpu_vertex_.glsl"]
#version 450
layout(location = 0) in vec3 pos;
layout(location = 0) out vec2 uv;

void main() {
    // uv runs 0..1 across the window, uv.y = 0 at the bottom edge.
    uv = pos.xy * 0.5 + 0.5;
    gl_Position = vec4(pos, 1.0);
}
```

```glsl [field-property box="holder_dither_gpu" name="fragment" path="holder_dither_gpu_fragment_.glsl"]
#version 450
// Hölder dither, after Ergun Akleman, arXiv:2611.39169 (CC-BY-4.0).
layout(set = 0, binding = 0) uniform sampler2D photo;

layout(push_constant) uniform Push {
    float power; // Hölder exponent p: high draws crossing lines, low leaves dots
    float pencils; // number of pencils, 1..4
    float angle; // the first pencil's line direction, radians
    float spacing; // distance between lines, window pixels
    float follow; // 1: pencils turn to follow the picture's edges (paper Sec. 4.1)
    float colour; // 1: dither red, green and blue separately; 0: grey
} pc;

layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 outColor;

const float PI = 3.14159265;

// M(t): 0 on a line, 1 halfway between two (Eq. 3).
float triangleWave(float t) {
    return 2.0 * abs(t - floor(t + 0.5));
}

// The photograph at a window position, the image's top row at the top of the window. The texture
// reads back linear; ^(1/2.2) returns it to the file's tones and ^0.6 lifts this dark render, as the
// CPU examples do.
vec3 photoAt(vec2 at) {
    return pow(texture(photo, vec2(at.x, 1.0 - at.y)).rgb, vec3(0.6 / 2.2));
}

// g(x) = H_p(g_0 .. g_n-1) for n pencils whose first normal points along `normal` (Eq. 2).
float dither(vec2 x, float normal, int n, float p) {
    float sum = 0.0;
    float logSum = 0.0;
    for (int i = 0; i < n; i++) {
        float a = normal + float(i) * PI / float(n);
        float g = triangleWave(dot(vec2(cos(a), sin(a)), x) / pc.spacing);
        // For p <= 0 a pencil's line forces the mean to 0: its lines stay white.
        if (p <= 0.0 && g <= 1e-4) return 0.0;
        sum += pow(g, p);
        logSum += log(max(g, 1e-6));
    }
    if (abs(p) < 1e-3) return exp(logSum / float(n));
    return pow(sum / float(n), 1.0 / p);
}

void main() {
    int n = clamp(int(pc.pencils + 0.5), 1, 4);
    vec3 c = photoAt(uv);

    // Pencils turned to the strongest edge: of 8 directions over 0..π, the one whose contrast
    // s(x - 0.1 R v) - s(x + R v) is largest, R = 6 window pixels.
    float normal = pc.angle + PI / 2.0;
    if (pc.follow > 0.5) {
        vec2 pixel = vec2(dFdx(uv.x), dFdy(uv.y));
        float best = -1.0;
        for (int k = 0; k < 8; k++) {
            float a = float(k) * PI / 8.0;
            vec2 v = vec2(cos(a), -sin(a)) * pixel * 6.0;
            vec3 near = photoAt(uv - 0.1 * v);
            vec3 far = photoAt(uv + v);
            float contrast = abs(dot(near - far, vec3(1.0 / 3.0)));
            if (contrast > best) {
                best = contrast;
                normal = a;
            }
        }
    }

    // White where the image is brighter than g (Eq. 1). Colour samples g a third of a spacing
    // further on for green and two thirds for blue, so the channels' lines interleave.
    vec2 x = gl_FragCoord.xy;
    if (pc.colour > 0.5) {
        vec3 o = vec3(0.0, 1.0, 2.0) * pc.spacing / 3.0;
        outColor = vec4(
        step(dither(x + o.r, normal, n, pc.power), c.r - 1e-4),
        step(dither(x + o.g, normal, n, pc.power), c.g - 1e-4),
        step(dither(x + o.b, normal, n, pc.power), c.b - 1e-4),
        1.0);
    }
    else {
        float grey = dot(c, vec3(0.33, 0.33, 0.34));
        outColor = vec4(vec3(step(dither(x, normal, n, pc.power), grey - 1e-4)), 1.0);
    }
}
```

```kotlin [field-property box="holder_dither_gpu" name="code" path="holder_dither_gpu_code_.kt"]
// The photograph the fragment shader dithers, bound by the shader's name for it.
prop<LoadedTexture>(photo) = LoadedTexture("public/docs/assets/holder_dither/spheres.jpg")
photo.transferNow()

// The shader's controls; each push constant reads its variable every frame.
var power = 4.0
var pencils = 2.0
var angle = 0.6
var spacing = 14.0
var follow = 0.0
var colour = 0.0

slider("p", min = -8.0, max = 8.0, step = 0.1, initialValue = power) { power = it }
slider("pencils", min = 1.0, max = 4.0, step = 1.0, initialValue = pencils) { pencils = it }
slider("angle", min = 0.0, max = PI, step = 0.01, initialValue = angle) { angle = it }
slider("spacing (px)", min = 3.0, max = 24.0, step = 0.5, initialValue = spacing) { spacing = it }
checkbox("follow edges", follow > 0.5) { follow = if (it) 1.0 else 0.0 }
checkbox("colour", colour > 0.5) { colour = if (it) 1.0 else 0.0 }

var module = moduleHere()
var m = Mesh()
module += "dither" to m
renderer += "holder dither" to module

m.power = { power.toFloat() }
m.pencils = { pencils.toFloat() }
m.angle = { angle.toFloat() }
m.spacing = { spacing.toFloat() }
m.follow = { follow.toFloat() }
m.colour = { colour.toFloat() }

// One triangle covering the window, so the fragment shader runs once per window pixel.
m.set(3, 1) {
    pos.add(-1, -1, 0, 3, -1, 0, -1, 3, 0)
    tri.add(0, 1, 2)
}
```

