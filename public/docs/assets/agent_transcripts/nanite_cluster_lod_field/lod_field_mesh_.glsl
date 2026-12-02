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
