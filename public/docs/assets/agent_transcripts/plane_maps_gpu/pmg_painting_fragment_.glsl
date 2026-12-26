#version 450
#include "maps/warp"

layout(set = 0, binding = 0) uniform sampler2D photo;
layout(push_constant) uniform Push {
    vec4 view;
} pc;
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

void main() {
    // where this pixel is on the plane, and how far it is to the next one across and down
    vec2 p = pc.view.xy + vec2(uv.x, 1.0 - uv.y) * pc.view.zw;
    mat2 d = mat2(dFdx(p), dFdy(p));

    // run the map backwards: p becomes the place the paint came from, and d the size of the pixel there
    vec4 ink = warp_ink(p, d);

    vec2 size = vec2(textureSize(photo, 0));
    vec3 paint = textureGrad(photo, p / size, d[0] / size, d[1] / size).rgb;

    // the edge of the painting, one pixel soft
    vec2 pixel = vec2(length(vec2(d[0].x, d[1].x)), length(vec2(d[0].y, d[1].y)));
    vec2 inside = clamp(0.5 - (abs(p - size / 2.0) - size / 2.0) / pixel, 0.0, 1.0);
    vec3 paper = vec3(0.86, 0.80, 0.68);
    vec3 c = mix(paper, paint, inside.x * inside.y);

    // ink colours are as they look on the screen, and a shader mixes light
    vec3 wet = pow(ink.rgb / max(ink.a, 1e-4), vec3(2.2));
    color = vec4(mix(c, wet, ink.a), 1.0);
}
