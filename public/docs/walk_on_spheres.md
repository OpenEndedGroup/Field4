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

```diffstatic_runner {data-lang=kotlin screenshot="assets/walk_on_spheres/error-vs-walks.png" wait="2" capture="box" open-outputs="true" timeout="240" name="wos-error-vs-walks" alt="log-log chart of RMS error against walk count: the measured orange line falls from about 0.17 at 16 walks to about 0.02 at 1000, tracking a blue one-over-root-walks reference, then levels off near 0.015 by 4096 walks"}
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

The GPU version runs the same walk in a fragment shader, one pixel per query point, a few walks
per pixel per frame. It draws into a float `PingPongRenderToTexture`, reading last frame's image
and adding this frame's walks to it: red holds the running sum, alpha the walk count. The image
starts noisy and settles as the walks pile up. Move the hot disk (`diskX`, `diskY` in `wos solve`)
and run `wos solve` and `wos view` again: the sums restart from zero.

The boundary here is a square with its top edge held at +1, its bottom at -1 and its sides at 0,
with a hot disk (+1) and a small cold disk (-1) cut out of it; the shader's `closest()` returns
the distance to the nearest of them and the value there. A second box, `wos view`, divides sum by
count and colours it blue through white to red with a contour every 0.1.

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="agent_graphics_context" transcript="dev_docs/agents/transcripts/walk_on_spheres_gpu.yaml" screenshot="assets/walk_on_spheres/gpu-solve.png" wait="8" timeout="300" native-wait-frames="8" trim-native=true embed=true name="wos-gpu-solve" alt="a native render window showing the Walk on Spheres solution: red near the top edge and around a hot disk lower right, blue near the bottom edge and around a small cold disk upper left, white between, with smooth grey contour lines every 0.1"}
// The transcript builds two boxes beneath the renderer: `wos solve` (this code, plus the
// accumulating fragment shader) and `wos view`, which displays the running mean.
prop<PingPongRenderToTexture>(wosTarget) = PingPongRenderToTexture {
    width = 768
    height = 768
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

The walk in the shader is the whole algorithm:

```diffstatic {data-lang=glsl}
float walk(vec2 x, inout uint seed) {
    for (int i = 0; i < 64; i++) {
        vec2 c = closest(x);              // distance to the boundary, value there
        if (c.x < 1e-3) return c.y;
        float a = 6.2831853 * random01(seed);
        x += c.x * vec2(cos(a), sin(a));  // jump to the largest empty circle
    }
    return closest(x).y;
}
```

To replay it, run the transcript `walk_on_spheres_gpu` from the welcome screen, or with the
backdoor: `macro write wos --file dev_docs/agents/transcripts/walk_on_spheres_gpu.yaml` then
`macro run wos`.

## Where to go next

- [Graphics on the GPU](tour_gpu_graphics.md) for the renderer parent this hangs from.
- [Field 4 graphics](afield_four_graphics.md), the ping-pong lesson, for the feedback loop itself.
- [Charts](chart.md) for the plot above.
- The paper, [arXiv:2612.06344](https://arxiv.org/abs/2612.06344), for Walk on Stars (Neumann
  boundaries) and the kinetic Gaussian level-set walks this is meant to grow into.
