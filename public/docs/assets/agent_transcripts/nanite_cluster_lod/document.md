# Field Document: nanite_cluster_lod

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 5 "persistentProperties" ["contents" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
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

The cluster DAG's cut drawn beneath the renderer, each cluster in its own colour, twice: the
left torus at the slider's screen-space error threshold, the right at eight times it. A
cluster is drawn when its error, projected to pixels from the camera, is at most the
threshold and its group's error is above it. A torus's triangles are rebuilt whenever its
cut changes.

```edn [field-box id="lod_draw" role="properties"]
{"id" "lod_draw" "index" 2 "name" "clusters on the GPU" "parents" ["root" "agent_graphics_context"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "agent_graphics_context"} "name" "clusters on the GPU" "_tombstone" false "frame" #afield/rect [2400.0 40.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lod_draw_code_.kt" "lines" 56 "characters" 2013 "sha256" "93773323bde226dd5b176525b439599e8038de10195711f7898c792fb1450140"} {"name" "vertex" "language" "glsl" "path" "lod_draw_vertex_.glsl" "lines" 17 "characters" 373 "sha256" "efe782aae9061d933cce4e7222e4d4bf748126e19a98db2d1c0e881fde609b56"} {"name" "fragment" "language" "glsl" "path" "lod_draw_fragment_.glsl" "lines" 11 "characters" 412 "sha256" "f57243486c63ef23422d9c2f8718d111390b46a9a5dc35617f797e36b6545c61"}]}
```

```kotlin [field-property box="lod_draw" name="code" path="lod_draw_code_.kt"]
/*
The cluster DAG's cut drawn beneath the renderer, each cluster in its own colour, twice: the
left torus at the slider's screen-space error threshold, the right at eight times it. A
cluster is drawn when its error, projected to pixels from the camera, is at most the
threshold and its group's error is above it. A torus's triangles are rebuilt whenever its
cut changes.
*/
val (torusPos, torusIdx) = ClusterLod.torus(384, 192)
val dag = ClusterLod.build(torusPos, torusIdx)

val module = moduleHere()
renderer += "cluster-lod" to module
val camera = Camera()
camera.at = vec(0.0, 2.0, 3.6)

var pixels = 1.0
controlGroup("Cluster LOD") {
    slider("Error threshold (pixels), left", min = 0.1, max = 10.0, initialValue = pixels) { pixels = it }
}
displayOpen("Cluster LOD")

// one Mesh per torus, offset left and right
class Copy(val dx: Float, val scale: Double) {
    val mesh = Mesh()
    var shown = listOf<Int>()
}
val copies = [Copy(-1.5f, 1.0), Copy(1.5f, 8.0)]
for ((i, c) in copies.withIndex()) {
    module += "torus$i" to c.mesh
    c.mesh.p = camera.p
    c.mesh.m = camera.m
}

loop {
    val eye = camera.at
    val projScale = (window.height / (2 * Math.tan(Math.toRadians(30.0)))).toFloat()
    for (c in copies) {
        // the eye relative to this copy, since the DAG lives at the origin
        val cut = dag.cutView((pixels * c.scale).toFloat(), eye.x - c.dx, eye.y, eye.z, projScale)
        val ids = cut.map { it.id }
        if (ids == c.shown) continue
        c.shown = ids
        val (p, col4) = dag.coloredSoup(cut)
        val n = p.size / 3
        c.mesh.set(n, n / 3) {
            for (i in 0 until n) {
                pos.add(p[3 * i] + c.dx, p[3 * i + 1], p[3 * i + 2])
                col.add(col4[4 * i], col4[4 * i + 1], col4[4 * i + 2], 1.0)
            }
            for (t in 0 until n / 3) tri.add(3 * t, 3 * t + 1, 3 * t + 2)
        }
        println("threshold ${(pixels * c.scale).f1} px: ${cut.size} clusters, ${n / 3} triangles")
    }
    frame()
    true
}
```

```glsl [field-property box="lod_draw" name="vertex" path="lod_draw_vertex_.glsl"]
#version 450
layout(location = 0) in vec3 pos;
layout(location = 1) in vec4 col;
layout(location = 0) out vec4 fcol;
layout(location = 1) out vec3 wpos;

// camera matrices from the box, through m.p and m.m
layout(push_constant) uniform matrices {
    mat4 p;
    mat4 m;
} pc;

void main() {
    gl_Position = pc.p * pc.m * vec4(pos, 1);
    fcol = col;
    wpos = pos;
}
```

```glsl [field-property box="lod_draw" name="fragment" path="lod_draw_fragment_.glsl"]
#version 450
layout(location = 0) in vec4 fcol;
layout(location = 1) in vec3 wpos;
layout(location = 0) out vec4 color;

void main() {
    // flat facets from screen-space derivatives, so each triangle reads on top of its cluster colour
    vec3 n = normalize(cross(dFdx(wpos), dFdy(wpos)));
    float light = 0.35 + 0.65 * abs(dot(n, normalize(vec3(0.4, 0.8, 0.3))));
    color = vec4(fcol.rgb * light, 1.0);
}
```

## 4. the cluster DAG

<!-- field-box id="lod_dag" index="3" -->

```edn [field-box id="lod_dag" role="properties"]
{"id" "lod_dag" "index" 3 "name" "the cluster DAG" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "the cluster DAG" "_tombstone" false "frame" #afield/rect [40.0 1400.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lod_dag_code_.kt" "lines" 49 "characters" 1877 "sha256" "0da6f687c3741c15784bd78ff9e51eac937870edc4a188cb5599d869a8378350"}]}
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

## 5. locked borders

<!-- field-box id="lod_crack" index="4" -->

### Narrative

From `code`

A strip of the torus cut in two halves along a seam, each half simplified to a quarter on its own.

```edn [field-box id="lod_crack" role="properties"]
{"id" "lod_crack" "index" 4 "name" "locked borders" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "locked borders" "_tombstone" false "frame" #afield/rect [40.0 200.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lod_crack_code_.kt" "lines" 77 "characters" 2722 "sha256" "67763cd9537f2d1f628c80db83d3495d13197071a740de1b2aceeb92e6a83c14"}]}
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

