# Visualizers, Displays, and Little Instruments

Field has many ways to show a value, and the quickest takes two keystrokes: put `.h` on the end of an expression and run the line.

The result might appear **inline in the editor**, beside the line you ran, or in an **output area**
under the box. An output area can also become an inspector or a little control panel, with sliders
you can move while the surrounding code keeps running. Let's look at the ways to show and work
with values, starting with `.h` and `.h2`.

## The value visualizer: what `.h` draws

Ask Field to show a value and the **value visualizer** makes a compact HTML view of it. An object
becomes a tree you can open; a vector, path or function can also get a small drawing. These three
calls reach the same visualizer:

```diffstatic {data-lang=kotlin}
:::static
value.h // the .h extension: value -> pretty HTML
display("inspect", value.h) // drop that HTML into a named output channel
box.viz(value = value) // convenience: visualize into the box's "viz" channel
```

`.h` is the lightweight view used throughout Field; its heavier sibling `.h2`
opens a paged browser for large structures. The built-in and reflective paths are
forgiving: they track recursion by reference, cap depth and preview sizes, catch
reflective getter failures, and guard optional plots and thumbnails (including a
throwing `Fn.evalFn`). Objects implementing `ToHTML` and callbacks registered with
`registerValuePrinter` are extension points whose returned HTML is trusted.

`registerValuePrinter` is how a **third-party** type joins in without knowing Field
exists, and the worked example is a Kotlin DataFrame: a frame, a column, a row and a
`GroupBy` all render as ordinary Field tables, and `.h2` pages a million-row frame
through the same offset machinery this page's `.h2` uses everywhere else. See
[DataFrames in a Box](dataframe.md#looking-at-a-frame).

### The reflective tree

Give the visualizer an ordinary object — a data class, a map, anything with
readable properties — and it walks the members into an indented tree. Numbers,
booleans, strings, and nested values are each rendered by the same rules,
recursively.

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-reflective-tree.png" alt="an output channel named cam holding a tree headed Camera: position as vec3(0, 1.5, -4) with a small axis drawing of the vector, fieldOfView 55, active true, and layers as the list dots, lines, labels with its count of 3" wait="1.0" capture="box" open-outputs="true" w="640" h="200" embed=true name="reflective-tree"}
:::static
data class Camera(
    val position: Vector3f,
    val fieldOfView: Double,
    val active: Boolean,
    val layers: List<String>,
)

val cam = Camera(Vector3f(0f, 1.5f, -4f), 55.0, true, ["dots", "lines", "labels"])
display("cam", cam.h)
```

The nested `position` is drawn as a `vec3`, and `layers` collapses to a list with a size count.
For a larger object, open the "… +N more fields" expander to see the rest.

### Numeric collections, with stats

Arrays and lists of numbers get a preview plus a one-line statistical summary —
mean, standard deviation, and range — so you can judge a buffer without scrolling
through it. Long collections elide the middle:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-double-array.png" alt="an output channel named samples holding the first values of a sine, 0, 0.131, 0.259 up to 1 and back, then '… +28 more items' with mu 8.90e-17, sigma 0.707 and range -1 to 1, the count 48, and a small sparkline of the wave" wait="1.0" capture="box" open-outputs="true" w="900" h="120" embed=true name="double-array"}
:::static
val samples = DoubleArray(48) { i -> sin(i / 48.0 * 2.0 * Math.PI) }
display("samples", samples.h)
```

The tail reads `… +28 more items [μ=8.90e-17, σ=0.707, range=−1…1] (48)`: the
sampled sine averages to ~0, has the expected 0.707 RMS spread, and spans −1…1 —
visible immediately, without a plot. The same treatment applies to `IntArray`,
`FloatArray`, and numeric `List`s.

### Vectors, matrices, and quaternions

Vectors render as compact, colour-coded tokens, making their components easy to pick out:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-vectors.png" alt="an output channel named vectors holding a list of three: vec2(0.5, 1.5), vec3(1, 2, 3) and vec4(0.25, 0.5, 1, 2), each with a small drawing, arrows for the first two and a four-bar chart for the vec4" wait="1.0" capture="box" open-outputs="true" w="400" h="200" embed=true name="vectors"}
:::static
display("vectors", [vec(0.5, 1.5), vec(1.0, 2.0, 3.0), vec(0.25, 0.5, 1.0, 2.0)].h)
```

Matrices summarise rather than dump every cell: a `mat3` shows its determinant, a
`mat4` shows determinant plus extracted translation, and a quaternion shows its
four components. Here they are keyed by a map, which the visualizer renders as a
tree — a good way to label several related values at once:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-linalg-map.png" alt="an output channel named transforms holding a map: scale (mat3) with det=6 and a 3 by 3 heatmap grid, translate (mat4) with det=1 and t=(5, -2, 1) and a 4 by 4 grid, and spin (quat) as quat(0, 0.296, 0, 0.955)" wait="1.0" capture="box" open-outputs="true" w="640" h="200" embed=true name="linalg-map"}
:::static
display(
    "transforms",
    linkedMapOf(
        "scale (mat3)" to Matrix3f().set(2f, 0f, 0f, 0f, 3f, 0f, 0f, 0f, 1f),
        "translate (mat4)" to
            Matrix4f().identity().apply {
                set(3, 0, 5f)
                set(3, 1, -2f)
                set(3, 2, 1f)
            },
        "spin (quat)" to Quaternionf().rotateY(0.6f),
    ).h,
)
```

The `mat3` reports `det=6` (2 × 3 × 1), the `mat4` reports `det=1, t=(5, -2, 1)`,
and the quaternion shows its normalized components. For the algebra behind these
types, see [Linear Algebra](linear_algebra.md).

### An `FLine`, drawn

For an [`FLine`](fline_examples.md), Field shows the node counts, bounding box, length and a
compressed path signature, followed by a small SVG drawing of the path:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-fline-spiral.png" alt="an output channel named spiral headed FLine (141 nodes), then M=1 L=140 C=0, bounds 130x124 and length 1.19e+03, the signature M(Lx140), and a thumbnail of a five-turn spiral" wait="1.0" capture="box" open-outputs="true" w="640" h="200" embed=true name="fline-spiral"}
:::static
val spiral = FLine()
val steps = 140
spiral.breakNext()
for (i in 0..steps) {
    val t = i.toDouble() / steps
    val a = t * 5.0 * 2.0 * Math.PI
    val r = 8.0 + t * 60.0
    val x = 80.0 + Math.cos(a) * r
    val y = 80.0 + Math.sin(a) * r
    spiral.lineTo(x, y)
}
display("spiral", spiral.h)
```

The header reads `FLine (141 nodes)`, then `M=1 L=140 C=0 · b=130×124 ·
len=1.19e+03`, then the signature `M(Lx140)`, and finally
the thumbnail. The signature has one letter per node, and a run of more than six
equal letters is written `(Lxn)`. A long, mixed path keeps about 40 characters
from its start and 20 from its end, with `…` between. The thumbnail is normalised into its box and only rendered for
paths under a complexity budget, so pasting a huge path into a value view never
becomes a rendering hazard.

### An `Fn`, plotted

The richest case is a [`Functions.Fn`](functions_examples.md). Field keeps the
full reflective tree — its `domain`, `evalFn`, `graph`, and `name` — because that
graph is the function's rebuildable structure. Then, below it, it appends a safe
SVG line plot of the function sampled over a finite window of its domain:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-fn-sin-plot.png" alt="an output channel named fn holding the tree of an Fn, its domain 0..3, name sin, the graph node with its op, children and maps, and evalFn, then a line plot of sin(10x) over 0 to 3 between labels 1.159 and -1.159" wait="1.0" capture="box" open-outputs="true" w="640" h="200" embed=true name="fn-sin-plot"}
:::static
with(Functions) {
    val fn = sin(10) over (0.0..3.0)
    display("fn", fn.h)
}
```

The plot mirrors `Fn`'s own sampling rules: an unbounded domain falls back to a
preview window, non-finite samples become gaps in the curve rather than spikes, a
zero-straddling range draws a dashed baseline, and faint labels mark the value and
domain extents (here `1.159 / −1.159` over `0 … 3`). If a function is non-finite
everywhere, or its `evalFn` throws, the plot is simply omitted and the tree stands
on its own — the value display is never allowed to fail.

### Images, edges, corners and flow

The same `.h` also helps you look at [images and computer-vision results](imaging_examples.md).
Instead of reading a long array or a list of coordinates, you can see the pixels, detected corners,
gradients or motion directly.

Evaluate an `Img` and you get the actual pixels, aspect-correct, plus a `<details>`
disclosure holding the per-channel strip, a per-channel histogram computed over the
*full-resolution* samples, and the numbers:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-img-rgb.png" alt="an output channel named scene holding the 240 by 180 test scene, a gradient with a yellow rectangle, a cyan disc, two white rulings and a pink checker patch, captioned Img, 240x180, rgb, range 0.1 to 0.98; below it the open disclosure with the R, G and B channels, a three-channel histogram, and min 0.1, max 0.98, mean 0.3426, mode direct" wait="1.0" capture="box" open-outputs="true" open-details="true" w="640" h="200" embed=true name="img-rgb"}
:::static
:::fold the scene: a gradient, a bright rectangle, a disc, two rulings and a checker patch
val scene =
    Img.generateRGB(240, 180) { x, y ->
        var r = 0.10f + 0.30f * (x / 239f)
        var g = 0.12f + 0.22f * (y / 179f)
        var b = 0.34f - 0.20f * (x / 239f)
        if (x in 30..90 && y in 26..76) {
            r = 0.94f
            g = 0.86f
            b = 0.42f
        }
        if (hypot(x - 172.0, y - 62.0) <= 30.0) {
            r = 0.30f
            g = 0.80f
            b = 0.92f
        }
        if (x in 150..152 || y in 140..142) {
            r = 0.98f
            g = 0.98f
            b = 0.98f
        }
        if (x in 24..104 && y in 104..164 && (x / 8 + y / 8) % 2 == 0) {
            r = 0.88f
            g = 0.30f
            b = 0.55f
        }
        Triple(r, g, b)
    }
:::endfold
display("scene", scene.h)
```

#### The range policy

Image channels can contain values outside `0…1`: a Sobel `dx` has negative values, for example,
and an unnormalised response can exceed 1. The visualizer chooses a display range for the data
and names the mode it used:

`direct` — every finite sample is already in `0…1`. Nothing is rescaled, and the
caption says `direct`. That is the picture above.

`signed ±m` — some sample is negative. The range is made symmetric about zero, so
that *zero is a fixed, recognisable colour* rather than wherever `min…max` happened
to put it, and a 1-channel image is run through the `coolwarm` diverging ramp from
[`Colormaps`](rectsl_cheatsheet.md) — blue negative, pale zero, red positive.
Grey simply cannot carry a sign:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-img-signed-dx.png" alt="an output channel named dx holding the scene's Sobel dx, mostly pale with red left edges and blue right edges, captioned range -0.4083 to 0.4088, signed, coolwarm; the open disclosure shows it in grey and viridis, a histogram spiking at zero, and mean 0.0002, sigma 0.052" wait="1.0" capture="box" open-outputs="true" open-details="true" w="640" h="200" embed=true name="img-signed-dx"}
:::static
:::fold the scene: a gradient, a bright rectangle, a disc, two rulings and a checker patch
val scene =
    Img.generateRGB(240, 180) { x, y ->
        var r = 0.10f + 0.30f * (x / 239f)
        var g = 0.12f + 0.22f * (y / 179f)
        var b = 0.34f - 0.20f * (x / 239f)
        if (x in 30..90 && y in 26..76) {
            r = 0.94f
            g = 0.86f
            b = 0.42f
        }
        if (hypot(x - 172.0, y - 62.0) <= 30.0) {
            r = 0.30f
            g = 0.80f
            b = 0.92f
        }
        if (x in 150..152 || y in 140..142) {
            r = 0.98f
            g = 0.98f
            b = 0.98f
        }
        if (x in 24..104 && y in 104..164 && (x / 8 + y / 8) % 2 == 0) {
            r = 0.88f
            g = 0.30f
            b = 0.55f
        }
        Triple(r, g, b)
    }
:::endfold
display("dx", scene.luma().sobel().dx.h)
```

Read it: the rectangle's left edge is red (dark→bright going right, so `dx > 0`)
and its right edge is blue; the disc is warm on its left limb and cool on its
right. `mean = 0.0002` and `σ = 0.052`, with the histogram spiking at zero, is what
a gradient of a mostly-flat image should look like. The disclosure offers the same
data read two more ways — plain `grey` and `viridis` — so you get three readings of
one response image.

`auto-ranged` — non-negative, but the maximum is above 1. Rescaled for display
with the **true range printed**, so a bright pixel is never mistaken for 1.0:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-img-autoranged.png" alt="an output channel named edges holding the scene's edge magnitude, white outlines on black, captioned range 0 to 10.2584, auto-ranged for display; the open disclosure shows grey and viridis readings, a histogram and max 10.2584, mode auto-ranged" wait="1.0" capture="box" open-outputs="true" open-details="true" w="640" h="200" embed=true name="img-autoranged"}
:::static
:::fold the scene: a gradient, a bright rectangle, a disc, two rulings and a checker patch
val scene =
    Img.generateRGB(240, 180) { x, y ->
        var r = 0.10f + 0.30f * (x / 239f)
        var g = 0.12f + 0.22f * (y / 179f)
        var b = 0.34f - 0.20f * (x / 239f)
        if (x in 30..90 && y in 26..76) {
            r = 0.94f
            g = 0.86f
            b = 0.42f
        }
        if (hypot(x - 172.0, y - 62.0) <= 30.0) {
            r = 0.30f
            g = 0.80f
            b = 0.92f
        }
        if (x in 150..152 || y in 140..142) {
            r = 0.98f
            g = 0.98f
            b = 0.98f
        }
        if (x in 24..104 && y in 104..164 && (x / 8 + y / 8) % 2 == 0) {
            r = 0.88f
            g = 0.30f
            b = 0.55f
        }
        Triple(r, g, b)
    }
:::endfold
display("edges", (scene.luma().sobelMagnitude() * 25f).h)
```

And non-finite samples — NaN, ±∞ — are counted, excluded from every statistic, and
painted **magenta**:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-img-non-finite.png" alt="an output channel named ramp holding a 96 by 72 grey ramp with an 8 by 8 magenta block and one magenta pixel, captioned 65 non-finite (magenta); the open disclosure shows grey and viridis readings, a histogram, mean 0.5003 and non-finite=65" wait="1.0" capture="box" open-outputs="true" open-details="true" w="640" h="200" embed=true name="img-non-finite"}
:::static
val ramp =
    Img.generate(96, 72) { x, y ->
        when {
            x in 40..47 && y in 30..37 -> Float.NaN
            x == 70 && y == 20 -> Float.POSITIVE_INFINITY
            else -> (x + y) / 166f
        }
    }
display("ramp", ramp.h)
```

The magenta pixels make missing or invalid values visible, and the count tells you how many
samples need attention.

Four-channel images sit on a checkerboard, so transparent black and opaque black
are different pictures:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-img-rgba.png" alt="an output channel named glow holding an orange disc fading to transparent over a checkerboard, captioned Img, 140x140, rgba; the open disclosure shows the R, G, B and A channels, the last a white radial falloff, with a histogram and statistics" wait="1.0" capture="box" open-outputs="true" open-details="true" w="640" h="200" embed=true name="img-rgba"}
:::static
val w = 140
val h = 140
val data = FloatArray(w * h * 4)
for (y in 0 until h) for (x in 0 until w) {
    val i = (y * w + x) * 4
    data[i] = 0.95f
    data[i + 1] = 0.55f
    data[i + 2] = 0.20f
    data[i + 3] = (1.0 - hypot(x - 70.0, y - 70.0) / 66.0).coerceIn(0.0, 1.0).toFloat()
}
display("glow", Img(w, h, 4, data).h)
```

#### Gradients and pyramids

A `Gradient` is two signed images and a direction, so it shows all of it — `dx`,
`dy`, the magnitude, and the hue-by-direction image the type already knows how to
build:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-gradient.png" alt="an output channel named gradient holding four small images of the scene: dx and dy in the coolwarm map, the magnitude in grey and hue = direction, captioned Gradient, 240x180, max gradient magnitude 0.4103" wait="1.0" capture="box" open-outputs="true" open-details="true" w="640" h="200" embed=true name="gradient"}
:::static
:::fold the scene: a gradient, a bright rectangle, a disc, two rulings and a checker patch
val scene =
    Img.generateRGB(240, 180) { x, y ->
        var r = 0.10f + 0.30f * (x / 239f)
        var g = 0.12f + 0.22f * (y / 179f)
        var b = 0.34f - 0.20f * (x / 239f)
        if (x in 30..90 && y in 26..76) {
            r = 0.94f
            g = 0.86f
            b = 0.42f
        }
        if (hypot(x - 172.0, y - 62.0) <= 30.0) {
            r = 0.30f
            g = 0.80f
            b = 0.92f
        }
        if (x in 150..152 || y in 140..142) {
            r = 0.98f
            g = 0.98f
            b = 0.98f
        }
        if (x in 24..104 && y in 104..164 && (x / 8 + y / 8) % 2 == 0) {
            r = 0.88f
            g = 0.30f
            b = 0.55f
        }
        Triple(r, g, b)
    }
:::endfold
display("gradient", scene.luma().sobel().h)
```

A pyramid is drawn as a **ladder of rungs at true relative scale**, bottom-aligned,
so you can see each level halve in size:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-gaussian-pyramid.png" alt="an output channel named pyramid holding five rungs of the scene, bottom-aligned and halving in size, labelled L0 240x180 down to L4 15x11, captioned GaussianPyramid, 5 levels" wait="1.0" capture="box" open-outputs="true" open-details="true" w="640" h="200" embed=true name="gaussian-pyramid"}
:::static
:::fold the scene: a gradient, a bright rectangle, a disc, two rulings and a checker patch
val scene =
    Img.generateRGB(240, 180) { x, y ->
        var r = 0.10f + 0.30f * (x / 239f)
        var g = 0.12f + 0.22f * (y / 179f)
        var b = 0.34f - 0.20f * (x / 239f)
        if (x in 30..90 && y in 26..76) {
            r = 0.94f
            g = 0.86f
            b = 0.42f
        }
        if (hypot(x - 172.0, y - 62.0) <= 30.0) {
            r = 0.30f
            g = 0.80f
            b = 0.92f
        }
        if (x in 150..152 || y in 140..142) {
            r = 0.98f
            g = 0.98f
            b = 0.98f
        }
        if (x in 24..104 && y in 104..164 && (x / 8 + y / 8) % 2 == 0) {
            r = 0.88f
            g = 0.30f
            b = 0.55f
        }
        Triple(r, g, b)
    }
:::endfold
display("pyramid", scene.gaussianPyramid(5).h)
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-laplacian-pyramid.png" alt="an output channel named bands holding four signed band rungs in the coolwarm map, L0 240x180 down to L3 30x22, and a small rung labelled residual 15x11, captioned LaplacianPyramid, 4 bands, reconstructs to 240x180" wait="1.0" capture="box" open-outputs="true" open-details="true" w="640" h="200" embed=true name="laplacian-pyramid"}
:::static
:::fold the scene: a gradient, a bright rectangle, a disc, two rulings and a checker patch
val scene =
    Img.generateRGB(240, 180) { x, y ->
        var r = 0.10f + 0.30f * (x / 239f)
        var g = 0.12f + 0.22f * (y / 179f)
        var b = 0.34f - 0.20f * (x / 239f)
        if (x in 30..90 && y in 26..76) {
            r = 0.94f
            g = 0.86f
            b = 0.42f
        }
        if (hypot(x - 172.0, y - 62.0) <= 30.0) {
            r = 0.30f
            g = 0.80f
            b = 0.92f
        }
        if (x in 150..152 || y in 140..142) {
            r = 0.98f
            g = 0.98f
            b = 0.98f
        }
        if (x in 24..104 && y in 104..164 && (x / 8 + y / 8) % 2 == 0) {
            r = 0.88f
            g = 0.30f
            b = 0.55f
        }
        Triple(r, g, b)
    }
:::endfold
display("bands", scene.luma().laplacianPyramid(4).h)
```

The Laplacian bands are signed, so they get the diverging treatment, and the one
rung that is *not* a band is labelled `residual`.

#### Detector output

A `List<Corner>` becomes a scatter with detector strength as both radius and
`viridis` colour. A corner list carries no image extent, so the canvas is the
points' own bounding box unioned with the origin — image coordinates start at
`(0, 0)`, and including it keeps the points where they actually sit in the frame.
The caption states the inferred extent:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-corners.png" alt="an output channel named corners holding 13 Harris corners as dots on black, larger and brighter for stronger responses, captioned with the response range and an inferred extent of 157.86x144.81; the open disclosure lists the strongest, led by (148.66, 138.65) and the rectangle's corners" wait="1.0" capture="box" open-outputs="true" open-details="true" w="640" h="200" embed=true name="corners"}
:::static
:::fold the scene: a gradient, a bright rectangle, a disc, two rulings and a checker patch
val scene =
    Img.generateRGB(240, 180) { x, y ->
        var r = 0.10f + 0.30f * (x / 239f)
        var g = 0.12f + 0.22f * (y / 179f)
        var b = 0.34f - 0.20f * (x / 239f)
        if (x in 30..90 && y in 26..76) {
            r = 0.94f
            g = 0.86f
            b = 0.42f
        }
        if (hypot(x - 172.0, y - 62.0) <= 30.0) {
            r = 0.30f
            g = 0.80f
            b = 0.92f
        }
        if (x in 150..152 || y in 140..142) {
            r = 0.98f
            g = 0.98f
            b = 0.98f
        }
        if (x in 24..104 && y in 104..164 && (x / 8 + y / 8) % 2 == 0) {
            r = 0.88f
            g = 0.30f
            b = 0.55f
        }
        Triple(r, g, b)
    }
:::endfold
display("corners", scene.luma().harrisCorners(minDistance = 8, maxCount = 40).h)
```

The strongest corner, `(148.7, 138.7)`, is where the two rulings cross. Next come
`(30.7, 26.7)` and `(89.3, 26.7)`, and further down the list `(30.7, 75.3)` and
`(89.3, 75.3)`: the four corners of the rectangle planted at `x 30…90, y 26…76`.

A `HoughLine` is `(rho, theta)`: an **infinite** line with no extent of its own,
which is why `toFLine` insists on being handed the image dimensions. With no image
in reach the left panel clips each line into the smallest square every peak can
still cross, says which square that was, and points at `linesToFLines` for the
in-place version. The right panel needs no extent at all and is therefore exact:
ρ against θ, sized by votes.

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-hough-lines.png" alt="an output channel named lines holding two panels: the two detected lines, one vertical and one horizontal, clipped into an inferred 211x211 square, and their theta-rho peaks; the caption reads 2 lines, votes 140, no image extent known, and the open disclosure lists both lines" wait="1.0" capture="box" open-outputs="true" open-details="true" w="640" h="200" embed=true name="hough-lines"}
:::static
:::fold the scene: a gradient, a bright rectangle, a disc, two rulings and a checker patch
val scene =
    Img.generateRGB(240, 180) { x, y ->
        var r = 0.10f + 0.30f * (x / 239f)
        var g = 0.12f + 0.22f * (y / 179f)
        var b = 0.34f - 0.20f * (x / 239f)
        if (x in 30..90 && y in 26..76) {
            r = 0.94f
            g = 0.86f
            b = 0.42f
        }
        if (hypot(x - 172.0, y - 62.0) <= 30.0) {
            r = 0.30f
            g = 0.80f
            b = 0.92f
        }
        if (x in 150..152 || y in 140..142) {
            r = 0.98f
            g = 0.98f
            b = 0.98f
        }
        if (x in 24..104 && y in 104..164 && (x / 8 + y / 8) % 2 == 0) {
            r = 0.88f
            g = 0.30f
            b = 0.55f
        }
        Triple(r, g, b)
    }
:::endfold
val edges = scene.luma().canny(0.10, 0.25)
display("lines", houghLines(edges, maxLines = 8, threshold = 40).h)
```

A circle *does* have an extent, so no assumption is needed:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-hough-circles.png" alt="an output channel named circles holding one detected circle drawn as a green ring with its centre, captioned 1 circle, r 30, 98 votes; the open disclosure gives centre (172, 62), r=30" wait="1.0" capture="box" open-outputs="true" open-details="true" w="640" h="200" embed=true name="hough-circles"}
:::static
:::fold the scene: a gradient, a bright rectangle, a disc, two rulings and a checker patch
val scene =
    Img.generateRGB(240, 180) { x, y ->
        var r = 0.10f + 0.30f * (x / 239f)
        var g = 0.12f + 0.22f * (y / 179f)
        var b = 0.34f - 0.20f * (x / 239f)
        if (x in 30..90 && y in 26..76) {
            r = 0.94f
            g = 0.86f
            b = 0.42f
        }
        if (hypot(x - 172.0, y - 62.0) <= 30.0) {
            r = 0.30f
            g = 0.80f
            b = 0.92f
        }
        if (x in 150..152 || y in 140..142) {
            r = 0.98f
            g = 0.98f
            b = 0.98f
        }
        if (x in 24..104 && y in 104..164 && (x / 8 + y / 8) % 2 == 0) {
            r = 0.88f
            g = 0.30f
            b = 0.55f
        }
        Triple(r, g, b)
    }
:::endfold
val edges = scene.luma().canny(0.10, 0.25)
display("circles", houghCircles(edges, minRadius = 20, maxRadius = 40, maxCircles = 4).h)
```

A `FlowField` shows one arrow per converged track, coloured by direction; grey crosses mark tracks
that failed. Displacements are drawn at their pixel scale unless the median motion is too small to
see. In that case the view enlarges them and reports the factor:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-flow-field.png" alt="an output channel named flow holding an optical-flow quiver, arrows coloured by direction around the disc and across the checker patch, captioned FlowField, 60 of 61 tracked, median displacement 4.27 px, arrows drawn at twice their length" wait="1.0" capture="box" open-outputs="true" open-details="true" w="640" h="200" embed=true name="flow-field"}
:::static
:::fold the scene: a gradient, a bright rectangle, a disc, two rulings and a checker patch
val scene =
    Img.generateRGB(240, 180) { x, y ->
        var r = 0.10f + 0.30f * (x / 239f)
        var g = 0.12f + 0.22f * (y / 179f)
        var b = 0.34f - 0.20f * (x / 239f)
        if (x in 30..90 && y in 26..76) {
            r = 0.94f
            g = 0.86f
            b = 0.42f
        }
        if (hypot(x - 172.0, y - 62.0) <= 30.0) {
            r = 0.30f
            g = 0.80f
            b = 0.92f
        }
        if (x in 150..152 || y in 140..142) {
            r = 0.98f
            g = 0.98f
            b = 0.98f
        }
        if (x in 24..104 && y in 104..164 && (x / 8 + y / 8) % 2 == 0) {
            r = 0.88f
            g = 0.30f
            b = 0.55f
        }
        Triple(r, g, b)
    }
:::endfold
val before = scene.luma()
val after = scene.rotate(0.06).luma()
val seeds = before.goodFeaturesToTrack(maxCount = 90, minDistance = 9)
display("flow", opticalFlowLK(before, after, seeds.map { it.toVec2() }, levels = 3).h)
```

The frames here differ by a 0.06 rad rotation about the centre, and that is exactly
what the arrows trace: little motion near the middle, tangential motion at the
edges, the hue rotating smoothly with the direction.

Finally, a `ComponentLabelling` shows the label map under a golden-ratio hue
rotation — adjacent label ids get unrelated colours, which is what makes two
touching blobs distinguishable at thumbnail size — with the per-blob areas and
centroids behind the disclosure:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-components.png" alt="an output channel named blobs holding a label map of the thresholded scene, the rectangle, disc, rulings and small blobs each in their own hue, captioned 7 components; the open disclosure lists each component's area, bounding box and centroid" wait="1.0" capture="box" open-outputs="true" open-details="true" w="640" h="200" embed=true name="components"}
:::static
:::fold the scene: a gradient, a bright rectangle, a disc, two rulings and a checker patch
val scene =
    Img.generateRGB(240, 180) { x, y ->
        var r = 0.10f + 0.30f * (x / 239f)
        var g = 0.12f + 0.22f * (y / 179f)
        var b = 0.34f - 0.20f * (x / 239f)
        if (x in 30..90 && y in 26..76) {
            r = 0.94f
            g = 0.86f
            b = 0.42f
        }
        if (hypot(x - 172.0, y - 62.0) <= 30.0) {
            r = 0.30f
            g = 0.80f
            b = 0.92f
        }
        if (x in 150..152 || y in 140..142) {
            r = 0.98f
            g = 0.98f
            b = 0.98f
        }
        if (x in 24..104 && y in 104..164 && (x / 8 + y / 8) % 2 == 0) {
            r = 0.88f
            g = 0.30f
            b = 0.55f
        }
        Triple(r, g, b)
    }
:::endfold
display("blobs", scene.luma().gaussianBlur(1.2).thresholdOtsu().connectedComponents().h)
```

A plain `List<Img>` becomes a filmstrip, which is the shape a frame sequence or a
parameter sweep already has:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-filmstrip.png" alt="an output channel named sweep holding a filmstrip of five copies of the scene, numbered 0 to 4, each more blurred than the last, captioned List<Img>, 5 images, 240x180" wait="1.0" capture="box" open-outputs="true" open-details="true" w="640" h="200" embed=true name="filmstrip"}
:::static
:::fold the scene: a gradient, a bright rectangle, a disc, two rulings and a checker patch
val scene =
    Img.generateRGB(240, 180) { x, y ->
        var r = 0.10f + 0.30f * (x / 239f)
        var g = 0.12f + 0.22f * (y / 179f)
        var b = 0.34f - 0.20f * (x / 239f)
        if (x in 30..90 && y in 26..76) {
            r = 0.94f
            g = 0.86f
            b = 0.42f
        }
        if (hypot(x - 172.0, y - 62.0) <= 30.0) {
            r = 0.30f
            g = 0.80f
            b = 0.92f
        }
        if (x in 150..152 || y in 140..142) {
            r = 0.98f
            g = 0.98f
            b = 0.98f
        }
        if (x in 24..104 && y in 104..164 && (x / 8 + y / 8) % 2 == 0) {
            r = 0.88f
            g = 0.30f
            b = 0.55f
        }
        Triple(r, g, b)
    }
:::endfold
display("sweep", (0 until 5).map { i -> scene.gaussianBlur(0.001 + i * 1.6) }.h)
```

#### A whole pipeline in one box

Each figure above is one value in its own box. Several values can share one output channel: here
four stages of a pipeline sit in two rows of two, with `.h` doing all the work.

<!--
FIELD_TEST
id: docs.visualizers.imaging-panels
runner: backdoor-box
tags: [docs, visualizers, imaging, cv]
timeoutSec: 90
waitSec: 1.5
# Measured, not guessed: the captured output pane sizes itself to its CONTENT, not to the
# box frame — setting w/h here moved the box but not the pane. `showRow` lays the panels out
# with `:::row`, which is a grid of equal-width columns (grid-auto-flow:column, 1fr) and
# never wraps, so the wrap-collapse the hand-rolled flex row had to avoid cannot happen here.
# The columns share the width, so the four panels go in two rows of two: one row of four
# was too wide to read at the docs column width.
w: 760
h: 700
expect:
  outputContains:
    - "imaging visualizers ready"
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-imaging-panels.png" alt="four imaging panels in two rows of two in one output channel: the RGB scene, captioned 180x132, rgb, range 0.1 to 0.98; its signed Sobel response in the coolwarm map, range -0.4083 to 0.4089; a GaussianPyramid of four rungs from 180x132 down to 22x16; and a List of 9 Corners as coloured dots on black, with an inferred extent of 118.23 by 106.17" wait="1.5" capture="box" open-outputs="true" padding="8" w="760" h="700" embed=true name="imaging-panels"}
:::static
val scene =
    Img.generateRGB(180, 132) { x, y ->
        var r = 0.10f + 0.30f * (x / 179f)
        var g = 0.12f + 0.22f * (y / 131f)
        var b = 0.34f - 0.20f * (x / 179f)
        if (x in 24..68 && y in 20..56) {
            r = 0.94f
            g = 0.86f
            b = 0.42f
        }
        if (hypot(x - 128.0, y - 46.0) <= 22.0) {
            r = 0.30f
            g = 0.80f
            b = 0.92f
        }
        if (x in 112..113 || y in 104..105) {
            r = 0.98f
            g = 0.98f
            b = 0.98f
        }
        Triple(r, g, b)
    }
val gray = scene.luma()

// Four stages of one pipeline, four different value types, one `.h` each, laid out as
// two rows of two in a single output channel.
val panels = [
    scene.h, // direct mode, 3 channels
    gray.sobel().dx.h, // signed -> coolwarm diverging
    gray.gaussianPyramid(4).h, // rungs at true relative scale
    gray.harrisCorners(minDistance = 6, maxCount = 20).h, // scatter, strength-coded
]
markdown("panels", FieldMarkdown.row(panels.take(2)) + "\n\n" + FieldMarkdown.row(panels.drop(2)))

println("imaging visualizers ready")
```

Each value ends in `.h`. Field chooses a view suited to it, whether it is colour data, a signed
response, a pyramid or a list of detections.

!!! tip "Open the demo document"
    The [imaging_visualizers_demo](agent_transcripts.md#imaging_visualizers_demo)
    starting point has one box per visualizer on this page. Open it from the
    welcome screen, run the boxes and look at each one's output area. Each box
    ends with one imaging value, and Field draws it; no `display(...)` call is
    needed. Then change a sigma or a threshold and re-run a box.

Next, let's put visualizers beside running code, display larger results under a box, and add
controls you can move while the code runs.

## Inline editor visualizers

These draw next to the line of code that produced the value. The core pattern is:

```diffstatic {data-lang=kotlin}
:::static
val m = __m("some-marker")
m.histogram(0.42)
```

The marker keeps the values it needs and draws the result beside that line in the editor.

### Markers: `__m(...)` { #markers }

`__m("name")` gives you the box's *marker* called `name`: a small named store that belongs to the
box. Field makes it the first time the code asks for it and hands back the same one on every later
run and every frame. A visualizer keeps its values there (the last 120 values of a histogram, say),
which is how it fills up across frames. A marker lives in memory only and is not saved
with the document.

Everything a marker draws goes into the editor beside its own line of code, and the code itself
does not move:

- a [histogram, a history or a one-line summary](#histogram-history-and-summary-stats) of the
  values it has seen;
- a [piano roll](#piano-rolls-in-the-editor) of the notes coming up;
- a line over, or a box around, the note of a [pattern](#patterns-played-out-in-their-own-text)
  that is sounding;
- [glyphs above characters](#glyphs-above-a-string-bop) of a string of your own (`bop`);
- a [sparkline](#sparklines) of recent values after the end of the line.

[Which lines ran](#which-lines-ran) colours the line numbers too, but needs no marker.

The editor will write one for you. Press ++cmd+shift+period++, or ++f1++ and **Insert Stack
Mark**, and Field inserts `__m("…")` at the cursor with a fresh, unique id, such as
`__m("Zq3kH0B-a7")`. The editor draws that text as a single rune, ᛟ, and the cursor steps over it
as one character. So an example on this site that reads `__m("histogram").histogram(value)` looks
like `ᛟ.histogram(value)` in the editor.

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" clip-selector=".afield-palette-shell" screenshot="assets/insert-stack-mark.png" alt="Insert stack mark command" padding="6" wait="0" timeout="90" embed=true hidden=true name="insert-stack-mark"}
ui.openEditor(id)
ui.pause(700)
ui.waitForSelector(".monaco-editor", 15000.0)
ui.clickSelector(".monaco-editor")
ui.pause(300)
ui.press("F1")
ui.waitForSelector(".afield-palette-shell", 8000.0)
ui.pause(400)
ui.type("stack")
ui.pause(1200)
```

The id is unique so that each marker tracks one place in your code. Two calls with the same name
share one store and mix their values. And because no other text in the box matches the id, Field
can find that line again by its text alone, even when nothing in the box is running; that is how a
[`flipbox`](running_code.md#flipbox-a-block-with-a-checkbox) redraws its checkbox when you click
it.

A name you type yourself works the same way, as long as no other marker in the box uses it. The
examples on this site use readable names such as `"histogram"` and `"trail"`. The editor draws a
name as a rune when it uses only letters, digits, `+`, `/` and `-`.

### Histogram, history, and summary stats

Histograms answer “what values have I seen?”, history answers “how did the value move?”, and stats gives you a one-line summary. Each one hangs off a [marker](#markers).

The live examples below are all `loop { }` bodies, which is Field's frame loop: the body runs, then
the frame advances, once per Runloop tick. What that tick is, and what stops one of these, is
[Frames and the animation loop](animation_time_model.md).

<!--
FIELD_TEST
id: docs.visualizers.inline-metrics
runner: backdoor-box
tags: [docs, visualizers, inline, histogram, history, stats]
timeoutSec: 120
waitSec: 2.0
expect:
  outputContains:
    - "inline metrics ready"
  eventKinds:
    - output
  screenshot:
    kind: editor
    padding: 10
-->
```diffstatic_runner {data-lang=kotlin video="assets/visualizers-inline-metrics.mp4" wait="1.0" capture="editor" outputs="inline" padding="10" execution="launch" duration="3" fps="12" timeout="120" embed=true name="inline-metrics"}
:::static
var tick = 0.0
var visualizerFrame = 0

println("inline metrics ready")

loop {
    tick += 0.4
    visualizerFrame += 1

    if (visualizerFrame % 2 == 0) {
        val value = sin(tick * 0.22) * 0.7 + cos(tick * 0.11) * 0.2 + tick * 0.01

        __m("histogram").histogram(value, dur = 120)
        __m("trail").history(value, dur = 48)
        __m("summary").stats(value, dur = 48)
    }
    frame()
}
```

Those three calls all share the same basic idea:

- `ᛟ.histogram(value)` keeps a rolling distribution.
- `ᛟ.history(value)` keeps a rolling time series.
- `ᛟ.stats(value)` gives a compact summary panel.

Here ᛟ is the [marker](#markers) rune the editor draws over `__m("…")`.

When you ask AI4 about your code, it receives a description of each panel from the values that
built it. A histogram comes through as its bins, range, fullest bin, median and skew, for example
`histogram: 100 samples in 8 bins, range 2.84e-04..1, mode 2.84e-04..0.125 (27), median 0.456,
roughly symmetric`. A history provides its latest value, range and trend. The `stats` marker provides the mean,
standard deviation, median and range. A `pianoRoll` marker does the same with its notes, pitch range and what sounds now
([AI4 tools](ai4_tools.md)).

These functions are **passthroughs**. They return the value they were given, so you can drop them into a chain when you want to inspect the value flowing through a wire without changing the computation:

```diffstatic {data-lang=kotlin}
:::static
val filtered = __m("cutoff").history(rawCutoff)
```

They make handy little scopes for seeing a value as it passes through your code.

If you want a **live** feed rather than a one-shot summary, write a loop and **launch** the box:

<!--
FIELD_TEST
id: docs.visualizers.inline-live-history
runner: backdoor-box
tags: [docs, visualizers, inline, history, live]
timeoutSec: 120
execution: launch
waitSec: 5.0
expect:
  screenshot:
    kind: editor
    padding: 10
-->
```diffstatic_runner {data-lang=kotlin video="assets/visualizers-inline-live-history.mp4" wait="2.0" capture="editor" outputs="inline" padding="10" execution="launch" duration="3" fps="12" timeout="120" embed=true name="inline-live-history"}
:::static
println("live history launched")

var phase = 0.0
var visualizerFrame = 0

loop {
    visualizerFrame += 1
    if (visualizerFrame % 2 == 0) {
        val y = sin(phase * 0.8) + 0.2 * sin(phase * 7.0)
        __m("live").history(y, dur = 120)
    }
    phase += 0.07
    frame()
}
```

The same loop is shorter written against the box's `time` instead of a phase it advances itself:

```diffstatic {data-lang=kotlin}
:::static
loop {
    val t = time
    val y = sin(t * 0.8) + 0.2 * sin(t * 7.0)
    __m("live").history(y, dur = 120)
    frame()
}
```

Run either as a launch, not a plain execute.

The chart follows its line of code, even as you edit the box around a running loop. Add lines above the call, or a comment that mentions `history`, and the chart
keeps appearing under the call rather than under the first line that reads `history`. The same goes
for calls below a [`//%-` fragment break](running_code.md#the-fragment-break), and for `histogram`,
`stats`, `distribution` and `pianoRoll`. Finding the line costs next to nothing: a whole `history()`
call takes under a microsecond, so it can sit in an inner loop that runs hundreds of times a frame.
With box code instrumentation [turned off](running_code.md#keeping-a-long-run-going-or-turning-interruption-off), charts find their line by searching the box's text
instead, which is slower and can land on a comment that mentions the call.

### A random variable, settling

`ᛟ.distribution(d)` is the same kind of passthrough for a random variable from
[Distributions](distributions.md): each call draws another batch of `d` and draws its histogram
under its exact probabilities or density, with the running mean settling inside its standard-error
band. Launch it in a `loop { }`:

```diffstatic {data-lang=kotlin}
:::static
import afield.math.distribution.*

val twoDice = die(6) + die(6)
loop {
    __m("two dice").distribution(twoDice, exact = 7.0)
    frame()
}
```

### Piano rolls in the editor

The piano-roll visualizer shows scheduled notes. Like the scalar views above, it hangs off a
[marker](#markers).

<!--
FIELD_TEST
id: docs.visualizers.inline-pianoroll
runner: backdoor-box
tags: [docs, visualizers, inline, synth, pianoroll]
timeoutSec: 120
execution: launch
waitSec: 5.0
expect:
  # The box's println lands on process stdout, not on a collectable "output" event,
  # and the pianoRoll() visualizer draws to the editor rather than emitting output
  # events — so neither outputContains (which scans events) nor eventKinds:[output]
  # can see it. The editor screenshot is the reliable signal the visualizer rendered.
  allowMissingOutput: true
  screenshot:
    kind: editor
    padding: 10
-->
```diffstatic_runner {data-lang=kotlin video="assets/visualizers-inline-pianoroll.mp4" wait="2.0" capture="editor" outputs="inline" padding="10" execution="launch" duration="3" fps="12" timeout="120" embed=true name="inline-pianoroll"}
:::static
val arp = noteProcess {
    val chord = [48, 55, 60, 64]
    var step = 0
    while (true) {
        note(
            pitch = chord[step % chord.size],
            duration = 0.18,
            velocity = 0.85,
            label = "n$step",
        )
        rest(0.25)
        step++
    }
}

println("inline piano roll launched")

var playhead = 0.0
var visualizerFrame = 0

loop {
    visualizerFrame += 1
    if (visualizerFrame % 2 == 0) {
        __m("arp").pianoRoll(arp.at(playhead))
    }
    playhead += 0.35
    frame()
}
```

Use it for sequencers, generative rhythm systems, or anything where you want to see future note structure without leaving the code.

### Patterns, played out in their own text

Watch the notes of a [pattern](reference/patterns.md) light up in your code as it plays. Each
note knows which characters of the mini-notation string it came from. Use a [marker](#markers)
inside `respond` with either of these visualizers.

- `patOverline(event)` draws a line above the note that is sounding. The line fills from left to
  right over the note's length, and the last few notes stay behind it as fainter lines, so you can
  see where the pattern has just been.
- `patHighlight(event)` puts a box around the note.

Both take a `color`, and they combine on the same marker. Here the drums get the overline alone and
the melody gets both, in magenta:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-pat-overline.png" alt="two patterns in the editor: a blue line fills above the drum step that is playing, with fainter lines over the steps just played; the melody's current note is boxed in magenta under its own magenta line" wait="2.2" capture="editor" outputs="inline" padding="10" execution="launch" timeout="120" embed=true name="pat-overline"}
:::static
pat("bd [hh hh] sd <cp [cp cp]>").respond(cps = 0.5) { event ->
    __m("drums").patOverline(event)
} + pat("c e g <b [a f]>").respond(cps = 0.5) { event ->
    __m("melody").patOverline(event, color = "#f0a")
    __m("melody").patHighlight(event, color = "#f0a")
}
```

`patOverline(event, trail = 0)` draws only the note that is playing. Give two calls on one marker
different `key`s and each keeps its own line and trail. `clearPatOverline()` takes the lines down.

### Glyphs above a string: `bop`

`bop` marks characters of a string of your own. Write `__m("name").bop("…")` with the string
directly after the marker, keep what it returns, and call `bop(i)` on it to put a small glyph above
character `i`. The text stays where it is. Here a step string shows the step that is playing in
blue, with a hollow pink glyph parked on the first step:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-bop-steps.png" alt="a step string in the editor with a hollow pink circle above its first x and a filled blue circle above the step that is playing" wait="2.0" capture="editor" outputs="inline" padding="10" execution="launch" timeout="120" embed=true name="bop-steps"}
:::static
val steps = __m("steps").bop("x . x x . x . .")
var step = 0
loop {
    steps.clear()
    steps.bop(0, color = "#f0a", filled = false)
    steps.bop((step % 8) * 2, color = "#0af")
    step++
    for (i in 0 until 20) frame()
}
```

Each index keeps its glyph until you clear it: `steps.clear(i)` removes one, and `steps.clear()`
removes them all. `steps()` gives back the string itself.

### Sparklines

`__m("name").sparkline(value)` keeps the last 40 values it is given and draws them as a small line
chart after the end of its line of code, with the latest value beside it. The code does not move.
Pass `style = SparkStyle.BARS` for a bar per value, `size` for how many values to keep, and `min`
and `max` to fix the range instead of following the values:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-sparklines.png" alt="the editor with a line chart of a wobbling sine after one line of code, ending in its latest value, and bars between 0 and 1 after another" wait="5.0" capture="editor" outputs="inline" padding="10" execution="launch" timeout="120" embed=true name="sparklines"}
:::static
var t = 0.0
loop {
    __m("wave").sparkline(sin(t) + 0.3 * sin(3.1 * t))
    val level = abs(sin(0.7 * t))
    __m("level").sparkline(level, style = SparkStyle.BARS, min = 0, max = 1)
    t += 0.1
    frame()
}
```

A sparkline is also just text. `sparkline(values)` returns a string that draws as bars wherever Field
shows text, in printed output as much as in the editor; `sparkline(values, SparkStyle.LINE)` draws a
line through the values instead:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-sparkline-text.png" alt="printed output under a box: a row of bars of the digits of pi, and below it a line tracing two periods of a sine" wait="1.0" capture="editor" outputs="inline" padding="10" timeout="120" embed=true name="sparkline-text"}
:::static
println(sparkline([3, 1, 4, 1, 5, 9, 2, 6, 5, 3, 5, 8, 9, 7, 9]))
println(sparkline((0 until 40).map { sin(it * 0.3) }, SparkStyle.LINE))
```

Each value takes half a character, so 40 values fit in 20 columns. The glyphs come from a small font
of Field's own that is part of its Iosevka; text copied out of Field shows them as empty boxes.

Field draws its own numbers this way too: each frame lane in the [profiler](profiling_timeline.md#complete-frames-and-named-scopes)
has a spark of its frame times, the runtime details on the welcome page show the run loop's recent
interval and work times, and an AI4 chat round shows how long each tool call took. When a box
prints a sparkline, AI4 reads it as its shape and trend, such as
`[sparkline: 40 bars, shape 0 1 2 3 4 5 6 7 8 9, rising, latest 1 of its range]`, since a model
cannot see the glyphs; a marker's sparkline also reaches AI4 as a line with its latest value and
range ([AI4 tools](ai4_tools.md)).

### Which lines ran

Live line heat colours the editor's line numbers by how often each line of the box ran. It needs no
marker and no change to your code. Press ++f1++ in the editor and choose **Toggle Live Line Heat**,
then run the box. The same command turns it off, and Field remembers the setting the next time you
open the editor.

Line heat starts counting on the box’s next run. For code that is already launched, stop the
box and launch it again.

This box launches a `loop { }` that calls a small function forty times a frame:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-line-heat.png" alt="the editor with a launched box, its line numbers coloured: red on the two lines of the fold function and on the for loop that calls it forty times a frame, amber on the lines that run once a frame, dark green on laps += 1, which runs once every hundred frames, and dark blue on the two var lines that ran once when the box started" capture="editor" outputs="inline" execution="launch" line-heat=true wait="1.5" padding="10" timeout="120" embed=true name="line-heat"}
:::static
fun fold(x: Double): Double {
    if (x < 1.0) return x
    return x - 1.0
}

var phase = 0.0
var laps = 0

loop {
    var sum = 0.0
    for (i in 0 until 40) {
        val v = fold(phase + i * 0.02)
        if (v > 0.5) sum += v
    }
    phase = fold(phase + 0.01)
    if (phase < 0.01) {
        laps += 1
    }
    frame()
}
```

The colours run from blue through green and orange to red, and are scaled against the hottest line
in the box: here the function and the `for` loop that calls it are red, and the lines that run once
a frame are amber. `laps += 1`, which runs once every hundred frames, is green. A line that stops
running cools through the same colours and disappears a few seconds later, which is happening to
the two `var` lines in the figure: they ran once, when the box started. A line that never ran is
not coloured at all, and neither is a line with nothing to run, such as a blank line or most closing
braces.

Hover over a coloured line to read its count: how many times execution reached that line since line
heat started watching the box. The count carries on across runs. It starts again when you edit the box,
which also clears the colours, or when you select another box and come back. Line heat follows the
box open in the editor, so selecting another box moves it there, from that box's next run.

The counts reach the editor between Runloop ticks. A box that animates, such as a `loop { }`,
updates as it runs. A single long loop that never calls `frame()` shows its heat when it finishes.

Line heat shares the line-number column with **Toggle History Edit Churn Heatmap**. With both on,
churn's colour is drawn over the heat, so turn churn off while you watch which lines run.

!!! note "Line heat slows the box it watches"
    Counting every line has a cost. Only the box open in the editor is counted, and only while line
    heat is on: a tight arithmetic loop ran about one and a half times slower in Field's own tests.
    Turn line heat off, and run the box again, before you time it.

Line heat works on a shader too. Open a box's `fragment` or `compute` property, and each line shows how many times a frame
reached it: [Which lines of a shader ran](field_probes.md#which-lines-ran).

Live line heat counts executions. To measure the time taken by each line, use the profiler’s box
gutter heatmap, described in
[Classes, methods, and box lines](profiling_timeline.md#classes-methods-and-box-lines); for the time
each function of a box takes, [measure the box's functions](profiling_timeline.md#time-spent-in-each-function-of-a-box).
Line heat needs box code instrumentation, which is on unless you have
[turned it off](running_code.md#keeping-a-long-run-going-or-turning-interruption-off).

## Display channels: the big canvas under the box

Inline visuals sit beside one line of code. `display(...)` has the whole area under the box.

Anything you pass to `display("channel", thing)` becomes HTML in a named output area. That HTML can be handwritten, auto-generated, interactive, or even an embedded browser/inspector.

### Raw HTML, pretty HTML, and heavy HTML

- `display("channel", "<div>...</div>")` is the raw escape hatch.
- `.h` turns a value into a lightweight pretty HTML view.
- `.h2` turns a heavier structure into a paged browser / explorer.

<!--
FIELD_TEST
id: docs.visualizers.display-html
runner: backdoor-box
tags: [docs, visualizers, display, html, h, h2]
timeoutSec: 45
waitSec: 2.5
expect:
  outputContains:
    - "display helpers ready"
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-display-html.png" alt="three output channels stacked in one box. 'hello' holds a small blue-bordered card reading 'display(...) can show any HTML you like.'; 'pretty' holds a syntax-coloured dump of a four-entry map with tempo 122, mode mixolydian, active true and notes [C, E, G, Bb]; 'heavy' holds a LinkedHashMap of 18 rows rendered as a scrollable two-column table of key against value, its rows named row-0 upward and every value a Map of size 10" wait="4.0" capture="box" open-outputs="true" embed=true name="display-html"}
:::static
val tiny = linkedMapOf(
    "tempo" to 122,
    "mode" to "mixolydian",
    "active" to true,
    "notes" to ["C", "E", "G", "Bb"],
)

val big =
    (0 until 18).associate { row ->
        "row-$row" to
            (0 until 10).associate { col ->
                "c$col" to row * col
            }
    }

display(
    "hello",
    "<div style=\"padding:18px;background:#101820;color:#f2aa4c;border:1px solid #2d4a5d\">" +
        "<b>display(...)</b> can show any HTML you like." +
        "</div>",
)
display("pretty", tiny.h)
display("heavy", big.h2)

println("display helpers ready")
```

Use `.h` for a compact view, and `.h2` when you want to browse a larger map, list, array or buffer.
Both work with your own data classes as well as Field's types.

`.h2` on a plain object gives you its properties as a scrollable table: one row per property, with its declared type and its value. Above the table sit `outliner` and `columns` links, which open the same value in the full tree and column browsers. There is nothing to register; it reflects. If a property's getter throws, the row is still there, marked, with the exception text in its value cell.

Four things are special-cased, because their fields are not where the interesting content is. A `Box` shows its name, frame, code size, run state, its whole property bag, and a table of its `parents`, `children`, `nested` and `nestedIn` edges. An `Fn` shows a sampled table of `x` and `f(x)` across its domain, because a function is its values and its one substantive field is a private closure. An `FLine` shows its node table: instruction kind, control-point count and endpoint per row. An exception shows its message, its cause chain and its stack.

Some values `.h2` hands straight back to `.h`, because the compact rendering already *is* the value: numbers, strings, enums, a `Pair`, a vector, a matrix (which `.h` draws as a heatmap), and a `Quantity`, whose whole point is a number next to a unit.

To see all of it at once, press ++cmd+t++, insert the `h2-explorer-examples` [template](templates.md#templates-that-come-with-field) and run its boxes top to bottom.

### Tables and heat maps

Build a `Table` from named columns and pass it straight to `display`. `heat` colours numeric
cells while keeping their values visible:

```diffstatic {data-lang=kotlin}
:::static
val readings = table(
    "site" to listOf("north", "south", "west"),
    "morning" to listOf(0.2, 0.8, 0.5),
    "evening" to listOf(0.7, 0.3, 0.4),
).heat("morning", "evening", by = HeatScope.TABLE)

display("readings", readings)
```

`HeatScope.TABLE` uses one range across the heated cells, so equal values have equal colours.
`HeatScope.COLUMN` (the default) gives each column its own range, useful for different units;
`HeatScope.ROW` compares the heated values within each row. Omit the column names to heat every
numeric column. Text, nulls and non-finite numbers remain unfilled.

The default colormap is `"viridis"`; choose another with `colormap = "magma"`, for example.
For signed values, `colormap = "cyanorange", center = 0.0` makes the range symmetric around
zero. Heat can be applied more than once to give different columns different maps or scopes.

Tables can also be assembled row by row with `Table(listOf("site", "reading")).row("north", 0.2)`.
Use `.format` to change a column's displayed text, `.color`, `.role` or `.roleBy` for text colours,
and `.expect` to highlight values that fail a check. Formatting functions return trusted HTML;
escape text from outside sources. By default, a table shows at most 64 rows. See the
[table API](reference/visualization.md#tables-kt) and the
[Eigendrum example](eigendrum.md) for more.

### Plots and charts

For named series with axes, a legend and hover, `showSignals` makes and displays a Plotly plot:

```diffstatic {data-lang=kotlin}
:::static
val samples = (0..100).map { it / 10.0 }
showSignals(
    "sine" to samples.map { sin(it) },
    "cosine" to samples.map { cos(it) },
    x = samples,
    title = "two signals",
    xTitle = "time",
    channel = "plot",
)
```

It displays the plot itself. `linePlot`, `scatter` and `violin` instead return a plot to pass to
`display`; `showSpectrogram` plots audio with time and frequency axes. See
[Looking at Data](tour_data.md#plot-it) and the [Plotly helpers](reference/visualization.md#plotly-kt).

For plots made from FLine geometry, use `Chart` or `showChart`: add lines, points,
bars and bands, pick a mark, or show which values fall outside an expected range. The
[Charts as FLines](chart.md) guide compares the two plotters. For a function's *proven* bounds and
the search that found them, see [`showIntervals`](fn_intervals.md#seeing-the-proof).

### A matrix as an image

`showHeatmap` draws a rectangular matrix as pixels. This is different from `Table.heat`, which
keeps the numbers and labels visible in cells:

```diffstatic {data-lang=kotlin}
:::static
val grid =
    Array(24) { row ->
        DoubleArray(32) { col -> sin(col * 0.25) * cos(row * 0.3) }
    }
showHeatmap(grid, channel = "field", colormap = "coolwarm", width = 480, smooth = false)
```

By default the colour range follows the data and row zero is at the bottom. Set `vmin` and `vmax`
to give several images the same scale, `flipY = false` to put row zero at the top, or
`transpose = true` for data stored column first. `smooth = false` preserves the individual cells.
`showHeatmap` displays and returns PNG bytes; `heatmapImage` returns the raster without displaying
it. See the [heatmap API](reference/visualization.md#heatmap-kt) and a
[Gaussian-process example](gaussian_processes.md).

### Painting into a live buffer

Paint into the memory that a simulation, a delay line or a GPU buffer is using and you can
change the course of the running program. A `BufferCanvas` is a view over a `FloatArray`,
`FloatBuffer` or `ByteBuffer`. It edits the original memory so the program’s next step sees the
new values. It has some familiar painting tools: `paint` and `stroke` with a round brush, `fill`, `copy` and `paste` (the
clipboard is an [`Img`](reference/imaging.md)), `clone`, `blur`, `motionBlur` and `smudge`.
`bufferCanvas(array, width = 160)` lays the elements out in rows. `channels`, `offset` and
`rowStride` describe an interleaved or padded layout, and `wrapX`/`wrapY` make edits that cross
an edge continue on the far side, as a ring buffer or a wrapping simulation needs.

Showing the canvas draws one element as one pixel (`zoom` gives whole-number magnification only)
through an explicit `map`. The default, `ValueMap.Raw`, shows `0…1` as black to white and does
not hide anything outside that range: values below zero are drawn blue, values above one red, and
NaN or infinities magenta, and the caption counts each. To see numbers that live elsewhere, choose
the range yourself with `ValueMap.Linear(lo, hi)` or `ValueMap.Signed(m)`. The caption always
names the map in use.

Here a Gray-Scott reaction-diffusion simulation runs on two arrays. The canvas over `v` edits
the state between steps: a stroke into empty space, a cloned patch, a blurred square, a motion-blurred band
and a filled column. The reaction grows each edit into pattern:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-buffer-paint.png" alt="six square greyscale frames of a Gray-Scott simulation, each captioned with the step and the edit just made. A thin painted V-shaped stroke and a small seed ring; the stroke grown into a band and a cloned ring at the lower left; the centre square blurred into a soft-edged block; the lower band smeared sideways by a motion blur; a black column filled through the labyrinth; and the final state, labyrinth everywhere except where the fill was" wait="1.0" capture="box" open-outputs="true" w="1100" h="200" embed=true name="buffer-paint"}
:::static
val n = 160
val u = FloatArray(n * n) { 1f }
val v = FloatArray(n * n)
val un = FloatArray(n * n)
val vn = FloatArray(n * n)

// A view onto v itself: edits below change the simulation's state, not a copy of it.
val canvas = bufferCanvas(v, width = n, wrapX = true, wrapY = true)
canvas.map = ValueMap.Linear(0.0, 0.5) // v stays within about 0..0.45
canvas.paint(80.0, 80.0, radius = 6.0, value = 0.5f, hardness = 1.0)

fun step(feed: Float = 0.037f, kill: Float = 0.06f) {
    for (y in 0 until n) for (x in 0 until n) {
        val i = y * n + x
        val l = (x + n - 1) % n + y * n
        val r = (x + 1) % n + y * n
        val t = x + ((y + n - 1) % n) * n
        val b = x + ((y + 1) % n) * n
        val uvv = u[i] * v[i] * v[i]
        un[i] = u[i] + 0.2f * (u[l] + u[r] + u[t] + u[b] - 4 * u[i]) - uvv + feed * (1 - u[i])
        vn[i] = v[i] + 0.1f * (v[l] + v[r] + v[t] + v[b] - 4 * v[i]) + uvv - (feed + kill) * v[i]
    }
    un.copyInto(u)
    vn.copyInto(v)
}

val edits = mapOf(
    150 to
        ("stroke" to
            {
                canvas.stroke([15.0 to 20.0, 60.0 to 35.0, 140.0 to 18.0], radius = 3.0, value = floatArrayOf(0.5f))
            }),
    500 to ("clone" to { canvas.clone(CellRect(60, 60, 40, 40), 8, 112) }),
    850 to ("blur" to { canvas.blur(CellRect(60, 60, 40, 40), sigma = 4.0) }),
    1200 to ("motion blur" to { canvas.motionBlur(CellRect(0, 105, n, 50), length = 31) }),
    1550 to ("fill" to { canvas.fill(CellRect(104, 30, 12, 120), 0f) }),
)

// After each edit, keep a snapshot, viewed through a canvas of its own.
val shots = mutableListOf<String>()
fun keep(label: String) {
    val snapshot = bufferCanvas(v.copyOf(), width = n)
    snapshot.map = canvas.map
    shots += "<figure style='margin:0'><figcaption>$label</figcaption>" + snapshot.toHTML() + "</figure>"
}

for (s in 1..2400) {
    step()
    edits[s]?.let { (what, edit) ->
        edit()
        keep("step $s: $what")
    }
}
keep("step 2400")

display(
    "edits",
    "<div style='display:grid;grid-template-columns:repeat(3,auto);gap:8px'>" + shots.joinToString("") + "</div>",
)
```

Try looking at a delay line as a picture. Arrange its samples in rows of 210 to draw it, and
view it as one long wrapping row to edit it along time. Pasting
the first pluck later in the ring adds a fourth, and a 61-sample motion blur over the second is a
moving-average low-pass, which more than halves that pluck's RMS level:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-buffer-paint-ring.png" alt="a delay line drawn as rows of 210 samples on a grey zero, three decaying plucks as bands of light and dark stripes, the second visibly softer after a motion blur and a fourth, fainter pluck pasted after the third; the caption names the signed map; below it the RMS of the blurred and pasted regions before and after" wait="1.0" capture="box" open-outputs="true" w="900" h="200" embed=true name="buffer-paint-ring"}
:::static
val rate = 44100
val ring = FloatArray(rate / 2) // half a second of delay

for (k in 0 until 3) {
    val start = k * 5000
    for (i in 0 until 4000) ring[start + i] =
        (0.8 * exp(-i / 1500.0) * sin(i * 2 * PI * 220.0 * (k + 1) / rate)).toFloat()
}
val before = ring.copyOf()

val timeline = bufferCanvas(ring, width = ring.size, wrapX = true)
timeline.paste(timeline.copy(CellRect(0, 0, 4000, 1)), 16000, 0, opacity = 0.7)
timeline.motionBlur(CellRect(5000, 0, 4000, 1), length = 61)

fun rms(a: FloatArray, from: Int) = sqrt((from until from + 4000).sumOf { a[it].toDouble() * a[it] } / 4000)

val view = bufferCanvas(ring, width = 210)
view.map = ValueMap.Signed(1.0)
view.zoom = 2
display("ring", view.toHTML())
markdown(
    "rms",
    "second pluck RMS %.3f → %.3f, pasted region %.3f → %.3f"
        .format(rms(before, 5000), rms(ring, 5000), rms(before, 16000), rms(ring, 16000)),
)
```

The [`buffer_paint` transcript](agent_transcripts.md#buffer_paint) runs the same simulation live
in a `frames { }` loop, with the edits landing while it runs, and puts *before* and *after*
players under the delay line. The idea comes from citrons'
["Paint in the memory of other programs"](https://citrons.xyz/journal/2026-04-13).

### Painting into a GPU buffer

A host-visible storage buffer can be edited the same way. Map it with `mapAndWrite` and put a canvas
over the `FloatBuffer` you are handed: that buffer is the memory the shader reads, so the next
dispatch starts from the edit. Ask for one buffer rather than one per swapchain image, which is what
`defaultBuffer { size = … }` gives you, so there is exactly one copy to edit.

A simulation that alternates between two buffers (reads one and writes the other) needs two
more steps. First, the GPU must not be
writing while you edit: stop dispatching, then wait until every frame already submitted has
finished (`renderer.numImages` frames, plus a couple to be safe). Second, both halves have to hold
the edit, because the next step may read either.

The [reaction-diffusion engine](alife_examples.md) does both for its own buffers. `rd.edit { }`
queues an edit; the engine pauses stepping for those frames, maps the buffer its shader reads, runs
the edit on a canvas over it, copies the result into the other half and steps on. Its canvas has
four floats a cell, one per field of the rule, so for Gray-Scott a brush value is `u, v`:

```diffstatic {data-lang=kotlin}
:::static
val rd = ReactionDiffusionGpu(RD_GRAY_SCOTT, width = 256, height = 256)
rd.preset("worms")
rd.upload(FloatArray(256 * 256 * 4) { if (it % 4 == 0) 1f else 0f }) // u = 1, v = 0 everywhere
rd.installInto()

rd.edit { paint(128.0, 128.0, radius = 6.0, value = floatArrayOf(0.5f, 0.25f), hardness = 1.0) }
rd.edit { paint(60.0, 60.0, radius = 5.0, value = floatArrayOf(0.5f, 0.25f), hardness = 1.0) }
rd.edit { paint(200.0, 190.0, radius = 5.0, value = floatArrayOf(0.5f, 0.25f), hardness = 1.0) }
```

The native window, shortly after the edits, shows all three spots growing:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-buffer-paint-gpu.png" capture="native-window" native-wait-frames="3000" trim=true embed=true hidden=true force=true timeout="180" duration="0" name="buffer-paint-gpu" alt="a 256 by 256 Gray-Scott state drawn by the reaction-diffusion engine in the native window: the seed and the two spots painted into the GPU buffer from box code, each grown into a four-lobed orange ring on a black ground" macro-file="../../dev_docs/agents/transcripts/buffer_paint_gpu.yaml" capture-box="bpg_renderer"}
// Built and launched from dev_docs/agents/transcripts/buffer_paint_gpu.yaml
// (a renderer, and the engine with its edits and drawing-layer gestures).
```

For a buffer of your own the same edit is a few lines. With a `hold` flag your shader checks before
writing, wait out the frames in flight, edit buffer A, copy A into B, and let it run:

```diffstatic {data-lang=kotlin}
:::static
if (hold && renderer.frameCounter >= heldAt + renderer.numImages + 2) {
    stateA.mapAndWrite {
        val canvas = bufferCanvas(this, width = W, channels = 2, height = H, wrapX = true, wrapY = true)
        pending.forEach { canvas.it() }
        get(0, shown, 0, shown.size)
    }
    stateB.mapAndWrite { put(0, shown, 0, shown.size) }
    pending.clear()
    hold = false
}
```

The edits can come from the [drawing layer](drawing_and_notation.md). A frame on the canvas stands for the
buffer, `notation.space` maps it to cell coordinates, and handlers turn gestures into edits:

```diffstatic {data-lang=kotlin}
:::static
val cells = notation.space("gpu buffer", x = 0.0..W.toDouble(), y = 0.0..H.toDouble())

notation.onStroke { s ->
    val path = s.points.map { cells.toSpace(it).let { p -> p.x.toDouble() to p.y.toDouble() } }
    rd.edit { stroke(path, radius = 3.0, value = floatArrayOf(0.5f, 0.25f), opacity = 0.8) }
}
```

In the [`buffer_paint_gpu` transcript](agent_transcripts.md#buffer_paint_gpu) a freehand stroke
paints, a rectangle blurs what is under it, an ellipse erases, and an arrow that starts inside a
rectangle copies that rectangle to where the arrow ends. Each gesture changes the running
Gray-Scott simulation, which grows new pattern from it.

### A drawn outline as a field

A simulation can also read a *shape*. Turn closed outlines into a signed distance field and write
it into a storage buffer, one float per cell, and the shader knows for every cell how far it is
from the drawing and which side it is on. `signedDistance2D()` builds a signed distance field from samples along a closed `FLine`.
For a list of outlines it takes the minimum of their fields, so overlapping outlines merge.
`BufferCanvas.sample`
writes any field into a canvas, sampling each element at its centre, so the mapped buffer ends up
holding distances in the field's units, negative inside:

```diffstatic {data-lang=kotlin}
:::static
val ring = FLine().circle(96.0, 120.0, 70.0)
val bar = FLine().rect(150.0, 150.0, 90.0, 60.0)
var wall = defaultBuffer { size = (W * H).floats }.buffer

val field = [ring, bar].signedDistance2D()
wall.mapAndWrite { bufferCanvas(this, width = W, height = H).sample(field, x0 = 0.0, y0 = 0.0, cell = 1.0) }
```

The compute shader takes the wall buffer as one more buffer reference and reads `wall.d[i]` for its
cell. In this example a cell with a positive distance is held empty, and within six cells of the
edge the kill rate rises, so Gray-Scott grows only inside the drawing and its stripes run along the
outline. A fourth box adds a star from code; the star overlaps the circle, and the pattern grows
across into it. The native window shows the state with the outline in orange:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-outline-field-gpu.png" capture="native-window" native-wait-frames="150000" trim=true embed=true hidden=true force=true timeout="180" duration="0" name="outline-field-gpu" alt="a Gray-Scott pattern in the native window that fills only a circle, a rectangle and a five-pointed star drawn in orange; outside the outlines is dark, and the stripes inside follow each edge" macro-file="../../dev_docs/agents/transcripts/outline_field_gpu.yaml" capture-box="ofg_renderer"}
// Built and launched from dev_docs/agents/transcripts/outline_field_gpu.yaml
// (renderer + compute + draw + a box that adds a star outline).
```

To redraw the outline, build the new field and `mapAndWrite` it between frames. The wall buffer
is written only by the CPU and read by the shader, so this can use a single buffer. For
a 256 × 256 grid that is 65,536 field lookups, each a bucketed nearest-sample search, cheap enough
to run on every edit but not every frame. In the
[`outline_field_gpu` transcript](agent_transcripts.md#outline_field_gpu) a closed freehand stroke
drawn over the *walls* frame on the [drawing layer](drawing_and_notation.md) becomes another
outline, and an ellipse clears the hand-drawn ones. The box's *field* output reads the wall buffer
back and prints the largest difference from the CPU field: 0.000 cells.

`signedDistance2D` joins every subpath’s end to its start, so even an open scribble becomes a
closed outline. A stroke that crosses itself is decided by the
even-odd rule: the parts it winds around twice count as outside.
[A drawn outline, repaired and offset](chain_squircle_offsets.md) blends two such fields with a
smooth min, which keeps the outline but not the distances, and repairs them before offsetting.

### An outline filled into a buffer

To pass a filled shape to a shader, make a coverage mask. A cell inside the shape holds 1, a cell
outside holds 0, and a cell along the edge holds the fraction of its area that the shape covers. `BufferCanvas.fill` takes an `FLine`,
or a list of them, and writes exactly that. Each element moves toward the value by the part of its
square the outline covers, so a buffer of zeros filled with `1f` ends up holding the coverage.
`stroke(line, width, value)` does the same for a hard-edged line of that width:

```diffstatic {data-lang=kotlin}
:::static
val circles = [FLine().circle(78.0, 40.0, 18.0), FLine().circle(94.0, 52.0, 18.0)]
mask.mapAndWrite {
    val canvas = bufferCanvas(this, width = W, channels = 2, height = H)
    canvas.fill(circles, 1f, FillRule.NON_ZERO, channel = 0)
    canvas.fill(circles, 1f, FillRule.EVEN_ODD, channel = 1)
    canvas.stroke(wave, width = 3.0, value = 1f, channel = 0)
}
```

The outlines are in the coordinates `sample` uses (`x0`, `y0` and `cell` default to one unit per
element), every subpath is closed, and curves stay curves. Several outlines filled together are one
shape, so `FillRule` decides what their overlaps are; leave it out and `fill` uses the first line's own
`fillRule`, else `NON_ZERO`. Under `NON_ZERO`, overlapping outlines are
their union and an outline inside another is a hole only if it runs the other way round. Under
`EVEN_ODD`, every overlap and every inner loop is a hole. The coverage is the exact area of each cell
inside the outline under that rule, from the winding rasteriser in
[Rasterising with stream kernels](afield_four_graphics.md#stream-kernels). `FillRule` is Field's one
fill-rule type, `FLineFillRule`, which the renderers and `contains2D` read too
([Overlaps and fill rules](afield_four_graphics.md#overlaps-and-fill-rules)).

In this example a buffer holds two floats per cell, the shapes filled under `NON_ZERO` in the first
and under `EVEN_ODD` in the second: a pentagram drawn as one outline that crosses itself, two
overlapping circles, a square inside a square wound the same way, and a wave stroked three cells
wide that loops over itself. A fragment shader reads the buffer and shows `NON_ZERO` on the left in
orange and `EVEN_ODD` on the right in blue, each cell a block of window pixels:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-fline-coverage-gpu.png" capture="native-window" native-wait-frames="60" trim=true embed=true hidden=true force=true timeout="180" duration="0" name="fline-coverage-gpu" alt="two copies of the same shapes in the native window, orange on the left under non-zero and blue on the right under even-odd: a pentagram, solid on the left and with an empty pentagon centre on the right; two overlapping circles, one blob on the left and with the lens where they overlap empty on the right; a square with a square hole on the right only; and a stroked wave whose loop is solid in both" macro-file="../../dev_docs/agents/transcripts/fline_coverage_gpu.yaml" capture-box="fcg_renderer"}
// Built and launched from dev_docs/agents/transcripts/fline_coverage_gpu.yaml
// (renderer + a box filling FLines into the mask buffer + draw).
```

Only the CPU writes the mask, so as with the outline field there is nothing to hold: fill again and
`mapAndWrite` between frames. In the [`fline_coverage_gpu` transcript](agent_transcripts.md#fline_coverage_gpu)
a closed freehand stroke over the *mask* frame on the [drawing layer](drawing_and_notation.md) is
filled into both channels while it runs, and an ellipse clears the drawn ones. The box's *mask*
output reads the buffer back and prints the largest difference from the same fill into a CPU array.

To draw a filled `FLine` straight into the window at screen resolution, with its curves evaluated
in the fragment shader rather than filled into a buffer, see [Slug filled paths](slug_paths.md).

### Drawings and character grids

Use `lines` for an FLine drawing in an output, with optional point editing. `threeLines` and
`three { … }` add an orbitable 3D view for lines and meshes. Start with
[seeing an FLine](fline_examples.md#seeing-an-fline-static-and-editable-viewers) or
[Three.js scenes](three_output.md).

`charGrid` runs a drawing block each tick on a grid of characters. Leave it as the box's last
expression so stopping the box stops the animation:

```diffstatic {data-lang=kotlin}
:::static
charGrid(cols = 32, rows = 8, glyphs = "░▒▓█") {
    clearGrid()
    SET(frame % COLS, ROWS / 2, 3, "#dddddd")
}
```

For a program that writes one character per tick, use `charStream`. See the
[character-grid examples](agent_transcripts.md#madp_chargrid) and
[shape-aware ASCII](ascii_shape.md#live-in-a-char-grid).

### Markdown for captions and tables

For a heading, a table and some text, Markdown is often easier to write than a string of HTML.
`markdown("channel", "…")` displays it using Field's styles:

<!--
FIELD_TEST
id: docs.visualizers.markdown
runner: backdoor-box
tags: [docs, visualizers, display, markdown]
timeoutSec: 45
waitSec: 2.0
expect:
  outputContains:
    - "markdown figure ready"
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-markdown.png" alt="one markdown card headed 'what the run settled on'. A two-column reading/value table gives tempo 122, drift -0.004 and voice 'saw 110 *'. Under it a status line reads stable, budget 83% used in amber, no retries. Then a two-column row labelled BEFORE and AFTER, holding gain 0.2 on the left and gain 0.9 on the right, and a quoted solver-output block reading 'converged in 41 steps, residual 3.2e-7'" wait="2.0" capture="box" open-outputs="true" w="900" embed=true name="display-markdown"}
:::static
val readings = linkedMapOf("tempo" to 122, "drift" to -0.004, "voice" to "saw 110 *")
val rows = readings.entries.joinToString("\n") { (k, v) -> "| ${k.md} | ${v.md} |" }
val report = "converged in 41 steps\nresidual 3.2e-7"

markdown(
    "figure",
    """
    ### what the run settled on

    | reading | value |
    |---------|-------|
    $rows

    status: {ok:**stable**} · budget: {warn:83% used} · {muted:no retries}

    :::row
    #### before
    ${mapOf("gain" to 0.2).h}
    ---
    #### after
    ${mapOf("gain" to 0.9).h}
    :::end

    #### solver output
    ~~~
$report
    ~~~
""",
    width = 820,
)

println("markdown figure ready")
```

Three rules matter once a figure mixes computed values into the prose:

- **HTML passes through, inline and block.** `.h`, `diffHtml()`, `graphSvg()` and friends already return HTML; interpolate them directly and they land verbatim, table cells included. Only text you actually wrote as markdown gets escaped.
- **`value.md` for computed values.** Runtime values are not markdown — a `|` splits the row it lands in, a pair of `*` becomes emphasis, a `<b>` is read as a tag and vanishes. Escape anything you did not write yourself. `mdEscape(value)` is the same function, written as a call.
- **Fenced bodies are interpolated at column zero**, hard left, the way `$report` is above. Inside a fence whitespace is the content, and splicing at the surrounding indentation would indent only the value's first line.

Beyond GitHub-flavoured markdown there are two additions: `:::row … :::end`, splitting columns on a `---` line, for the before/after shape markdown cannot spell; and `{role:text}` spans — `accent`, `muted`, `dim`, `ok`, `warn`, `bad` — so a callout never needs a hex literal. Neither applies inside code, so a `:::row` or a `{warn:…}` shown *as* an example stays as written. The figure above uses both: the before/after row, and the `ok`, `warn` and `muted` spans on its status line.

You do not need `trimIndent()`; the text is dedented for you, and unlike `trimIndent` it survives having a multi-line value interpolated into it. `width` pins the card's width; without it the card is as wide as its widest unbreakable line.

To add entries to a running report instead of replacing it each time, use `markdownAppend`:

```diffstatic {data-lang=kotlin}
:::static
markdown("report", "### Run")
markdownAppend("report", "First pass complete.")
markdownAppend("report", "Second pass complete.")
```

It keeps the newest 200 entries and 32,768 characters by default; `maxEntries` and `maxChars`
change those limits. Calling `markdown` on that channel replaces the report and its history.

### Trees and columns

For a value you want to browse like a little filesystem, open it in a tree or column browser.

<!--
FIELD_TEST
id: docs.visualizers.display-browsers
runner: backdoor-box
tags: [docs, visualizers, display, tree, column, browser]
timeoutSec: 45
waitSec: 2.5
expect:
  outputContains:
    - "inspector panes ready"
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-display-browsers.png" alt="two inspector channels over the same nested scene map. 'outline' is a tree browser with camera expanded to show x, y, zoom and active, and layers and palette still folded. 'columns' is a column browser, its root column listing camera, layers and palette with a scrollbar down the right of the pane" wait="3.0" capture="box" open-outputs="true" w="1200" h="260" embed=true name="display-browsers"}
:::static
val scene = linkedMapOf(
    "camera" to
        linkedMapOf(
            "x" to 10,
            "y" to 20,
            "zoom" to 1.5,
            "active" to true,
        ),
    "layers" to
        [
            linkedMapOf(
                "name" to "dots",
                "visible" to true,
                "points" to [2, 4, 8, 16],
            ),
            linkedMapOf(
                "name" to "lines",
                "visible" to false,
                "style" to linkedMapOf("width" to 2, "color" to "#f2aa4c"),
            ),
        ],
    "palette" to
        linkedMapOf(
            "background" to "#101820",
            "accent" to "#f2aa4c",
        ),
)

tree("outline", scene)
column("columns", scene)

println("inspector panes ready")
```

- `tree("channel", value)` gives you an outline / tree browser.
- `column("channel", value)` gives you a column-style browser.

These are especially good for nested maps, scene graphs, structured JSON-like data, or anything you want to poke around in rather than summarize.

Both take any value, not only maps and lists. A data class or one of your own classes opens to its public properties, an `IntArray` or `DoubleArray` opens to its elements, and a map whose keys are objects opens each entry to its key and its value. Every row shows its name, its type and a one-line summary (`5000 items`, `"label"`, `Point(x=1.0, y=2.5, label=p)`), so you can read most of a structure without opening anything:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-tree-values.png" alt="A tree embed titled LinkedHashMap, 4 entries, with a filter box. Four folded rows, each a name, its type and the start of its summary: particle (Particle), weights (DoubleArray), many (ArrayList, 5000 items) and ring (Node, listing its fields). The selected row shows its path and copy buttons." wait="3.0" capture="box" open-outputs="true" w="900" h="200" embed=true name="tree-values"}
data class Particle(val position: Vec3, val age: Double, val tag: String)
class Node(val name: String) {
    var next: Node? = null
}

val ring = Node("a")
ring.next = Node("b").also { it.next = ring }

val scene = linkedMapOf(
    "particle" to Particle(Vec3(1f, 2f, 0.5f), 0.25, "spark"),
    "weights" to doubleArrayOf(0.1, 0.4, 0.5),
    "many" to List(5000) { it * it },
    "ring" to ring,
)
tree("scene", scene)
```

A long collection arrives 200 rows at a time; the last row says how many there are and loads the next 200. Open rows follow the value: if code that keeps running (a `frames { }` loop, say) adds to `particles`, the tree shows the new size within about a second, without re-running the box. An object that contains itself is marked with `↺` instead of being opened forever.

Keys, once you have clicked into the embed: the arrow keys move and open (in `column`, `←` and `→` move between columns), `/` filters the rows, `c` copies the selected value as text, `p` copies the row's path, and `r` reloads. The header stays put while the rows scroll. The embed grows with its content up to a height and then scrolls; pass `maxHeight = 800` to `tree` or `column` to change that height.

The rows are the same edges [`graphPaths`](graph_query.md) walks, so every row has a path from the value you passed in, such as `particle/position` or `many/250`. Press `p` (or the **path** button on a row) and paste it into box code:

```diffstatic {data-lang=kotlin}
:::static
val age = scene.graphPath("particle/age")?.get()
```

Type a pattern containing `/`, `*`, `|` or `::` into the filter and it runs `graphPaths` on the whole value instead of filtering one level: `**/tag` lists every `tag` at any depth, labelled by path. Choose one (Enter, or double-click) and the tree or columns open to it. Plain text still just filters the rows in view.

Add `::` and a type name to a search segment to filter the results by type. `::FLine` after a segment keeps only the slots holding an `FLine` (or a subclass), so `**::FLine` finds every line at any depth however it is stored, `strokes/*::FLine` only the lines directly in `strokes`, and `*::Vec3` the `Vec3`s one level down. A name and a type in one segment must both hold, and `|` still separates whole alternatives: `**::FLine | **::Vec3`. The same patterns work in the filter box, and `graphLenses<FLine>()` gives typed handles to the same slots:

```diffstatic {data-lang=kotlin}
:::static
val drawing = linkedMapOf(
    "outline" to fline { rect(0, 0, 100, 50) },
    "strokes" to
        [
            fline {
                moveTo(0, 0)
                lineTo(10, 10)
            },
            "a label",
        ],
    "layers" to
        [
            linkedMapOf(
                "hatch" to
                    fline {
                        moveTo(0, 10)
                        lineTo(10, 0)
                    },
            ),
        ],
)
drawing.graphPaths("**::FLine").paths() // [outline, strokes/0, layers/0/hatch]
drawing.graphLenses<FLine>().size // 3
```

This recording types `**/name` into the filter of a tree over a small scene of groups and layers. Every `name` at any depth is listed by its path; the arrow keys pick `groups/1/layers/1/name`, and Enter opens the tree down to it.

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1000x900" clip-selector="iframe.field-inspector" video="assets/visualizers-inspector-search.mp4" fps="10" transcript="../../dev_docs/agents/transcripts/docs_capture/inspector_search.yaml" padding="6" wait="0" timeout="240" embed=true hidden=true name="inspector-search" alt="A tree embed over a scene with a title and two groups. The pointer clicks the filter and **/name is typed; the rows give way to five matches listed by path, groups/0/name through groups/1/layers/1/name. The arrow keys move down to groups/1/layers/1/name, Enter is pressed, and the tree opens groups, then [1], layers and [1], with the hatching layer's name row selected."}
val frame = "document.querySelector('iframe.field-inspector')"
ui.waitForSelector("iframe.field-inspector", 8000.0)
ui.eval("document.body.classList.add('mode-no-editor'); return true")
ui.pause(600)
fun tree(js: String) = ui.eval("return $frame.contentWindow.$js").toString()
check("LinkedHashMap" in tree("inspectorTreeState().root"))
val at =
    ui.eval(
            """
    const f = $frame, r = f.getBoundingClientRect();
    const i = f.contentDocument.getElementById('filter').getBoundingClientRect();
    return [r.left + i.left + i.width / 2, r.top + i.top + i.height / 2].join(',');
""",
        )
        .toString()
        .trim('"')
        .split(',')
        .map { it.toDouble() }
ui.moveMouse(at[0], at[1], 6)
ui.clickAt(at[0], at[1])
ui.typeSlowly("**/name", 220)
ui.pause(500)
check("groups/1/layers/1/name" in tree("inspectorTreeState().query")) {
    tree("JSON.stringify(inspectorTreeState())") + " at " + at
}
for (i in 1..5) {
    ui.press("ArrowDown")
    ui.pause(200)
}
ui.press("Enter")
ui.pause(900)
check(tree("inspectorTreeState().selected") == "\"groups/1/layers/1/name\"") { tree("inspectorTreeState().selected") }
ui.pause(300)
```

Private properties are left out, as `graphPaths` leaves them out by default. Pass `includePrivate = true` to `tree` or `column` to list them; their paths then need `graphPaths(pattern, GraphWalkOptions(includePrivate = true))`. A row has no path when nothing reaches it by name: an element of a primitive array, a map key that is an object, the second of two map keys that print alike.

Insert the `watch` [template](templates.md#templates-that-come-with-field) (++cmd+t++) for a box that updates a `tree()` of your chosen values as it runs.

#### Browsing the renderer

A box beneath a renderer box can open the renderer itself. It answers "what am I drawing, in what order, and where does the frame time go?" without a debugger:

```diffstatic {data-lang=kotlin}
column("renderer", renderer, width = 1100)
```

`renderer` is already in scope beneath the renderer box. `width` gives the panel room for several columns side by side, and `open = "render/modules"` opens the columns down to that path when the browser loads (the **path** button on a row copies its path). The renderer opens to:

- `render`: the window's render target. Its children are listed in the order the target records them each frame: `preTargets` (render-to-texture passes drawn first), `modules` (one per `moduleHere`, in the order they were added), `meshModules`, then `others`.
- A module opens to its `parameters` (name, colour attachments and format, depth, primitive type, blend), its `uniforms` and texture bindings with their set and binding numbers, and its `meshes` with vertex, triangle and instance counts.
- `compute`: the compute target and its modules, drawn before graphics.
- `cpu`: the CPU spans of the frame loop (acquire, record, submit, present), with p1 to p99 times in milliseconds.
- `windows`, `contexts`, `queues`, `device`: the swapchain, its format and size, and the Vulkan objects behind them.

Every node with children starts with a `summary` row: choose it to see that node's card. The renderer's card has the frame number, module counts, the window and the p50/p90 of each CPU span. Cards follow the running renderer, refreshing about once a second. `tree("renderer", renderer)` shows the same nodes as an outline.

Here the column browser is open on a running renderer that draws one triangle, down to the triangle's module and its card:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1900x900" clip-selector="iframe.field-inspector" screenshot="assets/visualizers-renderer-column.png" transcript="../../dev_docs/agents/transcripts/docs_capture/renderer_column.yaml" graphics-context=true padding="6" wait="0" timeout="240" embed=true hidden=true name="renderer-column" alt="Six columns of a column browser over a running renderer. Renderer lists summary, render, compute, contexts, windows, queues, cpu (6 spans), device and pipelineCache; render lists summary, preTargets, modules, meshModules, others and preRecorded; modules holds the triangle box's module; the module lists summary, parameters, shaders (2 entries), uniforms, liveUniforms and meshes (1 entry); the last column is the module's card: valid true, enabled true, pipelines built, uniforms 0, meshes 1, shaders vertex and fragment, cut off at the right edge."}
val frame = "document.querySelector('iframe.field-inspector')"
ui.waitForSelector("iframe.field-inspector", 8000.0)
ui.eval("document.body.classList.add('mode-no-editor'); return true")
ui.pause(1500)
fun inFrame(js: String) = ui.eval("const w = $frame.contentWindow, d = $frame.contentDocument; $js").toString()
fun columns() = inFrame("return d.querySelectorAll('#columns .column').length").trim('"').toIntOrNull() ?: 0
for (i in 0 until 40) {
    if (columns() >= 6) break
    ui.pause(250)
}
check(columns() >= 6) { inFrame("return d.body.innerText.slice(0, 600)") }
check("shaders" in inFrame("return d.body.innerText")) { inFrame("return d.body.innerText") }
```

### Browsing a glTF scene

A scene file opens the same way. [`GltfSupport.loadModel`](reference/graphics.md#simplegltfsupport-kt--gltfsupport--loadmodel) gives Assimp's own view of a glTF (or any
file Assimp reads), and `column(...)` or `tree(...)` lists its root node with its transform and
children, then its meshes, materials and animations. A `GltfModel` loaded for drawing browses as its
meshes, each with its buffers, material, texture slots and transform.

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-gltf-browse.png" capture="box" open-outputs="true" wait="3.0" w="1300" embed=true name="gltf-browse" alt="Two output panels browsing a glTF scene loaded with GltfSupport.loadModel: a column browser listing the Assimp scene's root node, its meshes (1 entry), materials (2) and animations (0), and below it the same four entries as a collapsible tree"}
val scene = GltfSupport.loadModel("dev_docs/agents/fixtures/path_tracing/transforms.gltf")!!
column("columns", scene, width = 1300)
tree("tree", scene, width = 700)
```

For a live log in an output panel, use `logs(...)`. This box shows the `demo` channel and logs a
small job into it; rows with the same block ID are grouped under the block's first line:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-logs.png" alt="A logs embed with a channels: demo chip, a find box and a clear button. Below, one grouped block in the demo channel, each row with its time: starting a job, then step 1 of 3, step 2 of 3 and step 3 of 3, the block running on below the bottom of the panel." wait="3.0" capture="box" open-outputs="true" w="900" h="200" embed=true name="logs-demo"}
logs("logs") { channel("demo") }

val log = afield.ai.diagnostics.LogDispatcher
log.log(
    afield.ai.diagnostics.LogEvent(
        "demo",
        "starting a job",
        blockId = "job",
        boundary = afield.ai.diagnostics.BlockBoundary.BEGIN,
    ),
)
for (i in 1..3) log.log(afield.ai.diagnostics.LogEvent("demo", "step $i of 3", blockId = "job"))
log.log(
    afield.ai.diagnostics.LogEvent("demo", "done", blockId = "job", boundary = afield.ai.diagnostics.BlockBoundary.END),
)
```

The log updates as the job runs.

The embed has a find box (`/`) that hides rows not containing its text, a **clear** button (or `k`), and, when you have scrolled up to read something, a `↓ N new` button instead of jumping away from what you were reading. If Field restarts, the embed reconnects by itself.

### Keeping output areas tidy

You can manage channels directly:

```diffstatic {data-lang=kotlin}
:::static
displayOpen("preview")
displayClear("preview")
displayClearAll(except = ["controls"])
```

This is useful for demos, guided tutorials, and boxes that are meant to be rerun frequently.
`displayClear` removes the panel rather than emptying it, and `displayClearAll` keeps the channels
named in `except` along with the box's nested boxes and AI chat; [Box Output](box_output.md#opening-closing-and-removing-panels) covers all
four calls and the mouse gestures that do the same.

For a compact status, `progressBar("work", 0.5)` writes a one-line channel; the
[one-line channels guide](box_output.md#one-line-channels) explains how to remove it. For a real
interactive shell or program in an output, see [A Terminal in a Box](terminal.md). A box can also
[inspect and control a live output iframe](reference/visualization.md#liveoutputiframe-kt) in the
Field Electron app; [this example](ai4_live_iframe.md) exposes a page to AI4.

## Controls: sliders, toggles, colors, text, and XY pads

Field can build small control surfaces directly into output areas: sliders and pads you drag while the box runs.
A box can also open an output, with its controls and visualizers still live, inside a
[custom marking menu](marking_menus.md#controls-and-visualizers-inside-a-menu).

To find a control in a large document, open **Open Anything** (++cmd+p++) and type `>` followed by part of its label, such as `> gain`. Its preview shows the
current value and a live, read-only view
of the widget. Choosing it selects the owning box, opens the output panel and centres the control
in the space left by the editor. See [Open Anything](tour_interface.md#the-command-palette-and-open-anything)
for the other search prefixes.

They also reach a phone. Open `/controllers?file=<document>` on it and the **Group** tab redraws the selected box's `controlGroup(...)` at thumb size, while **Outputs** shows its output areas with their controls still live. There you can hold a control's label to highlight it and lock both tabs to one box; see [Keep a control surface handy](mobile_controllers.md#keep-a-control-surface-handy).

<!--
FIELD_TEST
id: docs.visualizers.controls
runner: backdoor-box
tags: [docs, visualizers, controls, slider, vec2, color]
timeoutSec: 45
waitSec: 0.5
expect:
  outputContains:
    - "controls ready"
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-controls.png" alt="five stacked control widgets in one output channel, all drawn in cyan on black. GAIN, a horizontal slider a third of the way along, reading 0.35. ORBIT, a square vec2 pad with crosshairs and a handle pulled down and right of centre, annotated theta -30 degrees, magnitude 0.40, X 0.35, Y -0.20. ARMED, a checked checkbox. NAME, a text field holding 'Field'. ACCENT, an orange swatch beside an alpha slider at 0.85, with rgba(0.95, 0.45, 0.15, 0.85) printed above it" wait="1.0" capture="box" open-outputs="true" w="1200" h="180" embed=true name="controls"}
:::static
controlGroup("controls") {
    slider("gain", min = 0.0, max = 1.0, step = 0.01, initialValue = 0.35) {}
    vec2Control("orbit", initialValue = Vector2f(0.35f, -0.2f)) {}
    checkbox("armed", initialValue = true) {}
    stringInput("name", initialValue = "Field") {}
    colorPicker("accent", initialValue = Vector4f(0.95f, 0.45f, 0.15f, 0.85f)) {}
}

println("controls ready")
```

The reference has the full signatures for each control. Where a control can also go inside a
group, the second link takes you to that version:

- [`slider(...)`](reference/visualization.md#outputs-kt--slider) · [in a group](reference/visualization.md#outputs-kt--controlgroupbuilder--slider)
- [`sliders(...)`](reference/visualization.md#outputs-kt--sliders)
- [`vec2Control(...)`](reference/visualization.md#outputs-kt--vec2control) · [in a group](reference/visualization.md#outputs-kt--controlgroupbuilder--vec2control)
- [`checkbox(...)`](reference/visualization.md#outputs-kt--checkbox) · [in a group](reference/visualization.md#outputs-kt--controlgroupbuilder--checkbox)
- [`stringInput(...)`](reference/visualization.md#outputs-kt--stringinput) · [in a group](reference/visualization.md#outputs-kt--controlgroupbuilder--stringinput)
- [`colorPicker(...)`](reference/visualization.md#outputs-kt--colorpicker) · [in a group](reference/visualization.md#outputs-kt--controlgroupbuilder--colorpicker)
- [`controlGroup(...) { ... }`](reference/visualization.md#outputs-kt--controlgroup)

`vec2Control(...)` gives you an XY pad with a vector line and readouts for its length and angle.

A text field tells you when an edit is finished, with ++return++ or by leaving the field. In a group, `text("name", everyKey = true) { … }`
tells you at every keystroke, so that a figure can follow the typing. [The price of a letter](explainer_transformer.md#the-price-of-a-letter) is one.

The `control-surface` [template](templates.md#templates-that-come-with-field) (++cmd+t++) holds a logarithmic slider, a bipolar slider, a momentary gate and a meter, ready to read from your own code.

### Help on a control

Give a control optional `hoverText` to explain its label. Hold the pointer over the underlined label,
or focus the control with the keyboard, to show the help. The popup is drawn in Field's page, so it
also appears on the Field panel in VR. Write the help in Markdown: emphasis, code, lists and links
work. Raw HTML is filtered before the popup is shown.

```diffstatic {data-lang=kotlin}
var size = 0.4
var trails = false
controlGroup("look") {
    slider("size", initialValue = 0.4, hoverText = "Radius in **metres**.") { size = it }
    checkbox("trails", hoverText = "Keep previous positions visible.") { trails = it }
    button("Reset", hoverText = "Request a fresh drawing.") { down ->
        if (down) println("reset")
    }
}
```

The same argument works on standalone controls, grouped sliders, XY pads, checkboxes, text inputs,
colour pickers, buttons and meters, and on the multislider, matrix, range slider, menu and gesture
pad. For `sliders(...)`, put it in each `SliderConfig`; for a property-bound control, pass it to
`syncToProperty(...)`. Keyframed controls accept it too, for example
`var size by keys.slider(0.4, 0.1..1.0, hoverText = "Radius in metres.")`.

### Handling a slider

Standalone sliders, `sliders(...)` and sliders in a `controlGroup` share the same gestures.
In the VR workspace, point at a slider and press the controller's B button to return it to its
starting value. This recording drags a live `controlGroup` slider, nudges it with the arrow key, then
double-clicks the track to return to its starting value. The large bar is updated by the slider's callback, so it
shows the value Field receives while the pointer moves.

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1000x900" clip="65,205,560,350" video="assets/visualizers-slider-gestures.mp4" fps="20" transcript="../../dev_docs/agents/transcripts/docs_capture/slider_gestures.yaml" padding="0" wait="0" timeout="240" embed=true hidden=true name="slider-gestures" alt="A live GAIN slider starts at 0.35. The pointer drags its thumb to the right and the readout and large cyan bar follow, the right arrow nudges it once, then a double-click returns the thumb, readout and bar to 0.35."}
ui.waitForSelector(".field-slider-visual", 8000.0)
ui.eval("document.body.classList.add('mode-no-editor'); return true")
check("true" in ui.eval("return document.body.classList.contains('mode-no-editor')").toString())
ui.pause(300)

fun point(fraction: Double): Pair<Double, Double> {
    val coords =
        ui.eval(
                """
        const r = document.querySelector('.field-slider-visual').getBoundingClientRect();
        return [r.left + r.width * $fraction, r.top + r.height / 2].join(',');
    """,
            )
            .toString()
            .trim('"')
            .split(',')
            .map { it.toDouble() }
    return coords[0] to coords[1]
}
fun value(): Double =
    ui.eval("return document.querySelector('.field-slider').dataset.value").toString().trim('"').toDouble()

check(abs(value() - 0.35) < 0.001)
val from = point(0.35)
val to = point(0.75)
val firstHit =
    ui.eval(
            """
    const e = document.elementFromPoint(${from.first}, ${from.second});
    return [e?.tagName, e?.className?.baseVal || e?.className,
        !!e?.closest('.field-slider-visual')].join(' / ');
""",
        )
        .toString()
check("true" in firstHit) { "slider start is covered at $from: $firstHit" }
ui.moveMouse(from.first, from.second, 12)
ui.pause(100)
ui.mouseDown()
for (step in 1..30) {
    ui.moveMouse(
        from.first + (to.first - from.first) * step / 30,
        from.second,
        1,
    )
    ui.pause(100)
}
ui.mouseUp()
ui.pause(150)
val dragged = value()
check(dragged > 0.70) { "drag did not move the live slider: $dragged" }

ui.press("ArrowRight")
ui.pause(150)
check(value() > dragged) { "arrow key did not nudge the focused slider" }

val reset = point(0.5)
val hit =
    ui.eval(
            """
    const e = document.elementFromPoint(${reset.first}, ${reset.second});
    return [!!e?.closest('.field-slider-visual'), e?.tagName, e?.className?.baseVal || e?.className,
        e?.closest('.field-control')?.className].join(' / ');
""",
        )
        .toString()
check("true" in hit) { "slider track occluded at $reset: $hit" }
ui.doubleClickAt(reset.first, reset.second)
ui.pause(200)
check(abs(value() - 0.35) < 0.001) {
    "double-click did not restore the starting value: value=${value()}, default=${ui.eval("return document.querySelector('.field-slider').dataset.default")}"
}
ui.moveMouse(790.0, 420.0, 8)
ui.pause(100)
```

| Do this | To get |
| --- | --- |
| press and drag | the thumb jumps to the pointer and follows it |
| hold **shift** while dragging | a relative drag, ten times finer, from wherever the value already is; pressing shift mid-drag does not make the thumb leap |
| double-click the track | the slider's `initialValue` again |
| click the number | type an exact value; ++enter++ keeps it, ++escape++ abandons it |
| arrow keys (after a click) | one `step` per press; **shift** ×10, **alt** ÷10. A `law =` slider moves 1% of its travel instead |
| **PageUp** / **PageDown**, **Home** / **End** | 10% of travel, or the ends |
| ++backspace++ | back to `initialValue` |
| the mouse wheel (after a click) | one arrow press per notch, with the same **shift** and **alt**. A slider you have not clicked lets the wheel scroll the canvas |

If the box re-renders the control while you are dragging it, because its callback rebuilt the
`controlGroup` or the box re-ran, the drag carries on with the new control.

#### Slider units

You can put a unit after a slider's readout:

```diffstatic {data-lang=kotlin}
import eu.sirotin.kotunil.base.mm

var radius = 3.0
controlGroup("size") {
    slider("radius", min = 0.0, max = 10.0, initialValue = radius, unit = mm) { radius = it }
    slider("acceleration", min = 0.0, max = 20.0, unit = "m/s2") {}
    slider("bogomips", min = 0.0, max = 1.0, unit = "mmHg*furlong/erg") {}
}
```

The readouts show `mm`, `m/s²` and `mmHg·furlong/erg`. A string unit is any label you like: `*`
becomes `·` and digits become superscripts. KotUniL's units are SI, so a millimetre of mercury, a
furlong or an erg can only be written as a string. Values, steps and callbacks are numeric in the given unit; this
is a display label and does not convert them. `unit` also works on `Box.slider`, `SliderConfig` and
the numeric `syncToProperty` slider. A slider without a unit keeps its existing display.

#### Handling an XY pad

A `vec2Control` takes the slider's gestures in two dimensions. This recording presses the pad to put
the handle under the pointer, walks it left with the arrow keys, then holds **shift** and drags: the
handle moves a tenth as far as the pointer, from where it was. The dots in the panel below are each
value the callback received.

```diffstatic_runner {data-lang=kotlin capture="ui" region="box" capture-box="vec2_gestures" open-outputs="true" screenshot="assets/visualizers-vec2-gestures.png" transcript="../../dev_docs/agents/transcripts/docs_capture/vec2_gestures.yaml" padding="16" wait="0" timeout="240" embed=true hidden=true name="vec2-gestures" alt="An ORBIT vec2 pad with its handle up and to the right of centre at (0.64, 0.77), theta 50 degrees. Below it, the panel of values the box received: the dots of the arrow-key steps and the shift-drag sit packed into one short hook, because the fine drag moved the handle a tenth as far as the pointer travelled."}
ui.waitForSelector(".vec2-visual", 8000.0)
ui.pause(300)
fun at(fx: Double, fy: Double): Pair<Double, Double> {
    val c =
        ui.eval(
                """
        const r = [...document.querySelectorAll('.vec2-visual')].find((s) => s.getBoundingClientRect().width > 0).getBoundingClientRect();
        return [r.left + r.width * $fx, r.top + r.height * $fy].join(',');
        """,
            )
            .toString()
            .trim('"')
            .split(',')
            .map { it.toDouble() }
    return c[0] to c[1]
}
fun xy(): List<Double> =
    ui.eval(
            "const p = [...document.querySelectorAll('.field-vec2')].find((s) => s.getBoundingClientRect().width > 0); return p.dataset.x + ',' + p.dataset.y",
        )
        .toString()
        .trim('"')
        .split(',')
        .map { it.toDouble() }

val press = at(0.8, 0.2)
ui.moveMouse(press.first, press.second, 10)
ui.mouseDown()
ui.mouseUp()
ui.pause(200)
val pressed = xy()
check(pressed[0] > 0.4 && pressed[1] > 0.4) { "press did not move the handle: $pressed" }
repeat(5) {
    ui.press("ArrowLeft")
    ui.pause(120)
}
val nudged = xy()
check(abs(nudged[0] - (pressed[0] - 0.05)) < 0.006) { "arrows did not nudge: $pressed -> $nudged" }

val start = at(0.3, 0.7)
ui.moveMouse(start.first, start.second, 6)
ui.down("Shift")
ui.mouseDown()
for (step in 1..30) {
    val a = step / 30.0 * Math.PI
    ui.moveMouse(start.first + 60 * sin(a), start.second - 60 * (1 - cos(a)) / 2, 1)
    ui.pause(60)
}
ui.mouseUp()
ui.up("Shift")
ui.pause(600)
val fine = xy()
check(abs(fine[0] - nudged[0]) < 0.12 && abs(fine[1] - nudged[1]) < 0.12 && fine != nudged) {
    "shift-drag was not fine and relative: $nudged -> $fine"
}
ui.moveMouse(900.0, 700.0, 4)
```

| Do this on a pad | To get |
| --- | --- |
| press and drag | the handle jumps to the pointer and follows it |
| hold **shift** while dragging | a relative drag, ten times finer, from where the handle already is |
| double-click the pad | its `initialValue` again |
| arrow keys (after a click) | one `step` along that axis, up is +y; **shift** ×10 |
| ++backspace++ | back to `initialValue` |
| ++enter++ | type `(x, y)` |

The other controls' readouts take typing too. On a `vec2Control`, click **X** or **Y** to set one coordinate, the `(x, y)` pair to set both, `|v|` to change the length and keep the direction, or `θ` (degrees) to turn it and keep the length. On a `colorPicker`, click the `rgba(...)` readout and type four numbers from 0 to 1, or a `#rrggbb` hex colour; click the alpha number to type the alpha alone. Typed values are clamped and snapped like a drag.

The track carries guides: ticks at the quarters, thirds and middle of its travel (the ends and middle drawn taller), a small notch under the `initialValue` that double-click returns to, and a mark at zero when the range runs from negative to positive. On a `law =` slider the ticks sit at fractions of the travel, not of the value. The `vec2Control` pad has the same quarter and third gridlines, plus rings around the centre at a quarter, half, three quarters and the full half-width of the pad, so a vector's length reads at a glance.

A typed or nudged value is snapped to `step` and clamped to the range, the same as a drag, so the callback never sees a number the slider could not have produced.

A `controlGroup` slider keeps its value across re-runs and in the saved document. A standalone `slider(...)` starts from `initialValue` every run. When the value should belong to the box, bind it to a property:

```diffstatic {data-lang=kotlin}
prop<Double>(gain)
syncToProperty("gain", 0.5, min = 0.0, max = 2.0)
```

`syncToProperty` starts from the property's current value when it has one, so re-running the box keeps whatever you last dialled in, and the property is saved with the document.

Declare the property with `propDown<Double>(gain)` and moving the slider also reruns every box that reads `gain`; see [Properties that re-run boxes](reactive_properties.md#a-control-reruns-the-boxes-that-read-it).

### When a callback is slower than the drag

A drag sends about sixty values a second. When a callback takes longer than that, because it redraws
a shaded mesh or traces an image, Field does not queue every value behind it: a control's callback
never runs twice at once, and while one call is running only the newest value waits. The callback
therefore sees fewer, later values, the picture keeps up with the hand, and the value the drag ends
on is always the last one it gets. A box's callbacks run one at a time. A button's or a key's press
and release are events, not values, so none of them is ever skipped. For code that needs every
value of a drag, such as one that records the path, pass `everyValue = true` to `slider`,
`vec2Control` or `colorPicker`.

### Build one surface with mixed control types

`controlGroup(...)` is the easiest way to build a compact surface for one box. Pair it with a normal display channel when the controls need a readable status or preview panel.

<!--
FIELD_TEST
id: docs.visualizers.controls.mixed-surface
runner: backdoor-box
tags: [docs, visualizers, controls, vec2, checkbox, string, color]
timeoutSec: 45
waitSec: 0.5
expect:
  outputContains:
    - "mixed controls ready"
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-mixed-controls.png" alt="Two channels: surface holds BLOOM, WIND, TRAILS, LABEL and TINT controls. Preview shows the label over a framed stage holding a solid grey disc with a dashed outline, and beneath it the current values and a swatch of the tint. Wind moves the disc, bloom changes its size, trails dashes its outline, and tint sets its grey level and alpha." wait="1.0" capture="box" open-outputs="true" w="1200" h="180" embed=true name="mixed-controls"}
:::static
var wind = Vector2f(-0.45f, 0.30f)
var bloom = 0.62
var trails = true
var label = "wake field"
var tint = Vector4f(0.25f, 0.75f, 1.0f, 0.9f)

// Refresh after each edit. TINT controls monochrome luminance and alpha.
fun updatePreview() {
    val gray = 0.2126 * tint.x + 0.7152 * tint.y + 0.0722 * tint.z
    val x = 160.0 + wind.x * 120
    val y = 48.0 - wind.y * 32
    val radius = 6 + bloom * 22
    val white = vec(0.87, 0.87, 0.87, 1.0)

    // The 320 × 96 stage, with the label above it and the values below.
    val title = LineCaption(label, 0.0, -26.0, size = 16.0, color = white, bold = true)
    val values = LineCaption("wind=(${wind.x}, ${wind.y}) · bloom=$bloom · trails=$trails", 0.0, 106.0, color = white)
    val tintValues = LineCaption("tint=(${tint.x}, ${tint.y}, ${tint.z}, ${tint.w})", 20.0, 126.0, color = white)
    val stage = fline {
        rect(0.0, 0.0, 320.0, 96.0)
        color = vec(0.33, 0.33, 0.33, 1.0)
        caption = title
    }
    val disc = fline {
        circle(x, y, radius)
        filled = true
        stroked = false
        color = vec(gray, gray, gray, tint.w.toDouble())
        caption = values
    }
    // A swatch of the tint as picked, before it becomes a grey.
    val swatch = fline {
        rect(0.0, 126.0, 12.0, 12.0)
        filled = true
        color = vec(tint.x.toDouble(), tint.y.toDouble(), tint.z.toDouble(), tint.w.toDouble())
        caption = tintValues
    }
    // TRAILS dashes the outline.
    val rim = fline { circle(x, y, radius) }
    val outline = if (trails) rim.byDashing(dashLength = 4f, gapLength = 3f) else [rim]
    for (piece in outline) piece.color = white

    lines([stage, disc, swatch] + outline, channel = "preview", framing = LinesFraming.fixed(-4.0, -32.0, 328.0, 176.0))
}

controlGroup("surface") {
    slider("bloom", min = 0.0, max = 1.0, step = 0.01, initialValue = bloom) {
        bloom = it
        updatePreview()
    }
    vec2Control("wind", initialValue = wind, xRange = -1.0 to 1.0, yRange = -1.0 to 1.0, step = 0.05) {
        wind = it
        updatePreview()
    }
    checkbox("trails", initialValue = trails) {
        trails = it
        updatePreview()
    }
    stringInput("label", initialValue = label) {
        label = it
        updatePreview()
    }
    colorPicker("tint", initialValue = tint) {
        tint = it
        updatePreview()
    }
}
// Cached controls may invoke callbacks during setup; draw once more after all are restored.
updatePreview()

println("mixed controls ready")
```

This pattern is good for surfaces that combine parameter editing with a compact readout:

- small simulation controls
- animation parameters
- quick scene presets
- reusable demo boxes

### Sequencer controls: multisliders, grids, ranges and menus

These controls take their names and ideas from Max objects:

- `multiSlider(...)` is a bank of bars you draw by sweeping across them, like Max's `multislider`. A fast sweep fills every bar it passes.
- `matrix(...)` is a grid of cells, like `matrixctrl`. A press advances a cell to its next state, and dragging paints that state across every cell you cross. Cells are on or off by default; pass `states = 4` and each cell cycles through 0 to 3. State 0 is black and the others are equally spaced colours.
- `rangeSlider(...)` picks an interval, like `rslider`. Drag a thumb to move one end, or drag between the thumbs to move both.
- `menu(...)` picks one of a list of strings, like `umenu`.

The first three return a handle with a **playhead**: a position the box writes and you only see. It never calls your callback and is never saved, so you can set it on every frame. Here a `loop` reads the step off the clock each frame, so it never drifts:

<!--
FIELD_TEST
id: docs.visualizers.controls.sequencer
runner: backdoor-box
tags: [docs, visualizers, controls, multislider, matrix, range, menu]
timeoutSec: 45
waitSec: 0.5
expect:
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=kotlin video="assets/visualizers-sequencer.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="4" fps="20" timeout="180" w="900" embed=true name="sequencer" alt="a sequencer surface in one output channel. VELOCITY is a bank of sixteen cyan bars in a sine-shaped curve; PATTERN is a four-by-sixteen grid with cells in red, green and blue on black; BAND is a two-thumb range slider from 200 to 900; WAVE is a drop-down reading saw. An orange playhead steps left to right across the bars and the grid columns together while an orange tick sweeps along the band track"}
:::static
var velocity = 16 { i -> 0.5 + 0.4 * Math.sin(i * 0.6) }
var pattern = 4 { r -> 16 { c -> if ((c + r * 3) % 8 == 0) 1 + (c / 4) % 3 else 0 } }
var band = 200.0..900.0
var wave = "saw"

lateinit var steps: ArrayControlHandle<List<Double>>
lateinit var grid: ArrayControlHandle<List<List<Int>>>
lateinit var range: ArrayControlHandle<ClosedFloatingPointRange<Double>>

controlGroup("sequencer") {
    steps = multiSlider("velocity", count = 16, initialValues = velocity) { velocity = it }
    grid = matrix("pattern", rows = 4, columns = 16, states = 4, initialValue = pattern) {
        pattern = it
        print(it.h)
    }
    range = rangeSlider("band", min = 20.0, max = 2000.0, initialValue = band) {
        band = it
        print(it.h)
    }
    menu("wave", ["sine", "saw", "square", "noise"], initialIndex = 1) { _, name ->
        wave = name
    }
}

// Eight steps a second, read off the clock every frame.
val start = AnimationClock.nowSeconds()
loop {
    val step = ((AnimationClock.nowSeconds() - start) * 8).toInt()
    steps.playhead(step % 16)
    grid.playhead(step % 16)
    range.playhead(20.0 + (step % 64) / 63.0 * 1980.0)
}
```

A playhead on a multislider or matrix is a bar or column index, and a negative one hides it. On a range slider it is a value on the track.

### The same controls, on a dial

Pass `polar = true` to draw any of the three around a circle. A step sequence is a loop, and the dial shows that: the last step sits next to the first.

- On a polar `multiSlider`, the angle picks the bar and the distance from the centre sets its value. A sweep across the top goes the short way round.
- On a polar `matrix`, rows are rings (row 0 is the outermost) and columns are sectors running clockwise from twelve o'clock. The playhead lights a whole sector.
- On a polar `rangeSlider`, the track is the whole circle, and `min` and `max` meet at the top. The band runs clockwise from `start` to `endInclusive` and may wrap through the top. Drag inside it to turn the whole band.

On a dial a range means an arc, and `value in band` follows it. Use it for values that are already circular: a phase, a hue, a window into a loop.

<!--
FIELD_TEST
id: docs.visualizers.controls.sequencer-polar
runner: backdoor-box
tags: [docs, visualizers, controls, multislider, matrix, range, polar]
timeoutSec: 45
waitSec: 0.5
expect:
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=kotlin video="assets/visualizers-sequencer-polar.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="4" fps="20" timeout="180" w="1200" embed=true name="sequencer-polar" alt="three dials side by side. VELOCITY draws sixteen cyan wedges of different lengths around a hub; PATTERN draws four rings of sixteen sectors with a few cells lit red, green and blue; BAND is a cyan circle whose bright arc runs clockwise from 1700 through the top to 400, with a tick at twelve o'clock labelled 2000 | 20.00. An orange sector sweeps clockwise around the first two dials together while an orange tick travels around the band"}
:::static
var velocity = 16 { i -> 0.5 + 0.4 * Math.sin(i * 0.6) }
var pattern = 4 { r -> 16 { c -> if ((c + r * 3) % 8 == 0) 1 + (c / 4) % 3 else 0 } }
var band = 1700.0..400.0 // wraps through the top

lateinit var steps: ArrayControlHandle<List<Double>>
lateinit var grid: ArrayControlHandle<List<List<Int>>>
lateinit var range: ArrayControlHandle<ClosedFloatingPointRange<Double>>

controlGroup("dial", columns = 3) {
    steps = multiSlider("velocity", count = 16, initialValues = velocity, polar = true) { velocity = it }
    grid = matrix("pattern", rows = 4, columns = 16, states = 4, initialValue = pattern, polar = true) { pattern = it }
    range = rangeSlider("band", min = 20.0, max = 2000.0, initialValue = band, polar = true) {
        band = it
        print(100.0 in it)
    }
}

val start = AnimationClock.nowSeconds()
loop {
    val step = ((AnimationClock.nowSeconds() - start) * 8).toInt()
    steps.playhead(step % 16)
    grid.playhead(step % 16)
    range.playhead(20.0 + (step % 64) / 63.0 * 1980.0)
}
```

### Recording a gesture

`gesture(...)` is an XY pad that remembers what you did with it. A plain drag works like `vec2Control(...)`, and the callback gets each position. ++shift++-drag records a take: the whole stroke and its timing, kept with the box like any other control value. On a phone, tap **rec**, then draw. The trail of the take stays on the pad.

The box controls playback. `at(seconds)` returns the position at a given time in the loop,
interpolating between recorded samples; `playhead(seconds)` shows that position on the pad. Read
both from the clock in a `loop` and playback continues even with the browser closed. `initialTake`
gives the pad something to play before you record: here it is a figure eight:

<!--
FIELD_TEST
id: docs.visualizers.controls.gesture
runner: backdoor-box
tags: [docs, visualizers, controls, gesture, vec2]
timeoutSec: 45
waitSec: 0.5
expect:
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=kotlin video="assets/visualizers-gesture.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="4" fps="20" timeout="180" w="600" embed=true name="gesture" alt="an XY pad headed MOVE with the readout 2.0 s take and a rec button. A faint figure-eight trail fills the pad, and an orange ring travels round it, tracing the eight once every two seconds"}
:::static
var p = Vector2f(0f, 0f)
lateinit var pad: GestureHandle

// A figure eight to start from; shift-drag on the pad to record your own.
val eight = 64 { i ->
    val a = i / 63.0 * 2 * Math.PI
    i / 63.0 * 2.0 to Vector2f((0.8 * Math.sin(a)).toFloat(), (0.6 * Math.sin(2 * a)).toFloat())
}

controlGroup("gesture") {
    pad = gesture("move", initialTake = eight) { p = it }
}

val start = AnimationClock.nowSeconds()
loop {
    val t = AnimationClock.nowSeconds() - start
    pad.at(t)?.let { p = it }
    pad.playhead(t)
}
```

`p` follows your finger while you drag and the take otherwise. Use it for anything with two axes: a camera, a pan and a filter, a point in a preset space.

To edit a take key by key, bake it into keyframe lanes with `bakeGesture(pad)`, and send the edited lanes back with `pad.setTake(x, y)`: see [From a performed gesture](keyframe_editor.md#from-a-performed-gesture).

### Recording a slider into keyframes

A gesture records an XY pad take, kept on the pad, which you bake into keyframes afterwards with `bakeGesture`. `recordToggle` records a single control straight into a keyframe curve. In the presets example below, `recordToggle("size")` adds a **rec size** button. Press it, move the size slider, and press it again: what you played becomes a [keyframe curve](keyframe_editor.md) named `size`, opened under the panel. The take is thinned to the keys needed to stay within half a percent of the slider's range, so a three-second up-down-up sweep of 62 slider changes comes back as 35 keys you can edit, not one per mouse event.

To play the curve back into the slider, read it in a `loop` and hand it to `playControl`:

```diffstatic {data-lang=kotlin}
val take = keyframes(name = "size")
val start = System.nanoTime()
loop {
    val t = ((System.nanoTime() - start) / 1e9) % 2.0
    take.setTime(t)
    playControl("size", take, t, channel = "look")
}
```

```diffstatic_runner {data-lang=kotlin capture="ui" region="box" capture-box="record_toggle" clip-at-end="true" video="assets/visualizers-record-toggle.mp4" fps="12" transcript="../../dev_docs/agents/transcripts/docs_capture/record_toggle.yaml" padding="8" wait="0" timeout="240" embed=true hidden=true name="record-toggle" alt="The presets panel. The pointer presses rec size, sweeps the size slider up, back down and up again while the blue circle grows and shrinks, presses rec size again, and a keyframe curve named size opens under the panel with its keys along the up-down-up sweep."}
ui.waitForSelector(".field-slider-visual", 8000.0)
ui.eval("document.body.classList.add('mode-no-editor'); return true")
ui.pause(300)

// Presses the panel button whose label contains `label`, with the real pointer.
fun press(label: String) {
    val c =
        ui.eval(
                """
        const row = [...document.querySelectorAll('.field-button')].find(b => b.textContent.toLowerCase().includes('$label'));
        if (!row) return 'missing';
        // The row carries the label; the pressable part is the HOLD button inside it.
        const b = row.querySelector('button') || row;
        const r = b.getBoundingClientRect();
        return [r.left + r.width / 2, r.top + r.height / 2].join(',');
    """,
            )
            .toString()
            .trim('"')
    check(c != "missing") { "no '$label' button" }
    val (x, y) = c.split(',').map { it.toDouble() }
    ui.moveMouse(x, y, 6)
    ui.mouseDown()
    ui.pause(80)
    ui.mouseUp()
}

fun point(fraction: Double): Pair<Double, Double> {
    val c =
        ui.eval(
                """
        const r = [...document.querySelectorAll('.field-slider-visual')].map(e => e.getBoundingClientRect()).find(r => r.width > 0);
        return [r.left + r.width * $fraction, r.top + r.height / 2].join(',');
    """,
            )
            .toString()
            .trim('"')
            .split(',')
            .map { it.toDouble() }
    return c[0] to c[1]
}

// Record one slow sweep of the size slider: up, back down, and up again.
press("rec size")
ui.pause(300)
val start = point(0.33)
val hit =
    ui.eval(
            "const e = document.elementFromPoint(${start.first}, ${start.second}); return [e?.tagName, e?.className?.baseVal || e?.className, !!e?.closest('.field-slider-visual'), window.innerWidth, window.innerHeight].join(' / ')",
        )
        .toString()
check("true" in hit) { "slider start is covered at $start: $hit" }
val span = point(0.88).first - start.first
ui.moveMouse(start.first, start.second, 8)
ui.mouseDown()
for (step in 1..36) {
    val t = sin(step / 36.0 * 1.5 * Math.PI)
    ui.moveMouse(start.first + span * t * t, start.second, 1)
    ui.pause(70)
}
ui.mouseUp()
ui.pause(200)
press("rec size")
ui.moveMouse(8.0, 8.0, 6)
ui.pause(4000)
check(ui.eval("return !document.querySelector('.field-control-tooltip:not([hidden])')").toString() == "true")
val after =
    ui.eval(
            "return [...document.querySelectorAll('.field-slider')].find(e => e.getBoundingClientRect().width > 0).dataset.value",
        )
        .toString()
check(after.trim('"').toDouble() > 0.8) { "the sweep did not move size: $after" }
```

`playControl` moves the slider and runs its callback, so the playback drives whatever the slider drives. `recordControl(label, channel)` is the same recording without the button: it returns a recording whose `stop()` writes the curve. If you run a box that arms the same control again, the new recording starts and the earlier one stops listening, keeping the samples it gathered.

### Presets and morphing

`presetBar(keys)` adds a preset bar over a [`KeyframeScope`](keyframer_examples.md): a preset is a keyframer key. Declare the values as delegated locals (`var size by keys.slider(0.4, 0.1..1.0)`) and add them to the group with `keys.controls()`, as in [One value shared by a local, a control and a key](keyframer_examples.md#one-value-shared-by-a-local-a-control-and-a-key). Here two keys, `calm` and `storm`, are saved the first time the box runs, so there is something to morph between straight away:

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-preset-bar.png" capture="box" open-outputs="true" wait="2.0" w="700" embed=true name="controls-preset-bar" alt="A control group: a size slider at 0.40, an offset pad, a blue tint colour picker, a ring checkbox, then a row with a preset name field reading storm and store and recall buttons, a row of calm and storm buttons, a preset morph slider at 0, a rec size button and a MIDI learn button. Below it a dark square holding a blue circle up and to the right of centre"}
:::static
val keys = KeyframeScope()
var size by keys.slider(0.4, 0.1..1.0)
var offset by keys.vec2(Vector2f(0.5f, 0.4f))
var tint by keys.color(Vector4f(0.2f, 0.6f, 1f, 1f))
var ring by keys.checkbox(false)

fun draw() {
    val radius = (20 + size * 60).toInt()
    val cx = 110 + (offset.x * 60).toInt()
    val cy = 90 - (offset.y * 50).toInt()
    val disc = fline {
        circle(cx, cy, radius)
        filled = true
        stroked = false
        color = Vector4f(tint)
    }
    val outline = fline {
        circle(cx, cy, radius)
        thickness = 6.0
        color = vec(1.0, 1.0, 1.0, 1.0)
    }
    // Keep the frame fixed while the controls move or resize the circle.
    val figure: List<FLine> = if (ring) [disc, outline] else [disc]
    lines(
        figure,
        channel = "main",
        w = 220.0,
        h = 180.0,
        framing = LinesFraming.fixed(0.0, 0.0, 220.0, 180.0),
    )
}
keys.onChange { draw() }

val dir = presetDirectory("look")

// Two keys to start from, written once; after that the stored ones are used.
if (keys.savedKeyNames(dir).isEmpty()) {
    keys
        .Key("size" to 0.25, "offset" to Vector2f(-0.5f, 0.3f), "tint" to Vector4f(0.2f, 0.6f, 1f, 1f), "ring" to 0f)
        .save(dir.resolve("calm"))
    keys
        .Key("size" to 0.95, "offset" to Vector2f(0.6f, -0.4f), "tint" to Vector4f(1f, 0.25f, 0.1f, 1f), "ring" to 1f)
        .save(dir.resolve("storm"))
}

controlGroup("look") {
    keys.controls()
    presetBar(keys)
    recordToggle("size")
    midiLearnButton()
}

draw()
```

**store** saves the panel as a key under the name in the field. **recall**, or a key's own button, applies it: the locals change, the controls move and `onChange` runs. **preset morph** blends across the saved keys in name order. With `calm` and `storm`, the morph at 0.5 gives a mid-size purple circle with the ring on. `presetBar` returns the bar, whose `store(name)`, `recall(name)` and `morph(t, between)` do the same from code.

The presets are ordinary key files in `presetDirectory("look")`. For their history, browsing and how each kind of value blends, see [Saving: every save is history](keyframer_examples.md#saving-every-save-is-history), [Browsing saved keys](keyframer_examples.md#browsing-saved-keys) and [What a scope watches](keyframer_examples.md#what-a-scope-watches).

### MIDI learn

`midiLearnButton()` adds a **MIDI learn** button. Press it, touch the control you want, and turn a knob on your controller (or turn the knob first, then touch the control). From then on that knob moves that control. A knob follows the control's own response, so on a logarithmic frequency slider the middle of the knob is the middle of the slider, not 10 kHz. A knob bound to a checkbox switches it on above halfway. Learning a knob that is already bound moves the binding, and the bindings are saved with the box.

`midiLearn(channel)` does the same from code. `bind` attaches a knob by its controller number, `attach` listens to a MIDI input, and `feed` hands it a controller value from anywhere else — a test, an OSC message, or the loop below, which stands in for a knob:

```diffstatic {data-lang=kotlin}
var cutoff = 1000.0
var bright = false
controlGroup("synth") {
    slider("cutoff", 20.0, 20000.0, initialValue = cutoff, law = ControlLaw.LOGARITHMIC) { cutoff = it }
    checkbox("bright", bright) { bright = it }
    midiLearnButton()
}
val midi = midiLearn("synth")
midi.bind("cutoff", cc = 74)
midi.bind("bright", cc = 64)
// What a knob sends; with hardware, midi.attach(MidiDevices.openInput(MidiDevices.inputs().first())).
for (v in [0, 32, 64, 96, 127]) {
    midi.feed(0, 74, v)
    println("CC74 = $v  ->  cutoff ${cutoff.f1}")
}
midi.feed(0, 64, 127)
midi.feed(0, 74, 80)
println("bright = $bright, bindings = ${midi.bindings}")
```

It prints the cutoff at 20, 114, 650, 3705 and 20000 as the stand-in knob goes from 0 to 127: the middle of the knob lands near the middle of the log scale.

To hear hardware, open an input with `MidiDevices` and attach it: `midi.attach(MidiDevices.openInput(MidiDevices.inputs().first()))`, or pass the input to `midiLearnButton(input)`.

The `midi-learn` [template](templates.md#templates-that-come-with-field) (++cmd+t++) is a control group with a MIDI learn button that listens to the first hardware MIDI input while it runs.

### Saying what a control is for: tooltips

Every control takes a `tooltip`: a sentence or two about what the control does, what range is sensible, or what breaks if you push it. Hover over the control (or reach it with Tab) and the text appears under it, headed by the control's full label. A control that has one shows its label with a dotted underline.

```diffstatic {data-lang=kotlin}
var speed = 1.0
var align = 0.5
var cohere = 0.3
var wrap = true
controlGroup("flock") {
    slider(
        "speed",
        0.0,
        5.0,
        initialValue = speed,
        hoverText = "Top speed. Below about 0.3 the flock stalls and stops turning.",
    ) {
        speed = it
    }
    tooltip("Steering weights. They are relative, so doubling all of them changes nothing.") {
        slider("align", 0.0, 2.0, initialValue = align) { align = it }
        slider("cohere", 0.0, 2.0, initialValue = cohere) { cohere = it }
    }
    checkbox("wrap", wrap, hoverText = "Off: birds bounce off the edges instead of reappearing opposite") { wrap = it }
}
```

`tooltip("…") { … }` gives one text to every control declared inside it; a control's own `hoverText` argument wins over the block. The text accepts Markdown, and line breaks are kept. The standalone controls, `syncToProperty`, the sequencer controls, the keyframed `keys.slider(...)` family and the Python `slider(...)` / `checkbox(...)` take the same argument.

The tooltip travels with the control's record, so the touch controller shows it as a line under the label (tap for the rest), and an agent reading a box's controls sees it as `tooltip`. Write one whenever the label alone would leave you guessing which control to move.

### Choosing a file

`fileChooser(...)` is a text field that completes file paths as you type, instead of opening the system's file dialog. Give it a directory to start from and a mask:

```diffstatic {data-lang=kotlin}
var image: File? = null
controlGroup("input") {
    fileChooser(
        "image",
        directory = "~/Pictures",
        mask = "*.{png,jpg}",
        hoverText = "The picture to trace; anything Field can load as an image",
    ) {
        image = it
        println("tracing ${it.name}")
    }
}
```

Type a name and a list of matches drops down under the field: directories first, then files that match the mask, with sizes and dates. Names that start with what you typed come first, then names containing it, then names that hold its letters in order. Use the arrow keys to move through the list. Tab or Enter takes the highlighted entry; a directory opens and a file is chosen. Escape closes the list, and the ▾ button (or ++alt+down++) lists the folder you are in. You can also type a path relative to `directory`, a `~/…` path, or an absolute one, and press Enter. The field turns red when you commit something the chooser would not accept.

A path can also start with any of the `%` names FileManager knows: `%document/…` for this document's `files/` folder, `%project/…` for its project's, and `%textures/…` for a folder registered with `FileManager["textures"] = "~/Pictures"`. Type `%` to list them, each with the folder it points to; a blank field lists them too, under `..`. The field keeps the spelling you chose, so `initialValue = "%textures/wall.png"` still finds the file after the folder is registered somewhere else.

The callback receives an absolute `File` when the chooser accepts a path. By default, a file must exist and match the mask; `mustExist = false` also accepts a new name in an existing directory. The callback runs on every run in which the control holds an accepted path, so `image` is set on the first run from `initialValue`. On later runs it holds the file chosen last, which the group remembers like any other control's value.

- `directory` is read the way file names are everywhere else in Field: blank for this document's `files/` folder, `"%document/…"`, `"%name/…"` for a folder registered with `FileManager`, `"~/…"`, or an absolute path.
- `mask` takes one glob or several: `"*.wav, *.aif"`, `"*.{csv,tsv}"`, or just `"csv"`. Matching ignores case.
- `chooseDirectory = true` picks a folder instead of a file. `mustExist = false` accepts a name that does not exist yet, for something you are about to write. `showHidden = true` lists dot-files without having to type the dot.

`fileUpload(...)` is the other way round: it copies a file *into* Field through the browser, which is what you want on the touch controller or when Field runs on another machine.

### Picture and text slots

`mediaSlots` makes a row of inputs for a box that works with pictures and text. This starts with an
empty picture and a text description; click the picture slot or drop a file on it:

```diffstatic {data-lang=kotlin}
:::static
val inputs = mediaSlots {
    image()
    text("a reference image")
}
inputs.onChange { slots ->
    markdown("chosen", "Image: ${slots[0].label.md}\n\nText: ${slots[1].text.md}")
}
```

`onChange` runs once all slots are filled, then again when an input changes, on its own worker
thread. `image(path)` provides an initial picture, and `tray(folder)` offers a set of pictures to
drag onto slots. Edits survive a box re-run but not a Field restart. See the
[media slots API](reference/output.md#mediaslots-kt) and the
[picture-and-text comparison example](agent_transcripts.md#madp_tetra).

### Choosing the right control

- Use `slider(...)` for one bounded numeric value.
- Use `vec2Control(...)` for direction, position, velocity, or any paired numeric parameter.
- Use `checkbox(...)` for feature toggles and gates.
- Use `stringInput(...)` for names, labels, prompts, and small text parameters.
- Use `colorPicker(...)` for RGBA values stored as normalized `Vector4f` data.
- Use `multiSlider(...)` for a row of values you want to draw rather than set one at a time: steps, envelopes, partials.
- Use `matrix(...)` for patterns: on/off steps, or several states per cell with `states = n`.
- Use `rangeSlider(...)` for an interval, such as a band, a window or a velocity range. Use `polar = true` when the value wraps around, like a phase or a hue.
- Use `menu(...)` for choosing one of a few named options.
- Use `fileChooser(...)` for a file or folder on this machine, chosen by path with completion.
- Use `gesture(...)` for a two-axis movement you want to perform once and loop.
- Use `recordToggle(...)` to perform one control's movement into a keyframe curve, and `presetBar(keys)` to store and morph between whole settings of a panel.
- For a curve over time you shape by hand, an envelope, use the keyframe editor, `keyframes(...)`: see [Keyframes and timelines](funFeatures.md#keyframes-and-timelines).

The `vec2Control(...)` includes an XY pad, a vector line, and magnitude readout, so it works well for motion and layout values where two sliders would hide the relationship between axes.

## Recorded audio: waveform, player, playhead, and navigation

`AudioVisualizer` is the general-purpose recorded-sound view. It combines a waveform and native
browser audio controls, keeps an optional vertical playhead synchronized with playback, and uses
the waveform itself as a navigator:

- click to seek;
- drag to pan;
- use the mouse wheel or `+` / `−` to zoom while keeping the visible playhead fixed on screen;
- ++shift++-wheel to pan;
- double-click or press **all** to restore the complete clip.

If the playhead is outside the visible interval, wheel zoom falls back to the pointer and button or
keyboard zoom falls back to the center. Near the start or end of a recording, boundary clamping may
move the playhead on screen. A completion-style spinner remains over the waveform while a newly
zoomed or panned min/max envelope is loading, so the old waveform cannot be mistaken for the new
view. During playback, crossing the right edge advances the visible interval and places the playhead
slightly inside the new window; crossing the left edge after a backward seek mirrors that behavior.
Set `followPlayhead = false` in [`AudioVisualizerOptions`](reference/visualization.md#audiovisualizer-kt-audiovisualizeroptions) to keep a zoomed interval stationary.
Waveform-envelope requests have a 15-second browser deadline; a stalled service clears the spinner
and reports a timeout instead of leaving the view permanently busy. Any subsequent pan, zoom, or
resize retries normally.

Short sample arrays can be embedded in the page. This example opens zoomed in, with the playhead
parked inside the visible window.

<!--
FIELD_TEST
id: docs.visualizers.recorded-audio
runner: backdoor-box
tags: [docs, visualizers, audio, waveform, player, playhead]
timeoutSec: 45
waitSec: 2.5
expect:
  outputContains:
    - "recorded audio visualizer ready"
  # The inline WAV makes the set-output payload large enough that its acknowledgement can arrive
  # after the backdoor command collector closes. The rendered box capture is the reliable signal.
  allowMissingOutput: true
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-recorded-audio.png" alt="an audio channel headed 'five-second synthetic recording'. A wide cyan waveform block fills the pane, with one vertical amber band about a fifth of the way in marking the playhead. Beneath it: plus, minus and 'all' zoom buttons, the window 0:00.80 to 0:03.50 of 0:05.00, the hint 'wheel zoom at playhead, drag pan, click seek', and a browser audio transport parked at 0:01 of 0:05" wait="2.5" capture="box" open-outputs="true" padding="12" w="1200" h="310" embed=true name="recorded-audio"}
:::static
val sampleRate = 8_000
val seconds = 5.0
val recording =
    FloatArray((sampleRate * seconds).toInt()) { i ->
        val t = i / sampleRate.toDouble()
        val chirp = sin(2.0 * PI * (105.0 * t + 72.0 * t * t))
        val low = 0.34 * sin(2.0 * PI * 47.0 * t)
        val pulse = if ((t * 2.0).toInt() % 2 == 0) 0.16 * exp(-8.0 * (t % 0.5)) else 0.0
        (0.54 * chirp + low + pulse).toFloat()
    }

displayAudioSamples(
    samples = recording,
    sampleRate = sampleRate,
    options = AudioVisualizerOptions(
        width = 1050,
        waveformHeight = 150,
        showPlayhead = true,
        initialStartSeconds = 0.8,
        initialDurationSeconds = 2.7,
        initialPositionSeconds = 1.45,
    ),
    label = "five-second synthetic recording",
)

println("recorded audio visualizer ready")
```

There are three general entry points from a Field box:

```diffstatic {data-lang=kotlin}
// A browser-accessible recording. Add waveformUrl for range-aware server summaries.
displayAudio(
    AudioVisualizerSource(
        audioUrl = "/recordings/long-take.wav",
        waveformUrl = "/analysis/long-take/waveform",
        durationSeconds = 183.4,
        label = "long take",
    ),
)

// Generated or transformed mono samples; encoded as a self-contained PCM16 WAV.
displayAudioSamples(samples, sampleRate = 48_000, label = "synthesis result")

// Short existing recordings. Long files should use URLs instead of inflating box output.
displayAudioBytes(mp3Bytes, mediaType = "audio/mpeg", label = "short field recording")
```

All three return the generated HTML as well as displaying it, so it can be composed into a larger
instrument panel. `AudioVisualizer.renderHtml(...)`, `renderSamplesHtml(...)`, and
`renderBytesHtml(...)` are the receiver-free forms when no implicit Field box is available.

For a Field Audio service representation, use the same component without transferring or decoding
the complete recording just to draw it:

```diffstatic {data-lang=kotlin}
val representation: AssetRepresentation = candidate.proxyRepresentation!!
display(
    "audio",
    representation.audioVisualizerHtml(
        options = AudioVisualizerOptions(showPlayhead = true),
    ),
)
```

That adapter asks the service for a bounded min/max envelope of only the visible interval. Each
source frame contributes to a pixel's minimum or maximum, preserving short transients that simple
sample decimation would miss. Zooming and panning request a new envelope with at most 4096 points;
the audio itself continues to stream from the immutable representation. Set `showPlayhead = false`
for a waveform-only inspection surface.

### Drawing in step with the player: `onTime`

A sync group joins views that live in the browser. To draw from box code (FLines, a Three.js
scene, anything the server makes) in step with the audio, give the player an `onTime` callback. It
is called on the server with the time the player is showing: the cursor while you hover or drag
across the waveform, otherwise the playhead, which reports every animation frame while the audio
plays. The browser keeps the audio clock; the box just reads `t`.

```diffstatic {data-lang=kotlin}
var t = 0.0
displayAudioBytes(
    "%docs/assets/subharmonic_sound/notld-barbara-source.wav".path.toFile().readBytes(),
    options = AudioVisualizerOptions(onTime = { t = it }),
)

loop {
    val x = 40 + t / 13.5 * 900
    lines(
        fline {
            moveTo(x, 0)
            lineTo(x, 80)
        },
        channel = "where",
        w = 980.0,
        h = 80.0,
    )
}
```

Launch the box so the `loop` keeps running. The callback belongs to the run that displayed the
player, and rerunning the box replaces it. [Audio curves](audio_curves.md) uses this to draw a
moving 3D curve under the player.

### Shared time cursors and transport

Audio players and arbitrary time-based views can share a loose, browser-side timeline. Give them
the same `syncGroup`. A component whose local zero is later on the source timeline also gets an
offset; shared time is always `localSeconds + syncOffsetSeconds`.

```diffstatic {data-lang=kotlin}
val group = "nancy-analysis"

display(
    "source",
    representation.audioVisualizerHtml(
        options = AudioVisualizerOptions(
            initialStartSeconds = 18.0,
            initialDurationSeconds = 24.0,
            initialPositionSeconds = 18.0,
            syncGroup = group,
        ),
    ),
)

// Analysis-local 0 s corresponds to source 18 s.
display(
    "analysis",
    analysisDashboardHtml(
        [beats, mono, poly],
        syncGroup = group,
        timeOffsetSeconds = 18.0,
    ),
)
```

The two players below share `syncGroup = "two-players"`; the second holds the source from 1 s, so it is given `syncOffsetSeconds = 1.0`. Pressing play on the first moves both playheads, a second apart in local time:

```diffstatic_runner {data-lang=kotlin capture="ui" region="box" capture-box="sync_group" video="assets/visualizers-sync-group.mp4" fps="12" transcript="../../dev_docs/agents/transcripts/docs_capture/sync_group.yaml" padding="8" wait="0" timeout="240" embed=true hidden=true name="sync-group" alt="Two audio players, source 0 to 4 s and excerpt from 1 s. Play is pressed on the source; gold playheads move across both waveforms together, the excerpt's reading one second less than the source's."}
// Finds the source player's <audio> through the output iframes and returns its play button's page position.
fun playButton(): Pair<Double, Double> {
    val c =
        ui.eval(
                """
        function find(doc, ox, oy) {
            const a = doc.querySelector('audio');
            if (a) { const r = a.getBoundingClientRect(); return [ox + r.left + 24, oy + r.top + r.height / 2]; }
            for (const f of doc.querySelectorAll('iframe')) {
                try { const r = f.getBoundingClientRect(); const hit = find(f.contentDocument, ox + r.left, oy + r.top); if (hit) return hit; } catch (e) {}
            }
            return null;
        }
        const hit = find(document, 0, 0);
        return hit ? hit.join(',') : 'missing';
    """,
            )
            .toString()
            .trim('"')
    check(c != "missing") { "no audio player in the outputs" }
    val (x, y) = c.split(',').map { it.toDouble() }
    return x to y
}
ui.pause(800)
val (x, y) = playButton()
ui.moveMouse(x, y, 8)
ui.pause(200)
ui.mouseDown()
ui.pause(60)
ui.mouseUp()
ui.pause(3500)
```

This synchronizes across separate `display(...)` output documents. Playback publishes a gold
playhead to every joined view; hover publishes a temporary cursor; click publishes a seek; and zoom
or pan publishes a visible time window. The callback protocol is small, and is also available
to handwritten HTML, gesture views and future timeline widgets through parent-window
`CustomEvent`s:

```diffstatic {data-lang=javascript}
const bus = window.parent === window ? window : window.parent

bus.addEventListener("field-time-cursor", event => {
    const { group, time, kind, active } = event.detail
    // kind is "hover" or "playhead"
})

bus.dispatchEvent(new bus.CustomEvent("field-time-seek", {
    detail: { group: "nancy-analysis", source: "my-view", time: 23.75 }
}))
```

`field-time-window` carries `{group, source, start, duration}` and `field-time-transport` reports
`play` / `pause`. Receivers ignore their own `source`, so callbacks can adapt or republish events
without a feedback loop.

### One viewer for functions, sounds and signals

`Fn.plot`, the audio player, `displaySignal` and the analysis views are the same component. They
differ in where the data comes from: samples embedded in the page, an audio envelope, or a
server query per visible window. Give them one `syncGroup` and they share a timeline. Zoom one
and the others follow, hover shows a cursor in all three, and a click in any of them seeks the
audio.

```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-one-viewer.png" alt="Three stacked output panes headed envelope, audio and signal, all spanning 0 to 2 seconds. The envelope pane plots exp(-2.5 t) as a blue curve falling from 1 to near zero, its header chip reading 1024/1024 samples. The audio pane draws the decaying 220 Hz ping as a cyan waveform above a browser transport parked at 0:00 of 0:02, its chip reading click seek, wheel zoom at playhead, drag pan. The signal pane draws the same ping evaluated per window in white, its chip reading envelope and a delta t of 1.25e-4 s" wait="2" capture="box" open-outputs="true" padding="12" w="1200" embed=true name="one-viewer"}
:::static
// One viewer, three sources, one timeline: a decaying 220 Hz ping.
val sync = "one-viewer"
val rate = 8_000
val ping = { t: Double -> sin(2 * PI * 220 * t) * exp(-2.5 * t) }

// 1. Fn.plot: the envelope, samples embedded in the page (resampled live when you zoom in).
with(Functions) {
    val envelope = fn(0.0..2.0, "envelope  exp(-2.5 t)") { t -> exp(-2.5 * t) }
    envelope.plot("envelope", syncGroup = sync, xLabel = "seconds")
}

// 2. displayAudioSamples: the ping itself, playable; click to seek.
displayAudioSamples(
    FloatArray(2 * rate) { ping(it / rate.toDouble()).toFloat() },
    rate,
    channel = "audio",
    label = "the ping, as audio",
    options = AudioVisualizerOptions(width = 760, syncGroup = sync),
)

// 3. displaySignal: the same ping evaluated per visible window on the server.
displaySignal(
    SignalViewer([SignalChannel("ping", ping, -1.0, 1.0)], 0.0, 2.0, sampleStep = 1.0 / rate),
    "signal",
    SignalViewerOptions(
        width = 760,
        label = "the ping, evaluated per window",
        syncGroup = sync,
        viewKey = "one-viewer:signal",
    ),
)
```

The chip in each header says what you are looking at. For the function it is `1024/1024 samples`
until you zoom inside the domain, and then `live · Δx …`, because `Fn.plot` resamples the function
as you zoom. For the signal it is the sampling grid, `envelope · Δt …` or `waveform · Δt …`. The
strip under each plot is the whole domain. It stays dim until you zoom, then marks the visible
window; click or drag it to move. The ripple in the white band is the signal's sampling grid
showing through: at this zoom each bin holds about ten samples, roughly a third of a 220 Hz cycle,
so a bin's min and max rarely land on a peak. Zoom in and it becomes the waveform.

### Beat and pitch analysis views

![Nancy’s source waveform above real beat, pYIN pitch and Basic Pitch note panels.](assets/audio_ai_analysis/synchronized_analysis.png)

Field Audio can show beat and pitch analyses alongside a recording. The full results stay in NPZ
files, while `analysisVisualizationHtml(...)` draws previews on a timeline you can zoom and pan:

- multi-scale tempo curves, onset strength, and beat markers;
- monophonic pYIN pitch and voicing confidence;
- Basic Pitch polyphonic note rectangles and activity summaries.

The [beat and pitch analysis walkthrough](audio_ai_analysis.md#running-all-three-from-one-box) runs
all three jobs on a recording and draws the board.

```diffstatic {data-lang=kotlin}
val client = FieldAudioClient()
client
    .assetByFilename("*Nancy*")
    .thenCompose { asset ->
        val region = AssetRegion(asset.id, startSeconds = 0.0, durationSeconds = 30.0)
        client.submit(multiScaleBeatAnalysis(region, scalesSeconds = [2.0, 4.0, 8.0, 16.0]))
    }
    .thenCompose(client::awaitAnalysis)
    .thenAccept { result ->
        display("analysis", analysisVisualizationHtml(result))
    }
```

Replace the request with `monophonicPitchAnalysis(region)` or
`polyphonicPitchAnalysis(region)` without changing the job/result path. The returned
`AnalysisResult` exposes the complete NPZ representation and, for Basic Pitch, a MIDI artifact.
The visualization endpoint caps previews at 4096 points; zoom and pan never turn the full activation
tensor into a large JSON response.

To compare results, `analysisDashboardHtml(listOf(beats, mono, poly))` lines them up and keeps
zoom, pan, hover and playback together. If you already have an `AnalysisPreview`, use
`analysisPreviewVisualizationHtml(...)` or `analysisPreviewDashboardHtml(...)` to show it without
fetching again. For progress, `fieldAudioJobStatusHtml(accepted, event)` displays one job and
`fieldAudioJobMonitor()` shows the queue.

The [beat and pitch analysis walkthrough](audio_ai_analysis.md) and loadable
`audio_ai_analysis` operation transcript contain the full source → submit → monitor → await →
visualize path.

### Speech embedding phase portraits

The emotion2vec and WavLM views from the [speech walkthrough](audio_ai_speech_embeddings.md):

![The emotion2vec and WavLM views](assets/audio_ai_speech_embeddings/learned_spaces.png)

`speechEmbeddingVisualizationHtml(result)` turns the worker's cached learned-frame preview into two phase
portraits: MDS axes 0×1 and 2×3. The complete 768-dimensional embedding remains in the immutable
NPZ; only a bounded preview crosses into the browser. A strip underneath shows WebRTC voice
activity, dBFS energy, and embedding novelty.

Give the source `AudioVisualizer` and the speech view the same `syncGroup`. Audio playback moves a
marker through both portraits; hovering either portrait publishes the nearest frame time; clicking
seeks the player. The view also listens to `field-time-window`, so the waveform's visible interval
stays saturated while the rest of the embedding path recedes. These are the same general
`field-time-cursor`, `field-time-seek`, and `field-time-window` callbacks used by the timeline
analysis views.

```diffstatic {data-lang=kotlin}
val sync = "field-recording-speech"
display(
    "source",
    audio.audioVisualizerHtml(
        options = AudioVisualizerOptions(syncGroup = sync),
    ),
)

client.submit(wavlmBasePlusEmbeddingAnalysis(region, layer = 6)).thenCompose(client::awaitAnalysis).thenAccept { result
    ->
    display("WavLM", speechEmbeddingVisualizationHtml(result, syncGroup = sync))
}
```

Use `speechEmbeddingDashboardHtml(listOf(emotion2vec, wavlm), syncGroup = sync)` to compare both
models on one playhead. `speechEmbeddingPreviewVisualizationHtml(...)` and
`speechEmbeddingPreviewDashboardHtml(...)` are the no-fetch counterparts. The complete
[speech-reactive embedding walkthrough](audio_ai_speech_embeddings.md) and
`audio_ai_speech_embeddings` transcript show import → submit → monitor → await → audition.

For a programmable local-neighbourhood projection, prefer
`client.speechEmbeddingSmileTsnePreview(result, poolMillis = 500.0, hopMillis = 40.0)`. It downloads
the result's binary MessagePack tensor, selects the requested time range before float16 expansion,
mean-pools 500 ms of evidence around each point, and runs fixed-seed t-SNE inside Field using Smile.
The independent 40 ms hop produces 25<!--derive: 1000/40--> points per second, just above a 24 fps display. Both values
round to the model's native 20 ms grid; omit them to retain the original 50 Hz vectors. Pooling occurs
before `maxFrames` sampling, and the visualizer header reports the effective pool, hop, distance, and
projected frame count. The returned `AnalysisPreview` goes directly into the no-fetch visualizers.
Exact classical MDS remains available through
`speechEmbeddingSmilePreview`; both paths support cosine and Euclidean distance without rerunning
the neural analysis.

### Short-time spectral phase portraits

Three distance spaces from the [spectral walkthrough](audio_ai_spectral_embeddings.md):

![Three distance spaces](assets/audio_ai_spectral_embeddings/spectral_spaces.png)

`spectralEmbeddingPreviewVisualizationHtml(preview)` uses the same two phase portraits and shared
time bus for a Field-owned MDS or t-SNE projection of mel, log-mel, or MFCC frames. The lower strip
shows energy, mel-distribution flux, and spectral centroid; path opacity follows normalized flux.
Hovering reports time, energy, flux, centroid, and flatness, and clicking seeks any linked audio
visualizer.

One `analysis.embed_spectral` result contains all three representations, so decode once and create
several views without another job:

```diffstatic {data-lang=kotlin}
client
    .analysisPreview(result.id)
    .thenCombineAsync(
        client.spectralEmbeddingFrames(
            result,
            durationSeconds = 10.0,
            poolMillis = 200.0,
            hopMillis = 40.0,
        ),
    ) { preview, frames ->
        [
            SpectralEmbeddingDistance.MEL_WASSERSTEIN,
            SpectralEmbeddingDistance.LOG_MEL_COSINE,
            SpectralEmbeddingDistance.MFCC_EUCLIDEAN,
        ].map { distance ->
            preview.withSpectralProjection(frames.tsne(distance = distance, dimensions = 4))
        }
    }
    .thenAccept { previews ->
        display("spaces", spectralEmbeddingPreviewDashboardHtml(previews, syncGroup = "recording"))
    }
```

The [short-time spectral walkthrough](audio_ai_spectral_embeddings.md) takes a recording through
analysis and projection into all three spaces, then lets you listen while exploring them.

### Instrument-labelled transcription

A recording and its recovered notes from the [MuScriptor walkthrough](audio_ai_muscriptor.md):

![A recording and its recovered notes](assets/audio_ai_muscriptor/piano_roll.png)

The same `analysisVisualizationHtml` viewer recognizes `analysis.transcribe_music` results as a
MuScriptor piano roll. Note colour follows the recovered instrument group; the two lower lanes show
active polyphony and onset count. It uses the same `syncGroup` time bus as the waveform, beat,
pitch, speech-space, and spectral-space views, so playback, hover, seek, zoom, and pan stay aligned.

```diffstatic {data-lang=kotlin}
val sync = "recording-to-score"
display(
    "source",
    audio.audioVisualizerHtml(
        options = AudioVisualizerOptions(syncGroup = sync),
    ),
)
display(
    "score",
    analysisVisualizationHtml(
        transcription,
        syncGroup = sync,
    ),
)
```

The [MuScriptor walkthrough](audio_ai_muscriptor.md) follows a recording through transcription,
the synchronized display and MIDI export.

The same visualizer can begin with sound generated inside Field. `renderPatWav`, `renderDirtWav`,
`renderDoughWav`, `renderFaustWavAsync`, and `recordSonicPiWav` all produce a
`RenderedAudioFile`; `client.analyzeRenderedAudio(render)` imports it and returns a
`RenderedAudioAnalysis` whose `visualizationHtml()` joins the playable waveform and every analysis
lane on one sync group. The [render-to-analysis walkthrough](audio_render_analysis.md) and
`audio_render_analysis` transcript show all five paths through submission and progress monitoring.

### Corpus neighbour microscope

Retrieved neighbour windows from the [corpus walkthrough](audio_ai_corpus_microscope.md):

![Retrieved neighbour windows](assets/audio_ai_corpus_microscope/neighbours.png)

`corpusMicroscopeHtml(preview, queryAudio)` composes the same general `AudioVisualizer` into a
source-relative A/B board. Each neighbour retains its real asset and source timestamp, but every
player uses `syncOffsetSeconds = -segment.startSeconds`; shared time zero is therefore the start of
the selected window even when two windows come from different recordings. Hover, zoom, seek and
playhead callbacks remain ordinary `field-time-*` events.

The board adds no waveform transport of its own. It supplies exact ranges, grouped distance bars,
and the immutable query-to-neighbour splice preview returned by Field Audio. That makes it useful as
a general pattern for comparing aligned excerpts: produce a `CorpusPreview`, choose the query WAV
representation, and let the range-aware player request only the visible envelopes.

The [corpus microscope walkthrough](audio_ai_corpus_microscope.md) shows how to index a collection
and compare a passage with its neighbours.

### Waveform-summary endpoint contract

This player fetches its envelopes from the live Field Audio waveform endpoint.

![Service waveform envelopes of a Pat Dirt render](assets/audio_render_analysis/service_waveform.png)

`AudioVisualizer` is not coupled to Field Audio. Any HTTP service can provide `waveformUrl`. The
visualizer adds these query parameters whenever its visible interval changes:

```diffstatic {data-lang=text}
start_seconds=12.5&duration_seconds=4.0&points=960
```

The endpoint returns one min/max envelope per channel:

```diffstatic {data-lang=json}
{
  "start_seconds": 12.5,
  "duration_seconds": 4.0,
  "sample_rate": 48000,
  "channels": 2,
  "point_count": 960,
  "minimum": [[-0.4, -0.2], [-0.3, -0.1]],
  "maximum": [[0.5, 0.3], [0.4, 0.2]]
}
```

Each channel array must contain `point_count` values. The two-value arrays above are
abbreviated. Keep the response cacheable: the component aborts stale requests while
the user pans and asks for a fresh, pixel-sized envelope after zooming or resizing.

## Signal and synth visualizers

Field's synth layer has HTML and SVG views for audio patches, scopes, envelopes and compressors.
They appear in an output panel, with room to show more than fits beside a line of code.

<!--
FIELD_TEST
id: docs.visualizers.signal-panels
runner: backdoor-box
tags: [docs, visualizers, synth, signal, scope]
timeoutSec: 45
waitSec: 1.5
expect:
  outputContains:
    - "signal visualizers ready"
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/visualizers-signal-panels.png" alt="four synth panels in amber and blue on black. 'audio' pairs a dense stereo waveform at peak 0.858, rms 0.382 with a spectrum whose harmonics march up to a broad shelf past 5 kHz. 'scope' shows the same pair after filtering: a smaller waveform at peak 0.355 and a spectrum whose partials die away by 5 kHz. 'env' draws an ADSR, the orange gate dropping partway across and the blue level decaying after it, tagged RELEASE, lvl 0.401. 'comp' overlays an amber signal swelling into a compressor's blue gain-reduction curve, tagged GR 18.5 dB, threshold -18.0 dB, ratio 6.00:1" wait="1.5" capture="box" open-outputs="true" padding="8" w="1200" h="350" trim=true embed=true name="signal-panels"}
:::static
val sampleRate = 48_000f
val frames = 512
val cycles = 16
val out = FloatArray(frames)

fun renderSignal(signal: Signal) {
    repeat(cycles) {
        signal.render(out, frames, SynthContext(sampleRate, frames))
    }
}

val audioScope = (saw / FreeVerb()).scope()
renderSignal(audioScope)

val monoScope = (saw / MoogLadder(cutoff = 900.p)).scope()
renderSignal(monoScope)

val g = Gate().also { it.open() }
val env = ADSR(gate = g, release = 0.4.p)
renderSignal(env)
g.close()
renderSignal(env)

val comp = Compressor(threshold = (-18).p, ratio = 6.p)
comp.input = saw * 0.35
renderSignal(comp)

println("signal visualizers ready")
display("audio", audioScope.summaryHtml(widthPx = 560, waveformHeightPx = 72, spectrumHeightPx = 72))
display("scope", monoScope.summaryHtml(widthPx = 560, waveformHeightPx = 72, spectrumHeightPx = 72))
display("env", env.stateSvg())
display("comp", comp.stateSvg())
```

Good things to know here:

- `patch.summaryHtml()` gives you a panel view of an audio patch.
- `patch.liveSummary(...)` and `scope.liveSummary(...)` keep those panels moving while audio is running.
- `scope.summaryHtml()` and `stereoScope.summaryHtml()` render wave/spectrum-style panels when you want a snapshot instead.
- `env.stateSvg()` and `comp.stateSvg()` are compact SVG views for modulators / processors.
- `noteProcess.pianoRollSvg()` is great when you want the piano roll in an output area instead of inline in the editor.

Choose the view that gives your patch or signal enough room.

## Choosing between inline and display

Here is the practical rule of thumb:

- If the visual explains one line of code, put it inline on a stack mark (ᛟ, **Insert Stack Mark**).
- If the visual explains a whole box or deserves interaction, put it in `display(...)`.
- If the thing is large and structural, use `tree(...)`, `column(...)`, or `.h2`.
- If the thing is tiny and human-readable, `.h` is often perfect.

`histogram(...)` and `history(...)` return the value they were given, so you can leave them in a computation while you debug it.

All of these tools compose. One box can have a little inline history, a piano roll, a browser in one output channel, and a control surface in another. Field is very happy when code is also an interface.

*The public declarations used on this page are listed, with their KDoc, in the codebase reference: [`ValueVisualizer.kt`](reference/visualization.md#valuevisualizer-kt), [`ImagingVisualizer.kt`](reference/visualization.md#imagingvisualizer-kt), [`plotly.kt`](reference/visualization.md#plotly-kt). Start from [what's already in the box](reference/index.md).*

## See also

[Patchy](patchy.md) opens a layered painting editor inside a box output.

## API reference

Implementation and parameter details for the helpers used above:

- [`GltfSupport`](reference/graphics.md#simplegltfsupport-kt-gltfsupport)
