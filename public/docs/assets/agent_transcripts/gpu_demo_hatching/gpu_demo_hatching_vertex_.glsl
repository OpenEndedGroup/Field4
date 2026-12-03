#version 450
layout(location = 0) in vec3 pos;
layout(location = 1) in vec3 nor;
layout(location = 2) in vec2 uv;

layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    float spacing; // stroke rows per unit of uv
    float strokeWidth; // stroke width in window pixels
    float lightAngle; // the light's direction around the vertical, radians
    float gamma; // tone curve: above 1 darkens the midtones
} pc;

layout(location = 0) out vec3 fnor;
layout(location = 1) out vec2 fuv;

void main() {
    fnor = nor;
    fuv = uv;
    gl_Position = pc.p * pc.m * vec4(pos, 1.0);
}
