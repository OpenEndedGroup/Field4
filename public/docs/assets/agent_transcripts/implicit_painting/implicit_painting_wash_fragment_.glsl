#version 450
#extension GL_EXT_buffer_reference : require
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;
layout(set = 0, binding = 0) uniform sampler2D sourcePaint;
layout(std430, buffer_reference) readonly buffer Grid {
    vec4 v[];
};
layout(push_constant) uniform Push {
    Grid wind;
    float reach;
    float strength;
    float body;
    float mixing;
    float aspectRatio;
    float compare;
} pc;

{% property "deposits.paints" %}

vec2 direction(vec2 p) {
    vec2 q = clamp(p * vec2(128,64) - 0.5, vec2(0), vec2(126.999,62.999));
    int i = int(q.x) + 128 * int(q.y);
    vec2 f = fract(q);
    vec2 d = mix(mix(pc.wind.v[i].xy, pc.wind.v[i+1].xy, f.x),
                 mix(pc.wind.v[i+128].xy, pc.wind.v[i+129].xy, f.x), f.y);
    return d / max(0.04, length(d)) / vec2(9,6);
}

// Triangular kernel, integrated in both directions in wall units.
vec3 filterPaint(vec2 p) {
    vec3 raw = textureLod(sourcePaint, p, 0).rgb;
    if (pc.strength == 0 || pc.reach == 0) return raw;
    vec3 sum = raw;
    float weight = 1;
    for (int signum = -1; signum <= 1; signum += 2) {
        vec2 q = p;
        float h = float(signum) * pc.reach / 10.0;
        for (int j = 1; j <= 10; j++) {
            q += h * direction(q);
            if (any(greaterThan(abs(q - 0.5), vec2(0.5)))) break;
            float w = 1.0 - float(j)/11.0;
            sum += w * textureLod(sourcePaint, q, 0).rgb;
            weight += w;
        }
    }
    return mix(raw, sum / weight, pc.strength);
}

// Field paint's aqueous km_layer, evaluated in RGB over warm paper.
// ks is integrated absorption (rgb) and scattering (w).
vec3 layer(vec4 ks) {
    vec3 ground = vec3(0.93, 0.89, 0.79);
    if (ks.w < 0.00001) return ground * exp(-2.0 * ks.rgb);
    vec3 a = 1.0 + ks.rgb / ks.w;
    vec3 b = sqrt(max(a*a - 1.0, vec3(0)));
    vec3 c = b / max(tanh(b * ks.w), vec3(1e-8));
    return (1.0 - ground * (a - c)) / (a - ground + c);
}

void main() {
    vec2 p = (uv - 0.5) * vec2(pc.aspectRatio / 1.5, 1) + 0.5;
    // Repeat the middle third so the three treatments see identical paint.
    int panel = pc.compare > 0.5 ? int(uv.x * 3.0) : -1;
    if (panel >= 0) p.x = 0.5 + (fract(uv.x * 3.0) - 0.5) * pc.aspectRatio / 4.5;
    float mixAmount = panel == 1 ? 0.0 : pc.mixing;
    vec3 m = vec3(0);
    if (abs(p.x - 0.5) <= 0.5) m = pc.body * (panel == 0 ? textureLod(sourcePaint, p, 0).rgb : filterPaint(p)) * vec3(0.42,1.4,0.65);
    vec3 result = layer(blue*m.r + gold*m.g + rose*m.b);
    float total = m.r + m.g + m.b;
    if (mixAmount < 1 && total > 0.00001) {
        vec3 separate = (m.r*layer(blue*total) + m.g*layer(gold*total) + m.b*layer(rose*total)) / total;
        result = mix(separate, result, mixAmount);
    }
    color = vec4(result, 1);
}
