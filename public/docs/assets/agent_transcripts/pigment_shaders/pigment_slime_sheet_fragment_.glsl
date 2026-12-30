#version 450
#extension GL_EXT_buffer_reference : require
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;
layout(set = 0, binding = 0) uniform sampler2D trails;
layout(std430, buffer_reference) readonly buffer Tooth {
    float v[];
};
layout(push_constant) uniform Push {
    Tooth tooth;
    float strength;
    float grain;
    vec4 ground;
} pc;

#include "pigments/paint"

void main() {
    // Water stands deeper over the paper's hollows, and leaves more paint there.
    ivec2 at = min(ivec2(uv * vec2(1800, 1200)), ivec2(1799, 1199));
    float settled = pc.strength * exp(-pc.grain * pc.tooth.v[at.y * 1800 + at.x]);

    // One pigment in each channel. Where trails cross, the paint mixes.
    vec3 amounts = 0.05 * textureLod(trails, uv, 0).rgb;
    color = vec4(paint_over(amounts * settled, pow(pc.ground.rgb, vec3(2.2))), 1);
}
