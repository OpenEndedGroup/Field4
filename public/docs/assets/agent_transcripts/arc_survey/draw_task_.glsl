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

// Compare candidates in source distance order. Each sample's w is the
// accumulated distance on the input, computed only when the SSBO changes.
vec3 bezier(vec3 a, vec3 k, vec3 b, float t) {
    return mix(mix(a,k,t), mix(k,b,t), t);
}

// Fit one span exactly once. This lane owns its node and the two child ranges.
void fitNode(uint node, uint depth, uint cap) {
    uvec2 bounds = tree.span[node].xy;
    uint lo = bounds.x, hi = bounds.y;
    uint left = 2*node + 1;
    if (depth < cap) {
        tree.span[left] = uvec4(0);
        tree.span[left+1] = uvec4(0);
    }
    if (lo >= hi) return;
    vec4 start = data[lo], end = data[hi];
    float total = end.w - start.w;
    if (total <= 1e-6) return;
    vec3 a = start.xyz, b = end.xyz, mid = (a+b)*0.5;
    float chord = distance(a,b), halfChord = chord*0.5;
    bool returning = chord < total*1e-6;
    float tol = pc.fit.x;

    // Endpoint-constrained least squares for the quadratic handle.
    // Its perpendicular residual also gives the plane for the circle fit.
    float linePeak = 0, denom = 0, midGap = total;
    vec3 offset = vec3(0);
    uint halfway = lo, worst = lo;
    for (uint i=lo; i<hi; ++i) {
        vec4 q = data[i], r = data[i+1];
        float ds = r.w-q.w;
        if (ds <= 0) continue;
        float gap = abs(q.w-start.w-total*0.5);
        if (q.w>start.w && q.w<end.w && gap<midGap) {
            midGap=gap;
            halfway=i;
        }
        for (int j=0; j<=4; ++j) {
            float s = float(j)*0.25;
            float t = (q.w - start.w + s*ds)/total;
            vec3 diff = mix(q.xyz,r.xyz,s) - mix(a,b,t);
            float err = length(diff);
            if (err>linePeak) {
                linePeak=err;
                worst=i+uint(j>=2);
            }
            float w = ds * ((j==0 || j==4) ? 0.125 : 0.25) / total;
            float basis = 2*t*(1-t);
            offset += diff*(w*basis);
            denom += w*basis*basis;
        }
    }
    uint kind = 1;
    float peak = linePeak;
    vec4 model = vec4(0);
    if (returning || linePeak > tol) {
        vec3 axis = (b-a)/max(chord,1e-12);
        vec3 normal = offset - dot(offset,axis)*axis;
        float norm = length(normal);
        if (!returning && norm > total*1e-7) {
            vec3 up = normal/norm;
            float xy=0, yy=0;
            for (uint i=lo+1; i<hi; ++i) {
                vec3 v = data[i].xyz - mid;
                float x = dot(v,axis), y = dot(v,up);
                float weight = data[i+1].w - data[i-1].w;
                xy += weight*y*(x*x+y*y-halfChord*halfChord);
                yy += weight*y*y;
            }
            if (yy>0) {
                float h = 0.5*xy/yy;
                float radius = sqrt(h*h + halfChord*halfChord);
                float bow = h<0 ? halfChord*halfChord/(radius-h) : h+radius;
                if (bow>halfChord*1e-5 && bow<=total) {
                    float sweep = 4*atan(bow/halfChord);
                    float e = 0;
                    uint at = lo;
                    for (uint i=lo; i<hi; ++i) {
                        vec4 q=data[i], r=data[i+1];
                        for (int j=0; j<4; ++j) {
                            float s=float(j)*0.25;
                            float t=(q.w-start.w+s*(r.w-q.w))/total;
                            float angle=(t-0.5)*sweep;
                            float sh=sin(0.5*angle);
                            vec3 approx = mid + axis*(radius*sin(angle))
                            + up*(bow-2*radius*sh*sh);
                            float err=distance(approx,mix(q.xyz,r.xyz,s));
                            if (err>e) {
                                e=err;
                                at=i+uint(j>=2);
                            }
                        }
                    }
                    if (e<peak) {
                        kind=2;
                        model=vec4(up,sweep);
                        peak=e;
                        worst=at;
                    }
                }
            }
        }

        if (returning || peak>tol) {
            vec3 k=mid+offset/max(denom,1e-12);
            if (returning && distance(a,k)<total*1e-6) k=data[worst].xyz;
            // Invert a 128-chord length approximation in one forward pass.
            // The probes arrive in order, so no per-lane lookup table is needed.
            float prior=1e30;
            for (int iter=0; iter<=5; ++iter) {
                vec3 prev=a;
                float len=0;
                for (int j=1; j<=128; ++j) {
                    vec3 next=bezier(a,k,b,float(j)/128);
                    len+=distance(prev,next);
                    prev=next;
                }
                float e=0, d0=0, d1=0;
                uint at=lo;
                int seg=0;
                vec3 delta=vec3(0);
                prev=a;
                for (uint i=lo; i<hi; ++i) {
                    vec4 q=data[i], r=data[i+1];
                    float ds=r.w-q.w;
                    if (ds<=0) continue;
                    for (int j=0; j<=4; ++j) {
                        float s=float(j)*0.25;
                        float t=(q.w-start.w+s*ds)/total;
                        while (seg<128 && (seg==0 || d1<t*len)) {
                            ++seg;
                            vec3 next=bezier(a,k,b,float(seg)/128);
                            d0=d1;
                            d1+=distance(prev,next);
                            prev=next;
                        }
                        float u=(float(seg-1)+clamp((t*len-d0)/max(d1-d0,1e-10),0,1))/128;
                        vec3 diff=mix(q.xyz,r.xyz,s)-bezier(a,k,b,u);
                        float err=length(diff);
                        if (err>e) {
                            e=err;
                            at=i+uint(j>=2);
                        }
                        float w=ds*((j==0 || j==4) ? 0.125 : 0.25)/total;
                        delta+=diff*(w*2*t*(1-t));
                    }
                }
                if (e>=prior) break;
                prior=e;
                if ((returning && iter==0) || e*pc.fit.y < peak*(kind==3 ? pc.fit.y : 1)) {
                    kind=3;
                    model=vec4(k,0);
                    peak=e;
                    worst=at;
                }
                if (e<=tol) break;
                k+=delta/max(denom,1e-12);
            }
        }
    }

    // Split at peak residual unless it would strand a tiny piece at an end.
    uint split=0;
    if (depth<cap && peak>tol && hi>lo+1 && halfway>lo) {
        float f=(data[worst].w-start.w)/total;
        split=(f>0.24 && f<0.76) ? worst : halfway;
        tree.span[left]=uvec4(lo,split,0,0);
        tree.span[left+1]=uvec4(split,hi,0,0);
    }
    tree.span[node]=uvec4(lo,hi,kind,split);
    tree.model[node]=model;
    tree.peak[node]=peak;
}

void main() {
    uint lane=gl_LocalInvocationIndex;
    uint id=gl_WorkGroupID.x;
    bool diagnostic=pc.batch.w>0;
    uint view=uint(pc.fit.w);
    uint batchCount=diagnostic || view==2 ? uint(pc.batch.y) : 1;
    if (id>=batchCount) EmitMeshTasksEXT(0,1,1);
    uint stroke=(diagnostic ? uint(pc.batch.x) : view)+id;
    uvec2 path=uvec2(data[stroke].xy);
    if (path.y<2 || path.y>1025 || path.x+path.y>uint(pc.batch.z))
    EmitMeshTasksEXT(0,1,1);
    uint cap=min(6u,uint(pc.fit.z));
    if (lane==0) {
        tree.stroke=stroke;
        tree.span[0]=uvec4(path.x,path.x+path.y-1,0,0);
    }
    barrier();
    for (uint d=0; d<=cap; ++d) {
        uint count=1u<<d;
        for (uint i=lane; i<count; i+=32) fitNode(count-1+i,d,cap);
        barrier();
    }

    // Compact visible nodes. A root retained at a coarser level is reused
    // even when several cuts are shown at once. Source jobs use bit 7.
    if (lane==0) {
        uint used=0;
        uint rows=pc.fit.w==0 && pc.batch.w==0 ? 4 : 1;
        for (uint row=0; row<rows; ++row) {
            uint depth=rows==1 ? cap : min(2*row,cap);
            if ((uint(pc.camera.z)&1u)!=0 && pc.batch.w==0) {
                for (uint i=0; i<path.y-1; i+=32)
                tree.jobs[used++]=(row<<8)|128u|(i/32);
            }
            for (uint i=0; i<(2u<<depth)-1; ++i) {
                uvec4 span=tree.span[i];
                if (span.z!=0 && (span.w==0 || i>=(1u<<depth)-1 || pc.batch.w!=0))
                tree.jobs[used++]=(row<<8)|i;
            }
        }
        tree.used=used;
    }
    barrier();
    EmitMeshTasksEXT(tree.used,1,1);
}
