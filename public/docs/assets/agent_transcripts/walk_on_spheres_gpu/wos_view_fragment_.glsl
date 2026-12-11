#version 450
layout(location = 0) in vec2 tc;
layout(location = 0) out vec4 outColor;

layout(set = 0, binding = 0) uniform sampler2D wosResult;

vec3 diverging(float u) {
    vec3 cold = vec3(0.13, 0.35, 0.75);
    vec3 hot = vec3(0.80, 0.20, 0.15);
    return u < 0.0 ? mix(vec3(0.97), cold, -u) : mix(vec3(0.97), hot, u);
}

void main() {
    if (any(lessThan(tc, vec2(0.0))) || any(greaterThan(tc, vec2(1.0)))) {
        outColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec4 s = texture(wosResult, tc);
    if (s.a <= 0.0) {
        outColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    // a strip along the bottom: walks per pixel so far, on a log scale, full at 1024
    if (tc.y > 0.985) {
        float filled = log2(s.a + 1.0) / 10.0;
        outColor = vec4(tc.x < filled ? vec3(0.15) : vec3(0.85), 1.0);
        return;
    }
    float u = s.r / s.a;
    vec3 c = diverging(clamp(u, -1.0, 1.0));
    float band = abs(fract(u * 10.0 + 0.5) - 0.5) / max(fwidth(u * 10.0), 1e-4);
    c *= mix(0.6, 1.0, clamp(band, 0.0, 1.0));
    outColor = vec4(c, 1.0);
}
