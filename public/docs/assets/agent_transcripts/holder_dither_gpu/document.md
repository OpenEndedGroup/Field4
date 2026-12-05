# Field Document: holder_dither_gpu

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 1 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Hölder dither (GPU)

<!-- field-box id="holder_dither_gpu" index="0" -->

### Narrative

From `code`

The photograph the fragment shader dithers, bound by the shader's name for it: Alexander Gardner's
1863 portrait of Lincoln, the paper's Fig. 18 subject. spheres.jpg is a colour one for CMYK.

```edn [field-box id="holder_dither_gpu" role="properties"]
{"id" "holder_dither_gpu" "index" 0 "name" "Hölder dither (GPU)" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Hölder dither (GPU)" "_tombstone" false "frame" #afield/rect [320.0 80.0 320.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "holder_dither_gpu_vertex_.glsl" "lines" 9 "characters" 229 "sha256" "5c5054c337094e5e9a3e42b79d1bfa7e5dc96837feef8e7cc2c7bd4638e80c4f"} {"name" "fragment" "language" "glsl" "path" "holder_dither_gpu_fragment_.glsl" "lines" 167 "characters" 8294 "sha256" "ce8dd108a794e9313697ebda288e631e7ccb8b1826512459743c9531f9b68e84"} {"name" "code" "language" "kotlin" "path" "holder_dither_gpu_code_.kt" "lines" 55 "characters" 2423 "sha256" "304af6ecec21a517c11d33ab8008ee754bcd1f65ee7f7a7e76886e3940ba79b8"}]}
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
    float pencils; // number of pencils, 1..4; 1 is single-pencil engraving
    float angle; // the first pencil's line direction when nothing follows the picture, radians
    float spacing; // distance between lines, window pixels
    float follow; // 0 fixed pencils; 1 lines along the tangent (paper Fig. 18a); 2 along the gradient (18b)
    float directions; // K, candidate directions for the k* rule over the full circle (paper: 30)
    float radius; // R, the contrast stencil's reach, window pixels
    float colour; // 0 grey; 1 RGB on one shared screen (paper Sec. 4.4); 2 CMYK, each ink at its own angle
    float layers; // L, multilevel threshold layers (paper Eq. 7); 1 is binary
    float noise; // rho, threshold noise amplitude (paper Sec. 4.3)
    float confidence; // below this k* contrast the smoothed direction takes over (not in the paper); 0 is the raw rule
} pc;

layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 outColor;

const float PI = 3.14159265;

// M(t): 0 on a line, 1 halfway between two (Eq. 3).
float triangleWave(float t) {
    return 2.0 * abs(t - floor(t + 0.5));
}

// The photograph at a window position, the image's top row at the top of the window. The texture
// reads back linear; ^(1/2.2) returns it to the file's tones and ^0.6 lifts a dark render, as the
// CPU examples do.
vec3 photoAt(vec2 at) {
    return pow(texture(photo, vec2(at.x, 1.0 - at.y)).rgb, vec3(0.6 / 2.2));
}

// The guide the k* rule reads: the photograph averaged over a 3 x 3 grid `blur` apart, standing in
// for the paper's mipmap smoothing so the photograph's grain does not choose the directions.
float guideAt(vec2 at, vec2 blur) {
    float sum = 0.0;
    for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) {
        sum += dot(photoAt(at + vec2(i, j) * blur), vec3(1.0 / 3.0));
    }
    return sum / 9.0;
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

// Pseudorandom u in [0, 1) from a window position and layer, the same from frame to frame.
float hash(vec2 x, float layer) {
    return fract(sin(dot(x + layer * 17.0, vec2(12.9898, 78.233))) * 43758.5453);
}

// Eq. 7: the mean over m = floor(L) layers of ceil(c - 2 w_j G/2 + eta), w_0 = 1, w_j = j/L, each
// layer clamped to 0..1. One layer without noise is the binary rule: white where c > G.
float shade(float c, float G, vec2 x, float channel) {
    int m = max(1, int(pc.layers));
    float total = 0.0;
    for (int j = 0; j < m; j++) {
        float w = j == 0 ? 1.0 : float(j) / pc.layers;
        float eta = pc.noise * (hash(x + (j == 0 ? 0.0 : channel * 17.0), float(j)) - 0.5);
        total += clamp(ceil(c - 1e-4 - w * G + eta), 0.0, 1.0);
    }
    return total / float(m);
}

void main() {
    int n = clamp(int(pc.pencils + 0.5), 1, 4);
    vec2 x = gl_FragCoord.xy;

    // Fit the photograph to the window's height, centred, keeping its aspect; paper outside it.
    vec2 pixel = vec2(dFdx(uv.x), dFdy(uv.y));
    vec2 tex = vec2(textureSize(photo, 0));
    float stretch = (pixel.y / pixel.x) / (tex.x / tex.y);
    vec2 at = vec2(0.5 + (uv.x - 0.5) * stretch, uv.y);
    if (at.x < 0.0 || at.x > 1.0) {
        outColor = vec4(1.0);
        return;
    }
    pixel.x *= stretch;
    vec3 c = photoAt(at);

    // The paper's k* rule (Eq. 5): of K directions 2 pi k / K, the one whose contrast
    // s(x - 0.1 R v) - s(x + R v) is largest in magnitude. It becomes the pencil's normal, so lines
    // run along the tangent; follow = 2 turns them a quarter turn to run along the gradient.
    float normal = pc.angle + PI / 2.0;
    bool following = pc.follow > 0.5;
    if (following) {
        vec2 blur = pixel * pc.radius * 0.5;
        int K = clamp(int(pc.directions + 0.5), 2, 64);
        float best = 0.0;
        float chosen = 0.0;
        for (int k = 0; k < K; k++) {
            float a = 2.0 * PI * float(k) / float(K);
            vec2 v = vec2(cos(a), -sin(a)) * pixel * pc.radius;
            float contrast = abs(guideAt(at - 0.1 * v, blur) - guideAt(at + v, blur));
            if (contrast > best) {
                best = contrast;
                chosen = a;
            }
        }
        normal = chosen;
        // Where every contrast is small the k* choice is near random (flat paper, a smooth cheek).
        // Fall back to a smoothed axis: the structure tensor of gradients on a wide 7 x 7 grid around
        // the pixel, plus a horizontal-line bias that flat areas settle into, blended in by the k* contrast and snapped
        // to the same K directions so each region stays a stationary pencil. Not in the paper.
        if (pc.confidence > 0.0) {
            vec3 tensor = vec3(0.0, 0.12, 0.0); // xx, yy, xy; the yy bias settles flat areas into horizontal lines
            for (int j = -3; j <= 3; j++) for (int i = -3; i <= 3; i++) {
                vec2 q = at + vec2(i, j) * pixel * pc.radius * 0.8;
                vec2 d = pixel * pc.radius * 0.5;
                float gx = dot(photoAt(q + vec2(d.x, 0.0)) - photoAt(q - vec2(d.x, 0.0)), vec3(1.0 / 3.0));
                float gy = dot(photoAt(q - vec2(0.0, d.y)) - photoAt(q + vec2(0.0, d.y)), vec3(1.0 / 3.0));
                tensor += vec3(gx * gx, gy * gy, gx * gy);
            }
            float smoothNormal = 0.5 * atan(2.0 * tensor.z, tensor.x - tensor.y);
            float w = smoothstep(pc.confidence, 2.5 * pc.confidence, best);
            vec2 doubled = w * vec2(cos(2.0 * chosen), sin(2.0 * chosen)) + (1.0 - w) * vec2(cos(2.0 * smoothNormal), sin(2.0 * smoothNormal));
            float dirStep = PI / float(K);
            normal = floor(0.5 * atan(doubled.y, doubled.x) / dirStep + 0.5) * dirStep;
        }
        if (pc.follow > 1.5) normal += PI / 2.0;
    }

    if (pc.colour > 1.5) {
        // CMYK (Field's extension): black only for the real shadows (the grey component above
        // 0.6) with under-colour removal, then each ink against its own pencils, turned by the
        // ink's screen angle (C 15, M 75, Y 0, K 45 degrees), and the inks multiplied on white.
        vec3 cmy = 1.0 - c;
        float k = clamp((min(cmy.r, min(cmy.g, cmy.b)) - 0.6) / 0.4, 0.0, 1.0);
        vec4 cover = vec4(k < 0.9999 ? (cmy - k) / (1.0 - k) : vec3(0.0), k);
        vec4 screen = vec4(15.0, 75.0, 0.0, 45.0) * PI / 180.0;
        vec3 inks[4] = vec3[4](vec3(0.0, 0.682, 0.937), vec3(0.925, 0.0, 0.549), vec3(1.0, 0.949, 0.0), vec3(0.137, 0.122, 0.125));
        vec3 paper = vec3(1.0);
        for (int i = 0; i < 4; i++) {
            float inkNormal = following ? normal + screen[i] : screen[i] + PI / 2.0;
            float white = shade(1.0 - cover[i], dither(x, inkNormal, n, pc.power), x, float(i));
            paper *= mix(inks[i], vec3(1.0), white);
        }
        outColor = vec4(paper, 1.0);
    }
    else if (pc.colour > 0.5) {
        // The paper's colour (Sec. 4.4): red, green and blue each compared with the one common
        // geometric function, so marks come out in the picture's own colours on white, like
        // coloured pencil. Layers and noise soften them; green and blue read later layers' noise
        // at offset coordinates.
        float G = dither(x, normal, n, pc.power);
        outColor = vec4(shade(c.r, G, x, 0.0), shade(c.g, G, x, 1.0), shade(c.b, G, x, 2.0), 1.0);
    }
    else {
        float grey = dot(c, vec3(0.33, 0.33, 0.34));
        outColor = vec4(vec3(shade(grey, dither(x, normal, n, pc.power), x, 0.0)), 1.0);
    }
}
```

```kotlin [field-property box="holder_dither_gpu" name="code" path="holder_dither_gpu_code_.kt"]
// The photograph the fragment shader dithers, bound by the shader's name for it: Alexander Gardner's
// 1863 portrait of Lincoln, the paper's Fig. 18 subject. spheres.jpg is a colour one for CMYK.
prop<LoadedTexture>(photo) = LoadedTexture("public/docs/assets/holder_dither/lincoln.jpg")
photo.transferNow()

// The shader's controls; each push constant reads its variable every frame. They start as
// single-pencil engraving with lines along the tangent, the paper's Fig. 18a.
var power = 1.0
var pencils = 1.0
var angle = 0.6
var spacing = 7.0
var follow = 1.0
var directions = 30.0
var radius = 16.0
var colour = 0.0
var layers = 1.0
var noise = 0.0
var confidence = 0.08

slider("p", min = -8.0, max = 8.0, step = 0.1, initialValue = power) { power = it }
slider("pencils", min = 1.0, max = 4.0, step = 1.0, initialValue = pencils) { pencils = it }
slider("angle", min = 0.0, max = PI, step = 0.01, initialValue = angle) { angle = it }
slider("spacing (px)", min = 3.0, max = 24.0, step = 0.5, initialValue = spacing) { spacing = it }
slider("follow: fixed, tangent, gradient", min = 0.0, max = 2.0, step = 1.0, initialValue = follow) { follow = it }
slider("directions K", min = 2.0, max = 64.0, step = 1.0, initialValue = directions) { directions = it }
slider("radius R (px)", min = 1.0, max = 24.0, step = 0.5, initialValue = radius) { radius = it }
slider("colour: grey, RGB, CMYK", min = 0.0, max = 2.0, step = 1.0, initialValue = colour) { colour = it }
slider("layers L", min = 1.0, max = 6.0, step = 0.1, initialValue = layers) { layers = it }
slider("noise", min = 0.0, max = 1.0, step = 0.01, initialValue = noise) { noise = it }
slider("flat-area fallback (0: raw paper rule)", min = 0.0, max = 0.2, step = 0.005, initialValue = confidence) {
    confidence = it
}

var module = moduleHere()
var m = Mesh()
module += "dither" to m
renderer += "holder dither" to module

m.power = { power.toFloat() }
m.pencils = { pencils.toFloat() }
m.angle = { angle.toFloat() }
m.spacing = { spacing.toFloat() }
m.follow = { follow.toFloat() }
m.directions = { directions.toFloat() }
m.radius = { radius.toFloat() }
m.colour = { colour.toFloat() }
m.layers = { layers.toFloat() }
m.noise = { noise.toFloat() }
m.confidence = { confidence.toFloat() }

// One triangle covering the window, so the fragment shader runs once per window pixel.
m.set(3, 1) {
    pos.add(-1, -1, 0, 3, -1, 0, -1, 3, 0)
    tri.add(0, 1, 2)
}
```

