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
// The box's stateHere block: fieldStateGet(name) is what this particle set last frame.
#include "fieldState"

uint pcg(uint v) {
    uint state = v * 747796405u + 2891336453u;
    uint word = ((state >> ((state >> 28u) + 4u)) ^ state) * 277803737u;
    return (word >> 22u) ^ word;
}

float unit(uint h) {
    return float(h) / 4294967295.0;
}

vec2 flow(vec2 p, float t) {
    vec2 v = vec2(0.0);
    for (int k = 0; k < 6; k++) {
        float a = t * (0.07 + 0.03 * float(k)) + 1.1 * float(k);
        vec2 d = p - 0.6 * vec2(cos(a), sin(1.3 * a + float(k)));
        v += (k % 2 == 0 ? 0.02 : -0.02) * vec2(-d.y, d.x) / (dot(d, d) + 0.004);
    }
    return v;
}

vec3 palette(float t) {
    return clamp(vec3(1.5 * t, 1.5 * t - 0.4, 0.3 + 2.0 * t - 1.5 * t * t), 0.0, 1.0);
}

void main() {
    uint i = gl_GlobalInvocationID.x;
    if (i >= pc.count) return;
    vec2 x = pc.particles.a[i].xy;
    uint h1 = pcg(i ^ pcg(pc.frame));
    uint h2 = pcg(h1);
    uint h3 = pcg(h2);
    if (unit(h1) < 0.002 || abs(x.x) > 1.0 || abs(x.y) > 1.0) x = vec2(unit(h2), unit(h3)) * 2.0 - 1.0;
    vec2 v = flow(x, float(pc.frame) / 60.0);
    x += v / 60.0;
    pc.particles.a[i] = vec4(x, v);
    float speed = clamp(length(v) * 1.5, 0.0, 1.0);

    // Speed smoothed over about a second: last frame's value moved a 60th of the way.
    float smoothed = mix(fieldStateGet(smoothed).x, speed, 1.0 / 60.0);
    fieldStateSet(smoothed, vec4(smoothed));
    // A glow that is full while the particle is fast and fades over half a second after.
    float glow = speed > 0.45 ? 1.0 : fieldStateGet(glow).x * 0.97;
    fieldStateSet(glow, vec4(glow));

    pc.speeds.a[i] = vec4(palette(speed), 1.0);
    pc.colors.a[i] = vec4(max(palette(smoothed) * 0.6, vec3(glow)), 1.0);
}
