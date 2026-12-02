#version 450
layout(location = 0) in vec4 fcol;
layout(location = 1) in vec3 wpos;
layout(location = 0) out vec4 color;

void main() {
    // flat facets from screen-space derivatives, so each triangle reads on top of its cluster colour
    vec3 n = normalize(cross(dFdx(wpos), dFdy(wpos)));
    float light = 0.35 + 0.65 * abs(dot(n, normalize(vec3(0.4, 0.8, 0.3))));
    color = vec4(fcol.rgb * light, 1.0);
}
