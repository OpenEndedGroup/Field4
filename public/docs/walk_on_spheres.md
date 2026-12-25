# Walk on Spheres

Walk on Spheres solves Laplace's equation without a grid. To find the solution at one point, take
a random walk: jump to a random point on the largest circle that fits between you and the
boundary, and repeat until you are within a hair of the boundary. The boundary value you land on
is one sample of the answer. Average many walks to estimate the solution. Nothing is meshed, so the
boundary can be any shape you can measure a distance to, and each point is solved on its own,
which is exactly what a fragment shader is good at.

The method is Muller’s (1956). For extensions to Neumann boundaries and kinetic diffusion, see
[Beyond Spheres and Stars: Unified Gaussian Level-Set Walks for Higher-Order Kinetic
Diffusion](https://arxiv.org/abs/2612.06344). Field currently implements the Dirichlet case.

## One walk, drawn

Here is a single walk from the white dot. The yellow line is each jump; the circle around each
jump's start is the largest one that touches nothing, so its radius is the distance to the nearest
boundary. The walk lands somewhere on that circle's rim at random and goes again, taking big
strides in open space and small ones near a wall, until it is within `epsilon` of the boundary.
The value there (red +1, blue -1, grey 0) is what this walk reports. After three walks shown jump by jump,
whole walks arrive quickly, each leaving a faint trail and a coloured dot where it ended, and the
running mean of what they reported heads towards the solution at the white dot.

```diffstatic_runner {data-lang=kotlin capture="box" execution="launch" video="assets/walk_on_spheres/one-walk.mp4" duration="16" fps="10" open-outputs="true" wait-output="true" wait-output-kind="display" wait-output-channel="walk" wait="0.5" timeout="300" w="760" h="600" embed=true name="wos-one-walk" alt="a square with a red top edge, blue bottom edge, a red disk and a small blue disk; from a white dot a walk jumps across the largest empty circle again and again in yellow, its circles drawn faintly, until it reaches a wall; after three such walks many walks pile up as faint white trails, and the running mean printed below wanders on either side of zero, beside the 0.118 that 20 000 walks give"}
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
var nextStep = AnimationClock.nowSeconds()

fun dot(x: Double, y: Double, r: Double, c: Vec4) = ring(at(x, y).x.d, at(x, y).y.d, r).also {
    it.color = c
    it.filled = true
}

// The first three walks go one jump at a time; then whole walks arrive quickly and the running mean
// settles. After 200 walks it starts again from none.
loop {
    while (AnimationClock.nowSeconds() >= nextStep) {
        nextStep += if (done.size < 3) 0.4 else 0.04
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
closed set of segments with a Dirichlet value (a prescribed value of the solution) at each end.
Then ask for the solution at a point:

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

Each walk is an independent sample, so the standard error falls as one over the square root of
the walk count. Sixteen times as many walks gives you a quarter of the sampling error. The plot
measures it at one point,
40 independent estimates per walk count. Past about a thousand walks the measured line levels off:
bias from stopping a hair (`epsilon`) short of the boundary and approximating the circle with
a 256-sided polygon can produce a floor even as the sampling error continues to fall.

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

Draw the boundary with FLines and you can keep changing it as the shader runs. `wos solve`
builds it from the square’s four edges in code and the disks from the drawing layer. Every ellipse or stroke drawn inside the grey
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

## Many points at once: coupled walks

Every pixel of the GPU solve walks on its own, so neighbouring pixels err independently and the
picture starts as speckle. [Constellations of Clusters](https://arxiv.org/abs/2612.21450)
(arXiv:2612.21450) solves many points together instead. It groups nearby query points into
clusters and couples their walks so that they *merge*: once two walks land on the same point they
share the same walk from then on. Each individual walk still has the same probability distribution
it would have on its own, so coupling adds no bias. Neighbouring points now share some of their
sampling error and the merged walks need fewer steps. `CoupledWalks` is that method built on this page's
solver, written from the paper's description.

Two walks can only merge if their next steps can land on the same point. A jump to the rim of a
circle cannot do that: two different circles share at most two points. So the coupled walks use
the other form of the mean-value property, that a harmonic function's value is also its average
over the whole disk, and jump to a uniformly random point *inside* the largest empty disk. Two such
disks overlap, and a maximal coupling makes the second walk land exactly on the first walk's new
point with the highest probability that their two distributions allow. If the walks do not
merge, the second walk samples from the remaining probability mass.

### Walks merging

Sixteen query points, one cluster, one walk each. Every round, each walk still going couples its
jump to its nearest neighbour's. A walk that merges ends at a white dot on its partner's path, and
the dot at the head of each walk still going grows with the number of walkers riding on it. Most
of the sixteen have merged within a few rounds, and only a handful of walks reach the boundary:

```diffstatic_runner {data-lang=kotlin capture="box" execution="launch" video="assets/walk_on_spheres/coupled-merge.mp4" duration="14" fps="10" open-outputs="true" wait-output="true" wait-output-kind="display" wait-output-channel="cluster" wait="0.5" timeout="300" w="760" h="600" embed=true name="wos-coupled-merge" alt="the square with its red and blue walls and disks; sixteen white dots in a 4 by 4 patch each start a coloured walk; round by round most of the walks end at white dots on a neighbour's path while a few heads grow as they collect riders, until two or three walks reach a wall or a disk and the patch starts again"}
import afield.graphics.render.color
import afield.graphics.render.thickness
import afield.simulation.pde.*
import kotlin.random.Random

fun ring(cx: Double, cy: Double, r: Double) =
    FLine().also { f ->
        for (k in 0..64) {
            val a = 2 * PI * k / 64
            if (k == 0) f.moveTo(cx + r * cos(a), cy + r * sin(a)) else f.lineTo(cx + r * cos(a), cy + r * sin(a))
        }
    }

// the square from the top of the page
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
val coupled = CoupledWalks(WalkOnSpheres(boundary, epsilon = 0.01))

// one cluster: a 4 x 4 patch of query points, 0.15 apart
val xs = DoubleArray(16) { -0.42 + 0.15 * (it % 4) }
val ys = DoubleArray(16) { -0.62 + 0.15 * (it / 4) }

val s = 200.0
fun at(x: Double, y: Double) = vec(x * s, -y * s)
fun tint(v: Double) =
    if (v > 0.5) vec(0.80, 0.20, 0.15, 1.0) else if (v < -0.5) vec(0.13, 0.35, 0.75, 1.0) else vec(0.5, 0.5, 0.5, 1.0)
fun dot(x: Double, y: Double, r: Double, c: Vec4) = ring(at(x, y).x.d, at(x, y).y.d, r).also {
    it.color = c
    it.filled = true
}

val walls = ArrayList<FLine>()
walls += FLine().moveTo(at(-1.0, 1.0)).lineTo(at(1.0, 1.0)).also { it.color = tint(1.0) }
walls += FLine().moveTo(at(-1.0, -1.0)).lineTo(at(1.0, -1.0)).also { it.color = tint(-1.0) }
walls += FLine().moveTo(at(-1.0, -1.0)).lineTo(at(-1.0, 1.0)).also { it.color = tint(0.0) }
walls += FLine().moveTo(at(1.0, -1.0)).lineTo(at(1.0, 1.0)).also { it.color = tint(0.0) }
walls +=
    ring(0.35 * s, 0.2 * s, 0.28 * s).also {
        it.color = tint(1.0)
        it.filled = true
    }
walls +=
    ring(-0.45 * s, -0.4 * s, 0.15 * s).also {
        it.color = tint(-1.0)
        it.filled = true
    }
walls.forEach { it.thickness = 3.0 }

val palette = [vec(1.0, 0.85, 0.3, 0.9), vec(0.4, 0.9, 0.6, 0.9), vec(0.9, 0.5, 1.0, 0.9), vec(0.4, 0.8, 1.0, 0.9)]
val random = Random(4)
var paths = coupled.trace(xs, ys, random)
var round = 0
var last = AnimationClock.nowSeconds()

// which walk walker i rides on: follow its merges to the one that is still going
fun root(i: Int): Int {
    var p = i
    while (paths[p].mergedInto >= 0) p = paths[p].mergedInto
    return p
}

// One round of all the walks every 0.35 s. A walk that merges ends at a white dot on its partner;
// the dot at the head of each walk still going grows with the number of walkers riding on it.
loop {
    val rounds = paths.maxOf { it.xs.size }
    if (AnimationClock.nowSeconds() - last >= 0.35) {
        last += 0.35
        round++
        if (round > rounds + 6) {
            paths = coupled.trace(xs, ys, random)
            round = 0
        }
    }
    val picture = ArrayList<FLine>(walls)
    var going = 0
    for ((i, p) in paths.withIndex()) {
        val k = minOf(round, p.xs.size - 1)
        val line = FLine().moveTo(at(p.xs[0], p.ys[0]))
        for (j in 1..k) line.lineTo(at(p.xs[j], p.ys[j]))
        line.color = palette[i % palette.size]
        line.thickness = 1.5
        picture += line
        val ended = round >= p.xs.size - 1
        if (ended && p.mergedInto >= 0) picture += dot(p.xs[k], p.ys[k], 3.0, vec(1.0, 1.0, 1.0, 1.0))
        else if (ended) picture += dot(p.xs[k], p.ys[k], 6.0, tint(p.value))
        else {
            going++
            // walkers already merged into this one by now
            val riders = paths.indices.count { root(it) == i && paths[it].xs.size - 1 <= round }
            picture += dot(p.xs[k], p.ys[k], 3.0 + 1.5 * riders, palette[i % palette.size])
        }
    }
    for (i in xs.indices) picture += dot(xs[i], ys[i], 2.0, vec(1.0, 1.0, 1.0, 0.6))
    lines(picture, channel = "cluster", w = 420.0, h = 420.0)
    val merged = paths.count { it.mergedInto >= 0 && it.xs.size - 1 <= round }
    markdown("summary", "round $round · 16 walks started · $merged merged · $going still walking")
}
```

### Independent against coupled noise

The same square solved on a 64 × 64 grid of points, three ways: 16 independent walks per point,
16 coupled walks per point in clusters 0.25 wide, and coupled walks given as many steps as the
independent ones took. The second row is each one's error against a reference of 1024 coupled
walks from another seed:

```diffstatic_runner {data-lang=kotlin screenshot="assets/walk_on_spheres/coupled-noise.png" wait="2" capture="box" open-outputs="true" timeout="600" embed=true name="wos-coupled-noise" alt="top row, three solutions of the square side by side: the independent one speckled pixel by pixel, the coupled one at the same walk count blotchy in square patches, the coupled one at the same cost nearly smooth; bottom row, their errors: fine red and blue speckle, larger patches, and a pale field; a table below gives RMS error 0.169, 0.153 and 0.070, neighbour-difference error 0.227, 0.149 and 0.067, and walk steps 1.25 million, 0.23 million and 1.23 million"}
import afield.simulation.pde.*

fun ring(cx: Double, cy: Double, r: Double) =
    FLine().also { f ->
        for (k in 0..64) {
            val a = 2 * PI * k / 64
            if (k == 0) f.moveTo(cx + r * cos(a), cy + r * sin(a)) else f.lineTo(cx + r * cos(a), cy + r * sin(a))
        }
    }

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
val walks = CoupledWalks(WalkOnSpheres(boundary, epsilon = 0.005))

// a 64 x 64 grid of query points over the square
val n = 64
val xs = DoubleArray(n * n) { -1 + (it % n + 0.5) * 2.0 / n }
val ys = DoubleArray(n * n) { -1 + (it / n + 0.5) * 2.0 / n }

// the same 16 walks per point, independent and coupled in 0.25-wide clusters
val independent = walks.solve(xs, ys, walks = 16, coupled = false)
val coupled = walks.solve(xs, ys, walks = 16, clusterSize = 0.25)
// coupled again, with as many walks as the independent steps would pay for
val sameCostWalks = (16.0 * independent.steps / coupled.steps).toInt()
val sameCost = walks.solve(xs, ys, walks = sameCostWalks, clusterSize = 0.25, seed = 7)
// the reference: 1024 coupled walks per point, from a different seed
val reference = walks.solve(xs, ys, walks = 1024, clusterSize = 0.25, seed = 99)

fun rmse(a: DoubleArray) = sqrt(a.indices.sumOf { (a[it] - reference.values[it]).let { e -> e * e } } / a.size)
// error in the difference between horizontal neighbours: how speckled the picture is
fun speckle(a: DoubleArray): Double {
    var s = 0.0
    var count = 0
    for (i in a.indices) if (i % n < n - 1) {
        val e = (a[i + 1] - a[i]) - (reference.values[i + 1] - reference.values[i])
        s += e * e
        count++
    }
    return sqrt(s / count)
}

// side by side, with a blank column between: independent, coupled, coupled at the same cost
fun row(vararg images: DoubleArray, gap: Double = 0.0) =
    Array(n) { r ->
        images.flatMap { img -> (0 until n).map { img[r * n + it] } + List(3) { gap } }.dropLast(3).toDoubleArray()
    }
showHeatmap(
    row(independent.values, coupled.values, sameCost.values),
    colormap = "coolwarm",
    channel = "solution",
    width = 900,
    vmin = -1.0,
    vmax = 1.0,
    smooth = false,
)
val err = { a: DoubleArray -> DoubleArray(a.size) { a[it] - reference.values[it] } }
showHeatmap(
    row(err(independent.values), err(coupled.values), err(sameCost.values)),
    colormap = "coolwarm",
    channel = "error",
    width = 900,
    vmin = -0.4,
    vmax = 0.4,
    smooth = false,
)
markdown(
    "numbers",
    """
    | | walks per point | RMS error | neighbour-difference error | walk steps |
    |---|---|---|---|---|
    | independent | 16 | ${rmse(independent.values).f3} | ${speckle(independent.values).f3} | ${independent.steps} |
    | coupled | 16 | ${rmse(coupled.values).f3} | ${speckle(coupled.values).f3} | ${coupled.steps} |
    | coupled, same cost | $sameCostWalks | ${rmse(sameCost.values).f3} | ${speckle(sameCost.values).f3} | ${sameCost.steps} |""".trimIndent(),
)
```

At the same walk count, the RMS error per point is the same within noise (0.169 against 0.153);
that is the coupling keeping each walk's law. The error is now in patches the size of a cluster
rather than in single pixels, so the error in the difference between neighbouring values drops by about a third, and
the coupled solve took about a fifth of the steps (232 231 against 1 248 911). With the same budget of steps, the coupled solver runs 86 walks per point and more than halves
the RMS error, to 0.070. The patches have square edges because
clusters are square tiles and every tile draws the same random numbers for its walk number w, so
neighbouring tiles walk alike without being coupled to each other.

The unit test `CoupledWalksTest` measures the same thing where the answer is exact, harmonic data
on the unit disk, at 64 points 0.05 apart, 32 walks each, over 30 runs:

| 32 walks per point | RMS error | neighbour-difference error | steps per solve |
|---|---|---|---|
| independent | 0.139 | 0.198 | 62 235 |
| coupled (one cluster) | 0.138 | 0.101 | 8 876 |

At equal cost, 16 independent walks give an RMS error of 0.198, and the 116 coupled walks the same
steps buy give 0.088.

### Error against cost

Compare the number of steps needed to reach a given RMS error. On a grid of 256 points on the
unit disk, each solver runs with 4 to 128 walks per point and the curves average six runs.

```diffstatic_runner {data-lang=kotlin screenshot="assets/walk_on_spheres/coupled-cost.png" wait="2" capture="box" open-outputs="true" timeout="600" embed=true name="wos-coupled-cost" alt="log-log chart of RMS error against walk steps per point; the blue independent line runs from 0.28 at about 120 steps down to 0.06 at 4000; the green coupled line lies well to its left, from 0.28 at about 30 steps to 0.07 at 850"}
import afield.simulation.pde.*

// harmonic data on the unit disk, so the exact answer is known everywhere
val u = { x: Double, y: Double -> x * x - y * y + 0.5 * x }
val n = 128
val disk = WosBoundary.polygon(
    DoubleArray(n) { cos(2 * PI * it / n) },
    DoubleArray(n) { sin(2 * PI * it / n) },
    u,
)
val walks = CoupledWalks(WalkOnSpheres(disk, epsilon = 1e-3))

// a 16 x 16 grid of points over the middle of the disk
val xs = DoubleArray(256) { -0.6 + 0.08 * (it % 16) }
val ys = DoubleArray(256) { -0.6 + 0.08 * (it / 16) }

// for each walk count, RMS error over the grid and steps per point, both averaged over 6 runs
fun curve(coupled: Boolean): Pair<List<Double>, List<Double>> {
    val cost = ArrayList<Double>()
    val error = ArrayList<Double>()
    for (count in [4, 8, 16, 32, 64, 128]) {
        var se = 0.0
        var steps = 0L
        for (run in 0 until 6) {
            val r = walks.solve(xs, ys, count, clusterSize = 0.32, coupled = coupled, seed = 10L + run)
            steps += r.steps
            se += xs.indices.sumOf { (r.values[it] - u(xs[it], ys[it])).let { e -> e * e } }
        }
        cost += steps / 6.0 / xs.size
        error += sqrt(se / 6 / xs.size)
    }
    return cost to error
}
val (ic, ie) = curve(coupled = false)
val (cc, ce) = curve(coupled = true)

val chart = Chart(
    title = "Error against cost, 256 points on the unit disk",
    xLabel = "walk steps per point",
    yLabel = "RMS error",
)
chart.xKind = ScaleKind.LOG
chart.yKind = ScaleKind.LOG
chart.line("independent", ic, ie)
chart.points("independent", ic, ie)
chart.line("coupled", cc, ce)
chart.points("coupled", cc, ce)
showChart(chart)
```

### The heat equation, with walls that change

The paper's walks extend to the heat equation, and `HeatWalks` is that extension:
`∂u/∂t = κ Δu` inside a boundary whose temperature can change over time, from a starting
temperature everywhere. A walk runs backwards in time from the point asked about, by Gaussian steps whose
standard deviation is at most one fifth of the distance to the wall by default, until it reaches the wall, where it reports the
wall's temperature at that earlier time, or time zero, where it reports the starting temperature.
Walks from one cluster share their time steps so that two that merge agree on time as well as
place, and a walk much nearer the wall than the rest of its cluster leaves it and finishes alone,
so that one walk crawling along a wall does not hold the others to its tiny steps.

Here the walls of the square carry a hot spot running anticlockwise and a cold one clockwise, and
the inside starts at zero. Each frame solves the whole grid again at the frame's time: on the left
8 independent walks per point, on the right coupled walks given the same number of steps, which
buys about 38 walks per point:

```diffstatic_runner {data-lang=kotlin capture="box" execution="launch" video="assets/walk_on_spheres/coupled-heat.mp4" video-width="760" video-crf="32" duration="20" fps="10" open-outputs="true" wait-output="true" wait-output-kind="display" wait-output-channel="heat" wait="4" timeout="400" w="900" h="640" embed=true name="wos-coupled-heat" alt="two squares side by side, white inside, a red hot spot and a blue cold spot travelling round their walls in opposite directions with warmth and cold diffusing in behind them; the left square is speckled pixel by pixel, the right one smooth apart from faint square patches"}
import afield.simulation.pde.*

// The square [-1, 1]², its walls at a temperature that moves: a hot spot runs anticlockwise
// round the walls and a cold one clockwise. p is the distance along the walls, 0 to 8.
fun along(x: Double, y: Double) =
    if (y <= -0.999) x + 1 else if (x >= 0.999) 3 + y else if (y >= 0.999) 5 - x else 7 - y
fun spot(p: Double, centre: Double): Double {
    val d = ((p - centre) % 8 + 12) % 8 - 4 // signed distance round the loop
    return exp(-d * d / 0.15)
}
fun wall(x: Double, y: Double, t: Double) = spot(along(x, y), 1.2 * t) - spot(along(x, y), 4 - 0.8 * t)

val square =
    WosBoundary.polygon(doubleArrayOf(-1.0, 1.0, 1.0, -1.0), doubleArrayOf(-1.0, -1.0, 1.0, 1.0)) { _, _ -> 0.0 }
// starts cold-neutral (0) everywhere; heat diffuses in from the walls
val heat = HeatWalks(square, kappa = 0.15, boundaryValue = ::wall)

val n = 48
val xs = DoubleArray(n * n) { -1 + (it % n + 0.5) * 2.0 / n }
val ys = DoubleArray(n * n) { -1 + (it / n + 0.5) * 2.0 / n }

// the walls as a one-cell frame round the solved grid
fun framed(values: DoubleArray, t: Double) =
    Array(n + 2) { r ->
        DoubleArray(n + 2) { c ->
            val x = -1 + (c - 0.5) * 2.0 / n
            val y = -1 + (r - 0.5) * 2.0 / n
            if (r == 0 || c == 0 || r == n + 1 || c == n + 1) wall(x.coerceIn(-1.0, 1.0), y.coerceIn(-1.0, 1.0), t)
            else values[(r - 1) * n + (c - 1)]
        }
    }

// Each frame solves the whole grid afresh at time t: 8 independent walks per point beside coupled
// walks given the same number of steps.
var t = 0.5
var coupledWalks = 8
loop {
    val independent = heat.solve(xs, ys, t, walks = 8, coupled = false, seed = t.hashCode().toLong())
    val coupled = heat.solve(xs, ys, t, walks = coupledWalks, clusterSize = 0.25, seed = t.hashCode().toLong())
    // keep the coupled solve at the independent one's cost
    coupledWalks = (coupledWalks * independent.steps.toDouble() / coupled.steps).toInt().coerceIn(8, 256)
    val a = framed(independent.values, t)
    val b = framed(coupled.values, t)
    val both = Array(n + 2) { r -> a[r] + DoubleArray(3) + b[r] }
    showHeatmap(both, colormap = "coolwarm", channel = "heat", width = 820, vmin = -0.6, vmax = 0.6, smooth = false)
    markdown(
        "about",
        "t = ${t.f2} · left: 8 independent walks per point · right: $coupledWalks coupled walks per point, " +
            "same steps (${independent.steps} vs ${coupled.steps})",
    )
    t += 0.1
}
```

All four boxes are in one document, [walk_on_spheres_coupled](offline.html?file=assets/walk_on_spheres_coupled/metadata.edn):
open it in Field and run each box.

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
- [Constellations of Clusters](https://arxiv.org/abs/2612.21450) (arXiv:2612.21450), the coupled
  walks above, for what is not built here: pilot-chosen random numbers between clusters, sample
  allocation and the gradient-domain reconstruction that turns correlated error into lower error.
