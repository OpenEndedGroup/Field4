# Walk on Spheres — status and findings

Source: scout card 472751fbe7d8, arXiv:2612.06344 ("Beyond Spheres and Stars"). Page:
`public/docs/walk_on_spheres.md`. Demo: `dev_docs/agents/transcripts/walk_on_spheres_gpu.yaml`.

## What exists

- `afield.simulation.pde.WalkOnSpheres` / `WosBoundary`: CPU reference, 2D Laplace with Dirichlet
  data on segment boundaries (or closed FLines), Poisson source via the disk Green's function.
  `WalkOnSpheresTest` checks harmonic disk data, the 1/sqrt(N) rate, and -Δu = 4 → 1 - r².
- GPU: a fragment shader on a float `PingPongRenderToTexture`, accumulating (sum, sumSq, -, count)
  per pixel every frame. The boundary is analytic in the shader (square + two disks).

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

## Not yet done

Walk on Stars (Neumann), the kinetic Gaussian level-set walk vs a grid reference, boundaries from
the drawing layer (`notation`) streamed into a GPU segment buffer, and live reset on boundary edit
without re-running the boxes.
