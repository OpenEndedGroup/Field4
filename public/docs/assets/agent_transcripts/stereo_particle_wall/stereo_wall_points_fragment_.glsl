#version 460
layout(location = 0) in vec4 color;
layout(location = 0) out vec4 outColor;
// A soft round sprite.
void main() {
    float d = length(gl_PointCoord - vec2(0.5));
    float a = smoothstep(0.5, 0.15, d);
    if (a <= 0.0) discard;
    outColor = vec4(color.rgb, color.a * a);
}
