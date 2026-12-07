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
