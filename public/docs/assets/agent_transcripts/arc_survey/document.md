# Field Document: arc_survey

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 5 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 1   /   Launch renderer

<!-- field-box id="renderer" index="0" -->

```edn [field-box id="renderer" role="properties"]
{"id" "renderer" "index" 0 "name" "1   /   Launch renderer" "parents" ["root"] "children" ["samples"] "properties" {"children" #{#afield/box "samples"} "parents" #{#afield/box "root"} "name" "1   /   Launch renderer" "_tombstone" false "frame" #afield/rect [80.0 75.0 360.0 92.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "renderer_code_.kt" "lines" 19 "characters" 681 "sha256" "b370b93abcdbace233944977bdb7d1a36d6352ecef55562f78e86e1aee47df00"}]}
```

```kotlin [field-property box="renderer" name="code" path="renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

// Launch this box first. The child draws directly into the native window.
prop<Window>(window)
prop<Renderer>(renderer)
Options.enableVR = false
Options.enableHDR = false
Options.profiling = false
Options.validate = true
once.renderer {
    window = Window("Arc Survey", initialDimensions = Rect(90.0, 90.0, 990.0, 810.0))
    Renderer(window)
}
println(renderer.physicalDevice.driverInfo)
check(renderer.device.enableMeshShading && renderer.physicalDevice.driverInfo.contains("(experimental direct mesh)")) {
    "Choose the experimental task + mesh driver."
}
println(renderer.device.meshShaderLimits.toString())
start(renderer::run)
```

## 2. 2   /   Polyline samples

<!-- field-box id="samples" index="1" -->

### Narrative

From `code`

The reference stroke from "A tree of lines, arcs and quadratics" and its spatial relative.
Each path is just a list of xyz positions. Edit these and rerun boxes 2 and 3.

```edn [field-box id="samples" role="properties"]
{"id" "samples" "index" 1 "name" "2   /   Polyline samples" "parents" ["root" "renderer"] "children" ["draw"] "properties" {"children" #{#afield/box "draw"} "parents" #{#afield/box "root" #afield/box "renderer"} "name" "2   /   Polyline samples" "_tombstone" false "frame" #afield/rect [80.0 235.0 360.0 92.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "samples_code_.kt" "lines" 78 "characters" 2802 "sha256" "7896ec3c9ef78f32918d7a1984e7035a475dfaf545698a8562cbb510a0808b04"}]}
```

```kotlin [field-property box="samples" name="code" path="samples_code_.kt"]
// The reference stroke from "A tree of lines, arcs and quadratics" and its spatial relative.
// Each path is just a list of xyz positions. Edit these and rerun boxes 2 and 3.
import afield.math.linalg.Vec3
import kotlin.math.*

val strokes = mutableListOf<List<Vec3>>()
fun wave(t: Double) = 32 * sin(10 * t) + 12 * sin(27 * t) + 2 * sin(91 * t)

strokes.add((0..360).map { i -> vec(i, wave(i / 360.0), 0) })
strokes.add(
    (0..360).map { i ->
        val t = i / 360.0
        vec(i, wave(t), 46 * cos(13 * t + 0.6) + 9 * sin(28 * t) + 4 * sin(56 * t))
    },
)

// A bundle of spatial polylines. Uneven point counts and nonuniform sample spacing.
// These use the reference signal to bend a pleated ribbon in three dimensions.
val layers = 64
for (j in 0 until layers) {
    val u = j.toDouble() / (layers - 1)
    val n = 112 + (j % 7) * 5
    strokes.add(
        (0..n).map { i ->
            val s = i.toDouble() / n
            val t = s + 0.026 * sin(2 * PI * s)
            val angle = 11 * t + 1.6 * sin(5 * t) + 1.25 * u
            val w = (u - 0.5) * (58 + 35 * sin(9 * t + 1))
            vec(
                360 * t + 9 * sin(2 * angle) * sin(PI * t),
                1.37 * wave(t) + w * cos(angle),
                38 * sin(13 * t) + w * sin(angle),
            )
        },
    )
}

// Known cases for the readback box. The circle lies in a tilted plane.
fun circle(turn: Double) =
    (0..90).map { i ->
        val a = turn * i / 90
        vec(12 + 50 * cos(a), 8 + 30 * sin(a), 3 + 40 * sin(a))
    }
strokes.add((0..40).map { i -> vec(i, 2 * i, 3 * i) })
strokes.add(circle(PI / 2))
strokes.add(circle(-1.5 * PI))
strokes.add(
    (0..80).map { i ->
        val t = i / 80.0
        vec(100 * t, 180 * t * (1 - t), 60 * t * (1 - t))
    },
)
strokes.add(listOf(vec(0, 0, 0), vec(10, 10, 10), vec(0, 0, 0)))
strokes.add(List(6) { vec(2, 2, 2) })
strokes.add(emptyList())

// std430 vec4 headers hold offset and count. Each sample is xyz and running
// distance. No control points, split locations or primitive tags go to the GPU.
val packed = FloatArray(4 * (strokes.size + strokes.sumOf { it.size }))
var cursor = strokes.size
for ((id, path) in strokes.withIndex()) {
    require(path.size <= 1025)
    packed[4 * id] = cursor.toFloat()
    packed[4 * id + 1] = path.size.toFloat()
    var distance = 0.0
    for ((i, p) in path.withIndex()) {
        require(p.isFinite())
        if (i > 0) distance += p.distance(path[i - 1])
        packed[4 * cursor] = p.x
        packed[4 * cursor + 1] = p.y
        packed[4 * cursor + 2] = p.z
        packed[4 * cursor + 3] = distance.toFloat()
        cursor++
    }
}
prop<FloatArray>(surveyData) = packed
prop<Int>(surveyLayers) = layers
println("${strokes.size} paths · ${cursor-strokes.size} points · ${packed.size*4} bytes")
```

## 3. 3   /   Fit and draw

<!-- field-box id="draw" index="2" -->

### Narrative

From `code`

Reference: openendedgroup.com/field4/fline_examples/#a-tree-of-lines-arcs-and-quadratics
In this box, 'task' makes the tree. 'mesh' draws its cuts. No CPU fit is uploaded.

```edn [field-box id="draw" role="properties"]
{"id" "draw" "index" 2 "name" "3   /   Fit and draw" "parents" ["root" "samples"] "children" ["report" "meter"] "properties" {"children" #{#afield/box "report" #afield/box "meter"} "parents" #{#afield/box "root" #afield/box "samples"} "name" "3   /   Fit and draw" "_tombstone" false "frame" #afield/rect [80.0 395.0 360.0 92.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "draw_code_.kt" "lines" 185 "characters" 6457 "sha256" "cb1715319b5000c053b704b283e27c5eb2463c1262827de9b768df160094f9b6"} {"name" "task" "language" "glsl" "path" "draw_task_.glsl" "lines" 245 "characters" 9346 "sha256" "b81f096dc1b4a35c7b1fb2b75bf90f2f1b30647b2ffc608e9b1070b5c7ca5647"} {"name" "mesh" "language" "glsl" "path" "draw_mesh_.glsl" "lines" 138 "characters" 5650 "sha256" "b99ca0fb6d360d6b682f554be2a1899e12bcf68d2efbc3d4b3b9a0c772e17582"} {"name" "fragment" "language" "glsl" "path" "draw_fragment_.glsl" "lines" 6 "characters" 119 "sha256" "66215a2d1020f49bc70439e3f19f7429243afddbd4aa9460c74c39995183b63a"}]}
```

```kotlin [field-property box="draw" name="code" path="draw_code_.kt"]
// Reference: openendedgroup.com/field4/fline_examples/#a-tree-of-lines-arcs-and-quadratics
// In this box, 'task' makes the tree. 'mesh' draws its cuts. No CPU fit is uploaded.
import afield.graphics.render.MeshModulePointer
import afield.graphics.vulkan.Target
import afield.math.linalg.Vector4f
import kotlin.math.*

val raw = surveyData
val layers = surveyLayers
val targetWindow = window
val study = meshModuleHere {
    depthTest = false
    depthWrite = false
    ssboSizer = { raw.size * 4 }
    ssboResolver = { it }
}
check(study.current.valid)
study.Paths.mapAndWrite { put(raw) }
val work = MeshMesh(renderer, study)
work.x = layers
var tolerance = 1.5
var overstroke = 8.0
var quadraticCost = 1.35
var cap = 6.0
var view = 1
var source = true
var knots = true
var speed = 0.35
var clock = 0.58
var previous = System.nanoTime()

// Animate source positions only. A moving envelope relaxes the bends locally.
// The SSBO still contains just xyz and cumulative distance. No primitive tags.
val moving = raw.copyOf()
var bend = 1.0
var cycle = 0.0
var offset = 0.0
var rate = 0.08
var turnCamera = false
var lastView = -1
var lastPhase = -1.0
var lastBend = -1.0

fun deform(path: Int, dst: FloatArray, phase: Double, amount: Double) {
    val first = raw[4 * path].toInt()
    val count = raw[4 * path + 1].toInt()
    var length = 0.0
    for (i in 0 until count) {
        val j = (first + i) * 4
        val t = i.toDouble() / (count - 1)
        val u = 2 * PI * (t - phase)
        val w = (0.42 + 0.75 * cos(u)).coerceIn(0.0, 1.0)
        val envelope = w * w * (3 - 2 * w)
        val gain = 1.0 - amount * envelope
        val ripple = amount * (1.0 - envelope)
        dst[j + 1] = (raw[j + 1] * gain + 15 * ripple * sin(13 * t + 4 * PI * phase)).toFloat()
        dst[j + 2] = (raw[j + 2] * gain + 14 * ripple * cos(17 * t - 2 * PI * phase)).toFloat()
        if (i > 0) {
            val dx = dst[j] - dst[j - 4]
            val dy = dst[j + 1] - dst[j - 3]
            val dz = dst[j + 2] - dst[j - 2]
            length += sqrt((dx * dx + dy * dy + dz * dz).toDouble())
        }
        dst[j + 3] = length.toFloat()
    }
}

// Update before Field binds the frame's storage buffer. The task and every
// mesh child (including the grey source overlay) read the same positions.
val frameLock = Any()
var frameView = view
renderer.renderList.preTargets["arc input"] = Target { _, _ ->
    val now = System.nanoTime()
    val dt = ((now - previous) * 1e-9).coerceIn(0.0, 0.1)
    previous = now
    if (turnCamera) clock += speed * dt
    cycle = (cycle + rate * dt) % 1.0
    val phase = (offset + cycle) % 1.0
    val amount = bend
    frameView = view
    if (frameView != lastView || amount != lastBend || (amount > 0 && phase != lastPhase && frameView != 0)) {
        synchronized(frameLock) {
            if (frameView != lastView || amount == 0.0) raw.copyInto(moving)
            if (amount > 0 && frameView != 0) {
                val end = if (frameView == 1) 1 else layers + 1
                for (s in frameView..end) deform(s, moving, phase, amount)
            }
            study.Paths.mapAndWrite { put(moving) }
            lastPhase = phase
            lastBend = amount
            lastView = frameView
        }
    }
}
prop<() -> FloatArray>(surveySnapshot) = { synchronized(frameLock) { moving.copyOf() } }

work.fit = { Vector4f(tolerance.toFloat(), quadraticCost.toFloat(), cap.toInt().toFloat(), frameView.toFloat()) }
work.camera = {
    val h = targetWindow.height.coerceAtLeast(1).toFloat()
    val flags = (if (source) 1 else 0) + (if (knots) 2 else 0)
    Vector4f(clock.toFloat(), targetWindow.width / h, flags.toFloat(), 2f / h)
}
work.batch = { Vector4f((overstroke / 100.0).toFloat(), layers.toFloat(), raw.size / 4f, 0f) }
study += "paths" to work
renderer += "arc survey" to study
prop<MeshModulePointer>(surveyModule) = study
prop<() -> Vector4f>(surveySettings) = {
    Vector4f(tolerance.toFloat(), quadraticCost.toFloat(), cap.toInt().toFloat(), 0f)
}

controlGroup("Fit") {
    button("Four cuts", hoverText = "The reference stroke at depths 0, 2, 4 and 6.") { if (it) view = 0 }
    button("Spatial stroke", hoverText = "A deforming 3D stroke. Try depth 2 with Rotate camera off.") {
        if (it) view = 1
    }
    button("64 spatial strokes", hoverText = "A pleated ribbon. Knots are hidden here.") { if (it) view = 2 }
    slider(
        "Tolerance",
        min = 0.05,
        max = 8.0,
        initialValue = tolerance,
        hoverText = "Maximum distance error in source units. Try 1.5, then 6.0.",
    ) {
        tolerance = it
    }
    slider("Depth cap", min = 0.0, max = 6.0, step = 1.0, initialValue = cap) { cap = it }
    slider(
        "Quadratic cost",
        min = 0.6,
        max = 4.0,
        initialValue = quadraticCost,
        hoverText = "Multiplies the quadratic error in the competition with lines and circles.",
    ) {
        quadraticCost = it
    }
    slider(
        "Overstroke",
        min = 0.0,
        max = 50.0,
        step = 0.5,
        initialValue = overstroke,
        unit = "%",
        hoverText =
            "Continue the curve beyond each knot by this percentage of its parameter range. Zero stops exactly at the knots.",
    ) {
        overstroke = it
    }
    checkbox("Source", initialValue = source) { source = it }
    checkbox("Knots", initialValue = knots) { knots = it }
    slider(
        "Bend",
        min = 0.0,
        max = 1.0,
        initialValue = bend,
        hoverText = "Deform the spatial samples. Zero restores the original points. Four cuts stays fixed.",
    ) {
        bend = it
    }
    slider(
        "Bend rate",
        min = 0.0,
        max = 0.25,
        step = 0.005,
        initialValue = rate,
        hoverText = "Cycles per second. Set to zero to freeze the source.",
    ) {
        rate = it
    }
    slider(
        "Phase offset",
        min = 0.0,
        max = 1.0,
        step = 0.001,
        initialValue = offset,
        hoverText = "Scrub the stroke with Bend rate at zero.",
    ) {
        offset = it
    }
    checkbox("Rotate camera", initialValue = turnCamera) { turnCamera = it }
    slider("Turn", min = 0.0, max = 1.0, initialValue = speed, hoverText = "Spatial rotation in radians per second.") {
        speed = it
    }
}
displayOpen("Fit")
println("Depth 0 / 2 / 4 / 6 from the top. Mint lines, amber arcs, blue quadratics, grey input, white joins.")
```

```glsl [field-property box="draw" name="task" path="draw_task_.glsl"]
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
```

```glsl [field-property box="draw" name="mesh" path="draw_mesh_.glsl"]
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
```

```glsl [field-property box="draw" name="fragment" path="draw_fragment_.glsl"]
#version 460
layout(location = 0) in vec4 tint;
layout(location = 0) out vec4 color;
void main() {
    color = tint;
}
```

## 4. 5   /   Measure scene rate

<!-- field-box id="meter" index="3" -->

### Narrative

From `code`

Launch for a four-second count of scene submissions, including presentation pacing.

```edn [field-box id="meter" role="properties"]
{"id" "meter" "index" 3 "name" "5   /   Measure scene rate" "parents" ["root" "draw"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "draw"} "name" "5   /   Measure scene rate" "_tombstone" false "frame" #afield/rect [500.0 555.0 360.0 92.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "meter_code_.kt" "lines" 10 "characters" 494 "sha256" "5c16def171b2c9c48b70de54bfcc642d106f1d4b5abf55a99784cc41084a9310"}]}
```

```kotlin [field-property box="meter" name="code" path="meter_code_.kt"]
// Launch for a four-second count of scene submissions, including presentation pacing.
val r = renderer
frames {
    val begin = System.nanoTime()
    val before = r.submittedSceneFrames
    while (System.nanoTime() - begin < 4_000_000_000L) if (!frame()) return@frames
    val elapsed = (System.nanoTime() - begin) * 1e-9
    val count = r.submittedSceneFrames - before
    println("$count scenes in ${elapsed.f2} s  ·  ${(count/elapsed).f1} fps  ·  ${r.window.width} × ${r.window.height}")
}
```

## 5. 4   /   Check GPU fits

<!-- field-box id="report" index="4" -->

### Narrative

From `code`

Optional. Launch after drawing. The same shader pair sends the fitted tree
to an RGBA32F target instead of projecting it into the window.

```edn [field-box id="report" role="properties"]
{"id" "report" "index" 4 "name" "4   /   Check GPU fits" "parents" ["root" "draw"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "draw"} "name" "4   /   Check GPU fits" "_tombstone" false "frame" #afield/rect [80.0 555.0 360.0 92.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "report_code_.kt" "lines" 140 "characters" 6090 "sha256" "7416df753ac178786e8a6277850e84bc5c5471d9a6efbc83a450d0c2a41739f3"}]}
```

```kotlin [field-property box="report" name="code" path="report_code_.kt"]
// Optional. Launch after drawing. The same shader pair sends the fitted tree
// to an RGBA32F target instead of projecting it into the window.
import afield.geometry.path.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.vulkan.buffers.*
import afield.graphics.vulkan.targets.RenderToTexture
import afield.math.linalg.Vector4f
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import org.lwjgl.vulkan.VK10.*

val r = renderer
val base = surveyModule.current.parameters
val opts = surveySettings()
val raw = surveySnapshot()
val n = raw[0].toInt()
val rt = RenderToTexture(r) {
    width = 128
    height = 4 * n
    useDepth = false
    format = VK_FORMAT_R32G32B32A32_SFLOAT
    clearColor = Vector4f(0f, 0f, 0f, 0f)
}
val probe = MeshModule(
    parameters(r) {
        task = base.task
        mesh = base.mesh
        fragment = base.fragment
        +rt
        depthTest = false
        depthWrite = false
        srcColor = VK_BLEND_FACTOR_ONE
        dstColor = VK_BLEND_FACTOR_ZERO
        srcAlpha = VK_BLEND_FACTOR_ONE
        dstAlpha = VK_BLEND_FACTOR_ZERO
        ssboResolver = { it }
        ssboSizer = { raw.size * 4 }
    },
).pointer()
check(probe.current.valid)
probe.current.liveUniformStructures.values.single().mapAndWrite { put(raw) }
val checkWork = MeshMesh(r, probe)
checkWork.x = n
checkWork.push.setMembers(probe.current.ti.pushConstants.single().members)
checkWork.push.setPushConstant("fit", opts) { error("fit") }
checkWork.push.setPushConstant("camera", Vector4f(0f, 1f, 0f, 1f)) { error("camera") }
checkWork.push.setPushConstant("batch", Vector4f(0f, n.toFloat(), raw.size / 4f, n.toFloat())) { error("batch") }
probe += "nodes" to checkWork
rt += "diagnostics" to probe
frames {
    r.renderList.preTargets["survey check"] = rt
    try {
        repeat(4) { if (!frame()) return@frames }
        val done = rt.readPixelsAsync()
        val start = System.nanoTime()
        while (!done.isDone) {
            check(System.nanoTime() - start < 10_000_000_000L) { "Readback timeout" }
            if (!frame()) return@frames
        }
        val b = ByteBuffer.wrap(done.get()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        fun read(s: Int, i: Int, j: Int) = b[((4 * n - 1 - 4 * s - j / 4) * 128 + i) * 4 + j % 4]
        fun num(s: Int, i: Int, j: Int) = read(s, i, j).roundToInt()
        val cases = n - 7
        val counts = IntArray(4)
        var nodes = 0
        for (s in 0 until n) {
            val first = raw[s * 4].toInt()
            val last = first + raw[s * 4 + 1].toInt() - 1
            val active = (0..126).filter { num(s, it, 2) != 0 }
            if (last <= first || raw[4 * last + 3] == 0f) {
                check(active.isEmpty())
                continue
            }
            check(0 in active && num(s, 0, 0) == first && num(s, 0, 1) == last) { "missing path $s" }
            for (i in active) {
                val a = num(s, i, 0)
                val z = num(s, i, 1)
                val kind = num(s, i, 2)
                val split = num(s, i, 3)
                val err = read(s, i, 8)
                check(a in first until z && z <= last && kind in 1..3 && err.isFinite() && err >= 0)
                check((4..7).all { read(s, i, it).isFinite() })
                check((0..3).all { abs(read(s, i, it + 12) - raw[4 * a + it]) < 0.002f })
                check(num(s, i, 9) == active.size && num(s, i, 10) == s && num(s, i, 11) == active.size)
                if (i > 0) check(num(s, (i - 1) / 2, 3) != 0)
                if (split != 0) {
                    check(split in (a + 1) until z && err > opts.x)
                    val l = 2 * i + 1
                    check(l in active && l + 1 in active)
                    check(
                        num(s, l, 0) == a &&
                            num(s, l, 1) == split &&
                            num(s, l + 1, 0) == split &&
                            num(s, l + 1, 1) == z,
                    )
                }
                nodes++
            }
        }
        check(num(cases, 0, 2) == 1 && num(cases + 4, 0, 2) == 3)
        for (k in 1..2) {
            check(num(cases + k, 0, 2) == 2)
            check(abs(read(cases + k, 0, 7) - (if (k == 1) PI / 2 else 1.5 * PI)) < 0.003)
        }
        if (abs(opts.x - 1.5) < 0.01 && abs(opts.y - 1.35) < 0.01) check(num(cases + 3, 0, 2) == 3)
        println("Tilted circular sweeps · ${(read(cases+1,0,7)*180/PI).f2}° and ${(read(cases+2,0,7)*180/PI).f2}°")
        println("Verified $nodes nodes, shared endpoints and child counts across $n inputs.")
        val names = listOf("empty", "line", "arc", "parabola")
        val pieces = (0..126).filter { num(1, it, 2) > 0 && num(1, it, 3) == 0 }.sortedBy { num(1, it, 0) }
        println("Spatial stroke at capture · " + pieces.joinToString(" → ") { names[num(1, it, 2)] })
        println("Four cuts reference")
        // Only for comparison. The display never consumes this CPU tree.
        val p = raw[0].toInt()
        val points =
            List(raw[1].toInt()) { i ->
                val j = 4 * (p + i)
                vec(raw[j], raw[j + 1], raw[j + 2])
            }
        val cpu = points.fitCurveTree(
            CurveFit(tolerance = opts.x.toDouble(), costs = CurveCosts(quadratic = opts.y.toDouble())),
        )
        for (row in 0..3) {
            val d = min(2 * row, opts.z.toInt())
            val cut =
                (0 until (2 shl d) - 1).filter { num(0, it, 2) > 0 && (num(0, it, 3) == 0 || it >= (1 shl d) - 1) }
            counts.fill(0)
            cut.forEach { counts[num(0, it, 2)]++ }
            val error = cut.maxOf { read(0, it, 8).toDouble() }
            println(
                "Depth $d · GPU ${cut.size} (L ${counts[1]} A ${counts[2]} Q ${counts[3]}) · peak ${error.f2} · Field ${cpu.cut(depth=d, blendFraction=0.0).nodes.size}",
            )
        }
        println("Arc Survey GPU checks passed")
    } finally {
        r.renderList.preTargets.remove("survey check")
        probe.current.cleanup()
    }
}
```

