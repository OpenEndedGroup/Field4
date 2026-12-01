# Hölder dither

Hölder dither turns a picture into black and white with lines you choose: hatching, crosshatching,
dots, or strokes that turn to follow the picture's edges. It is Ergun Akleman's method, from
[Hölder Dither: Free-Form Artistic Dithering Using Generalized Means](https://arxiv.org/abs/2611.39169)
(arXiv:2611.39169, CC-BY-4.0). Field has it twice: as a library,
[`HolderDither`](reference/graphics.md#holderdither-kt), that works on the CPU and can also write the result out
as FLines for a plotter, and as a fragment shader you can run beneath a renderer and edit live.

The idea fits in three lines. A *pencil* is a family of equally spaced parallel lines, with an
angle and a spacing. Its function g<sub>i</sub> is 0 on a line and rises evenly to 1 halfway
between two lines. Several pencils are combined with the Hölder, or power, mean of exponent p:

H<sub>p</sub>(g<sub>0</sub>, …, g<sub>N−1</sub>) = ((1/N) Σ g<sub>i</sub><sup>p</sup>)<sup>1/p</sup>

and a pixel is white where the picture is brighter than that value and black where it is not.
Ink therefore grows outward from where the combined value is largest, halfway between lines.
p = 1 is the ordinary average; as p grows the mean tends to the largest g<sub>i</sub>, so ink
follows every pencil's midlines and you get crosshatching; as p falls it tends to the smallest, so
ink appears only where all the pencils are far from their lines at once, which is a grid of dots.

## The p sweep

This box loads a rendered photograph, turns it grey, and dithers it with the same two pencils at
four values of p:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/p_sweep.png" alt="four black and white dithers of a photograph of three spheres on a floor, in a two by two grid, all with the same two diagonal pencils. Top left, p = -4: white paper with separate black dots on a diagonal grid, larger and joined into a lattice in the shadows. Top right, p = 0: larger dots. Bottom left, p = 1: square checker-like cells. Bottom right, p = 4: black diagonal crosshatch lines with white diamonds between them, the diamonds shrinking in the shadows" wait="2" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-p-sweep" embed=true}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

// The photograph, 720 pixels across. The render is dark, so lift its tones before dithering.
val photo = RgbTone.load("public/docs/assets/holder_dither/spheres.jpg", width = 720)
val tone = photo.grey().map { it.pow(0.6) }

// Two pencils at right angles, their lines 10 pixels apart.
val pencils = HolderDither.pencils(2, angle = PI / 4, spacing = 10.0)

// Left to right, top to bottom: p = -4, 0, 1, 4.
val powers = [-4.0, 0.0, 1.0, 4.0]
val panels = powers.map { p -> HolderDither.toArgb(HolderDither.dither(tone, p, pencils)) }
val (pixels, w, h) = HolderDither.montage(panels, tone.width, tone.height, columns = 2)
display("main", PngEncoder.encode(pixels, w, h))
```


Nothing about the geometry changes between the four panels. The pencils are the same; only how
their values are combined moves, and with it the shape that ink takes as the picture darkens.

[`RgbTone.load`](reference/graphics.md#holderdither-kt) averages the image down to the width you ask for, and
`grey()` uses the paper's weights, 0.33 red + 0.33 green + 0.34 blue. `Tone.map` is there for any
tone curve you want first.

## Crosshatching with two and three pencils

High p turns every pencil into its own set of lines. With two the picture is crosshatched; a third
pencil, turned by another π/3, adds a third set:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/crosshatch.png" alt="two black and white dithers of the spheres side by side at p = 6. Left, two pencils: black crosshatch lines at right angles leaving white diamonds, large on the lit wall and floor and vanishing in the shadows. Right, three pencils at 60 degrees: a triangular weave of black lines leaving round white dots on a hexagonal grid" wait="2" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-crosshatch" embed=true}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val photo = RgbTone.load("public/docs/assets/holder_dither/spheres.jpg", width = 360)
val tone = photo.grey().map { it.pow(0.6) }

// The pencils are spread evenly over a half turn: two at 90 degrees, three at 60.
val p = 6.0
val two = HolderDither.dither(tone, p, HolderDither.pencils(2, angle = PI / 4, spacing = 7.0))
val three = HolderDither.dither(tone, p, HolderDither.pencils(3, angle = PI / 4, spacing = 7.0))

val (pixels, w, h) =
    HolderDither.montage([HolderDither.toArgb(two), HolderDither.toArgb(three)], tone.width, tone.height, columns = 2)
display("main", PngEncoder.encode(pixels, w, h))
```


## Hatching as FLines, for a plotter

A pixel shader can only answer "black or white here?". The library can also answer "where should a
pen go?". [`HolderDither.hatch`](reference/graphics.md#holderdither-kt) walks the midline of every pencil across
the picture, where the raster's ink is centred, and keeps the stretches that the dither would make
ink. The result is one FLine per pencil, each a set of separate strokes, ready for `lines(...)` or
an SVG export. Lower p breaks the strokes into dashes and then dots, as it does in the raster:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/hatch_lines.png" alt="the spheres drawn only with short straight pen strokes on a dark panel, in three pens, cream, red and light blue, at 60 degrees to each other forming a dashed triangular lattice. The lattice fills the darker wall, floor and spheres, and is left empty where the photograph is brightest: the glow on the wall behind the spheres and the lit floor at the left" wait="3" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-hatch" embed=true}
import afield.graphics.dither.*

val photo = RgbTone.load("public/docs/assets/holder_dither/spheres.jpg", width = 360)
val tone = photo.grey().map { it.pow(0.6) }

// Three pencils, 7 pixels apart; one FLine of strokes per pencil, coloured like three pens.
val pencils = HolderDither.pencils(3, angle = PI / 4, spacing = 7.0)
// At p = -1 a stroke breaks wherever another pencil's line crosses it, so strokes lengthen as the tone darkens.
val strokes = HolderDither.hatch(tone, p = -1.0, pencils, minLength = 1.5)
val pens = [vec(0.95, 0.9, 0.8, 1), vec(0.95, 0.4, 0.35, 1), vec(0.4, 0.8, 0.95, 1)]
for ((stroke, pen) in strokes.zip(pens)) {
    stroke.color = pen
    stroke.thickness = 0.8
}
lines(*strokes.toTypedArray(), channel = "main", w = 720.0, h = 405.0, fitToSize = true)
println("${strokes.sumOf { it.nodes.size / 2 }} strokes, ${HolderDither.length(strokes).toInt()} pixels of pen travel")
```


The coordinates are the image's pixels, y downwards, so scale the FLines to your paper before
plotting. `minLength` drops strokes too short for a pen to draw.

## Pencils that follow the picture

A pencil's angle and spacing can change from pixel to pixel. The paper's way to make them follow
the picture is to try a handful of directions at each pixel and take the one with the strongest
contrast across it, s(x − 0.1 R v) − s(x + R v), so the first pencil's lines run along edges.
[`HolderDither.gradientPencils`](reference/graphics.md#holderdither-kt) does that with eight directions over a half
turn and hands [`dither`](reference/graphics.md#holderdither-kt) a function from pixel to pencils.
`minContrast` keeps the fixed direction where the picture is flat, so render noise on the wall
does not scatter the strokes, and orientations are read from a blurred copy for the same reason:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/gradient_pencils.png" alt="two dithers of the spheres side by side at p = 4. Left, fixed diagonal pencils: one uniform diagonal lattice of white dots over the whole picture. Right, pencils that follow the picture: the flat wall and floor keep an upright grid, while on and around the spheres and their shadows the lattice turns to run along the outlines, patchily inside the spheres where the shading changes direction from pixel to pixel" wait="3" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-gradient" embed=true}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val photo = RgbTone.load("public/docs/assets/holder_dither/spheres.jpg", width = 360)
val tone = photo.grey().map { it.pow(0.6) }
val p = 4.0

// Left: the same two pencils everywhere. Right: eight candidate orientations, the strongest edge's per pixel.
val fixed = HolderDither.dither(tone, p, HolderDither.pencils(2, angle = PI / 4, spacing = 6.0))
// Orientations come from a blurred copy, so the render's grain does not turn the pencils.
val guide = tone.blur(3)
val following = HolderDither.dither(
    tone,
    p,
    HolderDither.gradientPencils(guide, count = 2, spacing = 6.0, radius = 8.0, minContrast = 0.04),
)

val (pixels, w, h) = HolderDither.montage(
    [HolderDither.toArgb(fixed), HolderDither.toArgb(following)],
    tone.width,
    tone.height,
    columns = 2,
)
display("main", PngEncoder.encode(pixels, w, h))
```


The same choice works for hatching: `hatch(tone, p, HolderDither.candidatePencils(2), choose)` with
`choose` reading [`orientation(tone)`](reference/graphics.md#holderdither-kt) draws each candidate's strokes only
where that candidate won.

## Engraving with a single pencil

One pencil on its own is the simplest Hölder dither and the one closest to an engraving. With a
single pencil there is nothing to average: a pixel is ink where the tone f is at or below the
triangle wave g, so on a flat tone f the black bands are (1 − f) × spacing wide. Tone sets stroke
width, and the lines stay evenly spaced.

To make the lines follow the form, the pencil's normal is chosen per pixel with the paper's rule:
of K directions around the circle, take the one with the largest contrast
s(x − 0.1 R v) − s(x + R v) on a blurred copy of the picture.
[`HolderEngraving.paperOrientation`](reference/graphics.md#holderdither-kt) returns that as an
[`OrientationField`](reference/graphics.md#holderdither-kt) of normals, and `field.pencils(spacing)`
turns it into per-pixel pencils for `dither`. A normal along the gradient puts the lines along the
tangent, around the forehead and down the cheeks; `rotated(PI / 2)` turns every pencil a quarter
turn so the lines run along the gradient instead. These are the two halves of the paper's
Fig. 18, on the same 1863 portrait of Lincoln by Alexander Gardner:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/single_pencil.png" alt="two black and white single-pencil dithers of a bearded portrait of Lincoln side by side. Left, lines along the tangent: fine parallel black lines curve around the hair, the brow, the eye sockets and the beard, thick in the shadows and thin on the lit forehead and cheeks, with a grainy texture of short strokes on the grey background. Right, lines along the gradient: the same lines turned a quarter turn, so they radiate across the outlines of the head and beard like bristles" wait="3" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-single-pencil" embed=true scale="1.4"}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val face = RgbTone.load("public/docs/assets/holder_dither/lincoln.jpg", width = 480).grey()

// K = 30 directions, as in the paper's Fig. 18, read from a blurred copy with an 8 pixel stencil.
val field = HolderEngraving.paperOrientation(face.blur(4), directions = 30, radius = 8.0)

// One pencil, lines 5 pixels apart. p does not matter with a single pencil.
val tangent = HolderDither.dither(face, 1.0, field.pencils(spacing = 5.0))
val gradient = HolderDither.dither(face, 1.0, field.rotated(PI / 2).pencils(spacing = 5.0))

val (pixels, w, h) = HolderDither.montage(
    [HolderDither.toArgb(tangent), HolderDither.toArgb(gradient)],
    face.width,
    face.height,
    columns = 2,
)
display("main", PngEncoder.encode(pixels, w, h))
```


Each pixel's pencil is still a straight, stationary one; the picture only decides which of the K
it is. That is why widths come out right, and also why the lines break where neighbouring pixels
choose different directions, most visibly on the flat background, where only the photograph's
grain decides.

## A smoother orientation

[`HolderEngraving.structureTensorOrientation`](reference/graphics.md#holderdither-kt) is a
steadier estimate of the same axis, not in the paper. It averages the outer product of the
gradient over a neighbourhood (the structure tensor) and takes its main direction, so opposite
gradients on either side of a ridge agree and the axis turns smoothly. `bias` adds a little of a
fixed direction, so a flat background settles into horizontal lines, as an engraver's does.

A smooth axis cannot be fed straight to the pencils. The paper (Sec. 5.2–5.3, Fig. 13) explains
why: with the normal varying continuously, n(x) · x is no longer a distance, its gradient is no
longer of length one, and a band meant to be 2ε wide comes out about 2ε / ‖∇F‖, so lines crowd,
swell and scatter. Snapping the smooth axis to a set of directions with `quantized(15)` keeps each
region a stationary pencil again. The three panels are the paper's rule, the smooth axis used
directly, and the smooth axis snapped to 15 directions:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/orientation_compare.png" alt="three single-pencil dithers of the Lincoln portrait in a row. Left, the paper's direction search: lines follow the head and beard but break into short grainy strokes on the background and in the hair. Middle, the smooth structure-tensor axis used directly: the face dissolves into swirls, blotches and fingerprint-like whorls of uneven width, with clean horizontal lines only on the flat background. Right, the same axis snapped to 15 directions: even, unbroken lines that sweep round the forehead, the eye sockets, the nose and the beard, thick in the shadows and thin in the light, over a background of horizontal lines" wait="3" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-orientation-compare" embed=true scale="1.6"}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val face = RgbTone.load("public/docs/assets/holder_dither/lincoln.jpg", width = 480).grey()

// The paper's rule, and the structure tensor averaged over 8 pixels with a slight horizontal bias.
val paper = HolderEngraving.paperOrientation(face.blur(4), directions = 30, radius = 8.0)
val smooth = HolderEngraving.structureTensorOrientation(face, tensorRadius = 8, bias = 2e-4)

val panels =
    [paper, smooth, smooth.quantized(15)].map { field ->
        HolderDither.toArgb(HolderDither.dither(face, 1.0, field.pencils(spacing = 5.0)))
    }
val (pixels, w, h) = HolderDither.montage(panels, face.width, face.height, columns = 3)
display("main", PngEncoder.encode(pixels, w, h))
```


## Lines that bend, for a plotter

Straight pencils give the look of an engraving, but no single line in them bends; each region is
a patch of parallel segments. For a plotter the lines themselves should follow the form.
[`HolderEngraving.streamlines`](reference/graphics.md#holderdither-kt) traces evenly spaced
streamlines through an orientation field (Jobard and Lefer's method, not in the paper): each line
runs along the tangent until it reaches the edge or comes within half a spacing of another, and
new lines start a spacing to either side of the ones already drawn.
[`engraveLines`](reference/graphics.md#holderdither-kt) then turns tone into ink with a pen of
fixed width, the way the single pencil does: the line is drawn where its wanted width
(1 − f) × spacing reaches half a pen, and extra passes one pen width apart are added beside it as
the shadow deepens, so dark areas become wider bands of the same bending line:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/plotter_streamlines.png" alt="the Lincoln portrait drawn only with thin grey pen lines on white. Long continuous lines sweep round the head: horizontal across the background, bending up over the hair, round the eye sockets, along the nose and down through the beard and coat. In the hair, eyebrows, beard and coat each line is doubled or tripled by parallel passes into a dark band; on the lit forehead and cheeks the lines break up and vanish" wait="3" timeout="300" capture="box" open-outputs="true" padding="12" name="holder-dither-plotter-streamlines" embed=true}
import afield.graphics.dither.*

val face = RgbTone.load("public/docs/assets/holder_dither/lincoln.jpg", width = 400).grey()

// A wider average for streamlines than for pencils: a line has to stay on course for its whole length.
val field = HolderEngraving.structureTensorOrientation(face, gradientBlur = 2, tensorRadius = 10, bias = 2e-4)
val paths = HolderEngraving.streamlines(field, spacing = 5.0, step = 1.0)

// One pen 1 pixel wide; passes are added beside a line where the tone wants it wider.
val pen = HolderEngraving.engraveLines(face, paths, spacing = 5.0, penWidth = 1.0)
pen.color = vec(0, 0, 0, 1)
pen.thickness = 1.0

// A sheet of white paper under the pen, the size of the picture.
val (pw, ph) = [face.width.toDouble(), face.height.toDouble()]
val sheet = FLine().moveTo(0, 0).lineTo(pw, 0).lineTo(pw, ph).lineTo(0, ph).lineTo(0, 0)
sheet.color = vec(1, 1, 1, 1)
sheet.filled = true
sheet.stroked = false
lines(sheet, pen, channel = "main", w = 600.0, h = 808.0, fitToSize = true)
println("${paths.size} streamlines, ${HolderDither.length([pen]).toInt()} pixels of pen travel")
```


The same streamlines also make a raster: [`engrave(tone, paths, spacing)`](reference/graphics.md#holderdither-kt)
inks each one with a width of (1 − f) × spacing, so it swells in the shadows and thins to nothing
in the light.

## Multilevel layers and noise

The paper's shader averages several thresholds of the same function to get grey levels, and adds
a small pseudorandom number to the threshold to roughen the edges (its Eq. 7 and Sec. 4.3).
[`HolderEngraving.levels`](reference/graphics.md#holderdither-kt) is that average: `layers = L`
compares the tone against L scaled copies of g, and `noise = ρ` adds ρ (u − ½) to each comparison.
One layer without noise is the plain binary dither:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/levels.png" alt="three crops of the Lincoln portrait, single pencil along the tangent. Left, binary: crisp black lines on white. Middle, three layers: most lines turn grey, with black kept for the darkest strokes, so the whole crop is lighter and its tones step more gently. Right, binary with threshold noise: the same lines with ragged, grainy edges and specks of ink on the light areas" wait="3" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-levels" embed=true}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val face = RgbTone.load("public/docs/assets/holder_dither/lincoln.jpg", width = 480).grey()
val field = HolderEngraving.structureTensorOrientation(face, tensorRadius = 8, bias = 2e-4).quantized(15)
val pencils = field.pencils(spacing = 7.0)

val binary = HolderEngraving.levels(face, 1.0, pencilsAt = pencils)
val layered = HolderEngraving.levels(face, 1.0, layers = 3.0, pencilsAt = pencils)
val noisy = HolderEngraving.levels(face, 1.0, noise = 0.5, pencilsAt = pencils)

// The middle third of the face, from the brow to the mouth.
val (x0, y0, cw, ch) = [100, 200, 280, 330]
fun crop(t: Tone) = Tone.of(cw, ch) { x, y -> t[x0 + x, y0 + y] }
val panels = [binary, layered, noisy].map { HolderEngraving.toArgb(crop(it)) }
val (pixels, w, h) = HolderDither.montage(panels, cw, ch, columns = 3)
display("main", PngEncoder.encode(pixels, w, h))
```


## Colour

For colour the paper compares each channel with the same geometric function. Here green and blue
sample it a little further along, so the three channels' lines interleave and mix optically instead
of landing on top of each other:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/colour.png" alt="a colour dither of the spheres using only fully saturated colours: a fine diagonal weave of magenta, green, yellow, red and blue dots and lines. The red sphere reads red, the gold sphere dark olive, the blue sphere blue, and the lit wall behind them yellow and white" wait="2" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-colour" embed=true}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val photo = RgbTone.load("public/docs/assets/holder_dither/spheres.jpg", width = 720)
val bright = RgbTone(photo.red.map { it.pow(0.6) }, photo.green.map { it.pow(0.6) }, photo.blue.map { it.pow(0.6) })

// Three pencils, 5 pixels apart; green and blue sample the pattern 2 and 4 pixels further on.
val pixels =
    HolderDither.ditherRgb(bright, p = 2.0, HolderDither.pencils(3, angle = PI / 4, spacing = 5.0), channelOffset = 2.0)
display("main", PngEncoder.encode(pixels, bright.width, bright.height))
```


### CMYK

Printing works the other way round: inks on white paper take light away.
[`CmykTone.from(image, blackGeneration)`](reference/graphics.md#holderdither-kt) separates a
picture into cyan, magenta, yellow and black coverage. Black generation moves that fraction of the
grey part of each colour, min(c, m, y), into black, and under-colour removal takes it back out of
the other three, so the colour inks are not laid under it.
[`HolderEngraving.ditherCmyk`](reference/graphics.md#holderdither-kt) dithers each ink against its
own pencils and multiplies the printed inks together on white, as overprinted transparent inks
do. `screens(spacing)` gives each ink two pencils at its classic screen angle (cyan 15°, magenta
75°, yellow 0°, black 45°), so the four grids of dots sit at different angles and form the small
rosettes of a printed halftone instead of moiré. The car is a CC0 photograph:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/cmyk_dots.png" alt="a red sports car parked under trees, printed as a CMYK halftone: grids of cyan, magenta, yellow and black dots at four angles. The body reads red from overlapping magenta and yellow dots, the shadows under the trees from large black dots, the white number plate from bare paper, and the four grids form small rosettes where they overlap" wait="3" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-cmyk-dots" embed=true}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val photo = RgbTone.load("public/docs/assets/madp_tetra/toyota_sports_800.jpg")

// 70% of the grey goes to black; the rest stays as cyan, magenta and yellow.
val inks = CmykTone.from(photo, blackGeneration = 0.7)

// Two pencils per ink, 6 pixels apart, at each ink's screen angle; p = -1 makes dots.
val pixels = HolderEngraving.ditherCmyk(inks, p = -1.0, HolderEngraving.screens(spacing = 6.0))
display("main", PngEncoder.encode(pixels, photo.width, photo.height))
```


`orientedScreens(field, spacing)` swaps the fixed grids for single pencils that follow the
picture, each ink's lines turned from the field by that ink's screen angle, so the four sets of
lines cross one another instead of printing on top of each other:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/cmyk_lines.png" alt="the same red sports car printed with fine lines of cyan, magenta, yellow and black instead of dots. The lines curve with the car's bonnet, wings and headlamp and with the foliage behind, each ink at its own angle, crossing into a woven texture; the body reads red, the trees dark green and black" wait="3" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-cmyk-lines" embed=true}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val photo = RgbTone.load("public/docs/assets/madp_tetra/toyota_sports_800.jpg")
val inks = CmykTone.from(photo, blackGeneration = 0.7)

// One orientation field from the grey picture, snapped to 15 directions, shared by all four inks.
val field = HolderEngraving.structureTensorOrientation(photo.grey(), tensorRadius = 6, bias = 2e-4).quantized(15)
val pixels = HolderEngraving.ditherCmyk(inks, p = 1.0, HolderEngraving.orientedScreens(field, spacing = 5.0))
display("main", PngEncoder.encode(pixels, photo.width, photo.height))
```


For a plotter with four pens, run the streamlines once per ink, through the field turned by that
ink's angle, and give each its own colour. Each `FLine` is one pen's drawing:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/cmyk_plotter.png" alt="the red sports car drawn with four coloured pens on white: long curving cyan, magenta, yellow and black lines that cross each other at different angles. Magenta and yellow lines pack densely over the red body, darker crossings gather in the shadows under the trees and the car, and the brightest sky is left as bare paper" wait="3" timeout="300" capture="box" open-outputs="true" padding="12" name="holder-dither-cmyk-plotter" embed=true}
import afield.graphics.dither.*

val photo = RgbTone.load("public/docs/assets/madp_tetra/toyota_sports_800.jpg")
val inks = CmykTone.from(photo, blackGeneration = 0.7)
val field = HolderEngraving.structureTensorOrientation(photo.grey(), gradientBlur = 2, tensorRadius = 8, bias = 2e-4)

// One pen per ink: streamlines turned by the ink's screen angle, inked where that ink is wanted.
// Yellow goes down first, as the lightest ink, so the darker pens draw over it.
val pens =
    [Ink.YELLOW, Ink.CYAN, Ink.MAGENTA, Ink.BLACK].map { ink ->
        val paths = HolderEngraving.streamlines(field.rotated(ink.screenAngle), spacing = 6.0, step = 1.0)
        val pen = HolderEngraving.engraveLines(inks.lightness(ink), paths, spacing = 6.0, penWidth = 1.0)
        pen.color =
            vec((ink.argb shr 16 and 255) / 255.0, (ink.argb shr 8 and 255) / 255.0, (ink.argb and 255) / 255.0, 1)
        pen.thickness = 1.0
        pen
    }

val (pw, ph) = [photo.width.toDouble(), photo.height.toDouble()]
val sheet = FLine().moveTo(0, 0).lineTo(pw, 0).lineTo(pw, ph).lineTo(0, ph).lineTo(0, 0)
sheet.color = vec(1, 1, 1, 1)
sheet.filled = true
sheet.stroked = false
lines(sheet, *pens.toTypedArray(), channel = "main", w = 1024.0, h = 682.0, fitToSize = true)
```


## On the GPU

The same function is short enough to run per pixel in a fragment shader. This box draws one
triangle over the renderer's window and dithers a photograph bound as a texture. Its controls are
sliders for p, the number of pencils (1 to 4), the fixed pencils' angle and the line spacing in
window pixels; **follow** for fixed pencils, lines along the tangent or lines along the gradient,
with the paper's K directions and stencil radius R; **colour** for grey, RGB on one shared
pattern, or CMYK with each ink at its own screen angle; and **layers** and **noise** for the
multilevel thresholds. Each feeds a push constant, read every frame, so dragging a slider changes
the picture immediately. It starts as single-pencil engraving along the tangent; the per-pixel rule keeps clean lines at outlines and leaves grain where the picture is flat, which is where the CPU's smoothed orientation helps. Run it beneath a
renderer, as the [texturing lesson](afield_four_graphics.md#texturing) does:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/gpu.png" alt="a native render window filled by the fragment shader's single-pencil dither of the Lincoln portrait, fitted to the window height: along the outlines of the hair, the cheeks, the collar and the coat the black lines turn to run with the edge, thick in the shadows; inside the face and on the flat background, where the direction changes from pixel to pixel, they break into a grain of short strokes" wait="0.5" timeout="60" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="holder-dither-gpu" max-width="700" macro-file="../../dev_docs/agents/transcripts/holder_dither_gpu.yaml" capture-box="holder_dither_gpu"}
// The photograph the fragment shader dithers, bound by the shader's name for it: Alexander Gardner's
// 1863 portrait of Lincoln, the paper's Fig. 18 subject. spheres.jpg is a colour one for CMYK.
prop<LoadedTexture>(photo) = LoadedTexture("public/docs/assets/holder_dither/lincoln.jpg")
photo.transferNow()

// The shader's controls; each push constant reads its variable every frame. They start as
// single-pencil engraving with lines along the tangent, the paper's Fig. 18a.
var power = 1.0
var pencils = 1.0
var angle = 0.6
var spacing = 18.0
var follow = 1.0
var directions = 30.0
var radius = 16.0
var colour = 0.0
var layers = 1.0
var noise = 0.0

slider("p", min = -8.0, max = 8.0, step = 0.1, initialValue = power) { power = it }
slider("pencils", min = 1.0, max = 4.0, step = 1.0, initialValue = pencils) { pencils = it }
slider("angle", min = 0.0, max = PI, step = 0.01, initialValue = angle) { angle = it }
slider("spacing (px)", min = 3.0, max = 24.0, step = 0.5, initialValue = spacing) { spacing = it }
slider("follow: fixed, tangent, gradient", min = 0.0, max = 2.0, step = 1.0, initialValue = follow) { follow = it }
slider("directions K", min = 2.0, max = 64.0, step = 1.0, initialValue = directions) { directions = it }
slider("radius R (px)", min = 1.0, max = 24.0, step = 0.5, initialValue = radius) { radius = it }
slider("colour: grey, RGB, CMYK", min = 0.0, max = 2.0, step = 1.0, initialValue = colour) { colour = it }
slider("layers L", min = 1.0, max = 6.0, step = 0.1, initialValue = layers) { layers = it }
slider("noise", min = 0.0, max = 1.0, step = 0.01, initialValue = noise) { noise = it }

var module = moduleHere()
var m = Mesh()
module += "dither" to m
renderer += "holder dither" to module

m.power = { power.toFloat() }
m.pencils = { pencils.toFloat() }
m.angle = { angle.toFloat() }
m.spacing = { spacing.toFloat() }
m.follow = { follow.toFloat() }
m.directions = { directions.toFloat() }
m.radius = { radius.toFloat() }
m.colour = { colour.toFloat() }
m.layers = { layers.toFloat() }
m.noise = { noise.toFloat() }

// One triangle covering the window, so the fragment shader runs once per window pixel.
m.set(3, 1) {
    pos.add(-1, -1, 0, 3, -1, 0, -1, 3, 0)
    tri.add(0, 1, 2)
}
```


The box's **fragment** property holds the dither. The pattern is computed in window pixels from
`gl_FragCoord`, so the line spacing stays the same as the window grows; the picture is sampled
across the window by `uv`. With **follow** on, the shader tries K directions at each pixel, as
`paperOrientation` does, using `dFdx`/`dFdy` of `uv` for the size of a window pixel. The shader
has only the paper's per-pixel rule; the smoothed orientation and the streamlines need the whole
picture at once, and are on the CPU. In CMYK mode each ink is shaded against its own pencils,
turned by its screen angle, and the inks are multiplied on white:

```diffstatic {data-lang=glsl}
// M(t): 0 on a line, 1 halfway between two (Eq. 3).
float triangleWave(float t) {
    return 2.0 * abs(t - floor(t + 0.5));
}

// g(x) = H_p(g_0 .. g_n-1) for n pencils whose first normal points along `normal` (Eq. 2).
float dither(vec2 x, float normal, int n, float p) {
    float sum = 0.0;
    float logSum = 0.0;
    for (int i = 0; i < n; i++) {
        float a = normal + float(i) * PI / float(n);
        float g = triangleWave(dot(vec2(cos(a), sin(a)), x) / pc.spacing);
        // For p <= 0 a pencil's line forces the mean to 0: its lines stay white.
        if (p <= 0.0 && g <= 1e-4) return 0.0;
        sum += pow(g, p);
        logSum += log(max(g, 1e-6));
    }
    if (abs(p) < 1e-3) return exp(logSum / float(n));
    return pow(sum / float(n), 1.0 / p);
}

// ... in main(), for CMYK:
for (int i = 0; i < 4; i++) {
    float inkNormal = following ? normal + screen[i] : screen[i] + PI / 2.0;
    float white = shade(1.0 - cover[i], dither(x, inkNormal, n, pc.power), x, float(i));
    paper *= mix(inks[i], vec3(1.0), white);
}
```

Edit it and re-run the box: change the triangle wave for a sine, or give each pencil its own
spacing, and the window follows. Load `spheres.jpg` or another colour photograph to try the CMYK
mode. The box is also a [starting point](agent_transcripts.md#holder_dither_gpu).

## Reference

| Call | What it does |
| --- | --- |
| `Pencil(angle, spacing, phase)` | One pencil; `angle` is its normal's direction in radians, `spacing` in pixels, `phase` in periods. `at(x, y)` is g<sub>i</sub>. |
| `HolderDither.pencils(count, angle, spacing)` | `count` pencils turned π/count apart, the first with its lines at `angle`. |
| `HolderDither.holderMean(values, p)` | The power mean, with the geometric mean at p = 0, max and min at ±∞, and 0 for p ≤ 0 when any value is 0. |
| `HolderDither.value(x, y, pencils, p)` | The dithering function g at one point. |
| `HolderDither.dither(tone, p, pencils)` | White (`true`) where the tone is above g; `pencils` may be a function of the pixel. |
| `HolderDither.ditherRgb(image, p, pencils, channelOffset)` | Each channel against the same g, as ARGB pixels. |
| `HolderDither.orientation(tone, directions, radius)`, `candidatePencils(...)`, `gradientPencils(...)` | Per-pixel pencils that follow the picture's strongest edge. |
| `HolderDither.hatch(tone, p, pencils, step, minLength)` | The ink as straight strokes, one FLine per pencil. |
| `HolderDither.toArgb(bits)`, `montage(panels, w, h, columns)`, `inkFraction(bits)`, `length(lines)` | Showing and measuring results. |
| `RgbTone.load(file, width)`, `grey()`, `Tone.of(w, h) { x, y -> }`, `tone.map { }` | Images as numbers in 0..1. |
| `HolderEngraving.paperOrientation(guide, directions, radius)` | The paper's k* rule over K directions round the circle, as an `OrientationField` of normals. |
| `HolderEngraving.structureTensorOrientation(tone, gradientBlur, tensorRadius, bias)` | A smooth gradient axis from the structure tensor (not in the paper). |
| `field.pencils(spacing, count, offset)`, `rotated(angle)`, `quantized(directions)`, `tangent(x, y)` | Per-pixel pencils from a field, turned, snapped to directions, or its line direction at a point. |
| `HolderEngraving.streamlines(field, spacing, step)` | Evenly spaced streamlines along the field's lines, one FLine each (not in the paper). |
| `HolderEngraving.engrave(tone, lines, spacing)`, `engraveLines(tone, lines, spacing, penWidth)` | Streamlines inked (1 − f) × spacing wide, as a raster or as fixed-width pen passes. |
| `CmykTone.from(image, blackGeneration)`, `cmyk[ink]`, `lightness(ink)` | Separation into ink coverage with black generation and under-colour removal. |
| `HolderEngraving.ditherCmyk(cmyk, p, screens(spacing))`, `orientedScreens(field, spacing)`, `composite(size, masks)` | Each ink on its own screen or oriented lines, overprinted on white. `Ink` holds each ink's colour and screen angle. |
| `HolderEngraving.levels(tone, p, layers, scale, noise, pencilsAt)`, `toArgb(tone)` | The paper's multilevel layers (Eq. 7) and threshold noise, as grey levels. |

The method, its formulas and the RGB and orientation schemes are Ergun Akleman's; the
[paper](https://arxiv.org/abs/2611.39169) has more variations, among them radial pencils and
blends of two dithering functions. The structure-tensor orientation, the streamlines and the CMYK
separation are Field's additions.

The Lincoln portrait is Alexander Gardner's photograph of 8 November 1863, in the public domain
([Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Abraham_Lincoln_O-77_matte_collodion_print.jpg)),
cropped and scaled; the car is "Toyota Sports 800 (No.20)" by 先従隗始, CC0, from
[Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Toyota_Sports_800_(No.20)_(23101511322).jpg).

## Where to go next

- [Field 4 Graphics](afield_four_graphics.md) explains the renderer, `moduleHere` and textures the
  GPU box is built from.
- [Shape-aware ASCII](ascii_shape.md) is another way to turn a picture into marks, by character shape.
- [FLine examples](fline_examples.md) shows what else you can do with the hatching strokes.
