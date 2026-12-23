# One point relaxation: stipples and surface points

`PointRelaxation` (`src/jvmMain/kotlin/afield/geometry/spatial/point_relaxation.kt`) is the
repulsion relaxation behind `SurfacePoints` (`afield/geometry/mesh/surface_points.kt`) and
`PlanePoints` (`afield/geometry/spatial/plane_points.kt`). A `PointConstraint` says where the
points may be. It projects a point back onto its set, gives the normal so that moves stay
tangent, and can name mirror walls.

| | constraint | seeding | count |
| --- | --- | --- | --- |
| `SurfacePoints` | Newton steps onto the field's zero set, inside the bounds; normal = gradient | area-weighted triangles of a marching-cubes mesh | adaptive (support measure) |
| `PlanePoints` | clamp to the rectangle; normal `+z`; the four edges are mirrors | stratified over a 128-wide grid, weighted `1/h²` | adaptive |
| `SurfacePoints(mesh, spacing)` | `MeshSurface` (`mesh_surface.kt`): nearest point through a `MeshBvh`; crease-aware interpolated normal; open borders are mirrors | area-weighted triangles of the mesh, refined | adaptive |
| `PlanePoints(shape, spacing)` | `PlaneRegion`: the outline resolved under its fill rule (`java.awt.geom.Area`), points outside go to its nearest edge; the edges are mirrors | the same grid, weighted by how much of each cell is inside | adaptive |
| `Stippler` | — (not on the core) | Hilbert-curve stratified | fixed |

## Why Stippler is not on the core

The brief proposed moving `Stippler` onto the same core as well. It does not fit. `Stippler` is
weighted Lloyd relaxation. Each step builds the Voronoi cells with an exact distance transform on a
raster and moves every point to its cell's density-weighted centroid. Nothing repels, there is
no spacing field and no tangent projection, and the count is fixed by construction.
(`StipplingTest.relaxationDoesNotDriftTowardsTheCvtOptimum` pins the fact that Lloyd keeps the
start's regional counts.) Rewriting it as repulsion would change every existing stipple and
capture. So the unification stops at the honest point:

- the relaxation, its spatial hash, its support measure and the insert/fuse rule are shared by
  the plane and the surface;
- `Stippler` gains a trailing `initialPoints` parameter, so a count chosen by `PlanePoints` can be
  Lloyd-polished (`Img.stippleAdaptive(..., lloyd = n)`);
- `imageSpacing(img, hMin, hMax)` turns brightness into `h = hMin / √(brightness^power)`, which
  matches `Stippler`'s point density `∝ brightness^power` wherever `h < hMax`.

## Mirrors

With no walls, points in a rectangle feel nothing beyond the edge. They pile onto it, and the
support measure there reads about half of ideal, so the insert rule keeps adding points along
the edge. A `PointConstraint.mirrors` plane reflects the point and its grid neighbours, and those
images count in both the force and the support. The images of neighbours more than one grid cell
away are missed, and their kernel weight is small. In `PointRelaxationTest`, fewer than 1 point in
50 sits within `0.1 h` of an edge.

## Measurements (jvmTest, this branch)

- `SurfacePointsTest` before and after the refactor printed identical lines: sphere 640 points,
  nearest/h 0.915 sd 0.030; torus from 300 → 1187; graded torus ratio 3.38. The core consumes the
  random source in the same order, so this is bit-for-bit the same relaxation.
- `PlanePoints` 320×240 at h = 8 from 900 points: 1311 (hex estimate 1385), nearest/h 0.920,
  sd 4.5%.
- Graded plane (h = 6 | 12): 1574 points, fine/coarse ratio 3.63 (ideal 4).
- A three-line sphere constraint written in the test: 605 points against a hex estimate of 645.
- `stippleAdaptive` on a flat tone at `hMin = 4` over 120×90: 770 dots at brightness 1, 191 at
  0.25 (ratio 0.248).
- Torus (h = 0.06) to a rounded SolidSL cube with `initialCount` and `adaptEvery = 0`: 2996 → 2996,
  so no projection dropped a point; `matchPointsExact` mean squared move 0.149.

## Meshes and drawn shapes (2026-12-22, SurfacePointsTest and PointRelaxationTest)

| case | points | hex estimate | nearest/h mean | sd |
| --- | --- | --- | --- | --- |
| icosphere mesh | 1427 | 1449 | 0.922 | 3.2% |
| torus mesh | 1790 | 1819 | 0.918 | 3.2% |
| cube mesh | 1317 | 1357 | 0.885 | 7.9% |
| open tube mesh | 499 | 507 | 0.909 | 4.5% |
| ring (even-odd, one hole) | 867 | 881 | 0.905 | 4.5% |
| the same two circles, non-zero | 1045 | 1065 | 0.913 | 3.9% |
| five-pointed star | 416 | 424 | 0.871 | 16.6% |

A sharp edge costs regularity (cube, star) but not count. The four tests that existed before print
the same numbers as before.

## Traps

- Insert/fuse changes at most 5% of the points per pass, for at most `maxAdaptPasses` (30)
  passes. A start more than about 4× off never reaches the hex count: 200 → 835 against 1385. This
  limit applies to `SurfacePoints` too (torus from 300 stops at 1187 of 1266).
- `matchPointsExact` still needs equal counts. On a surface, `adaptEvery = 0` holds the count
  only if no projection fails. Take `min` of the two sizes to be safe.
- In a star's tips there is no room for a point half a spacing from both walls, so a few points
  (8 of 416) end up on the outline itself. None is beyond it.
- On a mesh wall thinner than about a quarter of the spacing, a point can project to the other side.
