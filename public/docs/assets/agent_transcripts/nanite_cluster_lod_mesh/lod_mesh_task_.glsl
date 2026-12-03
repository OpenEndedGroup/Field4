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
