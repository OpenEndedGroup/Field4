#version 450
layout (location = 0) in vec3 pos;
layout (location = 0) out vec2 tc;

layout(push_constant) uniform Push {
    vec4 shape;
} pc;

void main()
{
    // the target's +y is up; flip so its top edge is at the top of the window
    // and widen x by the window's aspect so the square domain stays square, centred
    tc = vec2(pos.x * pc.shape.x, -pos.y) * 0.5 + 0.5;
    gl_Position = vec4(pos.xy, 0, 1);
}
