#version 450
layout (location = 0) in vec3 pos;
layout (location = 0) out vec2 domain;

layout(push_constant) uniform Push {
    vec4 state;
    vec4 disk;
} pc;

void main()
{
    // the target spans the square [-1, 1]^2 the boundary is described in
    domain = pos.xy;
    gl_Position = vec4(pos.xy, 0, 1);
}
