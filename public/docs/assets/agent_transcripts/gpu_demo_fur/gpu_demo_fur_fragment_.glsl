#version 450
layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye;
    float shells;
    float furLength;
    float density;
    float gravity;
    float fins;
} pc;

layout(location = 0) in vec3 fnor;
layout(location = 1) in vec2 fuv;
layout(location = 2) in float h;
layout(location = 3) in float edgeOn;
layout(location = 0) out vec4 outColor;

float hash(vec2 c) {
    return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453);
}

void main() {
    float strandLength;
    vec2 cell;
    if (edgeOn < 0.0) {
        // A shell. The uv plane is cut into cells, one strand per cell. A strand is a disc
        // around a jittered point in its cell, and it gets thinner towards its tip.
        vec2 g = fuv * vec2(2.0, 1.0) * pc.density;
        cell = floor(g);
        vec2 centre = vec2(hash(cell), hash(cell + 17.0)) * 0.6 + 0.2;
        strandLength = 0.4 + 0.6 * hash(cell + 3.0); // strands are not all the same length
        float radius = 0.45 * (1.0 - h / strandLength);
        if (h > 0.0 && (h > strandLength || distance(fract(g), centre) > radius)) discard;
    }
    else {
        // A fin: the same strands seen from the side, as tapering lines up from the fin's foot.
        // Fins only show near the silhouette, where the shells' slices turn edge-on and gap.
        float g = fuv.x * pc.density * 2.0;
        cell = vec2(floor(g), 7.0);
        strandLength = 0.4 + 0.6 * hash(cell + 3.0);
        float width = 0.4 * (1.0 - h / strandLength);
        if (h > strandLength || abs(fract(g) - 0.5) > width || edgeOn < 0.6 + 0.3 * hash(cell)) discard;
    }

    // Light from the upper left. Roots are darker than tips: self-shadowing inside the coat.
    vec3 n = normalize(fnor);
    float diffuse = clamp(dot(n, normalize(vec3(-0.5, 0.8, 0.6))) * 0.7 + 0.3, 0.0, 1.0);
    float occlusion = mix(0.25, 1.0, h);
    vec3 tint = mix(vec3(0.35, 0.18, 0.08), vec3(0.95, 0.72, 0.45), hash(cell + 9.0) * 0.4 + h * 0.6);
    outColor = vec4(tint * diffuse * occlusion, 1.0);
}
