# Stipple transport

Start with a sheet of evenly spaced particles and move them until they form a stippled image.
The learned velocity field can move more than the particles: pass a grid, a curve or a set of
sampling coordinates through it to see the same transformation from another angle.

[Hölder dither](holder_dither.md#patterns-on-a-flat-tone) makes a different kind of stippling:
with low *p*, its pencils leave a regular grid of dots whose size follows the tone.

This page extends [Field's static flow matching](flow_matching.md) with an optional PyTorch
trainer and a portable CPU model loader. A movie uses one network:

<p style="font-size:1.3em"><i>v</i><sub>θ</sub>(x, y, t, τ) → (<i>v</i><sub>x</sub>, <i>v</i><sub>y</sub>)</p>

Here `t` is **transport time**, the variable integrated by the ODE; `tau` is **movie time**, held
fixed during each solve. A particle sheet is chosen once. Each movie frame recomputes the deformation
of those canonical coordinates, so each particle keeps its identity from frame to frame (it does
not follow a physical object). Velocity queries return transport velocity, the speed along `t`;
they say nothing about motion from one movie frame to the next.

## Transporting one image

Target image pixels contribute mass proportional to darkness. Stochastic stipples sample that mass,
then training adds Gaussian target jitter with standard deviation `sigma`. The stipples represent
small blobs rather than literal delta functions. Image coordinates are normalized, y points down,
and the longest image dimension spans `[-1,1]`; other dimensions preserve aspect ratio. The default
source is the full \( [-1,1]^2 \) uniform rectangle.

Training samples source and target points, draws transport time uniformly, and regresses
`v((1-t)*x0+t*x1,t,tau)` toward `x1-x0`. Static models omit the movie-time input. Temporal models
sample one target frame per batch at its discrete movie time. No interpolated targets supervise
the intermediate movie conditions.

The figures below come from offline PyTorch evaluation. Colored dots retain their canonical
colors; the thin lattice is arbitrary geometry that was never training data. Grey dots mark known
endpoint targets. The last panel shows trajectories and transport-velocity vectors.

![Uniform source, partially formed ring, reconstructed ring, warped lattice and velocity trajectories from the trained static model](assets/stipple_transport/static-ring.png)

The ring's sliced distribution distance falls from **0.233** for the uniform source to **0.014**
after transport, and a filled letter C reduces by a similar amount. These small models illustrate
the idea; they are not tuned density fits.

## Coupling changes the deformation

Random pairing is enough to learn density. Recursive spatial matching (BSP) splits each minibatch
into equal-mass halves along the widest combined axis, then pairs matching leaves. It preserves
both empirical marginals and avoids an assignment cost matrix, though it only approximates [optimal
transport](optimal_transport.md).

![Letter C learned with random source-target pairing; trajectories turn extensively](assets/stipple_transport/image-random.png)

![The same letter and source learned with BSP coupling; paths are shorter and less tangled](assets/stipple_transport/image-bsp.png)

Same architecture, seed, training budget, target jitter and canonical evaluation particles:

| Metric | Random | BSP |
| --- | ---: | ---: |
| Sliced W1 to target | 0.0141 | 0.0136 |
| Mean transport path length | 0.545 | 0.357 |
| Mean total turning, radians | 2.819 | 0.308 |
| 8-step midpoint error against 128-step RK4 | 0.00453 | 0.00035 |

The path and integration improvements matter more here than the small density difference.
Sliced W1 compares projected quantiles, so it notices density proportions that a shape-only
nearest-neighbor score may miss. Turning is the sum of discrete direction changes along a
trajectory, a rough diagnostic with no units.

## Two images, including unseen movie time

This network trains only at `tau=0` (C) and `tau=1` (S). Both movie time and transport depth remain
available at evaluation. The middle movie condition was never a training frame.

![A single conditioned model reconstructs C and S, with a different intermediate shape at movie time one half and a partially formed sheet above it](assets/stipple_transport/two-images.png)

<video controls muted loop playsinline preload="metadata" width="960" poster="../assets/stipple_transport/two-images.png">
  <source src="../assets/stipple_transport/two-images.mp4" type="video/mp4">
</video>

The video's four panels traverse the same canonical particles: `t=1`, `t=.5`, `t=tau`, and a fixed
`tau=.5` while transport time rises and falls. The intermediate shape comes from the network
itself; nothing blends the two letters' points or two networks' weights. There is no correct
intermediate letter to score it against, so judge it by eye.

## A short density movie

Sixteen grayscale target frames describe a moving ring changing into two blobs and back. A shared
conditioned field deforms the same 1,600 particles and coordinate lattice through that sequence.
The movie is a synthetic density; the model knows nothing about optical flow or objects.

The first video is the 16 grayscale frames used to generate the training
stipples, played at four frames per second. Darkness supplies the target probability mass.

<video controls muted loop playsinline preload="metadata" width="480" poster="../assets/stipple_transport/source-density.png">
  <source src="../assets/stipple_transport/source-density.mp4" type="video/mp4">
</video>

The second shows the learned transport: the same source particle identities and lattice pass through four slices
of transport and movie time:

<video controls muted loop playsinline preload="metadata" width="960" poster="../assets/stipple_transport/short-video.png">
  <source src="../assets/stipple_transport/short-video.mp4" type="video/mp4">
</video>

The small default model underfits this sequence at 3,500 training steps. Longer fitting and optional
temporal regularization improve it, but smooth conditioning still does not guarantee smooth or
semantically meaningful particle trajectories. Loop playback is convenient for inspection; endpoint
particle correspondence is not constrained to be periodic.

Two equal-budget 8,000-step fine-tunes from the same longer-trained checkpoint show the tradeoff:

| Metric | No regularization | Temporal strength .002 |
| --- | ---: | ---: |
| Mean sliced W1, 16 trained movie conditions | 0.0212 | 0.0290 |
| Mean sliced W1, 15 held-out inter-frame conditions | 0.0212 | 0.0284 |
| Mean particle second difference over 17 movie samples | 0.0803 | 0.0519 |
| Largest per-particle movie step | 0.3779 | 0.2472 |

Regularization makes the movie motion smoother and the density less accurate. The movie above uses
the regularized model. Its penalty approximates \( \partial v/\partial\tau \) at fixed `(x,y,t)`; it is distinct from
the trajectory measures above. Held-out targets are freshly stippled samples of the known
procedural density movie, which makes an interpolation check possible for this example.
The [measurement record](assets/stipple_transport/measurements.json) includes per-frame results,
integration convergence, path diagnostics and the training/device options.

## Let the picture choose how many dots

`stipple(count)` puts down the number of dots you ask for, however dark the picture is. With
`stippleAdaptive` you give a spacing instead, `hMin` pixels between dots at full strength, and the
count follows from the tones. A lighter print gets fewer dots, and the same tone always gets the same
texture. This example stipples one drawing twice, the second time printed lighter:

```diffstatic_runner {data-lang=kotlin screenshot="assets/stipple_transport/adaptive.png" wait="2.0" capture="box" open-outputs="true" padding="20"}
:::static
// A shaded ball on a white floor; `lift` lightens the whole print.
fun ball(lift: Double) =
    Img.generate(300, 240) { x, y ->
        val dx = (x - 140) / 90.0
        val dy = (y - 112) / 90.0
        val r2 = dx * dx + dy * dy
        val tone =
            if (r2 < 1.0) 0.1 + 0.9 * max(0.0, -0.45 * dx - 0.55 * dy + 0.7 * sqrt(1.0 - r2))
            else 1.0 - 0.6 * exp(-2.0 * ((x - 180) / 95.0).pow(2) - 2.0 * ((y - 208) / 19.0).pow(2))
        (1.0 - (1.0 - tone) * (1.0 - lift)).toFloat()
    }

// The same spacing for both: 2.5 px between dots where the print is black, up to 30 px on white.
val prints = [ball(0.0), ball(0.6)]
val dots = prints.map { it.stippleAdaptive(hMin = 2.5, hMax = 30.0, invert = true) }
println("${dots[0].size} dots, then ${dots[1].size} on the lighter print")
val sideBySide = dots[0] + dots[1].map { it + vec(300, 0) }
showImg(stipplesToImg(sideBySide, 600, 240))
```

![A shaded ball with its shadow, stippled twice with one spacing rule: on the left with dots packed close in the shaded side, on the right, from a lighter print, with about a third as many dots](assets/stipple_transport/adaptive.png)

That comes to 2401 dots, then 774. `invert = true` puts the dots where the picture is dark, and
`hMax` is the widest gap, so white paper still gets a sparse scatter. The dots repel each other
within a rectangle, `PlanePoints`, and one is added or removed wherever there are too few or too
many for the spacing there. Pass `lloyd = 10` to finish with the relaxation `stipple` uses, at the
same count. A matcher such as [`matchPointLoop`](#give-a-stippled-loop-stable-slots) needs equal
counts, so use `stipple(count)` for that.

### Dots inside a drawn shape

`PlanePoints` also takes a closed `FLine` in place of the rectangle. Holes stay empty, by the line's
own fill rule, and the outline acts as a wall. The points then have the even spacing of the
rectangle up to every edge:

```diffstatic_runner {data-lang=kotlin screenshot="assets/stipple_transport/drawn_shape.png" wait="2.0" capture="box" open-outputs="true" padding="20"}
:::static
// Any closed line will do. These two characters have corners, thin parts and four holes.
val letters = layoutText("&8", typeface("Serif", 320.0))
val shape = letters.toFLine()
val even = PlanePoints(shape, spacing = { 6.0 }).relax()

// The spacing may vary: 4 at the top of the letters, 12 at the bottom.
val box = letters.bounds
val graded = PlanePoints(shape, spacing = { p -> 4.0 + 8.0 * (p.y - box.y) / box.h }).relax()
println(even.summary())
println(graded.summary())

val shift = vec(box.w + 60, 0)
lines(
    stipplesToFLine(even.points(), size = 0.6),
    stipplesToFLine(graded.points().map { it + shift }, size = 0.6),
)
```

![An ampersand and a figure eight filled with evenly spaced white dots, their holes empty; beside them the same two characters with dots packed at the top and spread out towards the bottom](assets/stipple_transport/drawn_shape.png)

The left pair settles at 861 dots, where its area predicts 887. Where a stroke is thinner than
the spacing, the dots fall into a single row. Pass any `(Vec2) -> Double` as the spacing.
`imageSpacing(image, hMin)` is the one `stippleAdaptive` uses, so a shape and a picture can be combined.

## Give a stippled loop stable slots

To animate the dots in a looping film, stipple each decoded frame with the same number of points.
`matchPointLoop` assigns the points in each frame to slots, one point in each frame for every slot
in the first frame. It uses Field's one-to-one BSP-OT matcher, starting with consecutive frames,
then refining each match using both neighbouring frames. Leave out any duplicate closing frame.

```diffstatic {data-lang=kotlin}
:::static
val clouds = decodedFrames.map { it.stipple(count = 10_000, iterations = 5) }
val pointOfSlot = matchPointLoop(clouds, sweeps = 12, seamWeight = 12.0)
val tracked = clouds.mapIndexed { frame, points ->
    pointOfSlot[frame].map { point -> points[point] }
}
```

Sample colour, depth or labels at the original point coordinates and reorder them in the same way,
so they travel with the dots. Each slot can drive one particle in a sparse simulation. Attach it
with a spring and the particle can keep its velocity and respond to other forces. A denser cloud
of particles can then follow the nearby sparse particles and inherit their attributes.

The slots describe geometric correspondence. Occlusion and newly visible material can still
cause large steps. Measure typical and upper-percentile displacement both inside the loop and at
the wrap. A higher seam weight can shift a large step away from the wrap into an interior frame.
Process hard cuts as separate loops or sequences.

## Use the trained warp in Field

The portable loader is CPU-only and requires no Python or Torch at runtime. The supplied model has
8,770 parameters, three width-64 SiLU hidden layers, raw `(x,y,t,tau)` inputs and a linear
two-component velocity output. All inputs and velocities are normalized; scale geometry after
transport if working in ordinary Field coordinates. A point's z coordinate is preserved.

```diffstatic {data-lang=kotlin}
:::static
val field = loadStippleTransport("public/docs/assets/stipple_transport/two-images.json")
val canonical = field.sourceParticles(400, seed = 44) // retain once
val formed = field.transport(canonical, transportTime = .65, movieTime = .35, steps = 32)
val velocity = field.velocity(vec(.2, -.1, 0), transportTime = .65, movieTime = .35)
val point = field.flowMap(vec(.2, -.1, 0), transportTime = .65, movieTime = .35)
val trails = field.pathsFrom(canonical.take(40), movieTime = .35)

// Reverse integration at a fixed movie condition.
val back = field.transport(
    formed,
    transportTime = 0.0,
    movieTime = .35,
    fromTransportTime = .65,
    steps = 32,
)
```

The stipple sheet does this live. Open **stipple_sheet** from Starting points on the welcome screen,
or [open it here](offline.html?file=assets/agent_transcripts/stipple_sheet/metadata.edn), and run its
box. Sliders control transport time, movie time and integration steps separately, and both the
particles and a coordinate lattice deform. Its code is also in
[stipple_sheet.kt](assets/stipple_transport/stipple_sheet.kt).

![Actual Field output with a loaded conditioned model, separate transport/movie sliders, integration-step control, and a transported particle sheet and grid](assets/stipple_transport/field-sheet.png)

The [changed-control capture](assets/stipple_transport/field-controls.png) shows the same Field
example with the sliders set to `t=.5` and `tau=.75`.

Neither time is clamped in the query API. Freeze, scrub, reverse and extrapolate by changing these
arguments; negative times and overshoot are extrapolation experiments. Different geometry can use
different transport depths at the same movie condition. Curves and outlines must be sampled finely
enough to resolve deformation between their vertices. CPU evaluation is useful for moderate geometry
counts; large particle sets at frame rate would need a GPU evaluator, which does not exist yet.

## Train your own

From the repository root, using the separate optional uv project:

```diffstatic {data-lang=bash}
:::static
uv run --project optional/transport-flow python optional/transport-flow/run.py train \
  --images drawing.png --count 4096 --sigma .025 --coupling bsp --out build/my-transport

uv run --project optional/transport-flow python optional/transport-flow/run.py train \
  --images frame-000.png frame-001.png frame-002.png --movie --temporal-strength .002

uv run --project optional/transport-flow python optional/transport-flow/run.py train \
  --video clip.mp4 --target-frames 16 --movie

uv run --project optional/transport-flow python optional/transport-flow/run.py demo --movie
```

Video decoding and MP4 export require FFmpeg. `--points` accepts normalized `.npy` point arrays.
Controls include source rectangle, stipple count, target jitter, random/BSP coupling, network width
and depth, training budget, integration steps, temporal regularization, random/grid source layout,
playback direction and overshoot. `--device cpu` supports machines without CUDA.

Outputs include reloadable `.pt` checkpoints, portable JSON models, figures, optional videos and
measurements. Temporal models can also bake velocities onto a spatial/transport/movie lattice in
NPZ format, ready for a shader to read; nothing in Field reads it on the GPU yet.

Library examples, format layout and the full control reference are in
[optional/transport-flow/README.md](https://github.com/OpenEndedGroup/Field4/blob/main/optional/transport-flow/README.md), and `run.py --help` lists the command-line controls.

## Blending network weights

Blending the weights of two trained networks is a tempting shortcut to an in-between shape, and
usually a poor one. `demo --unsafe-weights` trains S by fine-tuning C, and compares its checkpoint midpoint against
a blend with an independently initialized S model. These are separate static networks, not the
movie-conditioned architecture. Field exposes `unsafeBlendWeights` for the same experiment.

![Halfway weight interpolation between a C model and its sequentially fine-tuned S descendant](assets/stipple_transport/unsafe-sequential.png)

![Halfway weight interpolation between C and an independently initialized S model](assets/stipple_transport/unsafe-independent.png)

The grey reference in these figures is C, shown for comparison. Neither blend is reliably useful. Shared training ancestry can help align internal
representations; independent models can permute hidden units while representing similar functions.
For animation, use the movie-conditioned field above.

## API reference

- Stippling by spacing: [`stippleAdaptive`](reference/graphics.md#plane-points-kt--stippleadaptive),
  [`imageSpacing`](reference/graphics.md#plane-points-kt--imagespacing) and
  [`PlanePoints`](reference/graphics.md#plane-points-kt-planepoints).
- Transporting points through the learned field:
  [`StippleTransport`](reference/machine-learning.md#stippletransport-kt-stippletransport) —
  [`flowMap`](reference/machine-learning.md#stippletransport-kt--stippletransport--flowmap),
  [`pathsFrom`](reference/machine-learning.md#stippletransport-kt--stippletransport--pathsfrom),
  [`transport`](reference/machine-learning.md#stippletransport-kt--stippletransport--transport),
  [`velocity`](reference/machine-learning.md#stippletransport-kt--stippletransport--velocity).
