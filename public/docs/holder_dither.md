# Hölder dither

Hölder dither turns a picture into black and white with lines you choose: hatching, crosshatching,
dots, or strokes that turn to follow the picture's edges. It is Ergun Akleman's method, from
[Hölder Dither: Free-Form Artistic Dithering Using Generalized Means](https://arxiv.org/abs/2611.39169)
(arXiv:2611.39169, CC-BY-4.0). Field has it twice: as a library,
[`HolderDither`](reference/graphics.md#holderdither-kt), that works on the CPU and can also write the result out
as FLines for a plotter, and as a fragment shader you can run beneath a renderer and edit live.

Start with the lines you want on the paper. A *pencil* is a family of equally spaced parallel lines, with an
angle and a spacing. Its function g<sub>i</sub> is 0 on a line and rises evenly to 1 halfway
between two lines. Several pencils are combined with the Hölder, or power, mean of exponent p:

H<sub>p</sub>(g<sub>0</sub>, …, g<sub>N−1</sub>) = ((1/N) Σ g<sub>i</sub><sup>p</sup>)<sup>1/p</sup>

A pixel is white where the picture is brighter than that value, and black everywhere else.
Ink therefore grows outward from where the combined value is largest, halfway between lines.
p = 1 is the ordinary average; as p grows the mean tends to the largest g<sub>i</sub>, so ink
follows every pencil's midlines and you get crosshatching; as p falls it tends to the smallest, so
ink appears only where all the pencils are far from their lines at once, which is a grid of dots.

## One pencil on a flat tone

The simplest case is one pencil and a picture of a single grey a. A pixel is white where a > g, and
g rises evenly from 0 on a line to 1 halfway between two, so the white bands are a × spacing wide
and the black ones (1 − a) × spacing. As you change the tone, the strokes keep their spacing and grow wider or narrower. These are
the six tones of the paper's Fig. 12, from a = 0.3 to 0.8, with the lines at 45°:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/tone_ramp.png" alt="six square panels in two rows of black and white diagonal stripes, all at the same spacing. Top row a = 0.3, 0.4, 0.5: wide black stripes with thin white gaps, the white widening to equal stripes at 0.5. Bottom row a = 0.6, 0.7, 0.8: the white bands keep widening and the black stripes thin to fine lines" wait="2" timeout="120" capture="box" open-outputs="true" padding="12" name="holder-dither-tone-ramp" embed=true}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

// One pencil, lines 24 pixels apart, at the 45 degrees of the paper's figure.
val pencil = HolderDither.pencils(1, angle = PI / 4, spacing = 24.0)
val tones = [0.3, 0.4, 0.5, 0.6, 0.7, 0.8]
val panels = tones.map { a -> HolderDither.toArgb(HolderDither.dither(Tone.of(200, 200) { _, _ -> a }, 1.0, pencil)) }
val (pixels, w, h) = HolderDither.montage(panels, 200, 200, columns = 3)
display("main", PngEncoder.encode(pixels, w, h))
```


## Patterns on a flat tone

With more than one pencil the exponent decides the shape of the marks. On a flat tone of 0.5, with
every pencil's lines passing through the middle of the panel (the paper's common reference point),
two perpendicular pencils give the paper's Fig. 15. Left to right, top to bottom, p is ∞, 2, 1, 0,
−1 and −∞:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/patterns_2.png" alt="six square panels of black and white patterns from two perpendicular pencils. Top row: p = infinity, small white squares in a black grid; p = 2, round white holes; p = 1, a black and white diamond checkerboard. Bottom row: p = 0, round black dots on white; p = -1, rounded black squares; p = -infinity, small sharp black squares on white" wait="2" timeout="120" capture="box" open-outputs="true" padding="12" name="holder-dither-patterns-2" embed=true}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val size = 240
val flat = Tone.of(size, size) { _, _ -> 0.5 }
val powers = [Double.POSITIVE_INFINITY, 2.0, 1.0, 0.0, -1.0, Double.NEGATIVE_INFINITY]

// Two pencils 40 pixels apart, one line of each through the panel's centre.
val pencils = HolderDither.pencils(2, angle = 0.0, spacing = 40.0, originX = size / 2.0, originY = size / 2.0)
val panels = powers.map { p -> HolderDither.toArgb(HolderDither.dither(flat, p, pencils)) }
val (pixels, w, h) = HolderDither.montage(panels, size, size, columns = 3)
display("main", PngEncoder.encode(pixels, w, h))
```


The maximum leaves white only where both pencils are below the tone, a square of a² of each cell;
the arithmetic mean leaves a diamond of half; the minimum is white wherever either pencil is, and
the black shrinks to squares of (1 − a)². The white area grows as p falls (the paper’s Eq. 4). Three pencils at π/3 put the same sequence on a triangular lattice, the paper's Fig. 16:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/patterns_3.png" alt="six square panels of patterns from three pencils at 60 degrees. Top row: p = infinity, small white hexagons in black; p = 2, round white holes on a hexagonal grid; p = 1, larger white hexagons. Bottom row: p = 0, round black dots; p = -1, rounded black triangles; p = -infinity, small sharp black triangles pointing alternately up and down on white" wait="2" timeout="120" capture="box" open-outputs="true" padding="12" name="holder-dither-patterns-3" embed=true}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val size = 240
val flat = Tone.of(size, size) { _, _ -> 0.5 }
val powers = [Double.POSITIVE_INFINITY, 2.0, 1.0, 0.0, -1.0, Double.NEGATIVE_INFINITY]
val pencils = HolderDither.pencils(3, angle = 0.0, spacing = 40.0, originX = size / 2.0, originY = size / 2.0)
val panels = powers.map { p -> HolderDither.toArgb(HolderDither.dither(flat, p, pencils)) }
val (pixels, w, h) = HolderDither.montage(panels, size, size, columns = 3)
display("main", PngEncoder.encode(pixels, w, h))
```


Six pencils at π/6 no longer share a lattice. Their lines all pass through the centre, so the
pattern has rotational symmetry about it and none of translation, the paper's Fig. 17. A darker
tone, 0.3, and a finer spacing show the lace that p = −1 makes of the pencils' white lines. The
paper's figure has more white at the maximum and more black at the minimum than any one tone gives
here, so its panels were probably not all made at the same tone:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/patterns_6.png" alt="six square panels of patterns from six pencils at 30 degrees, each symmetric about its centre. Top row: p = infinity, nearly solid black with a few white specks; p = 2 and p = 1, white dots and short dashes in rings round a central dot on black. Bottom row: p = 0, a black field pierced by white stars and rings; p = -1, a lace of white lines and rosettes over black; p = -infinity, mostly white with black wedges arranged in rosettes" wait="2" timeout="120" capture="box" open-outputs="true" padding="12" name="holder-dither-patterns-6" embed=true}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val size = 240
val flat = Tone.of(size, size) { _, _ -> 0.3 }
val powers = [Double.POSITIVE_INFINITY, 2.0, 1.0, 0.0, -1.0, Double.NEGATIVE_INFINITY]
val pencils = HolderDither.pencils(6, angle = 0.0, spacing = 22.0, originX = size / 2.0, originY = size / 2.0)
val panels = powers.map { p -> HolderDither.toArgb(HolderDither.dither(flat, p, pencils)) }
val (pixels, w, h) = HolderDither.montage(panels, size, size, columns = 3)
display("main", PngEncoder.encode(pixels, w, h))
```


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


All four panels use the same pencils. Changing p changes the way their values are combined,
and you can see the stippling turn into crosshatching.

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


## Stationary pencils on a portrait

The paper's Fig. 14 puts the same three arrangements on a photograph: one pencil gives parallel
hatching, two perpendicular ones at p = 2 a square grid of dots, and three at π/3 a hexagonal one.
The pencils stay put; only the dots' size follows the picture. This is Alexander Gardner's 1863
portrait of Lincoln, the photograph the paper uses for its Fig. 18:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/stationary.png" alt="three black and white dithers of the Lincoln portrait side by side, all with lines 5 pixels apart. Left, one diagonal pencil: parallel diagonal hatching, thick in the hair, beard and coat and thin on the forehead and cheeks. Middle, two pencils at p = 2: a square grid of black dots that grow and merge in the shadows. Right, three pencils: the same on a hexagonal grid" wait="3" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-stationary" embed=true scale="1.4"}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val face = RgbTone.load("public/docs/assets/holder_dither/lincoln.jpg", width = 360).grey()

// One, two and three pencils 5 pixels apart, combined with the root-mean-square mean, p = 2.
val panels =
    [1, 2, 3].map { n ->
        HolderDither.toArgb(HolderDither.dither(face, 2.0, HolderDither.pencils(n, angle = -PI / 4, spacing = 5.0)))
    }
val (pixels, w, h) = HolderDither.montage(panels, face.width, face.height, columns = 3)
display("main", PngEncoder.encode(pixels, w, h))
```


Change the spacing between lines (the period) to change the scale of the marks. The paper's Figs. 20 and 21 hold the arrangement and p fixed and
widen the spacing; at a fine period the marks disappear into tone, at a coarse one the pattern
takes over the picture. Top, two pencils; bottom, three; both at p = 2, with lines 3, 4, 6 and 8
pixels apart:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/periods.png" alt="eight dithers of the Lincoln portrait in two rows of four. Top row, two perpendicular pencils at p = 2 with the spacing growing left to right: at 3 pixels a fine, almost continuous-tone image, then visible square dot grids that grow coarser until at 8 pixels the face is drawn with large dots. Bottom row, the same with three pencils: hexagonal dot grids, coarsening left to right" wait="3" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-periods" embed=true scale="1.4"}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val face = RgbTone.load("public/docs/assets/holder_dither/lincoln.jpg", width = 260).grey()
val spacings = [3.0, 4.0, 6.0, 8.0]

val panels =
    [2, 3].flatMap { n ->
        spacings.map { s ->
            HolderDither.toArgb(HolderDither.dither(face, 2.0, HolderDither.pencils(n, angle = PI / 4, spacing = s)))
        }
    }
val (pixels, w, h) = HolderDither.montage(panels, face.width, face.height, columns = 4)
display("main", PngEncoder.encode(pixels, w, h))
```


## Hatching as FLines, for a plotter

For a pen plotter you need paths that a pen can follow. [`HolderDither.hatch`](reference/graphics.md#holderdither-kt) walks the midline of every pencil across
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

With one pencil on a photograph the lines can follow the form. The paper's rule picks the pencil's
normal per pixel: of K directions around the circle, take the one with the largest contrast
s(x − 0.1 R v) − s(x + R v) on a smoothed copy of the picture.
[`HolderEngraving.paperOrientation`](reference/graphics.md#holderdither-kt) returns that as an
[`OrientationField`](reference/graphics.md#holderdither-kt) of normals, and `field.pencils(spacing)`
turns it into per-pixel pencils for `dither`. A normal along the gradient puts the lines along the
tangent, round the forehead and down the cheeks; `rotated(PI / 2)` turns every pencil a quarter
turn so the lines run along the gradient instead. These are the paper's Fig. 18a and 18b, with its
K = 30:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/single_pencil.png" alt="two black and white single-pencil dithers of the Lincoln portrait side by side. Left, lines along the tangent: fine black lines curve round the hair, the brow, the eye sockets, the nose and the beard, thick in the shadows and thin or gone on the lit forehead and cheeks; the grey background is a mat of short scratchy strokes in every direction. Right, lines along the gradient: the same lines turned a quarter turn, so they cross the outlines of the head and beard like bristles, over the same scratchy background" wait="3" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-single-pencil" embed=true scale="1.4"}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val face = RgbTone.load("public/docs/assets/holder_dither/lincoln.jpg", width = 600).grey()

// K = 30 directions, as in the paper's Fig. 18, read from a smoothed copy with a 10 pixel stencil.
val field = HolderEngraving.paperOrientation(face.blur(6), directions = 30, radius = 10.0)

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
it is, which is why the widths come out right. Where the picture has an edge the choice is clear
and the lines are clean. Where it is flat, on this photograph's grey background or a smooth cheek,
every contrast is tiny and the winner is decided by the grain, so neighbouring pixels take unrelated
directions and the lines break into scratches. The paper's own Lincoln has a white background,
where this does not show.

## A flat-area fallback

Try choosing a fallback direction where there is little contrast to distinguish one direction
from another. `paperOrientation` keeps the
winning contrast as the field's `confidence`, and `withFallback(other, low, high)` swaps in another
field's direction where the confidence is below `low`, blending the two up to `high`. The fallback
here is [`HolderEngraving.structureTensorOrientation`](reference/graphics.md#holderdither-kt), a
smooth estimate of the same axis that is not in the paper: it averages the outer product of the
gradient over a neighbourhood, so opposite gradients either side of a ridge agree, and `bias` adds
a little of a fixed direction so that truly flat areas settle into horizontal lines.

Look at the middle panel to see what happens if you use the smoothly changing normals directly. With the normal
turning continuously, n(x) · x is no longer a distance, its gradient is no longer of length one,
and a band meant to be 2ε wide comes out about 2ε / ‖∇F‖: lines crowd, swell and swirl into
fingerprints. This is the failure the paper warns of in its Sec. 5.3 and shows in Fig. 13, kept here
for comparison. Snapping the blended field back to the K directions with `quantized(30)` makes
every region a stationary pencil again. Left to right: the paper's rule, the smooth field used
directly, and the paper's rule with the fallback, snapped:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/orientation_compare.png" alt="three single-pencil dithers of the Lincoln portrait in a row. Left, the paper's rule: lines follow the head and beard, the background a mat of scratchy strokes. Middle, the smooth structure-tensor axis used directly, the paper's warned failure: the face dissolves into swirls and fingerprint whorls of uneven width. Right, the paper's rule with the fallback: the same clean lines round the forehead, eyes, nose and beard, the background now even horizontal lines and the lit forehead almost bare paper" wait="3" timeout="300" capture="box" open-outputs="true" padding="12" name="holder-dither-orientation-compare" embed=true scale="1.4"}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val face = RgbTone.load("public/docs/assets/holder_dither/lincoln.jpg", width = 480).grey()

// The paper's rule, and the structure tensor averaged over 10 pixels with a slight horizontal bias.
val paper = HolderEngraving.paperOrientation(face.blur(5), directions = 30, radius = 8.0)
val smooth = HolderEngraving.structureTensorOrientation(face, gradientBlur = 2, tensorRadius = 10, bias = 3e-5)

// Below a contrast of 0.03 the smooth direction takes over, fully; above 0.08 the paper's rule keeps it.
val clean = paper.withFallback(smooth, low = 0.03, high = 0.08).quantized(30)

val panels =
    [paper, smooth, clean].map { field ->
        HolderDither.toArgb(HolderDither.dither(face, 1.0, field.pencils(spacing = 4.0)))
    }
val (pixels, w, h) = HolderDither.montage(panels, face.width, face.height, columns = 3)
display("main", PngEncoder.encode(pixels, w, h))
```


`withFallback` takes any field, so `OrientationField.constant(width, height, PI / 2)` gives flat
areas plain horizontal hatching instead. A threshold of 0 everywhere is the paper's rule unchanged.

## Three pencils between minimum and maximum

The paper's Fig. 18c is a composite: three pencils, the first along the gradient chosen from seven
directions, and a dithering function that slides between their minimum and their maximum,
g = (1 − t) min g<sub>i</sub> + t max g<sub>i</sub> (its Eq. 8). Here t is the local tone, so the
light areas take the maximum's sparse crossings and the shadows the minimum's fine white mesh.
[`HolderEngraving.ditherMinMax`](reference/graphics.md#holderdither-kt) is that function; like the
paper's figure it uses no grey layers and no noise:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/composite.png" alt="a black and white dither of the Lincoln portrait made of tiny marks on a triangular weave: sparse fine dots on the lit forehead, cheeks and collar, denser dots through the background, and nearly solid black with small white flecks in the hair, beard and coat, so the portrait reads almost like a photograph" wait="3" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-composite" embed=true}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val face = RgbTone.load("public/docs/assets/holder_dither/lincoln.jpg", width = 560).grey()

// Seven directions, as in the paper's Fig. 18c; three pencils 4 pixels apart.
val field = HolderEngraving.paperOrientation(face.blur(6), directions = 7, radius = 10.0)
val bits = HolderEngraving.ditherMinMax(face, field.pencils(spacing = 4.0, count = 3))
display("main", PngEncoder.encode(HolderDither.toArgb(bits), face.width, face.height))
```


## Lines that bend, for a plotter

If you want the pen itself to follow the contours of a face, use curves that bend continuously
with the orientation field. With a pen of one width, control the tone through the spacing
between the curves and the number of passes the pen makes. [`HolderEngraving.streamlines`](reference/graphics.md#holderdither-kt) traces evenly
spaced streamlines through an orientation field (Jobard and Lefer's method, not in the paper): each
line runs along the tangent until it reaches the edge or comes too close to another, and new lines
start beside the ones already drawn. Given a separation that changes over the picture, here
[`toneSpacing`](reference/graphics.md#holderdither-kt) from 1.2 pixels in black to 8 in white, the
lines crowd into the shadows and spread out in the light.
[`toneStrokes`](reference/graphics.md#holderdither-kt) then lifts the pen where the picture is
lighter than a cutoff, which gives the strokes a plotter draws. Shown here as a raster with
[`engrave`](reference/graphics.md#holderdither-kt), each line inked (1 − f) × 2 pixels wide, the
darker parts of every line are also heavier:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/plotter_streamlines.png" alt="the Lincoln portrait drawn only with black pen lines on white. Long continuous lines sweep round the head: widely spaced and horizontal across the background, bending over the hair, round the eye sockets, along the nose and down through the beard. In the hair, eyebrows, beard and coat the lines pack close together and thicken into dark masses; on the lit forehead, cheeks and collar the pen lifts and the paper is bare" wait="3" timeout="300" capture="box" open-outputs="true" padding="12" name="holder-dither-plotter-streamlines" embed=true}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val face = RgbTone.load("public/docs/assets/holder_dither/lincoln.jpg", width = 560).grey()

// A wider average for streamlines than for pencils: a line has to stay on course for its whole length.
val field = HolderEngraving.structureTensorOrientation(face, gradientBlur = 2, tensorRadius = 10, bias = 2e-4)

// Lines 1.2 pixels apart in black and 8 in white, along tone squared so the mid-tones stay open.
val spacing = HolderEngraving.toneSpacing(face, darkest = 1.2, lightest = 8.0, gamma = 2.0)
val paths = HolderEngraving.streamlines(field, 1.2, spacing, step = 0.8)

// For the plotter: one FLine of strokes, the pen lifted where the picture is lighter than 0.88.
val pen = HolderEngraving.toneStrokes(face, paths, cutoff = 0.88)

// To look at it here, the same streamlines inked as a raster, each (1 - f) x 2 pixels wide,
// so the darker stretches of every line are also heavier.
val paper = HolderEngraving.engrave(face, paths, spacing = 2.0)
display("main", PngEncoder.encode(HolderDither.toArgb(paper), face.width, face.height))
println("${paths.size} streamlines, ${HolderDither.length([pen]).toInt()} pixels of pen travel")
```


The same streamlines also make a raster: [`engrave(tone, paths, spacing)`](reference/graphics.md#holderdither-kt)
inks each one with a width of (1 − f) × spacing, so it swells in the shadows and thins to nothing
in the light, and [`engraveLines`](reference/graphics.md#holderdither-kt) does the same with
parallel passes of a fixed pen.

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
// The paper's rule with the flat-area fallback, as above.
val smooth = HolderEngraving.structureTensorOrientation(face, gradientBlur = 2, tensorRadius = 10, bias = 3e-5)
val field =
    HolderEngraving.paperOrientation(face.blur(5), directions = 30, radius = 8.0)
        .withFallback(smooth, low = 0.03, high = 0.08)
        .quantized(30)
val pencils = field.pencils(spacing = 5.0)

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

For coloured-pencil drawings, the paper’s method works on the three image channels directly. Red, green and blue are each compared with
the same dithering function, through the layers of Eq. 7, so where a channel is bright its marks
are paper and where it is dark they are ink; the marks come out in the picture's own colours, on
white. Three layers make each mark one of four strengths rather than solid, and threshold noise
roughens their edges a little, with the later layers' noise read at shifted coordinates for green
and blue so the colours do not sit exactly on one another.
[`HolderEngraving.levelsRgb`](reference/graphics.md#holderdither-kt) is that rendering. With two
pencils that follow the picture (the paper's rule with the fallback, as above) and lines 3 pixels
apart, it gives the light, fine crosshatch of the paper's Figs. 1, 2 and 5. The painting is
Vermeer's *Girl with a Pearl Earring*, about 1665, in the public domain:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/colour_pencil.png" alt="a coloured-pencil rendering of Vermeer's Girl with a Pearl Earring on white: a fine crosshatch of tiny coloured marks that curve with the face and turban. The blue turban is drawn in blue and pale blue marks, the face in sparse pink and ochre marks over a lot of white paper, the lips red, the yellow cloth ochre, and the dark background a dense mesh of brown, green and black marks" wait="3" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-colour-pencil" embed=true scale="1.2"}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val painting = RgbTone.load("public/docs/assets/holder_dither/vermeer_face.jpg")
val guide = painting.grey()

// The paper's rule over 30 directions, with the smooth field where the contrast is too low to trust.
val smooth = HolderEngraving.structureTensorOrientation(guide, gradientBlur = 2, tensorRadius = 8)
val field =
    HolderEngraving.paperOrientation(guide.blur(5), directions = 30, radius = 8.0)
        .withFallback(smooth, low = 0.02, high = 0.06)
        .quantized(30)

// Two crossing pencils 3 pixels apart at p = 4; three layers and a little noise, per channel.
val pixels = HolderEngraving.levelsRgb(
    painting,
    p = 4.0,
    layers = 3.0,
    noise = 0.25,
    pencilsAt = field.pencils(spacing = 3.0, count = 2),
)
display("main", PngEncoder.encode(pixels, painting.width, painting.height))
```


The exponent changes the tone as well as the marks. The paper's Fig. 19 runs a portrait from the
maximum to the minimum; here is the same sweep on the face, p = ∞, 4, 2 and 1 in the top row and
−1, −2, −4 and −∞ below. As p falls the crossings open into dots and the picture lightens, with no
change to the tones themselves:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/colour_sweep.png" alt="eight coloured-pencil crops of the girl's face, eyes, nose and lips in two rows of four. Top row, p = infinity to 1: a dense fine crosshatch of brown, pink and ochre marks, the eyes, nostrils and red lips clear, lightening a little from left to right. Bottom row, p = -1 to -infinity: the marks break into sparse coloured dots on white and the face turns pale, with the lips pink and the eyes still dark" wait="3" timeout="300" capture="box" open-outputs="true" padding="12" name="holder-dither-colour-sweep" embed=true scale="1"}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val painting = RgbTone.load("public/docs/assets/holder_dither/vermeer_face.jpg")
val guide = painting.grey()
val smooth = HolderEngraving.structureTensorOrientation(guide, gradientBlur = 2, tensorRadius = 8)
val field =
    HolderEngraving.paperOrientation(guide.blur(5), directions = 30, radius = 8.0)
        .withFallback(smooth, low = 0.02, high = 0.06)
        .quantized(30)
val pencils = field.pencils(spacing = 3.0, count = 2)

// The face, from the brow to the chin.
val (x0, y0, cw, ch) = [30, 120, 250, 300]
fun crop(px: IntArray) = IntArray(cw * ch) { px[(y0 + it / cw) * painting.width + x0 + it % cw] }

val powers = [Double.POSITIVE_INFINITY, 4.0, 2.0, 1.0, -1.0, -2.0, -4.0, Double.NEGATIVE_INFINITY]
val panels = powers.map { p ->
    crop(HolderEngraving.levelsRgb(painting, p, layers = 3.0, noise = 0.25, pencilsAt = pencils))
}
val (pixels, w, h) = HolderDither.montage(panels, cw, ch, columns = 4)
display("main", PngEncoder.encode(pixels, w, h))
```


[`HolderDither.ditherRgb`](reference/graphics.md#holderdither-kt) is the plain binary version of
the same idea, one layer and no noise. Each of the three channels can be on or off, giving eight
possible colours.

### CMYK

For printing, separate the picture into inks that take light away from white paper. The next
three examples use Field’s CMYK extension to the paper.
[`CmykTone.from(image, blackGeneration)`](reference/graphics.md#holderdither-kt) separates a
picture into cyan, magenta, yellow and black coverage. Black generation takes the part of the colour common to all three inks, min(c, m, y), and
maps values above `blackStart` into the black channel, up to `blackGeneration` at full black.
Under-colour removal subtracts the black contribution from the other three inks. With a
start of 0.6 black prints only the real shadows and the colour inks carry the rest.
[`HolderEngraving.ditherCmyk`](reference/graphics.md#holderdither-kt) dithers each ink against its
own pencils and multiplies the printed inks together on white, as overprinted transparent inks
do. `screens(spacing)` gives each ink two pencils at its classic screen angle (cyan 15°, magenta
75°, yellow 0°, black 45°), so the four grids of dots sit at different angles and form the small
rosettes of a printed halftone instead of moiré. The car is a CC0 photograph:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/cmyk_dots.png" alt="a red sports car parked under trees, printed as a CMYK halftone: grids of cyan, magenta, yellow and black dots at four angles. The body reads red from overlapping magenta and yellow dots, the shadows under the trees from large black dots, the white number plate from bare paper, and the four grids form small rosettes where they overlap" wait="3" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-cmyk-dots" embed=true scale="2"}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val photo = RgbTone.load("public/docs/assets/madp_tetra/toyota_sports_800.jpg")

// Black only where the grey component passes 0.6; below that, cyan, magenta and yellow.
val inks = CmykTone.from(photo, blackGeneration = 1.0, blackStart = 0.6)

// Two pencils per ink, 6 pixels apart, at each ink's screen angle; p = -1 makes dots.
val pixels = HolderEngraving.ditherCmyk(inks, -1.0, HolderEngraving.screens(spacing = 6.0), supersample = 3)
display("main", PngEncoder.encode(pixels, photo.width, photo.height))
```


A line screen is the same with one pencil per ink: `screens(spacing, count = 1)` gives each ink
parallel lines at its screen angle, and p = 1 makes each line as wide as that ink's coverage. At a spacing of 4 pixels, the thinnest lines may be much narrower than one pixel. Pass
`supersample = 4` to `ditherCmyk` to average the overprinted colours at 4 × 4 points in each
pixel and preserve those fine lines. The photograph is lifted a little first, as the print is darker than the screen, and
black starts at a grey component of 0.5:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/cmyk_lines.png" alt="the same red sports car printed as a fine CMYK line screen: straight parallel lines of cyan, magenta, yellow and black, each ink at its own angle. The body reads as clean red where magenta and yellow lines overprint, the trees behind as dark olive and black, and the white number plate and the headlamp's highlight stay bare paper" wait="3" timeout="240" capture="box" open-outputs="true" padding="12" name="holder-dither-cmyk-lines" embed=true scale="2"}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val raw = RgbTone.load("public/docs/assets/madp_tetra/toyota_sports_800.jpg")
val photo = RgbTone(raw.red.map { it.pow(0.8) }, raw.green.map { it.pow(0.8) }, raw.blue.map { it.pow(0.8) })
val inks = CmykTone.from(photo, blackGeneration = 1.0, blackStart = 0.5)

// One pencil per ink, lines 4 pixels apart at its screen angle, each pixel printed at 4 x 4 points.
val screen = HolderEngraving.screens(spacing = 4.0, count = 1)
val pixels = HolderEngraving.ditherCmyk(inks, 1.0, screen, supersample = 4)
display("main", PngEncoder.encode(pixels, photo.width, photo.height))
```


`orientedScreens(field, spacing)` turns each ink's lines from a shared orientation field instead,
but on a photograph four screens that bend together beat against one another wherever the field
turns; fixed screen angles reduce the moiré.

For a plotter with four pens, run the streamlines once per ink, through the field turned by that
ink's angle, spaced so that a pen 1.1 pixels wide covers about as much paper as that ink's coverage
asks for, and give each its own colour. Each `FLine` is one pen's drawing. A `testRatio` of 0.9
stops a line as soon as it nears another, so lines from a dense patch do not run on into a light
one. [`HolderEngraving.plot`](reference/graphics.md#holderdither-kt) draws the pens as they would
come off the plotter, antialiased and multiplied onto white paper:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/cmyk_plotter.png" alt="the red sports car drawn with four coloured pens on white: crossing cyan, magenta, yellow and black lines at different angles. Magenta and yellow lines pack densely over the red body, the headlamp and number plate are left as bare paper, black crossings gather in the shadows under the trees and the car, and the brightest sky is left white" wait="3" timeout="300" capture="box" open-outputs="true" padding="12" name="holder-dither-cmyk-plotter" embed=true scale="2"}
import afield.graphics.dither.*
import afield.media.image.util.PngEncoder

val raw = RgbTone.load("public/docs/assets/madp_tetra/toyota_sports_800.jpg")
val photo = RgbTone(raw.red.map { it.pow(0.6) }, raw.green.map { it.pow(0.6) }, raw.blue.map { it.pow(0.6) })
val inks = CmykTone.from(photo, blackGeneration = 1.0, blackStart = 0.7)
val grey = photo.grey()
val smooth = HolderEngraving.structureTensorOrientation(grey, gradientBlur = 3, tensorRadius = 14, bias = 1e-3)
val field = smooth.withFallback(OrientationField.constant(grey.width, grey.height, PI / 2), low = 0.01, high = 0.03)

// One pen per ink: streamlines turned by the ink's screen angle, closer together where more of
// that ink is wanted, and lifted where it is hardly wanted at all. Yellow goes down first.
val nib = 1.1
val pens =
    [Ink.YELLOW, Ink.CYAN, Ink.MAGENTA, Ink.BLACK].map { ink ->
        val cover = inks[ink].blur(2)
        val spacing = { x: Double, y: Double -> (1.6 * nib / cover.at(x, y).coerceAtLeast(1e-3)).coerceIn(1.6, 14.0) }
        val paths =
            HolderEngraving.streamlines(field.rotated(ink.screenAngle), 1.6, spacing, step = 1.0, testRatio = 0.9)
        val pen = HolderEngraving.toneStrokes(inks.lightness(ink), paths, cutoff = 0.85)
        pen.color = HolderEngraving.penColor(ink)
        pen.thickness = nib
        pen
    }

val pixels = HolderEngraving.plot(pens, photo.width, photo.height)
display("main", PngEncoder.encode(pixels, photo.width, photo.height))
println("${HolderDither.length(pens).toInt()} pixels of pen travel")
```

??? aside "Why the plot is shown as pixels"
    `lines(...)` would show the same four FLines, but a plain `lines` output fills the panel it is
    given and fits the drawing inside it (`applyLinesFigureChrome` in `outputareas.kt`), so `w` and
    `h` set the SVG's coordinates rather than the panel's size, and a 0.8-pixel pen in a pan-and-zoom
    viewer loses its colour at column width. `plot` rasterises the very same pens with Skia.


## On the GPU

Try varying the pencils as the picture changes in a fragment shader. This box draws one
triangle over the renderer's window and dithers a photograph bound as a texture. Its controls are
sliders for p, the number of pencils (1 to 4), the fixed pencils' angle and the line spacing in
window pixels; **follow** for fixed pencils, lines along the tangent or lines along the gradient,
with the paper's K directions and stencil radius R; **colour** for grey, the paper's coloured
pencil, or CMYK with each ink at its own screen angle; **layers** and **noise** for the multilevel
thresholds; and **flat-area fallback**, the contrast below which a smoothed direction replaces the
k* choice, as `withFallback` does on the CPU (0 is the paper's rule unchanged). Each feeds a push
constant, read every frame, so dragging a slider changes the picture immediately. It starts as
single-pencil engraving along the tangent with the fallback on. Run it beneath a renderer, as the
[texturing lesson](afield_four_graphics.md#texturing) does:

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
var spacing = 7.0
var follow = 1.0
var directions = 30.0
var radius = 16.0
var colour = 0.0
var layers = 1.0
var noise = 0.0
var confidence = 0.08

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
slider("flat-area fallback (0: raw paper rule)", min = 0.0, max = 0.2, step = 0.005, initialValue = confidence) {
    confidence = it
}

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
m.confidence = { confidence.toFloat() }

// One triangle covering the window, so the fragment shader runs once per window pixel.
m.set(3, 1) {
    pos.add(-1, -1, 0, 3, -1, 0, -1, 3, 0)
    tri.add(0, 1, 2)
}
```


The box's **fragment** property holds the dither. The pattern is computed in window pixels from
`gl_FragCoord`, so the line spacing stays the same as the window grows; the picture is sampled
across the window by `uv`. With **follow** on, the shader tries K directions at each pixel, as
`paperOrientation` does, using `dFdx`/`dFdy` of `uv` for the size of a window pixel. Where the
winning contrast is below the fallback threshold it blends in the main axis of a structure tensor
summed from a 5 × 5 grid of gradient samples round the pixel, then snaps the result back to the K
directions. The streamlines need the whole picture at once, and are on the CPU. In colour mode the
three channels share one geometric function, as in the paper; in CMYK mode each ink is shaded
against its own pencils, turned by its screen angle, black only in the shadows, and the inks are
multiplied on white:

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
| `HolderDither.pencils(count, angle, spacing, originX, originY)` | `count` pencils turned π/count apart, the first with its lines at `angle`, one line of each through the origin. |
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
| `CmykTone.from(image, blackGeneration, blackStart)`, `cmyk[ink]`, `lightness(ink)` | Separation into ink coverage with black generation from `blackStart` up and under-colour removal. |
| `HolderEngraving.ditherCmyk(cmyk, p, screens(spacing), supersample)`, `orientedScreens(field, spacing)`, `composite(size, masks)` | Each ink on its own screen or oriented lines, overprinted on white; `supersample` prints each pixel at n × n points. `Ink` holds each ink's colour and screen angle. |
| `HolderEngraving.plot(pens, width, height, scale)`, `penColor(ink)` | Pen FLines drawn antialiased and multiplied onto white paper, as a plotter would. |
| `HolderEngraving.levels(tone, p, layers, scale, noise, pencilsAt)`, `toArgb(tone)` | The paper's multilevel layers (Eq. 7) and threshold noise, as grey levels. |
| `HolderEngraving.levelsRgb(image, p, layers, scale, noise, pencilsAt)` | The paper's colour: Eq. 7 per channel against one function, in the picture's own colours. |
| `HolderEngraving.ditherMinMax(tone, pencilsAt, weight)` | The composite of Eq. 8, (1 − t) min + t max of the pencils, t from `weight`. |
| `field.confidence`, `withFallback(other, low, high)`, `OrientationField.constant(w, h, normal)` | How sure a field is per pixel, and another field's direction where it is not (not in the paper). |
| `HolderEngraving.streamlines(field, minSpacing, separation, step)`, `toneSpacing(tone, darkest, lightest)`, `toneStrokes(tone, lines, cutoff)` | Streamlines whose spacing follows tone, and their strokes cut to the darker parts. |

The method, its formulas and the RGB and orientation schemes are Ergun Akleman's; the
[paper](https://arxiv.org/abs/2611.39169) has more variations, among them radial pencils and
blends of two dithering functions. The structure-tensor orientation, the flat-area fallback, the
streamlines and the CMYK separation are Field's additions.

The Lincoln portrait is Alexander Gardner's photograph of 8 November 1863, in the public domain
([Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Abraham_Lincoln_O-77_matte_collodion_print.jpg)),
cropped and scaled; Vermeer's *Girl with a Pearl Earring* (about 1665, Mauritshuis) is in the
public domain ([Wikimedia Commons](https://commons.wikimedia.org/wiki/File:1665_Girl_with_a_Pearl_Earring.jpg)),
cropped to the head; the car is "Toyota Sports 800 (No.20)" by 先従隗始, CC0, from
[Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Toyota_Sports_800_(No.20)_(23101511322).jpg).

## Where to go next

- [Field 4 Graphics](afield_four_graphics.md) explains the renderer, `moduleHere` and textures the
  GPU box is built from.
- [Shape-aware ASCII](ascii_shape.md) is another way to turn a picture into marks, by character shape.
- [FLine examples](fline_examples.md) shows what else you can do with the hatching strokes.
- [Engraved maps from heightmaps](engraved_atlas.md) hatches and cross-hatches terrain by its
  slope and contours rather than by a picture's tone.
- [A pen that sees](a_pen_that_sees.md#hatching-around-a-drawing) hatches around a drawing's
  strokes with a learned, trembling pen.
- [When patterns meet](explainer_moire.md#four-colours-of-ink) says why a printer turns each ink's
  dots to a different angle.
- [Knight tours and uncrossed paths](knight_tour_workshop.md#a-plotter-sheet) has `plotterSvg`,
  which writes FLines such as the hatching strokes as an SVG for a pen plotter.
- [Marbling with lines](marbling.md#a-picture-in-the-bath) combs and swirls a picture as if it floated on water.
- [Stipple transport](stipple_transport.md) builds a stippled image by moving particles instead
  of thresholding against pencils.
