# Implicit cloth: method, numbers, traps

Code: `src/jvmMain/kotlin/afield/simulation/physics/ImplicitCloth.kt` (`ImplicitCloth`,
`ClothSolverRace`); tests `src/jvmTest/kotlin/afield/simulation/physics/ImplicitClothTest.kt`.
Page: `public/docs/physics.md#implicit-cloth-one-step-as-a-minimisation`. Demo:
`dev_docs/agents/transcripts/implicit_cloth_solvers.yaml`.

## Method
- Backward Euler as minimisation of E(x) = 1/(2h²)‖x − x̃‖²_M + Σ ½k(ℓ − L)² + Σ m g y, x̃ = x + h v.
  Double precision mass-spring grid: structural, shear (k/2), skip-one bending springs.
- `vertexHessian`: per-vertex 3×3 block, spring blocks PSD-projected by clamping `1 − L/ℓ` at 0.
- VBD: Gauss–Seidel in index order, Cramer 3×3 solve, local backtracking (6 halvings) on the
  vertex's own energy terms. No colouring (CPU, sequential).
- Newton-CG: Jacobi-preconditioned CG on the projected Hessian (matrix-free `hessianTimes`),
  relative tolerance 1e-3, ≤60 CG iterations, Armijo backtracking.
- `beginStep()` starts iterations from x̃; pinned vertices stay put.

## Numbers (2026-12-12, M-series CPU)
- 6×5 moving sheet: 4,000 VBD sweeps vs 30 Newton steps (CG tol 1e-10) agree to 8.3e-10 max
  coordinate difference; residuals 7.8e-7 and 1.3e-7.
- 16×16: VBD sweep 52 µs, Newton step 1.7 ms. Warm race scene (20 warm-up steps): Newton reaches
  residual ~6e-9 after one step (8 ms); 40 VBD sweeps take residual only 0.243 → 0.200.
- 20 random sheets (5–22 a side, random pins/stiffness/rotation), time to cut the energy gap
  100×: VBD 8.6 ms, Newton 2.9 ms; 10⁴×: VBD 29 ms (19/20 within 2 s), Newton 6.0 ms.

## Traps
- Without the PSD clamp, VBD's block solve diverges in compression.
- At 4 iterations/step VBD's residual stays ~1–3 and its live sheet over-stretches and wrinkles; Newton stays ~1e-4.
- `ClothSolverRace` warms the sheet first; from a cold `beginStep()` the first residual is huge
  and dominates the curves.

## Tried, didn't win: a learned iteration (NeDO-style)
Branch `nightly/2026-12-12/1-learned-cloth-solver` (not landed). After NeDO (Zhou et al. 2026).
Round 1: per-vertex MLP mixing hand-made directions, greedy loss; it lost to VBD on residual.
Round 2: 37K-weight message-passing net (latent state, 5 neighbour+global hops, direct move),
trained through 16 unrolled iterations on summed log energy gap, 24K scenes, 20 min. Equal
iterations it beat VBD (gap at 50 its 10^-4.3 vs 10^-1.7), but it cost 6.3 ms per iteration (125×
a sweep): 96 ms vs VBD 8.6 ms / Newton 2.9 ms to gap÷100. Below ~16 iterations it was not reliable:
the residual rose in early iterations and the live sheet showed creases at 4 iterations/step.
Verdict (Marc): done; keep the implicit core.
