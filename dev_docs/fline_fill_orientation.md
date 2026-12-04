# Filled FLines: which way a tessellated triangle faces

*2026-08-02.*

Everything that turns a **filled** `FLine` into triangles funnels into one place:
`FLine.tessellate` (`src/jvmMain/kotlin/afield/geometry/path/FLine.kt:1019#fun tessellate`). It flattens
the line into rings and hands them to `PlanarTessellation`
(`src/jvmMain/kotlin/afield/geometry/path/PlanarTessellation.kt:170#fun tessellate`), which groups them into planes,
works out which rings are holes in which, and hands each group to `FloatEarcut`.

*Updated 2026-08-03: the second half of this document — "The limit that remains" and "A convention
note" — described what the 2026-08-02 branch left undone. Both are now done, and those two sections
say what happened instead. The history above them is unchanged, because it is still what went
wrong.*

`e4b309379` ("feat(polytope): add composable Conway geometry core") changed that function for every
filled FLine in Field, not just polytope faces: it added a **dominant-Newell-axis projection**, so
that a filled FLine planar in *any* 3D orientation can be filled instead of only one lying in XY.
The idea is right. Two details of it were wrong, and a third was already wrong before it.

## The thing that makes projection choices load-bearing

`FloatEarcut` **normalises the winding of every ring it is handed**. `linkedList`
(`FloatEarcut.kt:705#clockwise == (signedArea`) walks the ring forwards or backwards depending on the sign of its signed
area, so the outer ring always ends up in earcut's canonical orientation and the holes always end up
in the opposite one. That is a good property for a triangulator — it means you can feed it rings in
any order and any winding — but it has a consequence that is easy to miss:

> **The facing of every triangle that comes back is decided by the projected frame, and never by the
> winding the caller authored.**

Which means "which two coordinates do I keep?" is not an implementation detail of the triangulator.
It *is* the normal of the resulting surface.

## What was wrong

Three defects, in the order they were found.

### 1. The y-dominant pair was a mirror

The projection was

```
x dominant -> (y, z)
y dominant -> (x, z)     <-- mirror
z dominant -> (x, y)
```

The orientation-preserving choice is the right-handed cycle: `x -> (y, z)`, `y -> (z, x)`,
`z -> (x, y)`. Keeping `(x, z)` for a y-dominant face is the reflection of `(z, x)`, so every
wall-like face in the XZ plane came back facing `-y` — regardless of which way it was actually
wound. `+y` faces were inside out; `-y` faces were right by accident.

### 2. The negative hemisphere was not handled

A face whose normal points down the *negative* half of the dominant axis projects mirror-reversed
even on the correct pair. So `-x`, `-y` and `-z` facing polygons all came back inverted. This one is
independent of the mirror above: it is what makes an XY polygon rotated 180° about x fail, in a
codebase that has always projected XY polygons onto `(x, y)`.

Fixed by swapping the kept pair when the dominant normal component is negative.

### 3. The hemisphere was one decision for the whole FLine

**Not a regression from `e4b309379`** — this one fails in plain XY too, and always has.

Coplanar is not the same as co-oriented. One FLine can hold subpaths wound against each other: a
glyph pair where one letter came from a mirrored source, two faces of a solid flattened into one
line, anything assembled by `plusAssign`. Those are separate polygons with separate normals. Taking
the hemisphere once, from whichever ring in the whole FLine happened to have the largest normal,
emits the other subpath inside out.

So the split is now: the **axis** is one decision for the whole FLine, because ring nesting has to be
measured in a single frame to mean anything; the **hemisphere** is per filled group, read from that
group's own outer ring.

Bounding boxes, signed areas and point-in-polygon deliberately stay in the *unflipped* frame. A
mirror does not change what is inside what, so the nesting comes out the same either way, and
keeping one frame there keeps the grouping stable however the individual groups end up facing.

## What was *not* wrong

Worth recording, because it is the obvious suspicion and it is false.

The mirror flips the sign of `area2D`, and `area2D` is what the code uses to pick between candidate
parent rings. It does **not** corrupt anything, because `tessellate` only ever consumes the signed
area through `abs()` (`PlanarTessellation.kt:389#val area = abs(b.area)`), and point-in-polygon containment is mirror
invariant. So
triangle counts, total areas and nesting parity were already invariant under rigid rotation before
this branch, and still are. Measured, not reasoned: `TessellationOrientationOracleTest`'s area,
nesting and disjoint-hole tests were green on the unfixed code in all eight orientations, and only
the two winding tests were red.

The `same2D` -> `same3D` change in the ring sanitiser is likewise **correct, and load-bearing**. A
wall in the XZ plane has only two distinct `(x, y)` pairs along its whole boundary: under the old
predicate the sanitiser collapsed it to two points and the ring was dropped before the projection
ever ran. The projection and the three-dimensional duplicate test are one change, not two — neither
is any use alone. (`TessellationRingRobustnessTest.theThreeDimensionalDuplicateTestIsWhatMakesAnXZWallTessellableAtAll`
measures both halves, including the counterfactual.)

## Blast radius, and why nobody saw it

`FLine.tessellate` has **5**<!--count:flineTessellateCallSites--> call sites in `src/jvmMain`, and
the last of them is not what the rest of this section is about:

| | |
|---|---|
| `graphics/render/FLineUpload.kt:192#f.tessellate(samplesPerCubic)` | **geometry.** Inside `trianglesOut`, which de-indexes into a Field 4 vertex buffer. **No in-repo callers** — it is stdlib API for user boxes that own a `DynamicallyWriteable`. |
| `ThreeJsViewer.kt:1255#f.tessellate(samplesPerCubic)` | **geometry.** Inside `appendFilledMesh` (`ThreeJsViewer.kt:1244#private fun appendFilledMesh`), reached from `Box.threeLines(...)` (`ThreeJsViewer.kt:690#fun Box.threeLines`) and served into `threejs_viewer.html`. Also the wire format the visionOS native viewer reads (`ThreeWire.swift:111#let fills`). |
| `ThreeJsViewer.kt:1051#line.tessellate(samples)` | **a count, not geometry.** Inside `buildThreeGeometryPayload` (`ThreeJsViewer.kt:844#internal fun buildThreeGeometryPayload`), in the `editable` branch, where the client re-triangulates and this side only wants the number for `meta.triangles`: the callback is `_, indices` and keeps `indices.size / 3`. The vertices are discarded, so no triangle it makes reaches anything that could draw it the wrong way round. |
| `graphics/render/FLineLayers.kt:463#line.tessellate(samplesPerCubic)` | **geometry.** In `packFill`, after its local `triangle` helper, which packs each triangle into the fill layer that `FLineLayers` vertex-pulls on the GPU. |
| `FLine.kt` (`resolved.tessellate`) | **delegation.** `FLine.tessellate` calls itself on a resolved line when one is available; this is included in the guarded call-site count. |

The page used to say "exactly two production call sites" over a two-row table while `src/jvmMain`
held all three; the triangle-count call runs every time a box is drawn with `editable = true`. The
conclusion held anyway, but for a reason the sentence never gave: that call keeps no vertices.

The exclusion is narrower than "it only counts things" makes it sound. A triangle *count* is
invariant under winding, so none of the three orientation defects above could move it — but it is
**not** invariant under which rings become holes in which, and `e4b309379` changed that too, in the
ring sanitiser. So this call site is out of scope for *this* page's defect and in scope for the
neighbouring one, which is why the number it reports has a test of its own
(`ThreeJsEditableFillParityTest.kt:73#bothModesReportTheSameTriangleCountForAMultiPlaneHoledLine`).

Not on this path at all: SVG export (`ui/visualization/someSkiko.kt:841#stroke="none" fill=` writes
`<path fill=…>`), the 2D Skia canvas (`ui/visualization/someSkiko.kt:463#f.filled) PaintMode.FILL`, a filled
Skia `Path`), and typography extrusion (`typography_field.kt:342#FloatEarcut.earcut` calls
`FloatEarcut` directly).

And the reason it shipped: **nothing in Field culls back faces.** Every Vulkan pipeline is
`VK_CULL_MODE_NONE` (`graphics/render/Module.kt:900`, `:1073`, `:1229`; `graphics/render/MeshModule.kt:500`,
`:683`; `graphics/vulkan/imgui/ImGuiRenderToTexture.kt:244#vkCmdSetCullMode(cmd, VK_CULL_MODE_NONE)`). The
three.js fill materials are `MeshStandardMaterial` with `side: THREE.DoubleSide`
(`threejs_viewer.html:1137#side: THREE.DoubleSide`, `:1325`), and although they do derive normals
from the winding — `computeVertexNormals()` at three sites, `:955`, `:1007` and `:3410` — three.js
flips the normal for back-facing fragments on a double-sided material, so a uniformly mis-wound flat
face still shades correctly. The visionOS viewer sets `faceCulling = .none` explicitly
(`ThreeMeshBuilder.swift:280#faceCulling = .none`).

So the honest statement of severity: **the defect was real but latent in every first-party viewer.**
What this fix protects is anything that turns culling on, reads a face normal off the mesh, exports
it, or builds a solid from filled FLines — that is, exactly the use the polytope work opened up.

## The pixel proof

`src/jvmTest/kotlin/afield/geometry/path/TessellationFacingRenderTest.kt` builds a cube out of six filled
FLines, one per face, each with a square hole, each wound outward, and rasterises it with a z-buffer,
diffuse shading and **back-face culling** — an instrument that does care, since Field's own do not.

Before: the `+y` lid is missing and you look straight into the box, at the insides of the far `-x`
and `-z` walls. After: three lit faces, each with its hole, nothing behind them. Both images, and
the commands that regenerate either half, are in
[`agents/artifacts/tessellate_facing/`](agents/artifacts/tessellate_facing/README.md).

## Coverage

Before the 2026-08-02 branch, **no** test exercised `FLine.tessellate` with holes at all, and only
`PolytopeRealizationAndTessellationTest.kt:61#line.tessellate { _, indices` exercised it off the XY plane — by triangle count
alone. That is the gap that let the facing defect land.

The invariants are now pinned by `src/jvmTest/kotlin/afield/graphics/`:

* `TessellationOrientationOracleTest` — one polygon (with holes, nested holes, disjoint holes,
  concave, oppositely wound subpaths) tessellated in XY and in the *same polygon rigidly rotated*
  into XZ, YZ and two oblique planes, in both hemispheres of every principal axis. Same triangle
  count, same area, same nesting parity, every triangle wound with its own polygon's normal.
* `TessellationRingRobustnessTest` — the sanitiser, plus collinear, all-identical, zero-normal,
  self-intersecting, self-touching and project-to-coincident rings; and the multi-plane cases at the
  `FLine` level.
* `PlanarTessellationClusteringTest` — the four clustering decisions, one test each, described below.
* `TessellationFacingRenderTest` — the rendered assertions, both pairs.
* `src/jvmTest/kotlin/afield/geometry/polytope/EarcutFaceTriangulatorHolesTest` — holes through the
  polytope adapter, in every orientation.

Added 2026-08-04, closing three gaps this list had:

* `ViewerJavaScript` + `ViewerJavaScriptRegionTest` + `ThreeJsViewerTessellationParityTest` +
  `ThreeJsViewerCubicSamplingParityTest` — the viewer's *JavaScript*, executed on GraalJS and compared
  against `PlanarTessellation` and `FLine.uniform_linearize_cubic`, with five counterfactuals that
  prove it goes red. See "Guarding the seam by running the JavaScript" below.
* `PlanarTessellationParentCycleTest` — two overlapping rings of equal area, which used to hang the
  nesting depth walk in both implementations.
* `ThreeJsViewerIframeSourceTest` — an apostrophe in a viewer name, which used to blank the pane.
* `CoplanarityToleranceTest` — `Coplanarity`'s two tolerances, which had no tests, on both
  implementations; and the non-transitivity of `sineOfAngle`, measured.
* `FloatEarcutOuterRingTest` — what actually decides which ring is the outer one, which five places in
  the tree got wrong.

## The limit that used to remain

*Was: "one FLine, one projection axis." Fixed 2026-08-03.*

A single FLine holding filled subpaths in two different planes used to get one axis, chosen by the
strongest ring, and every other subpath projected onto a line and did not fill.
`TessellationRingRobustnessTest.oneFLineSpanningTwoPlanesFillsOnlyTheDominantOne` characterised that
rather than asserting an ideal, "so a future move to per-group projection has something to move". It
is now `oneFLineSpanningTwoPlanesNowFillsBoth`.

What made this more than a change of projection is the sentence the old version of this section ended
on: hole classification has to be scoped to a plane as well as to a projection, because "ring A is a
hole in ring B" is measured on projected coordinates. It only *means* something when A and B are
flattened in the same frame, and it is only *true* when they lie in the same surface. So the rings
are clustered into planes first (`PlanarTessellation.kt:202#private fun cluster`), and everything downstream — frame,
nesting, hole parity, hemisphere — is scoped to a cluster.

### The clustering rule

A ring joins a plane when **both** hold:

* **parallel** — the sine of the angle between the ring's unit Newell normal and the plane's is at
  most `Coplanarity.sineOfAngle`, default `1e-3`, about 0.06 degrees. Unsigned, so **antiparallel
  counts as parallel**: a hole is normally wound against the ring it is a hole in, so if this test
  were signed, every hole in Field would stop being a hole at once.
* **in the plane** — *every* point of the ring lies within `Coplanarity.offsetFraction` of the plane,
  measured as a fraction (default `1e-3`) of the diagonal of the bounding box of every ring in the
  input.

The tolerance is therefore **relative, never an absolute epsilon**. That is the point: a glyph
authored in screen pixels and the same glyph in unit-cube coordinates are the same shape, and an
absolute epsilon would say they are not, silently changing its mind somewhere between the two.

Three more decisions, each of which someone will eventually want to know the reason for:

**Ambiguity resolves to the first plane in ring order** (`PlanarTessellation.kt:223#val existing = groups.firstOrNull`), not the
nearest. Planes are grown greedily and a plane is represented by the ring that *seeded* it, never by
a running average of its members. Nearest-plane needs a global pass over every candidate; "first"
is the only tie-break that stays stable as rings are appended; and seed-not-average is what stops a
chain of pairwise-near-coplanar rings from transitively collapsing into one plane. It does mean the
answer depends on ring order to the extent that earlier rings seed. That is the price of not doing a
global fit, and it is stable and predictable.

*Measured 2026-08-04, because "depends on ring order" was doing a lot of work in that sentence.*
"Within `sineOfAngle` of" is not transitive, so the order dependence is not cosmetic — it can change
whether a subpath is **a hole or a surface of its own**. Three rings whose normals sit at `0`, `0.9 t`
and `1.8 t` from a common reference: listing the `0` ring first gives three separate filled polygons
(the `1.8 t` ring is outside the tolerance of the seed), and listing the `0.9 t` ring first gives two,
with the `1.8 t` ring subtracted as a hole — because from `0.9 t` both of the others are inside the
tolerance. Same rings, same geometry, different subpath order, different fill.
`CoplanarityToleranceTest.theSineToleranceIsNotTransitiveSoRingOrderCanDecideWhetherARingIsAHole`
pins it on both implementations. It is not fixed here, deliberately: the alternatives (a global fit, or
transitive closure) each have their own drift, and the right time to choose between them is not the
moment the behaviour is first written down.

The default `1e-3` itself was, until the same date, pinned by nothing at all — it could have moved to
`0.5` with every test in the suite still green, because nothing in the corpus held two rings *near*
enough to one plane to care. `CoplanarityToleranceTest` now holds a ring at half the tolerance (a hole)
and the same ring at twice it (a polygon), on both implementations, plus the same pair for
`offsetFraction`.

**A degenerate ring has no plane.** A ring whose Newell normal is zero — collinear, all-identical, a
bowtie — cannot vote on a plane and is not allowed to seed one. Those rings are placed *after* every
ring that has a normal (`PlanarTessellation.kt:245#for (i in withoutANormal)`), by the distance test alone; one that matches
nothing gets a plane to itself, where it fills nothing. This reproduces the single-axis code's
behaviour exactly: its `projectionAxis` kept its `(x, y)` default when no ring had a normal, and an
all-degenerate FLine still comes out the same way.

**A "hole" ring whose plane disagrees with its outer ring is not a hole.** It lands in a different
cluster, is never classified against that outer ring, and fills as the separate surface it is. This
is the decision worth defending, and the counterfactual makes the case better than the argument
does. Take a 100x100 square in XY and a parallelogram tilted 45 degrees whose shadow on `(x, y)` is a
40x40 square inside it. Under one shared frame the parallelogram was subtracted — and because its
boundary leaves the square's plane, the triangles bridging out to it climbed out too, so a figure
whose flat interpretation has area 8400 came back measuring **12276**. The old shared frame did not
merely misclassify the ring; it emitted a surface lying in no plane at all.
(`TessellationRingRobustnessTest.aRingInADifferentPlaneIsNotAHoleEvenWhenItProjectsInsideOne`.)

The old behaviour stays *measurable* rather than merely described: `Coplanarity.SINGLE_PLANE` puts
every ring in one plane whatever its geometry says, which is exactly what the single-axis code did.
Every "before" claim in this document is asserted against it, including the rendered one.

## The convention note, resolved

*Was: two implementations, two conventions, and hole support impossible in one of them. Unified
2026-08-03.*

`EarcutFaceTriangulator` used to solve the same problem the other way round: it projected on the
**mirror** pair for the y-dominant case and then flipped each returned triangle back against the 3D
face normal. Both landed in the same place and both were correct, and the old version of this section
noted that the after-the-fact flip "is only safe because `EarcutFaceTriangulator` has no hole
support".

> **Corrected 2026-08-04, and this correction is the point of the paragraph.** This section used to
> restate the note "more strongly", as: *"`FloatEarcut` decides which of the rings it is handed is the
> outer one from the sign of its projected area (`FloatEarcut.kt:705#clockwise == (signedArea`), so a mirrored frame inverts the
> hole-versus-outer decision before any triangle exists to flip. The convention and the absence of
> holes were the same fact."* That is **false**, and it was the stated justification for unifying the
> two triangulators, which makes it worth a paragraph rather than a silent edit.

What the code does. `earcut(data, holeIndices, dim)` slices the flat vertex array by **array
position**: `outerLen = holeIndices[0] * dim` (`FloatEarcut.kt:19#val outerLen = if (hasHoles)`), the outer ring is `[0, outerLen)`
(`:21`), and each remaining slice is a hole (`:484`–`:492`). No area is consulted to make that
decision. `linkedList` (`:705`) *does* read `signedArea`, but only to choose a **traversal direction**
against a target its caller supplies — `true` for the outer ring, `false` for every hole — which is
what normalises the winding of everything handed in.

So a mirror flips every ring's area sign *equally* and cannot reorder outer and hole. What it changes
is the handedness of the frame, and therefore the facing of every triangle that comes back — which the
old `EarcutFaceTriangulator` compensated for correctly, holes or no holes. The measurement is
`src/jvmTest/kotlin/afield/geometry/path/FloatEarcutOuterRingTest.kt`: all four windings of a square and
its hole give the same `8400` annulus, swapping the *array order* changes the answer, and mirroring the
frame keeps the `8400` while flipping the sign of every triangle.

The honest justification for having one implementation is therefore the ordinary one, and it is still
a good one: two conventions for the same question, one of which requires every caller to remember a
compensating flip, and a hole ring is one more thing for a caller to get wrong. `EarcutFaceTriangulator`
*gained* hole support because it became an adapter over code that already had it — not because the old
convention forbade it.

The claim also reached `f531b1804`'s commit message, which cannot be amended. It is wrong there too.

So there is now one implementation — `PlanarTessellation` — and two thin adapters over it:

| | |
|---|---|
| `FLine.tessellate` (`FLine.kt:1019#fun tessellate`) | flattens and sanitises, then packs each returned polygon's own vertices |
| `EarcutFaceTriangulator` (`polytope/FieldAdapters.kt:214#object EarcutFaceTriangulator`) | reads a `Realization3` and maps the returned `(ring, vertex)` references back to realization indices |

`EarcutFaceTriangulator` therefore *gained* hole support, through a new
`HoleAwareFaceTriangulator` (`polytope/FieldAdapters.kt:184#interface HoleAwareFaceTriangulator`) that adds
`triangulate(outer, holes, realization)` without disturbing the existing `fun interface
FaceTriangulator`. Holes are still not reachable from `PolyhedralObject.triangulate`, because a
`faceCycle` is a single cycle and the topology has no notion of a hole in a face; the capability is
for callers that know their own boundary rings, and `EarcutFaceTriangulatorHolesTest` is what makes
it a capability rather than a claim.

**This is not the "do not unify the independent flatteners" case**, and the resemblance is close
enough to be worth saying out loud. That standing note is about curve *flattening* — `PathFlattener`
and friends, turning a cubic into line segments, where the implementations differ in tolerance model
and in what they are allowed to allocate. Nothing here touches that: `FLine.tessellate` still calls
`uniform_linearize`, `EarcutFaceTriangulator` still reads a realized face cycle, and neither
flattener moved. What was unified is the triangulation of an already-flat ring set, where the two
copies had disagreed about the handedness of the projected frame for years without either being
obviously wrong.

## And the client-side half

*Was: a naive JS fan. Fixed 2026-08-03, in the same pass.*

The three.js geometry call —
`ThreeJsViewer.kt:1125#f.tessellate(samplesPerCubic)`, inside
`appendFilledMesh` — is only half the story for the three.js viewer, because `editable = true`
**re-triangulates client-side**. It has to: the user drags points, and the fill has to follow between
server round-trips.

It did that with a naive fan over each subpath's boundary. No holes, no projection, no concavity. So
the same filled FLine came back with different holes *and* different facing depending on a flag that
is supposed to be about editing — a hole ring drawn as a solid quad on top of its own face, a face in
a non-dominant plane drawn solid where the server dropped it, a concave ring filled outside itself.

`tessellateCoplanarGroups` in `threejs_viewer.html` is now the same rule, transliterated: Newell
normals, greedy clustering on the same two dimensionless tolerances, the right-handed projected pair,
per-group hemisphere, nesting inside a plane, and `THREE.ShapeUtils.triangulateShape` — upstream
earcut, so the winding normalisation the frame compensates for is the same property. One fill mesh per
*polygon* rather than per subpath, so a hole ring contributes to its outer ring's mesh and gets none of
its own.

Being written twice is a real cost. The reason to pay it, rather than shipping the server's
triangulation in the payload, is that a dragged point must not wait for a round-trip to re-fill.

### Guarding the seam by *running* the JavaScript

*2026-08-04.* The first guard on this seam was `ThreeJsEditableFillParityTest`, which asserts that
`editable = true` and `editable = false` report the same `meta.triangles`. Both sides of that assertion
are computed in Kotlin, so **the JavaScript never ran**, and it could not have caught either of the two
defects found in this neighbourhood within hours of the seam landing (`d3d81fee1`, `bf65e10e3`). It
still earns its place — `meta.triangles` is worth pinning — but it is not the differential.

`src/jvmTest/kotlin/afield/graphics/three/ViewerJavaScript.kt` is. It lifts a **marked region** of
`threejs_viewer.html` as text and evaluates it on **GraalJS**, which is already a first-party dependency
(`build.gradle.kts:979`, and `afield.lang.morpho.MorphoRuntime` is the established idiom). A region is
delimited by two comments and nothing else:

```
// [viewer-region planar-tessellation] BEGIN
…
// [viewer-region planar-tessellation] END
```

and the extractor **throws if a sentinel is missing**, so deleting the markers turns a passing test red
rather than vacuous. Two rules keep a region liftable, both asserted by `ViewerJavaScriptRegionTest`
rather than requested: no DOM, and no `THREE` beyond `Vector2` and `ShapeUtils.triangulateShape`.

There are two marked regions, and the second one is the evidence that the generality earned its keep.
`ViewerJavaScript.KNOWN_REGIONS` is the inventory; `ViewerJavaScriptRegionTest` iterates it, so a third
region is found, unique, liftable and evaluable without anyone writing those four tests again.

| region | duplicates | pinned by |
|---|---|---|
| `planar-tessellation` | `PlanarTessellation` — clustering, frame, hemisphere, nesting | `ThreeJsViewerTessellationParityTest` |
| `cubic-sampling` | `FLine.uniform_linearize_cubic` — the cubic editable mode re-samples client-side | `ThreeJsViewerCubicSamplingParityTest` |

The cubic pair are also the one place the two sides **deliberately disagree**: `EDGE_SAMPLES` is 24 and
`Box.threeLines`'s `samplesPerCubic` default is 48, and nobody passes either, so a curved stroke is
drawn at half the resolution with `editable = true`. That is characterised, with its measured
consequence, rather than changed. Adding that region cost two comments in the HTML and one test file.

`ThreeJsViewerTessellationParityTest` then runs ~60 ring sets — every case that ever bit, each also
rigidly rotated three ways — through both implementations and compares them **triangle for triangle**.

Two things about that comparison are worth knowing before extending it.

* **The shimmed `THREE.ShapeUtils.triangulateShape` is `FloatEarcut`.** This bullet used to justify that
  by *necessity* — the viewer's three.js came from a CDN, and the only in-repo copy was an incomplete
  vendoring that could not be loaded at all. **That reason expired on 2026-08-15** and the sentence
  stating it outlived it: `533918561` replaced the CDN import map with a vendored one, and `90230b1f4`
  moved it to r184 (since r187). Every clause of the old justification is now false — there is no CDN import
  (`threejs_viewer.html:488#/vendor/three/0.187.0/three.module.js`), the copy it called incomplete no
  longer exists, and the `src/commonMain/resources/vendor/three/0.187.0/three.core.js` whose absence was
  the whole argument is committed. A shim over the real `ShapeUtils` has become possible.

    It is still deliberately not what runs, for reasons that are now positive rather than forced —
    `ViewerJavaScript`'s KDoc gives the same three. Earcut is upstream on **both** sides and is not what
    drifts; the duplicated logic is the clustering, the frame, the hemisphere, the nesting and the
    `refs` index bookkeeping. Holding the triangulator fixed makes the comparison exact **triangle for
    triangle** rather than a count. And the shim can check a claim the real one cannot — see the next
    bullet. What stays uncovered is float32-versus-float64 inside earcut itself, which is what the
    browser captures below are for.
* **The shim checks a claim the viewer only asserted in a comment**: that the rings are pre-sanitised,
  so three.js's `removeDupEndPts` finds nothing to pop and cannot shift the `refs` indices. Every ring
  handed to the shim is now checked for a repeated final point.

And it can go red. Four counterfactuals rewrite the region's *text* — never the shipped viewer, and a
rewrite that matched nothing is refused — and each asserts the differential fails and then passes again
on the shipped source:

| counterfactual | what it reproduces |
|---|---|
| one polygon per subpath, fanned, holes ignored | `bf65e10e3`, the fan `editable = true` used to be |
| `(x, z)` for a y-dominant face | defect 1 above, the mirrored pair |
| one hemisphere for the whole plane | defect 3 above |
| both tolerances to `Infinity` | the pre-`f531b1804` single plane — and this one must *equal* `Coplanarity.SINGLE_PLANE`, not merely differ from the default |

### And the pixels, which found two more defects

A differential is a statement about numbers. `dev_docs/agents/artifacts/threejs_js_harness/` is the
statement about pixels: a replayable four-box transcript
(`agents/transcripts/docs_capture/threejs_editable_fill_pixels.yaml`, run at
`applied=9 skipped=0 errors=0`) showing the client's own triangulation of the three-plane holed line
next to the server's — same picture, same `24 tri` — plus the overlapping pair that used to hang, and a
curved petal pair drawn through the client's own cubic sampler. There is also the earlier before/after
pair in
[`agents/artifacts/tessellate_facing/multi_plane_fill_demo/`](agents/artifacts/tessellate_facing/multi_plane_fill_demo/README.md).

Making those captures is what found the second defect on this branch. Two of three panes were
permanently blank and the third was fine, and the only difference between them was an **apostrophe in a
display name**: `Box.threeLines(name = …)` put the view uid into a *single-quoted* `src` attribute
unescaped, so `name = "the client's own triangulation"` closed the attribute at the apostrophe, the
iframe loaded with no `uid`, and the viewer sat on `waiting for data…` forever with nothing in the
console, the server log, or the box output. Percent-encoded now (`threeViewerIframeSource`,
`ThreeJsViewerIframeSourceTest`), and the transcript keeps the apostrophe deliberately.

Both defects — that one and the depth-walk hang — were in code that had already been reviewed,
documented, and declared guarded. That is the argument for a test that runs the thing, in one sentence.

That count found a second thing on the way: `meta.triangles` for editable mode was itself a fan
estimate, `boundaryPoints - 2` per subpath, so the viewer's own HUD said `12 tri` for a line that the
same viewer with `editable = false` called `24`. It runs `FLine.tessellate` now.

Left alone deliberately: the selection and hit-test overlay still fans each subpath
(`buildFaceGeometry`). That is a *picking* proxy rather than a rendering of the fill, and a hole ring
is a legitimate thing to want to click on, so per-subpath is the right shape there. It is imprecise
for a concave ring — a separate question about hit testing, not about fills.

## And a dead loop in `FloatEarcut`

Found by the first two-hole test that had ever been written against it, and unrelated to any
projection.

`findHoleBridge` (`FloatEarcut.kt:586#private fun findHoleBridge`) implements David Eberly's bridge search: cast a ray left from
the hole's leftmost point, take the intersected edge, and then — this is the second half — walk the
outer ring looking for vertices inside the triangle formed by hole point, intersection and endpoint,
choosing the one at the minimum angle. Upstream that walk is a `do … while (p !== stop)` starting at
`p = m` with `stop = m`. Field's port had it as `while (p !== stop) { … }`, so with `p` and `stop`
both `m` **the body never executed once**. The refinement pass was dead code.

The symptom needed two holes in a diagonal arrangement to show: a 100x100 square with a 20x20 hole
low-left and a 30x30 hole high-right came back as 13 triangles instead of 14, with overlapping
bridges, measuring 9000 instead of 8700. One hole was always fine, which is why nothing noticed —
`FLine.tessellate` had no hole test at all before 2026-08-02, and typography extrusion
(`typography_field.kt:342#FloatEarcut.earcut`) is the only other caller. A letter with two counters (`B`, `%`, `8`) was
in the blast radius.

Fixed at `FloatEarcut.kt:629` by restoring the `do … while`. All 1283 `jvmTest` cases stay green, and
the cube render is byte-identical before and after, so nothing single-holed changed.
