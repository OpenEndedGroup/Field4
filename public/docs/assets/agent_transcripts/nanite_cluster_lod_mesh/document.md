# Field Document: nanite_cluster_lod_mesh

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="agent_graphics_context" index="0" -->

```edn [field-box id="agent_graphics_context" role="properties"]
{"id" "agent_graphics_context" "index" 0 "name" "renderer" "parents" ["root"] "children" ["lod_mesh"] "properties" {"children" #{#afield/box "lod_mesh"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "agent_graphics_context_code_.kt" "lines" 15 "characters" 275 "sha256" "e90393b044932ad7e022f5505bec768466f0d819aaa553c877bfe061d981c6d2"}]}
```

```kotlin [field-property box="agent_graphics_context" name="code" path="agent_graphics_context_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
Options.profiling = false

once.renderer {
    window = Window("Field")
    Renderer(window)
}

println("agent graphics renderer ready")
start(renderer::run)
```

## 2. clusters by mesh shader

<!-- field-box id="lod_mesh" index="1" -->

### Narrative

From `code`

The cluster DAG drawn by task and mesh shaders, on a GPU with mesh shaders (VK_EXT_mesh_shader).
ClusterLodView uploads the DAG once. The task shader runs one invocation per cluster, makes the
cut and a frustum test, and launches mesh workgroups only for the clusters it keeps; the mesh
shader emits their triangles. task, mesh and fragment are properties of this box.

```edn [field-box id="lod_mesh" role="properties"]
{"id" "lod_mesh" "index" 1 "name" "clusters by mesh shader" "parents" ["root" "agent_graphics_context"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "agent_graphics_context"} "name" "clusters by mesh shader" "_tombstone" false "frame" #afield/rect [400.0 40.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lod_mesh_code_.kt" "lines" 28 "characters" 1260 "sha256" "f50a02be4fd9b93c60c4eb9d20183110945ebef72260c2a827dccb80ef414f04"} {"name" "task" "language" "glsl" "path" "lod_mesh_task_.glsl" "lines" 84 "characters" 3004 "sha256" "13cf7ad7f26f20566475b63a0907015fdf6c870400890d675b6d542a013d7bb4"} {"name" "mesh" "language" "glsl" "path" "lod_mesh_mesh_.glsl" "lines" 92 "characters" 3398 "sha256" "8507fafe9ef9eab10a2f650e20b78b8bf2680e5660167914783214019506f77b"} {"name" "fragment" "language" "glsl" "path" "lod_mesh_fragment_.glsl" "lines" 71 "characters" 2841 "sha256" "5393b5371ccbd069d98ff49ea3213b1a91bf4ef222e9cb4a4adb490c9e4b141c"}]}
```

```kotlin [field-property box="lod_mesh" name="code" path="lod_mesh_code_.kt"]
/*
The cluster DAG drawn by task and mesh shaders, on a GPU with mesh shaders (VK_EXT_mesh_shader).
ClusterLodView uploads the DAG once. The task shader runs one invocation per cluster, makes the
cut and a frustum test, and launches mesh workgroups only for the clusters it keeps; the mesh
shader emits their triangles. task, mesh and fragment are properties of this box.
*/
val (torusPos, torusIdx) = ClusterLod.torus(1024, 512, bumps = 0.05f)
val view = ClusterLodView(ClusterLod.build(torusPos, torusIdx))
view.camera.at = vec(2.05, 0.62, 1.0)
view.camera.target = vec(-0.1, -0.2, -0.55)
view.pixels = 6.0

val module = meshModuleHere()
renderer += "cluster-lod-mesh" to module
val clusters = view.attach(MeshMesh(renderer, module))
module += "clusters" to clusters

controlGroup("Cluster LOD") {
    slider("Error threshold (pixels)", min = 0.1, max = 10.0, initialValue = view.pixels) {
        view.pixels = it
        println("${it.f1} px: ${view.drawnTriangles()} triangles in the cut")
    }
}
displayOpen("Cluster LOD")
println(
    "${view.gpu.clusterCount} clusters, ${view.gpu.triangleCount} triangles over ${view.dag.levels} levels; ${clusters.x} task workgroups",
)
println("${view.pixels.f1} px: ${view.drawnTriangles()} triangles in the cut")
```

```glsl [field-property box="lod_mesh" name="task" path="lod_mesh_task_.glsl"]
#version 460
#extension GL_EXT_mesh_shader : require
#extension GL_EXT_buffer_reference : require

// The cluster DAG, uploaded once by ClusterLodView.
layout(std430, buffer_reference) readonly buffer lodVerts {
    vec4 v[];
}; // x, y, z, 1 per vertex
layout(std430, buffer_reference) readonly buffer lodClusters {
    vec4 c[];
}; // four vec4s per cluster
layout(std430, buffer_reference) readonly buffer lodTris {
    vec4 t[];
}; // i0, i1, i2, cluster

layout(push_constant) uniform pcs {
    mat4 p;
    mat4 m;
    vec4 eye; // camera position; w = pixels per unit at distance 1
    vec4 lod; // x = error threshold in pixels, y = seconds, z = clusters, w = triangles
    vec4 place; // where this copy is drawn: xyz = position, w = turn about y in radians
    lodVerts lodVerts;
    lodClusters lodClusters;
    lodTris lodTris;
} pc;

// Where a point of this copy of the mesh lands: turned by place.w about y, then moved to place.xyz.
vec3 toWorld(vec3 p) {
    float c = cos(pc.place.w);
    float s = sin(pc.place.w);
    return vec3(c * p.x + s * p.z, p.y, -s * p.x + c * p.z) + pc.place.xyz;
}

// A cluster's error in pixels, seen from the eye: error over the distance to the nearest point of its sphere.
float projected(float err, vec4 sphere) {
    if (err >= 1e29) return 1e30;
    float d = max(length(toWorld(sphere.xyz) - pc.eye.xyz) - sphere.w, 1e-4);
    return err / d * pc.eye.w;
}

// The cut: drawn when its own error is at most the threshold and its group's is above it.
bool inCut(int c) {
    vec4 self = pc.lodClusters.c[4 * c];
    vec4 parent = pc.lodClusters.c[4 * c + 1];
    vec4 errors = pc.lodClusters.c[4 * c + 2];
    return projected(errors.x, self) <= pc.lod.x && projected(errors.y, parent) > pc.lod.x;
}

// One task invocation per cluster: it makes the cut (and a frustum test) and emits two mesh
// workgroups, each drawing up to 64 of the cluster's triangles, for every cluster it keeps.
layout(local_size_x = 32) in;

struct Payload {
    uint entries[64];
};
taskPayloadSharedEXT Payload payload;
shared uint kept;

// Is the sphere at least partly inside the four side planes of the view frustum?
bool inFrustum(vec4 sphere) {
    mat4 vp = pc.p * pc.m;
    vec3 c = toWorld(sphere.xyz);
    for (int i = 0; i < 4; i++) {
        int axis = i / 2;
        float sgn = (i % 2 == 0) ? 1.0 : -1.0;
        vec4 plane = vec4(vp[0][3], vp[1][3], vp[2][3], vp[3][3]) + sgn * vec4(vp[0][axis], vp[1][axis], vp[2][axis], vp[3][axis]);
        plane /= length(plane.xyz);
        if (dot(plane.xyz, c) + plane.w < -sphere.w) return false;
    }
    return true;
}

void main() {
    if (gl_LocalInvocationIndex == 0) kept = 0;
    barrier();
    int c = int(gl_GlobalInvocationID.x);
    if (c < int(pc.lod.z) && inCut(c) && inFrustum(pc.lodClusters.c[4 * c])) {
        uint slot = atomicAdd(kept, 2);
        payload.entries[slot] = uint(c) * 2u;
        payload.entries[slot + 1] = uint(c) * 2u + 1u;
    }
    barrier();
    EmitMeshTasksEXT(kept, 1, 1);
}
```

```glsl [field-property box="lod_mesh" name="mesh" path="lod_mesh_mesh_.glsl"]
#version 460
#extension GL_EXT_mesh_shader : require
#extension GL_EXT_buffer_reference : require

// The cluster DAG, uploaded once by ClusterLodView.
layout(std430, buffer_reference) readonly buffer lodVerts {
    vec4 v[];
}; // x, y, z, 1 per vertex
layout(std430, buffer_reference) readonly buffer lodClusters {
    vec4 c[];
}; // four vec4s per cluster
layout(std430, buffer_reference) readonly buffer lodTris {
    vec4 t[];
}; // i0, i1, i2, cluster

layout(push_constant) uniform pcs {
    mat4 p;
    mat4 m;
    vec4 eye; // camera position; w = pixels per unit at distance 1
    vec4 lod; // x = error threshold in pixels, y = seconds, z = clusters, w = triangles
    vec4 place; // where this copy is drawn: xyz = position, w = turn about y in radians
    lodVerts lodVerts;
    lodClusters lodClusters;
    lodTris lodTris;
} pc;

// Where a point of this copy of the mesh lands: turned by place.w about y, then moved to place.xyz.
vec3 toWorld(vec3 p) {
    float c = cos(pc.place.w);
    float s = sin(pc.place.w);
    return vec3(c * p.x + s * p.z, p.y, -s * p.x + c * p.z) + pc.place.xyz;
}

// A cluster's error in pixels, seen from the eye: error over the distance to the nearest point of its sphere.
float projected(float err, vec4 sphere) {
    if (err >= 1e29) return 1e30;
    float d = max(length(toWorld(sphere.xyz) - pc.eye.xyz) - sphere.w, 1e-4);
    return err / d * pc.eye.w;
}

// The cut: drawn when its own error is at most the threshold and its group's is above it.
bool inCut(int c) {
    vec4 self = pc.lodClusters.c[4 * c];
    vec4 parent = pc.lodClusters.c[4 * c + 1];
    vec4 errors = pc.lodClusters.c[4 * c + 2];
    return projected(errors.x, self) <= pc.lod.x && projected(errors.y, parent) > pc.lod.x;
}

// Each workgroup draws one half (up to 64 triangles) of one cluster the task shader kept,
// three vertices per triangle so every triangle has its own barycentric corners.
layout(local_size_x = 64) in;
layout(triangles, max_vertices = 192, max_primitives = 64) out;

struct Payload {
    uint entries[64];
};
taskPayloadSharedEXT Payload payload;

layout(location = 0) flat out int clusterId[];
layout(location = 1) flat out int level[];
layout(location = 2) flat out float selfError[];
layout(location = 3) flat out float parentError[];
layout(location = 4) flat out int triangleId[];
layout(location = 5) out vec3 bary[];
layout(location = 6) out vec3 wpos[];

void main() {
    uint entry = payload.entries[gl_WorkGroupID.x];
    int c = int(entry >> 1);
    int start = int(entry & 1u) * 64;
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
        vec3 pos = toWorld(pc.lodVerts.v[int(t[k])].xyz);
        gl_MeshVerticesEXT[v].gl_Position = pc.p * pc.m * vec4(pos, 1.0);
        clusterId[v] = c;
        level[v] = int(errors.z);
        selfError[v] = errors.x;
        parentError[v] = errors.y;
        triangleId[v] = start + i;
        bary[v] = vec3(k == 0, k == 1, k == 2);
        wpos[v] = pos;
    }
    gl_PrimitiveTriangleIndicesEXT[i] = uvec3(3 * i, 3 * i + 1, 3 * i + 2);
}
```

```glsl [field-property box="lod_mesh" name="fragment" path="lod_mesh_fragment_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require

// The cluster DAG, uploaded once by ClusterLodView.
layout(std430, buffer_reference) readonly buffer lodVerts {
    vec4 v[];
}; // x, y, z, 1 per vertex
layout(std430, buffer_reference) readonly buffer lodClusters {
    vec4 c[];
}; // four vec4s per cluster
layout(std430, buffer_reference) readonly buffer lodTris {
    vec4 t[];
}; // i0, i1, i2, cluster

layout(push_constant) uniform pcs {
    mat4 p;
    mat4 m;
    vec4 eye; // camera position; w = pixels per unit at distance 1
    vec4 lod; // x = error threshold in pixels, y = seconds, z = clusters, w = triangles
    vec4 place; // where this copy is drawn: xyz = position, w = turn about y in radians
    lodVerts lodVerts;
    lodClusters lodClusters;
    lodTris lodTris;
} pc;

// Where a point of this copy of the mesh lands: turned by place.w about y, then moved to place.xyz.
vec3 toWorld(vec3 p) {
    float c = cos(pc.place.w);
    float s = sin(pc.place.w);
    return vec3(c * p.x + s * p.z, p.y, -s * p.x + c * p.z) + pc.place.xyz;
}

// A cluster's error in pixels, seen from the eye: error over the distance to the nearest point of its sphere.
float projected(float err, vec4 sphere) {
    if (err >= 1e29) return 1e30;
    float d = max(length(toWorld(sphere.xyz) - pc.eye.xyz) - sphere.w, 1e-4);
    return err / d * pc.eye.w;
}

// The cut: drawn when its own error is at most the threshold and its group's is above it.
bool inCut(int c) {
    vec4 self = pc.lodClusters.c[4 * c];
    vec4 parent = pc.lodClusters.c[4 * c + 1];
    vec4 errors = pc.lodClusters.c[4 * c + 2];
    return projected(errors.x, self) <= pc.lod.x && projected(errors.y, parent) > pc.lod.x;
}

layout(location = 0) flat in int clusterId;
layout(location = 1) flat in int level;
layout(location = 2) flat in float selfError;
layout(location = 3) flat in float parentError;
layout(location = 4) flat in int triangleId;
layout(location = 5) in vec3 bary;
layout(location = 6) in vec3 wpos;
layout(location = 0) out vec4 color;

vec3 hue(float h) {
    return clamp(abs(fract(h + vec3(0.0, 2.0, 1.0) / 3.0) * 6.0 - 3.0) - 1.0, 0.0, 1.0);
}

void main() {
    // flat facets from screen-space derivatives
    vec3 n = normalize(cross(dFdx(wpos), dFdy(wpos)));
    float light = 0.35 + 0.65 * abs(dot(n, normalize(vec3(0.4, 0.8, 0.3))));
    // hue by DAG level, so detail falls away visibly with distance; each cluster a little lighter or
    // darker, and every triangle's edges drawn faintly from its barycentric coordinates
    vec3 base = mix(hue(0.58 + float(level) * 0.15), vec3(1.0), 0.2) * (0.78 + 0.22 * fract(float(clusterId) * 0.61803));
    vec3 e = smoothstep(vec3(0.0), fwidth(bary) * 1.1, bary);
    float edge = 1.0 - min(min(e.x, e.y), e.z);
    color = vec4(mix(base * light, base * 0.25, edge * 0.6), 1.0);
}
```

