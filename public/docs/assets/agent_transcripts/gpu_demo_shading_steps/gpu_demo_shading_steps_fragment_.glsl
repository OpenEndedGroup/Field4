#version 450
layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye;
    float step;
    float bumps;
} pc;

layout(location = 0) in vec3 fpos;
layout(location = 1) in vec3 fnor;
layout(location = 2) in vec2 fuv;
layout(location = 3) in vec3 gouraud;
layout(location = 4) flat in float fwhich;
layout(location = 0) out vec4 outColor;

const float PI = 3.14159265;
vec3 light = normalize(vec3(-0.5, 0.7, 0.6));
vec3 albedo = vec3(0.45, 0.16, 0.04);

// A procedural relief, raised rings around the tube, and its slope in u and v.
vec2 bumpSlope(vec2 uv) {
    float a = uv.x * 2.0 * PI * 24.0;
    float b = uv.y * 2.0 * PI * 8.0;
    return vec2(cos(a) * sin(b) * 24.0, sin(a) * cos(b) * 8.0) * pc.bumps;
}

// What the mirror of step 6 sees: a sky over a dark floor, with one bright window.
vec3 environment(vec3 r) {
    vec3 sky = mix(vec3(0.03, 0.02, 0.02), vec3(0.45, 0.6, 0.8), smoothstep(-0.3, 0.5, r.y));
    return sky + vec3(3.0) * smoothstep(0.93, 0.97, dot(r, normalize(vec3(-0.6, 0.6, 0.5))));
}

void main() {
    float which = fwhich;
    vec3 v = normalize(pc.eye.xyz - fpos);
    vec3 n = normalize(fnor);

    // 1. Points: only the vertices, as dots.
    if (which < 1.5) {
        vec2 g = fuv * vec2(32.0, 16.0);
        if (length((fract(g + 0.5) - 0.5) / fwidth(g)) > 2.5) discard;
        outColor = vec4(albedo, 1.0);
        return;
    }
    // 2. Flat: one normal per triangle, from the triangle's own slope on screen.
    if (which < 2.5) {
        vec3 flatN = normalize(cross(dFdx(fpos), dFdy(fpos)));
        if (dot(flatN, v) < 0.0) flatN = -flatN;
        outColor = vec4(albedo * (0.1 + max(dot(flatN, light), 0.0)), 1.0);
        return;
    }
    // 3. Gouraud: lighting worked out at the vertices and blended across each triangle, so the
    // highlight is smeared and the facets still show in it.
    if (which < 3.5) {
        outColor = vec4(gouraud, 1.0);
        return;
    }
    // 5 and 6 tilt the normal by the relief, along the torus's own u and v directions.
    if (which > 4.5) {
        float u = fuv.x * 2.0 * PI;
        float w = fuv.y * 2.0 * PI;
        vec3 tu = vec3(-sin(u), 0.0, cos(u));
        vec3 tv = vec3(-sin(w) * cos(u), cos(w), -sin(w) * sin(u));
        vec2 s = bumpSlope(fuv) * 0.01;
        n = normalize(n - s.x * tu - s.y * tv);
    }
    // 4. Phong: the same lighting worked out per pixel, so the highlight is round and tight.
    vec3 h = normalize(light + v);
    vec3 colour = albedo * (0.1 + max(dot(n, light), 0.0)) + vec3(pow(max(dot(n, h), 0.0), 60.0));
    // 6. Reflection: a mirror term, strongest at grazing angles (Fresnel).
    if (which > 5.5) {
        float fresnel = 0.08 + 0.92 * pow(1.0 - max(dot(n, v), 0.0), 5.0);
        colour = mix(colour, environment(reflect(-v, n)), fresnel + 0.25);
    }
    outColor = vec4(colour, 1.0);
}
