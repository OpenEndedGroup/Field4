#version 450
layout(location = 0) in vec3 pos;
layout(location = 1) in vec3 nor;
layout(location = 2) in vec2 uv;
layout(location = 3) in float shell; // which copy of the surface this vertex belongs to, 0 is the skin; -1 a fin
layout(location = 4) in vec2 fin; // for a fin: x along its edge in uv units, y 0 at its foot and 1 at its top

layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye; // the camera's position, xyz
    float shells; // how many shells to draw, of the mesh's 64
    float furLength; // distance from the skin to the outermost shell
    float density; // strands per unit of uv
    float gravity; // how far the tips droop
    float fins; // 0 no fins; 1 fins; 2 fins on the right half only, to compare
} pc;

layout(location = 0) out vec3 fnor;
layout(location = 1) out vec2 fuv;
layout(location = 2) out float h;
layout(location = 3) out float edgeOn; // for a fin: 1 where its edge is on the silhouette, 0 face-on

void main() {
    bool isFin = shell < 0.0;
    bool hidden = isFin ? (pc.fins < 0.5 || (pc.fins > 1.5 && pos.x < 0.0)) : shell >= pc.shells;
    if (hidden) {
        // Put it outside the clip volume so it draws nothing.
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    // h runs 0 at the skin to 1 at the outermost shell drawn, or up a fin from foot to top.
    h = isFin ? fin.y : shell / max(pc.shells - 1.0, 1.0);
    // Each shell is the skin pushed out along its normal, and pulled down a little more the
    // further out it is, so the strands bend under gravity. A fin's top follows the same curve.
    vec3 p = pos + nor * pc.furLength * h - vec3(0.0, pc.gravity * pc.furLength * h * h, 0.0);
    edgeOn = isFin ? 1.0 - abs(dot(nor, normalize(pc.eye.xyz - pos))) : -1.0;
    fnor = nor;
    fuv = isFin ? vec2(fin.x, 0.0) : uv;
    gl_Position = pc.p * pc.m * vec4(p, 1.0);
}
