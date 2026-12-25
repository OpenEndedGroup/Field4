#version 450
layout(location = 0) in vec3 brush;
layout(location = 0) out vec4 loadOut;
void main() {
    float a = (1.0 - smoothstep(0.12, 1.0, abs(brush.x))) * brush.y;
    vec3 dye = brush.z < -0.25 ? vec3(1,0,0) :
               brush.z < 0.53 ? vec3(0,1,0) : vec3(0,0,1);
    loadOut = vec4(a * dye, 1);
}
