# Neighbourhood-fitted splats (`TopoSplats`)

`src/jvmMain/kotlin/afield/graphics/render/TopoSplats.kt`, after Topo-GS (arXiv:2605.17011; method
only, no code or figures reused). Draws a 3D projection of n-D data as Gaussian splats shaped by
each sample's k-neighbourhood in the original space, packed into `GaussianSplatRenderer`'s 16-float
layout and drawn by `SplatRaster`. Public section: `public/docs/geometry_from_disk.md`, "Splats
fitted to a point cloud's neighbourhoods"; starting point `topo_splats`.

## How the fit differs from the paper

- The paper optimizes three loss terms together; here they are successive passes: Procrustes
  (d×3 polar factor of the cross-covariance, plus scale) predictions averaged per sample and blended
  in at weight 0.5 for 3 passes; local covariance of the refined neighbourhood; 2 passes of
  sign-aligned neighbour averaging of the regime axis (disc normal or needle direction).
- Layout is PCA (+ Gaussian jitter standing in for UMAP raggedness). Smile's UMAP was not used:
  it depends on the native ARPACK/BLAS path that `smile_mds.kt` already had to work around.
- `surface` in 0..1 grows the second axis from `thickness`·σ1 to σ1, so 1 is a round disc.

## Verified (`four.topo-splats.smoke`, 2026-12-18)

Eigen reconstruction 1.8e-15; T = C = 1 for an exact copy, T 0.508 shuffled; refinement raises T/C
on jittered Swiss roll (0.998 → 1.000) and Lorenz (0.979 → 0.998); trajectory needles median
|cos| 0.997 to the path tangent (mean 0.969: neighbourhoods spanning two turns), axis ratio 0.12;
discs ratio 1.0; fitted splats light 0.677 of pixels vs 0.196 for dots. Docs table (k 12, jitter
0.08): Lorenz T 0.918 → 0.988, C 0.910 → 0.992, Stress-1 0.127 → 0.045.

## Traps

- Lorenz with many loops is itself nearly a sheet: with stride 6 (≈25 loops) kNN spans strands and
  needle alignment drops to ~0.8. Defaults are stride 2, noise 0.003 (~8 turns, separated).
- All O(n²) (kNN, metrics); fine to ~2000 samples, slow beyond.
