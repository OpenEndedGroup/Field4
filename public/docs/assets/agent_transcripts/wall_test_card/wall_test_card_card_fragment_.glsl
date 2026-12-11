#version 460
layout(push_constant) uniform P {
    float width;
    float height;
    float outputs;
    float time;
    uint frame;
    uint tenBit;
} pc;
layout(location = 0) out vec4 outColor;

// One seven-segment glyph in a 1 x 2 box: bits a b c d e f g = 1 2 4 8 16 32 64.
float segment(vec2 p, vec2 a, vec2 b, float w) {
    vec2 pa = p - a, ba = b - a;
    float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
    float L = length(pa - ba * h);
    float Lw = fwidth(L);
    return smoothstep(L-Lw, L+Lw, w);
}
float glyph(vec2 p, int bits) {
    if (p.x < -0.2 || p.x > 1.2 || p.y < -0.2 || p.y > 2.2) return 0.0;
    float w = 0.12, s = 0.0;
    if ((bits & 1) != 0) s += segment(p, vec2(0, 2), vec2(1, 2), w);
    if ((bits & 2) != 0) s += segment(p, vec2(1, 2), vec2(1, 1), w);
    if ((bits & 4) != 0) s += segment(p, vec2(1, 1), vec2(1, 0), w);
    if ((bits & 8) != 0) s += segment(p, vec2(0, 0), vec2(1, 0), w);
    if ((bits & 16) != 0) s += segment(p, vec2(0, 0), vec2(0, 1), w);
    if ((bits & 32) != 0) s += segment(p, vec2(0, 1), vec2(0, 2), w);
    if ((bits & 64) != 0) s += segment(p, vec2(0, 1), vec2(1, 1), w);
    return min(s, 1.0);
}
const int DIGITS[10] = int[10](0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F);
float digit(vec2 p, int d) {
    return glyph(p, DIGITS[d]);
}
// A number of up to 6 digits, right-aligned at p.x = 0, each digit 1.5 wide.
float number(vec2 p, uint n) {
    float s = 0.0;
    for (int i = 0; i < 6; i++) {
        s = max(s, digit(p - vec2(-1.5 * float(i + 1) + 0.25, 0.0), int(n % 10u)));
        n /= 10u;
        if (n == 0u) break;
    }
    return s;
}

void main() {
    vec2 f = gl_FragCoord.xy; // pixels, y down
    float outW = pc.width / pc.outputs;
    float eyeH = pc.height * 0.5;
    int out_ = int(f.x / outW);
    bool leftEye = f.y < eyeH; // over-under: left eye on top
    vec2 local = vec2(f.x - float(out_) * outW, f.y - (leftEye ? 0.0 : eyeH)); // within this output's eye

    vec3 tint = leftEye ? vec3(0.10, 0.55, 0.65) : vec3(0.65, 0.20, 0.55);
    vec3 c = tint * 0.18;

    // Grid: thin every 256 px, brighter every 1024, both from each panel's own corner.
    vec2 g = mod(local, 256.0), G = mod(local, 1024.0);
    if (min(g.x, g.y) < 1.0) c += tint * 0.35;
    if (min(G.x, G.y) < 2.0) c += tint * 0.6;

    // Borders: 1 px white at every output and eye edge.
    if (local.x < 1.0 || local.x > outW - 1.0 || local.y < 1.0 || local.y > eyeH - 1.0) c = vec3(1.0);

    // A circle per panel: round only if the pixels are square.
    vec2 centre = vec2(outW, eyeH) * 0.5;
    float r = length(local - centre), radius = min(outW, eyeH) * 0.42;
    if (abs(r - radius) < 2.0) c = vec3(0.9);

    // Ramps, in output code values: a full ramp across each panel, then a tenth of it, from mid grey up,
    // stretched across the panel. An 8-bit path shows 256 (and 26) steps; a 10-bit one, 1024 (and 102).
    float rampAt = local.x / outW;

    // if you really want to see 8 bits even on a 10 bit clean path
    //    rampAt = floor(rampAt*256)/256.0;

    if (local.y > eyeH * 0.60 && local.y < eyeH * 0.66) c = vec3(rampAt);
    if (local.y > eyeH * 0.67 && local.y < eyeH * 0.73) c = vec3(rampAt * 0.1+0.5);

    // The ring: two stripes running round the whole wall, one dark grey ramp that rises and falls once
    // over all four outputs (so it joins itself where output 4 meets output 1) and turns once a minute.
    // The upper stripe is rounded to 8 bits here, the lower is sent as it is: on a 10-bit path the
    // lower is four times as finely stepped (100-pixel bands above, 25 below), on an 8-bit one the two
    // are the same.
    float around = fract(f.x / pc.width + pc.time / 60.0);
    float ring = 0.04 + 0.25 * (1.0 - abs(2.0 * around - 1.0));
    bool eightBit = local.y > eyeH * 0.75 && local.y < eyeH * 0.82;
    bool asSent = local.y > eyeH * 0.83 && local.y < eyeH * 0.90;
    if (eightBit) c = vec3(floor(ring * 255.0 + 0.5) / 255.0);
    if (asSent) c = vec3(ring);
    // Each stripe's bits, at the left of every panel.
    if (eightBit || asSent) {
        float top = eyeH * (eightBit ? 0.75 : 0.83), tall = eyeH * 0.07;
        vec2 bq = (local - vec2(260.0, top + tall * 0.85)) / (tall * 0.35) * vec2(1.0, -1.0);
        c = mix(c, vec3(0.9), number(bq, eightBit ? 8u : 10u));
    }

    // Colour bars along the bottom of each panel.
    if (local.y > eyeH - 160.0 && local.y < eyeH - 40.0) {
        int bar = int(local.x / (outW / 8.0));
        vec3 bars[8] = vec3[8](vec3(1), vec3(1, 1, 0), vec3(0, 1, 1), vec3(0, 1, 0), vec3(1, 0, 1), vec3(1, 0, 0), vec3(0, 0, 1), vec3(0));
        c = bars[clamp(bar, 0, 7)] * 0.85;
    }

    // The output number, large, and the eye ("L" top, "r" bottom) beside it.
    vec2 q = (local - vec2(outW * 0.5 - 520.0, eyeH * 0.5 + 360.0)) / 360.0 * vec2(1.0, -1.0);
    float ink = digit(q, out_ + 1);
    ink = max(ink, glyph(q - vec2(1.7, 0.0), leftEye ? 0x38 : 0x50));
    if (ink > 0.0) c += vec3(1.0)*ink;

    // The frame counter, small, top right of each panel.
    vec2 fq = (local - vec2(outW - 80.0, 220.0)) / 90.0 * vec2(1.0, -1.0);
    float num = number(fq, pc.frame);
    if (num > 0.0) c = vec3(1.0, 0.9, 0.3)*num;

    // Stereo pairing: a cross at the wall's centre, shifted 40 px left in the left eye and right in the right.
    vec2 wallLocal = vec2(f.x, local.y) - vec2(pc.width * 0.5 + (leftEye ? -40.0 : 40.0), eyeH * 0.5);
    if ((abs(wallLocal.x) < 3.0 && abs(wallLocal.y) < 200.0) || (abs(wallLocal.y) < 3.0 && abs(wallLocal.x) < 200.0)) c = vec3(1.0, 0.3, 0.2);

    // A bar sweeping across the whole wall every 4 seconds: it should cross output edges cleanly.
    float sweep = mod(pc.time / 4.0, 1.0) * pc.width;
    if (abs(f.x - sweep) < 24.0) c = vec3(1.0);

    // c is in output code values. A 10-bit (unorm) swapchain takes them as they are; the
    // default 8-bit sRGB one encodes what it is given, so give it the decoded value.
    vec3 decoded = mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(0.04045, c));
    outColor = vec4(pc.tenBit == 1u ? c : decoded, 1.0);
}
