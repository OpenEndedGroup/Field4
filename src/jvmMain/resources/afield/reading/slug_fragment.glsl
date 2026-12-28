#version 450
#extension GL_EXT_buffer_reference : require
// Adapted Slug core: Copyright (c) 2026 AlphaPixel LLC. See LICENSE-slughorn.
layout(std430, buffer_reference, buffer_reference_align = 4) readonly buffer SlugData {
    uint words[]; // immutable Slug header, curve and band atlas in 32-bit words
};
layout(push_constant) uniform SlugPC {
    mat4 model; // word plane to world (the vertex stage applies the current eye VP)
    SlugData slugData; // immutable word-outline atlas
    vec2 viewport; // dimensions of this eye
    vec4 tint; // x: palette position (DiagramPalette, 1 = neutral); w: score-driven opacity
    vec4 clipPlane; // world-space backdrop plane, shared with the vertex stage
} pc;
vec4 data4(uint at) {
    return uintBitsToFloat(uvec4(pc.slugData.words[at], pc.slugData.words[at+1],
    pc.slugData.words[at+2], pc.slugData.words[at+3]));
}
layout(location=0) in vec2 emCoord;
layout(location=0) out vec4 fragColor;
#define TEX_WIDTH 9
#define SLUG_INDIRECTION_SIZE 32
uvec4 bandFetch(ivec2 xy) {
    uint i = pc.slugData.words[7] + uint(xy.y * 512 + xy.x);
    uint pair = pc.slugData.words[i];
    return uvec4(pair & 65535u, pair >> 16u, 0u, 0u);
}
vec4 curveFetch(ivec2 xy) {
    uint i = pc.slugData.words[6] + 4u * uint(xy.y * 512 + xy.x);
    return data4(i);
}
// SLUG_COVERAGE

// The fill colour. Replace it with any procedural fill; coverage is computed independently of it.
vec3 shade(vec2 q) {
    // White ink; glyph coverage and score-driven opacity remain independent.
    return vec3(1.0);
}
layout(location=1) in float backdropDistance;
void main() {
    if(backdropDistance<0)discard;
    ivec2 loc = ivec2(pc.slugData.words[16], pc.slugData.words[17]);
    ivec2 bandMax = ivec2(pc.slugData.words[18], pc.slugData.words[19]);
    float coverage = slug_Render(emCoord, data4(12u), loc, bandMax);
    if (coverage <= 0.0) discard;
    // Straight alpha; use a source-alpha blending pipeline. Convert explicitly for
    // premultiplied-alpha targets. Neither atlas data nor coverage are sRGB colors.
    // Premultiplied additive light (ONE/ONE): alpha carries light times the palette position in tint.x.
    float light = coverage * pc.tint.a;
    fragColor = vec4(shade(emCoord) * light, light * pc.tint.x);
}
