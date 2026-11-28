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
layout(location = 1) flat in int run;
layout(location = 2) in vec2 uv;
layout(location = 0) out vec4 outColor;
layout(set = 0, binding = 0) uniform sampler2DArray source;
layout(push_constant) uniform GaussianPush {
    BlurEntries entries; // padded rectangles and maximum sigma in font units, one per run
    vec4 pass; // source width/height, incremental sigma fraction, axis (0 horizontal, 1 vertical)
}
pc;
void main() {
    BlurEntry entry = pc.entries.item[run];
    bool horizontal = pc.pass.w < .5;
    float extent = horizontal ? entry.bounds.z - entry.bounds.x : entry.bounds.w - entry.bounds.y;
    // Source texels across this run's rectangle: each run has its own density and sigma.
    float pixels = horizontal ? pc.pass.x * (entry.rect.z - entry.rect.x) : pc.pass.y * (entry.rect.w - entry.rect.y);
    // Separable, normalized Gaussian. A small floor also prefilters downsampling.
    float sigma = max(entry.metrics.x * pc.pass.z * pixels / extent, .65);
    float cutoff = entry.metrics.z > 0 ? clamp(entry.metrics.z, 2, 6) : 4;
    int limit = entry.metrics.y > 0 ? clamp(int(entry.metrics.y), 4, 512) : 128;
    int radius = min(limit, int(ceil(cutoff * sigma)));
    // A tap budget changes sampling density, not the requested Gaussian width.
    float stride = max(1, cutoff * sigma / float(limit));
    vec2 texel = 1 / pc.pass.xy;
    vec2 stepUV = horizontal ? vec2(texel.x, 0) : vec2(0, texel.y);
    // Taps stay inside the run's own rectangle; its padding (at least cutoff x maximum sigma)
    // keeps the mask at zero there, so a neighbouring run never bleeds in.
    vec2 lo = entry.rect.xy + .5 * texel;
    vec2 hi = entry.rect.zw - .5 * texel;
    float page = entry.metrics.w;
    float sum = 0, weight = 0;
    for (int k = -radius; k <= radius; k++) {
        float offset = float(k) * stride;
        float w = exp(-.5 * offset * offset / (sigma * sigma));
        sum += texture(source, vec3(clamp(uv + stepUV * offset, lo, hi), page)).r * w;
        weight += w;
    }
    outColor = vec4(sum / max(weight, 1e-8));
}
