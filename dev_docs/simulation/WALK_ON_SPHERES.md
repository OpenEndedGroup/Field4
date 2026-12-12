# Walk on Spheres — status and findings

Source: scout card 472751fbe7d8, arXiv:2612.06344 ("Beyond Spheres and Stars"). Page:
`public/docs/walk_on_spheres.md`. Demo: `dev_docs/agents/transcripts/walk_on_spheres_gpu.yaml`.

## What exists

- `afield.simulation.pde.WalkOnSpheres` / `WosBoundary`: CPU reference, 2D Laplace with Dirichlet
  data on segment boundaries (or closed FLines), Poisson source via the disk Green's function.
  `WalkOnSpheresTest` checks harmonic disk data, the 1/sqrt(N) rate, and -Δu = 4 → 1 - r².
- `WalkOnSpheres.trace` records a walk's circles for drawing; `WosBoundary.pieces` builds a
  boundary from (FLine, value) pairs, keeping straight runs as one segment; `forEachSegment` feeds a
  GPU buffer.
- GPU: a fragment shader on a float `PingPongRenderToTexture`, accumulating (sum, sumSq, -, count)
  per pixel every frame, walk rate throttled by `walksPerSecond`. The boundary (N1211-1, done) is a
  std430 storage buffer `Boundary` written from FLines: square edges in code, disks from drawing-layer
  marks inside a frame beside `wos solve` (red +1, blue -1, else 0). `notation.onChange` re-uploads
  and resets; `moveEvery`/`restartEvery` drive the docs films.

## Traps found building it

- **Module blending is on by default.** With a count in alpha the blend silently destroys the sums
  (uniform grey output, no error). Set `blend = false` in `moduleHere { }` for any accumulation
  target.
- Don't derive the query point from `textureSize(sampler)` of a feedback texture: on the first
  frames it can resolve to a placeholder ("Cannot resolve texture" warning) and give the wrong
  size. Pass the position from the vertex shader instead.
- A ping-pong half that was never written can hold NaNs; reset for the first few frames and drop
  non-finite previous values.
- Push lambdas can run more than once per frame; key "frames since reset" on
  `renderer.frameCounter`, not a counter incremented in the lambda.

- **One descriptor set per graphics module.** Every set layout Field builds is a push-descriptor
  layout, and Vulkan allows only one per pipeline: a texture at set 0 plus an SSBO at set 1 fails
  `vkCreatePipelineLayout`. Put the SSBO in set 0 at another binding.
- `frames { }` in an *executed* box never ran; a per-frame loop in a graphics box wants the box
  launched with `loop { }`.
- `record-native` films at whatever the renderer manages (8 fps with the 60-segment boundary); the
  walk-rate throttle keeps the convergence visible regardless.
- FLine has no public `circle(...)`; box code here builds a polyline ring.

## GPU against the CPU reference (`four.walk-on-spheres.gpu`)

`src/jvmMain/kotlin/afield/examples/four/WalkOnSpheresGpuSmoke.kt` (smoke id
`four.walk-on-spheres.gpu`, `run_field_tests.py --id four.walk-on-spheres.gpu`) checks that the GPU
path and `WalkOnSpheres` agree.

Method:

- The walk is the transcript's own: the smoke reads `walk_on_spheres_gpu.yaml`, takes the
  `wos_solve` fragment's `hash`, `random01`, `closest` and `walk` functions verbatim, and compiles them
  into a `GpuProbe` compute stage over a 128 x 128 grid of [-1, 1]², accumulating (sum, sumSq, -,
  count) per pixel as the fragment shader does (`#define boundary pc.bnd` points them at a
  buffer-reference copy of the `Boundary` layout). The shader's epsilon (2e-3) and step cap (64) are
  parsed from that source and given to the CPU `WalkOnSpheres`, so both run the same estimator, bias
  included. Editing the transcript's walk changes what the smoke runs; removing its shell or step loop
  fails the smoke loudly.
- Boundaries are built from FLines with `WosBoundary.pieces` / `fromLines` and uploaded in the
  transcript's std430 layout (header, then (ax, ay, bx, by), (va, vb, -, -) per segment).
- Tolerance is derived, not picked: at each probe pixel z = |gpu - cpu| / sqrt(s²_gpu/N_gpu +
  s²_cpu/N_cpu), with each s measured from the walks' own sumSq; the limit is the two-sided normal z for
  a family-wise false alarm of 1e-3 over all 24 gated comparisons (Bonferroni): z = 4.10. Against a
  closed form the allowance is z·s_gpu/sqrt(N_gpu) + epsilon·max|∇u| (the epsilon-shell bias bound).
- N_gpu = 4096 walks per pixel (32 per frame, 128 frames), N_cpu = 20000 per probe; 6 probes per case.
  Readback PNGs (sum/count, blue -1 to red +1) go to `build/walk-on-spheres-gpu-smoke/`.

Cases and numbers (2026-12-12, Apple M1 Max, KosmicKrisp, 17 s of accumulation):

| case | segments | max \|gpu-cpu\| | mean \|gpu-cpu\| | max z | vs closed form |
| --- | --- | --- | --- | --- | --- |
| disk r=0.95, g = x²-y²+x/2 (`fromLines`) | 299 | 0.0060 | 0.0041 | 0.49 | max 0.0104, mean 0.0054 (gated; allowed 0.035-0.055) |
| transcript default: walls + hot/cold disks (`pieces`) | 59 | 0.0097 | 0.0049 | 0.90 | none |
| square walls, top +1, bottom -1 | 4 | 0.0128 | 0.0084 | 1.11 | Fourier series, max 0.0118, mean 0.0056 (reported, not gated: the corner jumps make epsilon·max\|∇u\| unbounded) |
| negative control: top uploaded at 1.1, CPU at 1.0 | 4 | 0.0911 | 0.0377 | **11.64** | must fail: detected |

The negative control runs in the same smoke and the smoke fails unless it is detected (max z 11.64 >
4.10; at (0.008, 0.852), just under the top wall, the GPU reads 0.925 against the reference's 0.834).
The transcript stays COMPILE_ONLY in `DemoTranscriptExecSmokeTest`: replaying it needs its own
renderer parent and native window, as every renderer-parent transcript in that list does; this smoke is
what runs its GPU walk.

## Not yet done

Walk on Stars (Neumann), the kinetic Gaussian level-set walk vs a grid reference, and an
acceleration structure for many segments (the shader loops over all of them, capped at 1024).
