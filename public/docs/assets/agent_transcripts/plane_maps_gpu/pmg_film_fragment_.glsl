#version 450
layout(set = 0, binding = 0) uniform sampler2D film;
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

void main() {
    // trim the ragged edges of the print
    vec2 at = mix(vec2(0.03, 0.04), vec2(0.96, 0.98), uv);
    color = vec4(pow(texture(film, at).rgb, vec3(2.2)), 1.0);
}
