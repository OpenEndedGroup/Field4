# RBF Your SDF — sharp corners from sampled distance fields (2D and 3D)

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
~0.005 of every rectangle corner at n=16. 
## 3D (RbfSdfReconstruction3D, polygonized by marchingCubes at 4x the sample grid)

| shape | n | MC Hausdorff | RBF Hausdorff | MC Chamfer | RBF Chamfer | RBF time |
| --- | --- | --- | --- | --- | --- | --- |
| cube | 8 | 0.0975 | 0.0893 | 0.0108 | 0.0086 | 0.4 s |
| cube | 12 | 0.0947 | 0.0399 | 0.0082 | 0.0036 | 0.5 s |
| cube | 16 | 0.0934 | 0.0272 | 0.0065 | 0.0022 | 3.7 s |
| CSG (2 boxes) | 8 | 0.2079 | 0.0786 | 0.0286 | 0.0106 | 0.2 s |
| CSG | 12 | 0.1511 | 0.0699 | 0.0154 | 0.0051 | 0.6 s |
| CSG | 16 | 0.0982 | 0.0380 | 0.0070 | 0.0033 | 3.0 s |

Implied points within a merge radius of a grid node are dropped (a duplicate centre made the CSG
system singular).

## Edge wobble: kernel and band (2D, n=16, Hausdorff)

| kernel | band 1.5 | band 2.5 | band 4.0 |
| --- | --- | --- | --- |
| cubic, square | 0.0281 | 0.0176 | 0.0076 |
| thinPlate, square | 0.0295 | 0.0132 | 0.0069 |
| linear, square | 0.0353 | 0.0069 | 0.0112 |
| cubic, star | 0.0387 | 0.0222 | 0.0228 |
| thinPlate, star | 0.0401 | 0.0211 | 0.0227 |
| linear, star | 0.0491 | 0.0231 | 0.0231 |

A 4-cell band as the default helped the square at every n but cost the star 3x at n=12
(0.025 -> 0.075) and 2x at n=24, so the default stays cubic with a 2.5-cell band. No setting removes
the wobble everywhere.

## Edge wobble: cause and the tangent-line snap (RbfSdfEdgeErrorTest, 2026-12-06)

Metric: `|field|` at true-boundary points more than one cell from every corner (2D: 400 points per
edge; 3D: face points more than a cell from every edge, and for the CSG more than a cell from the
other box's surface). Field value, not contour distance, so it isolates the edges from the corners
that dominate Hausdorff. Shapes: square and star as in RbfSdfReconstructionTest, a rectangle (square
scaled 0.6 in y; note the test's "square" is the docs page's 10x10 "rectangle"), the two-squares union, the cube and the CSG of RbfSdfReconstruction3DTest.

Cause. Bilinear interpolation of the samples has a 5-50x *lower* mean edge error than the RBF on
axis-aligned edges (square n=16: 0.000085 vs 0.000460): the RBF adds the wobble. Binned by distance from
the nearest corner (rectangle, n=16, max |field|): 0.0060 at 0-0.5 cells, 0.0036 at 1-1.5, 0.0019 at
2-2.5, 0.0008 at 3.5-4. It is the cubic RBF of each block overshooting around the corner's dense data
(implied-point cluster plus radial samples), decaying along the edge; the profile along the rectangle's
bottom edge at n=10 crosses zero at each implied point. Not conditioning (bigger blocks, 64 cells:
identical numbers), not a missing polynomial (RbfField already fits the affine trend).

Fix kept: `flatTolerance` (default 0.05 cell). Each of the cell's 4 (3D: 8) nodes with an eikonal-ok
gradient predicts `d + g·(p − node)`; if their spread is under the tolerance, use the bilinearly
weighted prediction, smoothstepping back to the RBF as the spread grows. Exact on a straight edge.
Before -> after, mean edge error:

| shape | n=10 | n=16 | n=24 | n=32 |
| --- | --- | --- | --- | --- |
| square | 0.00102 -> 0.00060 | 0.00046 -> 0.00027 | 0.000135 -> 0.000074 | 0.000094 -> 0.000052 |
| rectangle | 0.00147 -> 0.00129 | 0.00074 -> 0.00038 | 0.000247 -> 0.000089 | 0.000100 -> 0.000052 |
| star | 0.00244 -> 0.00244 | 0.00053 -> 0.00054 | 0.000163 -> 0.000129 | 0.000112 -> 0.000088 |
| union | 0.00087 -> 0.00065 | 0.00094 -> 0.00085 | 0.000188 -> 0.000116 | 0.000102 -> 0.000061 |

3D face mean: cube n=10 0.00177 -> 0.00160, n=12 0.00126 -> 0.00080; CSG n=10 unchanged, n=12
0.00228 -> 0.00218. The max edge error and every Hausdorff/Chamfer number in the other three tests are
unchanged to five digits: those live within two cells of a corner, where the nodes see different edges
and the snap stays off. The docs chart (functions_examples.md, the docs rectangle at n=16) shows
the same shape: 0.012 at 0.25 cell, 0.002 at 1.75, then RBF-only ~0.001 vs snap 0 past 3.25 cells. That near-corner overshoot is the remaining open problem.

Tried and not kept (max/mean edge error, all four 2D shapes, n=10/16/24): thin-plate kernel halves the
max on square/rectangle/union but worsens star n=24 (0.00285 -> 0.00312) and union Hausdorff
(0.0240 -> 0.0256 at n=24); smoothing 1e-4 helps n=10/16, hurts n=24 (rectangle max 0.0023 -> 0.0032);
smoothing 1e-5 the reverse at n=10; dropping crease samples from the data hurts the square at n=10
(0.0042 -> 0.0163) and the union at n=24 (0.0027 -> 0.0199); a 4x4-node stencil for the snap reached
fewer points than 2x2 and won less; no implied points at all is 2-5x worse.

## Unions with concave corners (RbfSdfUnionTest, 2026-12-05)

Two squares (half 0.42 at (-0.22,-0.17); half 0.38 at (0.27,0.21) turned pi/7) and two cubes (half
0.4 at (-0.2,-0.16,-0.08); half 0.36 at (0.24,0.2,0.12) turned pi/7 about z), unioned with `min`.
"Concave zone" = true boundary within 0.05 of both parts; its error is the one-sided distance from
those points to the reconstruction.

| shape | n | MS/MC overall | RBF overall | MS/MC concave | RBF concave |
| --- | --- | --- | --- | --- | --- |
| two squares | 10 | 0.1396 | 0.0983 | 0.1396 | 0.0983 |
| two squares | 16 | 0.0767 | 0.0611 | 0.0767 | 0.0611 |
| two squares | 24 | 0.0711 | 0.0240 | 0.0711 | 0.0058 |
| two squares | 32 | 0.0266 | 0.0125 | 0.0162 | 0.0125 |
| two cubes | 10 | 0.1755 | 0.1300 | 0.1236 | 0.1300 |
| two cubes | 16 | 0.1230 | 0.0564 | 0.0509 | 0.0543 |

In 2D the concave corners carry the worst error for both methods at coarse grids. In 3D the concave
edges are no better than marching cubes. Before the filters below, the two-squares union at n=24 grew
stray contours (Hausdorff 0.82): a `min` union is not a distance field inside the solid, so interior
samples implied points on the parts' buried edges. Implied points are now dropped when they sit on a
grid node, when the 4^d nodes around them do not change sign, or when the grid interpolates them more
than 0.25 cells inside; and beyond the band the field falls back to grid interpolation. A symmetric
version of the 0.25-cell test also discarded convex-corner points (square 0.018 -> 0.028, star n=12
0.025 -> 0.078), hence inside-only.
