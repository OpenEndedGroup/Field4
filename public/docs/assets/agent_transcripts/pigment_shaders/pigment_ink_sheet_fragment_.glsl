#version 450
#extension GL_EXT_buffer_reference : require
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;
layout(set = 0, binding = 0) uniform sampler2D rising;
layout(set = 0, binding = 1) uniform sampler2D falling;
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

    // How much of each ink the water has carried here. One sheet dries before the next is laid over it.
    vec3 light = pow(pc.ground.rgb, vec3(2.2));
    light = paint_over(vec3(0, 0, textureLod(rising, uv, 0).r) * settled, light);
    light = paint_over(vec3(textureLod(falling, uv, 0).r, 0, 0) * settled, light);
    color = vec4(light, 1);
}
