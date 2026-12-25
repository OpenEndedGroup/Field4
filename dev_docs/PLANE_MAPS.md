# Plane maps (`afield.geometry.path.PlaneMap`)

The user sections are [Bending a line](../public/docs/fline_examples.md#bending-a-line-through) and
[Pictures through any map](../public/docs/imaging_examples.md#pictures-through-any-map). This note is for whoever changes the code.

A `PlaneMap` pushes a position and a derivative, and may pull a position back. `FLine.through` evaluates the original curve,
pushes it, and halves intervals until Hermite cubics follow the image. Marbling's maps, `Affine2D`, `Homography`, `LpFanMap`,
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
- **`QuasiConformalMap` is not an instance.** It holds values at mesh vertices. Carrying a line honestly means cutting it at every triangle edge
  it crosses, which needs point location that class does not have; smoothing over the triangles would hide the solver's own error.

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
