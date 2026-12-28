# Density transport and the caustic glass built on it

`transportDensity` (`afield/geometry/spatial/density_transport.kt`) and `causticGlass` / `traceLight`
(`afield/simulation/optics/`). The user pages are `optimal_transport.md` and `glass_pictures.md`; this one holds
the method, the measurements and what went wrong on the way.

## The map

Find a convex ψ on the **target** rectangle with `det(∇²ψ(y)) · from(∇ψ(y)) = to(y)`; `∇ψ` says where light arriving
at `y` came from. Solving on the target's side keeps the sharp picture as a fixed right-hand side, and only
the (usually even) source has to be looked up at a moving place.

- Unknowns are cubic B-spline coefficients, one a pixel, with reflecting edges. Every stencil is 9-point.
- Newton on the logarithm of the equation, coarse grid to fine, BiCGStab behind a four-colour multigrid V-cycle.
- The source is averaged 3 × 3 over each pixel's image, **with the derivative of that average in the Jacobian**.
  Point sampling, or the average without its derivative, stalled for two sharp pictures.
- Source detail is faded in on each grid; line art that still stalls has its contrast brought up in steps.

A smooth map in closed form (separable densities), largest error against the grid:

| grid | 32 | 64 | 128 | 256 | 512 |
| --- | --- | --- | --- | --- | --- |
| error | 5.3e-4 | 1.3e-4 | 3.3e-5 | 8.2e-6 | 2.1e-6 |

A second, coupled map gives 7.4e-5, 1.9e-5, 4.6e-6 at 32, 64, 128. BiCGStab takes 1 to 4 iterations a step at every size.

**Limits.** No folds *at pixels*; between two pixels on a hard edge the spline can still crease, so `toTarget`
restarts its search from the nearest pixel when it sticks. A hard-edged disc as the *source* with `floor = 0.05` throws
"no fold-free map found"; at `floor = 0.3` it solves. `DensityTransportTest` pins both.

## As a plane map

`DensityTransport` is a [`PlaneMap`](../PLANE_MAPS.md) from the source rectangle to the target's. `partWay(t)` stops it early. With `q` the place light lands and
`S(q)` where it came from, light a fraction `t` of the way is at `(1 − t) S(q) + t q`. Every direction and every `t` is then one search: find the `q` whose
place at time `a` is the point given, and return its place at time `b`. Its derivative is `(1 − a) H + a I`, a symmetric positive matrix (`H` is the
spline's own Hessian), so the search is the damped Newton that `toTarget` always was. Going back from `t = 1` needs no search. The shader runs the same code.

- **Exact derivative.** Against the coupled closed form at 128²: places 4.9e-6 of the square out (the solver's own error), derivatives 4.6e-5, there and back 1.4e-11.
- **Outside the rectangle there is nothing**, and a line stops at the edge. The spline does continue there, as mirror images, but that is not
  an answer about the picture. A point within 1e-6 of the edge counts as on it, because lines hold floats.
- **Equal light between lines.** 40 upright bands across the Vermeer at 160 × 188 each hold a 40th of the light, to 0.56 % at worst, counted from
  the density at 36 places a pixel.
- **How finely to look.** A per-pixel table of how much the slope of `S` changes within two pixels goes to `MapPoint.detail`. Carried lines are within half their
  tolerance of the truth forwards, and 0.045 for 0.05 backwards.
- **In a crease** (between two pixels on a hard edge) the Hessian can have a negative eigenvalue; it is lifted to 1e-4 of the average so that there is a direction.
- `net()` is an even grid carried through `partWay(t)`: curves now, not chords.
- Rectangles start at 0. `Affine2D` on either side with `then` puts them elsewhere, so there is no second way to say so.

## The glass

Snell's law gives the normal that sends light from a point on the glass to its place on the wall. The slopes
are not a gradient, because deflection is not proportional to slope, so they are integrated by least squares (exactly, with a
cosine transform; conjugate gradients behind the nonsymmetric multigrid was slow). What is left is a smooth error in the
landing points, so the picture asked for is changed by its inverse and the map solved again from the last answer. The error the
design can see falls 2.6e-2, 2.8e-3, 2.0e-4, 1.8e-5 over three rounds.

## The check

`traceLight` traces the finished `TriMesh` by Snell and Fresnel at flat triangles and shares nothing with the design. All of
the light is accounted for: through, reflected, absorbed, trapped, missed.

| case | result |
| --- | --- |
| Vermeer, 384 points across, 3 M rays, 96 px | correlation with the target 0.9985 |
| Vermeer, 512 points across, 6 M rays, 128 px | 0.9979 |
| Lincoln, 384 points, 3 M rays | 0.9960 |
| light leaning 12° and −8° | 0.9721 with no correction rounds, 0.9880 with three |
| lamp at 400 mm | 0.9972 with no correction rounds, 0.9982 with three |
| flat pane | 0.917–0.926 a pixel, against 0.9216 from Fresnel |
| plano-convex lens | smallest spot at 122.7 mm, paraxial focus 124.0 mm |

The average pixel is 4 % out for Lincoln and 13 % for the Vermeer. The error is in the dark: pixels under half the
average light hold 92 % of it, and pixels brighter than average are 1.6 % out. A dark pixel holds only a few
of the flat triangles' patches of light, which shows as grain.

Relief for a 100 mm pane: Vermeer 14 mm for a wall at 200 mm and 45 mm at 80 mm; Lincoln 5.7 mm.

## Traps

- `MeshBvh.boxEntry` answered `Double.MAX_VALUE` for a miss, which is not greater than an unlimited search's
  `Double.MAX_VALUE`, so a ray that had hit nothing walked the whole tree. It is `POSITIVE_INFINITY` now.
- `reliefMesh`'s fan-shaped base makes slivers that a BVH cannot separate; the glass replaces it with strips.
- Bright streaks with a leaning or spreading light are real total internal reflection off the pane's sides. Edges are
  black by default.
- A path tracer working from the camera hardly ever finds a pea-sized lamp through the pane. Aiming
  the wall's bounces at the whole pane was tried in `trace.comp` and removed: only a sliver of the pane serves any one
  wall point, and 360 samples a pixel still left the picture as scattered dots. The documented scene gives the wall the light
  `traceLight` lands on it, and clamps indirect light so that lucky lamp hits do not count twice.
