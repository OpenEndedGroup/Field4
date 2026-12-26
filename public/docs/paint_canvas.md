# Paint and pencil from FLines

[`PaintCanvas`](reference/graphics.md#paintcanvas-kt-paintcanvas) turns any [FLine](fline_examples.md) into a brushstroke of simulated oil paint, a
pencil line, hatching, a stippled area or a hand-drawn outline. The
simulation is the `paint` crate from [claude-paint](https://github.com/aliceisjustplaying/claude-paint),
by alice ([@aliceisjustplaying](https://github.com/aliceisjustplaying)), MIT licensed. It models
a brush as individual bristles that carry paint and run out. Paint mixes on the canvas like pigment,
so blue into yellow makes green. Each stroke stays wet, stiffening and drying over simulated minutes.
The same canvas can be a sheet of paper for [watercolour and ink](watercolor.md), and its
brushes can have [hairs that move](paint_gestures.md).
Field calls it through a small native library, which you build once (see
[Building the library](#building-the-library)). The examples below are also in the
[paint_canvas](agent_transcripts.md#paint_canvas) starting point, and the classes they use
(`PaintCanvas`, `PaintBrush`, `Pencil`, `Tubes`, in `afield.graphics.paint`) each have their own KDoc.

Here is a canvas, a brush and three strokes. The brush is loaded before the first stroke and again
before the second. The third stroke is a zigzag with no reload, so the brush runs dry along it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/first.png" alt="a white canvas with three horizontal brushstrokes. The top one is a wavy band of deep blue with soft bristle-streaked edges. The middle one is the same shape in orange-yellow. The bottom is a zigzag of three passes in a lighter yellow: the first pass is solid, and the later passes thin out and break up towards their ends as the brush runs out of paint" wait="10" capture="box" open-outputs="true" padding="20" requires="paint" name="first" embed=true}
:::static
val canvas = PaintCanvas(900, aspect = 1.6)
val brush = canvas.brush(BrushKind.Filbert, width = 45.0)

brush.load(rgb(0.15, 0.3, 0.65))
canvas.stroke(FLine().moveTo(80, 140).cubicTo(330, 40, 630, 240, 920, 120), brush)

brush.load(rgb(0.95, 0.7, 0.15))
canvas.stroke(FLine().moveTo(80, 330).cubicTo(330, 230, 630, 430, 920, 310), brush)

// no reload: three more passes, and the brush runs out along the way
val zigzag = FLine().moveTo(80, 470)
for (i in 1..3) zigzag.lineTo(if (i % 2 == 1) 920 else 80, 470 + i * 40)
canvas.stroke(zigzag, brush)

display("main", canvas.png())
```

A few things in that box apply everywhere on this page:

- **Coordinates.** The canvas is always 1000 units wide and `1000 / aspect` units tall, with y
  growing downwards, whatever its pixel width. `PaintCanvas(900, aspect = 1.6)` is 900 by 563
  pixels and 1000 by 625 units. To paint lines you drew somewhere else, pass `view = Rect(...)`: that
  rectangle of FLine coordinates is stretched over the whole canvas.
- **One stroke per subpath.** Each `moveTo` starts a new movement of the hand. The brush is not
  reloaded between subpaths, so a line with many pieces uses up its paint the way a real brush would.
- **Colours** are `rgb(...)` values, the same sRGB colours as everywhere else in Field.
- **[`png()`](reference/graphics.md#paintcanvas-kt--paintcanvas--png)** renders the canvas and encodes it, and `display` shows the bytes as an image. Its
  `relief` argument (0.6 by default) lights the thickness of the paint from the upper left, which is
  what makes the bristle ridges visible.

## Brushes

`BrushKind` has six brushes. Below, each one draws the same curve, loaded with the same dark paint.
From left to right: `Round`, `HogFlat`, `Filbert`, `Fan`, `Rigger` and `Badger`.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/brushes.png" alt="six dark blue-black S-shaped vertical strokes side by side on white. The first three, round, hog flat and filbert, are solid bands: the round has soft edges, the hog flat has visible bristle grooves along its length, and the filbert has a rounded end. The fourth, the fan, splits into separate thin parallel lines with white showing between them. The fifth, the rigger, is a wobbly stroke with a mottled, dotted texture that breaks up at its lower end. The sixth, the badger blender, lays only a little paint at the top and fades to a pale wash halfway down" wait="10" capture="box" open-outputs="true" padding="20" requires="paint" name="brushes" embed=true}
:::static
val canvas = PaintCanvas(900, aspect = 2.0)
BrushKind.entries.forEachIndexed { i, kind ->
    val x = 110.0 + i * 155
    val brush = canvas.brush(kind, width = 40.0).load(rgb(0.12, 0.12, 0.18))
    canvas.stroke(FLine().moveTo(x, 70).cubicTo(x + 60, 200, x - 60, 300, x, 430), brush)
}
display("main", canvas.png())
```

`width` is the brush's width at full pressure, in canvas units. A brush gets wider when pressed
harder, so [`stroke(..., pressure = 0.3..0.9)`](reference/graphics.md#paintcanvas-kt--paintcanvas--stroke) gives a stroke that starts thin and swells.
`point = 1.0` gives a round or rigger brush a fine tip. Pressed lightly, only the tip touches, and
the mark draws down to a point as the brush lifts.

## Paint, and paint over paint

`load` takes the paint's colour and three properties that change how strokes look:

- `hiding`: how much one coat covers what is underneath. About 0.05 is a transparent glaze, 0.5 a
  scumble, and the default 0.92 is opaque body colour.
- `stiff`: 0 is fluid paint that levels out as it dries. 1 is stiff paint straight from the tube,
  which keeps its brush marks.
- `wipe`: how much of the paint already in the brush is wiped off first. The default is 0.85, so a
  little of the previous colour always comes along. Use `wipe = 1.0` for a clean brush, or something
  like 0.4 to blend each colour into the last.

On the left below, a dark band is dried and then crossed by white at hiding 0.05, 0.5 and 0.92. On
the right, a blue stroke crosses a yellow one twice. At the top the yellow is still wet, and the blue
drags through it and mixes into green. At the bottom the yellow was dried first with `dry()`, so the
blue sits on top of it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/layers.png" alt="two demonstrations on one white canvas. Left: a horizontal black band crossed by three vertical white strokes. Over the black, the first white is a faint grey veil with the black showing through, the second is a pale grey, and the third hides the black almost completely. Right: two horizontal yellow bands, each crossed by a vertical blue stroke. Where the upper blue crosses the wet yellow it turns streaky green, with blue and yellow pulled through each other along the bristle lines. Where the lower blue crosses the dried yellow it stays a clean, solid blue" wait="10" capture="box" open-outputs="true" padding="20" requires="paint" name="layers" embed=true}
:::static
val canvas = PaintCanvas(900, aspect = 2.0)
val dark = canvas.brush(BrushKind.HogFlat, width = 70.0)
val light = canvas.brush(BrushKind.HogFlat, width = 70.0)

// a dark band, dried, then white over it at three hiding powers
dark.load(rgb(0.1, 0.1, 0.12))
canvas.stroke(FLine().moveTo(40, 250).lineTo(470, 250), dark, shake = 0.3)
canvas.dry()
[0.05, 0.5, 0.92].forEachIndexed { i, hiding ->
    val x = 110.0 + i * 140
    light.load(rgb(0.97, 0.96, 0.93), hiding = hiding)
    canvas.stroke(FLine().moveTo(x, 80).lineTo(x, 420), light, shake = 0.3)
}

// yellow, then blue across it: wet into wet above, over dried yellow below
val yellow = canvas.brush(BrushKind.HogFlat, width = 70.0)
val blue = canvas.brush(BrushKind.HogFlat, width = 70.0)
canvas.stroke(FLine().moveTo(540, 140).lineTo(960, 140), yellow.load(rgb(0.95, 0.8, 0.1)), shake = 0.3)
canvas.stroke(FLine().moveTo(750, 60).lineTo(750, 220), blue.load(rgb(0.1, 0.25, 0.7)), shake = 0.3)
canvas.stroke(FLine().moveTo(540, 360).lineTo(960, 360), yellow.load(rgb(0.95, 0.8, 0.1)), shake = 0.3)
canvas.dry()
canvas.stroke(FLine().moveTo(750, 280).lineTo(750, 440), blue.load(rgb(0.1, 0.25, 0.7)), shake = 0.3)

display("main", canvas.png())
```

`wait(minutes)` lets simulated time pass without drying everything. Paint keeps stiffening for as
long as you wait, and how fast depends on its thickness and its `drying` rate. `dry()` waits until
every stroke is touch-dry. Neither rendering nor `png()` changes the canvas: they show a dried copy,
and the strokes you have laid stay wet for the next one.

## Strokes from any FLine

A stroke can come from anything that makes an FLine. This box follows a flow field. Each stroke
starts at a random point and takes 30 short steps in the field's direction. Before each stroke the
brush is reloaded with a colour that depends on where the stroke ends, using `wipe = 0.4`, so every
stroke carries some of the last one's colour and neighbouring strokes blend.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/flow.png" alt="a white canvas filled with a few hundred short, curved, thick brushstrokes that sweep together in swirling feather-like currents. Colours drift from warm yellow, orange and magenta at the top to violet, teal and blue at the bottom, and neighbouring strokes share and blend colours where they overlap. Relief lighting shows bristle ridges and the raised edges of each stroke" wait="20" capture="box" open-outputs="true" padding="20" requires="paint" name="flow" embed=true}
:::static
import kotlin.random.Random

val canvas = PaintCanvas(900, aspect = 1.4, seed = 4)
val brush = canvas.brush(BrushKind.Filbert, width = 16.0)
val rnd = Random(4)

// the direction of the field at (x, y)
fun angle(x: Double, y: Double) = sin(x * 0.006) * 2.0 + cos(y * 0.008 + x * 0.002) * 1.5

repeat(260) {
    var x = rnd.nextDouble(0.0, 1000.0)
    var y = rnd.nextDouble(0.0, canvas.heightUnits)
    val line = FLine().moveTo(x, y)
    repeat(30) {
        val a = angle(x, y)
        x += cos(a) * 6
        y += sin(a) * 6
        line.lineTo(x, y)
    }
    val t = y / canvas.heightUnits
    brush.load(rgb(0.9 - 0.6 * t, 0.4 + 0.3 * sin(x * 0.01), 0.2 + 0.6 * t), stiff = 0.9, wipe = 0.4)
    canvas.stroke(line, brush, pressure = 0.5..0.9)
}
display("main", canvas.png(relief = 0.8))
```

## Pencil and chalk

The same canvas takes graphite and chalk. `canvas.pencil("2B")` is a pencil of that grade, from
`"9H"` to `"9B"`, and `canvas.chalk()` is a stick of black chalk. There are three ways to draw with
them:

- `draw(line, pencil, pressure)` draws each subpath as one line, smoothed and wavering slightly.
  Pass `ruler = true` for a straight, ruled line.
- `sketch(line, pencil, passes = 3)` makes several light, broken passes along a line, each
  wandering a little off it.
- `hatch(region, pencil, angle, spacing)` fills a closed FLine with short parallel strokes.

A pencil wears as it draws, so its line widens; `pencil.sharpen()` starts it fresh.

Every mark has a real physical size: a pencil point is about 0.3 mm. On the default 700 mm canvas
that is a fifth of a pixel at 900 pixels wide, so for drawing, give the canvas a smaller sheet with
`sizeMm`. This one is 20 cm wide.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/drawing.png" alt="a pencil drawing on white paper of a tall vase standing on a table edge. The vase's two sides are sketched in thin light grey lines that break off in places and leave its top open. Its right side is hatched with close diagonal strokes of a softer, darker pencil that crowd together towards the bottom. A straight ruled line of grainy black chalk runs across the full width for the table edge" wait="10" capture="box" open-outputs="true" padding="20" requires="paint" name="drawing" embed=true}
:::static
val canvas = PaintCanvas(900, aspect = 1.5, sizeMm = 200.0)

val vase =
    FLine()
        .moveTo(420, 120)
        .cubicTo(330, 220, 300, 420, 380, 560)
        .lineTo(620, 560)
        .cubicTo(700, 420, 670, 220, 580, 120)
canvas.sketch(vase, canvas.pencil("2B"), pressure = 0.5, passes = 3)

// hatch the shadow side with a softer pencil
val shadow =
    FLine()
        .moveTo(560, 140)
        .cubicTo(650, 240, 680, 420, 610, 550)
        .lineTo(540, 550)
        .cubicTo(600, 420, 590, 240, 520, 140)
        .lineTo(560, 140)
canvas.hatch(shadow, canvas.pencil("4B"), angle = 1.0, spacing = 7.0, length = 50.0)

// the table edge, ruled in chalk
canvas.draw(FLine().moveTo(80, 560).lineTo(920, 560), canvas.chalk(), pressure = 0.7, ruler = true)

display("main", canvas.png(relief = 0.0))
```

Graphite stays loose until something seals it. `erase(region, strength)` lifts it the way a
kneaded eraser does: more from the tops of the paper's grain than from the hollows, and never quite
all of it. `fixDrawing()` sprays fixative, after which the eraser no longer lifts it. Paint laid over
graphite seals it into the picture, and graphite does not take on wet paint.

## Areas: worked, stippled, outlined

Three methods fill or bound a whole area at once. Each one takes a *region*: a closed FLine, where
a ring inside another ring makes a hole.

- `work(region, color, handling)` paints the region with many strokes, planned the way the
  crate's painters block in an area: stroke length and direction, curvature, broken and restated
  strokes, and trips back to the palette. `Handling` picks the kind of strokes: `Broad`, `Body`,
  `Detail`, `Hatch`, `Glaze`, `Scumble`, or `Blend`, a clean blender that only softens wet paint
  already there. You can override the angle, length, coverage and brush width.
- `stipple(region, color, size, coverage)` covers the region with separate touches of an upright
  brush. `feather` thins them out towards the edge.
- `outline(line, brush, character)` turns a few rough points into the line a hand would draw: it
  lifts and starts again, overshoots corners and restates stretches. The character is `Firm`,
  `Searching`, `Broken` or `Soft`. It returns the strokes as an FLine, so you can draw them
  elsewhere too, and with `brush = null` it paints nothing and only returns them.

From left to right below: a region worked in blue `Body` strokes, then its top half worked again
with `Broad` strokes of a pale colour while the blue is still wet; a feathered stipple; and a
triangle from four rough points, drawn by a `Searching` hand.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/areas.png" alt="three areas side by side on white. Left: a rectangle filled with short, dense diagonal strokes of blue paint, its lower half solid blue with small flecks of white showing between strokes, its upper half crossed by long horizontal strokes of pale straw yellow that have dragged through the wet blue and mixed into a greyish green, with ragged stroke ends overrunning the region's right edge. Middle: a rectangle of thousands of small red-orange dots, dense in the middle and thinning to scattered single dots at a soft edge. Right: a triangle drawn in thin dark brown-black brush lines, made of several separate strokes that overlap slightly, leave small gaps, and fade out at their ends; the base is a dashed run of short strokes" wait="15" capture="box" open-outputs="true" padding="20" requires="paint" name="areas" embed=true}
:::static
val canvas = PaintCanvas(900, aspect = 2.0, sizeMm = 300.0)

canvas.work(FLine().rect(40.0, 60.0, 280.0, 380.0), rgb(0.2, 0.4, 0.6), Handling.Body, angle = 0.5)
canvas.work(FLine().rect(40.0, 60.0, 280.0, 180.0), rgb(0.85, 0.75, 0.5), Handling.Broad, angle = 0.0)

canvas.stipple(FLine().rect(370.0, 80.0, 260.0, 340.0), rgb(0.7, 0.2, 0.15), size = 6.0, coverage = 1.2, feather = 40.0)

val pen = canvas.brush(BrushKind.Round, 7.0, point = 1.0).load(rgb(0.08, 0.06, 0.05))
canvas.outline(
    FLine().moveTo(700, 420).lineTo(820, 90).lineTo(950, 420).lineTo(700, 420),
    pen,
    OutlineCharacter.Searching,
)

display("main", canvas.png())
```

### Overlapping regions and the fill rule

A region whose rings overlap, or cross themselves, is filled by its `fillRule`, the same attribute
every FLine filler in Field reads (see [Overlaps and fill rules](afield_four_graphics.md#overlaps-and-fill-rules)). With
`FillRule.NON_ZERO` the overlap is painted too; with `FillRule.EVEN_ODD`, or no rule set at all, it
is left bare, as a hole. `work`, `stipple`, `glaze`, `hatch` and `erase` all follow it.

Below, the same two overlapping squares are worked twice, non-zero on the left and even-odd on the
right.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/fill_rule.png" alt="two paintings side by side on white, each of two overlapping squares worked in blue Body strokes. On the left the squares merge into one solid blue shape. On the right the square where they overlap is clean white" wait="15" capture="box" open-outputs="true" padding="20" requires="paint" name="fill_rule" embed=true}
:::static
import afield.graphics.nile.*

val canvas = PaintCanvas(800, aspect = 2.0, sizeMm = 300.0)

fun squares(dx: Double, rule: FillRule) =
    FLine().rect(dx + 60.0, 60.0, 220.0, 220.0).rect(dx + 180.0, 180.0, 220.0, 220.0).also { it.fillRule = rule }

canvas.work(squares(0.0, FillRule.NON_ZERO), rgb(0.2, 0.4, 0.6), Handling.Body, angle = 0.5, clip = true)
canvas.work(squares(500.0, FillRule.EVEN_ODD), rgb(0.2, 0.4, 0.6), Handling.Body, angle = 0.5, clip = true)

display("main", canvas.png())
```

For single marks there is `touch(brush, x, y)`, which presses the brush tip down and lifts it with
no path: a dab. `drag`, `twist` and `angle` move, roll and turn the tip while it is down.

## A drawing under the paint

Pencil and paint share one canvas, so the usual order of work holds: draw first, then paint over
the drawing. Graphite under thin paint shows through, and wherever paint goes over it, it is sealed
into the picture. That gives `hiding` a second job: it decides how much of the drawing survives.

Here a landscape is sketched in 3B, then painted with `work`. The sky is a `Glaze` at hiding
0.25 and the grass is `Broad` strokes at 0.35, so the hill line and the tree trunk read through
both. The tree's crown is `Body` strokes at 0.6, which mostly cover its drawing.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/underdrawing.png" alt="a small landscape painted over a pencil drawing. The top two thirds is a sky of loose horizontal strokes of thin pale blue,, each with a slightly darker edge, and white paper showing between them. Below it, green grass in broad, ragged diagonal strokes, also thin enough to leave flecks of white. A grey pencil line traces the two hills along the horizon through the green and blue, and on the right a thin pencil line for a tree trunk rises through the grass to a dense, dark green crown painted in short opaque strokes" wait="20" capture="box" open-outputs="true" padding="20" requires="paint" name="underdrawing" embed=true}
:::static
val canvas = PaintCanvas(900, aspect = 1.5, sizeMm = 250.0, seed = 3)

// the underdrawing: a horizon, two hills and a tree, in pencil
val hills = FLine().moveTo(40, 380).cubicTo(250, 250, 420, 300, 560, 360).cubicTo(700, 300, 850, 280, 960, 340)
val trunk = FLine().moveTo(700, 560).lineTo(705, 380)
val crown = FLine().moveTo(705, 300).cubicTo(640, 300, 630, 400, 705, 400).cubicTo(780, 400, 770, 300, 705, 300)
val pencil = canvas.pencil("3B")
for (line in [hills, trunk, crown]) canvas.sketch(line, pencil, pressure = 0.7, passes = 2)

// thin paint over it: the pencil shows through a glaze, and is sealed in where paint covers it
val sky =
    FLine()
        .moveTo(0, 0)
        .lineTo(1000, 0)
        .lineTo(1000, 380)
        .cubicTo(850, 280, 700, 300, 560, 360)
        .cubicTo(420, 300, 250, 250, 0, 380)
        .lineTo(0, 0)
val land =
    FLine()
        .moveTo(0, 380)
        .cubicTo(250, 250, 420, 300, 560, 360)
        .cubicTo(700, 300, 850, 280, 1000, 340)
        .lineTo(1000, 667)
        .lineTo(0, 667)
        .lineTo(0, 380)
canvas.work(sky, rgb(0.55, 0.7, 0.85), Handling.Glaze, hiding = 0.25, angle = 0.0)
canvas.work(land, rgb(0.45, 0.6, 0.3), Handling.Broad, hiding = 0.35, angle = -0.2)
canvas.work(crown, rgb(0.2, 0.35, 0.15), Handling.Body, hiding = 0.6, width = 14.0)

display("main", canvas.png())
```

## Tube paints, glazes and age

Instead of a colour, a brush can be loaded from the crate's catalogue of historical tube paints,
mixed by parts: `brush.load(mapOf("lead white" to 3.0, "vermilion" to 1.0))`. The tubes mix the way
paint does, weighted by how strongly each pigment tints, and the pile keeps their hiding, stiffness
and drying rate. `Tubes.names` lists the catalogue. Look up a tube with `Tubes["smalt"]`.
Field suggests tube names inside the quotes. `Tubes.mix(...)` gives the colour of a mixture
without painting it, and `Tubes.mixSpectral(...)`
mixes any colours as pigments rather than as light. For a swatch strip that uses the same
mixing rules, see [Mix paint with the same endpoints](colors_examples.md#mix-paint-with-the-same-endpoints).

Two more steps finish a painting:

- `glaze(color, region, coats)` lays a transparent film over dry paint. Over the whole canvas,
  a thin warm glaze looks like old varnish.
- `crack()` grows craquelure through the paint and ground, with cupping and dirt in the cracks.
  `CrackKind.Aged` gives a hierarchy of cracks that developed unevenly, and `CrackKind.Even` one
  uniform network. Cracks open a few dozen micrometres, so like pencil they need a small `sizeMm`
  to show.

This one mixes each band from two parts lead white to one part of a different tube, dries the
painting, glazes it lightly and cracks it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/aged.png" alt="seven wavy horizontal bands of oil paint on a red-brown primed canvas whose linen weave shows faintly. Each band is lead white mixed with a different tube, top to bottom: a soft grey-blue, a sage green, a pale cream yellow, a salmon, a dusty pink, a pale terracotta and a warm grey. Relief lighting picks out bristle ridges and the ragged ends of each band, and a network of fine dark hairline cracks runs across bands and ground alike, in irregular cells" wait="20" capture="box" open-outputs="true" padding="20" requires="paint" name="aged" embed=true}
:::static
val canvas = PaintCanvas(900, aspect = 1.25, ground = PaintGround.Oil, sizeMm = 250.0, seed = 5)
val brush = canvas.brush(BrushKind.Filbert, width = 70.0)
val tubes = ["ultramarine blue", "viridian", "Naples yellow", "vermilion", "rose madder", "burnt sienna", "bone black"]
tubes.forEachIndexed { i, tube ->
    brush.load(mapOf("lead white" to 2.0, tube to 1.0))
    canvas.stroke(
        FLine().moveTo(60, 90 + i * 100).cubicTo(400, 40 + i * 100, 600, 160 + i * 100, 940, 80 + i * 100),
        brush,
    )
}
canvas.dry()
canvas.glaze(rgb(0.6, 0.45, 0.2), coats = 0.15) // old varnish
canvas.crack(CrackKind.Aged)

display("main", canvas.png(relief = 0.8, gloss = 0.3))
```

## Pigments that stay in the paint

On engine 10, a tube is its measured pigment, and stays one after it is mixed:
`PaintCanvas(900, engine = 10)`. Pure colours come out deeper, and each pigment tints white in its own way.
Below, four tubes are painted with engine 5 on the left and engine 10 on the right. Each band is the
pure tube at its left end and four parts lead white to one of the tube at its right.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/pigments.png" alt="two paintings side by side on white, each with four rows of two short bristle-streaked bands: a pure tube, then the same tube in white. On the left, engine 5: ultramarine is a bright blue and its tint a pale grey-blue, Prussian blue a dark navy tinting to a soft blue-grey, vermilion an orange-red tinting to pale pink, chrome yellow tinting to cream. On the right, engine 10: ultramarine is a deep violet-blue and its tint a clear cornflower blue, Prussian blue is almost black and its tint still a strong dark blue, vermilion is a deeper red tinting to rose, and chrome yellow stays a rich golden yellow in white" wait="15" capture="box" open-outputs="true" padding="20" requires="paint" name="pigments" embed=true}
:::static
val tubes = ["ultramarine blue", "Prussian blue", "vermilion", "chrome yellow"]

val pictures = [5, 10].map { engine ->
    val canvas = PaintCanvas(440, aspect = 1.0, engine = engine, seed = 3)
    tubes.forEachIndexed { i, tube ->
        val y = 140 + i * 240
        val brush = canvas.brush(BrushKind.HogFlat, width = 150.0)
        canvas.stroke(FLine().moveTo(60, y).lineTo(470, y), brush.load(mapOf(tube to 1.0)))
        canvas.stroke(FLine().moveTo(560, y).lineTo(940, y), brush.load(mapOf("lead white" to 4.0, tube to 1.0), wipe = 1.0))
    }
    canvas
}
display("main", pngRow(pictures))
```

Because the paint keeps its pigments, you can ask what a passage is made of.
`canvas.pigmentsAt(x, y)` lists the tubes in the wet paint at a point with their shares, whichever
strokes brought them there, and `canvas.carried(brush).tubes` does the same for a brush. Here blue is
dragged through a wet yellow band, and the recipe is read before, in and after the crossing:

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/pigments_at.png" alt="a vertical golden yellow brushstroke on white, crossed by a horizontal dark blue one. Where they cross, the paint turns a mottled olive green, and to the right of the crossing the blue has shifted to a dark blue-green. A table below lists the tubes: at 250 only lead white and Prussian blue, at 500 about half chrome yellow, at 700 mostly white and blue with a few per cent of yellow" wait="15" capture="box" open-outputs="true" padding="20" requires="paint" name="pigments_at" embed=true}
:::static
val canvas = PaintCanvas(700, aspect = 2.2, engine = 10, seed = 6)
val brush = canvas.brush(BrushKind.HogFlat, width = 110.0)
canvas.stroke(FLine().moveTo(500, 40).lineTo(500, 420), brush.load(mapOf("chrome yellow" to 1.0)))
canvas.stroke(FLine().moveTo(80, 230).lineTo(920, 230), brush.load(mapOf("Prussian blue" to 1.0, "lead white" to 2.0), wipe = 1.0))
display("main", canvas.png(wet = true))

fun recipe(x: Double) = canvas.pigmentsAt(x, 230.0).entries.joinToString { (tube, share) -> "$tube ${(share * 100).roundToInt()}%" }
markdown(
    """
    | at x | tubes in the paint |
    |---|---|
    | 250 | ${recipe(250.0)} |
    | 500 | ${recipe(500.0)} |
    | 700 | ${recipe(700.0)} |
    """
        .trimIndent(),
)
```

`work` takes tubes in place of a colour too, and lets each stroke's mixture stray a little from the
pile, as paint that was never stirred quite through does.

## Pastel

Pastel is pigment pressed dry. It has no binder to speak of, so it stays where the paper's tooth catches it.
Take a sheet of `PaintGround.DrawingPaper` with engine 10, and a stick from `canvas.pastel(color)`:

- `PastelKind.Soft` is a thick, crumbly stick, `Hard` a firm square one, and `Pencil` is for detail.
- `canvas.stroke(line, stick, pressure)` draws with its edge. With `side = true` the stick lies flat and
  is dragged broadside, for wide, grainy tone that lets the paper through.
- `canvas.smudge(line)` rubs it with a fingertip, and `smudgeArea(region)` covers a whole region.
- `canvas.mask(region)` lays a piece of paper over part of the sheet, and `liftMask()` takes it away
  with whatever landed on it.
- `canvas.fixDrawing()` sprays fixative, after which it no longer smudges. `dust`, `blowDust` and `tap`
  take loose pastel off again.

Here an orange is built up on dark paper with diagonal strokes, dark to light. Each pass is a smaller
ellipse, so the shadows stay where only the first one went, and the paper's grain breaks up every stroke:

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/pastel.png" alt="a pastel drawing of an orange on dark slate-blue paper. It is built from grainy diagonal strokes, deep red at the right and lower edges, orange over most of it and yellow toward the upper left, where there is a small cream highlight; the paper shows between the strokes. A soft, dark shadow lies under it to the right, smooth where it was rubbed and grainy at its edges, and a short green stalk and one flat green leaf sit on top" wait="30" capture="box" open-outputs="true" padding="20" requires="paint" name="pastel" embed=true}
:::static
val canvas =
    PaintCanvas(
        900,
        aspect = 1.5,
        ground = PaintGround.DrawingPaper,
        groundColor = rgb(0.3, 0.33, 0.38),
        sizeMm = 240.0,
        engine = 10,
        seed = 2,
    )

// fill an ellipse with strokes, back and forth, turned by angle
fun fill(stick: PastelStick, cx: Double, cy: Double, rx: Double, ry: Double, strokes: Int, angle: Double, pressure: Double) {
    for (i in 1..strokes) {
        val v = 2.0 * i / (strokes + 1) - 1
        val u = sqrt(1 - v * v) * if (i % 2 == 0) 1 else -1
        fun at(u: Double) = vec(cx + rx * (u * cos(angle) - v * sin(angle)), cy + ry * (u * sin(angle) + v * cos(angle)), 0)
        canvas.stroke(FLine().moveTo(at(-u)).lineTo(at(u)), stick, pressure = [pressure])
    }
}

// the shadow it casts, softened with a fingertip
fill(canvas.pastel(rgb(0.12, 0.12, 0.2)), 590.0, 520.0, 270.0, 40.0, strokes = 8, angle = 0.0, pressure = 0.7)
canvas.smudge(FLine().moveTo(380, 520).lineTo(840, 525))

// the orange: a deep red, then orange, then yellow, each a smaller ellipse nearer the light
fill(canvas.pastel(rgb(0.62, 0.16, 0.1)), 480.0, 330.0, 200.0, 195.0, strokes = 27, angle = -0.7, pressure = 0.7)
fill(canvas.pastel(rgb(0.9, 0.4, 0.1)), 455.0, 300.0, 165.0, 158.0, strokes = 21, angle = -0.9, pressure = 0.7)
fill(canvas.pastel(rgb(1.0, 0.66, 0.2)), 425.0, 265.0, 105.0, 95.0, strokes = 13, angle = -0.6, pressure = 0.8)
fill(canvas.pastel(rgb(1.0, 0.93, 0.7)), 395.0, 230.0, 34.0, 26.0, strokes = 6, angle = -0.5, pressure = 1.0)

// a stalk in pastel pencil and one leaf
val stalk = canvas.pastel(rgb(0.45, 0.5, 0.25), PastelKind.Pencil)
for (dx in [0, 4, 8]) canvas.stroke(FLine().moveTo(478 + dx, 150).cubicTo(485 + dx, 120, 500 + dx, 105, 530, 97), stalk, pressure = [1.0])
fill(canvas.pastel(rgb(0.4, 0.55, 0.25)), 585.0, 108.0, 62.0, 20.0, strokes = 6, angle = -0.1, pressure = 0.8)

display("main", canvas.png())
```

The papers for [watercolour](watercolor.md) hold pastel as well, from engine 7 on. Let a wash dry,
then draw over it: the grain of the pastel lies on the tops of the paper and the wash shows between.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/pastel_wash.png" alt="pastel over a watercolour wash on cold-pressed paper. A broad, mottled blue wash with scalloped ends fills most of the sheet. On the left, a stick laid flat has left a wide square of fine gold specks and a few larger crumbs, with the blue showing all through it. On the right are seven slanting coral-pink strokes, denser and still grainy" wait="30" timeout="600" capture="box" open-outputs="true" padding="20" requires="paint" name="pastel_wash" embed=true}
:::static
val sheet = PaintCanvas.paper(600, aspect = 2.0, paper = Paper.ColdPress, sizeMm = 240.0, engine = 10, seed = 4)

// a blue wash, left to dry
val round = sheet.waterBrush(110.0).load(Watercolors["ultramarine"] * 6.0)
sheet.wash(FLine().moveTo(80, 130).lineTo(920, 130).moveTo(920, 220).lineTo(80, 220), round, pressure = [1.0], speed = 40.0)
round.load(Watercolors["ultramarine"] * 6.0)
sheet.wash(FLine().moveTo(80, 310).lineTo(920, 310).moveTo(920, 380).lineTo(80, 380), round, pressure = [1.0], speed = 40.0)
sheet.dry()

// over it, a soft stick laid flat, and a few strokes with its edge
val gold = sheet.pastel(rgb(0.98, 0.72, 0.25))
for (i in 1..3) sheet.stroke(FLine().moveTo(150, 250).lineTo(480, 250), gold, pressure = [1.0], side = true)
val pink = sheet.pastel(rgb(0.95, 0.45, 0.4))
for (i in 0 until 7) sheet.stroke(FLine().moveTo(560 + i * 45, 390).lineTo(620 + i * 45, 110), pink, pressure = [0.7])

display("main", sheet.png())
```

## Knives, rags and spatter

Three more tools work the paint without a brush:

- `canvas.knife(width)` is a painting knife, and `knife.load(color)` puts a bead of paint on its
  blade. `canvas.knife(line, knife)` pulls it along a line. The flexible blade rests on the high
  points of the surface and lays a flat-topped slab below its edge, pressing paint out into ridges
  at its ends and leaving a bead where it lifts. `canvas.scrape(line, knife)` presses hard and lays
  nothing: it cuts the wet paint off down to the dry surface, and the blade keeps what it cut.
- `canvas.rag(width)` is a cotton rag bunched into a pad. `canvas.wipe(line, rag)` lifts open paint
  along a line in streaks, where the creases of the cloth touch, and `canvas.blot(rag, x, y)` presses
  it down once. Paint that has begun to set no longer comes away. The face of the rag loads up as it
  works; `canvas.refold(rag)` turns a cleaner face out and `canvas.dampen(rag)` wets it with spirits,
  so that it lifts nearly to the ground.
- `canvas.spatter(brush, x, y, toward)` flicks a loaded brush. Only the paint the hairs can't hold
  flies off, so fluid paint spatters and stiff paint barely does: load with `turps` (turpentine,
  0..0.9 of the paint's volume) for a wet flick. Each drop comes off one hair, so a brush loaded with
  two colours, one on each side (`part = LoadPart(side = ...)`), spatters both.

All three report what they move. `wipe` and `blot` return the mm³ of paint they lifted,
`canvas.carried(knife)` is the paint on the blade, and `stats.wetPaintMm3` is the wet paint left on
the canvas; a scrape takes off the canvas exactly what it puts on the blade.

The box below lays a dark passage, wipes two lights out of it with a rag, knifes a pale band across
it and scrapes through that, then spatters a double-loaded brush. A low lamp from the upper left
(`light = PaintLight.Raking`) shows the slab's ridges and the shine of the wet paint.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/tools.png" alt="an oil canvas whose warm brown ground shows through a dark umber passage of broad, ragged horizontal strokes. A rag has wiped two lighter streaks across its upper half: the first wavy and marked by the creases of the cloth, the second straight, wider and paler, lifted almost to the ground. Lower left, a pale cream slab laid with a painting knife stands up in relief, with torn holes and ragged ends, crossed by two cleared vertical bands where the knife scraped it. Across the lower right, small round drops of red and blue paint are spattered over the dark paint, thinning out to the right" wait="20" capture="box" open-outputs="true" padding="20" requires="paint" name="tools" embed=true}
:::static
val canvas = PaintCanvas(900, aspect = 1.5, ground = PaintGround.Oil, sizeMm = 300.0, seed = 4)
val passage = FLine().rect(60, 60, 880, 540)
canvas.work(passage, rgb(0.22, 0.16, 0.12), handling = Handling.Broad, hiding = 0.7, stiff = 0.3)

val rag = canvas.rag(70.0)
canvas.wipe(FLine().moveTo(120, 170).cubicTo(350, 120, 600, 220, 880, 150), rag, [0.8])
canvas.refold(rag).dampen(rag, 0.8)
canvas.wipe(FLine().moveTo(160, 260).lineTo(840, 250), rag, [0.6])

val knife = canvas.knife(90.0).load(rgb(0.92, 0.85, 0.66), amount = 1.0)
canvas.knife(FLine().moveTo(100, 420).lineTo(900, 400), knife, pressure = 0.4..0.6)
canvas.scrape(FLine().moveTo(240, 330).lineTo(250, 520), knife.wipe())

val flick = canvas.brush(BrushKind.Round, 40.0)
flick.load(rgb(0.8, 0.2, 0.1), stiff = 0.3, turps = 0.5, part = LoadPart(side = -1.0, share = 0.5))
flick.load(rgb(0.2, 0.45, 0.8), stiff = 0.3, turps = 0.5, wipe = 0.0, part = LoadPart(side = 1.0, share = 0.5))
canvas.spatter(flick, 150.0, 540.0, toward = 600.0 to -60.0, spread = 0.3, force = 0.6)

display("main", canvas.png(wet = true, light = PaintLight.Raking))
```

## Folding, pressing and rubbing

You can also move wet paint by folding the canvas, pressing a plate onto it or rubbing it with a
thumb. These gestures come from Dan Fountain's [Fold & Squish](https://danfountain.com/blog/paint-that-squishes), where thick paint is folded,
squashed, rubbed and peeled. Field follows the method he describes; none of its code is used.

- [`canvas.fold(x, y, dx, dy)`](reference/graphics.md#paintcanvas-kt--paintcanvas--fold) folds the canvas along the line through `(x, y)` running toward
  `(dx, dy)`. The half on the left of that direction is pressed onto the other half, then the canvas
  is opened again. Where the paint on a point and on its mirror image is thick enough to meet through
  the gap the `pressure` leaves, the two films swap `transfer` of themselves (0.5 makes them one
  mixture). Pressure spreads the squashed paint outward for `spread` of the time it takes to level,
  thick paint faster than thin. Opening the fold splits the film between the two sides: evenly at
  `peel = 0`, and in branching ridges `ridge` units apart as `peel` rises. Where one side keeps a
  ridge, its mirror is bare. Past `peel = 0.67` the film splits wholly. A fold along x or y prints
  an exact mirror image; a diagonal fold is mirrored to within a pixel.
- [`canvas.press(x, y, radius)`](reference/graphics.md#paintcanvas-kt--paintcanvas--press) presses a flat plate onto the paint and peels it off toward
  `(dx, dy)`. The plate takes `take` of the film it touched, unevenly, in the same kind of ridges. This
  is a monotype pull, or a palm pressed down and lifted.
- [`canvas.rub(line, radius, pressure)`](reference/graphics.md#paintcanvas-kt--paintcanvas--rub) drags a thumb along a line. It picks up the paint that stands
  above the film a light touch rides on and lays it down further along. The paint is drawn out and
  thins as it goes, in streaks where the skin presses harder, and colours smear into each other.

Each returns a `Squished`: the mm³ of paint that ended up somewhere else on the canvas, counted once,
and the mm³ taken off it (`liftedMm3`, what a plate took or a thumb still holds).
`canvas.wetMm3` is all the wet paint on the canvas. A fold or a rub leaves it unchanged. A plate
lowers it by exactly what the plate reports. Paint that has started to set moves less, and dry paint
does not move.

The [`PaintCanvas`](reference/graphics.md#paintcanvas-kt-paintcanvas) example below lays three thick strokes on the left half, folds the canvas down the middle and opens
it. The top image is the canvas before the fold, the bottom one after: each stroke is printed onto
the right half, and the two prints carry opposite ridges where the film split.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/fold.png" alt="two canvases, one above the other. The top one has three thick strokes on its left half: red, blue and yellow, with bristle ridges. In the bottom one each stroke has been printed onto the right half as a mirror image, and both halves are broken by streaky bare patches running away from the fold: where one half kept paint, its mirror is bare" wait="20" capture="box" open-outputs="true" padding="20" requires="paint" name="fold" embed=true scale=1}
:::static
val canvas = PaintCanvas(900, aspect = 1.4, seed = 7)
val brush = canvas.brush(BrushKind.HogFlat, width = 70.0)
val strokes = [
    rgb(0.75, 0.1, 0.08) to FLine().moveTo(300, 150).cubicTo(380, 200, 440, 260, 500, 290),
    rgb(0.1, 0.2, 0.6) to FLine().moveTo(230, 360).cubicTo(330, 320, 420, 400, 490, 430),
    rgb(0.95, 0.75, 0.15) to FLine().moveTo(340, 560).lineTo(500, 520),
]
for ((color, line) in strokes) {
    brush.load(color, amount = 4.0, stiff = 0.5)
    canvas.stroke(line, brush, pressure = 1.0..1.0)
}
display("before", canvas.png(wet = true, light = PaintLight.Raking))

// fold along x = 500, press, and open it again
canvas.fold(500.0, 0.0, pressure = 0.9, spread = 0.5, peel = 0.8, ridge = 18.0)
display("main", canvas.png(wet = true, light = PaintLight.Raking))
```

Next, a plate is pressed onto a wet passage and peeled off, and then a thumb is rubbed across three
stripes, so their colours smear into each other.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/press_rub.png" alt="two canvases, one above the other. In the top one a blue passage of broad strokes is crossed by a thick cream bar; on its left a round patch, where a plate was pressed and peeled, is mottled pale blue with ridged, lifted paint, and the cream bar there is wrinkled. In the bottom one three vertical stripes, red, yellow and blue, are crossed by three horizontal smears dragged to the right, red pulled into yellow and yellow into blue, which turns green where they meet" wait="20" capture="box" open-outputs="true" padding="20" requires="paint" name="press_rub" embed=true scale=1}
:::static
val plate = PaintCanvas(900, aspect = 1.4, seed = 8)
plate.work(FLine().rect(150, 150, 700, 420), rgb(0.12, 0.3, 0.55), handling = Handling.Broad, stiff = 0.5)
val wide = plate.brush(BrushKind.HogFlat, width = 90.0)
wide.load(rgb(0.95, 0.85, 0.7), amount = 4.0, stiff = 0.5)
plate.stroke(FLine().moveTo(200, 360).lineTo(800, 360), wide, pressure = 1.0..1.0)
plate.press(330.0, 360.0, radius = 150.0, pressure = 0.9, take = 0.5, peel = 0.8, ridge = 12.0)
display("main", plate.png(wet = true, light = PaintLight.Raking))

val thumb = PaintCanvas(900, aspect = 1.4, seed = 9)
val brush = thumb.brush(BrushKind.HogFlat, width = 60.0)
val palette = [rgb(0.8, 0.15, 0.1), rgb(0.95, 0.75, 0.15), rgb(0.1, 0.25, 0.6)]
for ((i, color) in palette.withIndex()) {
    brush.load(color, amount = 3.0, stiff = 0.4)
    thumb.stroke(FLine().moveTo(180 + i * 70, 150).lineTo(180 + i * 70, 560), brush, pressure = 1.0..1.0)
}
thumb.rub(FLine().moveTo(120, 220).lineTo(820, 230), radius = 30.0, pressure = 0.4)
thumb.rub(FLine().moveTo(120, 360).lineTo(820, 350), radius = 40.0, pressure = 0.9)
thumb.rub(FLine().moveTo(120, 500).cubicTo(400, 420, 600, 600, 860, 480), radius = 35.0, pressure = 0.7)
display("rubbed", thumb.png(wet = true, light = PaintLight.Raking))
```

The [paint_fold_press](agent_transcripts.md#paint_fold_press) starting point has a box for each
gesture, and each shows the canvas before and after.

??? aside "What Field took from Fold & Squish, and what it already had"
    The paint canvas already had thick paint (bristle ridges, the knife's slab, relief lighting,
    gloss, drying, cracks), so none of that was rebuilt. What Fold & Squish has and Field did not is
    gestures that act on the wet film as a whole: a second surface pressed onto it, then pulled away.
    Field took four ideas from it: paint transfers only where it is thick enough to touch; pressure
    spreads the squashed film; peeling splits the film in ridges, and the two surfaces get opposite
    patterns; a moving pressure drags the paint. These are new Rust kernels over the crate's wet
    layer (`native/field-paint/vendor/paint/src/field/squish.rs`). Fold & Squish runs per-pixel
    pigment, height, wetness and drift on the GPU. Field's engine is single-threaded Rust. On a
    1600 × 1280 canvas on an M-series Mac a fold takes about 160 ms, a plate 60 ms and a rub 30 ms,
    against 530 ms for one heavy brush stroke. So the gestures are not the bottleneck; the brushes
    are. Blowing came later (next section). The tests (`SquishTest`, and the Rust tests in
    `squish.rs`) check that paint is conserved, that an even fold prints a mirror image, and that a
    peel leaves complementary ridges.

### Blowing paint

Air pushed into wet paint does not advance as a straight front. Wherever the front bulges a little,
the paint ahead gives way more easily, so the bulge grows, and the front breaks into fingers that
split again: viscous fingering, the Saffman–Taylor instability. The more viscous the paint is than
what pushes into it, the more the fingers branch.

[`canvas.blow(line, radius, pressure)`](reference/graphics.md#paintcanvas-kt--paintcanvas--blow) blows air through a straw or an airbrush along any FLine. Where
the jet meets wet paint, the paint runs away ahead of it, more along the direction of travel than
back, and the air follows it in as fingers about `tendril` units wide. `contrast` sets how much more
viscous the paint is than the air: 1 gives a compact blot, 100 or more a branching tree. Leave it
out and it comes from the paint, so thinned paint throws finer tendrils than stiff paint. The paint
the air passes is pushed to the tendrils' sides and tips, so a thin film is left behind with thick
rims at the edges, and the solvent in that film evaporates faster. Paint is moved, never made or
lost: `canvas.wetMm3` is the same before and after. `blow` returns a `Blown` with the mm³ moved and
`branching`, how far the fingers spread for their area (about 1 for a round blot, 2 or more for a
branching tree).

The box below lays a thick blue film and blows across it along a curve. The top image is before,
the bottom one after.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/blow.png" alt="two canvases, one above the other. The top one has a broad, thick band of blue paint with bristle ridges. In the bottom one a curved path has been blown across the band: the paint is cleared along it to a thin pale film, with short, fine tendrils fraying out from both edges of the track into the blue and dark rims of pushed-up paint along them" wait="30" capture="box" open-outputs="true" padding="20" requires="paint" name="blow" embed=true scale=1}
:::static
val canvas = PaintCanvas(900, aspect = 1.4, seed = 11)
val brush = canvas.brush(BrushKind.HogFlat, width = 120.0)
brush.load(rgb(0.1, 0.18, 0.55), amount = 5.0, stiff = 0.3)
for (y in [220, 330, 440, 550]) canvas.stroke(FLine().moveTo(120, y).lineTo(880, y), brush, pressure = 1.0..1.0)
display("before", canvas.png(wet = true, light = PaintLight.Raking))

// a straw, blown along a curve through the film
canvas.blow(FLine().moveTo(150, 480).cubicTo(350, 250, 600, 600, 850, 300), radius = 14.0, pressure = 0.9, tendril = 9.0)
display("main", canvas.png(wet = true, light = PaintLight.Raking))
```

The same puff of air at one point, into the same film, with three viscosity contrasts: 1.5, 8 and
200, left to right.

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/blow_contrast.png" alt="a canvas with a thick blue band and three blown spots in a row. each spot is a small round clearing with thin, pale, branching fingers running out from it into the paint; the left spot's fingers stay closer to it and the right spot's reach furthest" wait="30" capture="box" open-outputs="true" padding="20" requires="paint" name="blow_contrast" embed=true scale=1}
:::static
val canvas = PaintCanvas(900, aspect = 2.4, seed = 12)
val brush = canvas.brush(BrushKind.HogFlat, width = 130.0)
brush.load(rgb(0.1, 0.18, 0.55), amount = 5.0, stiff = 0.3)
for (y in [140, 260]) canvas.stroke(FLine().moveTo(60, y).lineTo(940, y), brush, pressure = 1.0..1.0)
for ((x, contrast) in [170.0 to 1.5, 500.0 to 8.0, 830.0 to 200.0]) {
    canvas.blow(FLine().moveTo(x, 200).lineTo(x + 2, 200), radius = 16.0, pressure = 1.0, contrast = contrast, tendril = 8.0)
}
display("main", canvas.png(wet = true, light = PaintLight.Raking))
```

The [paint_blow_fingers](agent_transcripts.md#paint_blow_fingers) starting point gives you both
examples to try and change.

??? aside "How the fingers are grown"
    The pattern is the dielectric breakdown model (Niemeyer, Pietronero and Wiesmann, 1984) on a
    coarse grid over the wet film (`native/field-paint/vendor/paint/src/field/fingers.rs`). The
    pressure in the paint obeys Darcy's law in a thin gap, with the paint's mobility from its
    stiffness and how far it has set, held at the edge of the jet's reach. The front advances a cell
    at a time, chosen with probability proportional to the local pressure gradient raised to
    `eta = 1.5 (1 - 1/contrast)`: 0 is Eden growth, 1 DLA. Each finger is drawn along the segment it
    grew, between points jittered inside their cells, `tendril` wide, so fingers run at any angle;
    the paint in a finger's way is pushed out to its sides and tip. `SquishTest` pins that a blow
    conserves the wet paint and that branching rises with contrast. The same fingering was tried for
    the fold's and plate's peel and set aside: the ridged peel read better.

## Brushes made to order

A `BrushKind` is a starting point. `brush(kind, width, config = BrushConfig(...))` changes how the
brush is made: `bristles` (how many hairs it is simulated with), `stiffness` (0 soft sable to 1
stiff hog), `length` (how far the tips trail behind the contact), `lay` (how thick a full brush
lays paint), `run` (how far a load lasts), `pickup` and `push` (how much wet paint each hair takes
up or ploughs aside), `splay`, `ragged` and `point`. Anything left out keeps the kind's own value,
and `brush.config` reads back what the brush is. Below, the same hog flat, each dipped in the same
paint and stroked the same way: as it comes, with 12 bristles, with 40 ragged ones, taking up and
ploughing aside most of the paint it passes over, and laying a thin film that lasts:

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/configured.png" alt="five dark blue S-shaped strokes from the same hog flat brush on cream paper. The first is a solid band. The second, with 12 bristles, splits into separate streaks and runs out into thin lines at its lower end. The third, with 40 ragged bristles, is solid at the top and frays into a broken end. The fourth, which takes up and ploughs aside most of the paint, is striped light and dark along its length, with dark ridges at its edges. The fifth, laying a thin film that lasts, is paler and finely streaked all the way down" wait="10" capture="box" open-outputs="true" padding="20" requires="paint" name="configured" embed=true}
:::static
val canvas = PaintCanvas(900, aspect = 1.6, groundColor = rgb(0.97, 0.96, 0.92), sizeMm = 300.0)
val configs = [
    null,
    BrushConfig(bristles = 12),
    BrushConfig(bristles = 40, ragged = 1.0),
    BrushConfig(pickup = 0.9, push = 0.9),
    BrushConfig(lay = 0.4, run = 900.0),
]
configs.forEachIndexed { i, config ->
    val brush = canvas.brush(BrushKind.HogFlat, width = 60.0, config = config)
    brush.load(rgb(0.12, 0.13, 0.2), amount = 0.6)
    val x = 110.0 + i * 190
    canvas.stroke(FLine().moveTo(x, 50).cubicTo(x + 90, 230, x - 90, 400, x, 580), brush, pressure = 0.9..0.5)
}
display("main", canvas.png())
```

[Paint settings, swept](paint_sweeps.md) takes most of these settings, and the paint's own, well
past their usual range, painting the same gesture with a moving-hairs brush and an ordinary one.

## Brushes that stay dirty

A brush keeps what it picks up. Stroked through wet paint, it carries some of that colour into its
next stroke, and `load` mixes new paint into what is left unless `wipe` takes it out first. To come
back to the same brush later, keep it: a [`PaintToolbox`](reference/graphics.md#painttoolbox-kt-painttoolbox) holds brushes, knives, rags and pencils by
name.

```diffstatic {data-lang=kotlin}
val tools = PaintToolbox()
tools["sky"] = canvas.brush(BrushKind.HogFlat, 45.0)
tools.brush("sky").load(rgb(0.45, 0.55, 0.75))
canvas.stroke(sky, tools.brush("sky"))
// later, dirty with the earth it was dragged through
canvas.stroke(horizon, tools.brush("sky"))
tools.save(file) // every bristle's paint, the knife's bead, the rag's faces
val again = PaintToolbox.load(file) // carries on exactly as the tools would have
```

Here the sky brush paints once clean, is dragged through a wet band of earth, and the toolbox is
saved. Topped up with blue without wiping, the brush paints a greyer second stroke; the same brush
loaded back from the file paints the third, just as grey:

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/dirty.png" alt="four horizontal hog-flat strokes on cream. The top is a clean mid blue. The bottom is a band of brown earth with a streak dragged along it by the blue brush. Between them, two blue strokes dulled to grey-violet by the earth the brush carried, one from the brush itself and one from the same brush loaded back from a saved toolbox, matching each other" wait="10" capture="box" open-outputs="true" padding="20" requires="paint" name="dirty-brush" embed=true}
:::static
val canvas = PaintCanvas(900, aspect = 1.6, groundColor = rgb(0.97, 0.96, 0.92))
val tools = PaintToolbox()
tools["sky"] = canvas.brush(BrushKind.HogFlat, 45.0)
tools["earth"] = canvas.brush(BrushKind.HogFlat, 70.0)

// A wet band of earth along the bottom.
tools.brush("earth").load(rgb(0.45, 0.28, 0.12))
canvas.stroke(FLine().moveTo(60, 500).lineTo(940, 500), tools.brush("earth"))

// The clean sky brush: its first stroke, then dragged along through the wet earth.
tools.brush("sky").load(rgb(0.45, 0.55, 0.75))
canvas.stroke(FLine().moveTo(60, 90).lineTo(940, 90), tools.brush("sky"))
canvas.stroke(FLine().moveTo(300, 480).lineTo(700, 520), tools.brush("sky"))

// Keep the toolbox as it is now, dirty brush and all.
val file = java.io.File.createTempFile("toolbox", ".bin")
tools.save(file)

// Topped up with the same blue without wiping, the brush paints a dirtier horizon.
tools.brush("sky").load(rgb(0.45, 0.55, 0.75), amount = 0.5, wipe = 0.0)
canvas.stroke(FLine().moveTo(60, 230).lineTo(940, 230), tools.brush("sky"))

// The saved toolbox, loaded and topped up the same way, paints the same dirty stroke.
val again = PaintToolbox.load(file)
again.brush("sky").load(rgb(0.45, 0.55, 0.75), amount = 0.5, wipe = 0.0)
canvas.stroke(FLine().moveTo(60, 360).lineTo(940, 360), again.brush("sky"))

display("main", canvas.png())
```

`canvas.carried(brush)` reports the colour and volume of the paint in a brush, and
`tools.describe(canvas)` says the same for every tool. Each tool also snapshots on its own:
`brush.state()` and `PaintBrush.restore(state)`. [AI4 paints](ai4_painting.md) keeps its painter's
brushes this way, so a conversation rewound to an earlier request gets its brushes back as dirty as
they were.

## Strokes kept as data

Wouldn't it be nice to come back to one stroke in a finished painting and move it a little?
Use `PaintStrokes` to keep a list of the marks as you make them. Each record holds its path,
pressure, brush, width and colour, with an address (`s1`, `s2`, ...) that stays with it. The picture
is painted from the list whenever you ask for it, so changing a stroke means changing its record
and painting again. This is the method of
[Klad](https://github.com/klad-app/klad), a painting app built so that an agent can read and edit
the strokes; the simulation underneath is still this page's canvas.

This box paints Sprout, a small creature, stroke by stroke. Each `add` returns the stroke's address, and
`group` puts strokes under a name that addresses all of them at once:

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/strokes_creature.png" alt="a cream canvas with a round green creature in the middle, its body made of eleven horizontal hog-flat strokes in two alternating olive greens, with five dark green filbert leaves sprouting from the top of its head, two pale eyes with dark pupils, a thin brown smiling mouth, a faint pink smudge on its left cheek and two brown legs" wait="20" capture="box" open-outputs="true" padding="20" requires="paint" name="strokes_creature" embed=true}
:::static
// points around an ellipse from angle a0 to a1 (radians), as [x0, y0, x1, y1, ...]
fun arc(cx: Double, cy: Double, rx: Double, ry: Double, a0: Double, a1: Double, n: Int = 24) = (0..n).flatMap {
    val a = a0 + (a1 - a0) * it / n
    [cx + rx * cos(a), cy + ry * sin(a)]
}

val sheet = PaintStrokes(700, aspect = 1.4, seed = 3)
// the body: rows of a hog flat, filling an ellipse
for (i in -5..5) {
    val y = 400.0 + i * 26
    val w = 190 * sqrt(1 - (i / 6.0).pow(2))
    sheet.add(
        [500 - w, y, 500 + w, y + 6],
        color = if (i % 2 == 0) "#8a9a3a" else "#a0a848",
        brush = BrushKind.HogFlat,
        width = 34.0,
        group = "body",
    )
}
// legs, and leaves sprouting from the head
sheet.add([430.0, 540.0, 420.0, 640.0], color = "#4a3a20", brush = BrushKind.HogFlat, width = 26.0, group = "legs")
sheet.add([570.0, 540.0, 585.0, 640.0], color = "#4a3a20", brush = BrushKind.HogFlat, width = 26.0, group = "legs")
for (a in [-2.3, -1.9, -1.57, -1.25, -0.85]) {
    val x = 500 + 60 * cos(a)
    val y = 290 + 30 * sin(a)
    sheet.add(
        [x, y, x + 60 * cos(a) - 12, y + 60 * sin(a), x + 120 * cos(a), y + 110 * sin(a)],
        color = "#2f6a2a",
        brush = BrushKind.Filbert,
        width = 30.0,
        pressure = 0.9 to 0.4,
        group = "leaves",
    )
}
// eyes, a smiling mouth and a pink smudge on one cheek
for (x in [440.0, 560.0]) {
    sheet.add([x - 8, 360.0, x + 8, 362.0], color = "#f4f0e4", width = 44.0, pressure = 1.0 to 1.0, group = "eyes")
    sheet.add([x, 364.0, x + 8, 365.0], color = "#1a1a1a", width = 16.0, pressure = 1.0 to 1.0, group = "eyes")
}
sheet.add(arc(500.0, 420.0, 70.0, 45.0, 0.4, PI - 0.4), color = "#3a1a10", width = 10.0, group = "mouth")
sheet.add(
    [400.0, 440.0, 410.0, 445.0],
    color = "#e07080",
    brush = BrushKind.Badger,
    width = 50.0,
    hiding = 0.6,
    group = "smudge",
)

display("main", sheet.png())
println(sheet.describe())
```

`sheet.describe()` lists every stroke with its address, group, colour, brush, width and bounds,
which is what an agent reads before it edits. Shown as markdown, Sprout's list is:

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/strokes_list.png" alt="a monospaced list of the creature's 24 strokes, one per line: s1 to s11 in the body group, alternating colours #a0a848 and #8a9a3a, HogFlat, width 34, each with its bounds; s12 and s13 the brown legs; s14 to s18 the green Filbert leaves; s19 to s22 the eyes, pale then dark; s23 the mouth, a Round of width 10; s24 the pink Badger smudge" wait="20" capture="box" open-outputs="true" padding="20" requires="paint" name="strokes_list" embed=true variant=true}
:::static
:::fold the creature from the first example
// points around an ellipse from angle a0 to a1 (radians), as [x0, y0, x1, y1, ...]
fun arc(cx: Double, cy: Double, rx: Double, ry: Double, a0: Double, a1: Double, n: Int = 24) = (0..n).flatMap {
    val a = a0 + (a1 - a0) * it / n
    [cx + rx * cos(a), cy + ry * sin(a)]
}

val sheet = PaintStrokes(700, aspect = 1.4, seed = 3)
// the body: rows of a hog flat, filling an ellipse
for (i in -5..5) {
    val y = 400.0 + i * 26
    val w = 190 * sqrt(1 - (i / 6.0).pow(2))
    sheet.add(
        [500 - w, y, 500 + w, y + 6],
        color = if (i % 2 == 0) "#8a9a3a" else "#a0a848",
        brush = BrushKind.HogFlat,
        width = 34.0,
        group = "body",
    )
}
// legs, and leaves sprouting from the head
sheet.add([430.0, 540.0, 420.0, 640.0], color = "#4a3a20", brush = BrushKind.HogFlat, width = 26.0, group = "legs")
sheet.add([570.0, 540.0, 585.0, 640.0], color = "#4a3a20", brush = BrushKind.HogFlat, width = 26.0, group = "legs")
for (a in [-2.3, -1.9, -1.57, -1.25, -0.85]) {
    val x = 500 + 60 * cos(a)
    val y = 290 + 30 * sin(a)
    sheet.add(
        [x, y, x + 60 * cos(a) - 12, y + 60 * sin(a), x + 120 * cos(a), y + 110 * sin(a)],
        color = "#2f6a2a",
        brush = BrushKind.Filbert,
        width = 30.0,
        pressure = 0.9 to 0.4,
        group = "leaves",
    )
}
// eyes, a smiling mouth and a pink smudge on one cheek
for (x in [440.0, 560.0]) {
    sheet.add([x - 8, 360.0, x + 8, 362.0], color = "#f4f0e4", width = 44.0, pressure = 1.0 to 1.0, group = "eyes")
    sheet.add([x, 364.0, x + 8, 365.0], color = "#1a1a1a", width = 16.0, pressure = 1.0 to 1.0, group = "eyes")
}
sheet.add(arc(500.0, 420.0, 70.0, 45.0, 0.4, PI - 0.4), color = "#3a1a10", width = 10.0, group = "mouth")
sheet.add(
    [400.0, 440.0, 410.0, 445.0],
    color = "#e07080",
    brush = BrushKind.Badger,
    width = 50.0,
    hiding = 0.6,
    group = "smudge",
)
:::endfold
markdown("```text\n" + sheet.describe() + "```")
```

### Editing by address

`apply` takes a batch of edits as JSON, the form an agent writes them in. Give each edit an
`op` (operation) and, for edits to existing strokes, an `at` (which strokes to edit). Use an
address, `@group`, `*` for all strokes, or several separated by commas. This batch turns the leaves
orange, bends the middle of the mouth up 45 units so the smile becomes a frown, and moves the smudge across to the other cheek. `copy()` keeps the original to
compare with:

```diff_runner {data-lang=kotlin screenshot="assets/paint_canvas/strokes_edited.png" alt="two copies of the green creature side by side. On the left it is as first painted, with green leaves, a smile and a pink smudge on its left cheek. On the right its leaves are burnt orange, its mouth is a downturned frown, and the pink smudge sits on its right cheek, blended into the green body there; everything else is the same" wait="20" capture="box" open-outputs="true" padding="20" requires="paint" name="strokes_edited" embed=true variant=true}
:::before
// points around an ellipse from angle a0 to a1 (radians), as [x0, y0, x1, y1, ...]
fun arc(cx: Double, cy: Double, rx: Double, ry: Double, a0: Double, a1: Double, n: Int = 24) = (0..n).flatMap {
    val a = a0 + (a1 - a0) * it / n
    [cx + rx * cos(a), cy + ry * sin(a)]
}

val sheet = PaintStrokes(700, aspect = 1.4, seed = 3)
// the body: rows of a hog flat, filling an ellipse
for (i in -5..5) {
    val y = 400.0 + i * 26
    val w = 190 * sqrt(1 - (i / 6.0).pow(2))
    sheet.add(
        [500 - w, y, 500 + w, y + 6],
        color = if (i % 2 == 0) "#8a9a3a" else "#a0a848",
        brush = BrushKind.HogFlat,
        width = 34.0,
        group = "body",
    )
}
// legs, and leaves sprouting from the head
sheet.add([430.0, 540.0, 420.0, 640.0], color = "#4a3a20", brush = BrushKind.HogFlat, width = 26.0, group = "legs")
sheet.add([570.0, 540.0, 585.0, 640.0], color = "#4a3a20", brush = BrushKind.HogFlat, width = 26.0, group = "legs")
for (a in [-2.3, -1.9, -1.57, -1.25, -0.85]) {
    val x = 500 + 60 * cos(a)
    val y = 290 + 30 * sin(a)
    sheet.add(
        [x, y, x + 60 * cos(a) - 12, y + 60 * sin(a), x + 120 * cos(a), y + 110 * sin(a)],
        color = "#2f6a2a",
        brush = BrushKind.Filbert,
        width = 30.0,
        pressure = 0.9 to 0.4,
        group = "leaves",
    )
}
// eyes, a smiling mouth and a pink smudge on one cheek
for (x in [440.0, 560.0]) {
    sheet.add([x - 8, 360.0, x + 8, 362.0], color = "#f4f0e4", width = 44.0, pressure = 1.0 to 1.0, group = "eyes")
    sheet.add([x, 364.0, x + 8, 365.0], color = "#1a1a1a", width = 16.0, pressure = 1.0 to 1.0, group = "eyes")
}
sheet.add(arc(500.0, 420.0, 70.0, 45.0, 0.4, PI - 0.4), color = "#3a1a10", width = 10.0, group = "mouth")
sheet.add(
    [400.0, 440.0, 410.0, 445.0],
    color = "#e07080",
    brush = BrushKind.Badger,
    width = 50.0,
    hiding = 0.6,
    group = "smudge",
)

display("main", sheet.png())
println(sheet.describe())
:::after
// points around an ellipse from angle a0 to a1 (radians), as [x0, y0, x1, y1, ...]
fun arc(cx: Double, cy: Double, rx: Double, ry: Double, a0: Double, a1: Double, n: Int = 24) = (0..n).flatMap {
    val a = a0 + (a1 - a0) * it / n
    [cx + rx * cos(a), cy + ry * sin(a)]
}

val sheet = PaintStrokes(700, aspect = 1.4, seed = 3)
// the body: rows of a hog flat, filling an ellipse
for (i in -5..5) {
    val y = 400.0 + i * 26
    val w = 190 * sqrt(1 - (i / 6.0).pow(2))
    sheet.add(
        [500 - w, y, 500 + w, y + 6],
        color = if (i % 2 == 0) "#8a9a3a" else "#a0a848",
        brush = BrushKind.HogFlat,
        width = 34.0,
        group = "body",
    )
}
// legs, and leaves sprouting from the head
sheet.add([430.0, 540.0, 420.0, 640.0], color = "#4a3a20", brush = BrushKind.HogFlat, width = 26.0, group = "legs")
sheet.add([570.0, 540.0, 585.0, 640.0], color = "#4a3a20", brush = BrushKind.HogFlat, width = 26.0, group = "legs")
for (a in [-2.3, -1.9, -1.57, -1.25, -0.85]) {
    val x = 500 + 60 * cos(a)
    val y = 290 + 30 * sin(a)
    sheet.add(
        [x, y, x + 60 * cos(a) - 12, y + 60 * sin(a), x + 120 * cos(a), y + 110 * sin(a)],
        color = "#2f6a2a",
        brush = BrushKind.Filbert,
        width = 30.0,
        pressure = 0.9 to 0.4,
        group = "leaves",
    )
}
// eyes, a smiling mouth and a pink smudge on one cheek
for (x in [440.0, 560.0]) {
    sheet.add([x - 8, 360.0, x + 8, 362.0], color = "#f4f0e4", width = 44.0, pressure = 1.0 to 1.0, group = "eyes")
    sheet.add([x, 364.0, x + 8, 365.0], color = "#1a1a1a", width = 16.0, pressure = 1.0 to 1.0, group = "eyes")
}
sheet.add(arc(500.0, 420.0, 70.0, 45.0, 0.4, PI - 0.4), color = "#3a1a10", width = 10.0, group = "mouth")
sheet.add(
    [400.0, 440.0, 410.0, 445.0],
    color = "#e07080",
    brush = BrushKind.Badger,
    width = 50.0,
    hiding = 0.6,
    group = "smudge",
)
val edited = sheet.copy()
edited.apply(
    """[
  {"op": "recolor", "at": "@leaves", "color": "#c0602a"},
  {"op": "bend", "at": "@mouth", "dy": -45},
  {"op": "move", "at": "@smudge", "dx": 200}
]""",
)
val before = sheet.render()
val after = edited.render()
:::fold Measuring the pixels changed by the edit
// how much of the picture changed, and how much of that lies outside the edited strokes
val a = before.render()
val b = after.render()
val w = before.widthPx
val touched = edited.select("@leaves, @mouth, @smudge").flatMap { [sheet[it]!!.bounds(), edited[it]!!.bounds()] }
fun inside(i: Int) = touched.any { r ->
    val x = (i % w) * 1000.0 / w
    val y = (i / w) * 1000.0 / w
    x in r[0] - 20..r[2] + 20 && y in r[1] - 20..r[3] + 20
}
val changed = a.indices.filter { a[it] != b[it] }
println(
    "${changed.size} of ${a.size} pixels changed; ${changed.count { !inside(it) }} more than 20 units outside the edited strokes",
)
:::endfold
display("main", pngRow([before, after]))
```

The ops are `recolor`, `restyle` (width, brush, hiding, pressure), `move`, `bend` (the middle of
the path moves, the ends stay), `delete`, `hide` and `show`, `group`, `reorder` (a stroke's place
in the painting order), `add`, and `pin` and `unpin` for notes. A batch is all or nothing: if one
op fails, for an unknown address or a colour that is not `#rrggbb`, none of them is applied.
Every batch, every `add` and every `pin` is one step of the history, and `undo()` and `redo()`
walk it.

The same records paint the same pixels every time, because each stroke gets a fresh brush and
a seed taken from its address. Since the paint is wet, an edit can also change neighbouring
marks. The smudge, painted last, is laid into the green body and picks
some of it up, so where it lands it blends in differently from where it was. Of the 350,000 pixels in this
picture, the edit changes about 14,500. The box prints how many of them lie more than 20 units
outside the edited strokes, which is a handful at most: the edge of the smudge's Badger hairs. A
stroke painted after an edited one, on top of it, would change as well, since it drags the new
colour along with it.

### Notes the agent reads

Pin a note on the picture to point out something you want to change. `pin(x, y, text)` puts it
there, and `near(x, y)` gives the addresses of the strokes under it, nearest first; `describe()`
starts with each note and those addresses. Here the note asks for more moss on Sprout's
right flank. [AI4 paints](ai4_painting.md#editing-strokes-by-address) gives the AI chat tools that
read the note and answer it; this batch is the kind of answer they send, written out by hand. It
recolours the strokes under the note and adds a group of fan-brush moss strokes along that side:

```diff_runner {data-lang=kotlin screenshot="assets/paint_canvas/strokes_note.png" alt="two copies of the green creature. On the right, the five middle rows of its body are a deeper, fresher green and a column of small dark green fan-brush marks runs down its right edge; the leaves, eyes, mouth, legs and smudge are as on the left" wait="20" capture="box" open-outputs="true" padding="20" requires="paint" name="strokes_note" embed=true variant=true}
:::after
// points around an ellipse from angle a0 to a1 (radians), as [x0, y0, x1, y1, ...]
fun arc(cx: Double, cy: Double, rx: Double, ry: Double, a0: Double, a1: Double, n: Int = 24) = (0..n).flatMap {
    val a = a0 + (a1 - a0) * it / n
    [cx + rx * cos(a), cy + ry * sin(a)]
}

val sheet = PaintStrokes(700, aspect = 1.4, seed = 3)
// the body: rows of a hog flat, filling an ellipse
for (i in -5..5) {
    val y = 400.0 + i * 26
    val w = 190 * sqrt(1 - (i / 6.0).pow(2))
    sheet.add(
        [500 - w, y, 500 + w, y + 6],
        color = if (i % 2 == 0) "#8a9a3a" else "#a0a848",
        brush = BrushKind.HogFlat,
        width = 34.0,
        group = "body",
    )
}
// legs, and leaves sprouting from the head
sheet.add([430.0, 540.0, 420.0, 640.0], color = "#4a3a20", brush = BrushKind.HogFlat, width = 26.0, group = "legs")
sheet.add([570.0, 540.0, 585.0, 640.0], color = "#4a3a20", brush = BrushKind.HogFlat, width = 26.0, group = "legs")
for (a in [-2.3, -1.9, -1.57, -1.25, -0.85]) {
    val x = 500 + 60 * cos(a)
    val y = 290 + 30 * sin(a)
    sheet.add(
        [x, y, x + 60 * cos(a) - 12, y + 60 * sin(a), x + 120 * cos(a), y + 110 * sin(a)],
        color = "#2f6a2a",
        brush = BrushKind.Filbert,
        width = 30.0,
        pressure = 0.9 to 0.4,
        group = "leaves",
    )
}
// eyes, a smiling mouth and a pink smudge on one cheek
for (x in [440.0, 560.0]) {
    sheet.add([x - 8, 360.0, x + 8, 362.0], color = "#f4f0e4", width = 44.0, pressure = 1.0 to 1.0, group = "eyes")
    sheet.add([x, 364.0, x + 8, 365.0], color = "#1a1a1a", width = 16.0, pressure = 1.0 to 1.0, group = "eyes")
}
sheet.add(arc(500.0, 420.0, 70.0, 45.0, 0.4, PI - 0.4), color = "#3a1a10", width = 10.0, group = "mouth")
sheet.add(
    [400.0, 440.0, 410.0, 445.0],
    color = "#e07080",
    brush = BrushKind.Badger,
    width = 50.0,
    hiding = 0.6,
    group = "smudge",
)
val original = sheet.copy()
// the human pins a note; the agent reads it with the strokes under it
sheet.pin(660.0, 430.0, "more moss on this side")
println(sheet.describe().lines().first())

// the batch the agent answers with: darken the strokes under the note, and add moss along that flank
val under = sheet.near(660.0, 430.0, radius = 40.0)
val moss =
    (0 until 9).map { k ->
        val y = 330.0 + k * 22
        val x = 640.0 + 40 * sqrt(1 - ((y - 420) / 120).pow(2))
        """{"op": "add", "points": [$x, $y, ${x + 18}, ${y + 6}], "color": "#4a6a28", "brush": "Fan", "width": 28, "group": "moss"}"""
    }
sheet.apply(
    """[{"op": "recolor", "at": "${under.joinToString(",")}", "color": "#6a8a30"}, ${moss.joinToString(",")}]""",
)
println("recoloured ${under.joinToString(", ")}; added ${sheet.select("@moss").joinToString(", ")}")
display("main", pngRow([original.render(), sheet.render()]))
```

A body row is one stroke that runs right across Sprout. Ask the agent to recolour it and the
colour follows the entire stroke, all the way to the other cheek.

### Moving strokes over time

You can animate the records too, moving some of the strokes before you paint each frame. Here
one value per frame sways the leaves, lifts the legs and bends the mouth:

```diff_runner {data-lang=kotlin screenshot="assets/paint_canvas/strokes_sway.png" alt="four small frames of the green creature in a row. Its leaves lean right in the second frame and left in the fourth, its legs rise a little and its smile deepens in those two frames, and the first and third frames are the same" wait="20" capture="box" open-outputs="true" padding="20" requires="paint" name="strokes_sway" embed=true variant=true}
:::after
// points around an ellipse from angle a0 to a1 (radians), as [x0, y0, x1, y1, ...]
fun arc(cx: Double, cy: Double, rx: Double, ry: Double, a0: Double, a1: Double, n: Int = 24) = (0..n).flatMap {
    val a = a0 + (a1 - a0) * it / n
    [cx + rx * cos(a), cy + ry * sin(a)]
}

val sheet = PaintStrokes(700, aspect = 1.4, seed = 3)
// the body: rows of a hog flat, filling an ellipse
for (i in -5..5) {
    val y = 400.0 + i * 26
    val w = 190 * sqrt(1 - (i / 6.0).pow(2))
    sheet.add(
        [500 - w, y, 500 + w, y + 6],
        color = if (i % 2 == 0) "#8a9a3a" else "#a0a848",
        brush = BrushKind.HogFlat,
        width = 34.0,
        group = "body",
    )
}
// legs, and leaves sprouting from the head
sheet.add([430.0, 540.0, 420.0, 640.0], color = "#4a3a20", brush = BrushKind.HogFlat, width = 26.0, group = "legs")
sheet.add([570.0, 540.0, 585.0, 640.0], color = "#4a3a20", brush = BrushKind.HogFlat, width = 26.0, group = "legs")
for (a in [-2.3, -1.9, -1.57, -1.25, -0.85]) {
    val x = 500 + 60 * cos(a)
    val y = 290 + 30 * sin(a)
    sheet.add(
        [x, y, x + 60 * cos(a) - 12, y + 60 * sin(a), x + 120 * cos(a), y + 110 * sin(a)],
        color = "#2f6a2a",
        brush = BrushKind.Filbert,
        width = 30.0,
        pressure = 0.9 to 0.4,
        group = "leaves",
    )
}
// eyes, a smiling mouth and a pink smudge on one cheek
for (x in [440.0, 560.0]) {
    sheet.add([x - 8, 360.0, x + 8, 362.0], color = "#f4f0e4", width = 44.0, pressure = 1.0 to 1.0, group = "eyes")
    sheet.add([x, 364.0, x + 8, 365.0], color = "#1a1a1a", width = 16.0, pressure = 1.0 to 1.0, group = "eyes")
}
sheet.add(arc(500.0, 420.0, 70.0, 45.0, 0.4, PI - 0.4), color = "#3a1a10", width = 10.0, group = "mouth")
sheet.add(
    [400.0, 440.0, 410.0, 445.0],
    color = "#e07080",
    brush = BrushKind.Badger,
    width = 50.0,
    hiding = 0.6,
    group = "smudge",
)
// one key per frame: how far the leaves sway and the legs step; every frame is the same records, moved
val keys = [0.0, 30.0, 0.0, -30.0]
val frames = keys.map { k ->
    val f = sheet.copy()
    f.apply(
        """[{"op": "move", "at": "@leaves", "dx": $k},
                {"op": "bend", "at": "@mouth", "dy": ${abs(k) / 2}},
                {"op": "move", "at": "@legs", "dy": ${-abs(k) / 3}}]""",
    )
    f.render()
}
display("main", pngRow(frames))
```

`toJson()` writes the strokes and notes out, and `PaintStrokes.fromJson` reads them back, so the
list can be saved, handed to an agent, or kept with the document.

## The canvas itself

`PaintCanvas(widthPx, aspect, ground, groundColor, seed, view, sizeMm, engine, features)`:

- `ground` is what the canvas starts as:
    - `PaintGround.Bare`, the default, is a flat ground of `groundColor` (white by default).
    - `PaintGround.Oil` is the crate's prepared oil canvas: woven linen, sized and primed with a
      warm red-brown ground. Its texture shows through thin paint and catches the relief lighting.
    - `PaintGround.OilRedGround` is a red-brown layer under two pale knifed and rolled grounds.
    - `PaintGround.Linen` is raw linen in `groundColor`, for priming yourself with
      `prime(color, microns = ...)`. `prime(..., absorbent = 1.0)` makes that ground a chalk and
      glue one, which draws oil out of the paint laid on it, so the paint dries leaner and matte.
    - `PaintGround.RawCotton` and `PaintGround.RawLinen` are bare cloth in its own colour, with no
      ground at all, as soak-stain painters used it.
    - `PaintGround.DrawingPaper` is a sheet of felted paper in `groundColor`, with a tooth that holds
      [pastel](#pastel). It needs engine 7 or later.

    `groundColor` only applies to `Bare`, `Linen` and `DrawingPaper`.
- `sizeMm` is the canvas's physical width. It changes nothing about the coordinates, only how big
  the real-sized things in the simulation look: bristles, pencil points, the linen weave, cracks.
- `seed` seeds every brush, pencil mark and crack, and the linen of an oil ground. The same seed and
  the same calls always paint the same picture.
- `engine` is the version of the simulation to paint with, 5 unless you ask for another
  (`PaintCanvas.engines` lists them). An engine never changes, so the same calls on the same engine
  always paint the same pixels, and a saved canvas opens with the engine it was painted with.
    - Thinned paint and raw cloth need engine 3 or later; stiff impasto, clumping hair, turpentine,
      absorbent grounds and matte or glossy surfaces need engine 4; the knife's torn edges need
      engine 5. Oil paint dries 2.5 times more slowly from engine 3 on.
    - From engine 8 on, a stroke's mark reaches the end of its path. Before that, one that
      stops without lifting falls short by the length its hairs trail.
    - Engines 9 and 10 mix [measured pigments](#pigments-that-stay-in-the-paint), and engines 7 to 10
      have [pastel](#pastel).

    A brush, knife or rag belongs to the engine of the canvas that made it. The exception is engines
    1 to 5, which share theirs.
- `features` switches the finer behaviour of engines 7 to 10 on or off, such as `glazeFilm` (thin films
  deepen in colour as they thicken) and `knifeSkim` (paint from a knife rides on wet paint). Everything
  is on by default except `skin`, which lets drying paint wrinkle. `PaintFeatures.Plain` turns it all off.

Looking at it, and keeping it:

- `png()` and `render()` show a dried copy, the way the painting will look. `render(wet = true)`
  shows it as it looks right now, wet paint and all. `light = PaintLight(azimuth, elevation)` looks
  at it under a lamp instead of the default relief lighting: ridges cast shadows along the light,
  and wet paint shines. `PaintLight.Raking` is a low lamp from the upper left, `PaintLight.Gallery`
  a high one.
- `stats` reports the simulated clock, an estimate of the hand time the marks would take a painter,
  how much of the canvas is still open, setting, tacky or dry, and the wet paint and solvent on it
  in mm³.
- `copy()` is an independent copy, wet paint included, for trying something out.
  `saveState(path)` writes the whole canvas to a file and `PaintCanvas.load(path)` carries on from
  it. [`save(path)`](reference/graphics.md#painttoolbox-kt--painttoolbox--save) writes a PNG.

A canvas and its brushes hold native memory. It is freed when they are garbage-collected, or straight
away with `close()` (both are `AutoCloseable`, so `use { }` works).


The same thin blue stroke and stiff orange one on each canvas ground, then one oil-ground canvas under the four views:

```diffstatic_runner {data-lang=kotlin screenshot="assets/paint_canvas/grounds.png" alt="six small canvases, each with a thin blue stroke above a stiff orange one: Bare is flat cream; Oil is warm red-brown with a faint weave that dulls the thin blue; OilRedGround is pale and knifed; Linen is a fine pale weave; RawCotton and RawLinen are bare cloth, the linen a darker khaki the thin blue sinks into. Below, the oil canvas four ways: render, render wet, PaintLight.Raking with the weave and the orange ridges in relief, and PaintLight.Gallery" wait="10" capture="box" open-outputs="true" padding="20" requires="paint" name="grounds" embed=true}
:::static
// One thin stroke and one impasto stroke, painted the same way on each ground.
fun paintOn(ground: PaintGround): PaintCanvas {
    val canvas = PaintCanvas(360, aspect = 1.4, ground = ground, groundColor = rgb(0.95, 0.94, 0.9), sizeMm = 200.0)
    val brush = canvas.brush(BrushKind.HogFlat, width = 90.0)
    brush.load(rgb(0.15, 0.3, 0.6), amount = 0.3, turps = 0.6)
    canvas.stroke(FLine().moveTo(80, 230).cubicTo(330, 150, 630, 330, 920, 230), brush)
    brush.load(rgb(0.9, 0.55, 0.15), stiff = 0.95, amount = 1.0)
    canvas.stroke(FLine().moveTo(80, 520).cubicTo(330, 440, 630, 620, 920, 520), brush, pressure = 0.9..0.6)
    return canvas
}

fun cell(label: String, png: ByteArray) =
    "<figure style='margin:0'><img width='300' src='data:image/png;base64,${java.util.Base64.getEncoder().encodeToString(png)}'/>" +
        "<figcaption style='font-size:12px;color:#ccc'>$label</figcaption></figure>"
fun grid(cells: List<String>) =
    "<div style='display:grid;grid-template-columns:repeat(3,300px);gap:10px'>${cells.joinToString("")}</div>"

val grounds = PaintGround.entries - PaintGround.DrawingPaper // paper is for pastel, on engine 10
display("grounds", grid(grounds.map { cell(it.name, paintOn(it).png()) }))

// One canvas, four ways of looking at it.
val oil = paintOn(PaintGround.Oil)
display(
    "views",
    grid(
        [
            cell("render()", oil.png(relief = 0.0)),
            cell("render(wet = true)", oil.png(relief = 0.0, wet = true)),
            cell("PaintLight.Raking", oil.png(light = PaintLight.Raking)),
            cell("PaintLight.Gallery", oil.png(light = PaintLight.Gallery)),
        ],
    ),
)
```

## Building the library

The simulation is Rust. Field calls it through a small wrapper library in [native/field-paint](https://github.com/OpenEndedGroup/Field4/blob/main/native/field-paint),
which is not part of the normal build. Install a current stable Rust toolchain (`cargo` and
`rustc`); older distribution packages may be too old for this crate. `--setup` checks their
versions before preparing paint. Build it once:

```diffstatic {data-lang=bash}
./gradlew buildPaintNative
```

That builds two libraries from the same wrapper: one for engines 1 to 5 and one for engines 7 to 10.
The crate is alice's [claude-paint](https://github.com/aliceisjustplaying/claude-paint) `paint`
crate, kept in the repository at [native/field-paint/vendor/paint](https://github.com/OpenEndedGroup/Field4/blob/main/native/field-paint/vendor/paint) under its MIT licence, with the
upstream commit it was taken from in [VENDORED.md](https://github.com/OpenEndedGroup/Field4/blob/main/native/field-paint/vendor/paint/VENDORED.md). Field's additions to it are in
`native/field-paint/vendor/paint/src/field/` and are Field's, not alice's. The newer engines are in
[vendor/paint10](https://github.com/OpenEndedGroup/Field4/blob/main/native/field-paint/vendor/paint10), laid out the same way.
The first build downloads the crate's dependencies from
crates.io and takes a few minutes.
Later builds take seconds. The library goes in `build/field-paint/release`, where Field finds it
without restarting. To use a copy somewhere else, set `AFIELD_PAINT_LIBRARY` or
`-Dafield.paint.library` to its path (`AFIELD_PAINT10_LIBRARY` and `-Dafield.paint10.library` for the newer engines). `PaintCanvas.isAvailable` says whether Field can find it, and
`PaintLibrary.describe()` says where it looked.

## API reference

Implementation and parameter details for the helpers used above:

- [`PaintCanvas.brush`](reference/graphics.md#paintcanvas-kt--paintcanvas--brush)
- [`PaintToolbox.brush`](reference/graphics.md#painttoolbox-kt--painttoolbox--brush)

## Where to go next

Try [watercolour and ink](watercolor.md), where water on paper moves by itself, or
[brushes with moving hairs](paint_gestures.md) that bend, splay and flick under timed gestures.
[Drawn Strokes Become Paint](chain_drawn_paint.md) paints the strokes you draw with a pen, using
its pressure; in [AI4 paints](ai4_painting.md), the AI chat paints on this canvas.
[A pen that sees](a_pen_that_sees.md) makes strokes of another kind: trembling FLines that hatch
beside a line you draw, ready to be laid down here in pencil. For more on the
building blocks, see [Drawing with FLines](fline_examples.md) and [Colors](colors_examples.md).

- Addressable stroke records: [`PaintStrokes`](reference/graphics.md#paintstrokes-kt-paintstrokes), [`PaintStrokes.add`](reference/graphics.md#paintstrokes-kt--paintstrokes--add), [`PaintStrokes.apply`](reference/graphics.md#paintstrokes-kt--paintstrokes--apply), [`PaintStrokes.render`](reference/graphics.md#paintstrokes-kt--paintstrokes--render), [`PaintStrokes.pin`](reference/graphics.md#paintstrokes-kt--paintstrokes--pin), [`PaintCanvas.work`](reference/graphics.md#paintcanvas-kt--paintcanvas--work).
