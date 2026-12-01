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

// The photograph, 360 pixels across. The render is dark, so lift its tones before dithering.
val photo = RgbTone.load("public/docs/assets/holder_dither/spheres.jpg", width = 360)
val tone = photo.grey().map { it.pow(0.6) }

// Two pencils at right angles, their lines 6 pixels apart.
val pencils = HolderDither.pencils(2, angle = PI / 4, spacing = 6.0)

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


## On the GPU

The same function is short enough to run per pixel in a fragment shader. This box draws one
triangle over the renderer's window and dithers a photograph bound as a texture. Its controls are
sliders for p, the number of pencils (1 to 4), the first pencil's angle and the line spacing in
window pixels, and checkboxes for edge following and colour; each feeds a push constant, read every
frame, so dragging a slider changes the picture immediately. Run it beneath a renderer, as the
[texturing lesson](afield_four_graphics.md#texturing) does:

```diffstatic_runner {data-lang=kotlin screenshot="assets/holder_dither/gpu.png" alt="a native render window filled by the fragment shader's black and white dither of the spheres at p = 4 with two pencils: a very fine diagonal dot lattice at window resolution whose dots grow into the shadows under the spheres and shrink to white on the lit wall and the spheres' highlights" wait="0.5" timeout="60" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="holder-dither-gpu" max-width="1200" macro-file="../../dev_docs/agents/transcripts/holder_dither_gpu.yaml" capture-box="holder_dither_gpu"}
// The photograph the fragment shader dithers, bound by the shader's name for it.
prop<LoadedTexture>(photo) = LoadedTexture("public/docs/assets/holder_dither/spheres.jpg")
photo.transferNow()

// The shader's controls; each push constant reads its variable every frame.
var power = 4.0
var pencils = 2.0
var angle = 0.6
var spacing = 14.0
var follow = 0.0
var colour = 0.0

slider("p", min = -8.0, max = 8.0, step = 0.1, initialValue = power) { power = it }
slider("pencils", min = 1.0, max = 4.0, step = 1.0, initialValue = pencils) { pencils = it }
slider("angle", min = 0.0, max = PI, step = 0.01, initialValue = angle) { angle = it }
slider("spacing (px)", min = 3.0, max = 24.0, step = 0.5, initialValue = spacing) { spacing = it }
checkbox("follow edges", follow > 0.5) { follow = if (it) 1.0 else 0.0 }
checkbox("colour", colour > 0.5) { colour = if (it) 1.0 else 0.0 }

var module = moduleHere()
var m = Mesh()
module += "dither" to m
renderer += "holder dither" to module

m.power = { power.toFloat() }
m.pencils = { pencils.toFloat() }
m.angle = { angle.toFloat() }
m.spacing = { spacing.toFloat() }
m.follow = { follow.toFloat() }
m.colour = { colour.toFloat() }

// One triangle covering the window, so the fragment shader runs once per window pixel.
m.set(3, 1) {
    pos.add(-1, -1, 0, 3, -1, 0, -1, 3, 0)
    tri.add(0, 1, 2)
}
```


The box's **fragment** property holds the dither. The pattern is computed in window pixels from
`gl_FragCoord`, so the line spacing stays the same as the window grows; the picture is sampled
across the window by `uv`. With **follow edges** on, the shader tries eight directions at each
pixel, as `gradientPencils` does, using `dFdx`/`dFdy` of `uv` for the size of a window pixel:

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
```

Edit it and re-run the box: change the triangle wave for a sine, or give each pencil its own
spacing, and the window follows. The box is also a [starting point](agent_transcripts.md#holder_dither_gpu).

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

The method, its formulas and the colour and orientation schemes are Ergun Akleman's; the
[paper](https://arxiv.org/abs/2611.39169) has many more variations, among them multilevel layers,
noise in the threshold and blends of two dithering functions.

## Where to go next

- [Field 4 Graphics](afield_four_graphics.md) explains the renderer, `moduleHere` and textures the
  GPU box is built from.
- [Shape-aware ASCII](ascii_shape.md) is another way to turn a picture into marks, by character shape.
- [FLine examples](fline_examples.md) shows what else you can do with the hatching strokes.
