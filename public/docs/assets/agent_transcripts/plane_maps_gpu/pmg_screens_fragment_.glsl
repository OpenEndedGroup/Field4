#version 450
#include "maps/spiral"

layout(set = 0, binding = 0) uniform sampler2D screen;
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

void main() {
    // 0 in the middle of the window and 1 at its top edge, y up
    vec2 p = (uv * 2.0 - 1.0) * vec2(dFdy(uv.y) / dFdx(uv.x), 1.0);
    mat2 d = mat2(dFdx(p), dFdy(p));
    if (!spiral_pull(p, d)) discard;

    // The screen is 8 across and 6 high. The film is minified more and more towards the middle, and the
    // slope says by how much, even across the edge of a screen, where the map jumps.
    vec2 scale = vec2(0.375, 0.5);
    color = textureGrad(screen, p * scale + 0.5, d[0] * scale, d[1] * scale);
}
