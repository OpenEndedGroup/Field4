#version 450
layout(location = 0) in vec3 pos;
layout(location = 1) in vec3 nor;
layout(location = 2) in vec2 uv;

layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye; // the camera's position, xyz
    float stage; // 0 the three stages side by side; 1 base coat; 2 with flakes; 3 with clear coat
    float flakeSize; // flakes per unit of uv, across the tube
    float sparkle; // how bright the flakes glint
    float coat; // clear-coat strength
} pc;

layout(location = 0) out vec3 fpos;
layout(location = 1) out vec3 fnor;
layout(location = 2) out vec2 fuv;

void main() {
    fpos = pos;
    fnor = nor;
    fuv = uv;
    gl_Position = pc.p * pc.m * vec4(pos, 1.0);
}
