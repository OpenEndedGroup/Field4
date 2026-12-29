#version 450
#include "maps/bend"

layout(set = 0, binding = 0) uniform sampler2D photo;
layout(push_constant) uniform Push {
    vec4 view;
} pc;
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

const vec2 size = vec2(544.0, 640.0);

void main() {
    // where this pixel is on the plane, and how far it is to the next one across and down
    vec2 p = pc.view.xy + vec2(uv.x, 1.0 - uv.y) * pc.view.zw;
    mat2 d = mat2(dFdx(p), dFdy(p));
    color = vec4(0.62, 0.55, 0.44, 1.0);

    // find the triangle that has come to lie here, and go back to where it was
    if (!bend_pull(p, d)) return;

    vec3 paint = textureGrad(photo, p / size, d[0] / size, d[1] / size).rgb;

    // the edge of the sheet, one pixel soft
    vec2 pixel = vec2(length(vec2(d[0].x, d[1].x)), length(vec2(d[0].y, d[1].y)));
    vec2 inside = clamp(0.5 - (abs(p - size / 2.0) - size / 2.0) / pixel, 0.0, 1.0);
    color.rgb = mix(color.rgb, paint, inside.x * inside.y);
}
