#version 460
#extension GL_EXT_buffer_reference : require
// Packed pixels, one uint each: 10 bits each of sRGB-encoded red, green and blue.
layout(std430, buffer_reference) buffer Pixels {
    uint px[];
};
layout(push_constant) uniform P {
    Pixels left;
    Pixels right;
    uint width;
    uint height;
    uint decode;
} pc;
layout(location = 0) out vec4 outColor;

vec3 unpack(uint px) {
    return vec3(px & 1023u, (px >> 10) & 1023u, (px >> 20) & 1023u) / 1023.0;
}
vec3 srgbDecode(vec3 c) {
    return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(0.04045, c));
}

// Over-under: the left eye in the top half of the window, the right eye in the bottom. The window
// is one eye wide and two high, and its pixels count from the top, as the eyes' rows do.
void main() {
    uvec2 f = uvec2(gl_FragCoord.xy);
    bool leftEye = f.y < pc.height;
    uint i = (f.y % pc.height) * pc.width + min(f.x, pc.width - 1u);
    vec3 rgb = unpack(leftEye ? pc.left.px[i] : pc.right.px[i]);
    // A 10-bit swapchain takes the encoded values as they are; an sRGB one is given them decoded.
    outColor = vec4(pc.decode == 1u ? srgbDecode(rgb) : rgb, 1.0);
}
