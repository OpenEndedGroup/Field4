# RBF Your SDF — sharp corners from sampled distance fields (2D)

Implementation: `afield/math/functions/RbfSdfReconstruction.kt` (after Cheng & Gingold, arXiv:2609.06209).
Test: `RbfSdfReconstructionTest`. Docs: functions_examples.md "rbfSdfReconstruction2D".

Symmetric Hausdorff distance to the true polygon, domain [-1,1]², RBF contoured at 8x grid resolution
(2026-12-05):

| shape | n | marching squares | RBF + implied points |
| --- | --- | --- | --- |
| rectangle | 8 | 0.10749 | 0.05228 |
| rectangle | 12 | 0.08790 | 0.01335 |
| rectangle | 16 | 0.07267 | 0.01761 |
| rectangle | 24 | 0.03229 | 0.00794 |
| rectangle | 32 | 0.02874 | 0.00973 |
| star (10 pt) | 12 | 0.12580 | 0.02468 |
| star | 16 | 0.09266 | 0.02224 |
| star | 24 | 0.08140 | 0.00833 |
| star | 32 | 0.03983 | 0.00601 |
| star | 48 | 0.03181 | 0.00479 |

Notes: implied-point *counts* were not a reliable corner detector at coarse resolution (central
differences fail the eikonal filter near the corner's medial axis), but implied points do land within
~0.005 of every rectangle corner at n=16. Open: 3D (marching cubes baseline), error-vs-resolution
figure.
