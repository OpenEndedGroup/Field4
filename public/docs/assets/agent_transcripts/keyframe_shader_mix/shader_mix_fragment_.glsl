#version 450
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 uFragColor;
layout(push_constant) uniform Controls {
    vec4 keyframeBlend;
} pc;
void main() {
    float s = step(0.5, fract(uv.x * 6.0));
    uFragColor = vec4(mix(vec3(0.1, 0.04, 0.0), vec3(1.0, 0.55, 0.1), s), 1.0);
}
