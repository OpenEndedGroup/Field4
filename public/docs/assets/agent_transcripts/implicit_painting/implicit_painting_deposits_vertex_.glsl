#version 450
#extension GL_EXT_buffer_reference : require
layout(std430, buffer_reference) buffer Paths {
    vec4 point[];
};
layout(push_constant) uniform Push {
    Paths paths;
    float aspectRatio;
} pc;
layout(location = 0) out vec3 brush;

void main() {
    int segment = gl_VertexIndex / 6;
    int j = segment % 24;
    int b = segment / 24 * 25;
    int corner = gl_VertexIndex % 6;
    int k = j + int(corner == 1 || corner == 2 || corner == 4);
    float side = corner == 0 || corner == 1 || corner == 3 ? -1.0 : 1.0;
    vec4 p = pc.paths.point[b+k];
    vec2 d = pc.paths.point[b+max(0,k-1)].xy - pc.paths.point[b+min(24,k+1)].xy;
    vec2 normal = vec2(-d.y, d.x) / max(length(d), 0.0001);
    float taper = 1.0 - float(k)/24.0;
    float width = (0.009 + 0.019 * p.w * p.w) * (0.35 + taper);
    vec2 pos = p.xy + normal * side * width;
    gl_Position = vec4(pos / (3.0 * vec2(pc.aspectRatio, 1)), 0, 1);
    brush = vec3(side, taper * smoothstep(0, 32, 300.0 - pc.paths.point[b].z), p.w);
    vec2 head = pc.paths.point[b].xy;
    brush.z = sin(head.x * 1.8 + head.y * 1.3 + sin(head.y * 3.0)) + (p.w - 0.5) * 1.25;
}
