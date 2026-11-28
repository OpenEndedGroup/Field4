#version 450
#extension GL_EXT_buffer_reference : require
#extension GL_EXT_multiview : require
// VIEWS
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
struct BlurLabel {
    mat4 model;  // the exact current text-local to world transform, shared by both eyes
    vec4 tint;   // white ink and live opacity, including the sharp/cache transition weight
    vec4 levels; // lower/upper cached levels, variance interpolation, entry index
};
layout(std430, buffer_reference) readonly buffer BlurLabels {
    BlurLabel item[]; // this frame's blurred labels, one instance each
};
layout(push_constant) uniform LocalBlurPush {
    BlurLabels labels;   // per-frame label records
    BlurEntries entries; // immutable atlas entries
    vec4 clipPlane;      // world-space backdrop plane; zero keeps everything
}
pc;
layout(location = 0) out vec2 uv;
layout(location = 1) out float backdropDistance;
layout(location = 2) flat out vec4 levels; // lower/upper level, interpolation, atlas page
layout(location = 3) flat out vec4 tint;
const vec2 corners[6] =
    vec2[6](vec2(0, 0), vec2(1, 0), vec2(1, 1), vec2(0, 0), vec2(1, 1), vec2(0, 1));
void main() {
    BlurLabel label = pc.labels.item[gl_InstanceIndex];
    BlurEntry entry = pc.entries.item[int(label.levels.w + .5)];
    vec2 corner = corners[gl_VertexIndex % 6];
    uv = mix(entry.rect.xy, entry.rect.zw, corner);
    vec4 world = label.model * vec4(mix(entry.bounds.xy, entry.bounds.zw, corner), 0, 1);
    backdropDistance = dot(pc.clipPlane, world);
    levels = vec4(label.levels.xyz, entry.metrics.w);
    tint = label.tint;
    gl_Position = (gl_ViewIndex == 0 ? stereoVpL : stereoVpR) * world;
}
