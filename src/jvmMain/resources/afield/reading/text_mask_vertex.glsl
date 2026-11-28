#version 450
#extension GL_EXT_buffer_reference : require
#extension GL_EXT_multiview : require
layout(std430, buffer_reference, buffer_reference_align = 4) readonly buffer SlugData {
    uint words[]; // immutable Slug header, curve and band atlas in 32-bit words
};
struct BlurEntry {
    SlugData slug; // run-local outline atlas address
    vec4 bounds;   // padded min XY / max XY in font units, mapped exactly onto rect
    vec4 metrics;  // maximum sigma in font units, tap radius limit, sigma cutoff, atlas page
    vec4 rect;     // normalized atlas rectangle, identical in every level
};
layout(std430, buffer_reference) readonly buffer BlurEntries {
    BlurEntry item[]; // one immutable 64-byte entry per blurred run
};
layout(push_constant) uniform MaskPush {
    BlurEntries entries; // every blurred run; one instance draws one run's rectangle
}
pc;
layout(location = 0) out vec2 emCoord;
layout(location = 1) flat out int run;
layout(location = 2) out vec2 atlasUV;
const vec2 corners[6] =
    vec2[6](vec2(0, 0), vec2(1, 0), vec2(1, 1), vec2(0, 0), vec2(1, 1), vec2(0, 1));
void main() {
    run = gl_InstanceIndex;
    BlurEntry entry = pc.entries.item[run];
    vec2 corner = corners[gl_VertexIndex % 6];
    emCoord = mix(entry.bounds.xy, entry.bounds.zw, corner);
    atlasUV = mix(entry.rect.xy, entry.rect.zw, corner);
    // Field's targets use a y-up viewport: texel row 0 (atlas V = 0) is NDC y = +1, as in
    // fullscreen_vertex. Each multiview layer is one page: other pages' runs collapse to a point
    // outside the viewport.
    bool here = int(entry.metrics.w + .5) == gl_ViewIndex;
    gl_Position = here ? vec4(atlasUV.x * 2 - 1, 1 - atlasUV.y * 2, 0, 1) : vec4(2, 2, 0, 1);
}
