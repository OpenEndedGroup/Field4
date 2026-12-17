# Coupled walks (arXiv:2612.21450) — notes

Code: `src/jvmMain/kotlin/afield/simulation/pde/CoupledWalks.kt` (`CoupledWalks`, `HeatWalks`),
test `src/jvmTest/kotlin/afield/simulation/pde/CoupledWalksTest.kt`, page section
`public/docs/walk_on_spheres.md#many-points-at-once-coupled-walks`, demo
`public/docs/assets/walk_on_spheres_coupled/metadata.edn`.

## Method choices
- Sphere steps (uniform on a circle) are mutually singular, so a maximal coupling merges them with
  probability 0. Coupled walks step uniformly *inside* the largest empty disk (ball mean value);
  Thorisson's residual algorithm gives the maximal coupling.
- Each walker couples to its nearest already-stepped walker in the same cluster whose disk overlaps;
  merged walkers are union-found and share the partner's value. Marginal law of each walk unchanged.
- Clusters are square tiles; common random numbers = walk w of every tile seeds the same stream.
  This gives visible tile seams in error maps; pilot-chosen CRN (the paper) is not built.
- Laplace only; a `WalkOnSpheres` with a source is refused.
- Heat: Feynman-Kac backwards in time, Gaussian steps σ ≤ 0.2·d (cluster-shared dt), a step ≥ d is
  treated as a boundary hit at the nearest boundary point, boundary value read at the *remaining*
  time τ. A walker with d < 0.25·max d leaves the cluster and finishes alone (otherwise one walker
  crawling along a wall held the cluster: 12 → 38 coupled walks per point at equal cost).

## Numbers (2026-12-16)
- Unit disk, u = x²−y²+0.5x, 64 points 0.05 apart, 32 walks, 30 runs: per-point RMSE 0.139 indep /
  0.138 coupled; neighbour-difference RMSE 0.198 / 0.101; steps 62 235 / 8 876.
- Equal cost: 16 indep walks RMSE 0.198; 116 coupled walks RMSE 0.088.
- Page square, 64×64 grid, 16 walks, reference 1024 coupled walks: RMSE 0.169 / 0.153, coupled at
  equal cost (86 walks) 0.070; steps 1.25M / 0.23M.

## Traps hit
- Heat boundary time: first draft used elapsed time instead of remaining time (bias +0.16 at t=2).
- Unsigned distance cannot tell inside from outside; Gaussian steps that overshoot escape. The
  step-≥-d kill rule plus σ ≤ d/5 keeps the exact-solution test within 0.03.
