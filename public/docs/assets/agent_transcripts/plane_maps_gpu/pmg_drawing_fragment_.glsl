#version 450
layout(location = 0) in vec4 color;
layout(location = 1) in vec2 local;
layout(location = 2) flat in vec2 lengthRadius;
layout(location = 0) out vec4 fragColor;

void main() {
    // how far this pixel is from the segment
    float d = length(vec2(local.x - clamp(local.x, 0.0, lengthRadius.x), local.y));
    float cover = clamp(lengthRadius.y + 0.5 - d, 0.0, 1.0);
    fragColor = vec4(color.rgb, color.a * cover);
}
