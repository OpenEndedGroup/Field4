#version 450
layout(location = 0) flat in int clusterId;
layout(location = 1) flat in int level;
layout(location = 2) flat in int instanceId;
layout(location = 3) flat in int triangleId;
layout(location = 4) in vec3 bary;
layout(location = 5) in vec3 wpos;
layout(location = 0) out vec4 color;

vec3 hue(float h) {
    return clamp(abs(fract(h + vec3(0.0, 2.0, 1.0) / 3.0) * 6.0 - 3.0) - 1.0, 0.0, 1.0);
}

void main() {
    vec3 n = normalize(cross(dFdx(wpos), dFdy(wpos)));
    float light = 0.3 + 0.7 * max(dot(n, normalize(vec3(0.4, 0.8, 0.3))), 0.0);
    // hue by DAG level: red for level 0 (the original mesh), then orange, yellow, green, cyan
    // and blue for each coarser level, stopping at blue; each cluster a little lighter or
    // darker, and faint triangle edges
    vec3 base = mix(hue(min(float(level), 9.0) * 0.075), vec3(1.0), 0.15) * (0.78 + 0.22 * fract(float(clusterId) * 0.61803));
    vec3 e = smoothstep(vec3(0.0), fwidth(bary) * 1.1, bary);
    float edge = 1.0 - min(min(e.x, e.y), e.z);
    color = vec4(mix(base * light, base * light * 0.3, edge * 0.5), 1.0);
}
