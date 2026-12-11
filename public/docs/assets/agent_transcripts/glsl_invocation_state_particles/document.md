# Field Document: glsl_invocation_state_particles

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="glsl_state_renderer" index="0" -->

```edn [field-box id="glsl_state_renderer" role="properties"]
{"id" "glsl_state_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["glsl_state_particles"] "properties" {"children" #{#afield/box "glsl_state_particles"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "glsl_state_renderer_code_.kt" "lines" 16 "characters" 594 "sha256" "68f83df4e6208843c44c956aab6ee2c0be3127e12093e5545323b397bac14f37"}]}
```

```kotlin [field-property box="glsl_state_renderer" name="code" path="glsl_state_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
Options.profiling = false
// The particles move a 60th of a second each frame, so hold the loop to 60 frames a second.
Options.maxFrameRate = 60.0
// once: re-running this box keeps the existing window and renderer
once.renderer {
    window = Window("GLSL state particles", initialDimensions = Rect(80.0, 80.0, 640.0, 320.0))
    Renderer(window)
}
println("renderer ready")
// the frame loop runs as this box's coroutine; stopping the box stops rendering
start(renderer::run)
```

## 2. glsl state particles

<!-- field-box id="glsl_state_particles" index="1" -->

```edn [field-box id="glsl_state_particles" role="properties"]
{"id" "glsl_state_particles" "index" 1 "name" "glsl state particles" "parents" ["root" "glsl_state_renderer"] "children" ["glsl_state_particles_draw"] "properties" {"children" #{#afield/box "glsl_state_particles_draw"} "parents" #{#afield/box "root" #afield/box "glsl_state_renderer"} "name" "glsl state particles" "_tombstone" false "frame" #afield/rect [380.0 40.0 320.0 100.0]} "blockProperties" [{"name" "compute" "language" "glsl" "path" "glsl_state_particles_compute_.glsl" "lines" 63 "characters" 2133 "sha256" "0a01b06a529a883e2a773eb2bbbce36ed50b06f46a38a5174b8e08781f2ddab1"} {"name" "code" "language" "kotlin" "path" "glsl_state_particles_code_.kt" "lines" 31 "characters" 1032 "sha256" "338f641db3c97295e4e5425c0f00c272455ab134181dc8a6a0f3136b2891a204"}]}
```

```glsl [field-property box="glsl_state_particles" name="compute" path="glsl_state_particles_compute_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 64) in;
layout(std430, buffer_reference) buffer Vec4s {
    vec4 a[];
};
layout(push_constant) uniform Step {
    Vec4s particles; // xy position, zw velocity
    Vec4s speeds; // the left picture's colours
    Vec4s colors; // the right picture's
    uint frame;
    uint count;
} pc;
// The box's stateHere block: fieldStateGet(name) is what this particle set last frame.
#include "fieldState"

uint pcg(uint v) {
    uint state = v * 747796405u + 2891336453u;
    uint word = ((state >> ((state >> 28u) + 4u)) ^ state) * 277803737u;
    return (word >> 22u) ^ word;
}

float unit(uint h) {
    return float(h) / 4294967295.0;
}

vec2 flow(vec2 p, float t) {
    vec2 v = vec2(0.0);
    for (int k = 0; k < 6; k++) {
        float a = t * (0.07 + 0.03 * float(k)) + 1.1 * float(k);
        vec2 d = p - 0.6 * vec2(cos(a), sin(1.3 * a + float(k)));
        v += (k % 2 == 0 ? 0.02 : -0.02) * vec2(-d.y, d.x) / (dot(d, d) + 0.004);
    }
    return v;
}

vec3 palette(float t) {
    return clamp(vec3(1.5 * t, 1.5 * t - 0.4, 0.3 + 2.0 * t - 1.5 * t * t), 0.0, 1.0);
}

void main() {
    uint i = gl_GlobalInvocationID.x;
    if (i >= pc.count) return;
    vec2 x = pc.particles.a[i].xy;
    uint h1 = pcg(i ^ pcg(pc.frame));
    uint h2 = pcg(h1);
    uint h3 = pcg(h2);
    if (unit(h1) < 0.002 || abs(x.x) > 1.0 || abs(x.y) > 1.0) x = vec2(unit(h2), unit(h3)) * 2.0 - 1.0;
    vec2 v = flow(x, float(pc.frame) / 60.0);
    x += v / 60.0;
    pc.particles.a[i] = vec4(x, v);
    float speed = clamp(length(v) * 1.5, 0.0, 1.0);

    // Speed smoothed over about a second: last frame's value moved a 60th of the way.
    float smoothed = mix(fieldStateGet(smoothed).x, speed, 1.0 / 60.0);
    fieldStateSet(smoothed, vec4(smoothed));
    // A glow that is full while the particle is fast and fades over half a second after.
    float glow = speed > 0.45 ? 1.0 : fieldStateGet(glow).x * 0.97;
    fieldStateSet(glow, vec4(glow));

    pc.speeds.a[i] = vec4(palette(speed), 1.0);
    pc.colors.a[i] = vec4(max(palette(smoothed) * 0.6, vec3(glow)), 1.0);
}
```

```kotlin [field-property box="glsl_state_particles" name="code" path="glsl_state_particles_code_.kt"]
val N = 500_000

// Before computeModuleHere: the two names the shader keeps, smoothed and glow, take one
// register each, 40 bytes a particle a register, 38 MiB.
stateHere(capacity = 500_000, registers = 2)

val particles = defaultBuffer { size = N.vec4s }.buffer
val speeds = defaultBuffer { size = N.vec4s }.buffer
val colors = defaultBuffer { size = N.vec4s }.buffer
particles.write {
    for (i in 0 until N) put(vec(Math.random() * 2 - 1, Math.random() * 2 - 1, 0.0, 0.0))
}

val module = computeModuleHere {}
val step = ComputeMesh()
module += "step" to step
renderer += "glsl state particles" to module
step.particles = { particles }
step.speeds = { speeds }
step.colors = { colors }
step.frame = { renderer.frameCounter.toInt() }
step.count = { N }
step.x = (N + 63) / 64
step.y = 1
step.z = 1

// Publish the buffers to the draw box beneath this one.
prop<FrameBufferGroup>(particleBuffer) = particles
prop<FrameBufferGroup>(speedBuffer) = speeds
prop<FrameBufferGroup>(colorBuffer) = colors
prop<Int>(particleCount) = N
```

## 3. draw particles

<!-- field-box id="glsl_state_particles_draw" index="2" -->

```edn [field-box id="glsl_state_particles_draw" role="properties"]
{"id" "glsl_state_particles_draw" "index" 2 "name" "draw particles" "parents" ["root" "glsl_state_particles"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "glsl_state_particles"} "name" "draw particles" "_tombstone" false "frame" #afield/rect [380.0 200.0 320.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "glsl_state_particles_draw_vertex_.glsl" "lines" 23 "characters" 753 "sha256" "2f715a09f0fdb957ba0e95931f34fe7c1d345a93bab14e584392c7525568cf26"} {"name" "fragment" "language" "glsl" "path" "glsl_state_particles_draw_fragment_.glsl" "lines" 6 "characters" 127 "sha256" "2fef86e625be179ae0e225405efc92e191b9354c6560336d4d790736f112c525"} {"name" "code" "language" "kotlin" "path" "glsl_state_particles_draw_code_.kt" "lines" 21 "characters" 716 "sha256" "859e1155e05202903a693697688a6bd73831cc9ee486391ca82ab3d8e1b70a81"}]}
```

```glsl [field-property box="glsl_state_particles_draw" name="vertex" path="glsl_state_particles_draw_vertex_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require
layout(std430, buffer_reference) buffer Vec4s {
    vec4 a[];
};
layout(push_constant) uniform Draw {
    Vec4s particles;
    Vec4s colors;
    float aspectRatio;
    float pointSize;
    float offset; // where this copy sits, left or right
} pc;
layout(location = 0) out vec4 color;

// One point per particle: a single vertex reads its position once, so a particle that wraps
// round the edge while the compute pass runs cannot stretch across the window.
void main() {
    uint i = gl_VertexIndex;
    vec2 p = pc.particles.a[i].xy * 0.92;
    gl_Position = vec4(p.x / pc.aspectRatio + pc.offset, p.y, 0.0, 1.0);
    gl_PointSize = pc.pointSize;
    color = vec4(pc.colors.a[i].rgb, 0.5);
}
```

```glsl [field-property box="glsl_state_particles_draw" name="fragment" path="glsl_state_particles_draw_fragment_.glsl"]
#version 450
layout(location = 0) in vec4 color;
layout(location = 0) out vec4 outColor;
void main() {
    outColor = color;
}
```

```kotlin [field-property box="glsl_state_particles_draw" name="code" path="glsl_state_particles_draw_code_.kt"]
val module = moduleHere {
    primitiveType = points
}
renderer += "glsl state particles draw" to module

// The same particles twice, coloured this frame and as kept; the buffers come from the compute box
// above, which published them with `prop`.
fun copy(name: String, colors: () -> FrameBufferGroup, offset: Float): Mesh {
    val m = Mesh()
    module += name to m
    m.particles = { particleBuffer }
    m.colors = colors
    m.aspectRatio = { window.width / window.height.toFloat() }
    m.pointSize = { 2f }
    m.offset = { offset }
    // One vertex per particle and no index buffer.
    m.set(particleCount, 0) {}
    return m
}
copy("speed", { speedBuffer }, -0.5f)
copy("kept", { colorBuffer }, 0.5f)
```

