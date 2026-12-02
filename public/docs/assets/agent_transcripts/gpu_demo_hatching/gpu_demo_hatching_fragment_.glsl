#version 450
layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    float spacing;
    float strokeWidth;
    float lightAngle;
    float gamma;
} pc;

layout(location = 0) in vec3 fnor;
layout(location = 1) in vec2 fuv;
layout(location = 0) out vec4 outColor;

float hash(vec2 c) {
    return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453);
}

// One family of strokes: rows of coordinate `across`, `offset` of a row apart from the family
// before it, broken into dashes along `along`. Each row is nudged and bent a little by a hash
// of its index, so they read as drawn by hand. The width is in window pixels, whatever the
// distance, which is what a TAM's mip levels keep constant.
float strokes(float across, float along, float offset, float seed) {
    float c = across - offset;
    float row = floor(c + 0.5);
    float wobble = (hash(vec2(row, seed)) - 0.5) * 0.25 + 0.06 * sin(along * 0.4 + 6.28 * hash(vec2(row, seed + 1.0)));
    float d = abs(c - row - wobble) / max(fwidth(c), 1e-5);
    // Dashes: each row is cut into pieces of random length, a few of them left out.
    float piece = floor(along * 0.35 + hash(vec2(row, seed + 2.0)) * 7.0);
    float keep = step(0.12, hash(vec2(row * 13.0 + piece, seed + 3.0)));
    return keep * (1.0 - smoothstep(pc.strokeWidth * 0.5 - 0.6, pc.strokeWidth * 0.5 + 0.6, d));
}

// Tone k of the six, 0 is bare paper. The tones nest: every stroke of tone k is in tone k + 1
// too, so blending between neighbouring tones only ever adds strokes.
float tam(float k, vec2 g) {
    float ink = 0.0;
    if (k >= 1.0) ink = max(ink, strokes(g.y, g.x, 0.0, 1.0));
    if (k >= 2.0) ink = max(ink, strokes(g.y, g.x, 0.5, 2.0));
    if (k >= 3.0) ink = max(ink, max(strokes(g.y, g.x, 0.25, 3.0), strokes(g.y, g.x, 0.75, 4.0)));
    if (k >= 4.0) ink = max(ink, strokes(g.x, g.y, 0.0, 5.0));
    if (k >= 5.0) ink = max(ink, strokes(g.x, g.y, 0.5, 6.0));
    if (k >= 6.0) ink = max(ink, strokes((g.x + g.y) * 0.7071, (g.x - g.y) * 0.7071, 0.25, 7.0));
    return ink;
}

void main() {
    vec3 light = normalize(vec3(cos(pc.lightAngle), 0.35, sin(pc.lightAngle)));
    // A little ambient light, so only the side facing away reaches the darkest tone.
    float lit = clamp(dot(normalize(fnor), light) * 0.8 + 0.2, 0.0, 1.0);
    // Darkness 0..6 picks two neighbouring tones; the fraction blends them.
    float tone = 6.0 * pow(1.0 - lit, 1.0 / pc.gamma);
    float k = floor(tone);
    vec2 g = fuv * vec2(3.0, 1.0) * pc.spacing;
    float ink = mix(tam(k, g), tam(k + 1.0, g), tone - k);
    vec3 paper = vec3(0.96, 0.93, 0.85);
    vec3 pen = vec3(0.015, 0.012, 0.01);
    outColor = vec4(mix(paper, pen, ink), 1.0);
}
