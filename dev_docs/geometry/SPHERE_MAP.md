# Sphere maps and curvature of harmonic surfaces

Code: `afield.geometry.spectral.SphereMap`, `SphericalHarmonics.fit(map)`, `surfaceAt` and `surface`.
Page: `public/docs/spectral_geometry.md`, "The whole Bunny". Tests: `SphereMapTest`.

## How a map is made

1. Conformalized mean curvature flow (Kazhdan, Solomon, Ben-Chen), 120 implicit steps at unit area.
2. Projection to the sphere, local averaging around any flipped triangle, then a Möbius map that puts
   the area's centroid at the origin.
3. If the result is still not one-to-one, start again from Tutte's planar embedding, lifted by
   stereographic projection, and lower the angle energy. The flow fails on `capsuleMesh(height = 3)`,
   whose sides are long slivers.
4. `spreadArea(w)` minimizes angle + `w` × area with preconditioned L-BFGS. Its line search rejects any
   step that flips a triangle, so a one-to-one start stays one-to-one.

One-to-one is checked as no flipped triangles and a signed solid angle of 4π, both in doubles.

## Resampling, not least squares

`fit(map)` looks up the surface on the Gauss–Legendre grid through the inverse map. Least squares on the
vertices would weight the fit by where the scan happens to have vertices, and it goes ill-conditioned
where a map leaves a large empty patch: the conformal Bunny squeezes the ears by a factor of millions
and spreads few vertices over the rest. The grid gives an orthogonal projection of the
piecewise-linear surface, so truncating the degree and refitting at that degree agree.

## Measurements on the Bunny

Scan decimated to 6162 triangles (3083 vertices), scaled to size 2, 2026-12-23. No map had a flipped
triangle. *Area* is the area-weighted RMS of `areaDistortion()` in octaves. *Error* is the area-weighted RMS distance
from the scan's vertices. *Sensitivity* is the change of mean curvature per unit of independent Gaussian noise along the
vertex normals (σ = 0.001, RMS over 8 draws): the area-weighted median, and the mean over the most
sensitive tenth of the area.

| Area weight | Area | Error, degree 24 | Median, top tenth, degree 24 | Error, degree 32 | Median, top tenth, degree 32 |
| --- | --- | --- | --- | --- | --- |
| 0 | 5.01 | 0.1603 | 60, 360 | 0.1556 | 121, 653 |
| 0.1 | 1.69 | 0.0290 | 50, 417 | 0.0190 | 99, 719 |
| 0.3 | 1.26 | 0.0185 | 64, 364 | 0.0113 | 124, 618 |
| 1 | 0.86 | 0.0115 | 78, 311 | 0.0072 | 158, 545 |
| 3 | 0.55 | 0.0094 | 89, 317 | 0.0064 | 181, 517 |
| 10 | 0.29 | 0.0098 | 98, 354 | 0.0069 | 194, 562 |
| 30 | 0.14 | 0.0111 | 102, 351 | 0.0081 | 202, 591 |

The best area preservation gives neither the best position nor the steadiest curvature, and no weight wins every column.
This is one shape, one noise model and analytic curvature. It is not a reproduction of Yi and Choi (arXiv 2612.22991), who use
discrete estimators, a tail risk over H, K and the Laplace–Beltrami coordinates, and 39 meshes.

## What the paper does, for anyone extending this

It chooses a degree under a fidelity constraint, then moves the spherical points along tangent fields at that fixed degree
to lower the measured risk. The reported median training improvement is 0.81 % (conformal starts),
0.82 % (Tutte) and 0.50 % (area-preserving), the largest 11.91 %, with 114 of 117 cases improving on held-out probes.
It does not rank the mapping families. `spreadArea` is not that refinement, which is not implemented here.

## Traps

- **Convergence.** Relaxation from the conformal map crawls, then the ears open within about 50 steps.
  With a limit of 400 steps, weights of 1 and below had nearly settled and weight 30 had not (area 0.77 octaves instead of about 0.15).
  The limit is now 4000.
- **Small weights are not nearly conformal.** The angle term does not fix the Möbius freedom, so a
  small area term spends it on the most squeezed triangles: below 0.1 the ears take over the sphere and the paws blur.
- The first frame of a `three { }` docs video is the viewer's "waiting for data" screen. That is true of
  every such capture on the page and comes from the recorder, not the box.
