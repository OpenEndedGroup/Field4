#version 450
#include "maps/into"

layout(push_constant) uniform Push {
    vec4 view;
    vec4 ruling; // pattern, gap, width, and how far the lines have moved, in gaps
} pc;
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

void main() {
    // where this pixel is on the plane, and how far it is to the next one across and down
    vec2 p = pc.view.xy + vec2(uv.x, 1.0 - uv.y) * pc.view.zw;
    mat2 d = mat2(dFdx(p), dFdy(p));
    float pixel = abs(determinant(d));
    vec3 paper = vec3(0.004, 0.004, 0.007);
    color = vec4(paper, 1.0);

    // back to where the light came from, on the sheet of even lines
    if (!into_pull(p, d)) return;

    // u counts lines, and across is how it grows from place to place
    float gap = pc.ruling.y;
    vec2 q = p - vec2(192.0, 226.0);
    float r = max(length(q), 1e-3);
    vec2 across = vec2(0.0, 1.0) / gap;
    float u = p.y / gap;
    if (pc.ruling.x > 0.5) {
        across = q / (r * gap);
        u = r / gap;
    }
    if (pc.ruling.x > 1.5) {
        across -= vec2(-q.y, q.x) / (6.2831853 * r * r);
        u -= atan(q.y, q.x) / 6.2831853;
    }
    u -= pc.ruling.w;

    // A pixel holds this many times the paper it would have without the map, and so this many times the ink.
    float crowd = abs(determinant(d)) / pixel;
    float ink = pc.ruling.z / gap * crowd;

    // How much of the pixel is under a line, when lines are `wide` pixels apart and `ink` of that is covered.
    float wide = 1.0 / max(length(across * d), 1e-6);
    float from = abs(fract(u + 0.5) - 0.5) * wide;
    float half_ = 0.5 * min(ink, 1.0) * wide;
    float cover = clamp(min(from + 0.5, half_) - max(from - 0.5, -half_), 0.0, 1.0);
    // too close together to see one by one
    cover = mix(min(ink, 1.0), cover, smoothstep(1.0, 2.5, wide));
    color = vec4(mix(paper, vec3(1.0, 0.88, 0.70), cover), 1.0);
}
