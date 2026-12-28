#version 450
#extension GL_EXT_buffer_reference : require
// Adapted Slug core: Copyright (c) 2026 AlphaPixel LLC. See LICENSE-slughorn.
layout(std430, buffer_reference, buffer_reference_align = 4) readonly buffer SlugData { uint words[]; };
layout(push_constant) uniform SlugPC {
    mat4 mvp;
    SlugData slugData;
    vec2 viewport;
    vec4 tint;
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
vec3 shade(vec2 q) { return pc.tint.rgb * (0.7 + 0.3*cos(vec3(0,2,4)+q.x*4.0+q.y*3.0)); }
void main() {
    ivec2 loc = ivec2(pc.slugData.words[16], pc.slugData.words[17]);
    ivec2 bandMax = ivec2(pc.slugData.words[18], pc.slugData.words[19]);
    float coverage = slug_Render(emCoord, data4(12u), loc, bandMax);
    if (coverage <= 0.0) discard;
    // Straight alpha; use a source-alpha blending pipeline. Convert explicitly for
    // premultiplied-alpha targets. Neither atlas data nor coverage are sRGB colors.
    fragColor = vec4(shade(emCoord), coverage * pc.tint.a);
}
