# Rough solids (GPIS): model, bounds, measurements

User page: `public/docs/solid_notation.md#a-rough-surface`. Code: `SolidRough.kt` (model, CPU march),
`study/RoughSolidTracer.kt` (GPU), `src/jvmMain/resources/afield/four/solidsl/rough_*` (three compute
passes). Tests: `RoughSolidTest`. The idea of sharing one realization between all paths of a sample, and of
caching it with interval bounds, is ReCache-GPIS (arXiv 2612.25430); this is written from the
method, not ported, and differs in the noise, the tile layout and the march.

## The model

Field = `mean(p) + interp(clamp(noise(node), ±cutoff·σ))`, surface = its zero set.

- `mean` is the SolidSL field, evaluated analytically at every step. It is not cached.
- `noise` is `GpRbfFeatures`: N cosine/sine pairs, frequencies from N(0, 1/ℓ²), weights N(0, σ²/N). Both are
  redrawn per surface, so the marginal at a point is exactly Gaussian and the covariance over surfaces is
  exactly RBF. For one set of frequencies the covariance is only near RBF, so the joint law over
  surfaces is a mixture that tends to a GP as N grows. N = 128 by default.
- Outside the grid (the solid's bounds grown by `cutoff·σ`) there is no surface.

Per-axis linear interpolation loses variance. For RBF noise with spacing h, averaged over a cell, the
variance kept is `((2 + exp(-h²/2ℓ²)) / 3)³`: standard deviation 0.94σ at 2 cells per length, 0.97σ at 3,
0.99σ at 5.

## Between one surface and the average

`coherence` c: `noise = c·held(shared) + √(1−c²)·fresh(seed)`, two independent draws. Variance stays σ², and two
surfaces with the same `shared` seed have correlation c² at a point (with `fineLengthScale` ℓ' the covariance is
c²·k_ℓ + (1−c²)·k_ℓ'). c = 0 and c = 1 use exactly the waves of a plain draw, so both ends are the
pictures from before there was a coherence. The sum is clamped and sampled, so `reach`, the band and the
tile bounds need no change; the "held and fine" subject in `RoughSolidTest` runs through all of those tests.

Tried on the knob, amplitude 0.03, length 0.09 and 0.12 (2026-12-23):

- Same length scale, averaged: the lumps stay and lose focus. The blur is about σ√(1−c²) wide, so c has to be
  close to 1 to look coherent: at 0.9 it is still 0.44σ. From about 0.97 one stone is clearly readable.
- Fine length scale, averaged: almost the same picture; slightly flatter shading below c ≈ 0.9 and no visible
  difference at 0.96 and above. Not worth a control for this use alone.
- Fine length scale on one surface (`surfaces = 1`): the best of them, large lumps with a crisp weathered skin.
  c then sets the skin's strength. This is what the demo opens on.
- Not tried: letting the fresh part drift slowly in time.

One draw of 128 waves at ℓ' = 0.025 showed parallel ripples. They did not move with the sun or with a finer grid, and
other seeds had none: a single strong wave, repeated many times across the solid. 256 or 384 waves hide it.

## Why a grid and not the waves' own bound

`PlaneWaveField.lipschitzBound` and the sum of amplitudes are hard bounds, but both grow as √N. The
expected sum of amplitudes is σ√(πN/2), about 10σ at N = 64 and 14σ at N = 128, against a field that
rarely passes 4σ, so the band to search and the steps in it would be several times worse. On the grid, for a tile
of 8³ cells:

- **Range.** Trilinear weights are nonnegative and sum to one, so the interpolant stays within the
  minimum and maximum of the nodes.
- **Slope.** ∂/∂x of the interpolant is a weighted average of x-edge differences over h, so it is at most the
  largest of them over h; likewise y and z. The length of the three bounds the gradient.
- **Band.** A surface point has `|mean| ≤ cutoff·σ`. Its cell's corners are within √3·h of it, so
  their `|mean|` is at most `cutoff·σ + L√3h`. Nodes past that are left at zero without changing the surface.

`L` is `SolidExpr.lipschitz()`. min, max and polynomial smooth min/max all have gradients that are
convex combinations of their children's, so a tree of exact primitives has L = 1. A gyroid's
squared gradient is at most 3·scale². Twist, taper and a `Repeat` of something symmetric about its cell have proved
bounds too since 2026-12-24 ([`SOLIDSL_MARCH.md`](SOLIDSL_MARCH.md)). What is left without one gets
`SolidSlope.bound`, a labelled guess.

The march steps by `max((mean + lo) / L, f / (L + G))`, cut at the tile's wall, where f is the whole
field and G the tile's slope bound. It reports a hit at `f < h/100`.

## Measured, 2026-12-23, Apple silicon, KosmicKrisp

- March against brute force at steps of h/200, 4 solids × 3 surfaces × 400 rays: never past the
  first crossing, never stopped where f ≥ h/100. Stepping by `f` alone does pass surfaces on
  the grain scene, so the test can fail.
- 6000 draws at six separations: covariance within 4 standard errors of the kernel; kurtosis 3.0 ± 0.4.
- GPU against CPU (320 × 240 rays, 96 cells, `compareWithCpu`, three scenes; the demo's third box):
  hit distances agree to 1e-7 in the median and 2.1e-4 at worst, on scenes about 2 across; no ray hit on one side only.
  Nodes agree to 1.2e-6. A node that lies exactly on the band's edge may be sampled by one side only.
  A fourth scene with coherence 0.9 and two length scales agrees as well: nodes to 2.4e-7, 27,272 hits on both
  sides and none on one, distances to 1.0e-4.
  In one of the first three scenes 1 ray of 76,800 used up its 1024 steps.
- Time per sample at 160 cells, amplitude 0.03, length 0.09, two bounces: at most 8.4 ms at 1024 × 640 (the
  display's refresh, so an upper bound) and 15.5 ms at 2048 × 1280, a new surface every sample.
  A coherence between 0 and 1 doubles the waves. With 2 × 384 of them and 256 cells a new surface every sample
  takes 47 ms at 2056 × 1262; one held surface is sampled once and does not pay for its nodes again.

## Not done

- Conditioning the noise on data, other kernels, amplitude or length varying over the solid.
- Specular surfaces. The shading normal comes from the waves, not the interpolant the ray hit;
  for diffuse light this hides the cells, and for a mirror the mismatch would show.
- A comparison with another renderer's converged average. The evidence for the average is the
  exactness of each surface plus the statistics of the draws.
