#version 450
layout(location = 0) in vec3 pos;
layout(location = 1) in vec3 nor;
layout(location = 2) in vec2 uv;
layout(location = 3) in float shell; // which copy of the surface this vertex belongs to, 0 is the skin

layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    float shells; // how many shells to draw, of the mesh's 64
    float furLength; // distance from the skin to the outermost shell
    float density; // strands per unit of uv
    float gravity; // how far the tips droop
} pc;

layout(location = 0) out vec3 fnor;
layout(location = 1) out vec2 fuv;
layout(location = 2) out float h;

void main() {
    if (shell >= pc.shells) {
        // A shell beyond the slider: put it outside the clip volume so it draws nothing.
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    // h runs 0 at the skin to 1 at the outermost shell drawn.
    h = shell / max(pc.shells - 1.0, 1.0);
    // Each shell is the skin pushed out along its normal, and pulled down a little more the
    // further out it is, so the strands bend under gravity.
    vec3 p = pos + nor * pc.furLength * h - vec3(0.0, pc.gravity * pc.furLength * h * h, 0.0);
    fnor = nor;
    fuv = uv;
    gl_Position = pc.p * pc.m * vec4(p, 1.0);
}
