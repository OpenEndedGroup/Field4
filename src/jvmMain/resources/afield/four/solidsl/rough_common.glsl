// Shared by the three passes of afield.lang.solidsl.study.RoughSolidTracer. Kotlin puts the
// solid's own distance function, sdSolid, where the marker below is.
// afield.lang.solidsl.RoughRealization is the same arithmetic on the CPU: change them together.

// One sample's settings and its noise draw. Lengths are in the solid's units, colours are linear.
layout(buffer_reference, std430, buffer_reference_align = 16) readonly buffer Sample {
    vec4 grid;         // low corner, cell side
    ivec4 cells;       // cells per axis (multiples of 8), number of waves
    vec4 noise;        // largest magnitude, slope bound of sdSolid, hit distance, band to sample
    ivec4 image;       // width, height, sample index, surfaces a path may touch
    vec4 eye;          // position, ground height
    vec4 forward;      // scaled by the focal length; w: 1 if there is a ground
    vec4 right;
    vec4 up;
    vec4 sun;          // direction towards it, tangent of its angular radius
    vec4 sunColor;
    vec4 zenith;
    vec4 horizon;      // w: distance at which the ground has faded into it
    vec4 albedo;
    vec4 groundAlbedo;
    float waves[];     // five each: frequency xyz, cosine weight, sine weight
};
layout(buffer_reference, std430, buffer_reference_align = 4) buffer Nodes { float v[]; };
layout(buffer_reference, std430, buffer_reference_align = 16) buffer Tiles { vec4 v[]; }; // least, greatest, slope bound
layout(buffer_reference, std430, buffer_reference_align = 16) buffer Image { vec4 v[]; };
layout(buffer_reference, std430, buffer_reference_align = 4) buffer Hits { float v[]; };

layout(push_constant) uniform Push {
    Sample s;
    Nodes nodes;
    Tiles tiles;
    Image image;
    Hits hits;
} pc;

const int TILE = 8;

//@SOLID

int nodeIndex(ivec3 n) { ivec3 c = pc.s.cells.xyz + 1; return n.x + c.x * (n.y + c.y * n.z); }
int tileIndex(ivec3 n) { ivec3 c = pc.s.cells.xyz / TILE; return n.x + c.x * (n.y + c.y * n.z); }
