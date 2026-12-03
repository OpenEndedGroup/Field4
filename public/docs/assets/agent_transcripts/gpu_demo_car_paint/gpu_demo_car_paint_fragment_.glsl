#version 450
layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye;
    float stage;
    float flakeSize;
    float sparkle;
    float coat;
} pc;

layout(location = 0) in vec3 fpos;
layout(location = 1) in vec3 fnor;
layout(location = 2) in vec2 fuv;
layout(location = 0) out vec4 outColor;

float hash(vec2 c) {
    return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453);
}

// What the clear coat reflects: a studio of a bright sky, a dark floor, and two long soft boxes.
vec3 environment(vec3 r) {
    vec3 sky = mix(vec3(0.02), vec3(0.7, 0.75, 0.8), smoothstep(-0.2, 0.6, r.y));
    float strip = smoothstep(0.92, 0.97, 1.0 - abs(r.x - 0.5)) * step(0.1, r.y);
    float strip2 = smoothstep(0.95, 0.98, 1.0 - abs(r.x + 0.6)) * step(0.0, r.y);
    return sky + vec3(4.0) * (strip + strip2);
}

void main() {
    vec3 n = normalize(fnor);
    vec3 v = normalize(pc.eye.xyz - fpos);
    vec3 l = normalize(vec3(-0.4, 0.8, 0.5));
    vec3 h = normalize(l + v);

    // Which stages to draw: all on one torus, split left to right, or the one the slider names.
    float stage = pc.stage > 0.5 ? pc.stage : (fpos.x < -0.3 ? 1.0 : (fpos.x < 0.3 ? 2.0 : 3.0));

    // 1. The base coat: a deep red, darker where it faces away from the light and from us (the
    // pigment looks richer at grazing angles in real paint, so the colour shifts too).
    float ndl = max(dot(n, l), 0.0);
    float ndv = max(dot(n, v), 0.0);
    vec3 base = mix(vec3(0.25, 0.0, 0.04), vec3(0.6, 0.02, 0.05), ndv);
    vec3 colour = base * (0.08 + ndl);

    // 2. Metallic flakes: a cell of the uv grid is one flake, a tiny mirror tilted at random.
    // Each glints when its own tilted normal reflects the light towards us.
    if (stage >= 2.0) {
        vec2 g = fuv * vec2(3.0, 1.0) * pc.flakeSize;
        vec2 cell = floor(g);
        vec3 tilt = vec3(hash(cell), hash(cell + 5.0), hash(cell + 11.0)) * 2.0 - 1.0;
        vec3 fn = normalize(n + 0.35 * tilt);
        float glint = pow(max(dot(fn, h), 0.0), 120.0);
        // The flakes also brighten the paint around the highlight, broadly, the way metallic
        // paint does even where no single flake is resolved.
        float sheen = pow(max(dot(n, h), 0.0), 12.0);
        colour += pc.sparkle * glint * vec3(1.0, 0.9, 0.8) + sheen * base * 1.5;
    }

    // 3. The clear coat: varnish over everything, a mirror whose strength follows Fresnel
    // (Schlick's approximation): a few percent face-on, nearly all of it at grazing angles.
    if (stage >= 3.0) {
        float fresnel = 0.04 + 0.96 * pow(1.0 - ndv, 5.0);
        vec3 r = reflect(-v, n);
        float highlight = pow(max(dot(n, h), 0.0), 800.0) * 20.0;
        colour = mix(colour, environment(r), pc.coat * fresnel) + pc.coat * highlight;
    }

    outColor = vec4(colour, 1.0);
}
