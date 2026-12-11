# SolidSL structure search: method, measurements, traps

`afield.lang.solidsl.SolidProgramSearch.kt` (`SolidSamples.searchProgram`) recovers a construction
program from a sampled field, after ICAD (arXiv 2611.37246; no published code). The user-facing
explanation is in `public/docs/solid_notation.md#recovering-the-program`. This page records how it
was measured and what went wrong along the way.

## Measurement

`SolidSLProgramSearchTest` (jvmTest) runs on four parts. Each part is sampled with
`sampleSurfaceField(count = 900, seed = 3)`, which draws 70% of the points within 6% of the part's
size of the surface and the rest uniformly in the bounds grown by 25%. The search uses the default
`SolidSearchOptions` (seed 1, mu 10, lambda 16, 30 L-BFGS iterations per refine, band 0.12 of size,
feature cost 0.004), with 14 generations for the bracket and plate and 4 for the nut and turned part.

The test pins each recovered **structure** exactly, as `structureOf` spells it. It also asserts an
IoU floor against the hidden generator, measured on a 48³ grid with one jittered point per cell.
Surface deviation is the mean |recovered field| at grid points within half a cell of the true
surface. The suite takes about 30 s: one search per part, cached across the tests.

### Before and after (2026-12-06)

| Part | First night (1200 uniform samples) | Now (900 surface samples) |
| --- | --- | --- |
| L-bracket + hole | IoU 0.949, 2 features: hole missed, L built as a block minus a block | IoU 1.000, `+BLOCK +BLOCK -CYLINDER`, the generator's program |
| plate + 2 bosses | IoU 0.964, 3 features, one boss a square block | IoU 1.000, `+BLOCK +CYLINDER +CYLINDER`, the generator's program |
| flanged turned part + bore | IoU 1.000*, 1 revolve | IoU 0.999, `+REVOLVE6`: the bore folded into the profile (equivalent and shorter) |
| hex nut | IoU 0.894, a revolved annulus (hex read as a circle) | IoU 1.000, `+PRISM6 -CYLINDER`, the generator's program |

\* The first night's IoU sampled cell centres, so it was fragile. The same turned-part program read 1.000 on one run and
0.935 on another, because its flange face lies on a plane of cell centres (see the traps below).

Fitness curves (seed 1, the docs figure). The bracket goes -0.055 → -0.045 (gen 3) → -0.024
(gen 6) → -0.012 (gen 8, the hole). The plate stays at -0.163 until gen 4, reaches -0.017 at gen 5
(the bosses), and ends at -0.0125. On the first night the bracket's curve was flat from generation
2 to 14.

Seed sweep (seeds 1–3) at the full settings: the bracket gets the program and IoU 1.000 on all
three, the plate gets 3 features with IoU 0.979–0.988 on all three (before the kind pass, one boss
was a block or a pentagon prism on each seed), the turned part gets IoU 0.999 on all three, and the
nut gets IoU 1.000 on all three.

### What still fails

- At 600 samples and 8 generations, the bracket's hole is missed on all three seeds, and on seed 1
  the plate gets a bar across both bosses. The hole only arrives at generation 8–10.
- With uniform samples, small features are missed at any budget, because the objective prefers
  the program without them.
- Everything is Z-aligned: there is no X or Y hole, chamfer or fillet in the vocabulary.

## Why the first night's curve was flat

The search was not failing; the objective was wrong. With uniform samples, the true
three-feature bracket scored -0.0120 and the bracket without its hole scored -0.0104, so the hole
cost more in feature penalty than it saved in loss. With shell samples, the same two programs score
-0.0120 and -0.0254. Each of the other fixes then mattered on a particular part:

- **n-gon detector + "regular polygon" mutation (nut).** The four-sided prism seed must gain two
  vertices to become a hexagon, and each intermediate fits worse than the circle a revolve gives.
- **Slab detector (plate).** The bounding block of a plate with bosses is as tall as the bosses.
  From there, carving is cheaper than rebuilding, so the search got stuck in a block with cuts.
- **Through-bore cut (bracket, nut).** A blind cut sized to five residual samples leaves a skin. A
  Z cylinder through the whole part is one feature and is right first time.
- **Window cost + block clipping (bracket, plate).** Without them, the cheapest trim was a cut 11
  times the part's size placed so that only its corner touched. Blocks are clipped to the window,
  which leaves the solid inside the window unchanged, and anything still outside costs fitness.
- **Kind pass (plate).** After the search, each feature is tried as a cylinder and as a block and
  refitted. This turned a pentagon-prism boss and a square-block boss into cylinders.

## Traps found while building it

- **The sign-only residual detector sees nothing.** Residual features are placed on samples whose
  *distance* residual exceeds a third of the band, not on samples with the wrong sign.
- **Fitness truncation starves new structure.** It is fixed by niching (`nicheTruncate`, the best
  program per structure first) and by giving each new feature a 10-iteration descent at birth.
- **L-BFGS stalls on step one for detector seeds** (vertices exactly on sample extremes, or on
  the axis). The fallback is Adam, then a 1e-3 nudge of the start.
- **`SolidFit.deadParameters` includes parameters that never moved**, so an already converged
  program reports *every* parameter as dead. Swallowed children are removed by trying to delete
  each feature, never by trusting that list.
- **An IoU measured at cell centres is fragile.** A flange face at z = 0.2500005 against 0.25 lay
  on a plane of centres and flipped a whole layer: IoU 0.935 for a correct program. Both measures
  now place one jittered point (fixed seed) in each cell; `iouIsNotFooledByAFaceOnTheGrid` pins it.

## Open directions

- Detectors and mutations for X and Y holes, so the vocabulary is not only Z-aligned.
- A point-cloud objective (`SolidPointCloudFit`), so the search can run on scans and not only on
  sampled fields.
- Adaptive resampling around the residual, which would let the cheap budget find small holes.
