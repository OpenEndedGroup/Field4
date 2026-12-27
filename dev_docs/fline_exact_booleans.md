# FLine exact booleans and offsets (2026-10-13)

Follow-up to `fline_paperjs_parity.md`, which listed "exact (non-flattening) boolean ops" and
"offsetting with exact cubic output" as not done. Code: `src/jvmMain/kotlin/afield/geometry/path/FLineExact.kt`.
Tests (these print the tables below): `src/jvmTest/kotlin/afield/geometry/path/FLineExactBooleanTest.kt` and
`FLineExactOffsetTest.kt`. User docs: "Exact booleans and offsets" in `public/docs/fline_examples.md`.
Demo: `dev_docs/agents/transcripts/fline_exact_booleans.yaml` (registered `EXECUTE`). Before/after
renders through `lines()`: `dev_docs/assets/fline_exact/booleans.png`, `offsets.png`.

## What the measurements changed about the plan

The backlog item said the booleans "go through java.awt.geom / flattening, so results lose their
cubic segments". **That turned out to be wrong for the booleans.** `java.awt.geom.Area` keeps quadratic and
cubic segments (its `Order3` curves), and `javaShapeToFLine` copies `SEG_CUBICTO` through. Measured
on the corpus, Area's answers stay within about 1e-8 of the size of the true outline, which is the
precision of float storage. What Area does cost is segments: it splits every cubic at its y-extrema,
so its answers carry about 40% more segments than needed. Its other limits: it drops z, and a
thickened operand is stroked first, which the exact path hands back to Area.

The offsets did match the backlog description. `byOffsetting` samples 50 points per node, joins
them with straight lines, leaves corners open, and draws one polyline across separate subpaths (the
ring glyph's error of 12 units is its bridge between the two circles).

So the booleans are opt-in (`exact = true` / `booleanExact`) and claim only "same accuracy, fewer
segments, and they say when they fell back". `byOffsettingExact` is a new function beside
`byOffsetting`, not a replacement, because `byOffsetting`'s output (dense, evenly sampled) is
something other code may depend on.

## Boolean engine

1. `exactContours()`: each subpath becomes a closed chain of `XBez` (double precision cubics,
   lines degree-elevated but flagged `straight`). Open subpaths are closed by a straight segment,
   as AWT fills them.
2. All pairs of segments across both operands, self pairs included: crossings by bounding-box
   subdivision to a chord flatness of 2e-6 of the size, refined by 2-D Newton. Before that, each
   curve's end points are projected onto the other (`nearestT`: 32 samples, golden section,
   guarded Newton). That catches T-junctions and tangencies. When two projections bracket a span
   along which the curves coincide (`sameCurve`), the pair is an overlap: only those end hits are
   kept and the subdivision is skipped.
3. Each segment is cut at its hits. Piece ends are snapped to the shared hit point and then to
   tolerance-merged vertices, so pieces meet exactly.
4. Classification: at each piece's midpoint the winding numbers of both operands are evaluated a
   hair (1e-6 of the size) to the left and to the right. The winding uses a horizontal ray, the
   cubic is split into y-monotone pieces, and each piece is bisected. The piece is kept when the op
   (non-zero) gives different answers on the two sides, and it is oriented with the result on its
   left. This one rule handles subtract/xor orientation and coincident edges. Two coincident pieces
   facing the same way are both kept, then de-duplicated. Facing opposite ways (a shared edge in a
   union), both are dropped.
5. Chaining: out-edges are listed by vertex. Where a vertex has more than one (a pinch or a tangent
   touch), the chain takes the sharpest left turn.
6. Re-joining: consecutive pieces cut from the same operand segment, adjacent in parameter and
   running the same way, are merged back into one sub-curve of the original. This is why a cut
   circle has 7 segments, not 8.
7. Check: the signed area of the loops (Gauss-Legendre on the cubics) must match the area of the
   Area answer, flattened to 1e-5 of the size, within 0.2%. On a mismatch, an open chain or a chain
   that does not close, the Area answer is returned with `exact = false` and a `fallbackReason`.

## Offsets

- Per cubic: the end points are moved along `normal2D` (the same side as `byOffsetting`) and the end
  tangents kept. The two handle lengths are solved so the approximant passes through the true offset
  at t = 1/2. That is a 2x2 system in the handle directions. Where it is ill-conditioned or gives a
  negative length, Tiller-Hanson curvature scaling `1 + d*kappa` is used instead. The error is the
  largest | distance(approximant(t), original) - |d| | over 15 samples. Past `tolerance` the
  original is halved and both halves offset, to a depth of 10.
- Straight segments are offset exactly.
- Joins, where the tangent turns: on the outer side ROUND (arc in cubics of up to 90°, k = 4/3
  tan(θ/4)), MITER (falls back to bevel past `miterLimit`) or BEVEL. On the inner side of a closed
  subpath the join runs through the vertex (A → V → B), and the resolve step below removes it. On
  the inner side of an open run, the two adjacent offset pieces are cut where they cross (the last
  and first six pieces are searched).
- Closed subpaths: all offset contours together go through the boolean engine's `resolve` with a
  positive-winding rule (inside when winding × the sign of the original's total area is > 0). This
  removes the concave-corner swallowtails (winding 0 or 2s) and the inverted parts of a collapsing
  shrink (winding -s).
- Open runs: `removeInvertedLoops` cuts out a self-crossing loop when its middle lies nearer the
  original than |d| - tolerance. A genuine loop, one the original line has itself, is kept.

## Measured (FLineExactBooleanTest, FLineExactOffsetTest)

Booleans, "off" = the largest distance from points on the result's own segments to the nearest
input curve, as a fraction of the size. Every corpus case came back exact:

| case | segments Area → exact (Union / Intersect / Subtract / Xor) | off, Area → exact |
| --- | --- | --- |
| circles | 8→7 / 6→5 / 8→7 / 14→12 | 1.4e-8 → 1.4e-8 |
| rounded rects | 14→14 / 6→6 / 10→10 / 20→20 | 1.0e-8 → 1.0e-8 |
| ring and bar | 16→16 / 12→12 / 12→12 / 28→28 | 1.2e-8 → 1.2e-8 |
| blob and circle | 9→7 / 5→5 / 9→7 / 14→12 | 2.5e-8 → 1.9e-8 |
| tangent circles, shared edge, same circle, nested circles | equal | ≤ 1.6e-8 both |

60 seeded random blob pairs × 4 ops: 240/240 exact, 2141 segments against Area's 3020. Worst "off":
Area 7.8e-8, exact 1.8e-8. Worst area error against the polygon reference: 7.8e-8 against 7.5e-8.

Offsets at tolerance 0.01. The error is | distance to the original - |d| |, at points on each result's own
segments, chords included:

| case | d | segments sampled → exact | max error sampled → exact | exact area vs Minkowski |
| --- | --- | --- | --- | --- |
| circle r100 | ±20 | 200 → 4 | 0.016 / 0.011 → 0.0055 | ≤ 7e-5 |
| rounded rect | ±15 | 400 → 8 | 0.006 / 0.002 → 0.0041 | ≤ 2e-5 |
| blob | 10, -10, 30, -25 | 200 → 18, 16, 23, 15 | 0.08, 0.12, 0.18, 3.9 → ≤ 0.0096 | ≤ 2e-5 |
| star (concave corners) | 10, -8, -30 | 501 → 20, 15, 5 | 6.8, 8.0, 30 → ≤ 0.001 | ≤ 4e-7 |
| ring glyph | 8, -8, 25 | 400 → 8 | 12, 12, 24 → ≤ 0.0068 | ≤ 1e-4 |
| open S-curve | ±10 | 150 → 16, 13 | 5.1, 10.0 → 0.0082, 0.0079 | (open) |

The rounded rect's -15 case is the only one where the sampled polyline was closer than the exact
(0.002 against 0.004). Both are within tolerance, and it uses 400 segments to do it.

## Known limits

- A single cubic that loops back across itself is cut at its own crossing (`selfCrossing`, closed form)
  since 2026-12-26. Before that it fell back through the area check.
- Curves that coincide only partly and are not split at the same parameters are handled by the
  end-point projections. A coincidence that starts and ends strictly inside both curves (neither
  curve's end on the other) is not detected and falls back through the area check.
- The open-run inner-corner trim searches six pieces each side. A very short segment between two
  long ones with a large d can leave the trim unfound, and then the corner gets a straight
  connector.
- z is dropped (xy only), as with Area.
- Nothing is default yet. Making `exact = true` the default for the booleans would be safe by the
  numbers above, since the fallback is the old path, but it would change the segment structure of
  existing documents' results. That is Marc's call.

## Faces of a drawing (2026-12-26)

`Collection<FLine>.arrangement()` (`LineArrangement.kt`) is built on the cutting stage above, pulled out of
`resolve` as `FLineExact.cutAll`. `LineWeave.kt` and `FaceTracker.kt` sit on top of it. User docs: "The faces of a
drawing" in `public/docs/fline_examples.md`, and `public/docs/chain_machine_knots.md`. Demo: `dev_docs/agents/transcripts/faces_of_a_drawing.yaml`. Tests,
which print the numbers below: `LineArrangementTest`, `LineWeaveTest`, `FaceTrackerTest` in `src/jvmFastTest`.

How it works:

1. `cutAll` cuts every segment at every crossing. Pairs come from a sweep over bounding boxes.
2. Coincident pieces become one, which remembers every input that runs along it.
3. Half-edges are put in order round each vertex, and each walk takes the next one round. Walks with positive area bound
   faces. Each connected part has one walk with negative area (or none, for a lone open line), which is a hole in
   the smallest face that holds it, or part of the outside.
4. Windings and depths spread inwards from the outside by crossing edges. `isConsistent` is V − E + F = 2 in every
   connected part (its outer walk counted as a face), and every way into a face giving the same winding.

What went wrong on the way, in case one of them comes back:

- **Tangents do not order edges at a vertex.** Touching circles leave it in the same direction. Pieces never cross, so the
  order in which they first leave a small circle round the vertex is right; `aroundVertices` uses that.
- **One crossing must be one vertex.** Vertices merge within a tolerance, and next to a third line the two lines of one
  crossing could be given different ones, because a nearer vertex had turned up in between. `vertexAt` remembers the answer for
  each exact coordinate.
- **Grazing curves cross twice.** Subdivision to chords found one of the two, or neither near a curve's end. `besideShallow`
  walks along from a shallow crossing to look for the second one, chords are extended by their own length before being
  intersected, and a Newton result must now land within `eps`, not `10 eps`. A face structure notices one missed crossing at
  once; the booleans hid them behind the area check.
- **Alternation is a parity problem.** `weave` sets one bit per crossing and spreads it breadth first. For closed lines in
  general position there is always a solution. Loose ends and points where three or more lines meet can rule it out, and
  then local flips cut down the number of `repeats`. It is a heuristic and does not promise the fewest.
- **A cut follows the top line past the crossing (2026-12-27).** It used to measure from the two pieces that meet there, which is not enough on
  a line of many short segments, such as a `Linkage.trace`: band ends came out ragged. It now walks as far as a cut can reach, and no more than half
  way round a loop that comes back to the same crossing. Over 60 random knots the overlap between bands is the same on average, 0.32%.
- **Which line starts on top goes by the shade of the faces (2026-12-27),** not by which comes first in the list. Before that, over and under swapped everywhere
  when a moving drawing's first crossing changed: twice in 500 frames of a six-fold rosette, and never since.
- **Faces are followed by what borders them.** `FaceTracker` compares stretches of (line, side, node parameter), never
  positions. The triangle that turns inside out as three lines pass through a point has another winding afterwards, so
  it counts as a death and a birth.

Measured 2026-12-26, on an Apple laptop that was running other builds, in ms. The arrangement is the
best of four runs; the other two columns are one run each:

| drawing | faces | crossings | arrangement | colouring(4) | weave, no width |
| --- | --- | --- | --- | --- | --- |
| one closed curve, 24 nodes | 49 | 48 | 0.9 | 0.7 | 8.9 |
| 60 circles | 442 | 440 | 8.3 | 0.4 | 20 |
| 300 circles | 2030 | 2026 | 42 | 1.4 | 85 |
| 120 chords and a rim | 2313 | 2423 | 9.6 | 1.4 | 25 |
| 400 chords and a rim | 27997 | 28345 | 199 | 28 | 141 |
| 40 closed tangles of 12 nodes | 24028 | 24001 | 416 | 17 | 210 |
| 2000 separate dots | 2000 | 0 | 57 | 0.6 | 6.2 |

- Euler and winding checks held on 400 random drawings and 400 more on a coarse grid, where shared ends, triple points and
  overlapping edges are common.
- `region` agreed with `booleanExact` in area and segment count on all 318 of 320 random booleans that `booleanExact`
  itself did exactly; the other two fell back to Area and were not compared.
- Four colours were enough in 160 of 160 random drawings. `colouring(4)` is a search, so this is evidence and not a promise.
- Tracking: 1800 frames of smoothly moving tangles, 26 faces a frame on average. Of 36,393 faces that should have
  lasted, none lost its id. 682 were born, and 28 had to change colour with five colours allowed.
- Weaving random drawings that include loose ends: 647 `repeats` over 5960 crossings. Closed tangles have repeats only
  because of near-triple points: ten sets of 40 closed tangles had 23 to 42 crossings where three lines met within
  tolerance, and about three repeats for each.
- Bands 0.5 to 40 wide on 60 random drawings: 8 of 1073 bands stray more than half a width from their line, at worst 0.91 widths. All are
  at bends far tighter than the band. Of twelve tangles with bands 6 wide, overlap was at most 0.5% of the paint in ten, 1.3% in one and 2.9% in
  another, where the line runs beside itself closer than the band is wide.

The band tests also turned up two faults in `removeInvertedLoops`, which `byOffsettingExact` uses on open lines. It crashed when
nothing was left of a run, and it judged a loop by one sample point, so a genuine loop passing near another part of the line could be cut
out whole. It now goes by most of the loop's length.

Limits: z is dropped. A loop tighter than the band is wide has no room for its cut ends, so the bands crowd there.
The tracker needs the same lines, in the same order and with the same nodes, on every frame.
