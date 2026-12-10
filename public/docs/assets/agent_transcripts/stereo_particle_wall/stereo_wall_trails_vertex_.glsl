#version 460
#extension GL_EXT_buffer_reference : require

// The particles: the simulation step they are at, then two vec4s each, position and previous position
// (its w holds, as uint bits, the step this particle's trail starts at).
layout(std430, buffer_reference) buffer Particles {
    uint step;
    uint count;
    uint pad0;
    uint pad1;
    vec4 s[];
};
// Each particle's ring of past positions, after a header: the newest slot, the step the ring's first
// points were taken at, the step it was last built at and the ring's length.
layout(std430, buffer_reference) buffer History {
    uint head;
    uint start;
    uint step;
    uint len;
    vec4 p[];
};

layout(push_constant) uniform P {
    Particles particles;
    History history;
    float brightness; // at the particle's end of its trail; it fades to nothing along it
    float eyeSign;
    float aspect;
    float halfIpd;
    uint count;
    uint every;
} pc;
layout(location = 0) out vec4 color;

// project(p, eyeSign, aspect, halfIpd), from the `camera` property of the box named "eyes"
#include "eyes.camera"

// The step this particle last took a ring point on: its phase is particle % every.
uint lastPointStep(uint particle) {
    uint f = pc.history.step;
    return f - (f + pc.every - particle % pc.every) % pc.every;
}
// Point a of the trail: 0 is where the particle is now, 1 its ring's newest point, and so on back.
vec3 trailPoint(uint particle, uint a) {
    if (a == 0u) return pc.particles.s[2u * particle].xyz;
    uint point = lastPointStep(particle) / pc.every - (a - 1u);
    return pc.history.p[particle * pc.history.len + point % pc.history.len].xyz;
}

// Two vertices a segment, history.len segments a particle, as LINES.
void main() {
    uint len = pc.history.len;
    uint particle = uint(gl_VertexIndex) / (len * 2u);
    uint k = uint(gl_VertexIndex) % (len * 2u);
    uint segment = k / 2u; // 0 is the newest
    uint a = segment + (k & 1u); // this end's point along the trail
    // How much of the ring is this particle's own: the points taken since its trail last started
    // (a teleport) or the ring did, whichever is later, plus where it is now.
    uint start = max(floatBitsToUint(pc.particles.s[2u * particle + 1u].w), pc.history.start);
    uint phase = particle % pc.every;
    uint last = lastPointStep(particle);
    uint first = start + (phase + pc.every - start % pc.every) % pc.every;
    uint own = last >= first ? min((last - first) / pc.every + 1u, len) : 0u;
    if (particle >= pc.count || segment >= own) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        color = vec4(0.0);
        return;
    }

    gl_Position = project(trailPoint(particle, a), pc.eyeSign, pc.aspect, pc.halfIpd);
    // A segment across the wrap: put its older end on the newer end's side, past the edge.
    if ((k & 1u) == 1u) {
        float newer = project(trailPoint(particle, a - 1u), pc.eyeSign, pc.aspect, pc.halfIpd).x;
        if (gl_Position.x - newer > 1.0) gl_Position.x -= 2.0;
        else if (gl_Position.x - newer < -1.0) gl_Position.x += 2.0;
    }
    float fade = 1.0 - float(a) / float(len + 1u);
    color = vec4(vec3(0.25, 0.55, 1.0) * fade, pc.brightness * fade);
}
