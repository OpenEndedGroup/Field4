#version 450
#extension GL_EXT_buffer_reference : require

struct FLineVertex {
    vec4 position; // w: thickness in pixels, negative on the first vertex of a line
    vec4 color;
};
layout(std430, buffer_reference, buffer_reference_align = 16) readonly buffer FLineVertices {
    FLineVertex v[];
};
layout(push_constant) uniform Push {
    FLineVertices vertices;
    uint count;
    vec4 view;
    vec2 viewport;
} pc;

layout(location = 0) out vec4 color;
layout(location = 1) out vec2 local; // pixels along the segment, and across it
layout(location = 2) flat out vec2 lengthRadius;

const vec2 corners[6] = vec2[6](vec2(0, 0), vec2(1, 0), vec2(1, 1), vec2(0, 0), vec2(1, 1), vec2(0, 1));

vec2 toPixels(vec2 p) {
    return (p - pc.view.xy) / pc.view.zw * pc.viewport;
}

void main() {
    uint s = uint(gl_VertexIndex) / 6u;
    vec2 corner = corners[gl_VertexIndex % 6];
    gl_Position = vec4(0, 0, 2, 1); // out of sight
    if (s + 1u >= pc.count) return;
    FLineVertex a = pc.vertices.v[s];
    FLineVertex b = pc.vertices.v[s + 1u];
    if (b.position.w < 0.0) return; // b starts another line

    vec2 from = toPixels(a.position.xy);
    vec2 along = toPixels(b.position.xy) - from;
    float len = length(along);
    along = len > 1e-6 ? along / len : vec2(1, 0);
    float radius = 0.5 * abs(a.position.w);
    local = vec2(mix(-radius - 1.0, len + radius + 1.0, corner.x), mix(-radius - 1.0, radius + 1.0, corner.y));
    vec2 pixel = from + along * local.x + vec2(-along.y, along.x) * local.y;
    gl_Position = vec4(pixel.x / pc.viewport.x * 2.0 - 1.0, 1.0 - pixel.y / pc.viewport.y * 2.0, 0.0, 1.0);
    color = a.color;
    lengthRadius = vec2(len, radius);
}
