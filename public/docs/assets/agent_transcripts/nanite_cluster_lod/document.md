# Field Document: nanite_cluster_lod

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 7 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. triangles against threshold

<!-- field-box id="lod_counts" index="0" -->

```edn [field-box id="lod_counts" role="properties"]
{"id" "lod_counts" "index" 0 "name" "triangles against threshold" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "triangles against threshold" "_tombstone" false "frame" #afield/rect [40.0 2600.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lod_counts_code_.kt" "lines" 12 "characters" 595 "sha256" "d37f2f46865a303b4ddd603e5b25ba2d5eb8d8c910037be56e6a6aaa994e7a41"}]}
```

```kotlin [field-property box="lod_counts" name="code" path="lod_counts_code_.kt"]
val (pos, idx) = ClusterLod.torus(384, 192)
val dag = ClusterLod.build(pos, idx)
val thresholds = (0..40).map { 1e-5 * Math.pow(10.0, it / 10.0) }
val tris = thresholds.map { t -> dag.cut(t.toFloat()).sumOf { it.triangleCount } }
val chart = Chart(title = "triangles drawn", xLabel = "object-space error threshold", yLabel = "triangles")
chart.xKind = ScaleKind.LOG
chart.yKind = ScaleKind.LOG
chart.line("cut", thresholds, tris)
showChart(chart)
println(
    "${idx.size / 3} triangles, ${dag.levels} levels; ${tris.first()} at ${thresholds.first()}, ${tris.last()} at ${thresholds.last()}",
)
```

## 2. renderer

<!-- field-box id="agent_graphics_context" index="1" -->

```edn [field-box id="agent_graphics_context" role="properties"]
{"id" "agent_graphics_context" "index" 1 "name" "renderer" "parents" ["root"] "children" ["lod_draw"] "properties" {"children" #{#afield/box "lod_draw"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "agent_graphics_context_code_.kt" "lines" 15 "characters" 275 "sha256" "e90393b044932ad7e022f5505bec768466f0d819aaa553c877bfe061d981c6d2"}]}
```

```kotlin [field-property box="agent_graphics_context" name="code" path="agent_graphics_context_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
Options.profiling = false

once.renderer {
    window = Window("Field")
    Renderer(window)
}

println("agent graphics renderer ready")
start(renderer::run)
```

## 3. clusters on the GPU

<!-- field-box id="lod_draw" index="2" -->

### Narrative

From `code`

The cluster DAG drawn beneath the renderer, with the cut made on the GPU. ClusterLodView uploads the
DAG once. This box's vertex shader reads it, tests every triangle of every level against the cut
and collapses the ones outside it; its fragment shader colours what is left by cluster. Both are
properties of this box: open them with the property switcher and edit them while it runs.
Back left: the slider's threshold. Back right: eight times it.

```edn [field-box id="lod_draw" role="properties"]
{"id" "lod_draw" "index" 2 "name" "clusters on the GPU" "parents" ["root" "agent_graphics_context"] "children" ["lod_levels" "lod_wire"] "properties" {"children" #{#afield/box "lod_levels" #afield/box "lod_wire"} "parents" #{#afield/box "root" #afield/box "agent_graphics_context"} "name" "clusters on the GPU" "_tombstone" false "frame" #afield/rect [2400.0 40.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lod_draw_code_.kt" "lines" 26 "characters" 1284 "sha256" "9e9f132652e5c77478b645e4569d1be6f5659e582f4c87403219c141a432331f"} {"name" "vertex" "language" "glsl" "path" "lod_draw_vertex_.glsl" "lines" 78 "characters" 2917 "sha256" "be4711d30998b8226a3fcc4679247bdac0e091f70a51b8dc033215a276e197b1"} {"name" "fragment" "language" "glsl" "path" "lod_draw_fragment_.glsl" "lines" 68 "characters" 2502 "sha256" "4f828d524082e1a118deea03ee544e16421bdcf55a4abfe4433eeb28a658f0bf"}]}
```

```kotlin [field-property box="lod_draw" name="code" path="lod_draw_code_.kt"]
/*
The cluster DAG drawn beneath the renderer, with the cut made on the GPU. ClusterLodView uploads the
DAG once. This box's vertex shader reads it, tests every triangle of every level against the cut
and collapses the ones outside it; its fragment shader colours what is left by cluster. Both are
properties of this box: open them with the property switcher and edit them while it runs.
Back left: the slider's threshold. Back right: eight times it.
*/
val (torusPos, torusIdx) = ClusterLod.torus(384, 192)
val view = ClusterLodView(ClusterLod.build(torusPos, torusIdx))
view.camera.at = vec(0.0, 3.4, 3.9)

val module = moduleHere()
renderer += "cluster-lod" to module
// attach each mesh before adding it to the module, so it is never drawn unbound
val near = view.attach(Mesh(renderer, module), place = vec(-1.5, 0.0, -1.3))
val far = view.attach(Mesh(renderer, module), place = vec(1.5, 0.0, -1.3), scale = 8.0)
module += "threshold" to near
module += "eight-times" to far

controlGroup("Cluster LOD") {
    slider("Error threshold (pixels)", min = 0.1, max = 10.0, initialValue = view.pixels) { view.pixels = it }
}
displayOpen("Cluster LOD")
println(
    "${view.gpu.clusterCount} clusters, ${view.gpu.triangleCount} triangles over ${view.dag.levels} levels, uploaded once",
)
```

```glsl [field-property box="lod_draw" name="vertex" path="lod_draw_vertex_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require

// The cluster DAG, uploaded once by ClusterLodView.
layout(std430, buffer_reference) readonly buffer lodVerts {
    vec4 v[];
}; // x, y, z, 1 per vertex
layout(std430, buffer_reference) readonly buffer lodClusters {
    vec4 c[];
}; // four vec4s per cluster
layout(std430, buffer_reference) readonly buffer lodTris {
    vec4 t[];
}; // i0, i1, i2, cluster

layout(push_constant) uniform pcs {
    mat4 p;
    mat4 m;
    vec4 eye; // camera position; w = pixels per unit at distance 1
    vec4 lod; // x = error threshold in pixels, y = seconds, z = clusters, w = triangles
    vec4 place; // where this copy is drawn: xyz = position, w = turn about y in radians
    lodVerts lodVerts;
    lodClusters lodClusters;
    lodTris lodTris;
} pc;

// Where a point of this copy of the mesh lands: turned by place.w about y, then moved to place.xyz.
vec3 toWorld(vec3 p) {
    float c = cos(pc.place.w);
    float s = sin(pc.place.w);
    return vec3(c * p.x + s * p.z, p.y, -s * p.x + c * p.z) + pc.place.xyz;
}

// A cluster's error in pixels, seen from the eye: error over the distance to the nearest point of its sphere.
float projected(float err, vec4 sphere) {
    if (err >= 1e29) return 1e30;
    float d = max(length(toWorld(sphere.xyz) - pc.eye.xyz) - sphere.w, 1e-4);
    return err / d * pc.eye.w;
}

// The cut: drawn when its own error is at most the threshold and its group's is above it.
bool inCut(int c) {
    vec4 self = pc.lodClusters.c[4 * c];
    vec4 parent = pc.lodClusters.c[4 * c + 1];
    vec4 errors = pc.lodClusters.c[4 * c + 2];
    return projected(errors.x, self) <= pc.lod.x && projected(errors.y, parent) > pc.lod.x;
}

// Per-cluster and per-triangle data handed to the fragment shader
layout(location = 0) flat out int clusterId;
layout(location = 1) flat out int level;
layout(location = 2) flat out float selfError;
layout(location = 3) flat out float parentError;
layout(location = 4) flat out int triangleId; // index of the triangle within its cluster
layout(location = 5) out vec3 bary; // barycentric coordinates, for edges
layout(location = 6) out vec3 wpos; // world position

void main() {
    // three vertices per triangle of every level; a triangle outside the cut collapses to nothing
    int tri = gl_VertexIndex / 3;
    int corner = gl_VertexIndex % 3;
    vec4 t = pc.lodTris.t[tri];
    int c = int(t.w);
    if (!inCut(c)) {
        gl_Position = vec4(0.0, 0.0, 2.0, 1.0);
        return;
    }
    vec4 errors = pc.lodClusters.c[4 * c + 2];
    vec4 info = pc.lodClusters.c[4 * c + 3];
    vec3 pos = toWorld(pc.lodVerts.v[int(t[corner])].xyz);
    gl_Position = pc.p * pc.m * vec4(pos, 1.0);
    clusterId = c;
    level = int(errors.z);
    selfError = errors.x;
    parentError = errors.y;
    triangleId = tri - int(info.x);
    bary = vec3(corner == 0, corner == 1, corner == 2);
    wpos = pos;
}
```

```glsl [field-property box="lod_draw" name="fragment" path="lod_draw_fragment_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require

// The cluster DAG, uploaded once by ClusterLodView.
layout(std430, buffer_reference) readonly buffer lodVerts {
    vec4 v[];
}; // x, y, z, 1 per vertex
layout(std430, buffer_reference) readonly buffer lodClusters {
    vec4 c[];
}; // four vec4s per cluster
layout(std430, buffer_reference) readonly buffer lodTris {
    vec4 t[];
}; // i0, i1, i2, cluster

layout(push_constant) uniform pcs {
    mat4 p;
    mat4 m;
    vec4 eye; // camera position; w = pixels per unit at distance 1
    vec4 lod; // x = error threshold in pixels, y = seconds, z = clusters, w = triangles
    vec4 place; // where this copy is drawn: xyz = position, w = turn about y in radians
    lodVerts lodVerts;
    lodClusters lodClusters;
    lodTris lodTris;
} pc;

// Where a point of this copy of the mesh lands: turned by place.w about y, then moved to place.xyz.
vec3 toWorld(vec3 p) {
    float c = cos(pc.place.w);
    float s = sin(pc.place.w);
    return vec3(c * p.x + s * p.z, p.y, -s * p.x + c * p.z) + pc.place.xyz;
}

// A cluster's error in pixels, seen from the eye: error over the distance to the nearest point of its sphere.
float projected(float err, vec4 sphere) {
    if (err >= 1e29) return 1e30;
    float d = max(length(toWorld(sphere.xyz) - pc.eye.xyz) - sphere.w, 1e-4);
    return err / d * pc.eye.w;
}

// The cut: drawn when its own error is at most the threshold and its group's is above it.
bool inCut(int c) {
    vec4 self = pc.lodClusters.c[4 * c];
    vec4 parent = pc.lodClusters.c[4 * c + 1];
    vec4 errors = pc.lodClusters.c[4 * c + 2];
    return projected(errors.x, self) <= pc.lod.x && projected(errors.y, parent) > pc.lod.x;
}

layout(location = 0) flat in int clusterId;
layout(location = 1) flat in int level;
layout(location = 2) flat in float selfError;
layout(location = 3) flat in float parentError;
layout(location = 4) flat in int triangleId;
layout(location = 5) in vec3 bary;
layout(location = 6) in vec3 wpos;
layout(location = 0) out vec4 color;

vec3 hue(float h) {
    return clamp(abs(fract(h + vec3(0.0, 2.0, 1.0) / 3.0) * 6.0 - 3.0) - 1.0, 0.0, 1.0);
}

void main() {
    // flat facets from screen-space derivatives
    vec3 n = normalize(cross(dFdx(wpos), dFdy(wpos)));
    float light = 0.35 + 0.65 * abs(dot(n, normalize(vec3(0.4, 0.8, 0.3))));
    // one pastel colour per cluster
    vec3 base = mix(vec3(1.0), hue(fract(float(clusterId) * 0.61803)), 0.7);
    color = vec4(base * light, 1.0);
}
```

## 4. shade by level

<!-- field-box id="lod_levels" index="3" -->

### Narrative

From `code`

Hack 1: colour by DAG level (front left). Draws the DAG of the box above again, through this box's own fragment shader. It has no
vertex shader of its own: shader properties a box does not set are inherited from the box above.

```edn [field-box id="lod_levels" role="properties"]
{"id" "lod_levels" "index" 3 "name" "shade by level" "parents" ["root" "lod_draw"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "lod_draw"} "name" "shade by level" "_tombstone" false "frame" #afield/rect [2400.0 240.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lod_levels_code_.kt" "lines" 8 "characters" 439 "sha256" "0d8ea7f34005bb5ba237ea03dc15112754b00fa85fffd42479c4740559c12406"} {"name" "fragment" "language" "glsl" "path" "lod_levels_fragment_.glsl" "lines" 67 "characters" 2471 "sha256" "e8f66c5c513836b8c8676347391b14bb7f8122b94cb9886e005ece7a86b4b3fa"}]}
```

```kotlin [field-property box="lod_levels" name="code" path="lod_levels_code_.kt"]
/*
Hack 1: colour by DAG level (front left). Draws the DAG of the box above again, through this box's own fragment shader. It has no
vertex shader of its own: shader properties a box does not set are inherited from the box above.
*/
val view = fromContext<ClusterLodView>()
val module = moduleHere()
renderer += "lod-levels" to module
module += "lod-levels" to view.attach(Mesh(renderer, module), place = vec(-1.5, 0.0, 1.3), scale = 3.0)
```

```glsl [field-property box="lod_levels" name="fragment" path="lod_levels_fragment_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require

// The cluster DAG, uploaded once by ClusterLodView.
layout(std430, buffer_reference) readonly buffer lodVerts {
    vec4 v[];
}; // x, y, z, 1 per vertex
layout(std430, buffer_reference) readonly buffer lodClusters {
    vec4 c[];
}; // four vec4s per cluster
layout(std430, buffer_reference) readonly buffer lodTris {
    vec4 t[];
}; // i0, i1, i2, cluster

layout(push_constant) uniform pcs {
    mat4 p;
    mat4 m;
    vec4 eye; // camera position; w = pixels per unit at distance 1
    vec4 lod; // x = error threshold in pixels, y = seconds, z = clusters, w = triangles
    vec4 place; // where this copy is drawn: xyz = position, w = turn about y in radians
    lodVerts lodVerts;
    lodClusters lodClusters;
    lodTris lodTris;
} pc;

// Where a point of this copy of the mesh lands: turned by place.w about y, then moved to place.xyz.
vec3 toWorld(vec3 p) {
    float c = cos(pc.place.w);
    float s = sin(pc.place.w);
    return vec3(c * p.x + s * p.z, p.y, -s * p.x + c * p.z) + pc.place.xyz;
}

// A cluster's error in pixels, seen from the eye: error over the distance to the nearest point of its sphere.
float projected(float err, vec4 sphere) {
    if (err >= 1e29) return 1e30;
    float d = max(length(toWorld(sphere.xyz) - pc.eye.xyz) - sphere.w, 1e-4);
    return err / d * pc.eye.w;
}

// The cut: drawn when its own error is at most the threshold and its group's is above it.
bool inCut(int c) {
    vec4 self = pc.lodClusters.c[4 * c];
    vec4 parent = pc.lodClusters.c[4 * c + 1];
    vec4 errors = pc.lodClusters.c[4 * c + 2];
    return projected(errors.x, self) <= pc.lod.x && projected(errors.y, parent) > pc.lod.x;
}

layout(location = 0) flat in int clusterId;
layout(location = 1) flat in int level;
layout(location = 2) flat in float selfError;
layout(location = 3) flat in float parentError;
layout(location = 4) flat in int triangleId;
layout(location = 5) in vec3 bary;
layout(location = 6) in vec3 wpos;
layout(location = 0) out vec4 color;

vec3 hue(float h) {
    return clamp(abs(fract(h + vec3(0.0, 2.0, 1.0) / 3.0) * 6.0 - 3.0) - 1.0, 0.0, 1.0);
}

void main() {
    vec3 n = normalize(cross(dFdx(wpos), dFdy(wpos)));
    float light = 0.35 + 0.65 * abs(dot(n, normalize(vec3(0.4, 0.8, 0.3))));
    // hack: colour by DAG level instead of cluster -- level 0 (the original mesh) is red
    vec3 base = hue(float(level) * 0.11);
    color = vec4(base * light, 1.0);
}
```

## 5. the cluster DAG

<!-- field-box id="lod_dag" index="4" -->

```edn [field-box id="lod_dag" role="properties"]
{"id" "lod_dag" "index" 4 "name" "the cluster DAG" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "the cluster DAG" "_tombstone" false "frame" #afield/rect [40.0 1400.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lod_dag_code_.kt" "lines" 49 "characters" 1877 "sha256" "0da6f687c3741c15784bd78ff9e51eac937870edc4a188cb5599d869a8378350"}]}
```

```kotlin [field-property box="lod_dag" name="code" path="lod_dag_code_.kt"]
val (pos, idx) = ClusterLod.torus(96, 48)
val dag = ClusterLod.build(pos, idx)
println("${idx.size / 3} triangles, ${dag.clusters.size} clusters in ${dag.levels} levels, ${dag.groups.size} groups")

// One dot per cluster, a row per level; a line from each group member to each cluster the group became.
val threshold = dag.groups.map { it.error }.sorted()[dag.groups.size / 2]
val cut = dag.cut(threshold).map { it.id }.toSet()
val byLevel = dag.clusters.groupBy { it.level }
val width = 1200.0
fun at(c: LodCluster): Vec2 {
    val row = byLevel[c.level]!!
    return vec((row.indexOf(c) + 0.5) * width / row.size, 80.0 + c.level * 110.0)
}

val edges = fline {
    for (g in dag.groups) for (m in g.members) for (o in g.outputs) {
        val a = at(dag.clusters[m])
        val b = at(dag.clusters[o])
        moveTo(a.x, a.y)
        lineTo(b.x, b.y)
    }
    color = vec(0.6, 0.6, 0.6, 0.18)
    thickness = 0.6
}
val dots =
    dag.clusters.map { c ->
        val p = at(c)
        fline {
            circle(p.x, p.y, if (c.id in cut) 6.0 else 3.0)
            filled = true
            color = if (c.id in cut) vec(0.95, 0.55, 0.2, 1.0) else vec(0.45, 0.6, 0.8, 1.0)
        }
    }
// The water line: the cut runs through every level whose clusters have selfError <= t < parentError.
val water = fline {
    val pts =
        (0 until dag.levels).mapNotNull { l ->
            val row = byLevel[l]!!.filter { it.id in cut }
            if (row.isEmpty()) null else l
        }
    moveTo(0.0, 80.0 + pts.average() * 110.0)
    lineTo(width, 80.0 + pts.average() * 110.0)
    color = vec(0.95, 0.55, 0.2, 0.5)
    thickness = 2.0
}
lines([edges, water] + dots, channel = "dag", w = width, h = 80.0 + dag.levels * 110.0, fitToSize = true)
println(
    "cut at error ${threshold.f4}: ${cut.size} clusters, ${dag.cut(threshold).sumOf { it.triangleCount }} triangles",
)
```

## 6. locked borders

<!-- field-box id="lod_crack" index="5" -->

### Narrative

From `code`

A strip of the torus cut in two halves along a seam, each half simplified to a quarter on its own.

```edn [field-box id="lod_crack" role="properties"]
{"id" "lod_crack" "index" 5 "name" "locked borders" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "locked borders" "_tombstone" false "frame" #afield/rect [40.0 200.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lod_crack_code_.kt" "lines" 77 "characters" 2722 "sha256" "67763cd9537f2d1f628c80db83d3495d13197071a740de1b2aceeb92e6a83c14"}]}
```

```kotlin [field-property box="lod_crack" name="code" path="lod_crack_code_.kt"]
// A strip of the torus cut in two halves along a seam, each half simplified to a quarter on its own.
val (pos, idx) = ClusterLod.torus(48, 24)
val half = idx.size / 2
val left = idx.copyOfRange(0, half)
val right = idx.copyOfRange(half, idx.size)

// Unrolled (u, v) grid coordinates of a vertex, for drawing the mesh flat.
fun uv(v: Int) = vec((v / 24) * 20.0, (v % 24) * 20.0)

fun wire(tris: IntArray, color: Vec4, dx: Double) = fline {
    for (t in 0 until tris.size / 3) {
        val a = uv(tris[3 * t])
        val b = uv(tris[3 * t + 1])
        val c = uv(tris[3 * t + 2])
        // skip the triangles that wrap round the torus
        if (a.distance(b) > 100 || b.distance(c) > 100 || a.distance(c) > 100) continue
        moveTo(a.x + dx, a.y)
        lineTo(b.x + dx, b.y)
        lineTo(c.x + dx, c.y)
        lineTo(a.x + dx, a.y)
    }
    this.color = color
    thickness = 1.0
}

// each half simplified to a quarter of its indices, freely and then with its border locked
val target = left.size / 4 / 3 * 3
val freeL = ClusterLod.simplify(pos, left, target, lockBorder = false).first
val freeR = ClusterLod.simplify(pos, right, target, lockBorder = false).first
val lockL = ClusterLod.simplify(pos, left, target, lockBorder = true).first
val lockR = ClusterLod.simplify(pos, right, target, lockBorder = true).first
val orange = vec(0.95, 0.55, 0.2, 1.0)
val blue = vec(0.3, 0.65, 1.0, 1.0)

// Edges used by only one triangle of the two halves together: on a closed torus, every one is a crack.
fun crackEdges(a: IntArray, b: IntArray): List<Pair<Int, Int>> {
    val count = HashMap<Pair<Int, Int>, Int>()
    val all = a + b
    for (t in 0 until all.size / 3) for (e in 0 until 3) {
        val p = all[3 * t + e]
        val q = all[3 * t + (e + 1) % 3]
        count.merge(minOf(p, q) to maxOf(p, q), 1, Int::plus)
    }
    return count.filterValues { it != 2 }.keys.toList()
}

fun red(edges: List<Pair<Int, Int>>, dx: Double) = fline {
    for ((p, q) in edges) {
        val a = uv(p)
        val b = uv(q)
        if (a.distance(b) > 100) continue
        moveTo(a.x + dx, a.y)
        lineTo(b.x + dx, b.y)
    }
    color = vec(1.0, 0.15, 0.2, 1.0)
    thickness = 4.0
}

val freeCracks = crackEdges(freeL, freeR)
val lockCracks = crackEdges(lockL, lockR)
lines(
    [
        wire(freeL, orange, 0.0),
        wire(freeR, blue, 0.0),
        red(freeCracks, 0.0),
        wire(lockL, orange, 1080.0),
        wire(lockR, blue, 1080.0),
        red(lockCracks, 1080.0),
    ],
    channel = "seams",
    w = 2060.0,
    h = 470.0,
    fitToSize = true,
)

println("simplified separately: ${freeCracks.size} cracked edges")
println("with locked borders:   ${lockCracks.size} cracked edges")
```

## 7. triangle edges

<!-- field-box id="lod_wire" index="6" -->

### Narrative

From `code`

Hack 2: each triangle shaded and outlined (front right). Draws the DAG of the box above again, through this box's own fragment shader. It has no
vertex shader of its own: shader properties a box does not set are inherited from the box above.

```edn [field-box id="lod_wire" role="properties"]
{"id" "lod_wire" "index" 6 "name" "triangle edges" "parents" ["root" "lod_draw"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "lod_draw"} "name" "triangle edges" "_tombstone" false "frame" #afield/rect [2400.0 380.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lod_wire_code_.kt" "lines" 8 "characters" 449 "sha256" "38b5ee792148187f6e9b53555ea006654c0f727cb59267223847e055b4726933"} {"name" "fragment" "language" "glsl" "path" "lod_wire_fragment_.glsl" "lines" 70 "characters" 2686 "sha256" "697e3a938fae8e3cd85ced18b2a9bd764f74a1cdf4bee39e908ce55bd4906cd2"}]}
```

```kotlin [field-property box="lod_wire" name="code" path="lod_wire_code_.kt"]
/*
Hack 2: each triangle shaded and outlined (front right). Draws the DAG of the box above again, through this box's own fragment shader. It has no
vertex shader of its own: shader properties a box does not set are inherited from the box above.
*/
val view = fromContext<ClusterLodView>()
val module = moduleHere()
renderer += "lod-wire" to module
module += "lod-wire" to view.attach(Mesh(renderer, module), place = vec(1.5, 0.0, 1.3), scale = 3.0)
```

```glsl [field-property box="lod_wire" name="fragment" path="lod_wire_fragment_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require

// The cluster DAG, uploaded once by ClusterLodView.
layout(std430, buffer_reference) readonly buffer lodVerts {
    vec4 v[];
}; // x, y, z, 1 per vertex
layout(std430, buffer_reference) readonly buffer lodClusters {
    vec4 c[];
}; // four vec4s per cluster
layout(std430, buffer_reference) readonly buffer lodTris {
    vec4 t[];
}; // i0, i1, i2, cluster

layout(push_constant) uniform pcs {
    mat4 p;
    mat4 m;
    vec4 eye; // camera position; w = pixels per unit at distance 1
    vec4 lod; // x = error threshold in pixels, y = seconds, z = clusters, w = triangles
    vec4 place; // where this copy is drawn: xyz = position, w = turn about y in radians
    lodVerts lodVerts;
    lodClusters lodClusters;
    lodTris lodTris;
} pc;

// Where a point of this copy of the mesh lands: turned by place.w about y, then moved to place.xyz.
vec3 toWorld(vec3 p) {
    float c = cos(pc.place.w);
    float s = sin(pc.place.w);
    return vec3(c * p.x + s * p.z, p.y, -s * p.x + c * p.z) + pc.place.xyz;
}

// A cluster's error in pixels, seen from the eye: error over the distance to the nearest point of its sphere.
float projected(float err, vec4 sphere) {
    if (err >= 1e29) return 1e30;
    float d = max(length(toWorld(sphere.xyz) - pc.eye.xyz) - sphere.w, 1e-4);
    return err / d * pc.eye.w;
}

// The cut: drawn when its own error is at most the threshold and its group's is above it.
bool inCut(int c) {
    vec4 self = pc.lodClusters.c[4 * c];
    vec4 parent = pc.lodClusters.c[4 * c + 1];
    vec4 errors = pc.lodClusters.c[4 * c + 2];
    return projected(errors.x, self) <= pc.lod.x && projected(errors.y, parent) > pc.lod.x;
}

layout(location = 0) flat in int clusterId;
layout(location = 1) flat in int level;
layout(location = 2) flat in float selfError;
layout(location = 3) flat in float parentError;
layout(location = 4) flat in int triangleId;
layout(location = 5) in vec3 bary;
layout(location = 6) in vec3 wpos;
layout(location = 0) out vec4 color;

vec3 hue(float h) {
    return clamp(abs(fract(h + vec3(0.0, 2.0, 1.0) / 3.0) * 6.0 - 3.0) - 1.0, 0.0, 1.0);
}

void main() {
    vec3 n = normalize(cross(dFdx(wpos), dFdy(wpos)));
    float light = 0.35 + 0.65 * abs(dot(n, normalize(vec3(0.4, 0.8, 0.3))));
    // hack: every triangle a slightly different shade of its cluster, with its edges drawn
    vec3 base = hue(fract(float(clusterId) * 0.61803)) * (0.75 + 0.25 * fract(float(triangleId) * 0.37));
    vec3 w = fwidth(bary);
    vec3 e = smoothstep(vec3(0.0), w * 1.2, bary);
    float edge = 1.0 - min(min(e.x, e.y), e.z);
    color = vec4(mix(base * light, vec3(0.05), edge), 1.0);
}
```

