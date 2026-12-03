#version 450
#extension GL_EXT_buffer_reference : require
struct Fill {
    vec4 originFeather; // plane origin XYZ in diagram metres, edge softening width
    vec4 uFirst; // plane x axis, first edge index
    vec4 vCount; // plane y axis, edge count
    vec4 bounds; // plane-local left, bottom, right, top
    vec4 color; // encoded colour: x is the palette position, w the light
    vec4 rule; // 1 for even-odd, 0 for non-zero winding; three reserved values
};
layout(std430,buffer_reference) readonly buffer DiagramFills {
    Fill item[];
};
layout(std430,buffer_reference) readonly buffer DiagramFillEdges {
    vec4 edge[];
};
layout(push_constant) uniform FillPush {
    mat4 model;
    DiagramFills fills;
    DiagramFillEdges edges;
    vec4 options;
    vec4 clipPlane;
} pc;
layout(location=0) in vec2 localPoint;
layout(location=1) flat in int fillIndex;
layout(location=2) in float backdropDistance;
layout(location=0) out vec4 outColor;
void main() {
    if(backdropDistance<0)discard;
    Fill f=pc.fills.item[fillIndex];
    uint first=uint(f.uFirst.w+.5),count=uint(f.vCount.w+.5);
    vec2 p=localPoint;
    float nearest=1e30;
    int winding=0;
    for(uint i=0;i<count;i++) {
        vec4 e=pc.edges.edge[first+i];
        vec2 a=e.xy,ab=e.zw-e.xy,ap=p-a;
        float t=clamp(dot(ap,ab)/max(dot(ab,ab),1e-20),0,1);
        vec2 off=ap-t*ab;
        nearest=min(nearest,dot(off,off));
        float side=ab.x*ap.y-ap.x*ab.y;
        if(a.y<=p.y) {
            if(e.w>p.y&&side>0)winding++;
        } else if(e.w<=p.y&&side<0)winding--;
    }
    bool inside=f.rule.x>.5?(winding&1)!=0:winding!=0;
    float sdf=inside?-sqrt(nearest):sqrt(nearest);
    // The feather is the full width of the soft edge, centred on the path; never narrower than a pixel.
    float width=max(f.originFeather.w,max(fwidth(sdf),1e-7));
    float coverage=1-smoothstep(-.5*width,.5*width,sdf);
    float light=f.color.a*coverage;
    if(light<=0)discard;
    // Premultiplied additive light, as strokes: alpha carries light times the palette position.
    outColor=vec4(vec3(light),light*f.color.x);
}
