# Field Document: stacksl_population_particles

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="population_renderer" index="0" -->

```edn [field-box id="population_renderer" role="properties"]
{"id" "population_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["population_particles"] "properties" {"children" #{#afield/box "population_particles"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "population_renderer_code_.kt" "lines" 16 "characters" 594 "sha256" "11d48b732f52d4e5c652e5957a876223ccf38b6d9fbaf9f9d987e882e9e17832"}]}
```

```kotlin [field-property box="population_renderer" name="code" path="population_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
Options.profiling = false
// The particles move a 60th of a second each frame, so hold the loop to 60 frames a second.
Options.maxFrameRate = 60.0
// once: re-running this box keeps the existing window and renderer
once.renderer {
    window = Window("Population particles", initialDimensions = Rect(80.0, 80.0, 640.0, 320.0))
    Renderer(window)
}
println("renderer ready")
// the frame loop runs as this box's coroutine; stopping the box stops rendering
start(renderer::run)
```

## 2. population particles

<!-- field-box id="population_particles" index="1" -->

```edn [field-box id="population_particles" role="properties"]
{"id" "population_particles" "index" 1 "name" "population particles" "parents" ["root" "population_renderer"] "children" ["population_particles_draw"] "properties" {"children" #{#afield/box "population_particles_draw"} "parents" #{#afield/box "root" #afield/box "population_renderer"} "name" "population particles" "_tombstone" false "frame" #afield/rect [380.0 40.0 320.0 100.0]} "blockProperties" [{"name" "compute" "language" "glsl" "path" "population_particles_compute_.glsl" "lines" 58 "characters" 1957 "sha256" "3c57583261217620db6ce1ceec84ab2a6f8d207ff32ac87547e7545916bca5c5"} {"name" "code" "language" "kotlin" "path" "population_particles_code_.kt" "lines" 44 "characters" 1822 "sha256" "c6a2c2ab7298fc523c4d6c4f309c2bf0e6287e4b504bac385cc47da1befc84a6"}]}
```

```glsl [field-property box="population_particles" name="compute" path="population_particles_compute_.glsl"]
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
{{ stack.auto.speed }}
{{ stack.auto.color }}

// PCG: chained, so successive draws are independent of each other.
uint pcg(uint v) {
    uint state = v * 747796405u + 2891336453u;
    uint word = ((state >> ((state >> 28u) + 4u)) ^ state) * 277803737u;
    return (word >> 22u) ^ word;
}

float unit(uint h) {
    return float(h) / 4294967295.0;
}

// Six vortices drifting on slow loops, alternating in direction. Each is divergence-free, so the
// particles stay spread out instead of collecting on a few streamlines.
vec2 flow(vec2 p, float t) {
    vec2 v = vec2(0.0);
    for (int k = 0; k < 6; k++) {
        float a = t * (0.07 + 0.03 * float(k)) + 1.1 * float(k);
        vec2 d = p - 0.6 * vec2(cos(a), sin(1.3 * a + float(k)));
        v += (k % 2 == 0 ? 0.02 : -0.02) * vec2(-d.y, d.x) / (dot(d, d) + 0.004);
    }
    return v;
}

void main() {
    uint i = gl_GlobalInvocationID.x;
    if (i >= pc.count) return;
    vec2 x = pc.particles.a[i].xy;
    uint h1 = pcg(i ^ pcg(pc.frame));
    uint h2 = pcg(h1);
    uint h3 = pcg(h2);
    // A few particles a frame, and any that leave, start again somewhere at random, which keeps
    // the field evenly filled.
    if (unit(h1) < 0.002 || abs(x.x) > 1.0 || abs(x.y) > 1.0) x = vec2(unit(h2), unit(h3)) * 2.0 - 1.0;
    // A frame is a 60th of a second.
    vec2 v = flow(x, float(pc.frame) / 60.0);
    x += v / 60.0;
    pc.particles.a[i] = vec4(x, v);
    // Both slots see position in xy and speed in z.
    vec4 seen = vec4(x, length(v), unit(pcg(i)));
    pc.speeds.a[i] = speed(seen);
    pc.colors.a[i] = color(seen);
}
```

```kotlin [field-property box="population_particles" name="code" path="population_particles_code_.kt"]
val N = 1_000_000

// Before computeModuleHere, so the module records into this block.
val stats = fieldStatsHere(channels = 8)
// Blend each frame's percentiles into the earlier ones with a half-life of 20 seconds (1200
// frames at 60 a second), so the cutoff holds still while the vortices drift.
stats.sketchHalfLife = 20.0 * 60

// Memory each particle keeps from frame to frame, for the slots' latch, follow, age and rising:
// two registers a particle, 80 MiB.
stateHere(capacity = 1_000_000, registers = 2)

val particles = defaultBuffer { size = N.vec4s }.buffer
val speeds = defaultBuffer { size = N.vec4s }.buffer
val colors = defaultBuffer { size = N.vec4s }.buffer
particles.write {
    for (i in 0 until N) put(vec(Math.random() * 2 - 1, Math.random() * 2 - 1, 0.0, 0.0))
}

val module = computeModuleHere {}
val step = ComputeMesh()
module += "step" to step
renderer += "population particles" to module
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

// Left: speed, spread evenly over the palette by its rank among all the speeds.
module.speed = "input z rank palette saturate"
// Right: the fastest tenth white, the rest dim. Try ".z>p50" or "input z zscore 0.3 * 0.5 + saturate",
// or, with the memory above, "0.08 white input z rank 0.9 0.8 latch select" (white from the 90th
// percentile until below the 80th) or "input .z>p90 1 0.05 follow" (lit when fast, fading as it slows).
module.color = "0.08 white input .z>p90 select"
```

## 3. draw particles

<!-- field-box id="population_particles_draw" index="2" -->

```edn [field-box id="population_particles_draw" role="properties"]
{"id" "population_particles_draw" "index" 2 "name" "draw particles" "parents" ["root" "population_particles"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "population_particles"} "name" "draw particles" "_tombstone" false "frame" #afield/rect [380.0 200.0 320.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "population_particles_draw_vertex_.glsl" "lines" 23 "characters" 753 "sha256" "2f715a09f0fdb957ba0e95931f34fe7c1d345a93bab14e584392c7525568cf26"} {"name" "fragment" "language" "glsl" "path" "population_particles_draw_fragment_.glsl" "lines" 6 "characters" 127 "sha256" "2fef86e625be179ae0e225405efc92e191b9354c6560336d4d790736f112c525"} {"name" "code" "language" "kotlin" "path" "population_particles_draw_code_.kt" "lines" 21 "characters" 715 "sha256" "33d2993f4c0c3fcd5f61b94d28c268f115c817f9dd2289357a3a0bb3864a5272"}]}
```

```glsl [field-property box="population_particles_draw" name="vertex" path="population_particles_draw_vertex_.glsl"]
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

```glsl [field-property box="population_particles_draw" name="fragment" path="population_particles_draw_fragment_.glsl"]
#version 450
layout(location = 0) in vec4 color;
layout(location = 0) out vec4 outColor;
void main() {
    outColor = color;
}
```

```kotlin [field-property box="population_particles_draw" name="code" path="population_particles_draw_code_.kt"]
val module = moduleHere {
    primitiveType = points
}
renderer += "population particles draw" to module

// The same particles twice, coloured by the two slots; the buffers come from the compute box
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
copy("top tenth", { colorBuffer }, 0.5f)
```

