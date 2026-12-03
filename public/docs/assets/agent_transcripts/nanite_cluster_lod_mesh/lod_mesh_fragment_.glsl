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
