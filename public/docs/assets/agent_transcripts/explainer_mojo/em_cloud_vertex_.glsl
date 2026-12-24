#version 460
#extension GL_EXT_buffer_reference : require

layout(std430, buffer_reference) buffer Positions {
    vec4 p[];
};

layout(push_constant) uniform Push {
    Positions positions;
    float turn;
    float aspect;
} pc;

layout(location = 0) out vec3 tint;

void main() {
    vec3 p = pc.positions.p[gl_VertexIndex].xyz;
    float c = cos(pc.turn), s = sin(pc.turn);
    vec3 q = vec3(c * p.x + s * p.z, p.y, c * p.z - s * p.x);
    float depth = q.z + 14.0;
    gl_Position = vec4(q.x * 2.2 / pc.aspect, q.y * 2.2, 0.5 * depth, depth);
    gl_PointSize = 1.5;
    tint = 0.5 + 0.5 * cos(p.z * 0.6 + vec3(0.0, 1.2, 2.4));
}
