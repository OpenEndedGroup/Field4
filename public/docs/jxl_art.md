# JPEG XL art: pictures from decision trees

Each of the first nine pictures below comes from a JPEG XL file of between 29 and 218 bytes.
Each file holds a small decision tree that tells the decoder how to guess each pixel from the
pixels it has already drawn. Every guess is exactly right, so the tree alone makes the picture. The pieces come from the [JPEG XL art gallery](https://jpegxl.info/art/), where artists
write these trees by hand in the text language of libjxl's `jxl_from_tree` tool.

Field reads that language. `jxlArt(text)` decodes a tree into an [`Img`](imaging_examples.md#the-value-type),
and `JxlArtGallery` holds thirty-five published pieces with their authors' names:

```diffstatic_runner {data-lang=kotlin screenshot="assets/jxl_art/gallery.png" scale="1.5" wait="2" capture="box" open-outputs="true" padding="20" timeout="180" alt="Nine pictures in a three by three grid: a tropical sunset with a large translucent X over it, a painterly sunset in blue and yellow, rainbow-coloured stepped blocks, pastel Sierpinski triangles over a dark gradient, pink and violet hearts, pink crystal cliffs, gold diagonal tubes, blue steps and a striped diagonal weave"}
:::static
val pieces = JxlArtGallery.pieces.take(9)

showImgGrid(
    *pieces.map { "${it.title.substringBefore(" with ").substringBefore(" in the ")}, ${it.bytes} B" to it.render() }.toTypedArray(),
    columns = 3,
    cellSide = 260,
)
println(pieces.joinToString("\n"))
```

![](assets/jxl_art/gallery.png)

The tropical sunset is Jon Sneyers' *Tropical Island Sunset with JXL logo overlay* (2021), two
layers of 2048×1024 pixels in 218 bytes. The others are by Jon Sneyers and jjido. Each decodes in
Field to exactly the samples that libjxl's own decoder produces from the real file.

## A tree with one leaf

A tree is a list of tokens. `- Set 128` is a leaf: "this pixel is 0 plus 128". A tree that is a
single leaf paints every pixel of every channel 128, a flat grey. `if c > 0` is a test: the next
subtree is used where it holds, the one after it where it does not. Here `c` is the channel
(0 red, 1 green, 2 blue), so this tree paints a colour:

```diffstatic {data-lang=text}
if c > 1
  - Set 200
  if c > 0
    - Set 80
    - Set 255
```

Things get interesting as soon as a leaf can refer to a pixel we've already drawn. In place of
`Set`, try a predictor that reads a neighbour. `W` is the pixel to the left, `N` the one above,
`NW` and `NE` the diagonals. There are averages and blends of them too. The leaf's number is then added to what the neighbour
holds, so `- W 1` means "one more than the pixel to my left", and a whole row becomes a ramp.

The next figure grows one of the gallery pieces, Jon Sneyers' *Rainbow Cubicles*, one subtree at a
time. `RCT 6` asks for the YCoCg colour space: channel 0 is brightness, 1 and 2 are an orange/blue
and a green/purple colour difference, and `Bitdepth 10` gives each sample the range 0 to 1023.

```diffstatic_runner {data-lang=kotlin screenshot="assets/jxl_art/cubicles_steps.png" scale="1.5" wait="2" capture="box" open-outputs="true" padding="20" timeout="180" alt="Four squares in a row: plain white; grey stepped blocks lit from the left; the same blocks tinted orange on the left fading to blue on the right; and the finished piece with red, yellow, green, blue and violet blocks"}
:::static
val header = "Bitdepth 10\nRCT 6\n"

// Brightness: the average of the left and upper pixels, plus 800.
val one = "if c > 0\n  - Set 0\n  - AvgW+N +800"

// One test turns the overflow into blocks: once N is past 100, average N and NW instead, minus 3.
val two = """
    if c > 0
      - Set 0
      if N > 100
        - AvgN+NW -3
        - AvgW+N +800
""".trimIndent()

// Colour difference 1 (orange to blue): a ramp along each row, falling until x = 700.
val three = """
    if c > 1
      - Set 0
      if c > 0
        if x > 0
          if x > 700
            - W 1
            - W -2
          - Set 1000
        if N > 100
          - AvgN+NW -3
          - AvgW+N +800
""".trimIndent()

// Colour difference 2 (green to purple), a ramp of its own: the finished piece.
// "Rainbow Cubicles", Jon Sneyers, 2022.
val four = """
    Bitdepth 10
    RCT 6
    Width 1024
    Height 1024
    Upsample 1
    Orientation 1

    if c > 1
      if x > 0
        if x > 400
          - W -2
          - W 3
        - Set -500
      if c > 0
        if x > 0
          if x > 700
            - W 1
            - W -2
          - Set 1000
        if N > 100
          - AvgN+NW -3
          - AvgW+N +800
""".trimIndent()

showImgGrid(
    "1 leaf" to jxlArt(header + one),
    "+ if N > 100" to jxlArt(header + two),
    "+ orange/blue" to jxlArt(header + three),
    "+ green/purple" to jxlArt(four),
    columns = 4,
    cellSide = 240,
)
```

![](assets/jxl_art/cubicles_steps.png)

The first tree adds 800 to every average, so it overflows to white within a few pixels. The single
test in the second tree is what makes the blocks. Wherever the pixel above is brighter than 100,
the leaf switches to `AvgN+NW -3`, which copies the row above shifted half a pixel and darkens it a
little, so every bright region slides down and to the right as it fades. Where that fade reaches
100 the first leaf takes over again, and its overflow starts a new bright block. The two
colour-difference subtrees do not look at neighbours' brightness at all: each is a ramp along `x`
that changes slope at one column, which is why the hue sweeps across the picture from left to right.

## What a leaf can look at

A test can ask about more than the channel. `x` and `y` are the position. `N`, `W` and `|N|`,
`|W|` are the neighbours and their sizes. `W-NW`, `NW-N`, `N-NE`, `N-NN`, `W-WW` and `W+N-NW` are
differences, which make edges and slopes testable. `WGH` is the largest recent error of the
weighted predictor, and `Prev`, `PrevErr` and their relatives read the channel decoded before
this one. Leaves choose from fourteen predictors: `Set`, `W`, `N`, `NW`, `NE`, `WW`, `AvgW+N`,
`AvgW+NW`, `AvgN+NW`, `AvgN+NE`, `AvgAll`, `Select`, `Gradient` and `Weighted`.

Because tests can read the neighbours, a tree behaves like the rule of a cellular automaton: each
row is computed from the row above it, and simple local rules make large structures. The clearest
way to see that is to colour each pixel by the leaf that decided it. `renderLeaves()` does that
with one colour per leaf, in the order the leaves appear in the text:

```diffstatic_runner {data-lang=kotlin screenshot="assets/jxl_art/leaves.png" scale="1.5" wait="2" capture="box" open-outputs="true" padding="20" timeout="180" alt="Two pairs of squares. Left pair: pastel Sierpinski triangles, then the same triangles drawn in flat green, grey and gold showing which leaf drew each pixel. Right pair: gold diagonal tubes, then flat blue with green diagonal bars and thin lines where a different leaf fired"}
:::static
// "Interference", Jon Sneyers, 2025.
val interferenceTree = """
    RCT 20
    Bitdepth 10
    Rec2100

    if y > 0
      if c > 1
        - N -1
        if N > 0
          if NW-N > -1
            if N-NE > 0
              - Set 0
              - N 0
            if N-NE > 0
              - N 0
              - Set 0
          if NW-N > 0
            if N-NE > -1
              - NW + 0
              - Set 0
            if N-NE > -1
              - Set 0
              - Set 700
      if c > 1
        - W 1
        if x > 384
          if x > 640
            if c > 0
              - Set 0
              - Set 1
            - Set -1
          - Set -2
""".trimIndent()

// "Reticula", jjido, 2023.
val reticulaTree = """
    Bitdepth 8
    RCT 19
    Orientation 4

    if W+N-NW > -45
      if W+N-NW > 250
        - Select -253
        - Select 2
      - Select 240
""".trimIndent()

val interference = parseJxlArt(interferenceTree)
val reticula = parseJxlArt(reticulaTree)

showImgGrid(
    "Interference" to interference.render(),
    "its leaves" to interference.renderLeaves(),
    "Reticula" to reticula.render(),
    "its leaves" to reticula.renderLeaves(),
    columns = 4,
    cellSide = 240,
)
```

![](assets/jxl_art/leaves.png)

In Jon Sneyers' *Interference* the leaves under `if N > 0` test whether `NW-N` and `N-NE` are
positive (whether the row above is rising or falling at this column). Depending on the result
they copy a neighbour, reset to 0 or jump to 700. That is the rule of the Sierpinski triangle,
and the leaf map shows it drawn by the tree's branches before any colour is added. In jjido's *Reticula* almost every pixel
comes from one leaf, and the thin lines of other colours are the few places where a test flips
and the pattern is redirected.

## Playing with a tree

A tree is short enough to keep in a Kotlin string and put its numbers on sliders. This box puts
four of *Rainbow Cubicles*' numbers on sliders: the brightness test, the darkening step of the
block leaf, and the two columns where the colour ramps change slope. Drag one and the picture is
decoded again:

```diffstatic_runner {data-lang=kotlin screenshot="assets/jxl_art/sliders.png" scale="1.5" wait="3" capture="box" open-outputs="true" padding="20" timeout="180" alt="A box output with a 512 pixel rendering of rainbow stepped blocks and, below it, four sliders labelled edge, fade, orange turn and green turn"}
:::static
var edge = 100.0
var fade = 3.0
var orangeTurn = 700.0
var greenTurn = 400.0

fun draw() {
    val tree = """
        Bitdepth 10
        RCT 6
        Width 512
        Height 512
        if c > 1
          if x > 0
            if x > ${greenTurn.toInt()}
              - W -2
              - W 3
            - Set -500
          if c > 0
            if x > 0
              if x > ${orangeTurn.toInt()}
                - W 1
                - W -2
              - Set 1000
            if N > ${edge.toInt()}
              - AvgN+NW -${fade.toInt()}
              - AvgW+N +800
    """.trimIndent()
    display("main", jxlArt(tree).toPngBytes())
}

draw()
controlGroup("Rainbow Cubicles") {
    slider("edge", min = -200.0, max = 600.0, step = 1.0, initialValue = edge) { edge = it; draw() }
    slider("fade", min = 0.0, max = 20.0, step = 1.0, initialValue = fade) { fade = it; draw() }
    slider("orange turn", min = 0.0, max = 512.0, step = 1.0, initialValue = orangeTurn) { orangeTurn = it; draw() }
    slider("green turn", min = 0.0, max = 512.0, step = 1.0, initialValue = greenTurn) { greenTurn = it; draw() }
}
```

![](assets/jxl_art/sliders.png)

A 512×512 tree decodes in a few milliseconds, so the sliders keep up with the mouse. Raising `edge`
makes fewer, taller blocks; `fade 0` stops them fading, so each block keeps its brightness all the
way down. Since `Width 512` is smaller than the original 1024, a turn column past 512 means the
ramp never turns at all. You can also edit the tree text itself and run the box again: the
parser says which token it did not expect (`Unexpected property: q`).

## The weighted predictor

Most predictors are fixed formulas, but `Weighted` learns. It runs four simpler predictors side
by side, keeps track of how wrong each one has been on the neighbouring pixels, and mixes them
with weights that favour the ones that have been right lately. It is the predictor that does most
of the work when JPEG XL compresses a photograph losslessly. In a tree whose residuals are all
zero it never sees a real photograph, only its own output, and that feedback is where much of the
gallery's organic texture comes from.

Greencube's *Binary trees* is three leaves and 30 bytes. This box keeps the tree and swaps the
predictor in its last leaf:

```diffstatic_runner {data-lang=kotlin screenshot="assets/jxl_art/weighted.png" scale="1.5" wait="2" capture="box" open-outputs="true" padding="20" timeout="180" alt="Four squares: thin black branching horizontal lines on white like a family of binary trees; then plain diagonal hairlines on white for Gradient and for Select; then dense grey branching lines for AvgAll"}
:::static
// "Binary trees", Greencube, 2022.
val original = """
    Bitdepth 2
    Width 1024
    Height 1024
    RCT 1

    if W > -0
      - Gradient -2
      if N > 0
        - Set -250
        - Weighted 166
""".trimIndent()
val predictors = ["Weighted", "Gradient", "Select", "AvgAll"]

showImgGrid(
    *predictors.map { p -> p to jxlArt(original.replace("Weighted", p)) }.toTypedArray(),
    columns = 4,
    cellSide = 240,
)
```

![](assets/jxl_art/weighted.png)

With `Gradient` or `Select` the same tree only draws diagonal hairlines. The branching comes from
the weighted predictor reacting to its own past errors, and `AvgAll`, which also reaches two pixels
away, gives a denser, greyer cousin of it.

## Mutating a tree

Jon Sneyers' *Stairs mutating* is a two-leaf tree:

```diffstatic {data-lang=text}
Bitdepth 8
RCT 13

if W+N-NW > 255
  - W -259
  - AvgW+NW 1
```

Change any number in it and you get a relative. This box mutates two numbers at random, nudging a leaf offset by 1 or 2 or a test value by about
a quarter, and draws eight of the offspring:

```diffstatic_runner {data-lang=kotlin screenshot="assets/jxl_art/mutations.png" scale="1.5" wait="3" capture="box" open-outputs="true" padding="20" timeout="240" alt="Eight squares of blue stepped patterns, some with large staircase blocks and some with fine scale-like texture"}
:::static
import kotlin.random.Random

// "Stairs mutating", Jon Sneyers, 2025.
val parent = """
    Bitdepth 8
    RCT 13

    if W+N-NW > 255
      - W -259
      - AvgW+NW 1
""".trimIndent()

fun mutate(tree: String, random: Random): String {
    val lines = tree.lines().toMutableList()
    // Only tests and leaves carry numbers worth changing; headers stay as they are.
    val numbered = lines.indices.filter { i ->
        val t = lines[i].trim()
        (t.startsWith("if ") || t.startsWith("- ")) && t.substringAfterLast(' ').toIntOrNull() != null
    }
    for (i in numbered.shuffled(random).take(2)) {
        val n = lines[i].trim().substringAfterLast(' ').toInt()
        val nudge = if (lines[i].trim().startsWith("- ")) random.nextInt(1, 3) else abs(n) / 4 + 1
        val sign = if (random.nextBoolean()) 1 else -1
        lines[i] = lines[i].substringBeforeLast(' ') + " " + (n + sign * nudge)
    }
    return lines.joinToString("\n")
}

// A child whose samples all clamp to one value (all black, say) is dead: draw seeds until eight live.
val children = generateSequence(1) { it + 1 }
    .map { seed -> mutate(parent, Random(seed)) }
    .filter { tree -> jxlArt(tree).let { it.max() - it.min() > 0.05f } }
    .take(8)
    .toList()
showImgGrid(
    *children.mapIndexed { i, tree -> "child ${i + 1}" to jxlArt(tree) }.toTypedArray(),
    columns = 4,
    cellSide = 220,
)
children.forEachIndexed { i, tree -> println("child ${i + 1}: " + tree.lines().drop(3).joinToString(" ")) }
```

![](assets/jxl_art/mutations.png)

About one child in three dies: nudging `-259` to `-261`, say, drives every sample below zero and
the square comes out black, so the box skips any child without contrast and draws another seed.
The survivors often find a texture the parent never showed. Change the seeds, or swap in another piece from
`JxlArtGallery.pieces`, and keep the ones you like: each child is still a valid `jxl_from_tree`
program you can paste into the online editor linked below.

## Upsampling, squeezing, palettes and splines

You can grow a tiny piece of pixel art into a soft painting, build up textures at different
scales, work with palettes or paint curves over the picture. Four more header switches give you
these effects.

`Upsample 2`, `4` or `8` decodes a picture at a fraction of its size and lets the decoder enlarge
it with JPEG XL's own upsampling filter, a fixed 5×5 kernel per output pixel that is clamped to
the range of its neighbourhood. A tree that draws hard-edged pixel art at 128×128 comes out as a
soft painting at 1024×1024. Here is a detail of the same tree from Jon Sneyers' *Sierpinski Meteor
Apocalypse (oil on canvas)* (2022) at each factor:

```diffstatic_runner {data-lang=kotlin screenshot="assets/jxl_art/upsample.png" scale="1.5" wait="2" capture="box" open-outputs="true" padding="20" timeout="180" alt="Four close-ups of the same patch, the corner of a pale orange square on a dark stepped edge above blue: at Upsample 1 the pixels are hard square blocks; at 2, 4 and 8 the blocks soften and faint brushed streaks appear in the blue"}
:::static
// "Sierpinski Meteor Apocalypse (oil on canvas)", Jon Sneyers, 2022, without its Upsample line.
val tree = """
    Bitdepth 7
    RCT 13
    Width 128
    Height 128

    if c > 0
    if x > 0
    - W -1
    - W 1
    if W-NW > 0
      if NW-N > 0
        - NW 1
        - NW 0
      - Select 1
""".trimIndent()

// The same 48-pixel patch from each, enlarged by repeating pixels to one scale, so nothing but
// JPEG XL's own filter smooths it.
showImgGrid(
    *listOf(1, 2, 4, 8).map { k ->
        val patch = jxlArt("Upsample $k\n$tree").crop(40 * k, 40 * k, 48 * k, 48 * k)
        "Upsample $k" to patch.upscaleNearest(8 / k)
    }.toTypedArray(),
    columns = 4,
    cellSide = 240,
)
```

![](assets/jxl_art/upsample.png)

`Squeeze` turns on JPEG XL's progressive transform. The encoder halves the picture again and again
into averages and residuals, a pyramid down to 8×8, and the tree predicts those channels instead
of the pixels. The decoder then rebuilds the picture from the pyramid. Because every channel of the
pyramid is a different size, `c`, `x` and `y` mean something new on every level, and simple trees
make blocky, scale-on-scale textures. `DeltaPalette` replaces the three colour channels with one
channel of palette indices. A negative index picks one of 72 fixed colour changes and adds it to
the `AvgAll` prediction of each channel, and an index from 0 up picks a colour from a built-in cube
of 189. With `Squeeze` as well, the tree predicts the pyramid of the index channel.

`Spline` lets you paint a soft stroke on top of any picture: a curve through a few control points,
painted as a trail of Gaussian dots whose colour and width vary along the curve. In the source a
spline is three rows of 32 numbers for the colour, one row for the width and then the points.
Here are nine pieces, labelled with the switches their authors used:

```diffstatic_runner {data-lang=kotlin screenshot="assets/jxl_art/features.png" scale="1.5" wait="2" capture="box" open-outputs="true" padding="20" timeout="240" alt="Nine pictures in a three by three grid: black and white scribbles with a long neck and striped legs; orange stepped triangles above a blue diagonal; blue crackle on black; a many-coloured maze; a red, white and black check; orange slabs with a speckled grey-green band; rainbow brush streaks on white; rainbow stripes with the word PACE in soft white letters; and a face of two glowing eyes and a red, yellow and magenta smile over thin diagonal stripes"}
:::static
val pieces = with(JxlArtGallery) {
    listOf(
        brachiosaurus, sierpinskiMeteorApocalypse, thunderboltsAndLightning,
        cyborgBrain, tablecloth, unexpectedMarbleAndGold,
        waterfallBrushes, peaceFlag, theSmilingFace,
    )
}

fun switches(p: JxlArtProgram): String {
    val f = p.frames.first()
    return listOfNotNull(
        "Upsample ${f.upsample}".takeIf { f.upsample > 1 },
        "Squeeze".takeIf { f.squeeze },
        "DeltaPalette".takeIf { f.deltaPalette },
        "${f.splines.size} splines".takeIf { f.splines.isNotEmpty() },
    ).joinToString(", ")
}

showImgGrid(
    *pieces.map { "${switches(it.program())}, ${it.bytes} B" to it.render() }.toTypedArray(),
    columns = 3,
    cellSide = 260,
)
println(pieces.joinToString("\n"))
```

![](assets/jxl_art/features.png)

Jon Sneyers made the brachiosaurus, the meteor shower, the lightning, the brain, the
tablecloth, the marble and the peace flag. *Waterfall Brushes* is by Haley Halcyon and *the
smiling face* by eis. Taking the splines out of the last two shows what the tree draws and what
the strokes add:

```diffstatic_runner {data-lang=kotlin screenshot="assets/jxl_art/splines.png" scale="1.5" wait="2" capture="box" open-outputs="true" padding="20" timeout="240" alt="Four pictures: six horizontal rainbow stripes, then the same stripes with the word PACE painted across them in soft white letters; thin multicoloured diagonal stripes, then the same stripes with two glowing white eyes and a red, yellow and magenta smile"}
:::static
val withoutSplines = Regex("Spline\\s[\\s\\S]*?EndSpline")

showImgGrid(
    *listOf(JxlArtGallery.peaceFlag, JxlArtGallery.theSmilingFace).flatMap { piece ->
        listOf(
            "${piece.title}: tree only" to jxlArt(piece.tree.replace(withoutSplines, "")),
            "with splines" to piece.render(),
        )
    }.toTypedArray(),
    columns = 4,
    cellSide = 240,
)
```

![](assets/jxl_art/splines.png)

## Filters, colour spaces, hidden channels and grain

There are also switches for filtering the picture, choosing a colour space, giving the tree
extra channels to work with, and adding film grain just as you would to a photograph:

- `Gaborish` and `EPF 1`, `2` or `3` turn on JPEG XL's two loop filters. Gaborish is a gentle 3×3
  blur. EPF smooths each pixel towards those neighbours that look like it and leaves edges alone.
  On a tree's flat colours and hard steps they soften the steps a little.
- `XYB` makes the three channels the tree predicts JPEG XL's perceptual colour space instead of
  RGB: channel 0 is luminance Y, channel 1 the red-green difference X, channel 2 the blue B with Y
  subtracted. `XYBFactors` sets how many tree units make one unit of each, 65536, 4096 and 4096
  by default. `CbYCr` makes them Cb, Y and Cr, the colour space of ordinary JPEG.
- `HiddenChannel 4` adds four extra channels that the tree predicts before the colours, so the
  colours can read them through the `Prev*` properties. They decode, but they are not part of the
  picture.
- `Noise` followed by eight numbers adds film grain. The numbers give its strength from dark to
  bright, and the grain itself comes from a random number generator seeded by the position of
  each 1024-pixel group, so it is the same on every decode.

Here are eleven pieces that use them:

```diffstatic_runner {data-lang=kotlin screenshot="assets/jxl_art/filters.png" scale="1.5" wait="2" capture="box" open-outputs="true" padding="20" timeout="240" alt="Eleven pictures in a four-column grid: green streaks falling like a curtain; a navy sky with a soft yellow glow in the top right corner; the flag of Seychelles; a nearly black square with faint diagonal lines; a grey lace of fine lines; violet and yellow organ pipes; a tartan with Merry Xmas written in glowing strokes; rainbow stripes meeting a diagonal; a blue diagonal beam; vertical coloured stripes; and a bright chequered pattern dissolving into diagonal streaks"}
:::static
val pieces = with(JxlArtGallery) {
    listOf(
        rift, sunInTheSky, flagOfSeychelles, minimalism, brugesLace, theOrgan,
        merryJxlMas, relativelyInteresting, theRocket, corruptionOfOrder, howToTameThisThing,
    )
}

fun switches(p: JxlArtProgram): String {
    return listOfNotNull(
        "Gaborish".takeIf { p.gaborish },
        "EPF ${p.epf}".takeIf { p.epf > 0 },
        p.colorTransform.name.replace("YCbCr", "CbYCr").takeIf { p.colorTransform != JxlColorTransform.None },
        "${p.hiddenChannels} hidden".takeIf { p.hiddenChannels > 0 },
        "Noise".takeIf { p.noise != null },
    ).joinToString(", ")
}

showImgGrid(
    *pieces.map { "${switches(it.program())}, ${it.bytes} B" to it.render() }.toTypedArray(),
    columns = 4,
    cellSide = 220,
)
println(pieces.joinToString("\n"))
```

![](assets/jxl_art/filters.png)

*Rift* is by arborelia, *Sun in the sky* by Tirr, the flag of Seychelles by Lonnie and
*Corruption of order* by Jonnyawsom3; the other seven are Jon Sneyers'. *Merry jXl-mas!* uses
almost everything at once: a squeezed tree over 1920×1080 pixels, eight splines for the letters,
and grain on top.

## Why this is compression

In JPEG XL's lossless modular mode the encoder predicts each pixel and stores only the *residual*, the difference between the real value and
the guess. A good predictor leaves residuals that are mostly zero or close to it, and those cost
very few bits. The tree is the encoder's model of the image: it picks the predictor for each
pixel, and it also picks which statistical context the residual is coded in, so that pixels which
behave alike share one probability table. An encoder builds the tree by searching for the splits
that make the residuals cheapest; an artist writes the tree by hand and lets every residual be
zero.

A zero residual in a context that only ever contains zeros costs nothing at all: the entropy
coder knows it already. So a JXL art file is a header, the tree and almost no image data. The table
lists each gallery piece's file size against the pixels it decodes to:

```diffstatic_runner {data-lang=kotlin screenshot="assets/jxl_art/bytes.png" wait="2" capture="box" open-outputs="true" padding="20" timeout="240" alt="A table with columns piece, author, pixels, leaves, bytes and bits per pixel, listing twenty-four gallery pieces from 22 to 218 bytes, all far below a thousandth of a bit per pixel"}
:::static
val rows = JxlArtGallery.pieces.map { piece ->
    val p = piece.program()
    val pixels = p.canvasWidth.toLong() * p.upsample * p.canvasHeight * p.upsample * p.frames.size
    val leaves = p.frames.sumOf { it.leafCount }
    "| ${piece.title} | ${piece.author} | ${p.canvasWidth * p.upsample}×${p.canvasHeight * p.upsample} | $leaves | ${piece.bytes} | " +
        "%.6f |".format(piece.bytes * 8.0 / pixels)
}

markdown(
    """
    | piece | author | pixels | leaves | bytes | bits per pixel |
    | --- | --- | --- | --- | --- | --- |
    ${rows.joinToString("\n")}
    """.trimIndent(),
)
```

![](assets/jxl_art/bytes.png)

For comparison, an uncompressed 1024×1024 RGB image is 3 MiB, and a good lossless encoding of a
photograph needs several bits per pixel. The bytes column is the size of the file the gallery
publishes. libjxl's `jxl_from_tree` 0.12 writes files within a few bytes of those for the same
sources (the *Tropical Island Sunset* comes out at 217 bytes).

## What is supported

`parseJxlArt` reads everything `jxl_from_tree` accepts. The decoder implements every property and
predictor, including the weighted predictor with libjxl's default parameters, along with `Width`,
`Height`, `Bitdepth`, `RCT` (all 42 reversible colour transforms), `Alpha`, `Orientation`,
`GroupShift` (with the `g` property counting groups the way libjxl does), several layers with
`NotLast`, `FramePos` and `BlendMode`, the four switches `Upsample`, `Squeeze`, `DeltaPalette` and
`Spline`, and the filters, colour spaces and grain of the section before: `Gaborish`, `EPF`,
`XYB` with `XYBFactors`, `CbYCr`, `HiddenChannel` and `Noise`. The output is clamped to the bit
depth and turned into an `Img` with samples from 0 to 1.

`FloatExpBits` is parsed but not applied, and `program.unsupported` lists it when a tree uses it.
It also lists the combinations that are not reproduced: `Upsample` together with layers, alpha or
`FramePos`; `Gaborish`, `EPF`, `XYB`, `CbYCr` or splines together with layers; `Noise` with layers
or `Upsample`; and `HiddenChannel` with `Squeeze`, `DeltaPalette` or `Upsample`. No gallery piece
needs one of them. For those, the [online editor](https://www.januschka.com/jxl-art/) runs the real
libjxl in the browser.

??? aside "How the decoder is checked"
    All 194 pieces in the jpegxl.info gallery were decoded with libjxl 0.12's `djxl` from the files
    the gallery publishes, and the samples compared one by one with `displaySamples()`. On
    2026-12-19, 192 matched exactly, among them every piece that uses `Upsample`, `Squeeze`,
    `DeltaPalette`, `Gaborish`, `EPF`, `XYB`, `CbYCr`, `HiddenChannel` or `Noise`, and ten of the
    twelve spline pieces. *Lovebirds* and *Spliney* differ by one step in 116 and 132 samples (at
    most 0.1%), float rounding in sums of hundreds of overlapping Gaussian dots that is still
    unexplained. On 2026-12-18 the count was 181; the eleven pieces between are the ones above.

    The published files are the reference rather than what today's `jxl_from_tree` writes, because
    the 0.12 release differs from the encoders the artists used in two places: it leaves the delta
    palette out when it squeezes (libjxl has since put it back, "required for JXL art"), and it
    writes a spline quantisation adjustment of 0 whatever the source asks for, which turns the
    letters of *Peace Flag* into one white cloud. Matching also took details of libjxl's decoder:
    upsampled 8-bit pictures need its ordered dither before rounding, splines need the fused
    multiply-adds its compiler makes, EPF divides exactly by its weights rather than with NEON's
    reciprocal estimate, the sRGB curve after XYB is the precise rational polynomial rather than
    the fast cubic, and the grain's random generator is seeded with the frame counted from 1.
    `JxlArtTest` in `src/jvmFastTest` pins the SHA-256 of `djxl`'s samples for every
    `JxlArtGallery` piece, so a change that moves one sample fails the test. The decoder follows
    libjxl's `context_predict.h`, `rct.cc`, `squeeze.cc`, `palette.h`, `stage_upsampling.cc`,
    `stage_write.cc`, `splines.cc`, `stage_gaborish.cc`, `stage_epf.cc`, `stage_ycbcr.cc`,
    `stage_xyb.cc`, `stage_from_linear.cc`, `dec_noise.cc` and `stage_noise.cc` (BSD-3-Clause, the
    JPEG XL Project Authors); the design notes are in `dev_docs/JXL_ART.md`.

## Where to go next

- [Files as pictures](files_as_pictures.md): the other direction, any file's bytes drawn as a picture you can drag until it lines up, and
  picture files broken on purpose.
- [JPEG XL art gallery](https://jpegxl.info/art/) and its [main gallery](https://jpegxl.info/art/big_gallery.html):
  nearly two hundred pieces, each with a link to its source.
- [jxl-art online editor](https://www.januschka.com/jxl-art/): write a tree and see the real
  libjxl decode it, including animation.
- [Imaging and computer vision](imaging_examples.md): the `Img` type these pictures decode to,
  and what you can do with one next.
- [RectSL examples](rectsl_examples.md): another small language that paints pictures, this time
  on the GPU.
- `afield.media.image.parseJxlArt` and `JxlArtProgram` in the
  [imaging reference](reference/imaging.md#jxl-art-kt) for the full API.
