#version 450
layout(local_size_x=32) in;
// FIELD_STATS
layout(binding=0) uniform sampler2D accumulationImage; // packed stereo accumulation, before presentation
layout(push_constant) uniform MeterSketchPush {
    vec4 image; // width, height, stats channel, selected-pixel count
    vec4 sampling; // global pre-exposure gamma, deterministic sequence seed, reserved
} pc;
void main() {
    // One active lane records one pixel. The existing subgroup reducer therefore cannot average
    // unrelated pixels together before its centroid sketch. The other lanes leave without sampling.
    if(gl_LocalInvocationIndex!=0u) return;
    uint i=gl_WorkGroupID.x, n=uint(pc.image.w+.5), seed=uint(pc.sampling.y+.5);
    // fieldStats keeps the first values to arrive when a sketch overflows its sample, as a one-shot
    // sketch does. So walk an R2 sequence: any run of it covers the whole image evenly.
    uint k=i+seed*n;
    float u=float(k*3242174889u)*2.3283064365386963e-10;
    float v=float(k*2447445414u)*2.3283064365386963e-10;
    ivec2 size=ivec2(pc.image.xy+.5);
    ivec2 p=clamp(ivec2(vec2(u,v)*vec2(size)),ivec2(0),size-1);
    vec3 rgb=texelFetch(accumulationImage,p,0).rgb;
    if(pc.sampling.x!=1) rgb=pow(max(rgb,vec3(0)),vec3(1/pc.sampling.x));
    float luminance=dot(rgb,vec3(.2126,.7152,.0722));
    if(!isnan(luminance)&&!isinf(luminance)) fieldStatsRecord(uint(pc.image.z+.5),luminance);
}
