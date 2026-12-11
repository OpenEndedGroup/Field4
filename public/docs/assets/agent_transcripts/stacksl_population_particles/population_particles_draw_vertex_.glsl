#version 450
#extension GL_EXT_buffer_reference : require
layout(std430, buffer_reference) buffer Vec4s {
    vec4 a[];
};
layout(push_constant) uniform Draw {
    Vec4s particles;
    Vec4s colors;
    float aspectRatio;
    float pointSize;
    float offset; // where this copy sits, left or right
} pc;
layout(location = 0) out vec4 color;

// One point per particle: a single vertex reads its position once, so a particle that wraps
// round the edge while the compute pass runs cannot stretch across the window.
void main() {
    uint i = gl_VertexIndex;
    vec2 p = pc.particles.a[i].xy * 0.92;
    gl_Position = vec4(p.x / pc.aspectRatio + pc.offset, p.y, 0.0, 1.0);
    gl_PointSize = pc.pointSize;
    color = vec4(pc.colors.a[i].rgb, 0.5);
}
