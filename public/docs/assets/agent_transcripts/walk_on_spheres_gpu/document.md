# Field Document: walk_on_spheres_gpu

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="agent_graphics_context" index="0" -->

```edn [field-box id="agent_graphics_context" role="properties"]
{"id" "agent_graphics_context" "index" 0 "name" "renderer" "parents" ["root"] "children" ["wos_solve"] "properties" {"children" #{#afield/box "wos_solve"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "agent_graphics_context_code_.kt" "lines" 15 "characters" 327 "sha256" "6931b940ce3fb408d362e92eb212aa4f5cc538d35a36b1fa9121868a39260ee1"}]}
```

```kotlin [field-property box="agent_graphics_context" name="code" path="agent_graphics_context_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
Options.profiling = false

once.renderer {
    window = Window("Field", initialDimensions = Rect(80.0, 80.0, 720.0, 720.0))
    Renderer(window)
}

println("agent graphics renderer ready")
start(renderer::run)
```

## 2. wos solve

<!-- field-box id="wos_solve" index="1" -->

### Narrative

From `code`

Walk on Spheres on the GPU: every pixel of a 768 x 768 float target runs a few random walks a
frame and adds them to what the previous frames found, so the Laplace solution sharpens while
you watch. Red channel holds the running sum, alpha the walk count; `wos_view` divides them.
Run this beneath the renderer box.

```edn [field-box id="wos_solve" role="properties"]
{"id" "wos_solve" "index" 1 "name" "wos solve" "parents" ["root" "agent_graphics_context"] "children" ["wos_view"] "properties" {"children" #{#afield/box "wos_view"} "parents" #{#afield/box "root" #afield/box "agent_graphics_context"} "name" "wos solve" "_tombstone" false "frame" #afield/rect [40.0 200.0 300.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "wos_solve_vertex_.glsl" "lines" 15 "characters" 312 "sha256" "98e447033af0dbe96886bc70a8fafe13e8d114d615a8327147353c9d72219132"} {"name" "fragment" "language" "glsl" "path" "wos_solve_fragment_.glsl" "lines" 75 "characters" 2497 "sha256" "a1ffaf30995cdd67ce37c05397ac95796d8b11e8ea6d69bb53c646b8cc3ba91c"} {"name" "code" "language" "kotlin" "path" "wos_solve_code_.kt" "lines" 52 "characters" 1643 "sha256" "7ff88ccfbea0e3a04e86b4245638b3d24f1a2c7670d35c6a4ef99c3b48e6524a"}]}
```

```glsl [field-property box="wos_solve" name="vertex" path="wos_solve_vertex_.glsl"]
#version 450
layout (location = 0) in vec3 pos;
layout (location = 0) out vec2 domain;

layout(push_constant) uniform Push {
    vec4 state;
    vec4 disk;
} pc;

void main()
{
    // the target spans the square [-1, 1]^2 the boundary is described in
    domain = pos.xy;
    gl_Position = vec4(pos.xy, 0, 1);
}
```

```glsl [field-property box="wos_solve" name="fragment" path="wos_solve_fragment_.glsl"]
#version 450
layout(location = 0) in vec2 domain;
layout(location = 0) out vec4 outColor;

// state.x: frames since the boundary last changed, state.y: walks per pixel per frame
// disk: centre x, centre y, radius, boundary value
layout(push_constant) uniform Push {
    vec4 state;
    vec4 disk;
} pc;

layout(set = 0, binding = 0) uniform sampler2D wosPrevious;

uint hash(uint x) {
    x ^= x >> 16u;
    x *= 0x7feb352du;
    x ^= x >> 15u;
    x *= 0x846ca68bu;
    x ^= x >> 16u;
    return x;
}

float random01(inout uint s) {
    s = hash(s);
    return float(s) / 4294967295.0;
}

// Distance to the nearest boundary and the Dirichlet value there. The domain is the square
// [-1, 1]^2: top edge held at 1, bottom at -1, sides at 0, with a hot disk (pc.disk) and a cold
// disk cut out of it.
vec2 closest(vec2 p) {
    vec2 best = vec2(1.0 - p.y, 1.0);
    if (p.y + 1.0 < best.x) best = vec2(p.y + 1.0, -1.0);
    if (p.x + 1.0 < best.x) best = vec2(p.x + 1.0, 0.0);
    if (1.0 - p.x < best.x) best = vec2(1.0 - p.x, 0.0);
    float hot = length(p - pc.disk.xy) - pc.disk.z;
    if (hot < best.x) best = vec2(hot, pc.disk.w);
    float cold = length(p - vec2(-0.45, 0.4)) - 0.15;
    if (cold < best.x) best = vec2(cold, -1.0);
    return best;
}

// One walk on spheres: jump to a random point on the largest empty circle until within epsilon
// of the boundary, and return the boundary value found there.
float walk(vec2 x, inout uint seed) {
    for (int i = 0; i < 64; i++) {
        vec2 c = closest(x);
        if (c.x < 1e-3) return c.y;
        float a = 6.2831853 * random01(seed);
        x += c.x * vec2(cos(a), sin(a));
    }
    return closest(x).y;
}

void main() {
    ivec2 px = ivec2(gl_FragCoord.xy);
    vec2 p = domain;
    int frame = int(pc.state.x);
    int walks = int(pc.state.y);

    uint seed = hash(uint(px.x) + 4099u * uint(px.y)) ^ hash(uint(frame) * 747796405u + 1u);
    float sum = 0.0;
    float sumSq = 0.0;
    for (int w = 0; w < walks; w++) {
        float u = walk(p, seed);
        sum += u;
        sumSq += u * u;
    }

    // The first frames after a change write fresh sums, so both halves of the ping-pong start from
    // zero; later frames add to the previous image. A never-written image can hold NaNs: drop those.
    vec4 previous = frame <= 2 ? vec4(0.0) : texelFetch(wosPrevious, px, 0);
    if (any(isnan(previous)) || any(isinf(previous))) previous = vec4(0.0);
    outColor = previous + vec4(sum, sumSq, 0.0, float(walks));
}
```

```kotlin [field-property box="wos_solve" name="code" path="wos_solve_code_.kt"]
/*
Walk on Spheres on the GPU: every pixel of a 768 x 768 float target runs a few random walks a
frame and adds them to what the previous frames found, so the Laplace solution sharpens while
you watch. Red channel holds the running sum, alpha the walk count; `wos_view` divides them.
Run this beneath the renderer box.
*/
import org.lwjgl.vulkan.VK10.*

prop<PingPongRenderToTexture>(wosTarget) = PingPongRenderToTexture {
    width = 768
    height = 768
    format = VK_FORMAT_R32G32B32A32_SFLOAT
    clearFirst = false
    useDepth = false
}

// last frame's sums, read by this box's fragment shader as `sampler2D wosPrevious`
prop<HasImageView>(wosPrevious) = wosTarget.otherImageView
renderer.renderList += "wosTarget" to wosTarget

val module = moduleHere {
    +wosTarget
    // alpha holds the walk count, not coverage, so write it straight through
    blend = false
}
val mesh = Mesh()
module += "wosMesh" to mesh
wosTarget += "wos" to module

// The movable boundary: a hot disk at (x, y) with radius r. Change it and the sums restart.
var diskX = 0.35
var diskY = -0.2
val diskR = 0.28
val walksPerFrame = 4

// the frame the current sums began on, set by the first draw so that draw starts from zero
var startedAt = -1L
var seen = diskX to diskY
mesh.state = {
    if (startedAt < 0 || seen != diskX to diskY) {
        seen = diskX to diskY
        startedAt = renderer.frameCounter.toLong()
    }
    vec(renderer.frameCounter - startedAt, walksPerFrame, 0, 0)
}
mesh.disk = { vec(diskX, diskY, diskR, 1.0) }

// one triangle covering the target
mesh.set(3, 1) {
    pos.add(-1, -1, 0, 3, -1, 0, -1, 3, 0)
    tri.add(0, 1, 2)
}
```

## 3. wos view

<!-- field-box id="wos_view" index="2" -->

### Narrative

From `code`

Show the running Walk on Spheres estimate from the parent `wos_solve`: sum / count per pixel,
coloured blue (-1) through white to red (+1) with contour lines every 0.1.

```edn [field-box id="wos_view" role="properties"]
{"id" "wos_view" "index" 2 "name" "wos view" "parents" ["root" "wos_solve"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "wos_solve"} "name" "wos view" "_tombstone" false "frame" #afield/rect [40.0 360.0 300.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "wos_view_vertex_.glsl" "lines" 15 "characters" 417 "sha256" "f46a0b637551af2e1ad96b5f8d05ae2f12a38d0ebc03b354c2901af1eb273e3b"} {"name" "fragment" "language" "glsl" "path" "wos_view_fragment_.glsl" "lines" 28 "characters" 857 "sha256" "aeb38f512287bf72440919454da9a32267ee6dbeb927be4b18ba09dec34cba4b"} {"name" "code" "language" "kotlin" "path" "wos_view_code_.kt" "lines" 17 "characters" 607 "sha256" "03fbf81ee89d58eef2ae6c93b350b8d9bcebe203f88fa0d051ab973f55537d2f"}]}
```

```glsl [field-property box="wos_view" name="vertex" path="wos_view_vertex_.glsl"]
#version 450
layout (location = 0) in vec3 pos;
layout (location = 0) out vec2 tc;

layout(push_constant) uniform Push {
    vec4 shape;
} pc;

void main()
{
    // the target's +y is up; flip so its top edge is at the top of the window
    // and widen x by the window's aspect so the square domain stays square, centred
    tc = vec2(pos.x * pc.shape.x, -pos.y) * 0.5 + 0.5;
    gl_Position = vec4(pos.xy, 0, 1);
}
```

```glsl [field-property box="wos_view" name="fragment" path="wos_view_fragment_.glsl"]
#version 450
layout(location = 0) in vec2 tc;
layout(location = 0) out vec4 outColor;

layout(set = 0, binding = 0) uniform sampler2D wosResult;

vec3 diverging(float u) {
    vec3 cold = vec3(0.13, 0.35, 0.75);
    vec3 hot = vec3(0.80, 0.20, 0.15);
    return u < 0.0 ? mix(vec3(0.97), cold, -u) : mix(vec3(0.97), hot, u);
}

void main() {
    if (any(lessThan(tc, vec2(0.0))) || any(greaterThan(tc, vec2(1.0)))) {
        outColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec4 s = texture(wosResult, tc);
    if (s.a <= 0.0) {
        outColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    float u = s.a > 0.0 ? s.r / s.a : 0.0;
    vec3 c = diverging(clamp(u, -1.0, 1.0));
    float band = abs(fract(u * 10.0 + 0.5) - 0.5) / max(fwidth(u * 10.0), 1e-4);
    c *= mix(0.6, 1.0, clamp(band, 0.0, 1.0));
    outColor = vec4(c, 1.0);
}
```

```kotlin [field-property box="wos_view" name="code" path="wos_view_code_.kt"]
// Show the running Walk on Spheres estimate from the parent `wos_solve`: sum / count per pixel,
// coloured blue (-1) through white to red (+1) with contour lines every 0.1.
prop<HasImageView>(wosResult) = wosTarget.thisImageView

val module = moduleHere()
val mesh = Mesh()
module += "wosViewMesh" to mesh
renderer += "wosView" to module

// the window's width over its height, so the view keeps the domain square
mesh.shape = { vec(window.width.toDouble() / window.height, 0, 0, 0) }

// one triangle covering the window
mesh.set(3, 1) {
    pos.add(-1, -1, 0, 3, -1, 0, -1, 3, 0)
    tri.add(0, 1, 2)
}
```

