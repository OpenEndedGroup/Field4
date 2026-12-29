# Typography as geometry — implementation notes

Public-facing worked example: [`public/docs/typography_examples.md`](../../public/docs/typography_examples.md).
This file is the *why*, for whoever changes the code next.

| file | what is in it |
|---|---|
| `src/jvmMain/kotlin/afield/graphics/text/typography.kt` | the values: `Typeface`, `Glyph`, `GlyphContour`, `TextLayout`, `PlacedGlyph`; the `PathIterator` walk; layout; `onCurve`; word wrap |
| `src/jvmMain/kotlin/afield/graphics/text/typography_field.kt` | the bridges: → `FLine`, → `TriMesh`, → `ScalarField3D`, → `Img`, → points; the two figure helpers |
| `src/jvmMain/kotlin/afield/graphics/text/fontmaking.kt` | `makeFont`: glyphs, steps of rules, the Kotlin run of those rules (`trace`), the trace figure and the type tester |
| `src/jvmMain/kotlin/afield/graphics/text/fontcompiler.kt` | the file: cubic to quadratic outlines, `GSUB`, `COLR`/`CPAL` and the required tables |
| `src/jvmMain/kotlin/afield/examples/stdlib/TypographyGallery.kt` | `FIELD_TEST stdlib.typography.gallery`, twelve PNG panels, four of them control-armed pairs |
| `src/jvmTest/kotlin/afield/graphics/text/TypographyTest.kt` | 38 assertions, cross-representation or control-armed |
| `dev_docs/agents/transcripts/typography_worked_example.yaml` | eight-box loadable demo, in `DemoTranscriptExecSmokeTest.EXECUTE` |
| `public/docs/assets/typography_examples/*.png`, `kinetic.mp4` | the public page's figures — **not** committed by hand: nine `diffstatic_runner` fences that the docs build executes in a live Field (`uv run --group docs python tools/build_zensical_docs.py --page typography_examples.md`) |

## The three decisions

### 1. Text space is y-down

Glyph and layout coordinates are x right, **y down**, origin on the first baseline, units = the
typeface's point size. That is AWT's own glyph frame *and* the frame Field's 2D outputs already use
(`Rect`'s y grows downwards, `rpc.kt:1063`), so a layout handed straight to `Box.lines` or
`showText` reads the right way up with no transform anywhere.

The cost is paid once, at the 3D boundary: `toMesh(yUp = true)` mirrors y, which reverses winding, so
it composes `transformed { … }` with `flipped()`. Nothing else in the family flips anything.

### 2. Winding is decided, enforced and asserted

> Signed area `½Σ(xᵢyᵢ₊₁ − xᵢ₊₁yᵢ)`: **outer rings positive, holes negative.** Nesting depth (how
> many other rings of the same glyph contain this one) is authoritative; a ring whose sign disagrees
> is reversed.

`isoContourFLines` in `contours.kt` is the counter-example — its winding is arbitrary and every
consumer downstream copes. Here the convention is load-bearing rather than tidy: **Skia and Java2D
both fill non-zero**, so the counter of an `o` is a hole exactly because its ring cancels its bowl.
`toContours(honourHoles = false)` exists to demonstrate the alternative, and nothing in Field should
call it outside the gallery and the test.

Two independent computations are compared to keep it honest: depth from point-in-polygon containment,
sign from the shoelace formula. `TypographyTest.holesAreNegativeAndOutersArePositive` checks all of
them across three faces and 66 characters.

### 3. The handles are the API

`PlacedGlyph` carries mutable `offset` / `rotation` / `scale` / `pivot`, and `pivot` defaults to the
glyph's *visual-bounds centre*, so `rotation = 0.3` spins a letter about itself. `TextLayout` is
therefore immutable in structure and mutable in handles — computed once, animated many times — and
`onCurve` is nothing but a routine that sets them from an `FLine`'s arc-length cursor. `copyLayout()`
is what lets `onCurve` return a copy.

## Why the `PathIterator` walk is hand-rolled

`FLinesAndJavaShapes.javaShapeToFLine(Shape, AffineTransform?)`
(`src/jvmMain/kotlin/afield/geometry/path/java2d/FLinesAndJavaShapes.kt:2188`) already converts a Java2D shape to
an `FLine`, and it is not enough: it flattens the **whole** shape into one `FLine` with no per-ring
handle, so there is nowhere to compute nesting depth and no way to reverse a single contour without
touching the others. Winding control is the entire point, so `ringsOf` parses the iterator into
per-ring segment lists first. From there a ring can be flattened, measured, reversed and re-emitted
independently, which is what guarantees `Glyph.contours[i]` and the `i`-th subpath of `Glyph.outline`
describe the same curve in the same direction (`TypographyTest.outlineSubpathsMatchTheClassifiedContours`).

Two details from that function are matched deliberately: quadratics are promoted to cubics (exactly —
`FLine` has no quadratic node), and `SEG_CLOSE` becomes an explicit closing `lineTo` rather than a
`Close` node, so there is one representation and no special case for `FLine.tessellate`'s ring
sanitiser to trip over.

## Making fonts

`makeFont` (`fontmaking.kt`) keeps glyphs and rules as values; `FontCompiler` (`fontcompiler.kt`) writes
them as one TrueType file, from the OpenType specification. `MadeFont.trace` runs the rules in Kotlin and
never looks at the compiled tables, so it serves as the reference for them.

### Which engines apply which features

A probe font with one contextual substitution under each of fifteen feature tags, measured 2026-12-28 on
macOS 27.2:

| engine | applied without being asked |
|---|---|
| `Font.layoutGlyphVector`, GraalVM 25.0.4 | `ccmp` `locl` `rlig` `calt` `clig` `rclt`; `liga` only with `TextAttribute.LIGATURES` |
| CoreText | `ccmp` `locl` `rlig` `calt` `liga` `clig` `rclt` |

In Chromium 159, Firefox 159 and WebKit 27.2 (Playwright builds), an adder was set as 300 sums and compared
with the typed answers pixel by pixel:

| CSS | `calt` | `ccmp`, `rlig` |
|---|---|---|
| none | all three | all three |
| `font-variant-ligatures: none` | none | all three |
| `text-rendering: optimizeSpeed` | Firefox only | all three |
| `letter-spacing: 1px` | Firefox and WebKit | all three, with a gap at every zero-width glyph |

`rlig` is therefore the default feature.

### How a step is compiled

A step is one lookup: chaining context (type 6, format 3), one subtable to a rule, in the order written.
The engine's own scan supplies the semantics: first subtable that matches, then on from the end of what it
wrote, with backtrack read from the output. `leave` is a rule with no lookup records. `fromEnd` is a reverse
chaining lookup (type 8). All subtables go through extension lookups (type 7), because the 30-place adder is
120 KB and overruns 16-bit offsets.

- A class in the output that does not follow the input class OpenType would pair it with is expanded into
  one subtable per glyph. `x + y becomes y + x` costs that.
- When a rule shortens the run, the single substitutions to the right are recorded before the ligature, while
  their sequence indices still count from the start of the match.
- A rule cannot delete. The specification forbids an empty multiple substitution, so `blank` glyphs of zero
  width stand in.

### Traps

- **AWT tells fonts apart by full name.** `Font.equals` compares name, style and size, and the layout
  cache is keyed by it. A font made again under the same full name shows its old glyphs. The compiler puts a
  digest of the other tables in name record 4 (and 3), and leaves the family name alone.
  `aFontMadeAgainUnderItsNameShowsItsNewGlyphs` holds this.
- **Chromium keeps old shaping while somebody types.** It reuses the glyphs before the cursor back to the
  last place no matched rule reached across. A rule waiting for its last character has not matched, so typing
  `=` after `99+1` left the sum unanswered until the text was laid out again. The compiler's first lookup
  (`holdTogether`) changes nothing and matches every pair of typed neighbours the rules mention, which marks
  them as belonging together. With it, 120 random edits of each of three fonts in each of the three browsers
  matched the same text laid out whole.
- `Font.createFont` refuses a file with no full name ("Font name not found").
- `Glyph.toFLine()` is stroked by default, so a glyph drawn from it is a hairline outline. Pass
  `filled = true, stroked = false`, or use `Glyph.outline`.

### The figures' own lettering

Labels in `showTrace` and `typeTester` are Field's Iosevka, from the `IosevkaField-Light.ttf` in its resources
(`Typefaces.field`): outlines in a trace, the whole 76 KB file inside a tester's page. Neither looks for an
installed font. A Mac that has Iosevka installed would hide that mistake, so it was checked by taking the
embedded copy out of a page: the labels then fall back and change width in Chromium, Firefox and WebKit.

### Limits, measured

HarfBuzz is uharfbuzz 0.57, Java is `java.awt.Font` on GraalVM 25.0.4 (it bundles its own HarfBuzz), and
CoreText is macOS 27.2.

| limit | HarfBuzz | Java | CoreText |
|---|---|---|---|
| glyphs one rule replaces | 64; a rule for 65 never fires | the builder refuses 65 | 64 with a chained rule, over 200 with a ligature |
| glyphs a rule looks at on one side | at least 1000 | at least 1000 | at least 1000 |
| glyphs grown from one typed character | 10,000 worked; 100,000 failed | not measured | stops at 262 |

The builder refuses the first at 65 (`LONGEST_RUN`) and the second past 1000 (`FARTHEST_LOOK`, which is as far
as anyone has looked, not where an engine stops). It does not check the third: a font that grows one
character past 262 glyphs is right in `trace` and in browsers, and cut short in Mac programs.

What agreed with what:

| check | size | disagreements |
|---|---|---|
| random rules on random strings, `trace` against HarfBuzz and CoreText | 400 fonts, 60 strings each | 0 |
| the 12-place adder against integer addition, HarfBuzz and CoreText | every pair from 0 to 999, and 100,000 random pairs of up to 12 digits | 0 |
| adders of 3, 30, 31, 60 and 100 places, HarfBuzz and CoreText | 3,004 sums each | 0 |
| up to 1,000 sums on one line, HarfBuzz and CoreText | 7 lines | 0 |

`FontMakingTest` repeats smaller versions of these against Java.

The adder's cost grows with about the cube of `places`. One sum at full length takes HarfBuzz 0.13 ms at 12
places (37 KB), 1.1 ms at 30 (119 KB), 8.7 ms at 60 (348 KB) and 35 ms at 100 (834 KB).

The sorting font's pass is not a bubble sort's: a pair that trades places is written, and the scan goes on
after it, so the larger letter moves one place a pass and not to the end. The passes that sort every order of
*n* different letters, by trying them all:

| letters | 6 | 7 | 8 | 9 | 10 | 11 |
|---|---|---|---|---|---|---|
| passes | 7 | 8 | 9 | 11 | 12 | 13 |

### Not made

No kerning or other positioning (`GPOS`), so letters taken from a typeface lose its kerning. Characters
above U+FFFF are not mapped. `showText` draws outlines, so it does not show a font's colours; `typeTester` and `MadeFont.toFLines` do.

### Glyphs that carry a ground

`chain_marbled_alphabet.md` makes fonts whose glyphs are cells of one repeating picture. What it needed:

- **Shared layers.** The compiler writes a colour layer once however many glyphs use it (`COLR` layers are only glyph numbers), and `FontMaker`
  works out each distinct shape once. Without the second, 570 glyphs with a ground of four combed inks took 100 s of Java `Area`
  unions on a busy machine.
- **`plain`.** The base glyph of a `COLR` glyph is what a program without colour draws. The union of the layers is a solid block for a
  glyph with a ground, so the letter alone is passed instead.
- **Edges.** With glyphs cut exactly at the cell, the background shows as a hairline wherever a cell edge falls between pixels. Letting each
  cell run on under the next removes that and leaves a fainter line: where ink B lies on ink A, both are half covered at the cut, so
  a quarter of A comes through B. `MarblingBath.tile` leaves A out under B close to the cut. `MarblingTest.tilesMeetWithoutALine` compares
  the three with the sheet drawn whole.
- **Firefox crops the overhang at the end of a line** to the advance width and the plain outline. Between letters nothing is lost.

## The mesh bridge, and why it is not `extrudeMesh`

`extrudeMesh` (`mesh_generate.kt:619`) and `triangulatePolygon` (`:547`) both state that holes are not
supported. A letter is a ring system, so `toMesh` does its own thing:

- caps through `FloatEarcut.earcut(data, holeIndices, 2)` (`afield/geometry/path/FloatEarcut.kt:17`), the
  same triangulator `FLine.tessellate` uses;
- walls built from the **identical flattened vertices the caps indexed**, which is the whole trick:
  cap and wall share vertices, every edge gets exactly two faces, and the result is watertight;
- orientation *derived*, not repaired. Every cap triangle is measured and emitted with the winding
  that faces its own cap; every wall quad uses `(eᵥ, −eₓ)`, which is the outward side of any ring
  under this convention (an outer ring runs CCW so its interior is on the left; a hole runs CW so the
  *material* is on the left too — one formula, both cases). Nothing calls `fixWinding()`, which is
  what makes `signedVolume() > 0` a real check rather than a restatement.

**`toMesh` attaches no normals, on purpose**, exactly as `extrudeMesh` leaves them off. `flatShaded()`
un-welds every triangle into its own three vertices, so a mesh that has been through it is no longer
topologically anything — `isWatertight()` and `genus()` would be answering about the render copy.
Measure topology first and shade only at the render boundary. `toMesh` therefore returns the welded
mesh and leaves flat shading to render-only copies.

## The SDF bridge

`distanceField` is a brute-force grid (nearest point over every segment of every ring, with a
bounding-box reject per ring) sampled bilinearly, because the honest per-query answer costs a few
thousand segment tests and `marchingCubes` at resolution 96 asks a million times. Outside the grid the
nearest edge value plus the distance to the box keeps the field monotone, so a marcher finds no
spurious surface out there.

`toSdf` delivers **normalised, y-up, origin-centred** coordinates — ascent becomes 1.0 — because that
is the scale `boundsAround()` and the `sdf*` primitives already speak. The z extrusion uses the exact
prism formula `min(max(d, dz), 0) + |(max(d,0), max(dz,0))|` rather than `max(d, dz)`, which matters
as soon as you `.rounded()` or smooth-union it. And the returned lambda only ever *reads* its
argument, per `mesh_sdf.kt:61-66` — the marcher reuses one scratch `Vec3`.

Sign convention is `mesh_sdf.kt`'s (negative inside), which is the opposite of
`GlyphContour.signedArea`'s. Not an inconsistency: an area's sign says which way a ring runs, a
distance's sign says which side of the ink you are on.

## The raster bridge

`rasterizeText` is an analytic-in-x, supersampled-in-y scanline fill with both fill rules
(`TextFillRule`). Deliberately not `Graphics2D.drawString`, for two reasons and the second is the
important one:

1. `imaging_field.kt:417-425` forbids in-process AWT text rendering (AppKit versus GLFW's main run
   loop) — which is why `montage` captions with a 5×7 bitmap table.
2. A PNG from AWT's rasteriser would be evidence that *AWT* can draw text. Filling the contours this
   family extracted makes a legible PNG evidence about the extraction.

Both rules are exposed because they disagree on broken input and agree on correct input, which is a
cross-check you can run in a test (`fillRulesAgreeOnCorrectlyWoundRings`, worst per-pixel difference
`0.0`) and see in a figure.

## The `-XstartOnFirstThread` trap

**Read this before changing `Typefaces.warm`.** Measured 2026-07-30: in a JVM started with
`-XstartOnFirstThread` that is not pumping its run loop, the first `Font.createGlyphVector(...)`
*never returns*. The sampled stack:

```
sun.font.CFontManager.loadFonts <- sun.font.SunFontManager.findFont2D <- java.awt.Font.getFont2D
  <- sun.font.StandardGlyphVector.<init> <- java.awt.Font.createGlyphVector
```

`CFontManager.loadFonts` dispatches to the process's **first** thread and waits. macOS GLFW requires
`-XstartOnFirstThread`, so `requiredAgentJvmArgs` passes it to every jvm-main child
(`src/jvmMain/kotlin/afield/app/server/agent_backdoor.kt:856`) — and a child that opens no window never services
that dispatch.

> A JVM that wants glyph outlines and passes `-XstartOnFirstThread` must also pass
> `-Djava.awt.headless=true`, **set before any AWT class initialises**. Headless AWT does not route
> the font manager through the main thread at all.

`requiredAgentJvmArgs` now passes it unconditionally, right next to `-XstartOnFirstThread`, the way
`requiredRunJvmArgs()` in `build.gradle.kts` always has for the app JVM. Before that it did not, and
the per-gallery `System.setProperty("java.awt.headless", "true")` calls were the only thing standing
between an entrypoint and a wordless figure — which held exactly as long as every author remembered
the line. `PetriGallery` never had it, and `PetriVisual.label` treats a missing font as "draw the
diagram without names", so the petri gallery wrote twelve captionless SVGs and exited 0 for as long
as that was true. The galleries keep their `setProperty` lines: they also cover an IDE run
configuration or a hand-rolled `java` line, neither of which goes through the backdoor.

Where that leaves each caller:

| context | state |
|---|---|
| jvm-main children | fine — `requiredAgentJvmArgs` passes `-Djava.awt.headless=true`, so an entrypoint no longer has to know |
| jvm-main galleries | fine twice over — most also set the property in the first line of `main` |
| `DemoTranscriptExecSmokeTest` | fine — now sets it too, first line, with the reasoning inline. Verified not to disturb any of the 30 pre-existing demos |
| `jvmTest` | fine — Gradle's test JVM has no `-XstartOnFirstThread` |
| an interactive Field window | **expected** fine (`glfwPollEvents` pumps the run loop) but **not covered by a test** |
| any other headless JVM with the GLFW flag | needs the property; `warm()` throws in 4s with the flag in the message |

One more lesson, which is not about typography: a caller that swallows `warm()`'s exception turns a
diagnosable failure back into a silent one. `warm()` throwing is only useful if somebody reads it.
`PetriGallery.writeFigure` is the shape that works — it compares each figure against the same
drawing rendered with `labels = false` and fails when they are byte-identical, so "this JVM has no
fonts" cannot pass as "this net has no names".

Two designs were tried and removed, so nobody re-tries them:

- **`System.setProperty("java.awt.headless", "true")` from inside `warm()`** — far too late. By the
  time a box runs, something (Skiko, `BufferedImage`, `ImageIO`) has latched AWT already, and the
  property is only read once.
- **Falling back to running the probe inline on the caller's thread** — the caller is not the first
  thread either, so it hangs just the same. Worse than throwing.

`warm()` therefore throws rather than blocks. `imaging_field.kt`'s rule is that a stdlib call every
box might make must not be able to take the process down; a hang can, a diagnosable exception with a
sampled stack (`Typefaces.lastWarmStall`) cannot.

`Typefaces.available()` is split out from `warm()` for a related reason: `GraphicsEnvironment` is a
second and heavier hazard, and only family *enumeration* needs it. Loading a face by name, laying out
and extracting outlines all avoid it, so a live box never pays for it unless it asks for the list — or
passes `strict = true` to `named()`, which is the same question in disguise.

## Verification

| what | how | result |
|---|---|---|
| module compile | `./gradlew compileKotlinJvm compileTestKotlinJvm` | clean, no new warnings |
| structure | `./gradlew jvmTest --tests afield.graphics.text.TypographyTest` | 38 / 38 |
| pixels | `python3 tools/run_field_tests.py --id stdlib.typography.gallery --port 952x` | 12 / 12 panels, all inspected by eye |
| the demo, through the real engine | `python3 tools/run_field_tests.py --id examples.demo-transcript.exec --port 952x` | `PASS typography_worked_example (applied=16, output lines=32)`; 31 demos green |
| the loadable document | `python3 tools/run_field_tests.py --id examples.agent-transcripts.materialize --port 952x` | green after regenerating `public/docs/assets/agent_transcripts/typography_worked_example/` |

The gallery asserts before every write — ink fraction in range, the control arm actually differing,
genus and watertightness, the resampler scaling with spacing — so a panel that produced a plausible
blank fails the test instead of shipping.

## Open ends

- **The RectSL letter font** (backlog, 2026-07-20: "a rect *letter*-font so axis TITLES / series
  NAMES become possible — numerals-only is the one real limit") is still open. This family is the
  supply side of it: `GlyphContour` polygons at a small size are exactly what a rect font needs. The
  remaining work is on the RectSL side.
- **Font features** beyond kerning — OpenType `liga`, `smcp`, variable-font axes — are whatever
  `Font.deriveFont(attributes)` gives you and nothing more. `Typeface.awtFont` is public so you can
  reach them; there is no first-class API.
- **Bidi and complex scripts.** `layoutGlyphVector` is called with `LAYOUT_LEFT_TO_RIGHT`. Arabic and
  Devanagari will produce glyphs but not correct text.
- **`onCurve` on a closed path** does not wrap: a glyph past the end is clamped (or extrapolated along
  the end tangent with `clampToPath = false`). Sizing the circle to the layout is the idiom, and it is
  what the docs page does.

## Current rendering invariants

### Arc-length placement on changing curves

`PathFlattener.emitCubicFrame` enforces `minSubDiv = 3`, clamped against `maxSubDiv`. The floor keeps
near-straight cubics represented by enough segments for `Cursor.d`, `Cursor.setD`,
`FLine.sampleByDistance`, `byDashing`, and `Typeface.onCurve` to preserve arc-length spacing while a
curve changes. `stdlib.typography.gallery` checks both fixed-curve marching and morphing-curve
continuity.

### Topology is measured on welded meshes

`Box.showMesh`, `Box.showMeshGrid`, and `TriMesh.toHTML()` compute topology from the mesh they receive.
Callers that publish topology therefore pass the welded mesh. Render bridges create flat-shaded
copies internally when needed; a flat-shaded copy is not used for `isWatertight()`, `genus()`, or
caption generation.

The transcript YAML is the source for materialized typography examples. After editing it, regenerate
the committed mirrors with `examples.agent-transcripts.materialize` and execute the transcript smoke
before accepting the change.

`TypographyGallery.renderPng` does not publish topology. The public mesh figures pass welded meshes
to `showMesh` / `showMeshGrid`; `typography_examples/mesh.png` therefore reports the extruded `o`,
`l`, and `mesh` as watertight. The SDF figure can correctly report open boundary loops when marching
cubes intersects the sampling bounds.

The mesh regression tests intentionally assert the topology difference between welded and
flat-shaded representations. Keep those assertions when changing the render bridge: they ensure
render-only vertex expansion never becomes the source of topology claims.
