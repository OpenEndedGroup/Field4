#version 450
layout(location = 0) in vec3 world;
layout(location = 0) out vec4 fragColor;

layout(set = 0, binding = 0) uniform sampler2D reliefTexture;

layout(push_constant) uniform matrices {
    mat4 p;
    mat4 m;
    vec2 size;
    float base;
} pc;

void main() {
    vec2 half_ = pc.size * 0.5;
    float e = 0.1;
    if (world.y < -pc.base + e) {
        // the floor
        fragColor = vec4(0.16, 0.13, 0.11, 1);
        return;
    }
    bool wallX = abs(abs(world.x) - half_.x) < e;
    bool wallZ = abs(abs(world.z) - half_.y) < e;
    if (wallX || wallZ) {
        // the walls: wavy strata of earth, darker with depth, each face lit a little differently
        float along = wallZ ? world.x : world.z;
        float depth = clamp(-world.y / pc.base, 0.0, 1.0);
        float band = fract(world.y * 0.045 + 0.35 * sin(along * 0.0105) + 0.15 * sin(along * 0.0335));
        vec3 light = vec3(0.70, 0.60, 0.47);
        vec3 dark = vec3(0.47, 0.38, 0.29);
        vec3 earth = mix(light, dark, smoothstep(0.35, 0.65, band)) * (1.0 - 0.35 * depth);
        float face = wallZ ? (world.z > 0.0 ? 1.0 : 0.6) : (world.x > 0.0 ? 0.78 : 0.86);
        fragColor = vec4(earth * face, 1);
        return;
    }
    // the top: the shaded relief, one texel a sample
    vec2 uv = world.xz / pc.size + 0.5;
    fragColor = vec4(texture(reliefTexture, uv).rgb, 1);
}
