# Meshes and 3D geometry

<!-- capture-sources: src/jvmMain/kotlin/afield/geometry/mesh/ src/jvmMain/kotlin/afield/graphics/three/Three.kt -->

A mesh gives you a surface to work with as well as a shape to draw. Ask whether it is closed,
subdivide it, smooth it without deflating it, reduce its triangle count, measure its volume, or
shoot a ray at it. You can also write it out for another program to read.

Field's CPU mesh tools are built around `TriMesh`. They make primitives and surfaces from signed
distance fields, then let you inspect, reshape, simplify and export them. The operations run in a
box without a GPU; the [graphics reference](reference/graphics.md#mesh-kt) lists the API.

End a box on a `TriMesh` and Field draws it, with measurements beside the picture:

![The inline TriMesh card: a shaded render beside counts, watertightness, Euler characteristic, genus, area, signed volume and bounds](assets/mesh_gallery/11-inline-visualizer.png)

Use `toFLines(...)` to turn a mesh into a wireframe, crease set or normal field. You can then draw,
animate and export those lines alongside the rest of your work.

## The value type

```diffstatic {data-lang=kotlin}
TriMesh(positions, indices, normals = null, uvs = null, colors = null)
```

Flat `FloatArray`s (`positions` is `3 * vertexCount` floats, `indices` is `3 * triangleCount` ints),
with optional per-vertex `normals`, `uvs` and `colors`. Three choices in that shape change how the
type behaves:

- **Flat arrays, not a list of vertex objects.** `Vec3` in `afield.math.linalg` is *mutable*, and a
  mesh built out of mutable vectors is an aliasing bug waiting to happen: transform one vertex twice
  because two triangles share it and the surface tears. So `TriMesh` stores floats and every accessor
  (`position(i)`, `faceNormal(t)`, `triangle(t)`) hands back a **fresh** `Vec3` that cannot write
  back into the mesh. `positionInto(i, dest)` is there for the inner loop that cares.
- **Immutable in practice.** Everything returns a new mesh: `translated`, `scaled`, `rotated`,
  `transformed { }`, `flipped`, `weld`, `loopSubdivide`, `decimate`. So a pipeline stays readable as
  one expression, and re-running a box gives you the same answer every time.
- **Topology is computed, not stored.** `topology()` builds the edge map, the vertex stars and the
  boundary loops on demand and caches the expensive parts lazily. The mesh itself stays a plain
  buffer that a GPU upload or a file writer can take verbatim.

The generators return the **minimal** closed mesh for their shape, which is a much stronger guarantee
than "it renders": a cube is 8 vertices and 12 triangles, not 24 and 12.

![Generator panel: box, UV sphere, icosphere, torus, cylinder, cone, capsule and all five platonic solids](assets/mesh_gallery/01-primitives.png)

Four more generators build a mesh out of something you already have rather than out of parameters:
`extrudeMesh` (real ear clipping, so a *concave* polygon works and does not fan), `revolveMesh` (a
lathe), `tubeMesh` (a rotation-minimising sweep along a 3D path) and `heightfieldMesh`, which has a
lambda form and an `Img.toHeightfieldMesh()` form, and that second one is the bridge from the
[imaging family](imaging_examples.md) into this one. The two heightfields are the only panels here
that are open surfaces rather than closed solids, so they report χ=1 instead of 2. A heightfield has
a rim. [A photograph, closed and mounted](chain_photo_to_solid.md) drops that rim to a flat base
with `Img.toReliefMesh`, which turns a depth map into a solid you can print.

![Five derived generators: an extruded concave L, a lathed goblet, a helical tube, a heightfield from a lambda, and a heightfield read out of an image — each headed with its call, triangle count, Euler characteristic and genus](assets/mesh_gallery/07-derived-generators.png)

## Modelling with a field

With a signed distance field (SDF) a shape is an expression you edit rather than a thing you
assemble. A `ScalarField3D` is a type alias for
`(Vec3) -> Float` (negative inside, positive outside), and every combinator is one line.

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/modelling.png" wait="2.5" capture="box" open-outputs="true" padding="20"}
:::static
// A shape as an expression. Every one of these is a (Vec3) -> Float; nothing is a mesh yet.
val ball = sdfSphere(0.8)
val bar = sdfBox(vec(2.2, 0.34, 0.34))
val sharp = sdfUnion(ball, bar)
val soft = sdfSmoothUnion(ball, bar, k = 0.3) // the k is the fillet radius
val drilled = sdfSmoothSubtract(soft, sdfCylinder(0.28, 4.0), k = 0.1)
val twisted = sdfBox(vec(1.2, 1.8, 0.4)).twisted(0.35)

// marchingCubes samples each grid corner and shares one vertex per crossed grid edge.
// The result is indexed; closure also requires the surface to stay inside the sampling bounds.
val window = boundsAround(radius = 1.35)
val sharpMesh = marchingCubes(sharp, window, 72)
val softMesh = marchingCubes(soft, window, 72)
val drilledMesh = marchingCubes(drilled, window, 72)
val twistedMesh = marchingCubes(twisted, boundsAround(radius = 1.2), 72)

// A shell looked at from outside is indistinguishable from the solid, so cut it open with a
// half-space: intersecting with sdfPlane keeps only the half you want and the wall becomes visible.
val shell = soft.shell(0.07)
val closedShell = marchingCubes(shell, window, 88)
val cutaway = marchingCubes(sdfIntersect(shell, sdfPlane(vec(0, 0, -1), 0.0)), window, 88)
:::fold print what each one came out as, then draw the six
// A fillet only ever ADDS material, so the smooth union must enclose more than the sharp one.
// That is a property you can assert rather than eyeball.
println("sharp union  volume %.5f".format(sharpMesh.signedVolume()))
println(
    "smooth union volume %.5f  (the fillet adds %.5f)"
        .format(
            softMesh.signedVolume(),
            softMesh.signedVolume() - sharpMesh.signedVolume(),
        ),
)
println("drilled      ${drilledMesh.summary()}")
println("twisted      ${twistedMesh.summary()}")
println("closed shell ${closedShell.summary()}")
println("cut open     ${cutaway.summary()}")

showMeshGrid(
    "sdfUnion(sphere, box)" to sharpMesh,
    "sdfSmoothUnion(…, k = 0.3)" to softMesh,
    "…then sdfSmoothSubtract(cylinder)" to drilledMesh,
    "sdfBox(…).twisted(0.35)" to twistedMesh,
    "shell(0.07) — closed, chi = 4" to closedShell,
    "…cut open by sdfPlane" to cutaway,
    columns = 2,
    cellWidth = 320,
)
:::endfold
```

![Six marched solids in a 2x3 grid — a sharp union, the same union filleted, that solid drilled, a twisted box, a closed shell and the shell cut open — each panel headed with the expression that made it, and each drawn as a shaded surface with a depth-tested wireframe over it](assets/mesh_examples/modelling.png)

The box also prints each solid's volume and topology, and those numbers say more than the
pictures. The sharp union encloses **2.2135** and the filleted one **2.2690**, because a fillet only
ever *adds* material. A test can assert that ordering; your eye cannot. Drilling through drops it to
**1.8805** and takes χ from 2 to **0**, genus 0 to **1**: the drill added a handle. The closed shell
reports **χ = 4**, which is exactly right, if odd at first: a shell is *two* nested closed surfaces,
an outer and an inner, and 2 + 2 = 4. Cutting it with a half-space glues them into one surface again
(χ = 2) and halves the *z* extent, from 1.739 to 0.870, which is how you know the cut actually
happened.

`showMeshGrid(...)` is the fastest way to see a whole pipeline: labelled panels side by side, in the
Three.js viewer, so in a live box you can orbit the whole sheet at once. It is one WebGL context
tiled into viewports rather than one iframe per panel. See [Field's 3D
output](three_output.md#one-webgl-context-several-panels). Pass `renderer = MeshRenderer.CPU` for a
static rasterized sheet instead.

Each panel carries its label and the same fact line `showMesh` prints: counts, extent, χ, genus and
volume (`facts = false` leaves it off). For a sentence of your own under each cell, hand `threeGrid`
`ThreeMeshPanel(label, mesh, facts = "…")` cells; [polytope_examples.md](polytope_examples.md) does
that throughout.

The primitives are `sdfSphere`, `sdfBox`, `sdfRoundBox`, `sdfTorus`, `sdfPlane`, `sdfCylinder`,
`sdfCapsule`, `sdfGyroid` and `sdfMetaballs`. The combinators are `sdfUnion`, `sdfIntersect`,
`sdfSubtract`, `sdfInvert`, their three `sdfSmooth…` variants, `sdfExpUnion`, and the modifiers
`shell`, `rounded`, `translated`, `scaled`, `rotated`, `repeated`, `twisted` and `displaced`.
`gradient(p)` and `normalAt(p)` finite-difference the field where you need a direction.

## Repairing a field that is only a bound

The `sdfUnion` and `sdfSmoothUnion` of two exact fields is not itself a distance field. Inside a
`min` union, each point only knows the distance to the nearer disc's own edge. A `max` cut
underestimates outside. A smooth `min` gets the fillet's surface right and the values near it wrong.
The zero set is still where you want it; the numbers either side of it are bounds. Offsetting,
`shell`, sphere tracing and anything else that reads a value as a distance inherits that error.

An exact sample is a circle, centred on the sample with radius `|d|`, and two things must hold: the
circle **touches** the surface, and it **contains none of it**. `SdfGrid2D` turns those into checks
against the surface the samples themselves imply, their zero crossings along the grid edges
(after [Refining and Repairing Signed Distance Data With Global
Consistency](https://arxiv.org/abs/2605.01919)). `consistency()` reports how far each circle overshoots or
falls short. `repaired()` keeps every sign and makes every circle the largest one that holds no
surface point. Below, the pseudo-SDF of a two-disc union is on the left: the circles inside, reddened by how far they miss,
fall short of the outline, and `consistency()` measures by how much. The repaired grid is on the
right.

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/sdf_repair.png" wait="2.0" capture="box" open-outputs="true" padding="20"}
:::static
// Two discs joined with min: exact outside, only a bound inside.
fun disc(cx: Double, cy: Double, r: Double) = { x: Double, y: Double -> hypot(x - cx, y - cy) - r }
val left = disc(-0.4, 0.0, 0.6)
val right = disc(0.4, 0.0, 0.6)
val union = { x: Double, y: Double -> min(left(x, y), right(x, y)) }

val pseudo = sdfGrid2D(xMin = -1.2, yMin = -1.0, xMax = 1.2, yMax = 1.0, n = 13, field = union)
val fixed = pseudo.repaired()
println("pseudo   ${pseudo.consistency()}")
println("repaired ${fixed.consistency()}")
:::fold draw every sample's circle, before and after
val scale = 120.0
fun circles(grid: SdfGrid2D, dx: Double) = buildList {
    val nearest = grid.nearestSurfaceDistances()
    for (j in 0 until grid.ny) for (i in 0 until grid.nx) {
        val d = grid[i, j]
        val miss = nearest[j * grid.nx + i] - abs(d) // > 0 falls short, < 0 swallows surface
        val c = (abs(miss) / grid.h).coerceIn(0.0, 1.0)
        add(
            fline { circle((grid.x(i) + dx) * scale, grid.y(j) * scale, abs(d) * scale) }
                .apply {
                    color = if (d < 0) vec(0.15 + 0.85 * c, 0.3, 0.7 - 0.5 * c, 0.8) else vec(0.6, 0.6, 0.6, 0.15)
                },
        )
    }
    val s = grid.surfacePoints()
    for (k in 0 until s.size / 2) {
        add(
            fline { circle((s[2 * k] + dx) * scale, s[2 * k + 1] * scale, 2.0) }
                .apply {
                    filled = true
                    color = vec(1.0, 0.67, 0.0, 1.0)
                },
        )
    }
}
lines(
    circles(pseudo, 0.0) + circles(fixed, 2.6),
    channel = "circles",
    w = 640.0,
    h = 260.0,
    fitToSize = true,
)
:::endfold
```

![Two copies of a two-disc union drawn as one circle per grid sample with orange dots on the outline: on the left the circles inside are reddened and stop short of the outline, on the right every circle reaches it](assets/mesh_examples/sdf_repair.png)

Measured against the brute-force distance to the true outline on a 97 × 97 grid (the numbers come
from `SdfRepairTest`), the repair takes the union's error from a maximum of **0.247** (mean 0.0019) to **0.0081** (mean 0.00027).
A box with a disc cut from its corner by `max` goes from a maximum error of **0.44** to **0.010**, and a smooth-min union, judged
against the distance to its own zero set, from **0.168** to **0.0094**. An exact field passes through
almost unchanged. What is left over is the crossings' own error: they are linear interpolations
along grid edges, so near a sharp corner the repaired value is right for the sampled outline, which
sits within about half a cell of the true one.
[A drawn outline, repaired and offset](chain_squircle_offsets.md) shows what the repair changes
downstream, in the offset contours and pocketing toolpath of a smooth-min union.

`upsampled(factor)` uses the same circles to refine a coarse exact grid without the function behind
it. A fine point inside a coarse circle is at least `|d_j| − |p − x_j|` from the surface. The coarse
crossings, and the points where near-surface circles touch it, bound the distance from above. On a
17 × 17 sampling of the same union refined four times, that gives a mean error of **0.0016** (max 0.036), against bilinear
interpolation's **0.0038** (max 0.039). Repair a pseudo-SDF before upsampling it, since its circles are not
trustworthy lower bounds.

`sphereTrace(ox, oy, dx, dy)` marches the grid the way a ray-marching renderer would. On the box with
the disc cut from it, 720 rays aimed at the centre take **4.30** steps on average through the
pseudo-SDF and **4.05** through the repaired one, and every ray hits in both. The saving is small
because the cut only underestimates near its notch. The repaired hits land within **0.009** of the
true outline, against **0.006** for the pseudo-SDF, which is the sampled-outline error again.

## Points on a surface

Give `SurfacePoints` a `ScalarField3D` and a spacing function `h(x)` to draw a cloud of dots on
the surface where the field is zero. The points gradually settle until each is about `h` from its
nearest neighbour. Each step, points push their neighbours apart within the surface's tangent plane, and then Newton steps along the gradient
put them back on the surface. That is the Witkin–Heckbert approach, as in [Globally Adaptive and
Locally Regular Point Discretization of Implicit Surface Geometries](https://arxiv.org/abs/2605.03803).
Every few steps, each point counts its neighbours (weighted by distance) and compares that with a
hexagonal packing at its own `h`. Where there are too many, a point is removed; where there are too
few, one is added beside it. So the count settles on its own. Call `step()` in a loop to draw the
points as they move, or use `relax` for several steps at once. With `curvatureSpacing(field, hMin, hMax)`, the points
gather where the surface bends most. Compare the two choices of spacing on the same torus.

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/surface_points_torus.png" wait="4.0" capture="box" open-outputs="true" padding="20"}
:::static
// The same torus twice: one spacing everywhere, and a spacing that shrinks where it bends.
val left = sdfTorus(0.65, 0.35, center = vec(-1.1, 0.0, 0.0))
val right = sdfTorus(0.65, 0.35, center = vec(1.1, 0.0, 0.0))
val leftWindow = boundsAround(vec(-1.1, 0.0, 0.0), radius = 1.05)
val rightWindow = boundsAround(vec(1.1, 0.0, 0.0), radius = 1.05)
val uniform = SurfacePoints(left, leftWindow, spacing = { 0.055 })
val bendy = curvatureSpacing(right, hMin = 0.03, hMax = 0.09, sharpness = 4.5)
val adaptive = SurfacePoints(right, rightWindow, spacing = bendy)

// Each step pushes neighbours apart along the surface and projects them back onto it.
for (frame in 0 until 30) {
    uniform.relax(5)
    adaptive.relax(5)
    three(name = "torus_points", height = 400) {
        lines(uniform.dots(size = 0.9))
        lines(adaptive.dots(size = 0.9))
        camera(yaw = 0.0, pitch = 50.0, distance = 3.3)
        background("#06080a")
        helpers(false)
    }
}
println("uniform  " + uniform.summary())
println("adaptive " + adaptive.summary())
```

![Two tori drawn as dots on black: the left one evenly dotted, the right one with dots packed tighter around its inner rim, where it bends most](assets/mesh_examples/surface_points_torus.png)

The dots are coloured by each point's nearest-neighbour distance compared with the median: white is
typical, blue is closer than typical and orange is farther. With a constant `h` on a sphere,
`SurfacePointsTest` finishes with 640 points against a hexagonal estimate of 644. The
nearest-neighbour distance has a spread of **3.3%** and every point is within 2·10⁻⁵ of the surface.
Start the torus with only 300 points and the count grows to 1187 and stays there. The area estimate is 1266,
so it ends **6%** short. Halving `h` on one side of a torus puts **3.4×** as many points there, short of
the 4× that `1/h²` predicts. The mean nearest-neighbour distance comes out at about **0.92 h**, not
1: a relaxed packing keeps some defects, and a point next to a defect has a closer neighbour.

You can do the same with a SolidSL model. Convert the drilled, blended part to a scalar field and
use `gradedSpacing` to concentrate the points around the fillets and the lip of the hole:

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/surface_points_part.png" wait="6.0" capture="box" open-outputs="true" padding="20"}
:::static
import afield.lang.solidsl.*

// A shape with no parametrisation: a SolidSL program, blended and drilled.
val body = smoothUnion(cuboid(1.4, 0.7, 0.7), sphere(0.62).at(0.55, 0.0, 0.25), 0.18)
val part = smoothDifference(body, cylinder(2.0, 0.22, 0.22).turned(90.0, 0.0, 0.0).at(-0.3, 0.0, 0.0), 0.06)
val field = part.toScalarField()
val window = boundsAround(radius = 1.25)

// Finer where it bends: the fillets, the edges and the drill's lip get the most points.
// gradedSpacing spreads the small spacing at a sharp edge into a band, so the points there can settle.
val bendy = curvatureSpacing(field, hMin = 0.025, hMax = 0.07, sharpness = 3.0)
val points = SurfacePoints(field, window, spacing = gradedSpacing(bendy, window, slope = 0.3))
val start = points.spacingRatios().toList()
points.relax(150, tolerance = 0.02)
println(points.summary())
println("largest move over the last 20 steps: %.3f h".format(points.moveHistory.takeLast(20).max()))

three(name = "part_points", height = 420) {
    lines(points.dots(size = 0.9))
    camera(yaw = 32.0, pitch = 28.0, distance = 3.0)
    background("#06080a")
    helpers(false)
}
:::fold how regular, and how the count got there
showChart(
    Chart(title = "nearest neighbour / h", xLabel = "ratio", yLabel = "points")
        .histogram("seeded", start, bins = 40)
        .histogram("relaxed", points.spacingRatios().toList(), bins = 40),
    channel = "spacing",
)
showChart(
    Chart(title = "point count and largest move per step", xLabel = "step")
        .line("count / ${points.count}", points.countHistory.map { it.toDouble() / points.count })
        .line("largest move / h", points.moveHistory),
    channel = "history",
)
:::endfold
```

![A drilled, filleted SolidSL part drawn as dots, with a histogram of nearest-neighbour distance over h before and after relaxing, and the point count and largest move against step](assets/mesh_examples/surface_points_part.png)

Relaxing narrows the spread of nearest-neighbour distances from 0–1.6 h after seeding to a peak just
under 1, with a spread of about **12%**. The small peak at about 0.6 comes from points along the box’s sharp edges.
The count settles within 4% of its estimate (2996 against 2882).

On a part like this, use `gradedSpacing` to help the points come to rest. Across a sharp edge,
the raw curvature spacing drops from `hMax` to `hMin` within a single spacing. `gradedSpacing` samples it once on a grid and limits how fast it can change (here
0.3 per unit of distance), so the small spacing spreads into a band around the edge. The solver
also needs to stop changing the count. Some points sit right at the threshold for adding or
removing a point, so each pass swaps a few of them and each new point has a long way to move
before settling. That is the sawtooth, period 4, in the history plot. Adaptation stops after three quiet passes, or after
`maxAdaptPasses` (30, here step 120). On this part only the limit stops it: every pass still changes
more than 1% of the points. After that the largest move falls from 0.25 h to **0.03 h**. With a
constant `h`, the passes go quiet by themselves and the largest move over the last 20 steps is
**0.057 h**.

## Looking at what you got

A broken mesh can still look fine. A missing cap, unwelded vertices or a tear in a marched surface
may be hard to see in a render. Start by measuring the mesh: the **Euler characteristic**
`V - E + F` is 2 for a closed genus-0 surface and `2 - 2g` for genus *g*. Check watertightness and
manifoldness as well; the Euler characteristic alone cannot establish that a mesh is sound.

`summary()` prints the whole verdict in one line. The rest of the pieces are separately available:
`isWatertight()`, `isManifold()`, `eulerCharacteristic()`, `genus()`, `boundaryLoops()`,
`surfaceArea()`, `signedVolume()`, and `topology()` gives you the object they all delegate to.

Those read the mesh's vertex numbering. To ask about the surface instead, use `openEdges()` and
`isClosed()`: they first treat vertices closer than `defaultWeldTolerance()` (a millionth of the
bounding-box diagonal) as one vertex. With that, a mesh exported face by face from a CAD package
reports only its real holes, not every seam between faces. `planarFaces(angleDegrees)` groups
connected triangles that face the same way into faces. For each face it reports `outOfPlane`: how
far its vertices lie from one plane, in the mesh's own units. A wall panel that should be flat and
reports 2 is 2 units out of true.

The other half of "looking at what you got" is checking the geometry against an answer you already
know. This box marches a sphere, whose volume should converge to 4/3 π, at two resolutions, beside
a drilled solid and a gyroid:

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/convergence.png" wait="2.5" capture="box" open-outputs="true" padding="20"}
:::static
// Marching cubes is O(h^2) accurate, so the error should fall by ~4x each time the resolution
// doubles. Watch it: this is the check that tells you the marcher is right, not just plausible.
val exact = 4.0 / 3.0 * PI
println("resolution   tris    volume     relative error")
for (resolution in [12, 24, 48, 64]) {
    val m = marchingCubes(sdfSphere(1.0), boundsAround(radius = 1.4), resolution)
    val error = abs(m.signedVolume() - exact) / exact
    println(
        "%10d %7d %10.6f %14.5f   watertight=%s chi=%d"
            .format(
                resolution,
                m.triangleCount,
                m.signedVolume(),
                error,
                m.isWatertight(),
                m.eulerCharacteristic(),
            ),
    )
}
println("the analytic answer is 4/3 pi = $exact")

// Drilling straight through a solid adds a handle, so the genus goes from 0 to 1. That is the
// topology layer telling you something a picture cannot: the two look identical from outside.
val drilled = marchingCubes(
    sdfSubtract(sdfSphere(1.0), sdfCylinder(0.3, 4.0)),
    boundsAround(radius = 1.3),
    64,
)
println()
println("drilled sphere: ${drilled.summary()}")

/*
A gyroid is a triply-periodic minimal surface: one sheet with many handles, so chi goes strongly
negative. A scalar field need not be a distance function: signs classify corners,
while the sampled values locate interpolated edge crossings.
*/
val gyroid = marchingCubes(sdfGyroid(4.0, 0.3), boundsAround(radius = 1.0), 56)
println("gyroid: ${gyroid.summary()}")
:::fold draw the coarse and fine spheres beside the two harder shapes
val coarse = marchingCubes(sdfSphere(1.0), boundsAround(radius = 1.4), 16)
val fine = marchingCubes(sdfSphere(1.0), boundsAround(radius = 1.4), 64)
fun err(m: TriMesh) = "%.2f%%".format(100.0 * abs(m.signedVolume() - exact) / exact)
showMeshGrid(
    "marched at 16 — volume off by ${err(coarse)}" to coarse,
    "…at 64 — off by ${err(fine)}" to fine,
    "sdfSubtract(sphere, cylinder) — genus 1" to drilled,
    "sdfGyroid(4.0, 0.3) — one sheet, many handles" to gyroid,
    columns = 2,
    cellWidth = 340,
)
:::endfold
```

![A marched sphere at resolution 16 and at 64 beside a drilled solid and a gyroid; the two sphere panels are headed with their volume error against 4/3 pi, 1.82% and 0.11%, and the gyroid panel is the only one whose shape is visibly open](assets/mesh_examples/convergence.png)

The two spheres are the same field at two grid resolutions: **1544 triangles and a volume of
4.1124** at 16, **24920 and 4.1840** at 64, against an analytic 4/3 π = 4.18879. Both are watertight
with χ = 2, and the error falls from **1.82% to 0.11%**, roughly the O(*h*²) you should demand of a
marcher, and the printed table in the box carries all four resolutions. The drilled solid carries the
topology: it looks like a sphere from most angles and reports **χ = 0, genus 1**. The gyroid is the
awkward edge case (**χ = −20, genus 4, and *open*, with 20 boundary loops**) because the surface
runs out of the sampling box rather than closing inside it. `summary()` reports it as open, and
[Field's 3D output](three_output.md#one-scene-two-kinds-of-thing) draws those twenty loops over the
surface so you can see where they are.

??? aside "Why the marched surface is closed"
    Plain marching cubes can leave holes. Two cubes sharing a face can each pick a different
    triangulation for the four crossings on that face; the two disagree and the surface tears there.
    `marchingCubes` resolves that face with the **asymptotic decider**, which is a pure function of the
    face's own four corner values, so the two cubes always agree. It also nudges a crossing off a grid
    corner whose sample sits *exactly* on the iso level, a case that is common (a unit sphere
    on a 0.2 grid has corners at `(1,0,0)` and `(0.6,0.8,0)` precisely on it) and that otherwise
    collapses every crossing out of that corner onto the corner itself.

## Subdivide, and smooth without shrinking

`loopSubdivide(times)` quadruples the triangles and preserves χ exactly, so a watertight input stays
watertight at the same genus. Smoothing needs more care: the naive answer is
subtly wrong and the mesh will not tell you unless you measure it.

A Laplacian pass moves every vertex toward the average of its neighbours. That is **diffusion**, and
diffusion of a closed surface deflates it: run it long enough and the shape collapses to a point.
Taubin's fix is to alternate a positive shrinking step `lambda` with a slightly larger negative
inflating step `mu`, chosen so the pair is a low-pass filter with unity gain in the passband. The
noise still goes; the volume stays.

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/process.png" wait="3.0" capture="box" open-outputs="true" padding="20"}
:::static
// Loop subdivision converges on the Loop LIMIT surface, not on the sphere its control vertices sit
// on, so the volume falls monotonically in geometrically shrinking steps. chi never moves.
var control = icosahedronMesh(0.8)
val rounds = ArrayList<TriMesh>()
:::fold subdivide three times, printing the volume step each round
println("round  tris    volume     step")
var previous = control.signedVolume()
println("%5d %6d %10.5f".format(0, control.triangleCount, previous))
for (round in 1..3) {
    control = control.loopSubdivide(1)
    rounds.add(control)
    val v = control.signedVolume()
    println(
        "%5d %6d %10.5f %9.5f   chi=%d"
            .format(
                round,
                control.triangleCount,
                v,
                v - previous,
                control.eulerCharacteristic(),
            ),
    )
    previous = v
}

:::endfold

// Now the smoothing comparison. Same input, same iteration count, same lambda — the only
// difference is Taubin's second, inflating pass.
val rng = java.util.Random(7)
val clean = icosphereMesh(3, 0.8)
val noisy =
    clean
        .transformed { p ->
            val s = 1f + (rng.nextFloat() - 0.5f) * 0.18f // 18% radial noise
            vec(p.x * s, p.y * s, p.z * s)
        }
        .withVertexNormals()
val laplacian = noisy.laplacianSmooth(iterations = 30, lambda = 0.6)
val taubin = noisy.taubinSmooth(iterations = 30, lambda = 0.6, mu = -0.63)
:::fold print the four volumes — this is the whole point — and draw the six meshes
println()
println("clean     volume %.5f".format(clean.signedVolume()))
println("noisy     volume %.5f".format(noisy.signedVolume()))
println("laplacian volume %.5f  <- a diffusion deflates the ball".format(laplacian.signedVolume()))
println("taubin    volume %.5f  <- the lambda/mu pair holds it".format(taubin.signedVolume()))

showMeshGrid(
    "icosahedronMesh() control" to icosahedronMesh(0.8),
    "loopSubdivide(1)" to rounds[0],
    "loopSubdivide(3)" to rounds[2],
    "+18% radial noise" to noisy,
    "laplacianSmooth(30) — deflated" to laplacian,
    "taubinSmooth(30) — volume held" to taubin,
    columns = 3,
    cellWidth = 290,
    // One scale for every panel, so the deflated ball looks deflated.
    sharedScale = true,
)
:::endfold
```

![An icosahedron and its first and third Loop subdivisions, then a lumpy noisy ball and the same ball smoothed by 30 Laplacian and 30 Taubin iterations; the last two panels are both smooth round balls, the Laplacian one visibly smaller, headed "laplacianSmooth(30) — deflated" and "taubinSmooth(30) — volume held"](assets/mesh_examples/process.png)

The noisy input encloses **2.1293** across an extent of 1.701. Thirty Laplacian iterations at λ = 0.6
leave **1.1509** across 1.301: it has thrown away **46% of the volume**. Thirty Taubin iterations of
the same λ, with μ = −0.63, leave **2.1840** across 1.631, within about 3% of the clean ball this
noise was added to, and, at 1280 triangles and χ = 2 throughout, just as smooth. Reach for Taubin
whenever the volume has to survive the smoothing.

In the top row, the volume falls 1.2985 → 0.8518 → … → 0.7490
and does *not* stop at the sphere the icosahedron's vertices sit on, because Loop subdivision
converges on the **Loop limit surface**, not on whatever you imagined the control mesh approximated.
The steps shrink geometrically and χ never moves off 2.

Both smoothers take `cotangent = true` for the cotangent-weighted Laplacian, which is the right
choice on an irregular triangulation because it weights by the geometry rather than by valence, and
`withVertexNormals()` recomputes the shading normals afterwards.

### One cotangent Laplacian

Smoothing, heat-method geodesics, mean curvature and the spectral basis share a cotangent
Laplacian. You can use its weights, vertex areas and matrix in your own calculations.
[`cotangentWeights()`](reference/graphics.md#mesh-laplacian-kt--cotangentweights) on a mesh's
[`MeshTopology`](reference/graphics.md#mesh-topology-kt-meshtopology) gives one weight per edge, `(cot α + cot β)/2`,
where a boundary edge keeps its single `cot α / 2`.
[`barycentricVertexAreas()`](reference/graphics.md#mesh-laplacian-kt--barycentricvertexareas) gives each vertex a
third of the area of its triangles, and
[`cotangentLaplacianMatrix(weights, mass, massScale, lScale)`](reference/graphics.md#mesh-laplacian-kt--cotangentlaplacianmatrix)
assembles `massScale·M + lScale·L` as a sparse matrix for your own solves. The whole file is
[`mesh_laplacian.kt`](reference/graphics.md#mesh-laplacian-kt) in the reference. This box builds
all three on a lumpy sphere, checks two identities, and smooths a noisier copy. Try changing
`noiseAmplitude` or `smoothingPasses` to see when smoothing starts to flatten the broad bumps:

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/cotangent_laplacian.png" wait="3.0" capture="box" open-outputs="true" padding="20" name="mesh-cotangent-laplacian" alt="Two shaded spheres side by side: a lumpy sphere roughened by fine noise, and the same sphere after twenty cotangent Taubin passes, the fine noise gone and the broad lumps kept; with a readout of the edge weights, the summed mass against the surface area, and the largest row sum of L"}
val lumpAmplitude = 0.08f
val noiseAmplitude = 0.025f
val smoothingPasses = 20

val sphere = icosphereMesh(4, 1.0)
val lumpy = sphere.positions.copyOf()
for (v in 0 until sphere.vertexCount) {
    val bump = 1f + lumpAmplitude * sin(9f * sphere.x(v)) * cos(7f * sphere.y(v))
    for (d in 0..2) lumpy[3 * v + d] *= bump
}
val ball = TriMesh(lumpy, sphere.indices.copyOf()).withVertexNormals()
val rough = ball.positions.copyOf()
for (i in rough.indices) rough[i] += noiseAmplitude * sin(37f * i)
val noisy = TriMesh(rough, ball.indices.copyOf()).withVertexNormals()

val topo = ball.topology()
val weights = topo.cotangentWeights()
val mass = ball.barycentricVertexAreas()
val laplacian = topo.cotangentLaplacianMatrix(weights)

// L sends a constant to zero, so every row sums to zero; the mass adds up to the surface area.
val rowSums = DoubleArray(ball.vertexCount)
for (col in 0 until laplacian.numCols) {
    for (entry in laplacian.col_idx[col] until laplacian.col_idx[col + 1]) {
        val row = laplacian.nz_rows[entry]
        rowSums[row] += laplacian.nz_values[entry]
    }
}
val totalMass = mass.sum()
val area = ball.surfaceArea()
val largestRowSum = rowSums.maxOf { abs(it) }
markdown(
    "readout",
    "${topo.edgeCount} edge weights, ${weights.count { it < 0 }} negative (obtuse pairs) · " +
        "sum of mass ${totalMass.f5}, surface area ${area.f5} · max |L·1| ${"%.2e".format(largestRowSum)}",
)

val smoothed = noisy.taubinSmooth(smoothingPasses, cotangent = true)
three(height = 340) {
    columns(2)
    panel(title = "lumpy sphere with fine noise")
    mesh(noisy, wireframe = false)
    panel(title = "taubinSmooth($smoothingPasses, cotangent = true)")
    mesh(smoothed, wireframe = false)
}
```

![Two shaded spheres side by side: a lumpy sphere roughened by fine noise, and the same sphere after twenty cotangent Taubin passes, the fine noise gone and the broad lumps kept; with a readout of the edge weights, the summed mass against the surface area, and the largest row sum of L](assets/mesh_examples/cotangent_laplacian.png)

All 7680 edges of this sphere get positive weights, because on every edge the two opposite angles
add up to less than 180°. The barycentric masses add up to 13.43929, the surface area exactly, and every
row of `L` sums to zero within 1.11e-15. The smoother on the right uses the same weighting rule
on the noisy mesh. It takes away the fine noise and keeps the broad lumps.

In the flat plane you can solve the same operator's boundary-value problem without a mesh.
[Walk on Spheres](walk_on_spheres.md) uses random walks to estimate the solution of Laplace's
equation at any point inside a set of FLines, and compares it with the mesh and grid solvers.

## Decimate to a budget, and know the price

`decimate(targetTriangles)` is quadric-error-metric edge collapse: each vertex accumulates the
quadric of its incident face planes, every candidate collapse is scored by the error at its optimal
position, and the cheapest is taken until the budget is met. Collapses are vetoed by the **link
condition** (so the mesh cannot go non-manifold), by a normal-flip test, and by a shape test that
defers a collapse which would produce a sliver.

`decimate` welds the mesh before it starts (`weldTolerance`, by default `defaultWeldTolerance()`),
so a mesh made of unshared pieces is reduced as one surface. Without the weld, the two sides of
each seam are reduced separately and pull apart. Decimation also never opens a surface: if the
result has more `openEdges()` than the welded input, `decimate` runs again with twice the budget.
In the worst case it returns the welded mesh unreduced. A closed mesh therefore stays closed, at
the cost of an occasional result above the target.

After reducing the triangle count, check the *deviation*: how far either mesh's vertices sit from
the other's surface. `maxDeviation(a, b)` measures both directions, so you can see how much shape
the simplification has lost.

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/decimate.png" wait="3.0" capture="box" open-outputs="true" padding="20"}
:::static
val detailed = icosphereMesh(4, 0.8) // 5120 triangles
println("start: ${detailed.summary()}")
println()
println("target    got   deviation   min angle   watertight")

val budgets = ArrayList<Pair<String, TriMesh>>()
for (target in [2000, 600, 150]) {
    val small = detailed.decimate(target)
    // Symmetric: the largest distance either mesh's vertices sit from the other's surface.
    val deviation = maxDeviation(detailed, small)
    println(
        "%6d %6d %11.5f %11.1f   %s"
            .format(
                target,
                small.triangleCount,
                deviation,
                small.quality().minAngleDegrees,
                small.isWatertight(),
            ),
    )
    budgets.add("decimate($target) — deviation ${deviation.f4}" to small)
}
:::fold draw the original beside the three budgets
showMeshGrid(
    "icosphereMesh(4) — ${detailed.triangleCount} tris" to detailed,
    budgets[0].first to budgets[0].second,
    budgets[1].first to budgets[1].second,
    budgets[2].first to budgets[2].second,
    columns = 2,
    cellWidth = 340,
)
:::endfold
```

![A 5120-triangle icosphere beside its 2000-, 600- and 150-triangle decimations; all four are still recognisably round, the wireframe visibly coarsens from panel to panel, and each panel heading carries its budget and its symmetric deviation from the original](assets/mesh_examples/decimate.png)

Every budget is hit **exactly** (2000, 600 and 150 triangles) and all three stay watertight at
χ = 2, which is the link condition doing its job. The volume drifts from 2.1400 down to 2.1252,
2.0860 and 2.0724 (the collapses cut corners off a convex solid, so it can only lose). The number to
budget against is the deviation in each panel heading: **0.0047** at 2000 triangles, **0.0166** at 600
and **0.0326** at 150, on a ball of radius 0.8, so a 34× reduction costs you about 4<!--derive: 0.0326/0.8*100-->% of the radius.
The deviation grows *slower* than the triangle count falls. Decimation trades on that asymmetry.

`quality()` is the other half of that judgement: minimum and mean triangle angle, aspect ratio,
degenerate count. A decimator that hits its budget by producing slivers has not helped you, and the
minimum angle is where that shows up first.

## Even triangles with `remesh`

`remesh(spacing)` keeps the shape and replaces the triangles: near-equilateral ones, all about
`spacing` on a side. Use it to prepare a mesh for a solver. Marching cubes leaves a sliver
wherever the surface passes close to a corner of its grid. A Boolean leaves needles that run from
each cut to the far corners of the flat faces. Both look fine when shaded, so this example draws
the edges too:

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/remesh_even.png" wait="4.0" capture="box" open-outputs="true" padding="20"}
:::static
import afield.geometry.solid.manifold.Solid

// A marched blob: slivers wherever the surface grazes a corner of the grid.
val field = sdfSmoothUnion(sdfSphere(0.6), sdfSphere(0.4, center = vec(0.6, 0.25, 0.0)), 0.25)
val blob = marchingCubes(field, boundsAround(vec(0.2, 0.05, 0.0), radius = 1.0), 28)

// A Boolean: long needles across the flat faces, and a fan of them round every cut.
val drilled = Solid.cube(1.4, 1.0, 0.6, center = true) - Solid.cylinder(2.0, 0.25, segments = 64, center = true)
val part = (drilled + Solid.sphere(0.45, segments = 64).translated(0.7, 0.1, 0.2)).toTriMesh()

val evenBlob = blob.remesh(0.08)
val evenPart = part.remesh(0.08)

for ((name, before, after) in [Triple("blob", blob, evenBlob), Triple("part", part, evenPart)]) {
    println("$name: smallest angle %.2f° -> %.1f°, moved by at most %.4f, watertight ${after.isWatertight()}, χ ${before.topology().eulerCharacteristic} -> ${after.topology().eulerCharacteristic}"
        .format(before.quality().minAngleDegrees, after.quality().minAngleDegrees, maxDeviation(before, after)))
}
:::fold draw all four with their edges
// Every edge is drawn, also the flat ones the viewer's own wireframe leaves out.
three(height = 500) {
    columns(2)
    val meshes = [
        "marched — ${blob.triangleCount} triangles" to blob,
        "remesh(0.08) — ${evenBlob.triangleCount} triangles" to evenBlob,
        "Boolean — ${part.triangleCount} triangles" to part,
        "remesh(0.08) — ${evenPart.triangleCount} triangles" to evenPart,
    ]
    for ((i, titled) in meshes.withIndex()) {
        val (title, mesh) = titled
        panel(title = title, camera = ThreeCameraSpec(yawDegrees = -25.0, pitchDegrees = 20.0))
        mesh(mesh, wireframe = false, flatShading = true)
        lines(mesh.toFLines(MeshLines.EDGES).onEach { it.color = vec(0.05, 0.07, 0.1, 1.0) }, id = "edges$i", panel = i)
    }
}
:::endfold
```

![Four panels with every edge drawn. A two-lobed blob from marching cubes, with grid lines and slivers across it, beside the same blob in even triangles. Below, a drilled box fused with a ball, its flat faces cut into long needles that fan out from the corners to the hole, beside the same part with even triangles over the faces, the inside of the hole and the ball](assets/mesh_examples/remesh_even.png)

The smallest angle in the blob goes from 0.06° to **40.8°**, and in the part from 0.02° to **20.7°**. An
equilateral triangle has 60°. Neither mesh moves by more than **0.0063**, 8% of the spacing. The new
vertices lie on the old surface, so the difference is how far a flat triangle cuts inside a curve,
about `spacing² / 8r` where the radius is `r`.

Each round splits the long edges, collapses the short ones, flips edges towards six triangles at a
vertex, and slides each vertex to the middle of its triangles and back onto the surface. It is
Botsch and Kobbelt's method from [A Remeshing Approach to Multiresolution
Modeling](https://doi.org/10.1145/1057432.1057457). Three things are kept:

- **Topology.** A closed mesh stays closed, with the same number of holes, pieces and borders.
- **Sharp edges.** An edge that turns by more than `creaseAngleDegrees` (35 by default) stays sharp,
  and so do the corners where such edges meet. A marched mesh of a sharp shape has ragged edges,
  which can pass for many small creases; try `creaseAngleDegrees = 60.0` there. The normals are smooth all over, so
  shade a sharp-edged result with `flatShading = true` or `shadedNormals()`.
- **Open borders.** Vertices on a border slide along it and never leave it.

Two sharp edges closer together than the spacing leave thin triangles between them, so ask for a
spacing no larger than the thinnest part. The mesh has to be manifold: `remesh` throws, and says how
many edges are at fault, when three triangles share one. [`repairToSolid()`](geometry_from_disk.md#what-repairtosolid-does)
can help with those. Vertex colours come along, and so do texture coordinates, unless the texture
has a seam; then they are dropped.

A round hole or rim is cut into chords as long as the spacing, so a hole of radius 5 at spacing 5
comes out a hexagon. `maxDeviation` does not see that where the hole is cut in a flat face, because
the old rim lies on the new face. Compare `signedVolume()` before and after, and see
[Smaller where it bends](#smaller-where-it-bends) for the remedy.

### What a solver gets from it

On a unit sphere the exact distance from the pole is an angle, so you can see the error of
[`geodesicDistance`](#distance-along-the-surface-and-carving-toolpaths) at every vertex. Here it is on a
marched sphere, and on the same sphere remeshed with fewer vertices:

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/remesh_geodesic.png" wait="4.0" capture="box" open-outputs="true" padding="20"}
:::static
// On a unit sphere the distance along the surface from the pole is an angle, so the error can be seen.
val rough = marchingCubes(sdfSphere(1.0), boundsAround(radius = 1.3), 30).weld(1e-6)
val even = rough.remesh(1.2 * rough.meanEdgeLength())

fun errors(mesh: TriMesh): DoubleArray {
    val pole = mesh.nearestVertex(0, 1, 0)
    val top = vec(mesh.position(pole)).normalize()
    val along = mesh.geodesicDistance(pole)
    return DoubleArray(mesh.vertexCount) { v ->
        abs(along[v] - acos(top.dot(vec(mesh.position(v)).normalize()).coerceIn(-1f, 1f)))
    }
}

three(height = 340) {
    columns(2)
    for ((name, mesh) in ["marched" to rough, "remeshed" to even]) {
        val error = errors(mesh)
        val negative = mesh.topology().cotangentWeights().count { it < 0 }
        println("$name: ${mesh.vertexCount} vertices, rms error %.4f, worst %.4f, $negative negative cotangent weights"
            .format(sqrt(error.sumOf { it * it } / error.size), error.max()))
        panel(title = "$name — ${mesh.vertexCount} vertices")
        mesh(mesh.coloredByScalar(error, "magma", low = 0.0, high = 0.05), unlit = true)
    }
}
```

![Two spheres coloured by the error of the distance from the pole, on one colour scale from dark purple for none to pale yellow for the most. The marched sphere has a bright stripe from top to bottom that follows its grid. The remeshed one is dark purple at the top, turning gradually to pink at the bottom](assets/mesh_examples/remesh_geodesic.png)

The rms error falls from 0.0268 to **0.0171** radians with 1894 vertices in place of 3110, and the
error at the worst vertex falls from 0.057 to 0.031. The bright stripe on the left follows the marching grid.
The example also counts edges with a negative [cotangent weight](#one-cotangent-laplacian): 178 on the marched
mesh, none on the remeshed one. With a negative weight the Laplacian pushes a value away from its
neighbour, so smoothing or diffusion can overshoot there.

[`meanCurvature()`](#measuring-and-querying) gains more. It should be 1 everywhere on this sphere; the
rms error is 0.53 on the marched mesh and **0.15** on the remeshed one. Ask for a spacing a little
over the old edge length, as here. At the same length the new vertices still feel the old facets, and
the error is 0.29.

Other places where it pays:

- [A folded sheet](#distance-along-the-surface-and-carving-toolpaths): its grid is stretched down the
  steep walls, and the distance across the fold was 3% short.
- [Filling a solid with TetGen](tetgen.md#fewer-elements-from-an-even-surface): half the tetrahedra
  from the same bracket.
- [Manifold harmonics](spectral_geometry.md#stanford-bunny-in-manifold-harmonics): higher modes of a
  decimated scan closer to the full scan's.

### Smaller where it bends

Give `remesh` a function of position to vary the spacing. `mesh.curvatureSpacing(hMin, hMax)` makes
one that is small where the mesh bends tightly and grows gradually away from there. A drilled hole
counts as a bend, so it stays round.
`SurfacePoints` takes a mesh and the same function, for
[relaxed points](#points-on-a-surface) on any mesh, including one that never had a field:

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/remesh_graded.png" wait="5.0" capture="box" open-outputs="true" padding="20"}
:::static
// A body with thin limbs: a coarse mesh would do for the middle, but not for the tips.
var field = sdfSphere(0.55)
for (i in 0 until 6) {
    val a = i * TAU / 6
    val tip = vec(1.1 * cos(a), 0.25 * sin(3 * a), 1.1 * sin(a))
    field = sdfSmoothUnion(field, sdfCapsule(vec(0, 0, 0), tip, 0.09), 0.18)
}
val rough = marchingCubes(field, boundsAround(radius = 1.3), 70)

// The same spacing drives the triangles and, on the mesh itself, a set of points.
val spacing = rough.curvatureSpacing(hMin = 0.03, hMax = 0.11, sharpness = 3.0)
val graded = rough.remesh(spacing)
val points = SurfacePoints(rough, spacing).relax(150)

println("${rough.triangleCount} -> ${graded.triangleCount} triangles; ${graded.quality()}")
println("moved by at most %.4f".format(maxDeviation(rough, graded)))
println(points.summary())
:::fold draw the mesh and the points
three(height = 360) {
    columns(2)
    val view = ThreeCameraSpec(yawDegrees = 20.0, pitchDegrees = 45.0)
    panel(title = "remesh(curvatureSpacing) — ${graded.triangleCount} triangles", camera = view)
    mesh(graded)
    panel(title = "SurfacePoints(mesh, spacing) — ${points.count} points", camera = view)
    lines(points.dots(size = 0.9), id = "points")
}
:::endfold
```

![A round body with six thin limbs. On the left it is drawn as a mesh with small triangles on the limbs and large ones on the body; on the right as dots, packed closely on the limbs and widely spaced on the body](assets/mesh_examples/remesh_graded.png)

Points on a mesh behave as they do on a field, and settle at 3146 here against an estimate of 3374
from the area. On a sharp edge a point can move off either way. An open border acts as a mirror, so
the points stop about half a spacing inside it and do not pile up along it.

## Drawing it, and writing it out

`toFLines(mode)` is the bridge back into Field. Five modes:

| mode | what you get |
|---|---|
| `MeshLines.EDGES` | every unique edge, one `FLine` each — the full wireframe |
| `MeshLines.CREASES` | only edges where the two faces disagree by more than `creaseAngleDegrees`, plus every boundary edge |
| `MeshLines.BOUNDARY` | the boundary loops, as closed `FLine`s — empty for a watertight mesh |
| `MeshLines.NORMALS` | one short segment per vertex along its normal — a normal-field debugger |
| `MeshLines.FACES` | one closed triangle per face; draws each edge twice, but keeps faces apart |

`CREASES` is the one that makes a drawing readable: on a smooth mesh the full wireframe is a grey mat
and the crease set is correctly empty, while on a faceted or CSG solid the creases are exactly the
silhouette you would have drawn by hand. Once you have `FLine`s, everything else in Field applies:

```diffstatic {data-lang=kotlin}
lines(mesh.toFLines(MeshLines.CREASES, creaseAngleDegrees = 30.0))
```

Going the other way, `tubeMesh(fline, radius, sides, samples, caps)` sweeps a tube along an `FLine`
using rotation-minimising frames rather than Frenet frames, so it does not twist where the path's
curvature swings through vertical.

For files: `toObj(name)` / `objToTriMesh(text)` and `toStlAscii` / `toStlBinary` /
`stlToTriMesh(bytes)`, plus `saveObj(file)`, `saveStl(file)` and `triMeshFromObj(file)`. The
two formats differ in what you get back. OBJ keeps the index structure, so a watertight mesh
round-trips watertight. **STL is triangle soup** (three unshared vertices per triangle, no indices at
all), so it comes back with 3× the vertices and `isWatertight()` false until you `weld(1e-5)` it. Both
recover the volume exactly.

Shading normals are a **choice rather than a property**, and the choice changes the vertex count. A
generator ships without normals when its vertices sit on a crease, and then `flatShaded()` splits
every one, `shadedNormals(creaseAngleDegrees = 35.0)` splits only across creases, and
`withVertexNormals()` shares them all: 144, 50 and 26 vertices for the same 12-sided cylinder, from a
hard-faceted tube to one with a rounded-off rim:

![Top row: the same 12-sided cylinder flat shaded at 144 vertices, crease-shaded at 50 and smooth at 26, going from hard facets to a rounded rim. Bottom row: an icosphere after an OBJ round trip, after a binary STL round trip and weld, and the source — all three at 642 vertices and the same volume](assets/mesh_gallery/10-shading-and-io.png)

OBJ and STL are the two formats this family reads and writes without a dependency; PLY, glTF and GLB
read as well. [Geometry from disk](geometry_from_disk.md) is the route from any format to pixels: one
call per format, a measured table of what each one loses in each direction, and a list of what
cannot be read at all (STEP and every other CAD boundary representation).

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/bridges.png" wait="3.0" capture="box" open-outputs="true" padding="20"}
:::static
// A tube swept along an FLine: rotation-minimising frames, so it does not twist where the path's
// curvature swings through vertical.
val path = FLine()
for (i in 0..120) {
    val t = i / 120.0
    val a = 2.0 * PI * 2.0 * t
    val p = vec(cos(a) * 0.6, (t - 0.5) * 1.3, sin(a) * 0.6)
    if (i == 0) path.moveTo(p) else path.lineTo(p)
}
val coil = tubeMesh(path, radius = 0.1, sides = 18, samples = 120, caps = true)
println("tube along an FLine: ${coil.summary()}")

// A coarse torus, so there really are creases to keep. On a fine one the crease set is empty,
// which is the correct answer and a dull demonstration.
val ring = torusMesh(14, 8, 0.6, 0.22)
println(
    "torus: ${ring.toFLines(MeshLines.EDGES).size} edges, " +
        "${ring.toFLines(MeshLines.CREASES, creaseAngleDegrees = 30.0).size} creases at 30 degrees, " +
        "${ring.toFLines(MeshLines.NORMALS).size} normals",
)
val patch = planeMesh(6, 6, 1.2, 1.2)
println(
    "plane patch: ${patch.toFLines(MeshLines.BOUNDARY).size} boundary loop(s), " +
        "${patch.toFLines(MeshLines.BOUNDARY).firstOrNull()?.nodes?.size} nodes around it",
)

// OBJ keeps the indices; STL is soup and needs a weld. Both must recover the volume exactly.
val source = icosphereMesh(3, 0.7)
val viaObj = objToTriMesh(source.toObj("ball"))
val viaStl = stlToTriMesh(source.toStlBinary())
println()
println("source     ${source.vertexCount} verts  volume %.6f".format(source.signedVolume()))
println(
    "via OBJ    ${viaObj.vertexCount} verts  volume %.6f  watertight ${viaObj.isWatertight()}"
        .format(
            viaObj.signedVolume(),
        ),
)
println(
    "via STL    ${viaStl.vertexCount} verts  volume %.6f  watertight ${viaStl.isWatertight()}"
        .format(
            viaStl.signedVolume(),
        ),
)
println("STL welded ${viaStl.weld(1e-5).vertexCount} verts  watertight ${viaStl.weld(1e-5).isWatertight()}")
:::fold draw the coil beside the coarse torus and the STL round trip
showMeshGrid(
    "tubeMesh(FLine, sides = 18)" to coil,
    "torusMesh(14, 8) — creases to keep" to ring,
    "icosphereMesh(3) via STL, welded" to viaStl.weld(1e-5),
    columns = 3,
    cellWidth = 250,
)
:::endfold
```

![A helical tube swept along an FLine with an even, untwisted ring of quads all the way round, a coarse 14x8 torus with its facets clearly visible, and an icosphere that has been through a binary STL round trip and been welded back](assets/mesh_examples/bridges.png)

The coil is the frame test: 4320 triangles, watertight, χ = 2, and no twist anywhere along the helix
even though the path's curvature swings through vertical twice. The round-tripped sphere comes back
at **642 vertices, watertight, χ = 2, volume 1.4244**, the same 642 vertices it started with, after
having been flattened to 3840 unshared ones by the STL writer and welded back.

## Measuring and querying

`surfaceArea()`, `signedVolume()` (the divergence-theorem sum, so it is *signed*: an inside-out
closed mesh reports a negative volume, which is the only thing that will tell you), `centroid()` for
the area-weighted surface centroid and `solidCentroid()` for the enclosed solid's.

Discrete curvature: `gaussianCurvature()` is the angle deficit and `meanCurvature()` the cotangent
Laplacian's magnitude, both divided by the mixed Voronoi area from `mixedVertexAreas()`. On a sphere
of radius *r* they are 1/*r*² and 1/*r*. A torus is the shape to look at, because its Gaussian
curvature has both signs, positive on the outside and negative in the hole. On a marched mesh,
[`remesh`](#what-a-solver-gets-from-it) first: slivers make these noisy.

![Gaussian curvature on a torus (red outside, blue in the hole), mean curvature as a smooth gradient, and a convex hull of 200 points](assets/mesh_gallery/09-measure-and-query.png)

A useful global check is **Gauss–Bonnet**: the integral of Gaussian curvature over a closed
surface is 2πχ. Compare the computed integral with that value, while keeping in mind that a global
sum can hide local errors that cancel each other.

```diffstatic {data-lang=kotlin}
val k = mesh.gaussianCurvature()
val areas = mesh.mixedVertexAreas()
val total = (0 until mesh.vertexCount).sumOf { k[it] * areas[it] } // == 2 * PI * chi
```

`bvh()` builds a bounding-volume hierarchy to accelerate spatial queries:
`raycast(origin, direction)`, `raycastAll(...)`, `closestPoint(query)`, `contains(query)` (a parity
test, so it needs a watertight mesh) and `signedDistance(query)`. `asSdf()` hands the whole thing
back as a `ScalarField3D`, which closes the loop: you can march a mesh's own signed distance field
and get a remeshed version of it (for even triangles on the same surface, use
[`remesh`](#even-triangles-with-remesh)). There are `TriMesh.raycast` / `closestPoint` / `contains`
shorthands that build a throwaway BVH, fine for one query and wrong for a loop.

`convexHullMesh(points)` is an incremental hull with no dependencies, and
`deviationFrom` / `maxDeviation` / `isContainedIn` / `samplePoints` are the comparison tools.

To pick a named polygon from its triangles, try [Point at a face and find its source](chain_polytope_render.md#point-at-a-face-and-find-its-source).

## Distance along the surface, and carving toolpaths

A robot carving marble does not cut in straight lines through space. It follows the stone's surface:
rings of equal distance from an edge or a point, joined into one continuous spiral, after
flat roughing passes have taken off most of the block. Monumental Labs describe this pipeline in
[Robotic stone carving](https://eleanorwiesler.com/blog/robotic-stone-carving/), and every
step of it is a mesh operation you can run here.

The distance that matters is **geodesic**: the length of the shortest path that stays on the
surface. `geodesicDistance(source)` computes it to every vertex by the heat method of
[Crane, Weischedel and Wardetzky](https://arxiv.org/abs/1204.6216): let heat spread from the source
for a moment, keep only the direction it flows in, and solve for the function whose gradient points
that way. The two matrices involved depend only on the mesh, so `HeatGeodesics(mesh)` factors them
once and every further `distance(...)` call, with one source or many, costs two back-substitutions.
`distanceFromBoundary()` measures from the open edge of a relief or a shell.

On a curved shell the difference from straight-line distance is plain. Below, a sheet folded into a
deep trough, measured from one point on the near side. The point straight across the trough is
1.80 away through the air and 3.07 along the surface. On the left the rings carry on over the far
side as arcs centred on the source, as if the trough were not there; on the right they pile up down
the trough walls, and once over the far lip they run parallel to it, because every path there comes
up out of the same trough.

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/geodesic_vs_euclidean.png" wait="3.0" capture="box" open-outputs="true" padding="20"}
// A sheet with a deep fold down the middle: the far wall is close through the air and far along the stone.
// The grid stretches down the steep walls, so even it out before measuring along it.
val shell = heightfieldMesh(90, 60, 3.0, 2.0) { x, _ -> -1.1f * exp(-(x * x) / 0.12f) }.remesh(0.04)
val source = shell.nearestVertex(-0.9, 0, 0)

val straight = shell.euclideanDistance(source)
val alongSurface = shell.geodesicDistance(source)
println(
    "vertex across the fold: straight %.3f, along the surface %.3f"
        .format(
            straight[shell.nearestVertex(0.9, 0, 0)],
            alongSurface[shell.nearestVertex(0.9, 0, 0)],
        ),
)

// Same colour scale and the same 0.15 ring spacing on both, so the bands compare directly.
// The rings are lifted a hair off the sheet so the surface does not hide them.
val top = alongSurface.max()
val view = ThreeCameraSpec(yawDegrees = 20.0, pitchDegrees = 40.0)
three(height = 360) {
    columns(2)
    for ((i, panelled) in ["straight-line distance" to straight, "geodesic distance" to alongSurface].withIndex()) {
        val (title, d) = panelled
        panel(title = title, camera = view)
        mesh(shell.colouredBy(d, 0.0, top), wireframe = false, cullBackFaces = false)
        val rings = shell.evenIsolines(d, 0.15).flatten()
        lines(
            rings.map { r -> r.map { vec(it.x, it.y + 0.01f, it.z) }.toFLine3(vec(1.0, 1.0, 1.0, 0.95), 1.4) },
            id = "rings$i",
            panel = i,
        )
    }
}
```

![Two copies of a sheet folded into a deep trough, coloured from blue at a source point on the near side to orange far away, with white rings at equal spacing. On the left (straight-line distance) the rings on the far side are arcs centred on the source. On the right (geodesic distance) the rings crowd down the trough walls, the far side is more orange, and its rings run straight, parallel to the trough](assets/mesh_examples/geodesic_vs_euclidean.png)

`evenIsolines(values, spacing)` returns the rings: every triangle a level crosses gives one segment, and
segments sharing a mesh edge are chained, so a ring around the surface comes back as one closed
polyline. They work on any per-vertex field, not only distances. The same call on the vertices'
height, `coordinateField(1)`, slices the mesh into horizontal contours.

For carving, the rings become a toolpath. `spiralFromRings` starts each ring where the last one
ended and walks it once while easing, by arc length, onto the next ring, so the tool never lifts
and never retraces. Here it is on a relief, the rings measured from its boundary:

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/geodesic_spiral.png" wait="3.0" capture="box" open-outputs="true" padding="20"}
// A carved boss: a dome with a ripple, on a square tablet.
val relief =
    heightfieldMesh(80, 80, 2.0, 2.0) { x, z ->
        val r = sqrt(x * x + z * z)
        0.5f * exp(-r * r * 2.2f) + 0.05f * cos(r * 14f) * exp(-r * 1.5f)
    }
val fromEdge = relief.geodesicDistanceFromBoundary()

// One ring a level, nearest the edge first; join them into one path.
val rings = relief.evenIsolines(fromEdge, 0.06).map { level -> level.maxBy { it.size } }
val spiral = spiralFromRings(rings)
println("${rings.size} rings, spiral of ${spiral.size} points")

fun lifted(path: List<Vec3>) = path.map { vec(it.x, it.y + 0.01f, it.z) }
val view = ThreeCameraSpec(yawDegrees = 25.0, pitchDegrees = 50.0)
three(height = 360) {
    columns(2)
    panel(title = "iso-geodesic rings from the border", camera = view)
    mesh(relief.colouredBy(fromEdge), wireframe = false)
    lines(rings.map { lifted(it).toFLine3(vec(1.0, 1.0, 1.0, 0.95), 1.4) }, id = "rings", panel = 0)
    panel(title = "one spiral of ${spiral.size} points, never lifting", camera = view)
    lines([spiral.toFLine3(vec(0.95, 0.35, 0.2, 1.0), 1.6)], id = "spiral", panel = 1)
}
```

![Left: a square tablet with a domed, rippled boss, coloured from dark at the border to orange at the summit, with white concentric rings that start square at the edge and round off over the boss. Right: the toolpath on its own, a single orange line spiralling continuously from the square border up to the summit, its laps crowding where the boss rises steeply](assets/mesh_examples/geodesic_spiral.png)

The rings start square, following the tablet's edge, and become round as they climb the boss, which
is what a finishing tool should do. Spacing is in surface units, so it is the stepover of the cut
whatever the slope.

To print or plot the toolpath on its stone rather than view it in WebGL, draw both into a
[`vectorScene`](fline_examples.md#meshes-and-curves-on-them): `mesh(relief)` and
`polyline(spiral)` come back as `FLine`s in depth order, with the stone hiding the path where it
passes out of sight.

A spiral ends in the middle, which is no use when both ends of the path have to come back to the
edge, as underfloor-heating pipe does: it leaves the manifold, covers the floor and returns.
`doubleSpiralFromRings` lays it as a counterflow double spiral (`doubleSpiralArms` gives the two
halves separately). It spirals in on every other ring,
turns round in the middle in a U-bend, and spirals back out along the rings in between, so every
lap of hot supply has a lap of cooler return beside it and the floor warms evenly. The ring spacing
is the pipe spacing; each arm's own pitch is twice that.

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/double_spiral.png" wait="3.0" capture="box" open-outputs="true" padding="20"}
// A 4 m by 2.8 m room, at 1:2; pipe every 0.08 units (16 cm).
val floor = heightfieldMesh(100, 70, 2.0, 1.4) { _, _ -> 0f }
val fromWalls = floor.geodesicDistanceFromBoundary()
val rings = floor.evenIsolines(fromWalls, 0.08).map { level -> level.maxBy { it.size } }
// Supply runs in to the bend in the middle, return runs back out between it.
val (supply, back) = doubleSpiralArms(rings)
var length = 0.0
for (arm in [supply, back]) for (i in 1 until arm.size) length += arm[i].distance(arm[i - 1])
println("${rings.size} rings, ${supply.size + back.size} points, ${(length * 2).f1} m of pipe")

// Seen from above: floor x to the right, floor z down the page.
fun plan(path: List<Vec3>) = path.map { vec(it.x * 300f, it.z * 300f, 0f) }
lines(
    plan(supply).toFLine3(vec(0.9, 0.25, 0.15, 1.0), 2.0),
    plan(back).toFLine3(vec(0.15, 0.4, 0.9, 1.0), 2.0),
    w = 640.0,
    h = 460.0,
    fitToSize = true,
)
```

![A rectangular floor seen from above, covered by one continuous pipe in two colours: a red supply run spirals in from the middle of the bottom wall in rounded rectangles, turns round in a small U-bend on a straight stretch in the middle, and a blue return run spirals back out in the gaps between the red laps, ending beside where the red began](assets/mesh_examples/double_spiral.png)

Where the arms start sets where they meet: the laps keep in step, so the two arms reach the middle
at the angle they left the wall. Starting at the middle of a long wall brings them together side by
side on a straight stretch, running opposite ways, where a bend tangent to both makes a clean U;
started at a short wall they would meet round the end of a long thin inner loop, crossing each
other's direction. Both ends finish on the outer two rings, side by side, ready for the manifold. Neither arm goes
round its innermost ring a final time, because that loop would cross the other arm's last lap.

Rooms are rarely rectangles, and there the rings stop being enough. `outlineMesh` fills any floor
plan with a fine mesh, its edge vertices snapped onto the walls, but in an L-shaped room one wing's
rings run out a few rings before the rest of the room's. A lap blended from a ring that still
reaches into the wing to one that no longer does has to pull the wing back sideways, through the
space the other arm is using, and the pipe crosses itself.

So for a plan, trace the pipe as contours of one function instead. `windingAngle` gives the floor
an angle that turns once round the point farthest from the walls: harmonic, so it spreads the turn
evenly round any outline, with a cut from a small hole in the middle out to a wall where it jumps
back by a whole turn. Every contour of `distance / pitch + angle` runs once round and meets the next
one a pitch further in at the cut, so together they make one spiral; and contours of one function
cannot cross, whatever the outline does. `fieldDoubleSpiral` takes the contours at a quarter and
three quarters of a pitch for supply and return.

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/double_spiral_room.png" wait="3.0" capture="box" open-outputs="true" padding="20"}
// An L-shaped living room with a bay window in the left wall, at 1:2.
val bay =
    (0..16).map { i ->
        val a = PI * i / 16
        vec(-1.0 - 0.3 * sin(a), 0.25 + 0.25 * cos(a))
    }
val plan = [vec(-1.0, -0.7), vec(1.0, -0.7), vec(1.0, 0.1), vec(0.1, 0.1), vec(0.1, 0.7), vec(-1.0, 0.7)] + bay
val floor = outlineMesh(plan, 0.0125)
val angle = floor.windingAngle(floor.geodesicDistanceFromBoundary())
val (supply, back) = angle.fieldDoubleSpiral(0.07)
var length = 0.0
for (arm in [supply, back]) for (i in 1 until arm.size) length += arm[i].distance(arm[i - 1])
println("${supply.size + back.size} points, ${(length * 2).f1} m of pipe")

// The winding angle's spokes, faintly, under the pipe and the walls.
fun drawn(path: List<Vec3>) = path.map { vec(it.x * 300f, it.z * 300f, 0f) }
val shown = ArrayList<FLine>()
for (k in 1..11) for (spoke in angle.mesh.isolines(angle.angle, k / 12.0)) shown +=
    drawn(spoke).toFLine3(vec(0.3, 0.3, 0.3, 1.0), 1.0)
shown += drawn((plan + plan.first()).map { vec(it.x, 0f, it.y) }).toFLine3(vec(0.45, 0.45, 0.45, 1.0), 3.0)
shown += drawn(supply).toFLine3(vec(0.9, 0.25, 0.15, 1.0), 2.0)
shown += drawn(back).toFLine3(vec(0.15, 0.4, 0.9, 1.0), 2.0)
lines(shown, w = 640.0, h = 460.0, fitToSize = true)
```

![An L-shaped floor plan with a semicircular bay in its left wall, seen from above, with faint grey spokes fanning out from the middle of the room to the walls. One continuous pipe covers it: a red supply run follows the walls inward, rounding the inside corner and sweeping through the bay, turns round in a small U-bend near the middle, and a blue return run comes back out between the red laps; nowhere do the two cross, and both ends finish side by side by the inside corner](assets/mesh_examples/double_spiral_room.png)

The spokes show the angle: they crowd where the room is narrow and fan out where it is wide, and
the laps step inward evenly along every one of them rather than all at once. Only whole laps are
kept, so the pipe stays at least half a spacing from the walls and leaves the hole round the middle
(`hole`, by default 8% of the deepest distance) bare. A smaller hole covers more floor, until a
lap into a narrow wing turns into a hairpin.

The field gets the topology right, but its laps are only as even as the angle: they crowd in the
narrow wing, spread in the wide part, and leave the middle bare. `relaxPath` treats the pipe as a
physical thing and lets it settle, the way differential growth does, with both ports pinned. Laps
closer than a spacing push apart; each point moves towards whichever side has more room, a wall
counting at twice its distance, so laps centre between their neighbours and sit half a spacing off
the walls; a fourth-order stiffness damps ripples without pulling the pipe off the corners; and the
bend in the middle, the one place with free floor on both sides, grows, so the spiral winds further
in. Growth anywhere else buckles the laps into a labyrinth, which is what differential growth does
when it is left to itself. No point moves more than 3% of a spacing in a step, so laps cannot pass
through each other, and the result reports whether any did.

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/relaxed_spiral.png" wait="3.0" capture="box" open-outputs="true" padding="20"}
// The L-shaped room again: the field spiral, then the same pipe relaxed.
val bay =
    (0..16).map { i ->
        val a = PI * i / 16
        vec(-1.0 - 0.3 * sin(a), 0.25 + 0.25 * cos(a))
    }
val plan = [vec(-1.0, -0.7), vec(1.0, -0.7), vec(1.0, 0.1), vec(0.1, 0.1), vec(0.1, 0.7), vec(-1.0, 0.7)] + bay
val floor = outlineMesh(plan, 0.0125)
val spacing = 0.07
val (supply, back) = floor.windingAngle(floor.geodesicDistanceFromBoundary()).fieldDoubleSpiral(spacing)
val wall = outlineWallDistance(plan)
val relaxed = relaxPath(supply, back, spacing, wall)
println("closest lap ${relaxed.closest.f3}, tightest bend ${relaxed.tightestBend.f3}, crossings ${relaxed.crossings}")

// Field spiral on the left, relaxed on the right.
val walls = (plan + plan.first()).map { vec(it.x, 0f, it.y) }
fun drawn(path: List<Vec3>, dx: Float) = path.map { vec(it.x * 300f + dx, it.z * 300f, 0f) }
val shown = ArrayList<FLine>()
for (dx in [0f, 780f]) shown += drawn(walls, dx).toFLine3(vec(0.45, 0.45, 0.45, 1.0), 3.0)
shown += drawn(supply, 0f).toFLine3(vec(0.9, 0.25, 0.15, 1.0), 2.0)
shown += drawn(back, 0f).toFLine3(vec(0.15, 0.4, 0.9, 1.0), 2.0)
shown += drawn(relaxed.first, 780f).toFLine3(vec(0.9, 0.25, 0.15, 1.0), 2.0)
shown += drawn(relaxed.second, 780f).toFLine3(vec(0.15, 0.4, 0.9, 1.0), 2.0)
lines(shown, w = 1000.0, h = 400.0, fitToSize = true)
```

![Two copies of the L-shaped room with the bay, side by side. Left, the field double spiral: laps crowded in the narrow upper wing, spread wider in the main room, angular where they turn, and a bare patch in the middle. Right, the same pipe after relaxing: smooth rounded laps at an even spacing, following the walls, sweeping into the bay, winding further into the middle, red supply and blue return still alternating all the way in and nowhere crossing](assets/mesh_examples/relaxed_spiral.png)

The forces leave small kinks where they fought, so `relaxPath` finishes with Taubin smoothing (a
shrinking step and then a slightly larger growing one, which removes wiggles a few points long and
leaves the size alone), in batches that are undone if they would cross, bring laps closer, or touch
a wall. On this room the relaxed pipe keeps every lap at least 0.057 from the next (the spacing is
0.07), bends no tighter than a radius of 0.027, and crosses itself nowhere; the largest bare circle
on the floor shrinks from 0.111 to 0.098 (`largestBareCircle` measures it). A real pipe has a
minimum bend radius: raise `stiffness` until `tightestBend` clears it. Started from a short arc
between the two ports instead of the field spiral, the same forces would fill the room with a
meander, not a spiral: relaxing keeps the shape it is given, it does not choose one.

The ports go where the manifold is. Given a `port`, `windingAngle` runs its cut downhill on the
distance from that point of the wall instead of from the nearest wall, so the cut, and with it both
ends of the spiral, comes out there. Here are eight ports spaced evenly round the walls, each laid
as a field spiral and relaxed:

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/port_sweep.png" wait="3.0" capture="box" open-outputs="true" padding="20" timeout="240"}
// The L-shaped room, with the supply and return ports moved round the walls.
val bay =
    (0..16).map { i ->
        val a = PI * i / 16
        vec(-1.0 - 0.3 * sin(a), 0.25 + 0.25 * cos(a))
    }
val plan = [vec(-1.0, -0.7), vec(1.0, -0.7), vec(1.0, 0.1), vec(0.1, 0.1), vec(0.1, 0.7), vec(-1.0, 0.7)] + bay
val floor = outlineMesh(plan, 0.0125)
val fromWalls = floor.geodesicDistanceFromBoundary()
val wall = outlineWallDistance(plan)
val spacing = 0.07

// Eight ports, evenly spaced by length round the walls.
val loop = plan + plan.first()
val sides = loop.zipWithNext { a, b -> a.distance(b).toDouble() }
val perimeter = sides.sum()
fun pointRound(t: Double): Vec3 {
    var left = t * perimeter
    for ((i, side) in sides.withIndex()) {
        if (left <= side) {
            val a = loop[i]
            val b = loop[i + 1]
            val u = (left / side).toFloat()
            return vec(a.x + u * (b.x - a.x), 0f, a.y + u * (b.y - a.y))
        }
        left -= side
    }
    return vec(loop.last().x, 0f, loop.last().y)
}

// The eight layouts do not depend on each other, so lay them out on all the cores at once.
val ports = (0 until 8).map { pointRound(it / 8.0) }
val pipes =
    ports
        .parallelStream()
        .map { port ->
            val (supply, back) = floor.windingAngle(fromWalls, port = port).fieldDoubleSpiral(spacing)
            relaxPath(supply, back, spacing, wall, steps = 1000)
        }
        .toList()

val shown = ArrayList<FLine>()
val walls = loop.map { vec(it.x, 0f, it.y) }
for ((k, pipe) in pipes.withIndex()) {
    val port = ports[k]
    val dx = (k % 4) * 780f
    val dy = (k / 4) * 540f
    fun drawn(path: List<Vec3>) = path.map { vec(it.x * 300f + dx, it.z * 300f + dy, 0f) }
    shown += drawn(walls).toFLine3(vec(0.45, 0.45, 0.45, 1.0), 3.0)
    shown += drawn(pipe.first).toFLine3(vec(0.9, 0.25, 0.15, 1.0), 3.0)
    shown += drawn(pipe.second).toFLine3(vec(0.15, 0.4, 0.9, 1.0), 3.0)
    shown +=
        drawn(
            (0..24).map { i ->
                val a = 2 * PI * i / 24
                vec(port.x + 0.05f * cos(a).toFloat(), 0f, port.z + 0.05f * sin(a).toFloat())
            },
        ).toFLine3(vec(1.0, 0.9, 0.3, 1.0), 2.5)
    println(
        "port ${k + 1}: ${(pipe.length * 2).f1} m, closest ${pipe.closest.f3}, bend ${pipe.tightestBend.f3}, crossings ${pipe.crossings}",
    )
}
lines(shown, w = 1100.0, h = 420.0, fitToSize = true)
```

![Eight small copies of the L-shaped room with the bay, in two rows of four, each with a yellow circle on the wall marking its ports: the top-left corner, the middle of the top wall, near the top-right corner, the right end wall, the inside corner, the middle of the lower wall, the bottom-left corner, and the bay. In each, a red supply and a blue return pipe start side by side at the marked port and wind inward as a double spiral, evenly spaced, with the winding turned so that its outermost lap leaves from the port](assets/mesh_examples/port_sweep.png)

Every one of the eight crosses itself nowhere and keeps laps at least 0.056 apart. The pipe runs
from 39.9 m to 43.1 m depending on where the ports are: the spiral has to reach the far corners
from wherever it starts, and some starts make that a longer way round. Aiming the cut also showed
that a cut need not be monotone in the distance from the walls, so a contour can meet it twice and
break in two; `fieldSpiral` chains the pieces end to end, since each piece that ends on one side of
the cut is continued by the one starting at the same point on the other.

Before finishing comes roughing: a flat-bottomed tool clears the block one horizontal layer at a
time, following the part's outline at each height. `roughingPasses(stepDown)` gives those
contours from the top down, as `(height, rings)` pairs:

```diffstatic_runner {data-lang=kotlin screenshot="assets/mesh_examples/roughing_passes.png" wait="3.0" capture="box" open-outputs="true" padding="20"}
// A part modelled as a field: a ball fused to a bar, with a fillet.
val part = marchingCubes(
    sdfSmoothUnion(sdfSphere(0.7), sdfBox(vec(2.0, 0.35, 0.6)), k = 0.25),
    boundsAround(radius = 1.4),
    72,
)
val passes = part.roughingPasses(stepDown = 0.08)
println("${passes.size} passes, ${passes.sumOf { it.second.size }} contours")

// Colour each pass by its depth below the top, shallow pale to deep red.
val top = passes.first().first
val bottom = passes.last().first
val contours = passes.flatMap { (h, rings) ->
    val s = (top - h) / (top - bottom)
    rings.map { it.toFLine3(vec(1.0, 0.85 - 0.6 * s, 0.6 - 0.5 * s, 1.0), 1.4) }
}
val view = ThreeCameraSpec(yawDegrees = 30.0, pitchDegrees = 30.0)
three(height = 360) {
    columns(2)
    panel(title = "the part", camera = view)
    mesh(part, wireframe = false)
    panel(title = "${passes.size} roughing passes, coloured by depth", camera = view)
    lines(contours, id = "passes", panel = 1)
}
```

![Left: a grey ball fused to a flat bar. Right: the same shape drawn only as horizontal contour loops stacked from top to bottom, pale yellow at the top shading to deep red at the bottom](assets/mesh_examples/roughing_passes.png)

How accurate is it? On a unit icosphere, against exact great-circle distance from a pole, the mean
error is 0.021 radians at 642 vertices, 0.014 at 2,562 and 0.011 at 10,242 (0.67%, 0.45% and 0.35% of the half circumference; worst vertex 0.050, 0.033, 0.025) (`MeshGeodesicTest`). The heat
method smooths a little near the source, controlled by `timeScale`: larger rounds the
isolines, smaller sharpens them and eventually gets noisy. Stretched triangles cost more than
either. The folded sheet above unrolls flat, so its distances are known exactly: as `heightfieldMesh`
makes it, the rms error is 0.060, and after [`remesh`](#even-triangles-with-remesh) at the same edge
length it is 0.010, with fewer vertices. The relief and the floors have better triangles to begin with, and
remeshing those changes little. On an open mesh the rings meet the boundary at right
angles, because both solves use natural boundary conditions.

## A Voronoi diagram as solids

`voronoi3d(...)` clips half-spaces and hands back `VoronoiCell3`s with polygonal faces.
`VoronoiCell3.toTriMesh(shrink)` and `VoronoiLattice.toTriMesh(shrink, boundedOnly)` turn those into
geometry you can measure, cut, export or print. Because a Voronoi tessellation partitions its clip box
*exactly*, there is a one-line total check on the result: the cell volumes must sum to the box's own
volume.

![48 Voronoi cells as solids, the interior cells shrunk to 0.6 and exploded into separate crystals](assets/mesh_gallery/08-voronoi-bridge.png)

```diffstatic {data-lang=kotlin}
val lattice = Voronoi3d.build(sites, clipPadding = 0.15f)
val total = lattice.cells.sumOf { abs(it.toTriMesh(shrink = 1.0).signedVolume()) }
// total agrees with the clip box's volume to ~1e-8 relative
showMeshGrid(
    "all the cells" to lattice.toTriMesh(shrink = 1.0),
    "the interior cells, exploded" to lattice.toTriMesh(shrink = 0.6, boundedOnly = true),
    columns = 2,
)
```

??? aside "How a Voronoi face finds its corners"
    Face membership in [`voronoi.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/geometry/spatial/voronoi.kt)
    is combinatorial rather than metric: a corner records which three planes produced it, and a
    face's polygon is exactly the corners recording that plane. That matters around a
    near-cospherical site cluster, where the genuine corners sit closer together than any usable
    distance tolerance, and a face decided by proximity claims corners that are not its own and
    fails to close. [`dev_docs/MESH_GEOMETRY.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/MESH_GEOMETRY.md) has the measurements.

## Recipes

<div class="field-data-table" markdown>

<div data-code-lang="kotlin" markdown>

| Task | Call | What to expect |
| --- | --- | --- |
| a shape from an equation | `marchingCubes(field, boundsAround(radius = r), resolution)` | Extracts the zero surface of a scalar field within the supplied bounds. Increase resolution to resolve finer geometry, at greater sampling cost. |
| is this mesh usable? | `println(mesh.summary())` | Reports mesh counts, extent and topology measurements. Inspect it before treating imported geometry as a closed solid. |
| a mesh from a photo or a heightfield | `img.toHeightfieldMesh(scale = 0.25)` or `heightfieldMesh(nx, nz) { x, z -> h }` | Builds a sampled height surface from image values or a function. The result is a heightfield rather than a closed volume. |
| a lathed profile | `revolveMesh(profile, axis, segments)` | Revolves a profile around `RevolveAxis.Y` or `RevolveAxis.Z`. Segment count controls angular tessellation. |
| a swept tube along a path | `tubeMesh(fline, radius, sides, samples)` | Sweeps a polygonal cross-section along the path. Radius sets thickness, sides sets the cross-section detail and samples sets path resolution. |
| smooth without shrinking | `taubinSmooth(iterations = 30, lambda = 0.6, mu = -0.63)` | Alternates smoothing passes to reduce shrinkage. Compare the result with the original when feature preservation matters. |
| more detail | `loopSubdivide(2)` | Subdivides triangle connectivity twice. This adds mesh detail and changes the surface; it does not recover detail absent from the source. |
| less detail, bounded error | `decimate(target)` then `maxDeviation(original, small)` | Reduces the mesh toward the requested target, then measures deviation from the original. Treat the measurement as a check on the chosen simplification. |
| even triangles, same shape | `remesh(spacing)` then `maxDeviation(original, even)` | Replaces the triangles with near-equilateral ones about `spacing` on a side. Topology, sharp edges and open borders are kept. |
| fine triangles only where it bends | `remesh(curvatureSpacing(hMin, hMax))` | Varies the spacing with the curvature, between the two limits. |
| hard edges for a renderer | `flatShaded()`, or `shadedNormals(creaseAngleDegrees = 35.0)` | Creates flat face normals or splits shading at the chosen crease angle in degrees. This controls visible hard edges separately from topology repair. |
| soft edges | `withVertexNormals()` | Computes shared vertex normals for smooth shading. It does not weld disconnected vertices or close holes. |
| a mesh that came in broken | `repaired(1e-6)` (weld, drop degenerates, fix winding) | Welds nearby vertices, removes degenerate triangles and repairs winding. Check topology afterwards; repair is not proof that an arbitrary input became a valid solid. |
| just the biggest piece | `largestComponent()` | Keeps the largest connected component. Smaller disconnected pieces are removed. |
| draw it in Field | `lines(mesh.toFLines(MeshLines.CREASES))` | Extracts crease edges as line geometry for a Field drawing. This emphasizes sharp changes in surface direction. |
| colour it by a per-vertex number | `coloredByScalar(values, "coolwarm")` | Maps one scalar per vertex through the chosen palette. Keep the value array aligned with the mesh’s vertex indices. |
| an outline, not a solid | `toFLines(MeshLines.BOUNDARY)` | Extracts open boundary edges. A watertight mesh has no such boundary outline. |
| hand it to another program | `mesh.saveObj(File("out.obj"))` | Writes the mesh as OBJ. Choose a format according to which normals, colours and material data need to survive. |
| point-in-solid, many times | `val tree = mesh.bvh()` then `tree.contains(p)` | Builds an acceleration structure once for repeated inside tests. Reuse it while the mesh geometry is unchanged. |
| the mesh's own distance field | `mesh.bvh().asSdf()` | Turns mesh distance queries into a scalar field. This lets a mesh participate in field-based modelling. |
| a normalised mesh for a thumbnail | `mesh.normalized(1.0)` | Rescales and centres a mesh for display. Use this on a copy when the original dimensions have physical meaning. |

</div>

</div>

## Trying it yourself

Every runnable example above is a box: paste it into Field, change a resolution, a smoothing
parameter or an SDF expression, and run it again. To start from boxes that already run, open
**mesh_geometry_examples** from Starting points on the welcome screen, or
[open it here](offline.html?file=assets/agent_transcripts/mesh_geometry_examples/metadata.edn).
The remeshing examples are in [points_on_any_surface](agent_transcripts.md#points_on_any_surface).

??? aside "Agents: where the pictures come from"
    The images under the runnable examples are each box's own output, drawn by the Three.js viewer
    `showMeshGrid` uses, and the docs build executes them. The `assets/mesh_gallery/` figures are
    committed captures from the `mesh.gallery` FIELD_TEST
    (`MESH_GALLERY_DIR=public/docs/assets/mesh_gallery python3 tools/run_field_tests.py --id mesh.gallery --port 9700`),
    composited from `renderPixels`, so they show the CPU rasterizer rather than the viewer. The
    gallery's remaining figures, which the runnable examples already cover, stay in
    `dev_docs/assets/mesh_gallery/`.

    The gallery test fails if a generator stops being watertight, if a marched sphere's volume error
    stops falling with resolution, if a decimation misses its budget, if Gauss–Bonnet stops matching
    2πχ, or if the Voronoi cells stop tiling their clip box.

## Reference

<div data-code-lang="kotlin" markdown>

### Value type

Construct indexed triangle meshes and transform or colour them. These operations work on mesh values without requiring a renderer.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `TriMesh` | An indexed triangle mesh: `vertexCount * 3` position floats, `triangleCount * 3` indices, and optional matching normal / uv / colour arrays. [API](reference/graphics.md#mesh-kt). |
| `TriMeshBuilder` | The accumulator every generator in this family is written against: append vertices, append triangles that reference them, `build`. [API](reference/graphics.md#mesh-kt). |
| `inline fun triMesh(block: TriMeshBuilder.() -> Unit): TriMesh` | Run `block` against a fresh [`TriMeshBuilder`](reference/graphics.md#mesh-kt-trimeshbuilder) and `TriMeshBuilder.build` the result. [API](reference/graphics.md#mesh-kt). |
| `fun position(i: Int): Vec3` | A **fresh** `Vec3` holding vertex `i`'s position — mutating it does not touch the mesh. [API](reference/graphics.md#mesh-kt). |
| `val triangle: Int` | Index of the triangle that was hit. [API](reference/graphics.md#mesh-measure-kt). |
| `fun faceNormal(t: Int): Vec3` | Triangle `t`'s geometric normal from its winding — `normalize((b-a) x (c-a))`. [API](reference/graphics.md#mesh-kt). |
| `fun triangleArea(t: Int): Double` | Triangle `t`'s area — half the length of the cross product, in double precision. [API](reference/graphics.md#mesh-kt). |
| `fun vertices(): List<Vec3>` | All vertex positions as fresh vectors — convenient, but allocates one per vertex. [API](reference/graphics.md#mesh-kt). |
| `fun withColor(r: Number, g: Number, b: Number): TriMesh` | This mesh painted a single flat colour — the fast way to make a preview readable. [API](reference/graphics.md#mesh-kt). |
| `fun coloredBy(f: (Vec3) -> Vec3): TriMesh` | This mesh with per-vertex colours from a function of position. [API](reference/graphics.md#mesh-kt). |
| `fun transformed(f: (Vec3) -> Vec3): TriMesh` | Every vertex position through `f`, indices unchanged. [API](reference/graphics.md#mesh-kt). |
| `fun translated(d: Vec3): TriMesh` | Translated by a vector. [API](reference/graphics.md#mesh-kt). |
| `fun scaled(s: Number): TriMesh` | Uniformly scaled about the origin. [API](reference/graphics.md#mesh-kt). |
| `fun rotated(q: Quat): TriMesh` | Rotated by a [`Quat`](reference/math.md#linalg-kt-quat). Rigid, so the normals are rotated with the positions rather than dropped. [API](reference/graphics.md#mesh-kt). |
| `fun flipped(): TriMesh` | Every triangle wound the other way, and every normal negated — an inside-out copy. [API](reference/graphics.md#mesh-kt). |
| `fun filterTriangles(keep: (Int) -> Boolean): TriMesh` | A mesh made of the triangles `keep` accepts, with the now-unused vertices removed and the indices renumbered. Attributes follow their vertices. [API](reference/graphics.md#mesh-kt). |
| `operator fun plus(other: TriMesh): TriMesh` | Two meshes as one, `other`'s indices shifted past this one's vertices. [API](reference/graphics.md#mesh-kt). |

</div>

### Topology

Inspect connectivity before treating a mesh as a solid.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `MeshTopology` | Cached connectivity for one [`TriMesh`](reference/graphics.md#mesh-kt-trimesh). [API](reference/graphics.md#mesh-topology-kt). |
| `val topology: MeshTopology` | The topology this diagnosis reads. Shared, so ask it your own questions rather than rebuilding. [API](reference/graphics.md#mesh-repair-kt). |
| `val isWatertight: Boolean` | True when the mesh is manifold and has no boundary — a closed surface enclosing a volume. [API](reference/graphics.md#mesh-topology-kt). |
| `val isManifold: Boolean` | True when every edge has one or two triangles and every vertex star is a single fan. [API](reference/graphics.md#mesh-topology-kt). |
| `val isConsistentlyOriented: Boolean by lazy` | True when neighbouring triangles agree about which side is out: every interior edge is traversed in **opposite** directions by its two triangles. [API](reference/graphics.md#mesh-topology-kt). |
| `val eulerCharacteristic: Int` | `V - E + F` over the vertices triangles actually use. [API](reference/graphics.md#mesh-topology-kt). |
| `val genus: Int?` | Genus from `χ = 2c - 2g - b` — the number of handles, `1` for a torus, `2` for a two-holed solid — where `c` is `componentCount` and `b` the number of `boundaryLoops`. [API](reference/graphics.md#mesh-topology-kt). |
| `val boundaryLoops: List<BoundaryLoopInfo>` | Every open boundary loop, measured — see [`BoundaryLoopInfo`](reference/graphics.md#mesh-repair-kt-boundaryloopinfo). Largest first. [API](reference/graphics.md#mesh-repair-kt). |
| `val components: List<MeshComponentInfo>` | Each connected piece, measured — see [`MeshComponentInfo`](reference/graphics.md#mesh-repair-kt-meshcomponentinfo). Largest first. [API](reference/graphics.md#mesh-repair-kt). |
| `fun TriMesh.weld(tolerance: Double = 1e-6): TriMesh` | Merge vertices closer together than `tolerance` and renumber the triangles onto the survivors. [API](reference/graphics.md#mesh-topology-kt). |
| `fun TriMesh.defaultWeldTolerance(): Double` | The weld tolerance `openEdges`, `isClosed`, `planarFaces` and `decimate` use unless told otherwise: a millionth of the bounding-box diagonal. [API](reference/graphics.md#mesh-topology-kt). |
| `fun TriMesh.openEdges(tolerance: Double = defaultWeldTolerance()): List<Pair<Int, Int>>` | The edges of the **surface** that only one triangle uses: its holes and open borders. [API](reference/graphics.md#mesh-topology-kt). |
| `fun TriMesh.isClosed(tolerance: Double = defaultWeldTolerance()): Boolean` | True when the surface has no `openEdges`: every edge, once vertices within `tolerance` are welded, has a triangle on both sides. [API](reference/graphics.md#mesh-topology-kt). |
| `fun TriMesh.fixWinding(): TriMesh` | Make the winding consistent across the whole mesh, then make it point **outward**. [API](reference/graphics.md#mesh-topology-kt). |
| `fun TriMesh.removeDegenerateTriangles(areaEpsilon: Double = 1e-14): TriMesh` | Drop triangles with no area — a repeated index, or three collinear corners — and any vertex that leaves unreferenced. [API](reference/graphics.md#mesh-topology-kt). |
| `fun TriMesh.removeUnusedVertices(): TriMesh` | Drop vertices no triangle references, renumbering the rest. [API](reference/graphics.md#mesh-topology-kt). |
| `fun TriMesh.repaired(tolerance: Double = 1e-6): TriMesh` | Weld, drop degenerate triangles, drop unused vertices and fix the winding — the one call to make before trusting a mesh that came from a file, a scanner, or a per-cell generator. [API](reference/graphics.md#mesh-topology-kt). |
| `fun TriMesh.largestComponent(): TriMesh` | The largest connected component, by triangle count — the usual way to throw away the specks a noisy iso-surface leaves around the shape you wanted. [API](reference/graphics.md#mesh-topology-kt). |

</div>

### Generators

Build a starting shape from primitives, profiles or a height field.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `fun boxMesh(sizeX: Number = 1.0, sizeY: Number = 1.0, sizeZ: Number = 1.0): TriMesh` | An axis-aligned box centred on the origin, 8 vertices and 12 triangles — the minimal watertight cube. [API](reference/graphics.md#mesh-generate-kt). |
| `fun cubeMesh(size: Number = 1.0): TriMesh` | A cube: `boxMesh` with all three extents equal to `size`. [API](reference/graphics.md#mesh-generate-kt). |
| `fun planeMesh(nx: Int = 1, ny: Int = 1, width: Number = 1.0, height: Number = 1.0): TriMesh` | A rectangular grid of quads in the `xy` plane at `z = 0`, facing `+z`, with normals and uvs. [API](reference/graphics.md#mesh-generate-kt). |
| `fun uvSphereMesh(segments: Int = 32, rings: Int = 16, radius: Number = 1.0): TriMesh` | A latitude/longitude sphere: two pole vertices and `rings - 1` rows of `segments`. [API](reference/graphics.md#mesh-generate-kt). |
| `fun icosphereMesh(subdivisions: Int = 2, radius: Number = 1.0): TriMesh` | A geodesic sphere: an icosahedron with each triangle split into four `subdivisions` times, every vertex pushed out to `radius`. [API](reference/graphics.md#mesh-generate-kt). |
| `fun torusMesh(majorSegments: Int = 48, minorSegments: Int = 24, majorRadius: Number = 1.0, minorRadius: Number = 0.35): TriMesh` | A torus in the `xz` plane: `majorRadius` out to the centre of the tube, `minorRadius` the tube itself. Watertight, smooth normals, and the family's canonical **genus 1** shape — `χ = 0`, `MeshTopology.genus` `1`. [API](reference/graphics.md#mesh-generate-kt). |
| `fun cylinderMesh(segments: Int = 32, radius: Number = 0.5, height: Number = 1.0, caps: Boolean = true): TriMesh` | A cylinder along `y`, centred on the origin. Watertight with `caps` (`χ = 2`); an open tube without them (`χ = 0`, two boundary loops). [API](reference/graphics.md#mesh-generate-kt). |
| `fun coneMesh(segments: Int = 32, radius: Number = 0.5, height: Number = 1.0, cap: Boolean = true): TriMesh` | A cone along `y` with its apex at `+height/2` and its base at `-height/2`. Watertight with `cap` (`χ = 2`). No normals — the apex is a genuine singularity. [API](reference/graphics.md#mesh-generate-kt). |
| `fun capsuleMesh(segments: Int = 32, rings: Int = 8, radius: Number = 0.4, height: Number = 1.0): TriMesh` | A capsule (cylinder with hemispherical ends) along `y`: total length `height + 2 * radius`. [API](reference/graphics.md#mesh-generate-kt). |
| `fun tetrahedronMesh(radius: Number = 1.0): TriMesh` | A regular tetrahedron with its vertices on a sphere of `radius`. 4 vertices, 4 triangles, `χ = 2`. No normals — every face is a crease. [API](reference/graphics.md#mesh-generate-kt). |
| `fun octahedronMesh(radius: Number = 1.0): TriMesh` | A regular octahedron with its 6 vertices on a sphere of `radius`. 8 triangles, `χ = 2`. [API](reference/graphics.md#mesh-generate-kt). |
| `fun icosahedronMesh(radius: Number = 1.0): TriMesh` | A regular icosahedron with its 12 vertices on a sphere of `radius`. 20 triangles, `χ = 2`. [API](reference/graphics.md#mesh-generate-kt). |
| `fun dodecahedronMesh(radius: Number = 1.0): TriMesh` | A regular dodecahedron with its 20 vertices on a sphere of `radius`, as 12 pentagons fanned from their own centres — 32 vertices, 60 triangles, `χ = 2`. [API](reference/graphics.md#mesh-generate-kt). |
| `fun triangulatePolygon(polygon: List<Vec2>): List<Int>` | Ear-clipping triangulation of a simple (non-self-intersecting) polygon. [API](reference/graphics.md#mesh-generate-kt). |
| `fun polygonMesh(polygon: List<Vec2>): TriMesh` | A flat, triangulated polygon in the `xy` plane at `z = 0`, facing `+z`. Concave polygons are handled (`triangulatePolygon`). A disc: `χ = 1`, one boundary loop. [API](reference/graphics.md#mesh-generate-kt). |
| `fun extrudeMesh(polygon: List<Vec2>, height: Number = 1.0, caps: Boolean = true): TriMesh` | A prism: `polygon` in the `xy` plane swept along `+z` by `height`. [API](reference/graphics.md#mesh-generate-kt). |
| `fun revolveMesh(profile: List<Vec2>, segments: Int = 48, turns: Double = 1.0): TriMesh` | A lathe: a 2D `profile` of `(radius, y)` points swept around the **`y` axis**. [API](reference/graphics.md#mesh-generate-kt). |
| `fun heightfieldMesh(nx: Int = 64, nz: Int = 64, width: Number = 2.0, depth: Number = 2.0, height: (Float, Float) -> Float): TriMesh` | A landscape: a grid in the `xz` plane whose `y` comes from `height`, with computed normals and uvs. [API](reference/graphics.md#mesh-generate-kt). |
| `fun Img.toHeightfieldMesh(scale: Number = 0.25, width: Number = 2.0, depth: Number? = null, step: Int = 1): TriMesh` | A heightfield sampled from an [`Img`](reference/imaging.md#imaging-kt-img) — one grid vertex per pixel by default, with the image's luminance (or its single channel) as `y`. [API](reference/graphics.md#mesh-generate-kt). |

</div>

### Fields / marching cubes

Define a solid by a scalar field and extract its surface with marching cubes.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `ScalarField3D` | A scalar function of x, y and z. Negative values represent the inside when it is used as a signed-distance field; marching cubes extracts an iso-surface from it. |
| `fun boundsOf(a: Vec3, b: Vec3): AxisAlignedBoundingBox3D` | An [`AxisAlignedBoundingBox3D`](reference/math.md#linalg-spatial-kt-axisalignedboundingbox3d) from two corners, sorted so `min <= max` on every axis. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun boundsAround(center: Vec3 = Vec3(0f, 0f, 0f), radius: Number = 1.0): AxisAlignedBoundingBox3D` | A cube of side `2 * radius` centred on `center` — the usual march window for a centred shape. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun bounds(): AxisAlignedBoundingBox3D` | Bounds of the whole hierarchy — the mesh's AABB, for free. [API](reference/graphics.md#mesh-measure-kt). |
| `fun sdfSphere(radius: Number = 1.0, center: Vec3 = Vec3(0f, 0f, 0f)): ScalarField3D` | A sphere of `radius` centred on `center`. Exact signed distance. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfBox(size: Vec3 = Vec3(1f, 1f, 1f), center: Vec3 = Vec3(0f, 0f, 0f)): ScalarField3D` | An axis-aligned box of full extents `size` centred on `center`. Exact signed distance (the standard `length(max(q,0)) + min(max(q.x,q.y,q.z),0)` form, correct outside *and* inside). [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfRoundBox(size: Vec3 = Vec3(1f, 1f, 1f), radius: Number = 0.1, center: Vec3 = Vec3(0f, 0f, 0f)): ScalarField3D` | A box with its edges and corners rounded off by `radius` — `sdfBox` shrunk then offset. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfTorus(majorRadius: Number = 1.0, minorRadius: Number = 0.3, center: Vec3 = Vec3(0f, 0f, 0f)): ScalarField3D` | A torus in the `xz` plane: `majorRadius` to the tube centre, `minorRadius` the tube. Exact. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfPlane(normal: Vec3 = Vec3(0f, 1f, 0f), offset: Number = 0.0): ScalarField3D` | A half-space: the signed distance to the plane through `normal * offset` with that `normal`. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfCylinder(radius: Number = 0.5, height: Number = 1.0, center: Vec3 = Vec3(0f, 0f, 0f)): ScalarField3D` | A finite cylinder along `y`: `radius` across, `height` tall, centred on `center`. Exact. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfCapsule(a: Vec3, b: Vec3, radius: Number = 0.25): ScalarField3D` | A capsule: the `radius`-thick tube around the segment from `a` to `b`. Exact. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfGyroid(scale: Number = 3.0, thickness: Number = 0.2): ScalarField3D` | The gyroid, `sin x cos y + sin y cos z + sin z cos x`, thresholded to a sheet of `thickness`. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfMetaballs(centers: List<Vec3>, radius: Number = 0.5, iso: Number = 1.0): ScalarField3D` | A sum of smooth radial blobs — the classic metaball field, `iso` at the surface. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfUnion(vararg fields: ScalarField3D): ScalarField3D` | Everything inside any of `fields` — pointwise `min`. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfIntersect(vararg fields: ScalarField3D): ScalarField3D` | Everything inside all of `fields` — pointwise `max`. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfSubtract(a: ScalarField3D, b: ScalarField3D): ScalarField3D` | `a` with `b` drilled out of it — `max(a, -b)`. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfInvert(f: ScalarField3D): ScalarField3D` | Inside and outside swapped. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfSmoothUnion(a: ScalarField3D, b: ScalarField3D, k: Number = 0.2): ScalarField3D` | A union with a fillet of radius roughly `k` where the two surfaces meet — the polynomial smooth minimum, the operator that makes SDF modelling feel like clay rather than CSG. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfSmoothIntersect(a: ScalarField3D, b: ScalarField3D, k: Number = 0.2): ScalarField3D` | `sdfSmoothUnion`'s counterpart for intersection: a filleted `max`. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfSmoothSubtract(a: ScalarField3D, b: ScalarField3D, k: Number = 0.2): ScalarField3D` | `sdfSubtract` with a fillet, for a drilled hole whose rim is not a knife edge. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun sdfExpUnion(fields: List<ScalarField3D>, k: Number = 8.0): ScalarField3D` | The exponential smooth minimum — smoother than `sdfSmoothUnion` and, unlike it, associative, so blending many shapes at once gives the same answer whatever order you fold them in. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun ScalarField3D.shell(thickness: Number = 0.05): ScalarField3D` | A hollow shell of wall thickness `2 * thickness` around this field's surface. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun ScalarField3D.rounded(radius: Number = 0.05): ScalarField3D` | This shape grown outward by `radius`, which rounds off every convex edge it has. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun ScalarField3D.translated(offset: Vec3): ScalarField3D` | This field moved by `offset`. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun ScalarField3D.scaled(factor: Number): ScalarField3D` | This field uniformly scaled about the origin. Distances are rescaled too, so it stays an SDF. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun ScalarField3D.rotated(q: Quat): ScalarField3D` | This field rotated by `q`. Rigid, so it stays an SDF. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun ScalarField3D.repeated(period: Vec3): ScalarField3D` | This shape tiled infinitely on a lattice of `period` — one primitive, unlimited copies, at no extra cost per copy. Zero on an axis leaves that axis untiled. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun ScalarField3D.twisted(turnsPerUnit: Number = 0.25): ScalarField3D` | This shape twisted about `y` by `turnsPerUnit` full turns per unit of height. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun ScalarField3D.displaced(amplitude: Number = 0.05, frequency: Number = 6.0): ScalarField3D` | This shape's surface pushed in and out by a sine lattice of amplitude `amplitude` and spatial `frequency` — the cheapest interesting texture, and no longer a true distance function (which the marcher does not mind). [API](reference/graphics.md#mesh-sdf-kt). |
| `fun ScalarField3D.gradient(p: Vec3, h: Number = 1e-3): Vec3` | Central-difference gradient of this field at `p`, step `h`. Six evaluations. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun ScalarField3D.normalAt(p: Vec3, h: Number = 1e-3): Vec3` | The unit outward normal of this field's iso-surface at `p` — `gradient`, normalised. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun marchingCubes(field: ScalarField3D, bounds: AxisAlignedBoundingBox3D, nx: Int, ny: Int, nz: Int, iso: Double = 0.0, positiveOutside: Boolean = true, vertexNormals: Boolean = true): TriMesh` | `marchingCubes` with the cell count given per axis, when the shape wants an anisotropic grid. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun ScalarField3D.march(bounds: AxisAlignedBoundingBox3D = boundsAround(), resolution: Int = 48, iso: Double = 0.0, positiveOutside: Boolean = true): TriMesh` | `marchingCubes` as a method on the field, for `sdfSphere(1.0).march(...)`-style chains. [API](reference/graphics.md#mesh-sdf-kt). |
| `fun Img.asHeightSdf(scale: Number = 0.25, bounds: AxisAlignedBoundingBox3D = boundsAround()): ScalarField3D` | The image as a 3D height field: the image's value at `(x, z)` minus `y`, the same for every `y`. Marching it gives the same surface `Img.toHeightfieldMesh` builds directly, which is a useful cross-check and occasionally a useful modelling primitive (you can subtract a heightfield from a solid). [API](reference/graphics.md#mesh-sdf-kt). |

</div>

### Processing

Change surface normals, density or smoothness.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `fun MeshTopology.cotangentWeights(): DoubleArray` | One cotangent weight per edge, `(cot α + cot β)/2`, indexed like `edges`; a boundary edge keeps its single `cot α / 2`. [API](reference/graphics.md#mesh-laplacian-kt--cotangentweights). |
| `fun TriMesh.barycentricVertexAreas(): DoubleArray` | The lumped mass: each vertex gets a third of the area of every triangle it touches. [API](reference/graphics.md#mesh-laplacian-kt--barycentricvertexareas). |
| `fun MeshTopology.cotangentLaplacianMatrix(...)` | `massScale·M + lScale·L` as a sparse matrix, the operator smoothing, geodesics, curvature and the spectral basis share. [API](reference/graphics.md#mesh-laplacian-kt--cotangentlaplacianmatrix). |
| `fun TriMesh.withVertexNormals(areaWeighted: Boolean = true): TriMesh` | Per-vertex normals from the incident triangles, each weighted by its area. [API](reference/graphics.md#mesh-process-kt). |
| `fun TriMesh.flatShaded(): TriMesh` | One normal per **triangle**: every triangle gets its own three vertices, so every edge is hard. [API](reference/graphics.md#mesh-process-kt). |
| `fun TriMesh.shadedNormals(creaseAngleDegrees: Double = 35.0): TriMesh` | Crease-aware normals: smooth across edges where the two faces are within `creaseAngleDegrees` of each other, hard where they are not. [API](reference/graphics.md#mesh-process-kt). |
| `fun TriMesh.loopSubdivide(times: Int = 1): TriMesh` | Loop subdivision, `times` rounds: every triangle becomes four, and every old vertex moves toward the average of its neighbours by the Loop weights. [API](reference/graphics.md#mesh-process-kt). |
| `fun TriMesh.laplacianSmooth(iterations: Int = 1, lambda: Double = 0.5, cotangent: Boolean = false, preserveBoundary: Boolean = true): TriMesh` | Laplacian smoothing: each vertex moved `lambda` of the way toward the weighted average of its neighbours, `iterations` times. [API](reference/graphics.md#mesh-process-kt). |
| `fun TriMesh.taubinSmooth(iterations: Int = 10, lambda: Double = 0.5, mu: Double = -0.53, cotangent: Boolean = false, preserveBoundary: Boolean = true): TriMesh` | Taubin λ/μ smoothing: a shrinking pass at `+λ` followed by an inflating pass at `-μ`, `iterations` times. [API](reference/graphics.md#mesh-process-kt). |
| `fun TriMesh.decimate(targetTriangles: Int, maxError: Double? = null, weldTolerance: Double = defaultWeldTolerance()): TriMesh` | Simplify towards `targetTriangles` by quadric-error-metric edge collapse, without increasing the number of open edges. [API](reference/graphics.md#mesh-process-kt). |
| `fun TriMesh.remesh(spacing: Double, iterations: Int = 10, creaseAngleDegrees: Double = 35.0, weldTolerance: Double = defaultWeldTolerance()): TriMesh` | The same surface with near-equilateral triangles about `spacing` on a side; `spacing` may also be a function of position. [API](reference/graphics.md#mesh-remesh-kt). |
| `fun TriMesh.curvatureSpacing(hMin: Double, hMax: Double, sharpness: Double = 4.0, slope: Double = 0.3, creaseAngleDegrees: Double = 35.0): (Vec3) -> Double` | A spacing that shrinks where the mesh bends, for `remesh` and `SurfacePoints`. [API](reference/graphics.md#mesh-surface-kt). |
| `fun TriMesh.quality(): MeshQuality` | Measure this mesh's triangle shapes — see [`MeshQuality`](reference/graphics.md#mesh-process-kt-meshquality). [API](reference/graphics.md#mesh-process-kt). |
| `MeshQuality` | How well-shaped a mesh's triangles are — the number to look at before and after a remesh, a decimation or a marching pass. [API](reference/graphics.md#mesh-process-kt). |

</div>

### Measure / query

Measure a surface or query where points and rays meet it.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `fun TriMesh.surfaceArea(): Double` | Total area of every triangle, in double precision. [API](reference/graphics.md#mesh-measure-kt). |
| `fun TriMesh.signedVolume(): Double` | Volume enclosed, as the signed sum of the tetrahedra from the origin to each triangle. [API](reference/graphics.md#mesh-measure-kt). |
| `fun TriMesh.volume(): Double` | `signedVolume`'s magnitude — the volume whichever way the mesh is wound. [API](reference/graphics.md#mesh-measure-kt). |
| `fun TriMesh.centroid(): Vec3` | The **area-weighted centroid of the surface** — where a hollow shell of this shape would balance. [API](reference/graphics.md#mesh-measure-kt). |
| `fun TriMesh.solidCentroid(): Vec3` | The centre of mass of the **enclosed solid**, assuming uniform density — the volume-weighted sum of the same tetrahedra `signedVolume` uses. [API](reference/graphics.md#mesh-measure-kt). |
| `fun TriMesh.mixedVertexAreas(): DoubleArray` | Per-vertex **mixed Voronoi area** — the area each vertex "owns", the denominator both curvatures need. [API](reference/graphics.md#mesh-measure-kt). |
| `fun TriMesh.gaussianCurvature(): DoubleArray` | Discrete Gaussian curvature per vertex: the angle deficit \( 2\pi - \sum\theta \) divided by the vertex's mixed area. [API](reference/graphics.md#mesh-measure-kt). |
| `fun TriMesh.meanCurvature(): DoubleArray` | Discrete mean curvature per vertex, signed against the surface normal: half the magnitude of the cotangent Laplacian, divided by the mixed area. [API](reference/graphics.md#mesh-measure-kt). |
| `PlanarFace` | One flat face of a mesh — a connected run of triangles facing the same way — and how far its vertices stray from the plane they share. [API](reference/graphics.md#mesh-measure-kt). |
| `fun TriMesh.planarFaces(angleDegrees: Double = 1.0, weldTolerance: Double = defaultWeldTolerance()): List<PlanarFace>` | The mesh's faces in the CAD sense — connected groups of triangles that face the same way — each with the distance its vertices lie out of its plane. [API](reference/graphics.md#mesh-measure-kt). |
| `MeshBvh` | A bounding-volume hierarchy over a mesh's triangles: build once, query many times. [API](reference/graphics.md#mesh-measure-kt). |
| `fun TriMesh.bvh(leafSize: Int = 8): MeshBvh` | Build a [`MeshBvh`](reference/graphics.md#mesh-measure-kt-meshbvh) over this mesh. Hold on to it — building is the expensive part. [API](reference/graphics.md#mesh-measure-kt). |
| `fun TriMesh.raycast(origin: Vec3, direction: Vec3): RayHit?` | One-shot ray query. Builds a BVH, so use `bvh` directly for more than a handful of rays. [API](reference/graphics.md#mesh-measure-kt). |
| `fun raycastAll(origin: Vec3, direction: Vec3, maxDistance: Double = Double.MAX_VALUE): List<RayHit>` | Every triangle the ray meets, nearest first — what a "cut this solid with a line" query wants. [API](reference/graphics.md#mesh-measure-kt). |
| `fun closestPoint(query: Vec3): SurfacePoint?` | The nearest point of the mesh's surface to `query`, or `null` for an empty mesh. [API](reference/graphics.md#mesh-measure-kt). |
| `fun contains(query: Vec3): Boolean` | Is `query` inside the mesh? [API](reference/graphics.md#mesh-measure-kt). |
| `fun signedDistance(query: Vec3): Double` | Distance to the surface, negative inside — the mesh as a [`ScalarField3D`](reference/graphics.md#mesh-sdf-kt-scalarfield3d). [API](reference/graphics.md#mesh-measure-kt). |
| `fun asSdf(): ScalarField3D` | This mesh as a signed-distance [`ScalarField3D`](reference/graphics.md#mesh-sdf-kt-scalarfield3d), for composing with the `sdf…` combinators. [API](reference/graphics.md#mesh-measure-kt). |
| `RayHit` | What a ray hit: the triangle, the distance along the ray, and the point and normal there. [API](reference/graphics.md#mesh-measure-kt). |
| `SurfacePoint` | The nearest point on a mesh to a query point. [API](reference/graphics.md#mesh-measure-kt). |
| `fun convexHullMesh(points: List<Vec3>, tolerance: Double = 1e-7): TriMesh` | The convex hull of a point cloud, as a [`TriMesh`](reference/graphics.md#mesh-kt-trimesh) — incremental construction, no dependencies. [API](reference/graphics.md#mesh-measure-kt). |
| `fun TriMesh.convexHull(): TriMesh` | The convex hull of this mesh's own vertices — see `convexHullMesh`. [API](reference/graphics.md#mesh-measure-kt). |
| `fun TriMesh.deviationFrom(other: TriMesh): Double` | How far apart two meshes are, sampled: the largest distance from a vertex of `other` to the surface of this mesh (a one-sided, vertex-sampled Hausdorff distance). [API](reference/graphics.md#mesh-measure-kt). |
| `fun maxDeviation(a: TriMesh, b: TriMesh): Double` | The larger of the two one-sided `deviationFrom` distances — symmetric, still vertex-sampled. [API](reference/graphics.md#mesh-measure-kt). |
| `fun TriMesh.isContainedIn(hullCandidate: TriMesh, tolerance: Double = 1e-4): Boolean` | The solid angle-free, purely combinatorial check that this mesh's vertices all lie on or inside `hullCandidate` — used by the convex-hull tests, and occasionally useful on its own. [API](reference/graphics.md#mesh-measure-kt). |
| `fun TriMesh.samplePoints(count: Int, seed: Long = 1L): List<Vec3>` | Uniform-ish points on this mesh's surface, chosen by area so a finely triangulated region is not over-sampled — the sampler a Monte-Carlo volume check or a point-cloud export wants. [API](reference/graphics.md#mesh-measure-kt). |
| `fun angleBetweenDegrees(a: Vec3, b: Vec3): Double` | The angle between two vectors in degrees, `0..180`, or `0` if either has no length. [API](reference/graphics.md#mesh-measure-kt). |

</div>

### I/O

Read or write mesh files. OBJ and STL use the direct helpers; the broader loader also accepts PLY and scene formats such as glTF.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `fun TriMesh.toObj(name: String = "mesh", decimals: Int = 6): String` | This mesh as Wavefront OBJ text: `v` positions, then `vn` normals and `vt` uvs if present, then `f` faces with 1-based indices. [API](reference/graphics.md#mesh-io-kt). |
| `fun objToTriMesh(text: String): TriMesh` | Parse Wavefront OBJ text into a [`TriMesh`](reference/graphics.md#mesh-kt-trimesh). [API](reference/graphics.md#mesh-io-kt). |
| `fun TriMesh.saveObj(file: File, name: String = file.nameWithoutExtension)` | Write this mesh to `file` as OBJ. Creates parent directories. [API](reference/graphics.md#mesh-io-kt). |
| `fun triMeshFromObj(file: File): TriMesh` | Read an OBJ file — see `objToTriMesh` for what survives. [API](reference/graphics.md#mesh-io-kt). |
| `fun TriMesh.toStlAscii(name: String = "mesh"): String` | This mesh as ASCII STL. One `facet` per triangle with its face normal, no vertex sharing (the format has none). [API](reference/graphics.md#mesh-io-kt). |
| `fun TriMesh.toStlBinary(header: String = "Field afield.stdlib mesh_io.kt"): ByteArray` | This mesh as binary STL: an 80-byte header, the triangle count, then 50 bytes per triangle (little-endian float normal, three float positions, a zero attribute short). [API](reference/graphics.md#mesh-io-kt). |
| `fun stlToTriMesh(bytes: ByteArray): TriMesh` | Parse STL, ASCII or binary — the format is sniffed, not declared. [API](reference/graphics.md#mesh-io-kt). |
| `fun TriMesh.saveStl(file: File)` | Write binary STL to `file`. Creates parent directories. [API](reference/graphics.md#mesh-io-kt). |
| `fun meshFromFile(path: String): TriMesh` | Load a mesh from a path, choosing the reader by extension (`.obj`, `.stl`). [API](reference/graphics.md#mesh-io-kt). |
| `meshFromAnyFile(path)` | Loads OBJ, STL, PLY or an Assimp-supported scene into a CPU `TriMesh`. Scene parts are baked through their transforms; unreadable paths throw instead of returning an empty mesh. |

</div>

### Field integration

Convert a mesh for display, renderer upload or further Field drawing.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Entry point | Behavior |
| --- | --- |
| `MeshLines` | Which lines `TriMesh.toFLines` should produce. [API](reference/graphics.md#mesh-field-kt). |
| `fun TriMesh.toFLines(mode: MeshLines = MeshLines.EDGES, creaseAngleDegrees: Double = 25.0, normalLength: Double = 0.03): List<FLine>` | This mesh as drawable `FLine`s — the fastest way to see a mesh in a Field document without involving a renderer. [API](reference/graphics.md#mesh-field-kt). |
| `fun tubeMesh(path: List<Vec3>, radius: Number = 0.1, sides: Int = 12, closed: Boolean = false, caps: Boolean = true): TriMesh` | A round tube swept along a 3D polyline — the mesh you want for a drawn stroke, a trajectory or a graph edge in 3D. [API](reference/graphics.md#mesh-generate-kt). |
| `fun VoronoiCell3.toTriMesh(shrink: Double = 1.0, fanFromCentroid: Boolean = true, healToConvexHull: Boolean = true): TriMesh` | One 3D Voronoi cell's polygonal faces, triangulated into a closed [`TriMesh`](reference/graphics.md#mesh-kt-trimesh). [API](reference/graphics.md#mesh-field-kt). |
| `fun VoronoiLattice.toTriMesh(shrink: Double = 0.92, boundedOnly: Boolean = false): TriMesh` | Every cell of a 3D Voronoi lattice as one [`TriMesh`](reference/graphics.md#mesh-kt-trimesh), one connected component per cell. [API](reference/graphics.md#mesh-field-kt). |
| `fun TriMesh.toCapturedMesh(label: String = "TriMesh", creaseAngleDegrees: Double = 35.0): VisionGeometryPreview.CapturedMesh` | Pack this mesh into the 16-float-per-vertex layout `VisionGeometryPreview`'s rasterizer consumes, so the whole shaded / depth-buffered / wireframed renderer applies to a [`TriMesh`](reference/graphics.md#mesh-kt-trimesh) for free. [API](reference/graphics.md#mesh-field-kt). |
| `fun TriMesh.coloredByScalar(values: DoubleArray, colormap: String = "viridis", low: Double? = null, high: Double? = null, percentile: Double = 0.02): TriMesh` | Per-vertex colours from a per-vertex scalar, through the same [`afield.graphics.color.Colormaps`](reference/graphics.md#colormaps-kt-colormaps) tables RectSL's charts and `Img.colormap` use — so a curvature field, a distance field and a bar chart in the same document are coloured by one source of truth. [API](reference/graphics.md#mesh-field-kt). |
| `MeshView` | How to draw a [`TriMesh`](reference/graphics.md#mesh-kt-trimesh) in a preview: where the camera stands and what the frame looks like. [API](reference/graphics.md#mesh-field-kt). |
| `fun TriMesh.renderPng(view: MeshView = MeshView(), caption: String? = null, title: String? = null): ByteArray` | This mesh rasterised to PNG bytes: perspective, z-buffer, two-light lambert shading over the per-vertex colours, and a depth-tested wireframe. [API](reference/graphics.md#mesh-field-kt). |
| `fun TriMesh.renderPixels(view: MeshView = MeshView()): VisionGeometryPreview.Raster` | This mesh's raster as ARGB ints plus its size — for compositing several meshes into one figure. [API](reference/graphics.md#mesh-field-kt). |
| `fun TriMesh.toFigureHtml(view: MeshView = MeshView(), caption: String? = null, title: String? = null): String` | A complete `<figure>` — this mesh rendered as an inline PNG plus its measurements as a caption — for `display(…)` in a box output or for the value visualizer. [API](reference/graphics.md#mesh-field-kt). |
| `fun Box.showMesh(mesh: TriMesh, channel: String = "main", view: MeshView = MeshView(), caption: String? = null, title: String? = null, renderer: MeshRenderer = MeshRenderer.GPU, height: Int = 430)` | Push a rendered view of `mesh` to one of this box's output channels, with its measurements as a caption. [API](reference/graphics.md#mesh-field-kt). |
| `fun Box.showMeshGrid(vararg panels: Pair<String, TriMesh>, channel: String = "main", columns: Int = 2, cellWidth: Int = 380, view: MeshView = MeshView(), renderer: MeshRenderer = MeshRenderer.GPU)` | Several meshes side by side, each rendered and captioned — the fastest way to see a whole pipeline (generated / subdivided / smoothed / decimated) side by side. [API](reference/graphics.md#mesh-field-kt). |
| `fun Box.showMeshTurntable(mesh: TriMesh, channel: String = "main", views: List<MeshView> = MeshView.turntable(4), cellWidth: Int = 260, title: String? = null, renderer: MeshRenderer = MeshRenderer.GPU)` | A turntable contact sheet of one mesh: the same shape from `views`, laid out in a row. [API](reference/graphics.md#mesh-field-kt). |
| `fun TriMesh.summary(): String` | A one-line factual summary of a mesh: counts, extent, topology and volume — the thing to `print` when you want the numbers rather than the picture. [API](reference/graphics.md#mesh-field-kt). |
| `fun TriMesh.longestEdge(): Double` | Longest edge in the mesh — a useful scale for choosing a weld tolerance or a march resolution. [API](reference/graphics.md#mesh-field-kt). |
| `fun TriMesh.meanEdgeLength(): Double` | Mean edge length over the mesh's unique edges. [API](reference/graphics.md#mesh-field-kt). |
| `fun TriMesh.normalized(size: Number = 1.0): TriMesh` | This mesh recentred on its own bounding box and scaled so its longest axis is `size`. [API](reference/graphics.md#mesh-field-kt). |

</div>


</div>

Source:
`src/jvmMain/kotlin/afield/geometry/mesh/mesh.kt`,
`src/jvmMain/kotlin/afield/geometry/mesh/mesh_topology.kt`,
`src/jvmMain/kotlin/afield/geometry/mesh/mesh_generate.kt`,
`src/jvmMain/kotlin/afield/geometry/mesh/mesh_sdf.kt`,
`src/jvmMain/kotlin/afield/geometry/mesh/mesh_process.kt`,
`src/jvmMain/kotlin/afield/geometry/mesh/mesh_measure.kt`,
`src/jvmMain/kotlin/afield/geometry/mesh/mesh_io.kt`,
`src/jvmMain/kotlin/afield/geometry/mesh/mesh_field.kt`.
Developer notes, including the measurements behind the Voronoi fix:
`dev_docs/MESH_GEOMETRY.md`.

Reading a mesh *in* from PLY, glTF or GLB: [Geometry from disk](geometry_from_disk.md), over
`afield/graphics/scene/MeshFromDisk.kt`.

Build a scene with meshes, lines and points using [`three { … }`](three_output.md#your-first-three-scene). Use [geometry review](geometry_review.md) to select a visible feature and return its coordinates, note and images to Field.

## See also

For volume meshes, use [TetGen](tetgen.md) to fill a closed surface with tetrahedra.
[A photograph, closed and mounted](chain_photo_to_solid.md) starts with a depth estimate and
builds the closed mesh from it.
[Teichmüller maps](explainer_teichmuller.md) maps planar triangle meshes onto each other with the
least distortion.
