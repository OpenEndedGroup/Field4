#version 450
#extension GL_EXT_buffer_reference : require
#extension GL_EXT_multiview : require
struct Fill {
    vec4 originFeather; // plane origin XYZ in diagram metres, edge softening width
    vec4 uFirst; // plane x axis, first edge index
    vec4 vCount; // plane y axis, edge count
    vec4 bounds; // plane-local left, bottom, right, top
    vec4 color; // encoded colour: x is the palette position, w the light
    vec4 rule; // 1 for even-odd, 0 for non-zero winding; three reserved values
};
layout(std430,buffer_reference) readonly buffer DiagramFills {
    Fill item[]; // CPU-uploaded 96-byte records, shared by both eyes
};
layout(std430,buffer_reference) readonly buffer DiagramFillEdges {
    vec4 edge[]; // plane-local x0, y0, x1, y1, winding kept
};
layout(push_constant) uniform FillPush {
    mat4 model; // diagram-local to world, shared by both eyes
    DiagramFills fills;
    DiagramFillEdges edges;
    vec4 options; // viewport width/height, minimum stroke/marker radius in pixels
    vec4 clipPlane; // world-space backdrop clipping, zero for the main scene
} pc;
// VIEWS
layout(location=0) out vec2 localPoint;
layout(location=1) flat out int fillIndex;
layout(location=2) out float backdropDistance;
const vec2 corners[6]=vec2[6](vec2(0,0),vec2(1,0),vec2(1,1),vec2(0,0),vec2(1,1),vec2(0,1));
void main() {
    fillIndex=gl_VertexIndex/6;
    Fill f=pc.fills.item[fillIndex];
    vec3 o=f.originFeather.xyz,u=f.uFirst.xyz,v=f.vCount.xyz;
    mat4 m=stereoViewProjection()*pc.model;
    // The plane quad is clipped by the GPU in homogeneous space; only a quad wholly behind the eye is dropped.
    bool ahead=false;
    for(int i=0;i<4;i++) {
        vec2 q=mix(f.bounds.xy,f.bounds.zw,vec2(i&1,(i>>1)&1));
        ahead=ahead||(m*vec4(o+q.x*u+q.y*v,1)).w>1e-5;
    }
    if(!ahead) {
        gl_Position=vec4(0,0,2,1);
        localPoint=vec2(0);
        backdropDistance=0;
        return;
    }
    vec2 corner=corners[gl_VertexIndex%6];
    vec2 q=mix(f.bounds.xy,f.bounds.zw,corner);
    vec4 c=m*vec4(o+q.x*u+q.y*v,1);
    // Grow the quad by half the feather and a few pixels, so the softened or antialiased edge is never cut.
    float focal=abs(stereoProjection().y)*pc.options.y*.5;
    float modelScale=length(pc.model[0].xyz);
    float pixel=max(c.w,1e-3)/max(focal*modelScale,1e-6);
    q+=(corner*2-1)*(f.originFeather.w*.5+3*pixel);
    vec3 p=o+q.x*u+q.y*v;
    localPoint=q;
    gl_Position=m*vec4(p,1);
    backdropDistance=dot(pc.clipPlane,pc.model*vec4(p,1));
}
