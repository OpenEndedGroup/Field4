# Plane maps (`afield.geometry.path.PlaneMap`)

The user sections are [Bending a line](../public/docs/fline_examples.md#bending-a-line-through) and
[Pictures through any map](../public/docs/imaging_examples.md#pictures-through-any-map). This note is for whoever changes the code.

A `PlaneMap` pushes a position and a derivative, and may pull a position back. `FLine.through` evaluates the original curve,
pushes it, and halves intervals until Hermite cubics follow the image. Marbling's maps, `Affine2D`, `Homography`, `LpFanMap`,
`DensityTransport`, `MeshMap` (with `QuasiConformalMap`, which extends it),
`planeMap { }` and `complexMap { }` are the instances.

- **`Bending` decides how hard to look.** `AFFINE` moves stored points and is exact. `PROJECTIVE` keeps a `LineTo` a `LineTo`. `HINTED` maps
  call `MapPoint.detail`, so a piece is tested at its middle only. `UNKNOWN` maps are also tested at unevenly spaced places, about 16 along a
  whole line: a ripple whose period divides the line looks straight at every even subdivision. A map that says
  `HINTED` and gives no hint is silently wrong; `aRippleTooFineToMeetByChanceIsStillFound` shows it.
- **Breaks.** Two points are never joined when their `MapPoint.sheet` differs (a homography sets it from the sign of w), when one is not finite or is more
  than 1000 image sizes away, or when they are still apart after halving to 1e-9 of the segment (a branch cut). Halving
  towards a break leaves a trail of tiny pieces, which are merged again.
- **Both sides of a homography's horizon are kept.** A homography is only defined up to scale, sign included, so there is no
  "behind the camera", and `warpPerspective` shows both sides as well.
- **A closed shape cut by a break comes back as open pieces.** At a horizon their loose ends are so far away that filling
  them is right near the middle of the image, unless the shape crosses the horizon more than twice. At a branch cut the loose
  ends are close by, and the fill can be wrong everywhere: a disc around 0 through `ln` is one curve from −π to π with both
  ends at the same x, so its fill has almost no area.
- **Derivatives of plain functions are central differences**, in doubles for `complexMap` and with a wider step for `planeMap`, whose
  `Vec2`s are floats. Beside a cut one neighbour lands far away, and the difference is then taken on the other side alone.
- **The default tolerance is a 4000th of the image's size**, measured between the tenth and ninetieth percentiles so that a pole does not
  set it. `marbled` keeps its own 0.05 units.
- **One pixel loop.** `averagedPixels` in `imaging_geometry.kt` serves `warpPerspective`, `Img.through` and `MarblingBath.raster`. `warpPerspective`
  is bit for bit what it was (`warpPerspectiveIsBitForBitWhatItWas` keeps the old loop beside it).
- **`MeshMap` finds the triangle and uses its affine map**, both ways, through a grid of squares that list their triangles. A carried line
  should bend at each triangle edge it crosses. `through` does not cut it there; it halves towards the bend until the cubics are within the
  tolerance, which took 32 nodes for a line over 20 cells at 1e-3. The map says how sharp the bends are, so a smooth map costs fewer. The grid of the unmoved
  mesh is kept on the `PlanarMesh`, so a new `MeshMap` for each frame builds only the other one. Its `reversed()` has the triangle's own slope; one from
  differences would reach into the next triangle.
- **`DensityTransport` is an instance**, with `partWay(t)`. See [density_transport.md](geometry/density_transport.md#as-a-plane-map).

## Ink

`FLine.inkThrough(map, width)` gives a filled outline whose width at each place is `width` over the stretch along the line there, so each bit of the line
keeps its area. The reason is arithmetic. Lines a gap `g` apart in a direction `e`, carried by a map with derivative `J`, have
`|Je| / (g det J)` of length in each unit of area. At one width the tone is therefore `|Je| / det J`, which is not the picture's `1 / det J`; at the width
`w / |Je|` it is `w / (g det J)`. A filled shape has no tone at all: its share of the paper is the same before and after.

Measured on `1 + 0.9 sin(x / 9) sin(y / 11)`, 64 × 64, over 4 × 4 pixel cells (`DensityTransportTest`):

| lines | rms error in tone |
| --- | --- |
| 256 lines of one width | 29.4 % |
| the same, width over stretch | 1.3 % |
| 80 `inkThrough` outlines, gap 0.8, width 0.3, filled and counted | 4.7 % a cell, 0.05 % over the whole page |

Each edge of the pen is traced as a curve of its own by the same `trace`, with a derivative taken by differences along the line. The two edges break in the same
places because they are one line until the width is added, and are paired in order.

In a shader the same rule is one line. After `<map>_pull(p, d)` the paper gathered into a pixel is `det d` over what it was, and that times `width / gap` is the
share of the pixel under a line, whichever way the line runs.

## Old methods against `through`

Worst distance from the true image to the drawn curve, over at least 400 points a segment, as a fraction of the drawing's size.
`PlaneMapTest.theImageFollowsTheTrueCurveWhereOldMethodsStrayed` prints this table.

| case | old error | old nodes | new error | new nodes |
| --- | --- | --- | --- | --- |
| `transform`, one long line, ripple | 6.9e-02 | 2 | 5.9e-05 | 17 |
| `transform`, circle, ripple | 1.1e-01 | 6 | 1.0e-04 | 49 |
| `transform`, circle, homography | 2.8e-03 | 6 | 5.9e-05 | 18 |
| `transform`, one line, z squared | 1.0e+00 | 2 | 3.6e-08 | 2 |
| `LpFanMap.warp`, one straight spiral arm (16 chords) | 1.3e-02 | 17 | 6.1e-05 | 34 |
| `LpFanMap.warp`, one ring (16 chords) | 9.7e-04 | 17 | 1.2e-04 | 69 |
| `LpFanMap.warp`, a wave of 240 segments | 3.1e-07 | 3841 | 8.0e-07 | 241 |

## In a shader

`afield.graphics.closures`: `ShaderMap.kt` (`mapHere`, the include), `ClosureMaps.kt` (`gpuMap`, `gpuComplexMap`), `ClosureSlopes.kt` (derivatives).
The user section is [The same map in a shader](../public/docs/imaging_examples.md#the-same-map-in-a-shader).

A map is written out as records in one storage buffer, `kind, where the next step starts, numbers…`, in the order a pixel meets them, and the include
is a loop over the records with one function for each kind. All the built-in kinds are always compiled, so moving a number, adding a step or
taking one away costs no compile. A new *closure* costs one, because its text is GLSL that did not exist before.

- **A closure's derivative is made from its record, not from differences.** `SlopedShape` parses the lines the tracer wrote and differentiates each. The same
  slopes run in doubles for `FLine.through` and as GLSL for `textureGrad`. A closure that is more than straight-line arithmetic falls back to differences.
- **`d` starts from `dFdx` of the untouched place.** Taking `dFdx` after the map gives a seam wherever the map jumps, because the two pixels are on different sides.
- **"Nothing there" is asked of the bits.** A compiler may assume NaN never happens and fold `isnan` away.
- **A stylus is hundreds of swirls**, so it is written with boxes around it and around every eight of its swirls, and a pixel outside a box goes to the step after it.
- **A `DensityTransport` brings a grid**, two floats a pixel. Grids lie between the buffer's first four numbers and the steps, so adding a step does not move
  them. Each image in flight remembers which grids it holds and in what order, and they are written again only when that list changes or the
  buffer grows. `ShaderMap.gridWrites` counts it: 6 in 1,623 frames of `lines_into_pictures.yaml`, which is three images and two pictures. Without this, each frame would
  write 354,000 floats for a 384 × 452 picture.
- **The grid holds steps between coefficients, not coefficients.** The potential is as large as travel times size, and in 32-bit floats its second
  differences would be mostly rounding. First differences are as small as the travel. Then a gradient is a quadratic B-spline of them.
- **A `MeshMap` brings three blocks of numbers**: its triangles, the unmoved corners with their grid of squares, and the moved corners with theirs. The shader looks up the
  square a pixel is in and tries the triangles listed there. Only the third block changes when the mesh moves. Blocks that can change size lie after those that
  cannot, and each image is given only the blocks it does not hold at the same place already. With 1,740 vertices moving in every frame, `gridWrites` counted 951 in 939 frames:
  one block a frame, and the others only at the start.
- **Corners are shared, not written out for each triangle.** Two triangles then agree exactly about the edge between them, so rounding leaves no gaps. A pixel that rounding
  puts outside both goes to the one it is least outside of, and how far that may be is worked out from the size of the coordinates. The first listed triangle wins, in Kotlin as well, so both
  choose the same one where a mesh is folded.
- **A pixel tries at most 4096 triangles**, so a bad buffer cannot hang the GPU here either. The squares cover the box around the moved corners, so one corner
  thrown far away makes every square large and every pixel slow.
- **The loop always moves on.** The next step is at least the record's own length further, so a bad buffer cannot hang the GPU.
- **Lines and pixels agree only if the lines are carried in the same frame.** A render runs before the boxes' own `loop { }`s, so carry them in
  `renderer.geometryProducers`, as "the drawing" in `plane_maps_gpu.yaml` does.
- **The box that calls `mapHere` has to be above the one with the shader.** A box's shaders compile before its code runs, so with both in one box the first launch fails.
- **A box can be compiled before its map exists.** `checkBoxCodeCompiles` compiles without running anything, so `maps/<name>` is not there and the shader's
  push constants, which are where `sheet.view` comes from, would go undeclared. For those declarations only, the shader is read again with a map of no steps
  in its place (`compileForDeclarations`). The missing map is still reported as an error, and nothing draws with the stand-in.
- **`RecordBuffer.kt` is what `ShaderMap` and `ClosureScene` share**: the buffer for each image in flight, how it grows, what each image holds already, and which
  shaders have been given which closures.
- **Left out:** `planeMap { }` and `complexMap { }`, which are Kotlin nobody can look into, and `LpFanMap` forwards, which is a Newton search. All of them say so.

### How far float32 is from double

`PlaneMapGpuSmoke` pulls 65,536 points through each map on the GPU and compares them with Kotlin's doubles. "ulps" is the distance in units of
float32's spacing at the size of the numbers, times how much the map stretches there; "distance" is a fraction of the sheet, where the stretch is below 10. Measured on an M1 Max with KosmicKrisp; the GPU
and Kotlin agreed at every point about whether anything lands there, except for one point in 65,536 with "a mesh" and one with "a mesh, folded".

| map | steps | worst ulps | worst distance |
| --- | --- | --- | --- |
| affine | 1 | 1.4 | 9.9e-08 |
| homography | 1 | 1.9 | 8.6e-07 |
| drop | 1 | 2.0 | 1.2e-07 |
| comb | 1 | 1.8 | 5.9e-07 |
| wavy comb | 3 | 1.6 | 5.5e-07 |
| swirl | 1 | 3.6 | 2.2e-07 |
| ring tine | 1 | 3.5 | 2.1e-07 |
| stylus | 228 | 11.2 | 2.0e-06 |
| `gpuMap`, a ripple | 1 | 1.1 | 6.8e-08 |
| `gpuComplexMap`, z * z | 1 | 8.1 | 7.2e-07 |
| Droste | 1 | 20.6 | 2.1e-06 |
| `LpFanMap`, backwards | 1 | 4.9 | 1.1e-06 |
| a photograph, 384 × 452 | 1 | 2.2 | 4.9e-07 |
| the same, half-way | 1 | 3.5 | 3.5e-07 |
| the same, reversed | 1 | 3.5 | 1.4e-06 |
| comb, a small picture, homography | 3 | 5.4 | 1.5e-06 |
| comb, swirl, homography | 3 | 4.2 | 2.5e-06 |
| a bath | 64 | 23.0 | 4.7e-06 |
| a mesh | 1 | 2.0 | 1.3e-07 |
| the same, reversed | 1 | 2.5 | 1.5e-07 |
| a mesh, folded | 1 | 1.4 | 8.5e-08 |
| comb, a mesh, a table | 3 | 2.9 | 1.4e-06 |
| a bent sheet, 4,578 triangles | 1 | 2.7 | 1.6e-07 |
| the same, reversed | 1 | 2.7 | 1.6e-07 |
| a Teichmüller map, 7,200 triangles | 1 | 1.9 | 1.2e-07 |
| the same, reversed | 1 | 2.1 | 1.3e-07 |
| a mesh, 80,000 triangles | 1 | 2.1 | 1.4e-07 |
| a mesh in a buffer that held other maps first | 3 | 5.0 | 3.7e-07 |

A step costs an ulp or two, and later steps stretch the error of earlier ones, which is why it is counted against the stretch. On a sheet 1000 pixels across the bath's
worst is 0.005 of a pixel. Where a map stretches without limit, at the rim of a drop or the middle of a Droste picture, the distance does too.

### What it costs

One picture of the Vermeer, 1088 × 1280, through a list of combs, swirls and ring tines that all reach every pixel. `Img.through` takes four samples a pixel
and the shader one with `textureGrad`; the pictures differ by 0.6 to 0.7 of 255 on average. The machine was busy with other builds, which slows the CPU column much more than the GPU's.

| steps | shader, GPU time (ms) | `Img.through` (ms) |
| --- | --- | --- |
| 1 | 0.15 | 82 |
| 10 | 0.7 | 1,545 |
| 100 | 6.2 | 14,269 |
| 400 | 24 | 75,710 |

These are the best of twelve GPU samples and of three CPU runs. Carrying the lines is now the slow half: 4,168 nodes took 3 ms through three steps and 47 to 57 ms through 345 on the same busy machine.

### Solving for a mesh in every frame

`PinnedMesh` factors the matrix once for a mesh and its set of pins. Best of twelve runs in milliseconds, on a machine busy with other builds; `rigid` is four rounds.

| vertices | factor | `harmonic` | `rigid` | `harmonicMap`, which keeps nothing |
| --- | --- | --- | --- | --- |
| 1,740 | 7.5 | 1.2 | 5.7 | 11 |
| 6,839 | 212 | 2.6 | 19.8 | 269 |

The median for `rigid` at 1,740 vertices was 24 ms under that load, which is longer than a frame at 60 a second. `harmonic` with a free outline draws in towards the pins, so
use `rigid` unless the whole outline is held.

### Any filled line as a mesh

`PlanarMesh.outline(line: FLine, h, margin)` meshes what a line fills, by its fill rule, with holes and separate pieces. The older overload takes one
simple ring as arrays, resamples it evenly and so rounds its corners; this one keeps corners. The mesh reaches `margin` (a quarter of `h`) past the line, because a
point outside every triangle has no image: without it, the chords across a convex curve would leave parts of the line itself outside. Stems should be two or three
triangles wide. `PinnedMesh` refuses a piece with no pin in it, which is how the dot of an i shows up.

`rigid` holds every vertex near a pin without turning it, so a pin with a wide `radius` keeps its patch of the sheet level. The letters of `chain_dancing_letters.md` use that to
keep their feet flat (radius 5 on a mesh of 5). A letter there has about 230 to 320 vertices and settles in six rounds a frame; six letters, posed and carried, take
about 5 ms, and Skia's SVG of them the rest of 11 to 16 ms, at a load average of 25.
