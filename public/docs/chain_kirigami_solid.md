# Kirigami: a Sheet That Opens Into a Shape, Cut and Counted

Cut a sheet of card along a grid, leaving each cut joined at one end, and the squares can turn
against each other: pull on the sheet and it opens into a lattice of squares and holes. Gary P. T.
Choi, Levi H. Dudte and L. Mahadevan asked the inverse question in
[Programming shape using kirigami tessellations](https://doi.org/10.1038/s41563-019-0452-y)
(Nature Materials 18, 999–1004, 2019): which cut pattern of a square sheet opens into a circle, or
into any other outline you choose? Here you can open a sheet of rotating squares, then solve for
a pattern that opens into a circle. The two Field boxes use the hinge layout, constraints and target from Choi's
[inverse-kirigami-design](https://github.com/garyptchoi/inverse-kirigami-design) code (Apache-2.0),
written again in Kotlin over Field's own solvers.

Open [kirigami_choi](agent_transcripts.md#kirigami_choi) to try both boxes in Field. Run them
and drag their sliders to open the sheets. The second half of the page gives each hinge a width,
turns both sheets into solids you could cut and counts their holes, then stretches the cut sheet
until its tiles curl out of the plane.

## Rotating squares

The first box is the classic pattern: an 8 × 8 sheet of squares, cut along every grid line and left
joined at one corner of every cut. At grid node (a, b) the four corners that meet are joined in
pairs, left to right when a + b is even and top to bottom when it is odd, which is the unit cell of
Choi's code. Opening the sheet turns neighbouring squares by the same angle in opposite directions.

The box does not use a formula for where the squares go. It fixes the first square, turns every
other square by plus or minus the slider's angle, and slides each one until it meets an
already-placed neighbour at their shared hinge. Most hinges are never used in that walk, so the
caption reports the largest gap left at them: about 1e-15 at every angle, which shows that the
mechanism really closes.

```diffstatic_runner {data-lang=kotlin capture="ui" region="box" capture-box="kirigami_rotating_squares" screenshot="assets/kirigami/rotating_squares.png" transcript="dev_docs/agents/transcripts/kirigami_choi.yaml" padding="8" wait="1" timeout="300" embed=true hidden=true name="kirigami-rotating-squares" alt="An opening-angle slider above an 8 by 8 sheet of orange and blue squares turned 30 degrees against each other with diamond-shaped holes between them, a caption reading largest hinge gap 8.9e-16, and three panels showing the sheet closed, at 20 degrees and at 45 degrees."}
ui.pause(500)
```

## A square sheet that opens into a circle

The second box solves Choi's inverse problem. Its unknowns are the corners of every tile in the
*opened* sheet, 144 points in all, because corners joined by a hinge are one point. These
constraints make that opened sheet come from a real cut pattern that closes into a square:

- **Edge pairs.** The two tile edges either side of a cut lie on top of each other when the sheet
  is closed, so they have the same length (112 cuts).
- **Contractibility.** At each node of the closed sheet the tile angles that meet there add up to
  2π inside, π along an edge and π/2 at a corner, and the bottom edge is as long as the right one,
  so the closed sheet is a square (81 angle rings).
- **Shape.** The 32 outermost corners of the opened sheet lie on the target. The target is Choi's
  `circle.m`: four parabolic arcs, within 1% of round.
- **No overlap.** No cut closes below 0.15 rad, and no tile corner is sharper than 0.4 rad or
  flatter than π − 0.4.

The solve is [`KirigamiInverseDesign`](reference/math.md#kirigamiinversedesign-kt-kirigamiinversedesign), which the box calls. Choi solves this with MATLAB's interior-point `fmincon`, starting from a conformal map of the
standard pattern onto the disc (the kind of map the [Teichmüller maps](explainer_teichmuller.md) talk builds). The box skips that map: it squashes the standard pattern onto the circle and runs
Field's Levenberg–Marquardt solver, [`leastSquaresAD`](reference/math.md#leastsquares-kt--leastsquaresad),
which differentiates the residuals and drives them down to about 2e-13, as the third panel's caption
shows. The box then glues the rigid tiles back together, cut side to cut side, to recover the closed cut pattern:

```diffstatic_runner {data-lang=kotlin capture="ui" region="box" capture-box="kirigami_inverse_circle" screenshot="assets/kirigami/inverse_circle.png" transcript="dev_docs/agents/transcripts/kirigami_choi.yaml" padding="8" wait="1" timeout="400" embed=true hidden=true name="kirigami-inverse-circle" alt="Three panels: a square cut pattern of irregular orange and blue quadrilaterals, captioned with how far it opens when held rigid, the same sheet halfway open, and the sheet fully open inside a red circle whose rim its outermost corners touch; below, an open slider and a larger view of the opened sheet in its circle."}
ui.pause(500)
```

The solve takes a while the first time. The box keeps the result with `cached`, so later
runs are immediate, and its `progress` panel shows which stage it is on while you wait.

## Watching it open

Launch the box and its `loop` opens and closes the sheet every nine seconds. Drag the slider to
hold it at one opening:

```diffstatic_runner {data-lang=kotlin capture="ui" region="box" capture-box="kirigami_inverse_circle" video="assets/kirigami/deploy.mp4" fps="12" transcript="dev_docs/agents/transcripts/docs_capture/kirigami_choi_movie.yaml" hide-toasts=true padding="8" wait="0" timeout="400" embed=true hidden=true name="kirigami-deploy" alt="The square cut pattern of orange and blue quadrilaterals opens, its holes widening, until its outermost corners reach the red circle, then closes back into the square."}
// The setup transcript launches the box and waits for its solve; record one open-and-close.
ui.pause(10000)
```

Every frame of that movie keeps every hinge exact, because a hinge is one shared point. The tiles
cannot stay exactly rigid on the way, though. The box checks this directly: with every tile and
every hinge held exactly, asking the closed sheet to open its cuts by 0.05 rad opens them by only
about 1e-7, as the first panel's caption above shows. The closed pattern is locked. The open and
closed states fit together, but no rigid motion connects them. A real card sheet gets from one to
the other by bending a little at the hinges and in the tiles. So each frame of the movie opens
every cut a step further and holds every tile as close to its true shape as it will go. The middle
panel's caption gives the largest change it has to allow on the way: about 17% in one tile's edge
length or corner angle, and none at either end.

??? aside "What this port does differently from Choi's code"
    The constraint set (edge pairs, angle rings with π/2 corners, the square-ratio constraint, the
    overlap angles) and the circle target follow the MATLAB code closely. The solver and the
    starting guess do not. A regulariser that keeps neighbouring tiles similar, which Choi uses as
    the objective, is left out, and the tile-angle limits stand in for it. Choi's egg and star
    shapes did not converge with this solver from either starting guess, so the box has the circle
    only. The movie's in-between frames come from minimising tile strain, not from any method in
    the paper.


## Giving each hinge a width

Above, rigid tiles turn around hinges made of single points. That describes the mechanism exactly, but a point of material won't hold a cut sheet together. Let's
give each hinge a width, turn the sheet into a 2D region with `afield.geometry.solid.manifold`,
extrude it into a solid, and measure the result. The [kirigami_solid_chain](agent_transcripts.md#kirigami_solid_chain) starting point has
all three boxes.

The construction is in [`KirigamiSolidChain`](reference/examples.md#kirigamisolidchain-kt-kirigamisolidchain).
Its [`measure`](reference/examples.md#kirigamisolidchain-kt--kirigamisolidchain--measure) method
builds the region, extrudes it and returns the mesh and the readout.

- every unit tile is shrunk about its centre by `gap` on each side, so each cut becomes a slit
  `2 * gap` wide;
- every hinge becomes a short bar across its slit, `bridge` long, running from one tile's corner
  to the other's along the cut they share. The bar joins those two tiles and no others;
- `Section.union` merges tiles and bars into one region, and `Section.extruded` makes it a solid.

The hinge layout is the one in the rotating-squares box above: at grid node `(a, b)` the four corners
that meet pair left to right when `a + b` is even and top to bottom when it is odd.

## The cut plate

At an opening angle of zero the region is the pattern you would send to a laser cutter: a square
plate with its slits, and one bridge at every hinge.

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_kirigami_solid/cut_plate.png" capture="box" open-outputs="true" wait-output=true wait-output-kind="all" wait-output-contains="× thickness 0.1" embed=true force=true timeout="300" padding="18" name="chain-kirigami-cut-plate" alt="Four lines reading 64 tiles and 112 hinges, genus 49 against hinges minus tiles plus one equals 49, one watertight part, and volume 5.524480 equal to area 55.244800 times thickness 0.1, above a grey render of the square cut plate seen from above at three-quarters, its slits and hinge bridges visible" macro-file="../../dev_docs/agents/transcripts/kirigami_solid_chain.yaml" capture-box="kirigami_cut_plate"}
// Built and launched from dev_docs/agents/transcripts/kirigami_solid_chain.yaml.
```

You can predict the genus before Manifold reports it. Think of the plate as a graph: each tile is a
vertex and each bridge is an edge. A connected graph has `E − V + 1` independent cycles, and each
cycle of tiles and bridges surrounds one hole through the plate. An `n × n` sheet has `2n(n − 1)`
hinges, so

```diffstatic {data-lang=text}
genus = 2n(n − 1) − n² + 1 = (n − 1)²
```

which is 49 for this 8 × 8 sheet, one hole for each interior grid node. If Manifold reports a different genus, then
check which tiles the bridge bars connect. Losing a bridge can remove a cycle while leaving the
plate in one piece. An extra connection between tiles can add a cycle.

## Opened

Now build the region with its tiles open. The bridges stretch across wider slits, while the
connections between tiles stay the same.

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_kirigami_solid/deployed.png" capture="box" open-outputs="true" wait-output=true wait-output-kind="all" wait-output-contains="45 deg" embed=true force=true timeout="300" padding="18" name="chain-kirigami-deployed" alt="A table giving, at 0, 15, 30 and 45 degrees, genus 49, one part, the volume, the hull area ratio against (cos θ + sin θ)² and the largest hinge gap, above four grey renders of the bridged sheet at those angles, each captioned genus 49: closed slits, then squares turning against each other with diamond holes opening between them" macro-file="../../dev_docs/agents/transcripts/kirigami_solid_chain.yaml" capture-box="kirigami_deployed"}
// Built and launched from dev_docs/agents/transcripts/kirigami_solid_chain.yaml.
```

The genus stays at 49 through every opening angle, and the solid is always one part, because opening
the sheet moves the tiles without changing which tiles are joined. The neighbouring tile centres sit
`cos θ + sin θ` apart, so the sheet's area grows by `(cos θ + sin θ)²`, which is 2 at 45°. The measured hull ratio in the table falls a little short of that (1.987 at 45°) because the outer edge of the solid
is shrunk by `gap` and has teeth where the tiles turn.

The volume does change: in the table it rises from 5.524 closed to 5.621 at 30°, then falls back to 5.605
at 45°. The tiles are rigid, so the whole change is in the bridge bars. Each bar is the convex hull of
two segments `bridge` long, one along each tile's side of the cut, starting just inside the two
hinge corners. Closed, the segments are parallel and the bar is a rectangle `bridge` by `2 * gap`.
Opening the sheet swings the two segments apart by twice the turn angle θ, and the bar's area is
then roughly `bridge · s · cos θ + ½ bridge² · sin 2θ`, where `s` is the distance between the two
hinge corners. The first term, the rectangle across the slit, shrinks as the segments turn away from
parallel. The second, the wedge that opens between them, grows until 45°. Their sum peaks near 30°. A plate printed open has longer, straight bridges. Cut it closed and pull it open instead, and
those bridges bend.

## The circle sheet as a solid

The inverse design from earlier on this page, the cut pattern of a square sheet that opens into a
circle, comes from [`KirigamiInverseDesign.solve`](reference/math.md#kirigamiinversedesign-kt--kirigamiinversedesign--solve).
Its tiles are irregular quadrilaterals, with the same 112 hinges.
[`KirigamiSolidChain.measureDesign`](reference/examples.md#kirigamisolidchain-kt--kirigamisolidchain--measuredesign)
builds and measures both solids.

```diffstatic {data-lang=kotlin}
val design = KirigamiInverseDesign(n = 8).solve()
val (closed, opened) = KirigamiSolidChain.measureDesign(design, gap = 0.01)
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_kirigami_solid/circle.png" capture="box" open-outputs="true" wait-output=true wait-output-kind="all" wait-output-contains="Design residual" embed=true force=true timeout="400" padding="18" name="chain-kirigami-circle" alt="A table giving, for a slit half-width of 0.01, genus 49 closed and opened against a predicted 49, one watertight part, the two volumes and an opened-to-closed hull ratio of 2.019, then for 0.04 a genus of 47; below, grey renders of the square cut pattern of irregular tiles and of the same solid opened onto a circle, both seen from above at three-quarters" macro-file="../../dev_docs/agents/transcripts/kirigami_solid_chain.yaml" capture-box="kirigami_circle_solid"}
// Built and launched from dev_docs/agents/transcripts/kirigami_solid_chain.yaml.
```

With slits 0.02 wide (`gap = 0.01` in the readout), both states have genus 49, as the tile graph
predicts. Widen them to 0.08 (`gap = 0.04`) and Manifold reports 47. The design has tiles whose edges are as short as a third of a unit and whose corners
are as sharp as 0.4 rad, so pulling every edge in by 0.04 moves a sharp corner far enough that its
bridge no longer meets the tile. Two hinges stop holding, and the genus check catches it even though
the solid is still one part. The rotating squares, whose tiles are all unit squares, take the wider
slit without trouble.

The opened circle sheet covers 2.019 times the hull area of the closed square. That is slightly
more than the rotating squares' 2 at 45°, and the volume grows by about 1.5% as the bridges stretch.

## Stretched until it pops up

Everything above stays in the plane. A real cut sheet does not have to. Pull a thin one by two
opposite edges and, past a small strain, its tiles tilt out of the plane and the hinges twist, so
the flat sheet turns into a textured 3D surface. Ahmad Rafsanjani and Katia Bertoldi measured and
simulated this in
[Buckling-Induced Kirigami](https://doi.org/10.1103/PhysRevLett.118.084301) (Phys. Rev. Lett. 118,
084301, 2017), on the same pattern of mutually orthogonal cuts used here. (See also Shyu et al.,
[A kirigami approach to engineering elasticity in nanocomposites through patterned defects](https://doi.org/10.1038/nmat4327),
Nature Materials 14, 785–789, 2015.)

[`KirigamiPopUp`](reference/examples.md#kirigamipopup-kt-kirigamipopup) simulates the cut plate from the first section. Each tile is a
rigid plate. Each hinge is that section's bridge: a ligament `2 * gap` long from tile to tile,
`bridge` wide along its cut and `thickness` thick. Beam theory gives it four stiffnesses:

- `stretch`, holding the two tiles together at the hinge;
- `inPlane`, resisting a turn about the sheet normal, which goes as `t · bridge³`;
- `fold`, resisting a turn about the cut, out of the plane, which goes as `bridge · t³`;
- `twist`, resisting a turn about the ligament's own axis, also as `bridge · t³`.

The left column of tiles is clamped and the right column is pulled along the sheet. Each strain
step starts from the last pose and relaxes the sheet to the nearest energy minimum. Every hinge is
cut with a random rest kink, drawn with a standard deviation of 0.001 rad: the small imperfection that decides which way each tile
tips.

The solver is [`HingedPlates`](reference/simulation.md#hingedplates-kt-hingedplates), which relaxes rigid plates joined by those
four-stiffness hinges by Levenberg–Marquardt. Field's particle solver, `SimdVerlet`, is the wrong
tool here: its particles have no orientation, so a ligament cannot twist, and its constraint
stiffness is multiplied by the iteration count, so there is no force to read a stress from.

The sweep below builds three sheets with [`KirigamiPopUp.sheet`](reference/examples.md#kirigamipopup-kt--kirigamipopup--sheet),
0.06, 0.08 and 0.12 thick. It stretches them to 4% in steps of 0.1%, then on to 15% in steps of
0.5%, and reads each [buckling threshold](reference/examples.md#kirigamipopup-kt--kirigamipopup--threshold).

```diffstatic {data-lang=kotlin}
import afield.examples.chain.KirigamiPopUp

val strains = (0..40).map { it * 0.001 } + (1..22).map { 0.04 + it * 0.005 }
val runs = [0.06, 0.08, 0.12].map { t -> t to KirigamiPopUp.sheet(thickness = t).sweep(strains) }
for ((t, states) in runs) println("t = $t: flat until strain ${100 * KirigamiPopUp.threshold(states)}%")
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_kirigami_solid/popup_sweep.png" capture="box" open-outputs="true" wait-output=true wait-output-kind="all" wait-output-contains="t = 0.12" embed=true force=true timeout="420" padding="18" name="chain-kirigami-popup-sweep" alt="A table of the three sheets' thresholds, 0.31, 0.51 and 1.04%, the thresholds divided by (t / bridge) squared, their tilts below half the threshold, at 4% and at 15%, above two Field charts against strain from 0 to 15%. Above, the mean tile tilt of the three sheets stays at zero until each threshold, marked by a vertical rule, then climbs to between 28 and 31 degrees at 15%, with small jumps. Below, the stress of all three rises along one line until each threshold, then more slowly, with small drops where the tilts jump." macro-file="../../dev_docs/agents/transcripts/kirigami_popup.yaml" capture-box="kirigami_popup_sweep"}
// Built and launched from dev_docs/agents/transcripts/kirigami_popup.yaml.
```

Each sheet stays almost flat until a critical strain. Below half its threshold, no tile tilts more
than a tenth of a degree, the amount caused by the imperfection alone. Then the tiles tilt further
as the sheet stretches. The thresholds in the table are 0.31%, 0.51% and 1.04% for the three
thicknesses. At the threshold the stress curve bends to a shallower slope: once the tiles can tilt,
the sheet extends more easily. Before the threshold the three stress curves lie on one line. The sheet is then opening in its plane,
and the in-plane stiffness per unit cross-section does not depend on the thickness.

You can see why the threshold depends on the thickness by comparing the two ways the sheet can
extend. Opening in the plane, by the rotating-squares mechanism, turns each tile by an angle
proportional to the strain `ε`, and so costs about `inPlane · ε²`. Tilting extends the sheet only
at second order in the tilt, so the tilt goes as `√ε` and the cost is about `fold · ε`. The first
is cheaper while `ε` is below about `fold / inPlane = (t / bridge)²`, and the second is cheaper
above it. Dividing each measured threshold by `(t / bridge)²`, as the table does, gives 0.0122, 0.0115 and 0.0104,
which are nearly constant while the thickness doubles. Halving the sheet's thickness lowers its
threshold from 1.04% to 0.31%, about three and a half times.

Past the threshold the tilt keeps climbing. By 15% the mean tile of the 0.06 sheet stands at 31°
and the steepest at 63°, and the three sheets have nearly caught up with each other: the
thickness decides when the sheet buckles much more than how far it curls once it has. From about
4.5% on the curves have small jumps, where groups of tiles snap over to a different pattern of
tilts and the stress drops back a little.

Here is the 0.06 sheet at 15% strain, path traced. Its clamped end columns stay flat. Between
them the tiles stand up to 63° out of the plane, every ligament is twisted between its two tilted
tiles, and the random kinks decide which way each tile tips, so the tilts do not form a regular
pattern:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_kirigami_solid/popup_traced.png" capture="native-window" max-width="1600" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="popped sheet traced" embed=true hidden=true timeout="600" name="chain-kirigami-popup-traced" alt="A path-traced 8 by 8 kirigami sheet of orange and blue tiles, seen from low down over a grey floor at sunset. The sheet is stretched between its clamped end columns, which stay flat, while the tiles between them stand up at steep angles, some nearly upright, joined at their corners by small pale ligaments, so the middle of the sheet has curled into a jagged relief." macro-file="../../dev_docs/agents/transcripts/kirigami_popup.yaml" capture-box="kirigami_popup_trace"}
// Built and launched from dev_docs/agents/transcripts/kirigami_popup.yaml.
```

And here the same sheet stretches from flat to 15%:

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="kirigami_popup_film" execution="launch" transcript="dev_docs/agents/transcripts/docs_capture/kirigami_popup_film.yaml" video="assets/chain_kirigami_solid/popup.mp4" source-image="/tmp/field-docs-kirigami-popup-film.mp4" wait="0" timeout="1800" embed=true hidden=true name="chain-kirigami-popup-video" alt="A flat 8 by 8 sheet of orange and blue tiles, seen from low down over a grey floor, is stretched steadily. For the first moments it stays flat, then its tiles begin to tip out of the plane, and the tilts grow until the middle of the sheet has curled into a relief of steeply standing tiles between the flat clamped ends."}
// The box traces each of 181 strains from 0 to 15% to 256 samples and encodes the frames at 30 fps.
```

The [kirigami_popup](agent_transcripts.md#kirigami_popup) starting point has the sweep and the
traced sheet as boxes. Drag the trace box's `stretch (%)` slider and the sheet relaxes to that
strain, stepping 0.25% at a time from where it is, so it stays on the branch it is on, and the
tracer starts again on the new pose.

??? aside "What this model leaves out"
    Tiles are rigid, and each ligament is one beam element, which is rough for a ligament shorter
    than it is wide (0.08 by 0.12 here). Tiles do not touch each other, so nothing stops two
    neighbours passing through each other at large tilts. Up to 15% no two tiles
    cross, which is why the page stops there. Further on the tilts head for 90°, the relaxation stops converging, and
    the model is no longer describing a sheet you could cut. A rigid plate with point hinges is the
    smallest model that can show the threshold and its `(t / bridge)²` scaling. It does not
    reproduce the paper's finite-element numbers.

## What crosses each hop

| hop | the call | what crosses | what stops here |
| --- | --- | --- | --- |
| mechanism to tiles | `KirigamiSolidChain.deploy` | four corners per tile, keyed by grid node | the turn angle. Only positions go on |
| tiles to a region | `KirigamiSolidChain.section` | polygons, one per tile and one per bridge | which hinge joined which tiles. `Section.union` keeps only the area |
| region to a solid | [`Section.extruded`](reference/graphics.md) | the region's contours and a thickness | nothing, since a straight extrusion is exact |
| solid to numbers | `Solid.genus`, `Solid.decompose`, `Solid.volume` | a closed surface | the tile graph, which the genus has to match to show that no bridge was lost |
| solid to a picture | [`TriMesh.renderPng`](reference/graphics.md) | positions and indices | everything but the shape |
| tiles and bridges to a stretched sheet | `KirigamiPopUp.sheet`, `Sheet.stretch` | tile centres, hinge points and the ligament stiffnesses | the region. The plates are rigid, so only their poses move |
| sheet to a picture in 3D | `Sheet.mesh`, `importTriMesh` | each tile and ligament as a prism, posed | the hinge forces |

??? aside "How these numbers are checked"
    The pop-up sweep runs headless in CI as the `chain.kirigami-popup` test. It checks that each sheet relaxes, stays flat below half its threshold and buckles above it, and that the thresholds divided by `(t / bridge)²` agree to within 35%.

    Every check on the solid also runs headless in CI as the `chain.kirigami-solid` test, at 0°, 15°, 30° and
    45° and for both states of the circle sheet: the gap at each hinge (below 4e-15), the genus against `hinges − tiles + 1`, one part, a
    watertight mesh, and Manifold's volume against the region's area times the thickness.

## The limits of this route

The bridges are straight bars of constant width. A real hinge needs a width and length chosen for
its material, so treat `gap` and `bridge` as settings for your material, not as recommended
values.

## Where the code is

* [`KirigamiSolidChain.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/examples/chain/KirigamiSolidChain.kt)
  holds the hinges, the opened tiles, the bridged region and the measurements.
* [`KirigamiInverseDesign.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/geometry/conformal/KirigamiInverseDesign.kt)
  is Choi's inverse design: the constraints, the solve, the closed pattern and the deployment.
* [`KirigamiPopUp.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/examples/chain/KirigamiPopUp.kt)
  stretches the sheet and measures its tilt and stress;
  [`HingedPlates.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/simulation/physics/HingedPlates.kt)
  is the solver.
* The [kirigami_choi](agent_transcripts.md#kirigami_choi) starting point has the rotating squares and
  the inverse-designed circle sheet.
* The [kirigami_solid_chain](agent_transcripts.md#kirigami_solid_chain) starting point has the same steps
  as a document.
* The [kirigami_popup](agent_transcripts.md#kirigami_popup) starting point has the pop-up sweep and
  the path-traced sheet with its stretch slider.

## Where to go next

- [Paper Surfaces](paper_surfaces.md) for sheets that bend into a ruled shape and unfold to a
  cutting pattern.
- [Programming shape using kirigami tessellations](https://doi.org/10.1038/s41563-019-0452-y), the
  paper, and Choi's [inverse-kirigami-design](https://github.com/garyptchoi/inverse-kirigami-design),
  which also has triangle, hexagon and 3-D patterns.
- [`KirigamiInverseDesign`](reference/math.md#kirigamiinversedesign-kt-kirigamiinversedesign),
  [`HingedPlates`](reference/simulation.md#hingedplates-kt-hingedplates) and
  [`KirigamiPopUp`](reference/examples.md#kirigamipopup-kt-kirigamipopup) in the API reference.
- [Teichmüller maps](explainer_teichmuller.md), a talk on the conformal and quasi-conformal maps of
  the same package, `afield.geometry.conformal`, after Choi's work on leaf shapes.
- [FLine examples](fline_examples.md) for drawing filled shapes with `lines` and `showPlaneGrid`.
- [A Word Cut as a Stencil](chain_stencil_bridges.md), for bridges that hold the islands of a stencil in place.
- [Manifold](manifold.md), for `Section`, offsets and the rest of the 2D-to-3D toolkit.
- [Buckling-Induced Kirigami](https://doi.org/10.1103/PhysRevLett.118.084301), the paper behind the pop-up section.
- [Progressive Path Tracing](path_tracing.md), for the tracer that draws the curled sheet.
- [Examples that cross several parts of Field](chains.md), for the other chains.
