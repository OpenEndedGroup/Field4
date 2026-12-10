#version 460
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 256) in;

// The particles: the simulation step they are at, then two vec4s each, position and previous position
// (its w holds, as uint bits, the step this particle's trail starts at).
layout(std430, buffer_reference) buffer Particles {
    uint step;
    uint count;
    uint pad0;
    uint pad1;
    vec4 s[];
};

layout(push_constant) uniform P {
    Particles particles;
    uint count;
    uint step; // this frame's simulation step, from 1
    float dt;
    float damping;
    float noiseScale;
    float strength;
    float respawn; // the fraction of particles teleported each step
    float ringRadius; // the particles ring the viewer at this radius,
    float ringWidth; // this deep each way,
    float ringHeight; // and this high each way
} pc;

vec3 hash3(vec3 p) {
    p = vec3(dot(p, vec3(127.1, 311.7, 74.7)), dot(p, vec3(269.5, 183.3, 246.1)), dot(p, vec3(113.5, 271.9, 124.6)));
    return -1.0 + 2.0 * fract(sin(p) * 43758.5453123);
}
// 3D gradient (Perlin) noise, quintic fade
float gnoise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    vec3 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return mix(mix(mix(dot(hash3(i), f), dot(hash3(i + vec3(1, 0, 0)), f - vec3(1, 0, 0)), u.x),
    mix(dot(hash3(i + vec3(0, 1, 0)), f - vec3(0, 1, 0)), dot(hash3(i + vec3(1, 1, 0)), f - vec3(1, 1, 0)), u.x), u.y),
    mix(mix(dot(hash3(i + vec3(0, 0, 1)), f - vec3(0, 0, 1)), dot(hash3(i + vec3(1, 0, 1)), f - vec3(1, 0, 1)), u.x),
    mix(dot(hash3(i + vec3(0, 1, 1)), f - vec3(0, 1, 1)), dot(hash3(i + vec3(1, 1, 1)), f - vec3(1, 1, 1)), u.x), u.y), u.z);
}

// A point on the ring, from three numbers in -1..1.
vec3 seedPoint(vec3 r) {
    float angle = r.x * 3.14159265, radius = pc.ringRadius + r.y * pc.ringWidth * 0.9;
    return vec3(sin(angle) * radius, r.z * pc.ringHeight * 0.9, -cos(angle) * radius);
}
// A soft wall: pull back in, harder the further outside the ring.
vec3 contain(vec3 p) {
    vec2 outward = p.xz / max(length(p.xz), 1e-4);
    float radial = length(p.xz) - pc.ringRadius;
    vec3 back = vec3(0.0);
    if (abs(radial) > pc.ringWidth) back -= vec3(outward.x, 0.0, outward.y) * (radial - sign(radial) * pc.ringWidth);
    if (abs(p.y) > pc.ringHeight) back.y -= p.y - sign(p.y) * pc.ringHeight;
    return back * 40.0;
}
// An integer hash (lowbias32): an even roll per particle and step.
uint mix32(uint x) {
    x ^= x >> 16;
    x *= 0x7feb352du;
    x ^= x >> 15;
    x *= 0x846ca68bu;
    x ^= x >> 16;
    return x;
}

void main() {
    uint i = gl_GlobalInvocationID.x;
    // The step travels with the particles, so card B builds its rings at the step card A's are at.
    if (i == 0u) {
        pc.particles.step = pc.step;
        pc.particles.count = pc.count;
    }
    if (i >= pc.count) return;
    if (pc.step <= 1u) {
        // Seed on the ring from the particle's index.
        vec3 p = seedPoint(hash3(vec3(float(i) * 0.013, float(i % 977u) * 0.17, 3.7)));
        pc.particles.s[2u * i] = vec4(p, 1.0);
        pc.particles.s[2u * i + 1u] = vec4(p, uintBitsToFloat(pc.step));
        return;
    }
    // Teleport: a few particles jump somewhere new each step, with no velocity, and their trails restart there.
    float roll = float(mix32(i * 0x9E3779B9u ^ mix32(pc.step))) / 4294967296.0;
    if (roll < pc.respawn) {
        vec3 np = seedPoint(hash3(vec3(float(i) * 0.013, float(pc.step) * 0.71, 9.1)));
        pc.particles.s[2u * i] = vec4(np, 1.0);
        pc.particles.s[2u * i + 1u] = vec4(np, uintBitsToFloat(pc.step));
        return;
    }
    vec3 p = pc.particles.s[2u * i].xyz;
    vec4 previous = pc.particles.s[2u * i + 1u];
    float t = float(pc.step) * pc.dt * 0.2;
    vec3 q = p * pc.noiseScale;
    vec3 a = vec3(gnoise(q + vec3(0.0, 0.0, t)), gnoise(q + vec3(31.4, 0.0, t)), gnoise(q + vec3(0.0, 47.2, t))) * pc.strength;
    a += contain(p);
    // Damped Verlet.
    vec3 next = p + (p - previous.xyz) * pc.damping + a * pc.dt * pc.dt;
    pc.particles.s[2u * i] = vec4(next, 1.0);
    pc.particles.s[2u * i + 1u] = vec4(p, previous.w);
}
