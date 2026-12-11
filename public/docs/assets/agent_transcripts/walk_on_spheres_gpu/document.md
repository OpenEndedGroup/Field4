# Field Document: walk_on_spheres_gpu

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. one walk

<!-- field-box id="wos_walk" index="0" -->

```edn [field-box id="wos_walk" role="properties"]
{"id" "wos_walk" "index" 0 "name" "one walk" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "one walk" "_tombstone" false "frame" #afield/rect [40.0 600.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "wos_walk_code_.kt" "lines" 117 "characters" 4503 "sha256" "287528b155ea7ef477449e273418a328f1d089f5661f2260555ef4cf2e9db308"}]}
```

```kotlin [field-property box="wos_walk" name="code" path="wos_walk_code_.kt"]
import afield.graphics.render.color
import afield.graphics.render.thickness
import afield.simulation.pde.*
import kotlin.random.Random

// a circle as a closed polyline
fun ring(cx: Double, cy: Double, r: Double) =
    FLine().also { f ->
        for (k in 0..64) {
            val a = 2 * PI * k / 64
            if (k == 0) f.moveTo(cx + r * cos(a), cy + r * sin(a)) else f.lineTo(cx + r * cos(a), cy + r * sin(a))
        }
    }

// The same square as the GPU solve: top +1, bottom -1, sides 0, a hot disk and a cold one.
val boundary = WosBoundary.pieces(
    [
        FLine().moveTo(-1, 1).lineTo(1, 1) to 1.0,
        FLine().moveTo(-1, -1).lineTo(1, -1) to -1.0,
        FLine().moveTo(-1, -1).lineTo(-1, 1) to 0.0,
        FLine().moveTo(1, -1).lineTo(1, 1) to 0.0,
        ring(0.35, -0.2, 0.28) to 1.0,
        ring(-0.45, 0.4, 0.15) to -1.0,
    ],
)
val wos = WalkOnSpheres(boundary, epsilon = 0.01)
val startX = -0.15
val startY = -0.45
val answer = wos.solve(startX, startY, 20000)

// square coordinates to the picture's: 150 px per unit, y up
val s = 150.0
fun at(x: Double, y: Double) = vec(x * s, -y * s)
fun tint(v: Double) =
    if (v > 0.5) vec(0.80, 0.20, 0.15, 1.0) else if (v < -0.5) vec(0.13, 0.35, 0.75, 1.0) else vec(0.5, 0.5, 0.5, 1.0)

val walls = [
    FLine().moveTo(at(-1.0, 1.0)).lineTo(at(1.0, 1.0)).also { it.color = tint(1.0) },
    FLine().moveTo(at(-1.0, -1.0)).lineTo(at(1.0, -1.0)).also { it.color = tint(-1.0) },
    FLine().moveTo(at(-1.0, -1.0)).lineTo(at(-1.0, 1.0)).also { it.color = tint(0.0) },
    FLine().moveTo(at(1.0, -1.0)).lineTo(at(1.0, 1.0)).also { it.color = tint(0.0) },
    ring(0.35 * s, 0.2 * s, 0.28 * s).also {
        it.color = tint(1.0)
        it.filled = true
    },
    ring(-0.45 * s, -0.4 * s, 0.15 * s).also {
        it.color = tint(-1.0)
        it.filled = true
    },
].onEach { it.thickness = 3.0 }

val random = Random(11)
val done = ArrayList<WosTrace>()
var current = wos.trace(startX, startY, random)
var step = 0
var lastStep = System.nanoTime()

fun dot(x: Double, y: Double, r: Double, c: Vec4) = ring(at(x, y).x.d, at(x, y).y.d, r).also {
    it.color = c
    it.filled = true
}

// The first three walks go one jump at a time; then whole walks arrive quickly and the running mean
// settles. After 200 walks it starts again from none.
loop {
    val slow = done.size < 3
    val now = System.nanoTime()
    if (now - lastStep > (if (slow) 0.4e9 else 0.04e9)) {
        lastStep = now
        if (step <= current.steps.size) step++
        else {
            done += current
            if (done.size >= 200) done.clear()
            current = wos.trace(startX, startY, random)
            step = if (done.size < 3) 0 else current.steps.size + 1
        }
    }

    val picture = ArrayList<FLine>(walls)
    // earlier walks, faint: the points they jumped through
    for (w in done.takeLast(40)) {
        val path = FLine().moveTo(at(startX, startY))
        w.steps.drop(1).forEach { path.lineTo(at(it.x, it.y)) }
        path.lineTo(at(w.endX, w.endY))
        path.color = vec(1.0, 1.0, 1.0, 0.15)
        picture += path
        picture += dot(w.endX, w.endY, 2.5, tint(w.value))
    }
    // this walk: each largest empty circle, and the jump to a random point on its rim
    val shown = current.steps.take(step)
    for ((i, c) in shown.withIndex()) {
        picture +=
            ring(c.x * s, -c.y * s, c.r * s).also {
                it.color = vec(1.0, 1.0, 1.0, if (i == shown.size - 1) 0.8 else 0.25)
            }
        val next = current.steps.getOrNull(i + 1)
        val to = if (next != null) at(next.x, next.y) else at(current.endX, current.endY)
        picture +=
            FLine().moveTo(at(c.x, c.y)).lineTo(to).also {
                it.color = vec(1.0, 0.85, 0.3, 1.0)
                it.thickness = 1.5
            }
    }
    val reached = step > current.steps.size
    if (reached) picture += dot(current.endX, current.endY, 6.0, tint(current.value))
    picture += dot(startX, startY, 4.0, vec(1.0, 1.0, 1.0, 1.0))
    lines(picture, channel = "walk", w = 420.0, h = 420.0)

    val n = done.size + (if (reached) 1 else 0)
    val total = done.sumOf { it.value } + (if (reached) current.value else 0.0)
    val mean = if (n > 0) "%.3f".format(total / n) else "–"
    display(
        "mean",
        "<div style='font:14px monospace; white-space:nowrap'>walks finished: $n &nbsp; running mean: $mean &nbsp; " +
            "(20 000 walks: ${"%.3f".format(answer)})</div>",
    )
}
```

## 2. renderer

<!-- field-box id="agent_graphics_context" index="1" -->

```edn [field-box id="agent_graphics_context" role="properties"]
{"id" "agent_graphics_context" "index" 1 "name" "renderer" "parents" ["root"] "children" ["wos_solve"] "properties" {"children" #{#afield/box "wos_solve"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "agent_graphics_context_code_.kt" "lines" 15 "characters" 327 "sha256" "6931b940ce3fb408d362e92eb212aa4f5cc538d35a36b1fa9121868a39260ee1"}]}
```

```kotlin [field-property box="agent_graphics_context" name="code" path="agent_graphics_context_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
Options.profiling = false

once.renderer {
    window = Window("Field", initialDimensions = Rect(80.0, 80.0, 720.0, 720.0))
    Renderer(window)
}

println("agent graphics renderer ready")
start(renderer::run)
```

## 3. wos solve

<!-- field-box id="wos_solve" index="2" -->

### Narrative

From `code`

Walk on Spheres on the GPU, with the boundary taken from the drawing layer.

Every pixel of a 640 x 640 float target runs random walks and adds them to what earlier frames found,
so the Laplace solution sharpens while you watch. Red holds the running sum, alpha the walk count;
`wos view` divides them.

The square's edges are FLines in this code: top held at +1, bottom at -1, sides at 0. The disks are
drawn: open the drawing layer (Alt+D) and every ellipse or stroke inside the frame this box draws
becomes boundary, red ones held at +1, blue ones at -1, any other colour at 0. Drag one, draw one,
delete one: the boundary is uploaded again and the sums start from zero. Running this box again puts
the two starting disks back where they began.

```edn [field-box id="wos_solve" role="properties"]
{"id" "wos_solve" "index" 2 "name" "wos solve" "parents" ["root" "agent_graphics_context"] "children" ["wos_view"] "properties" {"children" #{#afield/box "wos_view"} "parents" #{#afield/box "root" #afield/box "agent_graphics_context"} "name" "wos solve" "_tombstone" false "frame" #afield/rect [40.0 200.0 300.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "wos_solve_vertex_.glsl" "lines" 14 "characters" 297 "sha256" "e241bbc75d66ab0ab255016805394cee8ccbac5e3f205051f57254fb6863ab28"} {"name" "fragment" "language" "glsl" "path" "wos_solve_fragment_.glsl" "lines" 80 "characters" 2579 "sha256" "01b3c8afc97b09c10a8f32b11199c73732bc4880af0007e5a6101355634c3e7d"} {"name" "code" "language" "kotlin" "path" "wos_solve_code_.kt" "lines" 175 "characters" 6479 "sha256" "650c8022280d1f00a5c07e62b1839b7b0fc73eaa994be4f5cc2892e37b9d8e10"}]}
```

```glsl [field-property box="wos_solve" name="vertex" path="wos_solve_vertex_.glsl"]
#version 450
layout (location = 0) in vec3 pos;
layout (location = 0) out vec2 domain;

layout(push_constant) uniform Push {
    vec4 state;
} pc;

void main()
{
    // the target spans the square [-1, 1]^2 the boundary is described in
    domain = pos.xy;
    gl_Position = vec4(pos.xy, 0, 1);
}
```

```glsl [field-property box="wos_solve" name="fragment" path="wos_solve_fragment_.glsl"]
#version 450
layout(location = 0) in vec2 domain;
layout(location = 0) out vec4 outColor;

// state.x: frames since the boundary last changed, state.y: walks per pixel this frame
layout(push_constant) uniform Push {
    vec4 state;
} pc;

layout(set = 0, binding = 0) uniform sampler2D wosPrevious;

// The boundary, written by the box from FLines: header.x segments, each two vec4s,
// (ax, ay, bx, by) then (value at a, value at b, -, -).
layout(std430, set = 0, binding = 1) readonly buffer Boundary {
    vec4 header;
    vec4 segments[2048];
} boundary;

uint hash(uint x) {
    x ^= x >> 16u;
    x *= 0x7feb352du;
    x ^= x >> 15u;
    x *= 0x846ca68bu;
    x ^= x >> 16u;
    return x;
}

float random01(inout uint s) {
    s = hash(s);
    return float(s) / 4294967295.0;
}

// Distance to the nearest boundary segment and the Dirichlet value at the closest point on it.
vec2 closest(vec2 p) {
    int n = int(boundary.header.x);
    vec2 best = vec2(1e9, 0.0);
    for (int i = 0; i < n; i++) {
        vec4 s = boundary.segments[2 * i];
        vec2 v = boundary.segments[2 * i + 1].xy;
        vec2 d = s.zw - s.xy;
        float t = clamp(dot(p - s.xy, d) / max(dot(d, d), 1e-12), 0.0, 1.0);
        float dist = length(s.xy + t * d - p);
        if (dist < best.x) best = vec2(dist, mix(v.x, v.y, t));
    }
    return best;
}

// One walk on spheres: jump to a random point on the largest empty circle until within epsilon
// of the boundary, and return the boundary value found there.
float walk(vec2 x, inout uint seed) {
    for (int i = 0; i < 64; i++) {
        vec2 c = closest(x);
        if (c.x < 2e-3) return c.y;
        float a = 6.2831853 * random01(seed);
        x += c.x * vec2(cos(a), sin(a));
    }
    return closest(x).y;
}

void main() {
    ivec2 px = ivec2(gl_FragCoord.xy);
    vec2 p = domain;
    int frame = int(pc.state.x);
    int walks = int(pc.state.y);

    uint seed = hash(uint(px.x) + 4099u * uint(px.y)) ^ hash(uint(frame) * 747796405u + 1u);
    float sum = 0.0;
    float sumSq = 0.0;
    for (int w = 0; w < walks; w++) {
        float u = walk(p, seed);
        sum += u;
        sumSq += u * u;
    }

    // The first frames after a change write fresh sums, so both halves of the ping-pong start from
    // zero; later frames add to the previous image. A never-written image can hold NaNs: drop those.
    vec4 previous = frame <= 2 ? vec4(0.0) : texelFetch(wosPrevious, px, 0);
    if (any(isnan(previous)) || any(isinf(previous))) previous = vec4(0.0);
    outColor = previous + vec4(sum, sumSq, 0.0, float(walks));
}
```

```kotlin [field-property box="wos_solve" name="code" path="wos_solve_code_.kt"]
/*
Walk on Spheres on the GPU, with the boundary taken from the drawing layer.

Every pixel of a 640 x 640 float target runs random walks and adds them to what earlier frames found,
so the Laplace solution sharpens while you watch. Red holds the running sum, alpha the walk count;
`wos view` divides them.

The square's edges are FLines in this code: top held at +1, bottom at -1, sides at 0. The disks are
drawn: open the drawing layer (Alt+D) and every ellipse or stroke inside the frame this box draws
becomes boundary, red ones held at +1, blue ones at -1, any other colour at 0. Drag one, draw one,
delete one: the boundary is uploaded again and the sums start from zero. Running this box again puts
the two starting disks back where they began.
*/
import afield.simulation.pde.*
import afield.ui.notation.*
import org.lwjgl.vulkan.VK10.*

prop<PingPongRenderToTexture>(wosTarget) = PingPongRenderToTexture {
    width = 640
    height = 640
    format = VK_FORMAT_R32G32B32A32_SFLOAT
    clearFirst = false
    useDepth = false
}

// last frame's sums, read by this box's fragment shader as `sampler2D wosPrevious`
prop<HasImageView>(wosPrevious) = wosTarget.otherImageView
renderer.renderList += "wosTarget" to wosTarget

val module = moduleHere {
    +wosTarget
    // alpha holds the walk count, not coverage, so write it straight through
    blend = false
}
val mesh = Mesh()
module += "wosMesh" to mesh
wosTarget += "wos" to module

// How many walks each pixel gets per second; a GPU could do far more, but then the
// noise is gone before you see it. Set it to 0 to run as fast as the GPU allows.
var walksPerSecond = 40.0

// Restart from zero every this many seconds (0: never), and move the hot disk to its next
// place every this many seconds (0: leave it where it is drawn).
var restartEvery = 0.0
var moveEvery = 0.0

// The fixed walls of the square [-1, 1]², each held at one value.
val walls = [
    FLine().moveTo(-1, 1).lineTo(1, 1) to 1.0,
    FLine().moveTo(-1, -1).lineTo(1, -1) to -1.0,
    FLine().moveTo(-1, -1).lineTo(-1, 1) to 0.0,
    FLine().moveTo(1, -1).lineTo(1, 1) to 0.0,
]

// Where the square sits in the drawing layer, in world coordinates, beside this box.
val pad = Rect(frame.x + frame.w + 60, frame.y, 360.0, 360.0)
val space = notation.space(pad, x = -1.0..1.0, y = 1.0..-1.0)

// The frame, and the two starting disks unless something is already drawn inside it.
notation("wos frame") {
    rect(pad.x, pad.y, pad.w, pad.h, stroke = "#868e96")
}
fun drawnInside() = notation.marks.filter {
    val c = it.center
    it.kind != MarkType.RECTANGLE && c.x >= pad.x && c.x <= pad.x + pad.w && c.y >= pad.y && c.y <= pad.y + pad.h
}
if (drawnInside().isEmpty()) {
    notation("wos disks") {
        val hot = space.toWorld(0.35, -0.2)
        val cold = space.toWorld(-0.45, 0.4)
        ellipse(hot.x - 0.28 * 180, hot.y - 0.28 * 180, 0.56 * 180, 0.56 * 180, name = "hot", stroke = "#e03131")
        ellipse(cold.x - 0.15 * 180, cold.y - 0.15 * 180, 0.3 * 180, 0.3 * 180, name = "cold", stroke = "#1971c2")
    }
}

// red (+1), blue (-1) or anything else (0), from a mark's stroke colour
fun valueOf(stroke: String): Double {
    val hex = stroke.removePrefix("#")
    if (hex.length < 6) return 0.0
    val r = hex.substring(0, 2).toInt(16)
    val b = hex.substring(4, 6).toInt(16)
    return if (r > b + 40) 1.0 else if (b > r + 40) -1.0 else 0.0
}

// a drawn mark as an FLine in the square's coordinates, closed if it is a shape
fun inSquare(mark: Mark): FLine {
    val points = mark.toFLine().sampleByDistance(3f)
    val line = FLine()
    points.forEachIndexed { i, p ->
        val q = space.toSpace(vec(p.x.toDouble(), p.y.toDouble()))
        if (i == 0) line.moveTo(q.x, q.y) else line.lineTo(q.x, q.y)
    }
    if (mark.kind != MarkType.STROKE && points.isNotEmpty()) {
        val q = space.toSpace(vec(points[0].x.toDouble(), points[0].y.toDouble()))
        line.lineTo(q.x, q.y)
    }
    return line
}

var needsReset = true

// Write the walls and every drawn mark into the shader's `Boundary` buffer, and restart the sums.
fun upload() {
    val boundary = WosBoundary.pieces(walls + drawnInside().map { inSquare(it) to valueOf(it.stroke) })
    module.Boundary.mapAndWrite {
        add(minOf(boundary.size, 1024), 0, 0, 0)
        var n = 0
        boundary.forEachSegment { ax, ay, bx, by, va, vb ->
            if (n++ < 1024) add(ax, ay, bx, by, va, vb, 0, 0)
        }
    }
    needsReset = true
}
upload()

// a hand edit in the drawing layer: upload the new boundary
notation.onChange { upload() }

// Walks this frame: enough to keep up with walksPerSecond since the last reset.
var startedAt = 0L
var startNanos = 0L
var walksDone = 0L
var walksNow = 0
var lastFrame = -1L
mesh.state = {
    val f = renderer.frameCounter
    if (f != lastFrame) {
        lastFrame = f
        val now = System.nanoTime()
        if (restartEvery > 0 && now - startNanos > restartEvery * 1e9) needsReset = true
        if (needsReset) {
            needsReset = false
            startedAt = f
            startNanos = now
            walksDone = 0
        }
        val due = if (walksPerSecond <= 0) walksDone + 4 else 1 + ((now - startNanos) / 1e9 * walksPerSecond).toLong()
        walksNow = (due - walksDone).coerceIn(0, 8).toInt()
        walksDone += walksNow
    }
    vec(f - startedAt, walksNow, 0, 0)
}

// one triangle covering the target
mesh.set(3, 1) {
    pos.add(-1, -1, 0, 3, -1, 0, -1, 3, 0)
    tri.add(0, 1, 2)
}

/*
This box is launched, not run once: the loop below runs every frame for as long as it is running.
Optionally move the hot disk around a circle through the drawing layer, which is the same path
a drag takes: edit the mark, then upload what is drawn.
*/
val stops = [vec(0.35, -0.2), vec(-0.35, -0.45), vec(0.05, 0.05), vec(0.45, 0.45)]
var stop = 0
var movedAt = System.nanoTime()
loop {
    if (moveEvery > 0 && System.nanoTime() - movedAt > moveEvery * 1e9) {
        movedAt = System.nanoTime()
        stop = (stop + 1) % stops.size
        // the first red mark inside the square
        val hot = drawnInside().firstOrNull { valueOf(it.stroke) > 0 }
        if (hot != null) {
            val at = space.toWorld(stops[stop].x.d, stops[stop].y.d)
            notation.edit(hot) {
                x = at.x.d - width / 2
                y = at.y.d - height / 2
            }
            upload()
            println("moved the hot disk to ${stops[stop]}")
        }
    }
}
```

## 4. wos view

<!-- field-box id="wos_view" index="3" -->

### Narrative

From `code`

Show the running Walk on Spheres estimate from the parent `wos_solve`: sum / count per pixel,
coloured blue (-1) through white to red (+1) with contour lines every 0.1.

```edn [field-box id="wos_view" role="properties"]
{"id" "wos_view" "index" 3 "name" "wos view" "parents" ["root" "wos_solve"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "wos_solve"} "name" "wos view" "_tombstone" false "frame" #afield/rect [40.0 360.0 300.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "wos_view_vertex_.glsl" "lines" 15 "characters" 417 "sha256" "f46a0b637551af2e1ad96b5f8d05ae2f12a38d0ebc03b354c2901af1eb273e3b"} {"name" "fragment" "language" "glsl" "path" "wos_view_fragment_.glsl" "lines" 34 "characters" 1089 "sha256" "381fe421fc68a03fe54dafcb7fd989bd4d4a678bcaba9b210138744d57fccbd3"} {"name" "code" "language" "kotlin" "path" "wos_view_code_.kt" "lines" 17 "characters" 607 "sha256" "03fbf81ee89d58eef2ae6c93b350b8d9bcebe203f88fa0d051ab973f55537d2f"}]}
```

```glsl [field-property box="wos_view" name="vertex" path="wos_view_vertex_.glsl"]
#version 450
layout (location = 0) in vec3 pos;
layout (location = 0) out vec2 tc;

layout(push_constant) uniform Push {
    vec4 shape;
} pc;

void main()
{
    // the target's +y is up; flip so its top edge is at the top of the window
    // and widen x by the window's aspect so the square domain stays square, centred
    tc = vec2(pos.x * pc.shape.x, -pos.y) * 0.5 + 0.5;
    gl_Position = vec4(pos.xy, 0, 1);
}
```

```glsl [field-property box="wos_view" name="fragment" path="wos_view_fragment_.glsl"]
#version 450
layout(location = 0) in vec2 tc;
layout(location = 0) out vec4 outColor;

layout(set = 0, binding = 0) uniform sampler2D wosResult;

vec3 diverging(float u) {
    vec3 cold = vec3(0.13, 0.35, 0.75);
    vec3 hot = vec3(0.80, 0.20, 0.15);
    return u < 0.0 ? mix(vec3(0.97), cold, -u) : mix(vec3(0.97), hot, u);
}

void main() {
    if (any(lessThan(tc, vec2(0.0))) || any(greaterThan(tc, vec2(1.0)))) {
        outColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec4 s = texture(wosResult, tc);
    if (s.a <= 0.0) {
        outColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    // a strip along the bottom: walks per pixel so far, on a log scale, full at 1024
    if (tc.y > 0.985) {
        float filled = log2(s.a + 1.0) / 10.0;
        outColor = vec4(tc.x < filled ? vec3(0.15) : vec3(0.85), 1.0);
        return;
    }
    float u = s.r / s.a;
    vec3 c = diverging(clamp(u, -1.0, 1.0));
    float band = abs(fract(u * 10.0 + 0.5) - 0.5) / max(fwidth(u * 10.0), 1e-4);
    c *= mix(0.6, 1.0, clamp(band, 0.0, 1.0));
    outColor = vec4(c, 1.0);
}
```

```kotlin [field-property box="wos_view" name="code" path="wos_view_code_.kt"]
// Show the running Walk on Spheres estimate from the parent `wos_solve`: sum / count per pixel,
// coloured blue (-1) through white to red (+1) with contour lines every 0.1.
prop<HasImageView>(wosResult) = wosTarget.thisImageView

val module = moduleHere()
val mesh = Mesh()
module += "wosViewMesh" to mesh
renderer += "wosView" to module

// the window's width over its height, so the view keeps the domain square
mesh.shape = { vec(window.width.toDouble() / window.height, 0, 0, 0) }

// one triangle covering the window
mesh.set(3, 1) {
    pos.add(-1, -1, 0, 3, -1, 0, -1, 3, 0)
    tri.add(0, 1, 2)
}
```

