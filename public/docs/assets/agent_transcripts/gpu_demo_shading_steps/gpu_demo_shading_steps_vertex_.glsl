#version 450
layout(location = 0) in vec3 pos;
layout(location = 1) in vec3 nor;
layout(location = 2) in vec2 uv;
layout(location = 3) in float which; // which step this torus shows, 1..6

layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye; // the camera's position, xyz
    float step; // 0 all six side by side; 1..6 just that one, in the middle
    float bumps; // bump height for steps 5 and 6
} pc;

layout(location = 0) out vec3 fpos;
layout(location = 1) out vec3 fnor;
layout(location = 2) out vec2 fuv;
layout(location = 3) out vec3 gouraud; // step 3's lighting, worked out here, once per vertex
layout(location = 4) flat out float fwhich;

vec3 light = normalize(vec3(-0.5, 0.7, 0.6));

void main() {
    if (pc.step > 0.5 && abs(which - pc.step) > 0.1) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    // Side by side: three across and two down. One at a time: in the middle, twice the size.
    float k = which - 1.0;
    vec3 offset = pc.step > 0.5 ? vec3(0.0) : vec3((mod(k, 3.0) - 1.0) * 2.3, (k < 3.0 ? 1.0 : -1.0) * 1.25, 0.0);
    vec3 p = pc.step > 0.5 ? pos * 2.0 : pos + offset;
    fpos = p;
    fnor = nor;
    fuv = uv;
    fwhich = which;
    vec3 v = normalize(pc.eye.xyz - p);
    vec3 h = normalize(light + v);
    gouraud = vec3(0.45, 0.16, 0.04) * (0.1 + max(dot(nor, light), 0.0)) + vec3(pow(max(dot(nor, h), 0.0), 40.0));
    gl_Position = pc.p * pc.m * vec4(p, 1.0);
}
