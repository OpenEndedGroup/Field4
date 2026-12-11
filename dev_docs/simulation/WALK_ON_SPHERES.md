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

## Not yet done

Walk on Stars (Neumann), the kinetic Gaussian level-set walk vs a grid reference, and an
acceleration structure for many segments (the shader loops over all of them, capped at 1024).
