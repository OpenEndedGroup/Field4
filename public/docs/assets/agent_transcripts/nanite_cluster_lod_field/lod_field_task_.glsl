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
