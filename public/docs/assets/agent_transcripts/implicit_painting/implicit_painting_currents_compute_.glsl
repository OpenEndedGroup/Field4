#version 450
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 64) in;

// 25 samples per stroke. xy in wall units, z age in steps, w ink load.
layout(std430, buffer_reference) buffer Paths {
    vec4 point[];
};
layout(push_constant) uniform Push {
    Paths paths;
    Paths wind;
    uint tick;
    float across;
    float along;
    float phase;
} pc;

{% property "coastlines.coast" %}

float noise01(uint x) {
    x ^= x >> 16;
    x *= 0x7feb352du;
    x ^= x >> 15;
    x *= 0x846ca68bu;
    return float(x ^ (x >> 16)) / 4294967296.0;
}

vec2 velocity(vec2 p) {
    vec2 e = vec2(0.008, 0);
    float t = pc.phase;
    vec2 g = vec2(scene(p + e.xy, t) - scene(p - e.xy, t),
                  scene(p + e.yx, t) - scene(p - e.yx, t)) / (2.0 * e.x);
    vec2 n = g / max(length(g), 0.12);
    // Pull from either side toward the zero contour. Rotate the normal for circulation.
    return -pc.across * tanh(2.0 * scene(p, t)) * n + pc.along * vec2(-n.y, n.x);
}

void main() {
    uint i = gl_GlobalInvocationID.x;
    // One sample per invocation for a 128 by 64 streamline lookup grid.
    vec2 uv = (vec2(i % 128u, i / 128u) + 0.5) / vec2(128,64);
    pc.wind.point[i] = vec4(velocity((uv - 0.5) * vec2(9,6)), 0, 0);
    uint b = i * 25u;
    vec4 s = pc.paths.point[b];
    if (pc.tick < 6u || s.z >= 300.0 || any(greaterThan(abs(s.xy), vec2(5, 3.5)))) {
        uint k = i * 4u + pc.tick * 32771u;
        s.xy = (vec2(noise01(k), noise01(k+1u)) - 0.5) * vec2(9, 6);
        s.z = pc.tick < 6u ? noise01(k+2u) * 300.0 : 0.0;
        s.w = noise01(k+3u);
        for (uint j = 0u; j < 25u; ++j) pc.paths.point[b+j] = s;
        return;
    }
    for (uint j = 24u; j > 0u; --j) pc.paths.point[b+j] = pc.paths.point[b+j-1u];
    float dt = 0.012 + 0.012 * s.w;
    s.xy += dt * velocity(s.xy + 0.5 * dt * velocity(s.xy));
    s.z += 1.0;
    pc.paths.point[b] = s;
}
