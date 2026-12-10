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

layout(push_constant) uniform P {
    Particles particles;
    float pointSize; // in pixels
    float brightness;
    float eyeSign;
    float aspect;
    float halfIpd;
} pc;
layout(location = 0) out vec4 color;

// project(p, eyeSign, aspect, halfIpd), from the `camera` property of the box named "eyes"
#include "eyes.camera"

// One point a particle, coloured by its speed.
void main() {
    uint i = uint(gl_VertexIndex);
    vec3 p = pc.particles.s[2u * i].xyz;
    vec3 v = p - pc.particles.s[2u * i + 1u].xyz;
    gl_Position = project(p, pc.eyeSign, pc.aspect, pc.halfIpd);
    gl_PointSize = pc.pointSize;
    float speed = clamp(length(v) * 60.0, 0.0, 1.0);
    color = vec4(mix(vec3(1.0, 0.85, 0.6), vec3(1.0, 0.4, 0.2), speed), pc.brightness);
}
