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
// Analytic Slug core: Copyright (c) 2026 AlphaPixel LLC. See LICENSE-slughorn.
layout(push_constant) uniform MaskPush {
    BlurEntries entries; // immutable glyph data; preparation never uses an eye or head pose
}
pc;
layout(location = 1) flat in int layer; // the run drawn by this instance, not an array layer
vec4 data4(uint at) {
    return uintBitsToFloat(uvec4(
        pc.entries.item[layer].slug.words[at], pc.entries.item[layer].slug.words[at + 1],
        pc.entries.item[layer].slug.words[at + 2], pc.entries.item[layer].slug.words[at + 3]));
}
layout(location = 0) in vec2 emCoord;
layout(location = 0) out vec4 fragColor;
#define TEX_WIDTH 9
#define SLUG_INDIRECTION_SIZE 32
uvec4 bandFetch(ivec2 xy) {
    uint i = pc.entries.item[layer].slug.words[7] + uint(xy.y * 512 + xy.x);
    uint pair = pc.entries.item[layer].slug.words[i];
    return uvec4(pair & 65535u, pair >> 16u, 0u, 0u);
}
vec4 curveFetch(ivec2 xy) {
    uint i = pc.entries.item[layer].slug.words[6] + 4u * uint(xy.y * 512 + xy.x);
    return data4(i);
}
// SLUG_COVERAGE

void main() {
    ivec2 loc = ivec2(pc.entries.item[layer].slug.words[16], pc.entries.item[layer].slug.words[17]);
    ivec2 bands =
        ivec2(pc.entries.item[layer].slug.words[18], pc.entries.item[layer].slug.words[19]);
    float coverage = slug_Render(emCoord, data4(12u), loc, bands);
    fragColor = vec4(coverage); // R16F: linear coverage, no colour conversion or opacity baked in
}
