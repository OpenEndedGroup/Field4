# Remeshing: which method, and what it measured

`TriMesh.remesh` (`src/jvmMain/kotlin/afield/geometry/mesh/mesh_remesh.kt`), over the surface queries
in `mesh_surface.kt`. User docs: `public/docs/mesh_examples.md#even-triangles-with-remesh`. Tests:
`MeshRemeshTest`.

## Two routes, one kept

**A. Relax points on the mesh, then connect them.** `SurfacePoints` already gives an even cloud. Each
point's neighbours were projected to its tangent plane and Delaunay triangulated there, and a
triangle was kept when the stars of all three corners agreed on it. That is not a closed surface:
the stars disagree wherever four points are nearly on a circle or the surface turns within a
spacing. Open edges left behind, on closed inputs:

| mesh | open edges |
| --- | --- |
| uv sphere | 4 |
| marched blob | 31 |
| marched torus | 32 |
| decimated sphere | 14 |
| cube | 151 |
| marched drilled box | 278 |
| Manifold Boolean | 539 (Euler characteristic -87, was 0) |

There were non-manifold vertices too. Filling the gaps would need a repair step with topology
decisions of its own, so this route was dropped. The code is not in the repository.

**B. Edit the mesh.** Split, collapse, flip, slide and project (Botsch and Kobbelt 2004). Every edit
is local and checked (link condition), so topology holds by construction. This is what shipped.

## Numbers

From `MeshRemeshTest`; "moved" is `maxDeviation`, in spacings.

| mesh | triangles | smallest angle | moved |
| --- | --- | --- | --- |
| marched blob | 8980 → 3782 | 0.21° → 41.1° | 0.10 |
| marched torus | 10160 → 3580 | 0.08° → 39.8° | 0.07 |
| capped cylinder | 192 → 1790 | 3.74° → 32.7° | 0.01 |
| uv sphere | 3968 → 2786 | 5.57° → 40.1° | 0.04 |
| graded torus, `curvatureSpacing` | 4602 | 38.6° | |

Vertex count is within 6% of `area / 0.866h²`. On random marched CSG shapes, topology held on every
one, with 147 of 17,908 triangles under 15°. A run takes 8 to 350 ms on these sizes.

## What it changes for a solver (2026-12-23)

Each measured in a box on the mesh of the page named, before and after.

| page, mesh | quantity | before | after |
| --- | --- | --- | --- |
| mesh_examples, folded sheet (unrolls, so exact) | geodesic error, rms | 0.0604, 5551 vertices | 0.0097, 4497 |
| mesh_examples, marched unit sphere at 30 | mean curvature error, rms | 0.534, 3110 | 0.153, 1894 (0.29 at the same edge length) |
| tetgen, bracket at 5 mm, `curvatureSpacing(1.5, 5.0)` | tetrahedra | 36,475 | 17,815, volume +0.054% |
| tetgen, bracket at 3 mm, `preserveSurface` | below radius ratio 0.05 | 285 of 509 | 4 of 39,614 |
| spectral_geometry, bunny decimated to 2400 | first 95 eigenvalues against the full scan's, rms | 4.91%, 1270 | 2.55%, 1254 |
| same, lowest 35 | rms | 1.43% | 1.78% |

No gain worth a sentence: the L-shaped floor (0.00943 to 0.00927), the carved relief (0.00677 to
0.00655), a `torusMesh` (0.0255 to 0.0223), umbrella Taubin smoothing (the same), the Teichmüller page's
`planeMesh` (identical), the five-lobed drum (worst eigenvalue 0.43% to 0.27%), and the kirigami plate, on
which nothing is solved. The bunny's reference eigenvalues are SciPy's `eigsh` on the 34,834-vertex
scan with the same cotangent matrix and lumped mass; Field's solver agrees with it on the
decimated mesh.

`GrowingShell.remesh` stays separate. Its edges carry rest lengths and its vertices growth weights and
core radii, which a split or a flip has to share out. It has no input surface to project to, and it
may not slide or collapse a vertex, because the clearance check has only proved the current surface free of
contact.

## What differs from the paper

- The split and collapse limits are 4/3 and 4/5 times 0.95. With the paper's, the mean edge came out
  5% long.
- Edges under a twentieth of the spacing are collapsed before anything else. Marched and Boolean
  meshes carry strips of needles 1e-4 wide whose own normals are noise; their sides were otherwise
  taken for a pair of creases and kept.
- A sliver borrows its neighbour's normal (`MeshSurface.absorbSlivers`) for the same reason.
- The last four rounds flip for Delaunay instead of for valence, which raises the minimum angle.
- Crease corners are found from the turn over half a spacing each way, so stairs on a marched crease
  are not corners.

## Traps

- `maxDeviation` cannot see a rim cut into chords when the hole is drilled through a flat face: the
  old rim vertices lie on the new face. `remesh(5.0)` turned bores of radius 5 into hexagons at a
  deviation of 2e-6. Compare volumes (+0.62% there).
- `curvatureSpacing` averages the bend on each side of a crease separately and takes the tighter. Averaged
  together, a rim's spacing came out 4.0 where its radius asked for 2.5.
- A grid of right triangles is already a fixed point: every vertex has six triangles and no edge is
  long or short, so `planeMesh` at its own edge length comes back unchanged, at 45°.
- Uvs with a seam are dropped. Keeping them would need the seam held as a curve, as creases are.
- Projection to the nearest point must be limited in distance, and must refuse a face turned the
  other way. Without the side test the two skins of a thin shell swap. Without the distance limit,
  one vertex jumped across the mesh and the edge splitting ran away from there.
- A marched sharp shape has a ragged crease. At `creaseAngleDegrees = 35` a marched drilled box ends
  with a 23.2° minimum and 43 triangles under 30°; at 60 the minimum is 31.0°.
- Creases nearer than the spacing leave thin triangles: a plate 0.02 thick remeshed at 0.1 has a
  4.6° minimum. Pinned corners cannot move, so only a smaller spacing helps.
- `withVertexNormals()` runs at the end, so a shaded sharp edge is smeared. Draw with `flatShading`
  or `shadedNormals()`.
