#version 450
// Hölder dither, after Ergun Akleman, arXiv:2611.39169 (CC-BY-4.0).
layout(set = 0, binding = 0) uniform sampler2D photo;

layout(push_constant) uniform Push {
    float power; // Hölder exponent p: high draws crossing lines, low leaves dots
    float pencils; // number of pencils, 1..4
    float angle; // the first pencil's line direction, radians
    float spacing; // distance between lines, window pixels
    float follow; // 1: pencils turn to follow the picture's edges (paper Sec. 4.1)
    float colour; // 1: dither red, green and blue separately; 0: grey
} pc;

layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 outColor;

const float PI = 3.14159265;

// M(t): 0 on a line, 1 halfway between two (Eq. 3).
float triangleWave(float t) {
    return 2.0 * abs(t - floor(t + 0.5));
}

// The photograph at a window position, the image's top row at the top of the window. The texture
// reads back linear; ^(1/2.2) returns it to the file's tones and ^0.6 lifts this dark render, as the
// CPU examples do.
vec3 photoAt(vec2 at) {
    return pow(texture(photo, vec2(at.x, 1.0 - at.y)).rgb, vec3(0.6 / 2.2));
}

// g(x) = H_p(g_0 .. g_n-1) for n pencils whose first normal points along `normal` (Eq. 2).
float dither(vec2 x, float normal, int n, float p) {
    float sum = 0.0;
    float logSum = 0.0;
    for (int i = 0; i < n; i++) {
        float a = normal + float(i) * PI / float(n);
        float g = triangleWave(dot(vec2(cos(a), sin(a)), x) / pc.spacing);
        // For p <= 0 a pencil's line forces the mean to 0: its lines stay white.
        if (p <= 0.0 && g <= 1e-4) return 0.0;
        sum += pow(g, p);
        logSum += log(max(g, 1e-6));
    }
    if (abs(p) < 1e-3) return exp(logSum / float(n));
    return pow(sum / float(n), 1.0 / p);
}

void main() {
    int n = clamp(int(pc.pencils + 0.5), 1, 4);
    vec3 c = photoAt(uv);

    // Pencils turned to the strongest edge: of 8 directions over 0..π, the one whose contrast
    // s(x - 0.1 R v) - s(x + R v) is largest, R = 6 window pixels.
    float normal = pc.angle + PI / 2.0;
    if (pc.follow > 0.5) {
        vec2 pixel = vec2(dFdx(uv.x), dFdy(uv.y));
        float best = -1.0;
        for (int k = 0; k < 8; k++) {
            float a = float(k) * PI / 8.0;
            vec2 v = vec2(cos(a), -sin(a)) * pixel * 6.0;
            vec3 near = photoAt(uv - 0.1 * v);
            vec3 far = photoAt(uv + v);
            float contrast = abs(dot(near - far, vec3(1.0 / 3.0)));
            if (contrast > best) {
                best = contrast;
                normal = a;
            }
        }
    }

    // White where the image is brighter than g (Eq. 1). Colour samples g a third of a spacing
    // further on for green and two thirds for blue, so the channels' lines interleave.
    vec2 x = gl_FragCoord.xy;
    if (pc.colour > 0.5) {
        vec3 o = vec3(0.0, 1.0, 2.0) * pc.spacing / 3.0;
        outColor = vec4(
        step(dither(x + o.r, normal, n, pc.power), c.r - 1e-4),
        step(dither(x + o.g, normal, n, pc.power), c.g - 1e-4),
        step(dither(x + o.b, normal, n, pc.power), c.b - 1e-4),
        1.0);
    }
    else {
        float grey = dot(c, vec3(0.33, 0.33, 0.34));
        outColor = vec4(vec3(step(dither(x, normal, n, pc.power), grey - 1e-4)), 1.0);
    }
}
