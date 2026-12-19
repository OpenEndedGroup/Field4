# SurfacePoints — measurements and traps

`src/jvmMain/kotlin/afield/geometry/mesh/surface_points.kt`; user docs in
`public/docs/mesh_examples.md#points-on-a-surface`; test `SurfacePointsTest`.

## Method
Tangent-plane repulsion, kernel `w(t) = (1 − t)²`, `t = r / (2 h_ij)`, `h_ij` the mean of the two
spacings; move = 0.25 h · Σ w · direction, capped at 0.25 h; Newton projection along the
finite-difference gradient (step clamped to h, tolerance 1e-4 h). Every 4 steps the support
`1 + Σ (1 − t²)²` is compared with the hexagonal value 4.75; above ×1.1 a point is removed, below
×0.9 one is inserted one h from the neighbour centroid, at most 5% of the count each way per pass.
Seeding: area×1/h² weighted triangle sampling of a 40³ march, then projection.

## Numbers (SurfacePointsTest, 2026-12-20)
| case | points | hex estimate | nearest/h mean | sd |
| --- | --- | --- | --- | --- |
| sphere r=1, h=0.15, 150 steps | 640 | 644 | 0.915 | 3.3% |
| torus 1/0.4, h=0.12, from 300, 300 steps | 1187 | 1266 | 0.935 | 3.3% |
| torus, h 0.08 (x>0) / 0.16, 200 steps | 1681 | 1776 | 0.919 | 6.3% |
Density ratio across the h step: 3.77 (ideal 4). Max |f| ≤ 2e-5 everywhere.
Demo box 2 (SolidSL drilled part, curvatureSpacing 0.025..0.07): sd 14%, largest move stays at the
0.25 h cap — not converged; the spacing jumps across sharp edges.

## Traps
- A kernel whose force vanishes at contact (derivative of (1 − t²)²) collapses the points into
  coincident pairs: nearest/h mean 0.006. Use one that is strongest at t = 0.
- A 0.8/1.2 insert/fuse dead band stalls the count 17% low from a sparse start; 0.9/1.1 gives 6%.
- In the Three.js viewer, pointed FLines drawn with a mesh were hidden everywhere but the
  silhouette, even lifted 0.03 off it, so the demos draw dots only. Not investigated.
