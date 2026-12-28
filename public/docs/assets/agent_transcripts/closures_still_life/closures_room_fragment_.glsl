#version 450
#include "closures/garden"
#include "closures/table"

layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

const float WALL = 1.6; // the wall is the plane y = WALL
const vec3 PICTURE = vec3(0.0, WALL, 2.1); // the painting's middle, 2 across
const vec3 WINDOW = vec3(-0.62, -0.52, 0.72); // towards the light

// Every closure of the garden near p, first to last, each one with a soft shadow on what is under it.
vec3 painting(vec2 p, float pixel) {
    vec3 c = mix(vec3(0.80, 0.70, 0.52), vec3(0.58, 0.52, 0.42), smoothstep(0.2, 1.3, length(p)));
    ivec2 at;
    for (int i = garden_first(p, 0.06, at); i >= 0; i = garden_next(p, 0.06, at)) {
        float d = garden_shape(i, p);
        c *= 1.0 - 0.45 * exp(-70.0 * max(d, 0.0));
        c = mix(c, garden_shade(i, p), smoothstep(pixel, -pixel, d) * garden_opacity(i));
    }
    return c;
}

vec3 normalAt(int i, vec3 p) {
    vec2 k = vec2(1.0, -1.0) * 6e-4;
    return normalize(k.xyy * table_shape(i, p + k.xyy) + k.yyx * table_shape(i, p + k.yyx) +
    k.yxy * table_shape(i, p + k.yxy) + k.xxx * table_shape(i, p + k.xxx));
}

float lit(vec3 from, vec3 towards, float limit) {
    int found[32];
    int count = table_along(from, towards, 0.1, found);
    float open = 1.0;
    float t = 0.015;
    int i;
    for (int n = 0; n < 40 && t < limit; n++) {
        float d = table_nearest(from + towards * t, found, count, i);
        open = min(open, 9.0 * d / t);
        if (open < 0.01) return 0.0;
        t += clamp(d, 0.012, 0.25);
    }
    return clamp(open, 0.0, 1.0);
}

float corners(vec3 p, vec3 n) {
    int found[32];
    int count = table_along(p, n, 0.2, found);
    float o = 0.0, w = 1.0;
    int i;
    for (int s = 1; s <= 4; s++) {
        float h = 0.05 * float(s);
        o += w * (h - table_nearest(p + n * h, found, count, i));
        w *= 0.6;
    }
    return clamp(1.0 - 2.2 * o, 0.0, 1.0);
}

void main() {
    vec2 size = 1.0 / fwidth(uv); // the window in pixels
    vec2 s = (uv * 2.0 - 1.0) * vec2(size.x / size.y, 1.0);

    vec3 eye = vec3(0.55, -5.2, 2.0), at = vec3(0.0, 0.5, 1.45);
    vec3 forward = normalize(at - eye);
    vec3 right = normalize(cross(forward, vec3(0.0, 0.0, 1.0)));
    vec3 ray = normalize(forward * 3.2 + right * s.x + cross(right, forward) * s.y);

    // keep the drawings this ray can meet, then walk to the nearest of them, or to the wall
    int found[32];
    int count = table_along(eye, ray, 0.0, found);
    float wall = (WALL - eye.y) / ray.y;
    float t = 1.5;
    int which = -1;
    bool hit = false;
    for (int n = 0; n < 140 && t < wall; n++) {
        float d = table_nearest(eye + ray * t, found, count, which);
        if (d < 0.0006 * t) {
            hit = true;
            break;
        }
        t += d;
    }
    if (!hit) t = wall;
    vec3 p = eye + ray * t;
    vec3 n = hit ? normalAt(which, p) : vec3(0.0, -1.0, 0.0);

    vec3 base;
    float gloss = 0.0;
    if (hit) {
        base = table_shade(which, p);
        gloss = p.z > 0.002 ? 0.35 : 0.0;
    }
    else {
        vec2 q = p.xz - PICTURE.xz;
        base = max(abs(q.x), abs(q.y)) < 1.0 ? painting(q, 1.2 * t / (3.2 * size.y)) : vec3(0.13, 0.20, 0.17);
    }

    vec3 l = normalize(WINDOW);
    vec3 candle = vec3(1.05, 0.15, 1.42) - p;
    float shadow = lit(p + n * 0.004, l, 4.0);
    float ao = corners(p, n);
    vec3 light = vec3(1.9, 1.7, 1.4) * max(dot(n, l), 0.0) * shadow;
    light += vec3(0.16, 0.20, 0.30) * (0.6 + 0.4 * n.z) * ao;
    light += vec3(0.55, 0.22, 0.05) * max(dot(n, normalize(candle)) * 0.5 + 0.5, 0.0) / (0.35 + 3.0 * dot(candle, candle)) * ao;
    vec3 c = base * light;
    c += gloss * shadow * vec3(1.0, 0.92, 0.8) * pow(max(dot(n, normalize(l - ray)), 0.0), 70.0);
    if (max(base.r, base.g) > 1.5) c = base * 0.35; // the flame gives its own light

    c *= 1.0 - 0.28 * dot(s, s) / 4.0;
    color = vec4(1.0 - exp(-1.25 * c), 1.0);
}
