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
// Each particle's ring of past positions, after a header: the newest slot, how many are filled, the
// step it was built at and the ring's length.
layout(std430, buffer_reference) buffer History {
    uint head;
    uint filled;
    uint step;
    uint len;
    vec4 p[];
};

layout(push_constant) uniform P {
    Particles particles;
    History history;
    uint count;
    uint len;
    uint every;
} pc;

void main() {
    uint i = gl_GlobalInvocationID.x;
    // The step comes from the particles themselves: on card B, the step of the copy it was sent.
    uint step = pc.particles.step;
    // A point every `every` steps, strobed: particle i takes its point on the steps where
    // step % every == i % every, so the trails do not all move on the same frame. The slot comes
    // from the step, not from a read, so card B's rings match card A's exactly.
    uint point = step / pc.every;
    uint head = point % pc.len;
    if (i == 0u) {
        pc.history.head = head;
        pc.history.filled = min(point + 1u, pc.len);
        pc.history.step = step;
        pc.history.len = pc.len;
    }
    if (i >= pc.count || step % pc.every != i % pc.every) return;
    pc.history.p[i * pc.len + head] = vec4(pc.particles.s[2u * i].xyz, 1.0);
}
