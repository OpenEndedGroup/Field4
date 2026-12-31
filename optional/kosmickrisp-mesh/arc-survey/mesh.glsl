#version 460
#extension GL_EXT_mesh_shader : require
layout(local_size_x = 32) in;
layout(set = 0, binding = 0, std430) readonly buffer Paths {
    vec4 data[];
};
layout(push_constant) uniform Controls {
    vec4 fit; // tolerance, quadratic cost, depth cap, view
    vec4 camera; // clock, aspect, source and knot bits, two pixels in clip space
    vec4 batch; // overstroke (diagnostic start in readback), batch size, vec4 capacity, diagnostic path count
} pc;

// A level-order tree. Children of i are 2i+1 and 2i+2.
// span = first, last (inclusive), kind (0 empty, 1 line, 2 arc, 3 quadratic), split.
// model = unit bow direction and sweep for arcs, control point for quadratics.
struct Tree {
    uvec4 span[127];
    vec4 model[127];
    float peak[127];
    uint jobs[256];
    uint used;
    uint stroke;
};
taskPayloadSharedEXT Tree tree;
layout(lines, max_vertices=256, max_primitives=128) out;
layout(location=0) out vec4 tint[];

vec3 pointOnPiece(vec3 a, vec3 b, vec4 m, uint kind, float t) {
    if (t==0) return a;
    if (t==1) return b;
    if (kind==1) return mix(a,b,t);
    if (kind==3) return mix(mix(a,m.xyz,t),mix(m.xyz,b,t),t);
    float angle=m.w*(t-0.5);
    float r=0.5*distance(a,b)/sin(0.5*m.w);
    float s=sin(0.25*m.w), v=sin(0.5*angle);
    return 0.5*(a+b) + normalize(b-a)*(r*sin(angle)) + m.xyz*(2*r*(s*s-v*v));
}

// x and y are in height units here, so a pixel stays square as the window changes.
vec3 projectPoint(vec3 p, uint row) {
    p.x-=180;
    if (pc.fit.w==0) {
        float scale=min(pc.camera.y/201,0.25/49);
        return vec3(p.x*scale, 0.75-0.5*row-p.y*scale, 0);
    }
    float a=pc.camera.x, b=0.48*sin(0.61*a);
    vec3 q=vec3(p.x,cos(a)*p.y-sin(a)*p.z,sin(a)*p.y+cos(a)*p.z);
    vec3 r=vec3(cos(b)*q.x+sin(b)*q.z,q.y,cos(b)*q.z-sin(b)*q.x);
    float scale=min(pc.camera.y/227,1.0/151);
    return vec3(vec2(r.x,-r.y)*scale/(1.0-0.001*r.z),r.z);
}

void main() {
    uint job=tree.jobs[gl_WorkGroupID.x];
    uint row=job>>8, node=job&127u;
    bool source=(job&128u)!=0;
    bool report=pc.batch.w>0;
    bool bundle=pc.fit.w==2;
    uint stroke=tree.stroke;
    uvec2 path=uvec2(data[stroke].xy);
    uvec4 span=tree.span[source ? 0 : node];
    vec4 model=tree.model[source ? 0 : node];
    vec3 a=data[span.x].xyz, b=data[span.y].xyz;
    uint start=path.x+node*32;
    uint segments=span.z==1 ? 1 : uint(clamp(ceil((data[span.y].w-data[span.x].w)/3.0),6,32));
    if (source) segments=min(32u,path.y-1-node*32);
    uint copies=bundle ? 2 : source ? 2 : 3;
    uint marks=(!bundle && !source && (uint(pc.camera.z)&2u)!=0) ? 7 : 0;
    // Keep the original samples and joins exactly where they were. Continue
    // either end with a finer pen. At most 96 body + 18 tail + 14 knot lines.
    float over=clamp(pc.batch.x,0.0,0.5);
    uint tail=(report || source || over==0) ? 0u :
    (span.z==1 ? 1u : uint(clamp(ceil(segments*over),2,9)));
    uint body=segments*copies;
    uint prim=report ? 4 : body + 2*tail + 2*marks;
    SetMeshOutputsEXT(2*prim,prim);
    for (uint i=gl_LocalInvocationIndex; i<prim; i+=32) {
        vec2 p0, p1;
        vec4 ink;
        if (report) {
            // A 128 by (4 * path count) floating-point target, one column per node.
            float y=(4*stroke+i+0.5)/(2*pc.batch.w)-1;
            p0=vec2(node/64.0-1,y);
            p1=vec2((node+1)/64.0-1,y);
            ink=i==0 ? vec4(span) : i==1 ? model : i==2 ?
            vec4(tree.peak[node],tree.used,stroke,gl_NumWorkGroups.x) : data[span.x];
        }
        else {
            float px=pc.camera.w;
            if (i<body+2*tail) {
                uint j=i%segments;
                vec3 v0,v1;
                if (i>=body) {
                    bool left=i<body+tail;
                    uint k=(i-body)%tail;
                    float base=left ? 0.0 : 1.0;
                    float stepT=(left ? -over : over)/float(tail);
                    v0=pointOnPiece(a,b,model,span.z,base+stepT*k);
                    v1=pointOnPiece(a,b,model,span.z,base+stepT*(k+1));
                }
                else if (source) {
                    v0=data[start+j].xyz;
                    v1=data[start+j+1].xyz;
                }
                else {
                    v0=pointOnPiece(a,b,model,span.z,float(j)/segments);
                    v1=pointOnPiece(a,b,model,span.z,float(j+1)/segments);
                }
                vec3 q0=projectPoint(v0,row),q1=projectPoint(v1,row);
                vec2 n=vec2(q1.y-q0.y,q0.x-q1.x);
                float shift=i>=body ? 0.0 : float(i/segments)-0.5*float(copies-1);
                vec2 off=n/max(length(n),1e-8)*px*shift;
                p0=q0.xy+off;
                p1=q1.xy+off;
                vec3 tone=span.z==1 ? vec3(0.29,1,0.71) :
                span.z==2 ? vec3(1,0.44,0.085) : vec3(0.15,0.52,1);
                float value=bundle ? clamp(0.55+0.004*q0.z,0.16,0.96) : 0.96;
                ink=source ? vec4(0.64,0.68,0.76,bundle ? 0.08 : 0.55) : vec4(tone,value);
            }
            else {
                uint k=i-body-2*tail;
                float dy=float(k%marks)-3;
                float dx=sqrt(12.25-dy*dy);
                vec2 center=projectPoint(k<marks ? a : b,row).xy;
                p0=center+vec2(-dx,dy)*px;
                p1=center+vec2(dx,dy)*px;
                ink=vec4(1);
            }
            p0.x/=pc.camera.y;
            p1.x/=pc.camera.y;
        }
        gl_MeshVerticesEXT[2*i].gl_Position=vec4(p0,0,1);
        gl_MeshVerticesEXT[2*i+1].gl_Position=vec4(p1,0,1);
        tint[2*i]=ink;
        tint[2*i+1]=ink;
        gl_PrimitiveLineIndicesEXT[i]=uvec2(2*i,2*i+1);
    }
}
