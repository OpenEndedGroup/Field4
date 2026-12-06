# SolidSL structure search: method, measurements, traps

`afield.lang.solidsl.SolidProgramSearch.kt` (`SolidSamples.searchProgram`) recovers a construction
program from a sampled field, after ICAD (arXiv 2611.37246; no published code). The user-facing
explanation is in `public/docs/solid_notation.md#recovering-the-program`. This page records how it
was measured and what went wrong along the way.

## Measurement

`SolidSLProgramSearchTest` (jvmTest) runs on four parts. Each part is sampled with `sampleField(count = 1200, seed = 3)`,
uniformly in its bounds expanded by 25%, and searched with the default `SolidSearchOptions` (14 generations,
mu 10, lambda 16, 30 L-BFGS iterations per refine, band 0.12 of size, feature cost 0.004). Two
measures are taken against the hidden generator: IoU on a 48³ grid, and the mean |recovered field| at grid points within half a
cell of the true surface. The test asserts that at least 2 of the 4 parts reach IoU >= 0.90 with a
feature count within one of the generator's.

Results from 2026-12-06 (one run; the search is deterministic for a fixed seed):

| Part | gen. features | rec. features | IoU | surface dev. | note |
| --- | --- | --- | --- | --- | --- |
| plate + 2 bosses | 3 | 3 | 0.964 | 0.71% | one boss sometimes recovered as a block |
| flanged turned part + bore | 2 | 1 | 1.000 | 0.69% | bore folded into the revolve profile, rms 1.7e-10 |
| L-bracket + hole | 3 | 2 | 0.949 | 1.04% | hole missed; L built as block minus block |
| hex nut | 2 | 1 | 0.894 | 1.09% | revolved annulus; hexagon read as a circle |

A whole test run takes about 3 minutes, with about 300 gradient fits per part. Do not assert on wall time.

## Traps found while building it

- **The sign-only residual detector sees nothing.** A boss of radius 0.25 on a 2.4 plate holds 2 of
  1200 uniform samples. Residual features are therefore placed on samples whose *distance* residual
  exceeds a third of the band. Most of those samples lie around the missing feature, not inside it.
- **Fitness truncation starves new structure.** A newly added feature with unrefined numbers loses to jittered copies
  of the refined leader, so it never reaches the refined top half. Two fixes went in: truncation
  takes the best program of each structure first (`nicheTruncate`), and residual features get a
  10-iteration descent when they are created.
- **L-BFGS stalls on step one for detector seeds.** A cylinder sitting exactly on its bounding samples,
  or a revolve profile with a vertex on the axis, makes the line search give up with zero
  progress. `refine` then falls back to Adam (lr = 0.01 × size), and after that to a 1e-3 nudge of
  the start. Before the fallback, the flanged part's near-exact revolve seed was never refined.
- **`SolidFit.deadParameters` includes parameters that never moved.** A program that is already
  converged reports *every* parameter as dead. An early post-pass trusted that list, deleted the
  only additive feature, and left an empty program. Swallowed children are now removed by the
  ordinary pass that tries deleting each feature, never by trusting the dead list.

## Open directions

- Weight samples near the surface, or resample adaptively around the residual, so that small holes
  can earn their feature cost.
- Add an n-gon prism detector, for example by reading the symmetry of a z slice, so the nut's
  hexagon is proposed directly.
- Add a point-cloud objective (`SolidPointCloudFit`) so the search can run on scans and not only on
  sampled fields.
