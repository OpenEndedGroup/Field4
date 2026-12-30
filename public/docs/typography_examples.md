# Typography as geometry — a string becomes contours

Field can turn a string into geometry by reading the font's Bézier outlines. You can extrude,
march, sample, cluster or animate a word like any other shape. Every function used below is
listed, with its documentation, in the [Graphics](reference/graphics.md) reference.

<div class="field-data-table" markdown>

| what you want | where it is |
|---|---|
| a font at a size; a glyph's rings; a laid-out string with per-glyph handles | `typography.kt` — `Typeface`, `Glyph`, `GlyphContour`, `TextLayout`, `PlacedGlyph` |
| a font of your own, with rules that change the text | `fontmaking.kt` — `makeFont`, `MadeFont`, `ShapingTrace`; [Making a font](#making-a-font) |
| text on a curve, word wrap, measuring | `typography.kt` — `TextLayout.onCurve`, `textCircle`, `wrapText`, `textWidth` |
| letters → `FLine`, `TriMesh`, `ScalarField3D`, `Img`, point clouds | `typography_field.kt` |
| a figure in a box output | `typography_field.kt` — `Box.showText`, `Box.showTextGrid`, `TextLayout.metricsFLines` |

</div>

## Hello, legibility

Load a face, lay out a word, and fill its outlines into an image:

```diffstatic_runner {data-lang=kotlin screenshot="assets/typography_examples/word.png" wait="3.0" capture="box" open-outputs="true" w="1000" h="640" padding="14"}
:::static
val face = typeface("SansSerif", 140.0)
val word = layoutText("Handgloves", face)

// rasterizeText is a scanline fill over the contours this family extracted. Not drawString.
showImgGrid(
    "Handgloves — %d contours, %d of them counters, %.0f units wide"
        .format(word.contourCount, word.holeCount, word.advanceWidth) to rasterizeText(word, 1600, 380),
    columns = 1,
    cellSide = 900,
)
```

![The word Handgloves in white sans-serif on black, every counter open](assets/typography_examples/word.png)

`rasterizeText` fills the word's contours itself rather than asking the system to draw text, so the
image is exactly the geometry the rest of this page works with.

## The winding convention, and the control arm

A counter (the hole in `o`, `e`, `a`, `B`) is only a hole if something says so. Field's text
contours follow one rule:

> A ring's signed area is \( \tfrac{1}{2}\sum_i (x_i y_{i+1} - x_{i+1} y_i) \) in text space. **Outer contours are positive; holes
> are negative.** Nesting depth, how many other rings of the same glyph contain this one, is
> authoritative: even depth is an outer ring, odd depth is a hole. A ring whose area sign disagrees
> with its depth is reversed on the way out.

Skia and Java2D both fill **non-zero** by default. A counter (the hole in a letter) survives because
its ring runs the other way and cancels the bowl. Take the convention away and the letters fill in.
In the middle cell below we've reversed the hole rings of the same outlines, using the same filler
and fill rule. `TextFillRule` is another name for `FLineFillRule`, the fill-rule type shared by
Field's renderers ([Overlaps and fill rules](afield_four_graphics.md#overlaps-and-fill-rules)).

```diffstatic_runner {data-lang=kotlin screenshot="assets/typography_examples/winding.png" wait="3.0" capture="box" open-outputs="true" w="1180" h="620" padding="14"}
:::static
:::fold one face, one window, so the three cells are strictly comparable
val face = typeface("SansSerif", 220.0)
val layout = layoutText("open", face)
val window = layout.bounds
:::endfold

// The control arm is one argument. Same filler, same NON_ZERO rule, same rings — only their
// direction differs, and NON_ZERO cancels a +1 outer against a −1 hole to leave a counter.
val withConvention = rasterizeText(
    layout,
    900,
    460,
    window = window,
    fillRule = TextFillRule.NON_ZERO,
    rings = layout.toContours(honourHoles = true),
)
val withoutConvention = rasterizeText(
    layout,
    900,
    460,
    window = window,
    fillRule = TextFillRule.NON_ZERO,
    rings = layout.toContours(honourHoles = false),
)

// EVEN_ODD counts crossings and ignores direction, depending on nesting parity instead. Over
// correct rings it must produce the IDENTICAL raster — two independent rules agreeing.
val evenOdd = rasterizeText(layout, 900, 460, window = window, fillRule = TextFillRule.EVEN_ODD)

:::fold measure the ink and the worst per-pixel disagreement, then draw the three cells
var worst = 0.0
for (y in 0 until withConvention.height) for (x in 0 until withConvention.width) {
    worst = maxOf(worst, abs(withConvention.at(x, y, 0) - evenOdd.at(x, y, 0)).toDouble())
}
// Captions are drawn by montage's own 5x7 bitmap table and are clipped to the cell, so keep
// them short enough to survive.
showImgGrid(
    "convention on — %.1f%% ink".format(100 * withConvention.inkFraction()) to withConvention,
    "convention off — %.1f%% ink".format(100 * withoutConvention.inkFraction()) to withoutConvention,
    "EVEN_ODD: max diff %.5f".format(worst) to evenOdd,
    columns = 3,
    cellSide = 380,
)
:::endfold
```

![The word open three times: counters open, counters filled solid, and counters open again under the even-odd rule](assets/typography_examples/winding.png)

The counters of `o` and `p` close up in the middle cell and the ink fraction rises to prove it. The
`e` survives in **both**, because its aperture is open to the outside: it was never a closed ring, so
there is nothing for a winding rule to get wrong.

The third cell is the cross-check. `EVEN_ODD` ignores direction entirely, so over correct rings it
must produce the *identical* raster, and the worst per-pixel difference printed in its caption is
`0.00000`. Reverse the hole rings and the two rules diverge, which makes `EVEN_ODD` a quick check on
rings you have built yourself.

## The rings themselves

This box draws the outer rings and the hole rings of `aeg` separately, then together, then filled:

```diffstatic_runner {data-lang=kotlin screenshot="assets/typography_examples/rings.png" wait="3.0" capture="box" open-outputs="true" w="1080" h="640" padding="14"}
:::static
val layout = layoutText("aeg", typeface("Serif", 240.0))

// Every ring of the layout, still classified: depth is containment, isHole is depth parity,
// signedArea is the direction that classification forced.
val rings = layout.toContours()

:::fold one closed FLine per ring, tinted by classification
val lines = rings.map { ring ->
    fline {
        data("m l+", ring.points)
        lineTo(ring.points[0].x, ring.points[0].y)
        color = if (ring.isHole) vec(1.0, 0.55, 0.28, 0.95) else vec(0.5, 0.82, 1.0, 0.95)
        thickness = 1.8
    } to ring.isHole
}
val signs = rings.joinToString(" ") { if (it.signedArea > 0) "+" else "−" }
showPlaneGrid(
    "outer rings — depth even, area positive (${rings.count { !it.isHole }})" to
        lines.filter { !it.second }.map { it.first },
    "hole rings — depth odd, area negative (${rings.count { it.isHole }})" to
        lines.filter { it.second }.map { it.first },
    "all ${rings.size} rings, signs $signs" to lines.map { it.first },
    "the same layout, filled" to layout.toFLines(filled = true, stroked = false, thickness = 1.0),
    columns = 2,
    cellWidth = 460,
    cellHeight = 250,
    window = layout.bounds,
)
:::endfold
```

![Four panels of the letters a e g: three outer rings, four hole rings floating where the counters are, both together, and the filled result](assets/typography_examples/rings.png)

Seven rings for `aeg`: three outer and four holes, because the double-storey `g` contributes two. In
the hole panel those four little loops float in space exactly where the counters are. A letter is a
ring *system*, and that panel is the system with its outer rings taken away.

## What layout decided

`layoutText` takes AWT's advances and kerning pairs and adds the things AWT does not do: `\n`,
letter-spacing, alignment, and a mutable transform handle per glyph.

```diffstatic_runner {data-lang=kotlin screenshot="assets/typography_examples/layout.png" wait="3.5" capture="box" open-outputs="true" w="1000" h="1160" padding="14"}
:::static
:::fold one face, and prose to wrap
val face = typeface("SansSerif", 120.0)
val prose = wrapText(
    "Type is geometry that happens to be legible, and legibility is the one test " +
        "a plausible looking picture cannot pass.",
    face.atSize(44.0),
    maxWidth = 620.0,
)
:::endfold

// Identity one: kerning off, no tracking — the line is the sum of its advances. Two different
// AWT paths (accumulated pen positions vs per-glyph metrics) that have to agree.
val plain = layoutText("minimum", face.withKerning(false))
val drift = plain.advanceWidth - plain.glyphs.sumOf { it.glyph.advance }

// Identity two: tracking adds one gap per INTER-GLYPH space, not one per glyph. The trailing gap
// nobody asked for is the classic off-by-one, and the advance boxes below show where it went.
val t = 0.16 * face.size
val tight = layoutText("TYPE", face)
val loose = layoutText("TYPE", face, tracking = t)

:::fold draw the metrics diagram, then the same wrapped paragraph in all three alignments
// Two figures, so two CHANNELS: a second display on the same channel replaces the first.
showPlaneGrid(
    "tracking 0 — %.0f units; advanceWidth − Σadvances = %.1e".format(tight.advanceWidth, drift) to
        (tight.metricsFLines() + tight.advanceBoxFLines() + tight.toFLines(thickness = 1.0)),
    "tracking 0.16em — %.0f units, i.e. exactly %d gaps × %.1f wider"
        .format(loose.advanceWidth, tight.glyphs.size - 1, t) to
        (loose.metricsFLines() + loose.advanceBoxFLines() + loose.toFLines(thickness = 1.0)),
    channel = "metrics",
    columns = 1,
    cellWidth = 880,
    cellHeight = 240,
    window = afield.app.protocol.Rect(-20.0, -face.ascent - 20, loose.advanceWidth + 40, face.lineHeight + 40),
)
showImgGrid(
    *TextAlign.entries
        .map { a ->
            a.name.lowercase() to
                rasterizeText(layoutText(prose, face.atSize(44.0), align = a, lineSpacing = 1.12), 700, 380)
        }
        .toTypedArray(),
    channel = "alignment",
    columns = 3,
    cellSide = 290,
)
:::endfold
```

![Two baselines of TYPE with ascent and descent guides and one advance box per glyph, the second visibly looser, above the same four-line paragraph set left, centred and right](assets/typography_examples/layout.png)

The first two panels diagram the *decisions* rather than the letters: `metricsFLines()` draws
baseline, ascent and descent, and `advanceBoxFLines()` draws one box per glyph, including for a
space, which has no glyph to draw and is why the boxes are useful. Compare the two rows and the
extra space is visibly *between* the letters and not after the last one.

Word wrap measures with the real layout, so it is correct for the tracking and kerning you are
actually going to use, and all three alignments come off the same wrapped string.

To lay words out by their grammar instead, with a parse drawn above and below them as FLines, see
[Sentence diagrams](sentence_diagrams.md).

## Text on a curve

`onCurve` does not distort a glyph. It looks the glyph's advance-box centre up at that **distance**
along the path, using `FLine.cursor()`'s arc-length table (the same machinery `sampleByDistance` and
`byDashing` use), and then sets that glyph's `rotation` and `pivot`. So the letters stay letters, the
spacing is even in distance rather than in curve parameter, and a multi-line layout follows the curve
in bands instead of collapsing onto it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/typography_examples/on_a_curve.png" wait="3.0" capture="box" open-outputs="true" w="940" h="1080" padding="14"}
:::static
:::fold a face, a string, and a cubic to bend the second one along
val face = typeface("SansSerif", 78.0)
val ring = layoutText("AROUND AND AROUND", face, tracking = 7.0)
val wave = fline {
    moveTo(0.0, 0.0)
    cubicTo(300.0, -240.0, 720.0, 240.0, 1020.0, 0.0)
}
:::endfold

// Size the circle to the text rather than the text to the circle: a circumference equal to the
// layout's width means the string closes exactly, with no gap and no overlap at the seam.
val circle = textCircle(radius = ring.advanceWidth / (2 * Math.PI))
val onCircle = ring.onCurve(circle, align = TextAlign.CENTER)
val onWave = layoutText("a rolling line of type", face, tracking = 2.0).onCurve(wave, align = TextAlign.CENTER)

:::fold the filled rasters, then the paths they sit on
// Two figures, two CHANNELS: a second display on one channel replaces the first.
showImgGrid(
    "circumference %.1f vs width %.1f".format(circle.arcLength(), ring.advanceWidth) to
        rasterizeText(onCircle, 620, 620),
    "%d of %d glyphs turned".format(onWave.glyphs.count { abs(it.rotation) > 0.05 }, onWave.glyphs.size) to
        rasterizeText(onWave, 620, 620),
    channel = "rasters",
    columns = 2,
    cellSide = 420,
)
showPlaneGrid(
    "the circle it sits on — original untouched: ${ring.glyphs.all { it.isUntransformed }}" to
        ([
            circle.copy {
                color = vec(0.4, 0.6, 0.8, 0.6)
                thickness = 1.0
            },
        ] + onCircle.toFLines(thickness = 1.0)),
    "the cubic it sits on" to
        ([
            wave.copy {
                color = vec(0.4, 0.6, 0.8, 0.6)
                thickness = 1.0
            },
        ] + onWave.toFLines(thickness = 1.0)),
    channel = "paths",
    columns = 2,
    cellWidth = 430,
    cellHeight = 430,
)
:::endfold
```

![AROUND AND AROUND set clockwise around a circle beside a rolling line of type following an S-curve, and below them the circle and the cubic drawn as thin paths with the same letters as outlines sitting on them](assets/typography_examples/on_a_curve.png)

The first caption gives **998.7** of circumference against **998.9** of layout width. Two tenths of a
unit over a thousand is what "closes exactly" costs, and it is the reason to size the circle from the
text rather than the other way round. The lower row is the paths themselves with the letters as
outlines on them, and its caption records that `onCurve` returned a **copy**, so the straight layout
is still straight and can be bent along something else.

## Kinetic typography

Every `PlacedGlyph` carries `offset`, `rotation`, `scale` and `pivot`, and the pivot defaults to the
glyph's own visual centre, so a bare `rotation = 0.3` spins each letter about itself and looks like
what you meant. One layout, computed once, and a function of elapsed seconds written into it.

(`animate { }` and the `AnimationClock` it reads are Field's frame model; if you want to know what a
frame actually is, and what stops one, see [Frames and the animation loop](animation_time_model.md).)

```diffstatic_runner {data-lang=kotlin video="assets/typography_examples/kinetic.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="8" fps="20" timeout="300" w="900" embed=true name="typography-kinetic" alt="the word KINETIC with a travelling wave of rotation, scale and vertical lift running left to right through the letters, each letter turning about its own centre inside a frame that never moves"}
:::static
:::fold the face, the layout, and a window fixed from the widest the wave will ever get
val face = typeface("SansSerif", 150.0)
val layout = layoutText("KINETIC", face, tracking = 16.0)
// A FIXED frame, not fit-to-contents: left to rescale to each frame's own bounds the letters would
// move and the picture would stand still. Probe both extremes of the wave and union them.
val window = run {
    val probe = layoutText("KINETIC", face, tracking = 16.0)
    probe.eachGlyph { i ->
        rotation = 0.5
        scale = vec(1.3, 1.3)
        offset = vec(0.0, 34.0)
    }
    val a = probe.bounds
    probe.eachGlyph { i ->
        rotation = -0.5
        scale = vec(1.3, 1.3)
        offset = vec(0.0, -34.0)
    }
    a.union(probe.bounds)
}
val started = AnimationClock.nowSeconds()

:::endfold

// The line you would change: elapsed seconds and a glyph index in, a travelling wave out. During
// offline capture AnimationClock derives elapsed time exactly from frame index / fps.
fun waveAt(elapsed: Double, i: Int): Double = 1.7 * elapsed + i * 0.7

animate {
    val elapsed = AnimationClock.nowSeconds() - started
    layout.eachGlyph { i ->
        val w = waveAt(elapsed, i)
        rotation = 0.42 * sin(w)
        val s = 1.0 + 0.22 * cos(w)
        scale = vec(s, s)
        offset = vec(0.0, 30.0 * sin(w * 1.3))
    }
    showImgGrid(
        "t = %.1fs".format(elapsed) to rasterizeText(layout, 1100, 420, window = window),
        columns = 1,
        cellSide = 820,
    )
}
```

Three handles per letter and one wave function is the whole animation. Note the fixed `window`:
without it the frame rescales to whatever the letters are doing and no motion is legible.

## Extrusion, counters and all

`toMesh` extrudes a layout into a closed solid, holes included. (The general `extrudeMesh` cannot,
because its caps do not support holes.) The caps are triangulated with their counters punched out,
and the walls are built from the same vertices as the caps, so every wall meets a cap on a shared
edge and the surface closes. That makes `genus()` a meaningful question to ask about a letter.

```diffstatic_runner {data-lang=kotlin screenshot="assets/typography_examples/mesh.png" wait="4.0" capture="box" open-outputs="true" w="960" h="1140" padding="14"}
:::static
:::fold three extrusions off the same contour extractor
val face = typeface("SansSerif", 170.0)
val o = layoutText("o", face).toMesh(depth = 46.0, centre = true)
val l = layoutText("l", face).toMesh(depth = 46.0, centre = true)
val word = layoutText("mesh", typeface("SansSerif", 130.0)).toMesh(depth = 36.0, centre = true)
:::endfold

/*
A 2D count against a 3D one. The hole count comes from ring nesting in the plane; the genus comes
from counting the mesh's vertices, edges and faces. They have no reason to agree unless the
extruder is right.
*/
val holesIn2D = layoutText("o", face).holeCount

// A 2D area against a 3D volume: a shoelace sum times the depth, against the divergence theorem
// over the triangles. A dropped cap triangle or a wall wound the wrong way breaks it.
val expected = layoutText("o", face).glyphs.sumOf { it.glyph.inkArea } * 46.0
val measured = layoutText("o", face).toMesh(depth = 46.0, yUp = false).volume()

:::fold draw them — note what is NOT here: flatShaded()
/*
flatShaded() un-welds every triangle, and the genus in these labels is topology() over whatever
you hand it — so a flat-shaded copy would label itself "genus null, watertight false" while
looking identical. The `word` panel below goes further: single-mesh showMesh writes its own fact
line, and that line would read "open (N boundary loop(s))". Unnecessary as well: both renderers
apply shadedNormals to a mesh that arrives without normals for you.
*/
showMeshGrid(
    "o — genus ${o.genus()}, 2D hole count $holesIn2D, watertight ${o.isWatertight()}" to o,
    "l — genus ${l.genus()}, watertight ${l.isWatertight()}" to l,
    channel = "letters",
    columns = 2,
    cellWidth = 420,
    view = MeshView(yawDegrees = 26.0, pitchDegrees = 16.0, distance = 3.2),
)
showMesh(
    word,
    channel = "word",
    view = MeshView(yawDegrees = 22.0, pitchDegrees = 14.0, distance = 2.6, width = 820, height = 340),
    title = "extruded from the same contours the raster filled",
    caption =
        "'o': ink area × depth = %.0f, mesh volume %.0f, relative difference %.2e"
            .format(expected, measured, abs(expected - measured) / expected),
)
:::endfold
```

![An extruded lowercase o as a ring you can see through beside an extruded l as a solid slab, and the word mesh extruded in 3D](assets/typography_examples/mesh.png)

**Genus 1 for `o` and 0 for `l`**: a 2D count — rings nested at odd depth — agreeing with a 3D one,
χ over the mesh's vertices, edges and faces. The extruded volume agrees with the ink area times the
depth in the same way. Either identity breaks on a dropped cap triangle, a wall wound the wrong way
or an unpunched counter, so they are a quick check on any mesh you build from text.

Back faces are culled in this render, so an inside-out wall would show up as a *missing* wall rather
than as odd shading. The line of facts under the `word` panel is computed by `showMesh` from the
mesh it was given ([Field's 3D output](three_output.md#showmesh-and-the-renderer-parameter)).

## Letters in the SDF family

`toSdf` builds a 2D signed-distance grid over the layout, samples it bilinearly and extrudes it in z.
From there a word is just another `ScalarField3D`.

```diffstatic_runner {data-lang=kotlin screenshot="assets/typography_examples/sdf.png" wait="5.0" capture="box" open-outputs="true" w="980" h="1420" padding="14"}
:::static
val layout = layoutText("SDF", typeface("SansSerif", 170.0))
val sdf = layout.toSdf(depth = 0.24, gridResolution = 340)

// Once the letters are a field, the whole SDF family applies to them unchanged — which is the
// entire reason for this bridge existing.
val marched = sdf.march(resolution = 130)
val melted = marchingCubes(sdfSmoothUnion(sdf.field, sdfSphere(0.6, vec(0.0, 0.0, 0.0)), 0.18), sdf.bounds, 130)
val hollow = marchingCubes(sdf.field.shell(0.02), sdf.bounds, 150)
val wrung = marchingCubes(sdf.field.twisted(0.5), sdf.bounds, 130)

:::fold draw the grid and the four surfaces
val grid = sdf.distanceField
/*
showImgGrid rather than showImg: showImg sends its caption as a separate output message,
which the image then replaces, so the caption never survives to the page. montage only ever
scales a tile DOWN, so upscale the grid first or it lands as a 340px thumbnail.
*/
showImgGrid(
    "signed distance field, %dx%d grid, deepest %.0f".format(grid.nx, grid.ny, grid.deepestInside()) to
        grid.toImg().upscaleNearest(2),
    channel = "grid",
    columns = 1,
    cellSide = 880,
)
showMeshGrid(
    "marchingCubes on the letters — ${marched.triangleCount} triangles, genus ${marched.genus()}" to marched,
    "sdfSmoothUnion with a sphere — ${melted.triangleCount}" to melted,
    "field.shell(0.02) — ${hollow.triangleCount}" to hollow,
    "field.twisted(0.5) — ${wrung.triangleCount}" to wrung,
    channel = "surfaces",
    columns = 2,
    cellWidth = 420,
    view = MeshView(yawDegrees = 18.0, pitchDegrees = 12.0, distance = 2.6),
)
:::endfold
```

![The 2D distance field of SDF as a grey gradient above four 3D panels: the marched letters, a sphere smooth-unioned into them, a shelled version and a twisted one](assets/typography_examples/sdf.png)

The **grid** is what limits how crisp a serif can be, rather than the marching resolution. The sign
convention is `mesh_sdf.kt`'s, **negative inside**, the opposite of `GlyphContour.signedArea`'s: an
area's sign says which way a ring runs, a distance's sign says which side of the ink you are on.

## Letters as point clouds

The plainest bridge is even-by-arc-length samples along the outlines. Once a word is points, every
point-consuming family in the stdlib works on letters.

```diffstatic_runner {data-lang=kotlin screenshot="assets/typography_examples/points.png" wait="3.0" capture="box" open-outputs="true" w="1000" h="700" padding="14"}
:::static
val layout = layoutText("field", typeface("SansSerif", 200.0))

// Even by ARC LENGTH, so halving the spacing twice roughly quadruples the count. That ratio is the
// a real check that the resampler walks the curve rather than emitting one point per stored vertex.
val coarse = layout.samplePoints(spacing = 18.0)
val fine = layout.samplePoints(spacing = 4.5)

// And now every point-consuming family in the stdlib eats a word.
val graph = vec2DelaunayGraph(coarse)
val km = vec2KMedoids(coarse, k = 6, options = KMedoidsOptions(randomSeed = 11L))

:::fold four views of the same word, all sharing one window
val layer = ClusterLayer("outline strokes", km.labels)
showPlaneGrid(
    "outline samples — ${coarse.size} at spacing 18, ${fine.size} at 4.5 (%.2fx for 4x finer)"
        .format(fine.size.toDouble() / coarse.size) to [layout.toPointFLine(spacing = 18.0, pointSize = 1.1)],
    "vec2DelaunayGraph over those samples — ${graph.edges.size} edges" to
        [graph.toFLine(coarse, thickness = 0.8), layout.toPointFLine(spacing = 18.0, pointSize = 0.9)],
    "vec2KMedoids, k = 6 — distortion %.1f, converged ${km.converged}".format(km.distortion) to
        layer.toFLines(coarse, centers = km.medoids, drawSpokes = false),
    "the outlines the samples came from" to layout.toFLines(thickness = 1.2),
    columns = 2,
    cellWidth = 420,
    cellHeight = 250,
    window = layout.bounds,
)
:::endfold
```

![Four panels of the word field: outline sample dots, a Delaunay triangulation over them, a six-way k-medoids partition tinted per cluster, and the outlines themselves](assets/typography_examples/points.png)

Halving the spacing twice roughly quadruples the count, as the first panel's caption reports: near
enough to linear that the resampler is walking arc length and not emitting one point per stored
vertex. From here `vec2KMedoids` finds the strokes, `vec2DelaunayGraph` triangulates a word, and the
agents in [Spatial Artificial Life](alife_examples.md) will happily eat a headline.

## Loading a font

The examples above use the logical families `SansSerif` and `Serif`, which every machine has. To
ask for a particular font, or load one from a file:

```diffstatic {data-lang=kotlin}
typeface("SansSerif", 64.0) // logical family: always resolves
Typefaces.named("Futura", 64.0, strict = true) // throws instead of substituting silently
Typefaces.firstAvailable("Futura", "Avenir", size = 64) // the first one this machine actually has
Typefaces.fromFile("/path/to/Whatever.ttf", 64.0) // Font.createFont, not registered globally
```

`Typefaces.available()` lists the installed families.

`SansSerif` and `Serif` map to different real fonts on different machines, so the pictures may look
different on yours. Glyph shapes can change ring counts and genus; the winding convention remains
the same.

## Making a font

`makeFont` goes the other way: you draw the glyphs, and they come back as a `Typeface` that everything
above works on. A font can also carry rules for replacing one run of glyphs with another. Here digits
between square brackets become bars, and digits between braces become a line. The text underneath is
still the digits.

```diffstatic_runner {data-lang=kotlin screenshot="assets/typography_examples/font_spark.png" wait="3.0" capture="box" open-outputs="true" w="1080" h="420" padding="14"}
:::static
val face = typeface("SansSerif")
val spark = makeFont("Spark") {
    take(face, ' '..'~')
    val digit = anyOf('0'..'9')
    val letter = anyOf('a'..'z') or anyOf('A'..'Z')

    fun height(n: Int) = -60.0 - n * 75

    // A bar for each digit. The start and stop glyphs take the place of the brackets.
    val start = blank("start", advance = 60)
    val stop = blank("stop", advance = 60)
    val bar = glyphs("bar", 10, advance = 130) { n ->
        fline { data("m l+", [vec(15, 0), vec(115, 0), vec(115, height(n)), vec(15, height(n))]) }
    }
    step("bars") {
        // The bracket of x[12] belongs to the x.
        leave(anyOf("[")) after letter
        anyOf("[") becomes start before digit
        digit becomes bar after (start or bar)
        anyOf("]") becomes stop after bar
    }

    // A line needs to know where it is going: one glyph for every pair of neighbouring digits.
    val begin = blank("begin", advance = 90)
    val end = blank("end", advance = 60)
    val link = glyphs("link", 100, advance = 150) { n ->
        fline {
            moveTo(0, height(n / 10))
            lineTo(150, height(n % 10))
            thickness = 44.0
        }
    }
    val last = glyphs("last", 10, advance = 60) { n -> textCircle(62, vec(0, height(n))) }
    step("lines") {
        anyOf("{") becomes begin before digit
        for (n in digit.indices) digit becomes link[n..99 step 10] after (begin or link) before digit[n]
        digit becomes last after (begin or link)
        anyOf("}") becomes end after last
    }
}

val note = """
    Rain in the last fortnight [02590431000276], and
    the tide at the bridge {135788754210124578875}.
    An array is still an array: x[12] = 7, {a: 1}
""".trimIndent()
showFigure(typeTester(spark to note, size = 40), channel = "type here", width = 1000, height = 235)
println(spark)
```

![A text field with three lines. Rain in the last fortnight is followed by fourteen small bars, the tide at the bridge by a small line with a dot at its end, and the third line, about an array, shows its brackets and braces unchanged](assets/typography_examples/font_spark.png)

The figure is a text field, so change a digit and its bar follows. `typeTester` makes one for any font, as
a page that `showFigure` puts in the box. For everything above on this page, `spark.typeface(40)` is an
ordinary `Typeface`.

`spark.save("spark.ttf")` writes the font to the document's folder. In another program, set a sentence in
it and type `[3141592]`. Letters copied from a typeface keep its licence, so check that before you pass the
font on.

### Glyphs and steps

A glyph is one FLine or several, drawn with the baseline at 0 and y pointing down, a thousand units to the
type size. A line with a `thickness` is a stroke, and anything else is filled. `take` copies glyphs from a
`Typeface`. A glyph with a name in place of a character, like `"bar3"`, can only be reached by a rule.

Rules are written in steps. Each step reads the text once from left to right, tries its rules in order
at every glyph, and uses the first that fits.

<div class="field-data-table" markdown>

| rule | what it does |
|---|---|
| `a becomes b` | puts `b` in place of `a`; either can be several glyphs, `x + y` or `x * 3` |
| `… after left before right` | only where `left` and `right` stand on either side |
| `leave(a) after left` | keeps `a` as it is, and tries no later rule on it |

</div>

Two classes of the same size are paired in order, so `digit becomes bar` is ten rules in one line. A rule
sees what the rules to its left have already written, and that is how "I am inside a chart" travels
from the opening bracket along the digits.

The next font uses the same thing to take turns. The first letter of a word stays plain, the letter after
a plain one is italic, and the letter after an italic is cut out of a tile. After a tile neither rule fits,
so it starts again.

```diffstatic_runner {data-lang=kotlin screenshot="assets/typography_examples/font_cuttings.png" wait="3.0" capture="box" open-outputs="true" w="1080" h="420" padding="14"}
:::static
val sans = typeface("SansSerif", bold = true)
val serif = typeface("Serif", 1000, italic = true)
val mono = typeface("Monospaced", 1000, bold = true)

val cuttings = makeFont("Cuttings") {
    val letters = ('a'..'z') + ('A'..'Z')
    val plain = take(sans, letters)
    take(sans, " .,;:!?'-")

    val italic = glyphs("italic", letters.size) { serif.glyph(letters[it]).outline }
    val tile = glyphs("tile", letters.size, advance = 760) { i ->
        val letter = mono.glyph(letters[i])
        val slab = fline {
            data("m l+", [vec(20, 230), vec(735, 200), vec(745, -800), vec(35, -780), vec(20, 230)])
        }
        slab.byDifferenceWith(letter.outline.transform { p -> vec(p.x + 380 - letter.bounds.cx, p.y, 0) })
    }

    step("take turns") {
        plain becomes italic after plain
        plain becomes tile after italic
    }
}
val line = "Mississippi bookkeeper,\nno letter looks like the last"
showFigure(typeTester(cuttings to line, size = 60), channel = "type here", width = 1000, height = 240)
```

![A text field reading Mississippi bookkeeper, no letter looks like the last, with the letters of each word cycling through bold sans, italic serif, and typewriter letters cut out of white tiles](assets/typography_examples/font_cuttings.png)

A script face works in this way too, choosing each letter's joining stroke by its neighbours.

### Ornament you can type

Every piece of this vine enters and leaves at the same height and slope, so any piece can follow any
other. The rules decide which: a curl at the start, a flower at the end, and leaves on alternate sides
between them. With `colour = true` the font keeps the colours of its lines.

```diffstatic_runner {data-lang=kotlin screenshot="assets/typography_examples/font_vine.png" wait="3.0" capture="box" open-outputs="true" w="980" h="480" padding="14"}
:::static
val stem = vec(0.25, 0.55, 0.32, 1.0)
val green = vec(0.45, 0.75, 0.35, 1.0)
val red = vec(0.86, 0.24, 0.30, 1.0)
val gold = vec(0.98, 0.75, 0.25, 1.0)

fun leaf(x: Double, y: Double, angle: Double, length: Double) =
    fline {
        moveTo(0, 0)
        cubicTo(length * 0.25, -length * 0.42, length * 0.75, -length * 0.3, length, 0)
        cubicTo(length * 0.7, length * 0.22, length * 0.3, length * 0.2, 0, 0)
        color = green
    }.transform { p -> vec(x + p.x * cos(angle) - p.y * sin(angle), y + p.x * sin(angle) + p.y * cos(angle), 0) }

// Every piece enters and leaves at the same height with the same slope, so any two of them join.
fun wave(side: Int) = fline {
    moveTo(0, -300)
    cubicTo(110, -300 - side * 230, 290, -300 - side * 230, 400, -300)
    color = stem
    thickness = 38.0
}

val vine = makeFont("Vine", colour = true) {
    val key = glyph('~', [wave(1)], advance = 400)
    val root = glyph("root", [fline {
        moveTo(210, -330)
        cubicTo(130, -400, 60, -250, 170, -200)
        cubicTo(330, -140, 420, -420, 220, -480)
        cubicTo(20, -520, -60, -180, 130, -90)
        cubicTo(270, -30, 340, -175, 400, -300)
        color = stem
        thickness = 38.0
    }], advance = 400)
    val over = glyph("over", [wave(1), leaf(200.0, -480.0, -2.2, 260.0), leaf(215.0, -470.0, -0.75, 300.0)], advance = 400)
    val under = glyph("under", [wave(-1), leaf(200.0, -120.0, 2.2, 260.0), leaf(215.0, -130.0, 0.75, 300.0)], advance = 400)
    fun bloom(side: Int) = [
        fline {
            moveTo(0, -300)
            cubicTo(90, -300 - side * 190, 180, -300 - side * 160, 330, -300)
            color = stem
            thickness = 38.0
        },
    ] + List(8) { leaf(400.0, -300.0, it * PI / 4, 250.0).copy { color = red } } + textCircle(85, vec(400, -300)).copy { color = gold }
    val bloomOver = glyph("bloomOver", bloom(1), advance = 700)
    val bloomUnder = glyph("bloomUnder", bloom(-1), advance = 700)

    step("grow") {
        val rising = root or under
        key becomes over after rising before key
        key becomes under after over before key
        key becomes bloomOver after rising
        key becomes bloomUnder after over
        key becomes root before key
    }
}
showFigure(typeTester(vine to "~~~~~~~~\n~~~~\n~~", size = 72), channel = "type here", width = 900, height = 355)
```

![A text field holding three vines of different lengths, each with a green curl at the left, leaves above and below, and a red flower at the right](assets/typography_examples/font_vine.png)

Type `~` in the field to grow it, or put the cursor in the middle and press space to divide it.

<iframe title="Type in the Vine font" src="../assets/figures/font-vine.html" loading="lazy" sandbox="allow-scripts allow-downloads" style="width:100%;height:355px;display:block;border:0"></iframe>

Field's own `showText` works from outlines and draws each glyph in one colour. To draw with a font's colours in
Field, `vine.toFLines("~~~~", size = 72)` gives the text as filled lines that keep them.

A glyph can carry its background as well. In [An Alphabet in Marbled Ink](chain_marbled_alphabet.md) each letter
brings its piece of marbled paper, and the rules choose the pieces so that they join.

### A font that adds

Rules that see what earlier rules wrote can carry a number, so a font can do arithmetic. In
[Shellvetica](https://eieio.games/shellvetica/) a font holds a small Unix-like shell; this one does
column addition. Type `27+58=` and the answer appears after the equals sign.

```diffstatic_runner {data-lang=kotlin screenshot="assets/typography_examples/font_adder.png" scale="2" wait="4.0" capture="box" open-outputs="true" w="1080" h="1500" padding="14"}
:::static
// Ten digits and two signs, each drawn as one or two strokes.
fun pen(draw: FLine.() -> Unit) = fline(draw).also { it.thickness = 64.0 }
fun loop(y: Double, rx: Double, ry: Double) = textCircle(1).transform { p -> vec(250 + p.x * rx, y + p.y * ry, 0) }
fun six() = pen {
    moveTo(350, -665)
    cubicTo(200, -560, 80, -380, 80, -220)
    cubicTo(80, 28, 420, 28, 420, -220)
    cubicTo(420, -460, 130, -470, 85, -250)
}
val strokes: List<FLine> = [
    loop(-350.0, 170.0, 315.0),
    pen { moveTo(130, -560); lineTo(280, -665); lineTo(280, -35) },
    pen { moveTo(90, -500); cubicTo(90, -725, 410, -725, 410, -500); cubicTo(410, -330, 120, -200, 85, -35); lineTo(420, -35) },
    pen { moveTo(95, -665); lineTo(395, -665); lineTo(235, -410); cubicTo(480, -410, 480, -35, 235, -35); cubicTo(150, -35, 100, -75, 80, -130) },
    pen { moveTo(340, -35); lineTo(340, -665); lineTo(65, -205); lineTo(440, -205) },
    pen { moveTo(390, -665); lineTo(130, -665); lineTo(110, -375); cubicTo(200, -460, 420, -430, 420, -230); cubicTo(420, 25, 130, 10, 80, -115) },
    six(),
    pen { moveTo(75, -665); lineTo(420, -665); cubicTo(300, -480, 215, -280, 195, -35) },
    loop(-510.0, 140.0, 155.0).also { it.nodes += loop(-195.0, 170.0, 160.0).nodes },
    six().transform { p -> vec(500 - p.x, -700 - p.y, 0) },
].map { line -> line.copy { thickness = 64.0 } }

val places = 3
val sum = makeFont("Sum") {
    val digit = glyphs('0'..'9', advance = 540) { strokes[it - '0'] }
    val plus = glyph('+', advance = 560) { moveTo(90, -300); lineTo(470, -300); moveTo(280, -490); lineTo(280, -110); thickness = 64.0 }
    val equals = glyph('=', advance = 560) { moveTo(90, -390); lineTo(470, -390); moveTo(90, -210); lineTo(470, -210); thickness = 64.0 }

    val slot = blank("slot")
    val pad = blank("pad")
    val total = glyphs("sum", 19) { typeface("SansSerif", 600).layout("$it").toFLine(filled = true, stroked = false) }
    val done = digit.again("done")
    val carry = digit.again("carry")
    val hidden = blank("hidden")

    step("make room for the answer") {
        // Leave a first number that is too long alone. It would give a wrong answer.
        for (n in 0..places) leave(equals) after digit * (places + 1) + plus + digit * n
        for (n in 1..places) equals becomes equals + slot * (places + 1) after digit + plus + digit * n
    }
    step("line up the columns") {
        for (n in 1 until places) plus becomes plus + pad * (places - n) before digit * n + equals + slot
    }
    step("copy the second number") {
        slot becomes total[0] after equals
        for (place in 0 until places) {
            val between = (digit or pad) * place + equals + total * (places - place)
            for (n in digit.indices) slot becomes total[n] after digit[n] + between
            slot becomes total[0] after pad + between
        }
    }
    step("add the first number") {
        for (place in 0 until places) for (n in 1..9) {
            total[0..9] becomes total[n..n + 9] after
                digit[n] + digit * place + plus + (digit or pad) * places + equals + total * (places - place)
        }
    }
    step("carry, from the right", fromEnd = true) {
        val result = done or carry
        total[0..18] becomes result[1..19] before carry
        total becomes result[0..18]
    }
    step("drop the leading zeros") {
        done[0] becomes hidden after (equals or hidden) before (done or carry)
    }
}
showFigure(typeTester(sum to "27+58=\n999+1=\n0+0="), channel = "type here", width = 900, height = 330)
showTrace(sum.trace("27+58="))
```

![27+58=85, 999+1=1000 and 0+0=0 in a text field, above a table of glyphs with one row for each step: slots appear after the equals sign, fill with 0 0 5 8, become 0 0 7 15, then 0 0 8 5, and the zeros disappear](assets/typography_examples/font_adder.png)

`showTrace` draws the run after each step, with what that step wrote in orange. Follow the last column: a
slot, then the 8 of 58, then 15 once the 7 of 27 is added, then a 5 that carries. The step that carries is
made with `fromEnd = true`. It reads from the right, so each column can see whether its neighbour carried.

This is the same font with `places = 12`.

<iframe title="Type a sum in the Sum font" src="../assets/figures/font-adder.html" loading="lazy" sandbox="allow-scripts allow-downloads" style="width:100%;height:245px;display:block;border:0"></iframe>

The font adds two whole numbers of up to `places` digits, and leaves a longer sum as you typed it.

### Letters that sort themselves

Two neighbouring letters in the wrong order trade places. A letter can only move one place at a time,
so the font makes twelve passes, enough for any word of up to ten letters.
Set in it, every anagram of a word looks the same. Type one of your own into the field.

```diffstatic_runner {data-lang=kotlin screenshot="assets/typography_examples/font_sorting.png" wait="3.0" capture="box" open-outputs="true" w="980" h="1180" padding="14"}
:::static
val sorted = makeFont("Sorted") {
    take(typeface("SansSerif"), " ")
    val letter = take(typeface("SansSerif"), 'a'..'z')
    repeat(12) { pass ->
        step("pass ${pass + 1}") {
            for (n in 0..24) letter[n + 1..25] + letter[n] becomes letter[n] + letter[n + 1..25]
        }
    }
}
showFigure(typeTester(sorted to "listen silent enlist tinsel", size = 56), channel = "type here", width = 900, height = 160)
showTrace(sorted.trace("listen"), width = 620)
println(sorted)
```

![In a text field the words listen, silent, enlist and tinsel all read eilnst; below, listen is sorted in a few passes, with the letters that traded places marked in each row](assets/typography_examples/font_sorting.png)

### Where the rules run

The rules are in the font file, in the form that text engines already read. The same fonts give the same
glyphs in Field, in Chrome, Firefox and Safari's engine, and in Mac programs that use the system's text engine.
Letter spacing in CSS also opens a gap at each invisible glyph, so leave it at zero for the adder.

They can't be switched off by default. To let the reader decide, file them under an optional feature:
`makeFont("Spark", feature = "ss01")` waits for `font-feature-settings: "ss01"` in CSS, or for stylistic set 1
in a layout program.

## Run it yourself

The page's boxes are also the [`typography_worked_example`](agent_transcripts.md#typography_worked_example)
starting point, a document you can open and edit. The five fonts are in
[`fonts_that_compute`](agent_transcripts.md#fonts_that_compute).

[Euclid's Elements](euclid_elements.md) letters the points of its diagrams with these glyphs, in the
style of Oliver Byrne's 1847 plates.

For mixed font runs with geometry anchored to the text, see the
[shallow-3D reading examples](sentence_diagrams.md#from-geometry-to-a-shallow-3d-reading-space).

## See also

[An Alphabet in Marbled Ink](chain_marbled_alphabet.md) makes a colour font whose letters lie on one unbroken
sheet of marbled paper.

[Letters That Dance](chain_dancing_letters.md) cuts letters out of card, pins them to a recorded dancer, and makes a font of the result.

[A Word Cut as a Stencil](chain_stencil_bridges.md) works with the islands inside letter outlines.

[Type set by a voice](spectral_examples.md#type-set-by-a-voice) moves the letters of a poem as it is read
aloud, from the times, pitch and loudness of a recording.
