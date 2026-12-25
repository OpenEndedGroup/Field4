# Emissive-geometry light sampling, and how to tell a win from a bug

`PathTracingRenderer.emitterSampling` added a second next-event arm to the GPU path
tracer: emissive triangles are now importance-sampled directly and combined with BSDF
sampling by the power heuristic, where before they were found by BSDF sampling alone.
The published behaviour is on [`public/docs/path_tracing.md`](../public/docs/path_tracing.md).
This page is the part a future change to the same code needs: the method, the numbers
with their populations, and the two traps that cost time.

Code: `src/jvmMain/kotlin/afield/graphics/scene/fabricated/PathTraceScene.kt` (`Packed`'s
`emitterDistribution` and `emitterLookup`), `src/jvmMain/resources/afield/four/pathtracing/trace.comp`
(`sampleEmitter`, `emitterPdf`, and the two new arms), `PathTracingRenderer.kt`
(the property and the two scene buffers), `PathTraceTestMain.kt` (CPU contracts,
`four.pathtracing.contracts`), `PathTraceEmitterGpuSmoke.kt` (GPU measurement).

## Why three-way MIS is not needed

This is the design decision most likely to be revisited, so the argument is here.
The unbiasedness condition for multiple importance sampling is that for every
direction, the weights of all strategies that can *produce* it sum to one. There are
three strategies now — environment NEE, emitter NEE, BSDF continuation — which looks
like it needs a three-way weight. It does not, because two of the pairings are empty:

- The environment arm never produces emitter radiance. It samples a direction and then
  tests occlusion; if that direction points at an emissive triangle, the shadow ray is
  *blocked by the emitter* and the arm contributes nothing. Read the arm in
  `trace.comp`: its contribution is gated on `intersectScene(…, true).triangle<0` and
  multiplied by `environment(light)`, never by a triangle's emission.
- The emitter arm never produces environment radiance; `sampleEmitter` only ever
  returns a triangle's emission.

The observable consequence — that the two arms therefore compose exactly — is what
`PathTraceEmitterGpuSmoke.enclosureComposition` measures, at 0.00004 whole-image
agreement over 6,912 pixels.

So the strategies pair up disjointly: `{environment NEE, BSDF miss}` and
`{emitter NEE, BSDF hit on an emitter}`. Each pair's two weights are
`powerWeight(a, b)` and `powerWeight(b, a)`, which sum to one. A BSDF miss weights
against `environmentPdf` only; a BSDF hit weights against `emitterPdf` only.

The corollary is the escape hatch used four times: any emitter the *table* cannot see
gets selection probability zero, so `emitterPdf` returns zero, so the BSDF-hit arm's
weight is exactly one and the estimate is exactly the pre-change estimate. That is how
masked emitters, emissive glass, texture-only emission and zero-area triangles are
handled — by exclusion rather than by a special case in the integrator.

## The Sobol dimension budget was already full

Bounce *b* consumes dimensions `8b+2 … 8b+9`, and with `maxBounces = 12` the
100-dimension table in `sobol-100x32.bin` is exactly full. There was no room for a
new 2D sample, and growing the table would have perturbed every existing measurement
on the page (the committed noise-comparison numbers, the frosted-glass variance
floors) for a reason unrelated to this change.

Two observations made it unnecessary:

1. **A sample can serve two estimators.** The emitter arm's point-on-triangle pair is
   the *same* `sample2(domain)` the environment arm uses for its direction. Sharing a
   sample between two estimators of two different integrals biases neither — bias
   depends only on each estimator's own marginal — and each arm keeps full
   stratification.
2. **One dimension per bounce was already unread.** `sample2(domain+3u)` is drawn for
   Russian roulette, which uses `.x` only. `.y` is the emitter-selection variate.

If a future change does need more dimensions, `tools/generate_pathtrace_sobol.py`
regenerates the table — but expect to re-measure the numbers on `path_tracing.md`,
because a different sampler is a different noise floor.

## Trap 1: a shadow ray must stop before its own light

`intersectScene` had no distance limit; the environment arm never needs one, because
the environment is at infinity. An area-light shadow ray does: without a limit it
hits the light it is aiming at, reports occlusion, and discards every direct
contribution. The result is a **correct image with no improvement at all** — which no
unbiasedness check can catch, because nothing is biased. It is the variance floor that
catches it, which is why that floor is asserted at 28× and not at "greater than one".

The limit is `distance*(1.0 - 1e-3)`. A blocker inside that last 0.1% is missed, which
is a bounded and standard approximation.

## Trap 2: next-event estimation reaches one bounce further than `maxBounces`

This one cost the most time and is the most likely to be rediscovered.

The first measurement reported a **1.9% whole-image difference** on the lamp-box
scene between emitter sampling on and off, at 65,536 samples each, and it did **not**
shrink when the reference budget grew — the signature of real bias. Three candidate
causes were wrong. The actual cause:

`maxBounces` is a path-length limit. A shadow ray from the last path vertex to a light
is a scattering event that a BSDF continuation would have needed *another* bounce to
make. So **on at `maxBounces = W` transports what off transports at `W + 1`.**
Comparing equal `maxBounces` reports that extra segment as bias.

Correcting the comparison — on at *W* against off at *W+1* — moved three independent
measurements at once:

| Comparison | Equal `maxBounces` | Matched transport depth |
| --- | ---: | ---: |
| Coloured enclosure, whole image | 0.00813 | 0.00004 |
| Lamp box, whole image, 65,536 samples | 0.01946 | 0.00070 |
| Lamp box, per-pixel median, 65,536 samples | 0.03082 | 0.02446 |

Three measurements agreeing on one explanation is the reason to believe it. The
published page states the asymmetry as user-facing behaviour, because a user doing a
strict flag A/B will see it.

## Method: choosing the scenes, not just the tolerance

The instinct is to test unbiasedness on the scene where the feature helps most. That
scene is the worst possible instrument. A small bright lamp in the dark is exactly the
case where BSDF sampling barely works, so its own converged reference is still noisy:
at 65,536 samples the off reference's per-pixel standard error is **0.00849 absolute**,
about 3% relative. A 2% bias is invisible in that, and a tolerance written to pass is a
tolerance on noise.

So the sharp checks are elsewhere, and they are sharp for structural reasons:

**1. Absolute, cross-mechanism.** A sphere inside a uniformly emissive cube at one
bounce presents the *identical incident radiance field* as the same sphere under a
constant unit environment map, which the tracer solves through a completely separate
next-event path that was already checked. At one bounce neither run applies an MIS
weight, so the only thing under test is the new pdf: its normalisation and its
`dist² / |cos|` Jacobian. Both sides converge fast. The camera has to sit close enough
that every pixel, corners included, lands on the sphere — `evaluate` gives every
dielectric an f0 of 0.04, so a directly visible emissive face carries its own emission
*plus* a few percent of its neighbours', and a constant environment map has no
counterpart for that.

**2. Composition.** The same enclosure, six differently coloured faces, two bounces
against three. Now both MIS weights are load-bearing and a double count shows up. The
differing colours are what test the selection table: if a probability came off its
triangle, the answer tints rather than getting noisier.

**3. Variance, and the noise/bias separation.** The lamp box carries the variance
claim, and its bias residual is reported at *two* reference budgets. Noise decays like
one over the root of the budget; bias does not. Measured 5.49× shrinkage for a 4×
budget ratio — so the residual is the reference's own noise, and the check asserts the
decay rather than a fixed tolerance.

### Measurements, M1 Max, compute-BVH backend, 2026-09-11

| Check | Population | Whole image | Worst of 24 tiles | Per-pixel p95 |
| --- | --- | ---: | ---: | ---: |
| Enclosure against environment, 1 bounce, 16,384 samples | 6,912 px of 96 × 72 | 0.00001 | 0.00011 | 0.00206 |
| Coloured enclosure, on/off, 2 v 3 bounces, 16,384 samples | 6,912 px of 96 × 72 | 0.00004 | 0.00054 | 0.00360 |
| Lamp box, on/off, 3 v 4 bounces, 65,536 samples | 6,746 lit px of 96 × 72 | 0.00070 | 0.01071 | 0.13316 |
| Lamp box, same, 4,096 samples | 6,746 lit px | 0.00014 | 0.04639 | 0.74506 |

White-furnace mean under unit radiance from every direction: **0.99811** through
emissive geometry, **0.99810** through the environment map. (The pre-existing
environment-only white-furnace check measures 0.9985 on a flat plane; the shortfall is
the single-scattering GGX model, not the sampler.)

Variance, equal budget, lamp box, 6,746 lit pixels of 96 × 72, three bounces, RMSE
against a 65,536-sample emitter-sampled reference:

| Emitter sampling | 257 samples per pixel | Ratio |
| --- | ---: | ---: |
| off | 0.13534 | |
| on | 0.00389 | 34.81× |

**The ratio's denominator is a property of the instrument, not of the estimator.** It
is set by the lamp areas (0.64 and 0.12 square units), the black environment, three
bounces, 96 × 72, and the lit-pixel population. A larger lamp or any environment light
moves it down. Quote the scene with the ratio or the ratio means nothing.

The "lit pixel" population is luminance between 0.004 and 6 with alpha 1: it excludes
the black background, which carries no signal, and the directly visible lamps, which
are exact in both configurations and would dilute the comparison.

## Glowing pictures: sampling by what they show

`textureEmitterSampling` (2026-12-24) replaces the per-triangle entry for a glowing picture on a panel
with a quadtree cut from the picture. The method is LeafAlias (Aguerre,
<https://arxiv.org/abs/2612.25379>). Code: `EmissionLeaves.kt` (quadtree and tables, CPU),
`PathTraceScene.Packed` (panels), `PathTraceScreen.kt` (live pictures), `trace.comp` (`samplePanel`,
`panelDensity`, `emitterPdf`). Checks: `EmissionLeavesTest`, `PathTracePictureGpuSmoke`.

**Panels.** Triangles of one material whose emission UVs map one-to-one onto the picture, after folding
whole-tile offsets and mirrors, become one entry in the emitter table. A sample picks the panel, then
a leaf, then a uniform point in the leaf, then the triangle that shows it. The pdf of a BSDF hit walks
back: hit UV, map cell, leaf, leaf density, picture area per world area, `dist² / cos`. A material stays with
the triangle sampler when its UVs overlap or repeat, when a group has more than 64 triangles, when a
panel covers less than half its picture, or when it has more than 256 candidate triangles.

**Three departures from the paper.**

1. *No density floor.* The image is filtered by the `[1,6,1]/8` footprint of bilinear interpolation before
   it is measured, so a leaf has zero probability only where the interpolated picture is black, to
   within single-precision rounding. A point the tables round to zero has pdf 0 in both arms and is found by BSDF
   sampling at full weight, so it costs noise and not bias.
2. *Root-mean-square weights.* The point inside a leaf is uniform, and the leaf weight that minimises
   variance is then the RMS of luminance, not the mean.
3. *An ordered table by default.* See below.

Relative variance left in the picture by one sample (`E[L²/p] / E[L]² - 1`, no geometry, exact on the
CPU), at each leaf budget, with the paper's weights and then RMS weights:

| Picture, 480 × 360 | Uniform | 64 | 250 | 1,000 | 4,000 |
| --- | ---: | ---: | ---: | ---: | ---: |
| Dance, 2 s | 1.810 | 0.749 / 0.454 | 0.309 / 0.217 | 0.127 / 0.069 | 0.031 / 0.018 |
| Dance, 6 s | 1.912 | 0.826 / 0.518 | 0.388 / 0.254 | 0.147 / 0.087 | 0.036 / 0.022 |
| Dance, 12 s | 1.927 | 0.660 / 0.414 | 0.310 / 0.196 | 0.135 / 0.068 | 0.026 / 0.017 |
| Title card | 7.550 | 5.979 / 4.950 | 4.322 / 2.928 | 2.718 / 1.477 | 1.044 / 0.539 |
| Small spot | 105.2 | 0.351 / 0.306 | 0.077 / 0.037 | 0.059 / 0.037 | 0.059 / 0.037 |

### Why the ordered table is the default and the alias table is not

The alias table picks a leaf in constant time, but it scatters neighbouring random numbers over the
picture. The tracer's selection variate is a Sobol dimension, and the scatter throws away its even
spacing. The ordered table keeps leaves in Z-order and binary-searches a cumulative sum, so evenly spaced
variates stay evenly spaced over the picture. RMSE at equal samples, against 32,768 samples, over the lit
pixels of 96 × 72, three bounces, M1 Max, compute BVH:

| Picture | Lit pixels | Samples | By triangle | Alias | Ordered | Triangle / ordered |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Dance, 2 s | 4,244 | 4 | 0.10815 | 0.05944 | 0.05696 | 1.90 |
| | | 64 | 0.01728 | 0.01198 | 0.00939 | 1.84 |
| Dance, 6 s | 4,332 | 4 | 0.09553 | 0.04796 | 0.04551 | 2.10 |
| | | 64 | 0.01597 | 0.01054 | 0.00852 | 1.88 |
| Dance, 12 s | 4,213 | 4 | 0.09855 | 0.05292 | 0.05070 | 1.94 |
| | | 64 | 0.01620 | 0.01022 | 0.00896 | 1.81 |
| Title card | 3,562 | 4 | 0.02841 | 0.01200 | 0.01137 | 2.50 |
| | | 64 | 0.00633 | 0.00300 | 0.00273 | 2.32 |
| Small spot | 3,493 | 4 | 0.21338 | 0.00795 | 0.00840 | 25.4 |
| | | 64 | 0.04113 | 0.00276 | 0.00289 | 14.2 |
| Flat | 3,815 | 4 | 0.22225 | 0.20961 | 0.20961 | 1.06 |
| | | 64 | 0.03650 | 0.03729 | 0.03729 | 0.98 |

At 64 samples ordered is 9% to 22% below alias on the film frames and the title card, and 5% above it on the
spot. The search costs nothing that can be measured: 17.10 ms a sample
against 17.05 for alias, inside the spread of either (table below). `leafTable = EmissionLeaves.Table.ALIAS` still selects the paper's.

**Do not turn the ratio into samples by squaring it.** With Sobol points the triangle sampler's error on the 6 s
frame falls 6.0-fold from 4 to 64 samples, faster than the 4-fold of independent samples, so an error ratio of
1.88 is worth about 2.7 times the samples and not 3.5.

Fewer leaves give less: the 6 s frame at 64 samples is 0.01221 with 64 leaves, 0.00952 with 1,000 and 0.00852
with 4,000. The residual variance falls 24-fold over that range and the error by a third, because what is left is
visibility, the cosine and the BSDF, which no table over the picture knows about.

**A flat picture is a trap.** With a full budget of leaves a flat picture was 16% *worse* than the triangle sampler:
4,000 equal leaves gain nothing and spend the evenness of the sample. The cut now stops once the
residual relative variance is under 1% (`ENOUGH`), which leaves a flat picture as one leaf. It is
then within 2% of the triangle sampler at 64 samples, still on the wrong side of it.

### What it costs

M1 Max, compute BVH, 640 × 360, three bounces, the 6 s frame, median and range of five interleaved runs of 1,600
samples, with other jobs on the machine:

| Light samples | ms per sample | Range |
| --- | ---: | ---: |
| None (BSDF only) | 9.31 | 9.17 to 9.54 |
| By triangle | 16.62 | 16.37 to 16.88 |
| By leaf, alias table | 17.05 | 16.65 to 17.20 |
| By leaf, ordered table | 17.10 | 16.79 to 17.46 |

Almost all of the cost is the shadow ray, which the triangle sampler also pays. On the CPU, `show` takes a median 5.8 ms for a
480 × 360 film picture over 90 frames, 20.8 ms at worst after 30 warm-up frames. That fits inside a 24-a-second film on a worker
thread, so there is no compute pass for it.

### It converges to the same image

Relative luminance difference on the same scenes, whole image and worst tile. Leaves, alias and triangles
use equal `maxBounces`; BSDF sampling alone runs one bounce deeper (trap 2).

| Scene | Lit pixels | Compared with | Samples | Whole image | Worst tile |
| --- | ---: | --- | ---: | ---: | ---: |
| Dance | 4,334 | triangles | 16,384 | 0.00011 | 0.00695 |
| Dance | 4,334 | alias against triangles | 16,384 | 0.00017 | 0.00838 |
| Dance | 4,334 | BSDF sampling alone | 2,048 | 0.00163 | 0.05624 |
| Dance | 4,334 | BSDF sampling alone | 32,768 | 0.00010 | 0.01381 |
| Mirrored panels | 3,660 | triangles | 16,384 | 0.00001 | 0.00127 |
| Mirrored panels | 3,660 | alias against triangles | 16,384 | 0.00003 | 0.00102 |
| Mirrored panels | 3,660 | BSDF sampling alone | 2,048 | 0.00008 | 0.01467 |
| Mirrored panels | 3,660 | BSDF sampling alone | 32,768 | 0.00008 | 0.00317 |

"Mirrored panels" has one panel with negative UVs under mirrored repeat and one hung upside down, which is
where a wrong UV Jacobian or a wrong leaf lookup would show. Playing seven pictures into a running tracer and then converging ends within 0.00001 (worst tile 0.00091, 4,212 pixels)
from a tracer built with the last picture.

**Scenes without a glowing picture.** The previous `trace.comp` was swapped into the same tracer with
`reloadIntegrator` and compared at 64 samples, 320 × 200, five bounces, 256,000 floats, with `temporalReuse` on and off. With no
emissive triangle every float has the same bits. With two plain lamps 45,944 floats differ, by at most 6.4e-5
relative and by less than 3.5e-7 for 99% of all floats: the arithmetic for a lone triangle is unchanged, and the shader compiler
rounds it differently now that a second branch sits beside it.

## Which wrong densities the checks notice

Two estimators that agree are evidence only if a wrong density would have made them disagree by more than the check
allows. `RayTracingGpuAudit --stage=sensitivity` (`PathTraceSensitivity.kt`) measures that: it rewrites one density in the
tracer a check has just built, through `reloadIntegrator`, and runs the check. The packaged shader never contains a fault.
A *density* fault scales the pdf in both places it is used, dividing the direct sample and weighting both strategies. A
*weight* fault scales it only where a BSDF hit is weighted, so the two weights of a direction no longer sum to one.

Measured 25 December 2026, M1 Max, KosmicKrisp, compute BVH; there are no ray queries on this machine, so that backend is unmeasured.
"Noticed" means the check failed. Every check passes with no fault. The number is the statistic that failed, or for a miss
the one that came closest to mattering.

| Check | Fault | 1% | 3% | 10% |
| --- | --- | --- | --- | --- |
| Emissive cube against environment, one bounce | emitter density | noticed, 0.0099 | noticed, 0.029 | noticed, 0.091 |
| | environment density | noticed, 0.010 | noticed, 0.030 | noticed, 0.100 |
| | emitter weight | **missed** | **missed** | **missed** |
| Coloured enclosure | emitter density | noticed, 0.00051 | noticed, 0.0014 | noticed, 0.0046 |
| | emitter weight | noticed, 0.00042 | noticed, 0.0012 | noticed, 0.0038 |
| Lamp box | emitter density | noticed, 0.0106 | noticed, 0.030 | noticed, noise did not fall |
| | emitter weight | **missed**, 0.00071 | **missed**, 0.00072 | **missed**, 0.00075 |
| Glowing pictures: dance | leaf density | noticed, 0.0044 | noticed, 0.013 | noticed, 0.041 |
| | leaf weight | **missed**, now over the bound, 0.00048 | **missed**, now over the bound, 0.0012 | noticed, 0.0033 |
| | emitter density | **missed**, now over the bound, 0.0046 | noticed, 0.013 | noticed, 0.0046 |
| | emitter weight | **missed**, now over the bound, 0.00048 | **missed**, now over the bound, 0.0012 | noticed, 0.0027 |
| Glowing pictures: mirrored panels | leaf density | noticed, 0.0034 | noticed, 0.010 | noticed, 0.031 |
| | leaf weight | **missed**, noticed since, 0.00045 | **missed**, now over the bound, 0.0012 | noticed, 0.0035 |
| | emitter density | **missed**, noticed since, 0.0035 | noticed, 0.010 | noticed, 0.0040 |
| | emitter weight | **missed**, noticed since, 0.00045 | **missed**, now over the bound, 0.0012 | noticed, 0.0028 |
| White furnace, mean within 0.9 to 1.05 | environment density | **missed**, 0.9962 | **missed**, 0.9915 | **missed**, 0.9749 |
| | environment weight | **missed**, 0.9958 | **missed**, 0.9904 | **missed**, 0.9719 |
| Environment arms (new) | environment density | noticed, 0.0076 | noticed, 0.023 | noticed, 0.074 |
| | environment weight | noticed, 0.0028 | noticed, 0.0083 | noticed, 0.027 |
| Medium: absorption | free-flight distance | noticed, 0.0082 | noticed, 0.024 | noticed, 0.079 |
| Medium: scattering furnace | environment density | noticed, 0.9990 | noticed, 0.9969 | noticed, 0.9901 |
| | environment weight | noticed, 0.9993 | noticed, 0.9981 | noticed, 0.9938 |
| | phase weight | noticed, 1.0006 | noticed, 1.0019 | noticed, 1.0060 |
| | free-flight distance | noticed, 1.0003 | noticed, 1.0010 | noticed, 1.0036 |
| Medium: single-scattering quadrature | environment density | noticed, 0.0049 | noticed, 0.014 | noticed, 0.045 |
| | environment weight | **missed** | **missed** | **missed** |
| | free-flight distance | noticed, 0.0042 | noticed, 0.012 | noticed, 0.039 |
| Medium: emitter connection | emitter density | noticed, 0.00087 | noticed, 0.0028 | noticed, 0.0095 |
| | emitter weight | noticed, 0.00061 | noticed, 0.0020 | noticed, 0.0069 |
| | phase weight | noticed, 0.00083 | noticed, 0.0022 | noticed, 0.0069 |
| | free-flight distance | noticed, 0.00056 | noticed, 0.0015 | noticed, 0.0049 |

The furnace rows give a mean that should be 1. All others are relative differences over the whole image.

**What was changed because of it.**

- The white furnace could not see a 10% error, because its band has to allow for the energy the GGX lobe loses. The band is
  unchanged. `PathTraceGpuSmoke.environmentArms`, in the same `base` stage, renders the same surface at one bounce, where the light
  sample has weight one, and at two, where it shares each direction with the BSDF sample. The means may differ by 0.0005 and
  differ by 0.000006 with no fault.
- The glowing-picture bounds were about 20 times the difference they were bounding. Against BSDF sampling the whole-image bound
  went from 0.006 to 0.0003 (0.00010 and 0.00008 with no fault). Between leaves, alias table and triangles it went from 0.002 to
  0.0005 (at most 0.00017). The worst-tile bound of 0.01 stays: one dark tile already differs by 0.0084. "Noticed
  since" was run again with the fault against the new bounds: the mirrored panels at 1% fail on all four faults and pass with none.
  "Now over the bound" (the dance, and 3%) is arithmetic on the statistics the first run printed.

**What stays blind, and to what.**

- *Emissive cube* and *quadrature* run at one bounce, where no weight is applied, so neither can see a weight error. That is what makes
  their densities a clean test. The coloured enclosure and the scattering furnace see the weights.
- *Lamp box* cannot see a wrong emitter weight at any size tried: the lamps are so small that BSDF sampling hardly ever hits one. It
  is a test of the density and of noise, and its PASS line should not be read as evidence about double counting.
- *Leaves against triangles* cannot see most of an emitter density error, since both samplers carry it. The 1% fault moved it by 0.0004.
  Only the comparison with BSDF sampling holds that down.
- *White furnace* on its own sees neither fault. It checks gross energy and that noise falls.

The control statistics repeated to all five printed digits between runs on this machine, so the tighter bounds are not a bet on noise here.
They have not been run on another GPU or through ray queries.

These runs shared the GPU with a docs recapture, so they give no timings. Sharing can also end one: a later run beside the smoke
catalog died with a Metal command-queue timeout (`VK_ERROR_DEVICE_LOST`).

## Two harness facts

**Equal sample budgets have to be made, not assumed.** `awaitSamples` polls, and the
render thread can fit one more dispatch in between the poll and `paused = true`. A
sixteen-sample overshoot at 256 samples is a 6.25% difference that looks exactly
like a shading change — it is what first broke the bit-for-bit inert check.
`PathTraceEmitterGpuSmoke.matched` runs the second configuration against whatever
count the first actually reached and retries until they agree.

**`PathTraceGpuSmoke.awaitSamples` has a 60-second deadline**, which a 65,536-sample
reference does not fit into on a machine that is doing anything else. Two runs died
there having reached 63,168 and 10,496 samples. That reads as a hang and is only load;
the emitter smoke carries its own 900-second deadline.

**The managed server's stdout log loses its last block.** A `println` from inside a
`start { }` coroutine goes to the server's stdout, not to the box's output buffer, so
`.field-backdoor/logs/*.managed-server.log` is where the smoke's numbers are. But the
box output event that `wait-output` matches arrives over the websocket *immediately*,
and the backdoor then stops the server — so the tail of the block-buffered stdout is
never flushed. The full regression sweep read 33 PASS lines with the final one missing,
which looks exactly like a test that silently did not run. Add
`--command 'sleep 8'` after the `wait-output` and it reads 34.

## Running it

CPU contracts, through the canonical runner:

```bash
uv run --project . python tools/run_field_tests.py --id four.pathtracing.contracts
```

GPU measurement and captures, headless, from a fresh scratch workspace on a dedicated
port (this is the exact invocation the numbers above came from):

```bash
uv run --project . --group backdoor python tools/field_backdoor.py \
  --json --port 19411 --scratch --graphics-context --timeout 3000 \
  --command 'macro write emitter_verify --file dev_docs/agents/demos/path_tracing_emitters/verify.yaml' \
  --command 'macro run emitter_verify' \
  --command 'wait-output pt_emitter_check --contains "EMITTER CHECK DONE" --timeout 2700'
```

Library `println` calls go to server stdout; box-code `println` goes to the box's output.
For this historical smoke, the library's numbers are in the managed-server log.
The original compute-only run took about four minutes on an M1 Max. The suite now runs
`COMPUTE_BVH` and, when enabled, `RAY_QUERY`, writing captures in
`build/emitter-check/<backend>/`. Every statistical assertion runs unchanged on each backend.

For a standalone run with a durable audit verdict:

```bash
uv run --project . --group backdoor python tools/field_backdoor.py --json --port 9730 --timeout 3900 \
  --command 'run-jvm-main afield.graphics.scene.fabricated.RayTracingGpuAudit --arg=--stage=emitters --timeout 3800'
```

That route writes `build/raytracing-audit/gpu/emitters/<backend>/` and `report.json`.
[NVIDIA audit results](RAY_TRACING_AUDIT.md) distinguish the new measurements from the historical
M1 numbers above.

The loadable demo beside that transcript is
[`dev_docs/agents/demos/path_tracing_emitters/`](agents/demos/path_tracing_emitters/README.md).
