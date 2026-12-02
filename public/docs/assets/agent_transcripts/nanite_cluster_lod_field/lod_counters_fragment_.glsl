#version 450
#extension GL_EXT_buffer_reference : require

// one glyph per character: a 3 x 5 bitmap, top row in bits 14..12
layout(std430, buffer_reference) readonly buffer text {
    uint g[];
};

layout(push_constant) uniform pcs {
    vec4 viewport; // width, height, columns, rows
    text text;
} pc;

layout(location = 0) out vec4 color;

void main() {
    float px = max(2.0, floor(pc.viewport.y / 270.0)); // font pixel size: 4 at 1080 lines
    vec2 cell = vec2(4.0, 7.0) * px; // 3 x 5 glyph plus spacing
    int columns = int(pc.viewport.z);
    int rows = int(pc.viewport.w);
    vec2 p = gl_FragCoord.xy - vec2(6.0 * px); // top-left corner, a margin in
    vec2 size = vec2(columns, rows) * cell;
    if (any(lessThan(p, vec2(-2.0 * px))) || any(greaterThan(p, size + vec2(px)))) discard;
    vec4 background = vec4(0.0, 0.0, 0.0, 0.6);
    ivec2 c = ivec2(floor(p / cell));
    ivec2 g = ivec2(floor((p - vec2(c) * cell) / px));
    if (c.x < 0 || c.y < 0 || c.x >= columns || c.y >= rows || g.x > 2 || g.y > 4) {
        color = background;
        return;
    }
    uint bits = pc.text.g[c.y * columns + c.x];
    bool on = ((bits >> uint(14 - (g.y * 3 + g.x))) & 1u) == 1u;
    color = on ? vec4(1.0, 1.0, 0.92, 1.0) : background;
}
