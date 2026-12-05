# Field Document: nanite_cluster_lod_field

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="agent_graphics_context" index="0" -->

```edn [field-box id="agent_graphics_context" role="properties"]
{"id" "agent_graphics_context" "index" 0 "name" "renderer" "parents" ["root"] "children" ["lod_field"] "properties" {"children" #{#afield/box "lod_field"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "agent_graphics_context_code_.kt" "lines" 17 "characters" 430 "sha256" "03cd039b31be9b50d4ea8839bda93515e674056f8a3d42c259b366f34c67afde"}]}
```

```kotlin [field-property box="agent_graphics_context" name="code" path="agent_graphics_context_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
Options.profiling = false
// Present without waiting for vertical blank, so the frame rate shows what the GPU is doing.
Options.vsync = false

once.renderer {
    window = Window("Field", false, Rect(0.0, 0.0, 1920.0, 1080.0))
    Renderer(window)
}

println("agent graphics renderer ready")
start(renderer::run)
```

## 2. billion-triangle rock field

<!-- field-box id="lod_field" index="1" -->

### Narrative

From `code`

A field of 1,024 rocks, each a million triangles: a billion source triangles, drawn with the
cluster cut. One DAG, built once from one rock, is shared by every instance. The task shader runs
per instance and per 32 clusters: it drops instances whose bounding sphere is off screen, makes the
cut for the instance's distance, and frustum-tests each cluster it keeps. "Brute force" sets the
threshold to zero, which draws every visible instance at full detail. The box beneath this
one reads back what was drawn and prints it in the window.

```edn [field-box id="lod_field" role="properties"]
{"id" "lod_field" "index" 1 "name" "billion-triangle rock field" "parents" ["root" "agent_graphics_context"] "children" ["lod_counters"] "properties" {"children" #{#afield/box "lod_counters"} "parents" #{#afield/box "root" #afield/box "agent_graphics_context"} "name" "billion-triangle rock field" "_tombstone" false "frame" #afield/rect [400.0 40.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lod_field_code_.kt" "lines" 57 "characters" 2322 "sha256" "5e286ea7d6ef57515f2f6dafc6b5b885f86a79b193a9260b8b0128b14a8cdffa"} {"name" "task" "language" "glsl" "path" "lod_field_task_.glsl" "lines" 116 "characters" 4245 "sha256" "6dca4dccf3f802dc18258a14680323b8cf5bcee7dde589285ef49b6f90a63770"} {"name" "mesh" "language" "glsl" "path" "lod_field_mesh_.glsl" "lines" 102 "characters" 3754 "sha256" "4c967501b3e7aef69876e14489f77ed4294e0f55d93dac02ad5b6f15d4c5b161"} {"name" "fragment" "language" "glsl" "path" "lod_field_fragment_.glsl" "lines" 24 "characters" 1095 "sha256" "a3908d8cdbd9f46ca8dd51f77a0b849fd536b487d82c4256afd7150ae30b8a92"}]}
```

```kotlin [field-property box="lod_field" name="code" path="lod_field_code_.kt"]
/*
A field of 1,024 rocks, each a million triangles: a billion source triangles, drawn with the
cluster cut. One DAG, built once from one rock, is shared by every instance. The task shader runs
per instance and per 32 clusters: it drops instances whose bounding sphere is off screen, makes the
cut for the instance's distance, and frustum-tests each cluster it keeps. "Brute force" sets the
threshold to zero, which draws every visible instance at full detail. The box beneath this
one reads back what was drawn and prints it in the window.
*/
val (rockPos, rockIdx) = ClusterLod.rock(290)
val view = ClusterLodView(ClusterLod.build(rockPos, rockIdx))
val sourceTriangles = rockIdx.size / 3

// 32 x 32 rocks on a jittered grid, each its own size and turn
val side = 32
val rng = kotlin.random.Random(7)
view.instances(
    (0 until side * side).map { k ->
        val x = (k % side - side / 2 + rng.nextDouble(-0.3, 0.3)) * 2.8
        val z = (k / side - side / 2 + rng.nextDouble(-0.3, 0.3)) * 2.8
        ClusterLodView.Instance(vec(x, 0.0, z), scale = 0.6 + rng.nextDouble() * 0.9, turn = rng.nextDouble() * 6.283)
    },
)

val module = meshModuleHere()
renderer += "rock-field" to module
val rocks = view.attach(MeshMesh(renderer, module))
module += "rocks" to rocks

var threshold = 1.0
var bruteForce = false
var fly = true
view.pixels = threshold
controlGroup("Rock field") {
    slider("Error threshold (pixels)", min = 0.25, max = 8.0, initialValue = threshold) {
        threshold = it
        if (!bruteForce) view.pixels = it
    }
    // a threshold of zero keeps every original cluster: full detail everywhere
    checkbox("Brute force: every visible rock at full detail", bruteForce) {
        bruteForce = it
        view.pixels = if (it) 0.0 else threshold
    }
    checkbox("Frustum culling", view.frustumCulling) { view.frustumCulling = it }
    checkbox("Fly", fly) { fly = it }
}
displayOpen("Rock field")

// The camera flies a loop low over the field, once every 16 seconds.
val start = System.nanoTime()
loop {
    if (fly) {
        val a = (System.nanoTime() - start) / 1e9 * 2 * Math.PI / 16
        view.camera.at = vec(30 * Math.sin(a), 2.2 + 1.6 * Math.sin(a * 2), 30 * Math.cos(a))
        view.camera.target = vec(30 * Math.sin(a + 0.35), 0.4, 30 * Math.cos(a + 0.35))
    }
    true
}
```

```glsl [field-property box="lod_field" name="task" path="lod_field_task_.glsl"]
#version 460
#extension GL_EXT_mesh_shader : require
#extension GL_EXT_buffer_reference : require

// The rock's cluster DAG, uploaded once by ClusterLodView, and the instances placing it.
layout(std430, buffer_reference) readonly buffer lodVerts {
    vec4 v[];
}; // x, y, z, 1 per vertex
layout(std430, buffer_reference) readonly buffer lodClusters {
    vec4 c[];
}; // four vec4s per cluster
layout(std430, buffer_reference) readonly buffer lodTris {
    vec4 t[];
}; // i0, i1, i2, cluster
layout(std430, buffer_reference) readonly buffer lodInstances {
    vec4 i[];
}; // at.xyz, radius; turn, scale
layout(std430, buffer_reference) buffer lodStats {
    uint n[];
}; // frames, clusters, triangles, instances

layout(push_constant) uniform pcs {
    mat4 p;
    mat4 m;
    vec4 eye; // camera position; w = pixels per unit at distance 1
    vec4 lod; // x = error threshold in pixels, y = seconds, z = clusters, w = 1 when frustum culling
    vec4 place;
    lodVerts lodVerts;
    lodClusters lodClusters;
    lodTris lodTris;
    lodInstances lodInstances;
    lodStats lodStats;
} pc;

// Where a point of the rock lands for instance (a, b): scaled, turned about y, moved.
vec3 toWorld(vec3 p, vec4 a, vec4 b) {
    p *= b.y;
    float c = cos(b.x);
    float s = sin(b.x);
    return vec3(c * p.x + s * p.z, p.y, -s * p.x + c * p.z) + a.xyz;
}

// A cluster's error in pixels for this instance: scaled error over the distance to its sphere.
float projected(float err, vec4 sphere, vec4 a, vec4 b) {
    if (err >= 1e29) return 1e30;
    float d = max(length(toWorld(sphere.xyz, a, b) - pc.eye.xyz) - sphere.w * b.y, 1e-4);
    return err * b.y / d * pc.eye.w;
}

// The cut, per instance: drawn when its own error is at most the threshold and its group's is above it.
bool inCut(int c, vec4 a, vec4 b) {
    vec4 self = pc.lodClusters.c[4 * c];
    vec4 parent = pc.lodClusters.c[4 * c + 1];
    vec4 errors = pc.lodClusters.c[4 * c + 2];
    return projected(errors.x, self, a, b) <= pc.lod.x && projected(errors.y, parent, a, b) > pc.lod.x;
}

// One workgroup per 32 clusters of one instance (the dispatch's y). It drops the whole instance if
// its bounding sphere is off screen, then makes the cut and a frustum test per cluster, and emits
// two mesh workgroups (up to 64 triangles each) for every cluster it keeps.
layout(local_size_x = 32) in;

struct Payload {
    uint instance;
    uint entries[64];
};
taskPayloadSharedEXT Payload payload;
shared uint kept;
shared uint keptTriangles;

// Is the sphere at least partly inside the four side planes of the view frustum?
bool inFrustum(vec3 c, float r) {
    if (pc.lod.w < 0.5) return true;
    mat4 vp = pc.p * pc.m;
    for (int i = 0; i < 4; i++) {
        int axis = i / 2;
        float sgn = (i % 2 == 0) ? 1.0 : -1.0;
        vec4 plane = vec4(vp[0][3], vp[1][3], vp[2][3], vp[3][3]) + sgn * vec4(vp[0][axis], vp[1][axis], vp[2][axis], vp[3][axis]);
        plane /= length(plane.xyz);
        if (dot(plane.xyz, c) + plane.w < -r) return false;
    }
    return true;
}

void main() {
    uint instance = gl_WorkGroupID.y;
    if (gl_LocalInvocationIndex == 0) {
        kept = 0;
        keptTriangles = 0;
        payload.instance = instance;
    }
    barrier();
    vec4 a = pc.lodInstances.i[2 * instance];
    vec4 b = pc.lodInstances.i[2 * instance + 1];
    bool visible = inFrustum(a.xyz, a.w);
    int c = int(gl_GlobalInvocationID.x);
    if (visible && c < int(pc.lod.z) && inCut(c, a, b)) {
        vec4 sphere = pc.lodClusters.c[4 * c];
        if (inFrustum(toWorld(sphere.xyz, a, b), sphere.w * b.y)) {
            uint slot = atomicAdd(kept, 2);
            payload.entries[slot] = uint(c) * 2u;
            payload.entries[slot + 1] = uint(c) * 2u + 1u;
            atomicAdd(keptTriangles, uint(pc.lodClusters.c[4 * c + 2].w));
        }
    }
    barrier();
    if (gl_LocalInvocationIndex == 0) {
        if (kept > 0) {
            atomicAdd(pc.lodStats.n[1], kept / 2);
            atomicAdd(pc.lodStats.n[2], keptTriangles);
        }
        if (gl_WorkGroupID.x == 0 && visible) atomicAdd(pc.lodStats.n[3], 1);
        if (gl_WorkGroupID.x == 0 && instance == 0) atomicAdd(pc.lodStats.n[0], 1);
    }
    EmitMeshTasksEXT(kept, 1, 1);
}
```

```glsl [field-property box="lod_field" name="mesh" path="lod_field_mesh_.glsl"]
#version 460
#extension GL_EXT_mesh_shader : require
#extension GL_EXT_buffer_reference : require

// The rock's cluster DAG, uploaded once by ClusterLodView, and the instances placing it.
layout(std430, buffer_reference) readonly buffer lodVerts {
    vec4 v[];
}; // x, y, z, 1 per vertex
layout(std430, buffer_reference) readonly buffer lodClusters {
    vec4 c[];
}; // four vec4s per cluster
layout(std430, buffer_reference) readonly buffer lodTris {
    vec4 t[];
}; // i0, i1, i2, cluster
layout(std430, buffer_reference) readonly buffer lodInstances {
    vec4 i[];
}; // at.xyz, radius; turn, scale
layout(std430, buffer_reference) buffer lodStats {
    uint n[];
}; // frames, clusters, triangles, instances

layout(push_constant) uniform pcs {
    mat4 p;
    mat4 m;
    vec4 eye; // camera position; w = pixels per unit at distance 1
    vec4 lod; // x = error threshold in pixels, y = seconds, z = clusters, w = 1 when frustum culling
    vec4 place;
    lodVerts lodVerts;
    lodClusters lodClusters;
    lodTris lodTris;
    lodInstances lodInstances;
    lodStats lodStats;
} pc;

// Where a point of the rock lands for instance (a, b): scaled, turned about y, moved.
vec3 toWorld(vec3 p, vec4 a, vec4 b) {
    p *= b.y;
    float c = cos(b.x);
    float s = sin(b.x);
    return vec3(c * p.x + s * p.z, p.y, -s * p.x + c * p.z) + a.xyz;
}

// A cluster's error in pixels for this instance: scaled error over the distance to its sphere.
float projected(float err, vec4 sphere, vec4 a, vec4 b) {
    if (err >= 1e29) return 1e30;
    float d = max(length(toWorld(sphere.xyz, a, b) - pc.eye.xyz) - sphere.w * b.y, 1e-4);
    return err * b.y / d * pc.eye.w;
}

// The cut, per instance: drawn when its own error is at most the threshold and its group's is above it.
bool inCut(int c, vec4 a, vec4 b) {
    vec4 self = pc.lodClusters.c[4 * c];
    vec4 parent = pc.lodClusters.c[4 * c + 1];
    vec4 errors = pc.lodClusters.c[4 * c + 2];
    return projected(errors.x, self, a, b) <= pc.lod.x && projected(errors.y, parent, a, b) > pc.lod.x;
}

// Each workgroup draws one half (up to 64 triangles) of one cluster the task shader kept, for the
// instance in the payload, three vertices per triangle.
layout(local_size_x = 64) in;
layout(triangles, max_vertices = 192, max_primitives = 64) out;

struct Payload {
    uint instance;
    uint entries[64];
};
taskPayloadSharedEXT Payload payload;

layout(location = 0) flat out int clusterId[];
layout(location = 1) flat out int level[];
layout(location = 2) flat out int instanceId[];
layout(location = 3) flat out int triangleId[];
layout(location = 4) out vec3 bary[];
layout(location = 5) out vec3 wpos[];

void main() {
    uint entry = payload.entries[gl_WorkGroupID.x];
    int c = int(entry >> 1);
    int start = int(entry & 1u) * 64;
    vec4 a = pc.lodInstances.i[2 * payload.instance];
    vec4 b = pc.lodInstances.i[2 * payload.instance + 1];
    vec4 errors = pc.lodClusters.c[4 * c + 2];
    vec4 info = pc.lodClusters.c[4 * c + 3];
    int count = clamp(int(errors.w) - start, 0, 64);
    SetMeshOutputsEXT(uint(count * 3), uint(count));
    int i = int(gl_LocalInvocationIndex);
    if (i >= count) return;
    int tri = int(info.x) + start + i;
    vec4 t = pc.lodTris.t[tri];
    for (int k = 0; k < 3; k++) {
        int v = 3 * i + k;
        vec3 pos = toWorld(pc.lodVerts.v[int(t[k])].xyz, a, b);
        gl_MeshVerticesEXT[v].gl_Position = pc.p * pc.m * vec4(pos, 1.0);
        clusterId[v] = c;
        level[v] = int(errors.z);
        instanceId[v] = int(payload.instance);
        triangleId[v] = start + i;
        bary[v] = vec3(k == 0, k == 1, k == 2);
        wpos[v] = pos;
    }
    gl_PrimitiveTriangleIndicesEXT[i] = uvec3(3 * i, 3 * i + 1, 3 * i + 2);
}
```

```glsl [field-property box="lod_field" name="fragment" path="lod_field_fragment_.glsl"]
#version 450
layout(location = 0) flat in int clusterId;
layout(location = 1) flat in int level;
layout(location = 2) flat in int instanceId;
layout(location = 3) flat in int triangleId;
layout(location = 4) in vec3 bary;
layout(location = 5) in vec3 wpos;
layout(location = 0) out vec4 color;

vec3 hue(float h) {
    return clamp(abs(fract(h + vec3(0.0, 2.0, 1.0) / 3.0) * 6.0 - 3.0) - 1.0, 0.0, 1.0);
}

void main() {
    vec3 n = normalize(cross(dFdx(wpos), dFdy(wpos)));
    float light = 0.3 + 0.7 * max(dot(n, normalize(vec3(0.4, 0.8, 0.3))), 0.0);
    // hue by DAG level: red for level 0 (the original mesh), then orange, yellow, green, cyan
    // and blue for each coarser level, stopping at blue; each cluster a little lighter or
    // darker, and faint triangle edges
    vec3 base = mix(hue(min(float(level), 9.0) * 0.075), vec3(1.0), 0.15) * (0.78 + 0.22 * fract(float(clusterId) * 0.61803));
    vec3 e = smoothstep(vec3(0.0), fwidth(bary) * 1.1, bary);
    float edge = 1.0 - min(min(e.x, e.y), e.z);
    color = vec4(mix(base * light, base * light * 0.3, edge * 0.5), 1.0);
}
```

## 3. counters

<!-- field-box id="lod_counters" index="2" -->

### Narrative

From `code`

Counters for the rock field above: read back from the task shader every frame, shown in this box's
panel and printed in the corner of the render window by a fullscreen pass. The pass draws text from
a buffer of glyphs, each a 3 x 5 bitmap in one int (top row in the high bits); the font is below.

```edn [field-box id="lod_counters" role="properties"]
{"id" "lod_counters" "index" 2 "name" "counters" "parents" ["root" "lod_field"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "lod_field"} "name" "counters" "_tombstone" false "frame" #afield/rect [400.0 180.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lod_counters_code_.kt" "lines" 95 "characters" 3412 "sha256" "f86fa58d451dff38700e2c5e582f8eccb001007b125224af98e5e2400fbbbaae"} {"name" "vertex" "language" "glsl" "path" "lod_counters_vertex_.glsl" "lines" 6 "characters" 227 "sha256" "8f3504d8801a4398f2518ca9de09a3f9f4b72e4eb43044567049caf473214b5a"} {"name" "fragment" "language" "glsl" "path" "lod_counters_fragment_.glsl" "lines" 34 "characters" 1253 "sha256" "783aa25784a2a4ecb1440e88a1646cf64dfa5e021b7ed0ca9533a5d2e7e4e717"}]}
```

```kotlin [field-property box="lod_counters" name="code" path="lod_counters_code_.kt"]
/*
Counters for the rock field above: read back from the task shader every frame, shown in this box's
panel and printed in the corner of the render window by a fullscreen pass. The pass draws text from
a buffer of glyphs, each a 3 x 5 bitmap in one int (top row in the high bits); the font is below.
*/
val view = fromContext<ClusterLodView>()
val pass = moduleHere {
    depthTest = false
    depthWrite = false
    blend = true
}
val quad = fullscreenTriangle(pass)
pass += "counters" to quad
renderer += "rock-field-counters" to pass

val columns = 34
val rows = 5
val text = defaultBuffer {
    perFrame = true
    size = (columns * rows).ints
}.buffer
quad.viewport = { vec(window.width.toFloat(), window.height.toFloat(), columns.toFloat(), rows.toFloat()) }
quad.text = { text }

val font = mapOf(
    '0' to 0b111_101_101_101_111,
    '1' to 0b010_110_010_010_111,
    '2' to 0b111_001_111_100_111,
    '3' to 0b111_001_111_001_111,
    '4' to 0b101_101_111_001_001,
    '5' to 0b111_100_111_001_111,
    '6' to 0b111_100_111_101_111,
    '7' to 0b111_001_001_001_001,
    '8' to 0b111_101_111_101_111,
    '9' to 0b111_101_111_001_111,
    'A' to 0b111_101_111_101_101,
    'B' to 0b110_101_110_101_110,
    'C' to 0b111_100_100_100_111,
    'D' to 0b110_101_101_101_110,
    'E' to 0b111_100_110_100_111,
    'F' to 0b111_100_110_100_100,
    'G' to 0b111_100_101_101_111,
    'I' to 0b111_010_010_010_111,
    'K' to 0b101_101_110_101_101,
    'L' to 0b100_100_100_100_111,
    'M' to 0b101_111_111_101_101,
    'N' to 0b110_101_101_101_101,
    'O' to 0b111_101_101_101_111,
    'P' to 0b111_101_111_100_100,
    'R' to 0b110_101_110_101_101,
    'S' to 0b111_100_111_001_111,
    'T' to 0b111_010_010_010_010,
    'U' to 0b101_101_101_101_111,
    'W' to 0b101_101_111_111_101,
    'X' to 0b101_101_010_101_101,
    ',' to 0b000_000_000_010_100,
    '.' to 0b000_000_000_000_010,
)
// the glyph bits for each character, carried in float slots (the buffer's bulk write is for floats)
fun glyphs(lines: List<String>) =
    FloatArray(columns * rows) { k ->
        java.lang.Float.intBitsToFloat(
            font[lines.getOrElse(k / columns) { "" }.getOrElse(k % columns) { ' ' }.uppercaseChar()] ?: 0,
        )
    }

var shown = glyphs([])
val sums = LongArray(16)
var lastRead = System.nanoTime()
var lastFrames = renderer.submittedSceneFrames
loop {
    // a read zeroes the counters, so read every frame and add up
    val read = view.readStats()
    for (k in 0 until 16) sums[k] += read[k]
    val now = System.nanoTime()
    if (now - lastRead > 500_000_000L) {
        val frames = maxOf(1L, sums[0])
        val fps = (renderer.submittedSceneFrames - lastFrames) / ((now - lastRead) / 1e9)
        val source = view.dag.indices.size / 3L * view.instanceCount
        val lines = [
            if (view.pixels == 0.0) "BRUTE FORCE, FULL DETAIL" else "CLUSTER CUT ${view.pixels.f1} PX",
            "SOURCE TRIANGLES ${"%,14d".format(source)}",
            "TRIANGLES DRAWN  ${"%,14d".format(sums[2] / frames)}",
            "CLUSTERS DRAWN   ${"%,14d".format(sums[1] / frames)}",
            "FPS ${fps.f1}   ${(1000 / fps).f2} MS",
        ]
        shown = glyphs(lines)
        display("counters", "<pre>" + lines.joinToString("\n") + "</pre>")
        sums.fill(0)
        lastRead = now
        lastFrames = renderer.submittedSceneFrames
    }
    text.write { put(shown) }
    true
}
```

```glsl [field-property box="lod_counters" name="vertex" path="lod_counters_vertex_.glsl"]
#version 450
// one triangle that covers the whole window; positions come from the vertex index
void main() {
    vec2 p = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
```

```glsl [field-property box="lod_counters" name="fragment" path="lod_counters_fragment_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require

// one glyph per character: a 3 x 5 bitmap, top row in bits 14..12
layout(std430, buffer_reference) readonly buffer text {
    uint g[];
};

layout(push_constant) uniform pcs {
    vec4 viewport; // width, height, columns, rows
    text text;
} pc;

layout(location = 0) out vec4 color;

void main() {
    float px = max(2.0, floor(pc.viewport.y / 270.0)); // font pixel size: 4 at 1080 lines
    vec2 cell = vec2(4.0, 7.0) * px; // 3 x 5 glyph plus spacing
    int columns = int(pc.viewport.z);
    int rows = int(pc.viewport.w);
    vec2 p = gl_FragCoord.xy - vec2(6.0 * px); // top-left corner, a margin in
    vec2 size = vec2(columns, rows) * cell;
    if (any(lessThan(p, vec2(-2.0 * px))) || any(greaterThan(p, size + vec2(px)))) discard;
    vec4 background = vec4(0.0, 0.0, 0.0, 0.6);
    ivec2 c = ivec2(floor(p / cell));
    ivec2 g = ivec2(floor((p - vec2(c) * cell) / px));
    if (c.x < 0 || c.y < 0 || c.x >= columns || c.y >= rows || g.x > 2 || g.y > 4) {
        color = background;
        return;
    }
    uint bits = pc.text.g[c.y * columns + c.x];
    bool on = ((bits >> uint(14 - (g.y * 3 + g.x))) & 1u) == 1u;
    color = on ? vec4(1.0, 1.0, 0.92, 1.0) : background;
}
```

