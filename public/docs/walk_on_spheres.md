# Walk on Spheres

Walk on Spheres solves Laplace's equation without a grid. To find the solution at one point, take
a random walk: jump to a random point on the largest circle that fits between you and the
boundary, and repeat until you are within a hair of the boundary. The boundary value you land on
is one sample of the answer; the mean of many walks is the answer. Nothing is meshed, so the
boundary can be any shape you can measure a distance to, and each point is solved on its own,
which is exactly what a fragment shader is good at.

The method is Muller's (1956). This page is a first step towards the walks in
[Beyond Spheres and Stars: Unified Gaussian Level-Set Walks for Higher-Order Kinetic
Diffusion](https://arxiv.org/abs/2612.06344), which generalises the same walk to Neumann
boundaries and kinetic diffusion; those parts are not built yet.

## One walk, drawn

Here is a single walk from the white dot. The yellow line is each jump; the circle around each
jump's start is the largest one that touches nothing, so its radius is the distance to the nearest
boundary. The walk lands somewhere on that circle's rim at random and goes again, taking big
strides in open space and small ones near a wall, until it is within `epsilon` of the boundary.
The value there (red +1, blue -1, grey 0) is what this walk reports. After three walks shown jump by jump,
whole walks arrive quickly, each leaving a faint trail and a coloured dot where it ended, and the
running mean of what they reported heads towards the solution at the white dot.

```diffstatic_runner {data-lang=kotlin capture="box" execution="launch" video="assets/walk_on_spheres/one-walk.mp4" duration="16" fps="10" open-outputs="true" wait-output="true" wait-output-kind="display" wait-output-channel="walk" wait="0.5" timeout="300" w="760" h="600" embed=true name="wos-one-walk" alt="a square with a red top edge, blue bottom edge, a red disk and a small blue disk; from a white dot a walk jumps across the largest empty circle again and again in yellow, its circles drawn faintly, until it reaches a wall; after three such walks many walks pile up as faint white trails, and the running mean printed below wanders and settles near 0.1"}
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
    val mean = if (n > 0) (total / n).f3 else "–"
    markdown(
        "mean",
        "walks finished: $n · running mean: $mean · (20 000 walks: ${answer.f3})",
    )
}
```

The box uses the CPU solver's `trace`, which records every circle a walk crossed. `solve` is the
same walk without the record.

## On the CPU

`WalkOnSpheres` (in `afield.simulation.pde`) is the reference solver. Give it a `WosBoundary`, a
closed set of segments with a Dirichlet value at each end, and ask for the solution at a point:

```diffstatic {data-lang=kotlin}
import afield.simulation.pde.*

// u = x² - y² is harmonic, so its values on a circle determine it inside
val u = { x: Double, y: Double -> x * x - y * y }
val n = 256
val disk = WosBoundary.polygon(
    DoubleArray(n) { cos(2 * PI * it / n) },
    DoubleArray(n) { sin(2 * PI * it / n) },
    u,
)
val wos = WalkOnSpheres(disk, epsilon = 1e-4)
println(wos.solve(0.3, 0.2, walks = 20000)) // close to 0.05
```

`WosBoundary.fromLines(lines, spacing) { x, y -> ... }` builds the same thing from closed
`FLine`s, and a `source = { x, y -> f }` argument turns the Laplace solve into a Poisson solve
(`-Δu = f`), adding the source's contribution at every step of the walk.

Each walk is an independent sample, so the error falls like one over the square root of the walk
count: sixteen times the walks for a quarter of the error. The plot measures it at one point,
40 independent estimates per walk count. Past about a thousand walks the measured line levels off:
that floor is bias, not noise, from stopping a hair (`epsilon`) short of the boundary and from
the 256-sided polygon standing in for the circle.

```diffstatic_runner {data-lang=kotlin screenshot="assets/walk_on_spheres/error-vs-walks.png" wait="2" capture="box" open-outputs="true" timeout="240" embed=true name="wos-error-vs-walks" alt="log-log chart of RMS error against walk count: the measured orange line falls from about 0.17 at 16 walks to about 0.02 at 1000, tracking a blue one-over-root-walks reference, then levels off near 0.015 by 4096 walks"}
import afield.simulation.pde.*
import kotlin.random.Random

val u = { x: Double, y: Double -> x * x - y * y }
val n = 256
val disk = WosBoundary.polygon(
    DoubleArray(n) { cos(2 * PI * it / n) },
    DoubleArray(n) { sin(2 * PI * it / n) },
    u,
)
val wos = WalkOnSpheres(disk, epsilon = 1e-4)

val counts = (4..12).map { 1 shl it }.map { it.toDouble() }
val rms = counts.map { walks ->
    val errors = (0 until 40).map { wos.solve(0.2, 0.1, walks.toInt(), Random(100L + it)) - u(0.2, 0.1) }
    sqrt(errors.sumOf { it * it } / errors.size)
}
val reference = counts.map { rms[0] * sqrt(counts[0] / it) }

val chart = Chart(title = "Walk on Spheres error at (0.2, 0.1)", xLabel = "walks", yLabel = "RMS error")
chart.xKind = ScaleKind.LOG
chart.yKind = ScaleKind.LOG
chart.line("1 / √walks", counts, reference)
chart.line("measured", counts, rms)
chart.points("measured", counts, rms)
showChart(chart)
```

## On the GPU

The GPU version runs the same walk in a fragment shader, one pixel per query point. It draws into
a float `PingPongRenderToTexture`, reading last frame's image and adding this frame's walks to it:
red holds the running sum, alpha the walk count. `wos view` divides one by the other and colours
the result blue through white to red, with a contour every 0.1; the strip along the bottom fills
as walks per pixel grow, on a log scale, full at 1024. The film restarts the sums every five
seconds, so you see the speckle of the first few walks settle into smooth contours, the same
one-over-root-N story as the chart above told for one point, here for every pixel at once:

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="agent_graphics_context" transcript="dev_docs/agents/transcripts/docs_capture/walk_on_spheres_converge.yaml" video="assets/walk_on_spheres/converge.mp4" video-width="640" video-crf="32" duration="11" wait="1" timeout="400" embed=true hidden=true name="wos-gpu-converge" alt="the square solved on the GPU, starting as coarse speckle of red, white and blue that smooths within a few seconds into soft red near the top and the hot disk, blue near the bottom and the cold disk, with contour lines; a grey bar along the bottom grows as walks accumulate, then the picture resets to speckle and settles again"}
// docs_capture/walk_on_spheres_converge.yaml is walk_on_spheres_gpu with restartEvery = 5.0
// and walksPerSecond = 10.0
```

Once settled it looks like this:

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="agent_graphics_context" transcript="dev_docs/agents/transcripts/walk_on_spheres_gpu.yaml" screenshot="assets/walk_on_spheres/gpu-solve.png" wait="12" timeout="300" native-wait-frames="8" trim-native=true max-width="1000" embed=true name="wos-gpu-solve" alt="a native render window showing the Walk on Spheres solution: red near the top edge and around a hot disk lower right, blue near the bottom edge and around a small cold disk upper left, white between, with smooth grey contour lines every 0.1"}
// The transcript builds `wos solve` (accumulating fragment shader, boundary buffer) and `wos view`
// beneath the renderer, and `one walk` beside them.
prop<PingPongRenderToTexture>(wosTarget) = PingPongRenderToTexture {
    width = 640
    height = 640
    format = VK_FORMAT_R32G32B32A32_SFLOAT
    clearFirst = false
    useDepth = false
}
prop<HasImageView>(wosPrevious) = wosTarget.otherImageView
renderer.renderList += "wosTarget" to wosTarget

val module = moduleHere {
    +wosTarget
    // alpha holds the walk count, not coverage, so write it straight through
    blend = false
}
```

`blend = false` matters: a module blends by default, and with a walk count in alpha the blend
would mix the sums away.

The walk in the shader is the whole algorithm. `closest()` loops over the boundary segments the box
uploaded and returns the distance to the nearest and the value there:

```diffstatic {data-lang=glsl}
float walk(vec2 x, inout uint seed) {
    for (int i = 0; i < 64; i++) {
        vec2 c = closest(x);              // distance to the boundary, value there
        if (c.x < 2e-3) return c.y;
        float a = 6.2831853 * random01(seed);
        x += c.x * vec2(cos(a), sin(a));  // jump to the largest empty circle
    }
    return closest(x).y;
}
```

The smoke test `four.walk-on-spheres.gpu` checks this shader against the CPU `WalkOnSpheres`. It
runs the same estimator on both at a set of probe points and compares the two means against their
combined standard error, each measured from the walks themselves. A point fails when they are
further apart than the z for a family-wise false-alarm rate of 10⁻³ over all probes, so there is no
hand-picked tolerance. It covers harmonic data on a circle, also checked against the exact value,
this page's square with its two disks, and the bare walls. A negative control holds the top wall at
1.1, and the test fails unless that case disagrees with the CPU.

## Edit the boundary

The boundary is not written into the shader. `wos solve` builds it from FLines: the square's four
edges in code, and the disks from the drawing layer. Every ellipse or stroke drawn inside the grey
frame beside the box becomes boundary, held at +1 if it is red, -1 if it is blue and 0 otherwise.
`WosBoundary.pieces` turns those FLines into segments, the box writes them into the shader's
`Boundary` storage buffer, and the sums restart from zero:

```diffstatic {data-lang=kotlin}
fun upload() {
    // walls: the square's edges; drawn: an (FLine, value) pair for each mark inside the frame
    val boundary = WosBoundary.pieces(walls + drawn)
    module.Boundary.mapAndWrite {
        add(minOf(boundary.size, 1024), 0, 0, 0)
        var n = 0
        boundary.forEachSegment { ax, ay, bx, by, va, vb ->
            if (n++ < 1024) add(ax, ay, bx, by, va, vb, 0, 0)
        }
    }
    needsReset = true
}
notation.onChange { upload() }
```

In this film the box moves the red disk to a new place every three seconds by editing its mark in
the drawing layer, then uploads what is drawn, the same path a drag by hand takes. Each time, the
field drops back to speckle and re-converges around the disk's new place:

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="agent_graphics_context" transcript="dev_docs/agents/transcripts/docs_capture/walk_on_spheres_move.yaml" video="assets/walk_on_spheres/move.mp4" video-width="640" video-crf="32" duration="13" wait="1" timeout="400" embed=true hidden=true name="wos-gpu-move" alt="the solved square with its red disk jumping to a new position every three seconds, lower left, then the centre, then upper right; each jump the field turns to speckle and settles again into smooth contours bending around the disk where it now is"}
// docs_capture/walk_on_spheres_move.yaml is walk_on_spheres_gpu with moveEvery = 3.0
```

To do it yourself, open the `walk_on_spheres_gpu` starting point, or replay the transcript
(`macro write wos --file dev_docs/agents/transcripts/walk_on_spheres_gpu.yaml`, then
`macro run wos`). The render window opens with the solve. Press ++alt+d++ on the canvas to open the
drawing layer: the grey frame beside `wos solve` is the square, and the red and blue circles in it
are the disks. Drag one, resize it, delete it, or draw a new ellipse or a freehand stroke inside
the frame, coloured red, blue or anything else, and the render window starts again from speckle
with the new boundary. Running `wos solve` again puts the two starting disks back.

## Field's other Laplace solvers

Walk on Spheres is one of several places where Field solves an equation built on the Laplacian,
and it is the only one that never divides up the inside of the domain. The others put the operator
on a triangle mesh or a grid first, and solve for the whole domain at once:

- **A planar triangle mesh, with fixed boundary values.** The harmonic map in
  [Teichmüller maps](explainer_teichmuller.md) ("From μ back to a map") is the same problem as
  this page, Laplace's equation with Dirichlet data, solved for both coordinates of a map.
  `harmonicMap` is the linear Beltrami solver at μ = 0: it assembles the cotangent Laplacian of a
  `PlanarMesh` with linear elements and solves it by conjugate gradients.
- **A triangle mesh, as an eigenproblem.** [Eigendrum](eigendrum.md#how-it-is-computed) finds the
  modes of −∇²u = λu with u = 0 on a drawn rim, by linear finite elements on a Delaunay mesh of
  the inside.
- **A curved surface mesh.** [One cotangent Laplacian](mesh_examples.md#one-cotangent-laplacian)
  is the operator that a `TriMesh`'s smoothing, geodesics, mean curvature and spectral basis
  share. It lives on a surface, which a walk in the plane cannot reach.
- **A grid, on the GPU.** The smoke in [Field 4 graphics](afield_four_graphics.md#box-of-smoke)
  solves a Poisson equation for its pressure every frame, by Jacobi sweeps or multigrid on the
  simulation grid, with mirrored (Neumann) walls instead of fixed values.

A walk answers one point at a time. Reach for it when the boundary is a drawn shape, when only some
points matter, or when the boundary keeps changing. Reach for a mesh or grid solver when you need
the whole field to a tight tolerance.

## Where to go next

- [Graphics on the GPU](tour_gpu_graphics.md) for the renderer parent this hangs from.
- [Field 4 graphics](afield_four_graphics.md), the ping-pong lesson, for the feedback loop itself.
- [Charts](chart.md) for the plot above.
- [Drawing and Notation](drawing_and_notation.md) for reading and writing the drawing layer from box code.
- The paper, [arXiv:2612.06344](https://arxiv.org/abs/2612.06344), for Walk on Stars (Neumann
  boundaries) and the kinetic Gaussian level-set walks this is meant to grow into.
