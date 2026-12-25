#version 450
layout(location = 0) in vec3 brush;
layout(location = 0) out vec4 color;
void main() {
    float a = (1.0 - smoothstep(0.15, 1.0, abs(brush.x))) * brush.y;
    vec3 pigment = mix(vec3(0.32,0.66,0.8), vec3(1,0.94,0.76), brush.z);
    color = vec4(pigment, a * 0.64);
}
