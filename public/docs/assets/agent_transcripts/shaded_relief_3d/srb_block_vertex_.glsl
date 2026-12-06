#version 450
layout(location = 0) in vec3 pos;

layout(location = 0) out vec3 world;

layout(push_constant) uniform matrices {
    mat4 p;
    mat4 m;
    vec2 size; // the block's extent in x and z, grid units
    float base; // how far the floor sits below the sea
} pc;

void main() {
    gl_Position = pc.p * pc.m * vec4(pos, 1);
    world = pos;
}
