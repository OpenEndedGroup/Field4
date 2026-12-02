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

// Per-cluster and per-triangle data handed to the fragment shader
layout(location = 0) flat out int clusterId;
layout(location = 1) flat out int level;
layout(location = 2) flat out float selfError;
layout(location = 3) flat out float parentError;
layout(location = 4) flat out int triangleId; // index of the triangle within its cluster
layout(location = 5) out vec3 bary; // barycentric coordinates, for edges
layout(location = 6) out vec3 wpos; // world position

void main() {
    // three vertices per triangle of every level; a triangle outside the cut collapses to nothing
    int tri = gl_VertexIndex / 3;
    int corner = gl_VertexIndex % 3;
    vec4 t = pc.lodTris.t[tri];
    int c = int(t.w);
    if (!inCut(c)) {
        gl_Position = vec4(0.0, 0.0, 2.0, 1.0);
        return;
    }
    vec4 errors = pc.lodClusters.c[4 * c + 2];
    vec4 info = pc.lodClusters.c[4 * c + 3];
    vec3 pos = toWorld(pc.lodVerts.v[int(t[corner])].xyz);
    gl_Position = pc.p * pc.m * vec4(pos, 1.0);
    clusterId = c;
    level = int(errors.z);
    selfError = errors.x;
    parentError = errors.y;
    triangleId = tri - int(info.x);
    bary = vec3(corner == 0, corner == 1, corner == 2);
    wpos = pos;
}
