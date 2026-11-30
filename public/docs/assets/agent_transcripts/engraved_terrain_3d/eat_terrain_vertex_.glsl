#version 450
layout(location = 0) in vec3 pos; // plate x, height (up), plate y
layout(location = 1) in vec4 col; // the ground's washed and lit colour, 0..1

layout(location = 0) out vec4 fcol;

// The shared camera, supplied by the box through `m.p` and `m.m`
layout(push_constant) uniform matrices {
    mat4 p;
    mat4 m;
} pc;

void main() {
    gl_Position = pc.p * pc.m * vec4(pos, 1);
    fcol = col;
}
