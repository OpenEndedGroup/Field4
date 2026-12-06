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
    float e = 0.02;
    if (world.y < -pc.base + e) {
        // the floor
        fragColor = vec4(0.18, 0.15, 0.13, 1);
        return;
    }
    bool wallX = abs(abs(world.x) - half_.x) < e;
    bool wallZ = abs(abs(world.z) - half_.y) < e;
    if (wallX || wallZ) {
        // the walls: earth below the sea line, a paler band above it, each face lit a little differently
        float face = wallZ ? (world.z > 0.0 ? 0.95 : 0.55) : (world.x > 0.0 ? 0.7 : 0.8);
        vec3 earth = world.y < 0.0 ? mix(vec3(0.30, 0.24, 0.19), vec3(0.45, 0.37, 0.29), (world.y + pc.base) / pc.base)
        : vec3(0.62, 0.55, 0.44);
        fragColor = vec4(earth * face, 1);
        return;
    }
    // the top: the shaded relief, one texel per half sample
    vec2 uv = world.xz / pc.size + 0.5;
    fragColor = vec4(texture(reliefTexture, uv).rgb, 1);
}
