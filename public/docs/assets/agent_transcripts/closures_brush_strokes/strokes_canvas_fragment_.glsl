#version 450
#include "closures/painting"

layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

void main() {
    vec2 size = 1.0 / fwidth(uv);
    vec2 p = (uv * 2.0 - 1.0) * vec2(size.x / size.y, 1.0);
    float pixel = 2.0 / size.y;

    vec3 c = vec3(0.0);
    float bare = 1.0; // how much of what is underneath still shows
    ivec2 at;
    for (int i = painting_last(p, 0.01, at); i >= 0 && bare > 0.004; i = painting_previous(p, 0.01, at)) {
        float d = painting_shape(i, p);
        float cover = smoothstep(pixel, -pixel, d);
        c += bare * cover * painting_shade(i, p);
        // thick paint: its edge shades what it lies on
        bare *= (1.0 - cover) * (1.0 - 0.5 * exp(-400.0 * max(d, 0.0)));
    }
    c += bare * vec3(0.01, 0.02, 0.06);
    color = vec4(1.0 - exp(-1.7 * c), 1.0);
}
