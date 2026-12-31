# Marbling with lines

To marble paper you float drops of ink on a tray of thickened water, draw combs and sticks through
them, and lay a sheet on top to lift the pattern off. Each of those moves is an exact formula for
where every point of the surface goes. Here they act on FLines, so the sheet below is a list of
closed curves. You can print it at any size, plot it, or go back and change the third stroke.

```diffstatic_runner {data-lang=kotlin screenshot="assets/marbling/shawl.png" alt="A sheet of marbled paper in magenta, orange, ochre, cream and dark green: thousands of fine scalloped arches in rows, the rows themselves bent into great S-shaped sweeps" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="12" scale="1.2" embed=true name="marbling-shawl"}
import afield.geometry.marbling.*

val green = hexColor("#12372f")
val bath = marbling(720, 440, paper = hexColor("#f6ecd9")) {
    sprinkle(120, radius = 22, colors = [green], seed = 1)
    sprinkle(130, radius = 22, colors = [hexColor("#d6402b")], seed = 2)
    sprinkle(100, radius = 18, colors = [hexColor("#c2287a")], seed = 3)
    sprinkle(130, radius = 16, colors = [hexColor("#e9cf4a")], seed = 4)
    sprinkle(100, radius = 11, colors = [hexColor("#fbf3dc"), green], seed = 5)
    // there and back sideways, then a fine comb down
    thereAndBack(vec(150, 0), spacing = 48)
    comb(vec(0, 30), spacing = 13)
    // and turned by hand
    for ((x, y, turn) in
        [
            Triple(120, 130, 1),
            Triple(330, 300, -1),
            Triple(540, 130, 1),
            Triple(690, 330, -1),
            Triple(60, 380, -1),
        ]) {
        swirl(x, y, angle = 1.6 * turn, radius = 150)
    }
}
showImg(bath.raster(1080, samples = 3), maxSide = 1080)
```

Turkish marblers call this one *taraklı şal*, a combed shawl. It is five colours of drops, a coarse
comb drawn sideways and back, a fine comb drawn down, and five turns of the hand.

## Four things to do to ink

A drop pushes everything else outwards. A tine, one tooth of a comb, drags the ink beside it along.
A comb is a row of tines. A swirl turns the ink about a point. Here each is done to the same eight
circles:

```diffstatic_runner {data-lang=kotlin screenshot="assets/marbling/maps.png" alt="Four panels of dark blue and cream rings. A red drop dents the rings around it; a single tine pulls them into a nested heart; a comb pulls them into rows of rounded peaks; a swirl winds their left side into a spiral" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="12" embed=true name="marbling-maps"}
import afield.geometry.marbling.*

// eight circles, drawn as cream discs on ink
val ink = hexColor("#16324f")
val cream = hexColor("#f6efdf")
val sheet = Rect(0.0, 0.0, 240.0, 240.0)
val rings =
    (8 downTo 1).map { k ->
        fline {
            circle(120, 120, k * 13)
            filled = true
            stroked = false
            color = if (k % 2 == 0) ink else cream
        }
    }
fun after(map: MarblingMap) = [
    fline {
        rect(sheet)
        filled = true
        stroked = false
        color = cream
    },
] + rings.map { map(it) }

val drop = Drop(vec(80, 120), radius = 34.0, color = hexColor("#c8402f"))
showPlaneGrid(
    "a drop" to
        after(drop) +
            fline {
                circle(80, 120, 34)
                filled = true
                stroked = false
                color = drop.color
            },
    "a tine" to after(Comb(shift = vec(0, 80), width = 9.0, through = vec(135, 0))),
    "a comb" to after(Comb(shift = vec(0, 60), spacing = 34.0)),
    "a swirl" to after(Swirl(vec(85, 120), angle = 4.0, radius = 45.0)),
    columns = 4,
    cellWidth = 215,
    cellHeight = 215,
    padding = 0.0,
    window = sheet,
)
```

Each of these is a [`MarblingMap`](reference/graphics.md#marblingmaps-kt), and you apply one to a
line by calling it: `map(line)`. To apply several, use `line.marbled([first, second, third])`. Ink
does not compress, so every colour keeps its area however far it is stretched.

## A sheet, step by step

`marbling(width, height)` starts a bath. Inside it, `sprinkle` flicks drops from a brush, `drop`
places one, `comb` draws a comb across, and `swirl`, `tine` and `stylus` do what they say. A comb's
first argument is the direction to draw it in and how far it drags the ink. The bath keeps every step
in a list, so `upTo(count)` shows how the sheet looked part way through:

```diffstatic_runner {data-lang=kotlin screenshot="assets/marbling/steps.png" alt="Six square panels of one sheet: dark blue drops on cream; red drops squeezing the blue into veins; gold and cream drops on top; the drops pulled into long tongues; zigzags; and finally rows of small scalloped arches" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="12" embed=true name="marbling-steps"}
import afield.geometry.marbling.*

val bath = marbling(300, 300, paper = hexColor("#f6efdf")) {
    sprinkle(60, radius = 20, colors = [hexColor("#16324f")], seed = 1)
    sprinkle(60, radius = 20, colors = [hexColor("#c8402f")], seed = 2)
    sprinkle(60, radius = 15, colors = [hexColor("#e9b63a"), hexColor("#f6efdf")], seed = 3)
    comb(vec(90, 0), spacing = 50)
    comb(vec(-90, 0), spacing = 50, offset = 0.5)
    comb(vec(0, 30), spacing = 15)
}
fun after(count: Int) = bath.upTo(count).lines()
showPlaneGrid(
    "one colour" to after(60),
    "a second pushes it aside" to after(120),
    "two more" to after(180),
    "a comb drawn right" to after(181),
    "and back, between" to after(182),
    "a finer comb, down" to after(183),
    columns = 3,
    cellWidth = 280,
    cellHeight = 280,
    padding = 0.0,
    window = bath.sheet,
)
```

The fifth panel is *gel-git*, "come and go": a comb drawn one way, then back with its tines in the
gaps. `thereAndBack` does both strokes. The sixth is *nonpareil*, a fine comb drawn across a gel-git.

`bath.steps` is an ordinary list. Take a step out, swap two, or change a comb's spacing, and call
`lines()` again.

## Stone

The oldest pattern, *battal* or stone, has no combing at all. What matters is the order of the
colours. The first ink down is squeezed into veins by everything that follows, and the last stays
in round spots:

```diffstatic_runner {data-lang=kotlin screenshot="assets/marbling/stone.png" alt="Stone marbling: round yellow and blue spots of many sizes on brick-red patches, separated by white and black veins" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="12" embed=true name="marbling-stone"}
import afield.geometry.marbling.*

val bath = marbling(640, 440, paper = hexColor("#f3f1ea")) {
    // the first colour down is squeezed into veins by everything after it
    sprinkle(100, radius = 20, colors = [hexColor("#15151c")], seed = 1)
    sprinkle(140, radius = 27, colors = [hexColor("#8f3b30")], seed = 2)
    sprinkle(360, radius = 7.5, colors = [hexColor("#1f86c4")], variety = 0.6, seed = 3)
    sprinkle(420, radius = 6.5, colors = [hexColor("#f2d21b")], variety = 0.6, seed = 4)
}
showPlane(bath.lines(), window = bath.sheet, width = 640, height = 440, padding = 0.0)
```

Raise `variety` for a wider mix of drop sizes, or change a `seed` for a different throw.

## Bouquet

For a bouquet, start with nonpareil and draw one more comb up through it, with two rows of wide-set
tines that weave from side to side in opposite directions. Give `comb` a `sway` to make its tines weave:

```diffstatic_runner {data-lang=kotlin screenshot="assets/marbling/bouquet.png" alt="Bouquet marbling: rows of fan-shaped sprays in red, gold, cream, blue and teal, each fan rising from a narrow stem between two curving currents" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="12" scale="1.2" embed=true name="marbling-bouquet"}
import afield.geometry.marbling.*

val bath = marbling(640, 440, paper = hexColor("#f4ead2")) {
    sprinkle(110, radius = 24, colors = [hexColor("#16324f")], seed = 1)
    sprinkle(110, radius = 24, colors = [hexColor("#b8352c")], seed = 2)
    sprinkle(120, radius = 20, colors = [hexColor("#e3b04b"), hexColor("#f4ead2")], seed = 3)
    sprinkle(90, radius = 13, colors = [hexColor("#2f7f78"), hexColor("#fbf3dc")], seed = 4)
    // nonpareil: there and back, then a fine comb across
    thereAndBack(vec(150, 0), spacing = 48)
    comb(vec(0, 30), spacing = 12)
    // bouquet: two rows of wide-set tines, weaving opposite ways
    comb(vec(0, -70), spacing = 120, width = 22, sway = 24, swayLength = 130)
    comb(vec(0, -70), spacing = 120, width = 22, offset = 0.5, sway = 24, swayLength = 130, swayPhase = 0.5)
}
showImg(bath.raster(960, samples = 3), maxSide = 960)
```

Fine combs over many drops make a lot of curve, so this box and the shawl above ask the bath for pixels
with `raster(...)` instead of lines. They come from the same steps.

## Suminagashi

The Japanese way uses clear water and two brushes. One carries ink, the other a little resin, and they
touch the same spot in turn, so each drop opens the last into a ring. Then you blow on it. `rings`
places the drops, and `Wave` sways the whole surface like a breath:

```diffstatic_runner {data-lang=kotlin screenshot="assets/marbling/suminagashi.png" alt="Suminagashi: three nests of fine concentric rings, two in blue-black and one in brick red, on cream paper, bent into long folds where they crowd past one another" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="12" embed=true name="marbling-suminagashi"}
import afield.geometry.marbling.*

val ink = hexColor("#26324a")
val water = hexColor("#f5f0e4")
val bath = marbling(640, 440, paper = water) {
    // two brushes, one with ink and one with clear resin, touched to the water in turn
    rings(210, 200, count = 44, radius = 210, colors = [ink, water])
    rings(470, 290, count = 36, radius = 170, colors = [ink, water])
    rings(420, 90, count = 18, radius = 70, colors = [hexColor("#a8432f"), water])
    // a breath across the surface
    add(Wave(vec(16, 26), length = 330.0))
    add(Wave(vec(-18, 12), length = 190.0, phase = 0.3))
    swirl(320, 230, angle = 1.1, radius = 170)
    swirl(560, 140, angle = -0.9, radius = 120)
}
showPlane(bath.lines(), window = bath.sheet, width = 640, height = 440, padding = 0.0)
```

## With your own hands

`lines(..., onDrag = ...)` tells the box where the pointer is, so a bath can be a toy. Press on the
sheet to put down a drop, and pull outwards to make it bigger. Then pick another tool: pull a comb
the way you want the ink to go, wind up a swirl by pulling sideways, or draw a stick through freehand.
Each stroke shows as you make it and joins the list when you let go. For a bigger sheet, drag the bottom
right corner of its panel:

```diffstatic {data-lang=kotlin}
import afield.geometry.marbling.*

val inks = [hexColor("#c8402f"), hexColor("#e9b63a"), hexColor("#2f7f78"), hexColor("#16324f"), hexColor("#f6efdf")]
var ink = 0
var tool = "drop"

val bath = marbling(560, 400, paper = hexColor("#f6efdf")) {
    sprinkle(220, radius = 19, colors = inks, seed = 3)
}

// draw what is on the bath, and what the hand is doing now, if anything
fun draw(doing: MarblingMap? = null) {
    val sheet = marbling(560, 400, paper = bath.paper) {
        steps += bath.steps
        if (doing != null) add(doing)
    }
    lines(
        sheet.lines(tolerance = if (doing == null) 0.08 else 0.4),
        channel = "bath",
        w = 560.0,
        h = 400.0,
        framing = LinesFraming.Fixed(0.0, 0.0, 560.0, 400.0),
        onDrag = ::touch,
    )
}

var path = [vec(0, 0)]
fun touch(e: LinesDragEvent) {
    val here = vec(e.x, e.y)
    path = if (e.phase == LinesDragEvent.Phase.START) [here] else path + here
    val from = path.first()
    val pull = here - from
    val step = when (tool) {
        // press, and pull outwards for a bigger drop
        "drop" -> Drop(from, 12.0 + pull.length(), inks[ink])
        // pull the comb the way you want the ink to go
        "comb" -> Comb(pull, spacing = 40.0, through = from)
        // pull sideways to wind it up
        "swirl" -> Swirl(from, angle = pull.x / 40.0, radius = 70.0)
        else -> Stylus(path, radius = 16.0)
    }
    if (e.phase == LinesDragEvent.Phase.END) {
        bath.add(step)
        draw()
    } else draw(step)
}

controlGroup("tools") {
    keys("drop", "comb", "swirl", "stick") { key, down -> if (down) tool = ["drop", "comb", "swirl", "stick"][key] }
    keys("red", "gold", "teal", "undo") { key, down ->
        if (down && key < 3) ink = key
        if (down && key == 3) {
            bath.steps.removeLastOrNull()
            draw()
        }
    }
}
draw()
displayOpen("tools")
displayOpen("bath")
```

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="660x760" capture-box="marbling_by_hand" video="assets/marbling/by_hand.mp4" fps="15" transcript="../../dev_docs/agents/transcripts/docs_capture/marbling_by_hand.yaml" hide-toasts=true padding="8" wait="0" timeout="300" embed=true hidden=true name="marbling-by-hand" alt="A marbled sheet below two rows of buttons. The sheet's panel is dragged bigger, then a red drop grows under the pointer and pushes its neighbours aside; a comb is pulled down through the whole sheet and drags every colour into peaks; a swirl winds up; a stick is drawn through in a curve"}
// The page position of a point on the sheet, in the bath's own coordinates.
fun at(x: Double, y: Double): Pair<Double, Double> {
    val r =
        ui.eval(
                "const r = document.querySelector('.nested-svg-stage path').getBoundingClientRect(); return [r.left, r.top, r.width, r.height].join(',')",
            )
            .toString()
            .trim('"')
            .split(',')
            .map { it.toDouble() }
    return r[0] + r[2] * x / 560 to r[1] + r[3] * y / 400
}

fun key(name: String) {
    val p =
        ui.eval(
                "const b = [...document.querySelectorAll('button')].filter(b => b.textContent.trim().toLowerCase() === '$name' && b.getBoundingClientRect().width > 0)[0]; const r = b.getBoundingClientRect(); return [r.left + r.width / 2, r.top + r.height / 2].join(',')",
            )
            .toString()
            .trim('"')
            .split(',')
            .map { it.toDouble() }
    ui.moveMouse(p[0], p[1], 10)
    ui.pause(150)
    ui.mouseDown()
    ui.pause(120)
    ui.mouseUp()
    ui.pause(250)
}

// Drag through points on the sheet, as a hand would.
fun drag(points: List<Pair<Double, Double>>, ms: Long = 45) {
    val page = points.map { at(it.first, it.second) }
    ui.moveMouse(page[0].first, page[0].second, 12)
    ui.pause(200)
    ui.mouseDown()
    for (p in page.drop(1)) {
        ui.moveMouse(p.first, p.second, 1)
        ui.pause(ms)
    }
    ui.pause(250)
    ui.mouseUp()
    ui.pause(500)
}

fun line(x0: Double, y0: Double, x1: Double, y1: Double, n: Int) =
    (0..n).map { x0 + (x1 - x0) * it / n to y0 + (y1 - y0) * it / n }

// Make the sheet bigger first, by dragging the bottom right corner of its panel.
val corner =
    ui.eval(
            "const r = document.querySelector('.nested-svg-stage').closest('.disclosure-content').getBoundingClientRect(); return [r.right, r.bottom, r.left, r.top].join(',')",
        )
        .toString()
        .trim('"')
        .split(',')
        .map { it.toDouble() }
ui.moveMouse(corner[0] - 5, corner[1] - 5, 10)
ui.pause(250)
ui.mouseDown()
ui.moveMouse(corner[2] + 610, corner[3] + 445, 20)
ui.mouseUp()
ui.pause(900)
key("red")
drag(line(180.0, 170.0, 235.0, 170.0, 24))
key("gold")
drag(line(390.0, 230.0, 430.0, 230.0, 20))
key("comb")
drag(line(280.0, 130.0, 280.0, 215.0, 36))
key("swirl")
drag(line(390.0, 190.0, 500.0, 190.0, 36))
key("stick")
drag((0..56).map { 60.0 + it * 7.0 to 290.0 + 70.0 * sin(it * 0.17) })
ui.pause(900)
```

The last stroke in the video is a [`Stylus`](reference/graphics.md#marblingmaps-kt-stylus), which moves
only the ink near it. It also takes any path you have already drawn: read a stroke off
[the drawing layer](drawing_and_notation.md#reading-the-drawing) and pass its points. The path can
also come from someone else's hands: in [A Dancer Combs the Ink](chain_danced_marbling.md) a recorded dancer's
hands drag the stick and the feet drip the ink.

## Words and shapes as ink

Any filled line can be ink. `ink(line, color)` lays it on the bath, and everything after that moves
it with the rest. Here a word goes down between two throws of drops, and then the comb comes through:

```diffstatic_runner {data-lang=kotlin screenshot="assets/marbling/word.png" alt="The word ebru in large dark blue serif letters on red, gold and cream drops, every edge of the letters and the drops combed into a fringe of small arches" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="12" embed=true name="marbling-word"}
import afield.geometry.marbling.*
import afield.graphics.text.*

// the word as one filled line, holes and all, centred on the sheet
val word = layoutText("ebru", typeface("Serif", 330.0)).toFLine()
val b = word.fast2DBounds()
val centred = word + vec(360 - b.x - b.w / 2, 180 - b.y - b.h / 2)

val bath = marbling(720, 360, paper = hexColor("#f6efdf")) {
    sprinkle(130, radius = 26, colors = [hexColor("#c8402f")], seed = 7)
    sprinkle(140, radius = 17, colors = [hexColor("#e9b63a"), hexColor("#f6efdf")], seed = 8)
    ink(centred, hexColor("#16324f"))
    // a few pale drops push the letters about
    sprinkle(26, radius = 9, colors = [hexColor("#f6efdf")], seed = 9, margin = 0)
    comb(vec(0, 20), spacing = 20)
}
showPlane(bath.lines(), window = bath.sheet, width = 720, height = 360, padding = 0.0)
```

A whole alphabet can go in too. [An Alphabet in Marbled Ink](chain_marbled_alphabet.md) combs every letter with its piece of paper and
makes a font of them, so you can type a marbled sheet.

## A picture in the bath

The maps all run backwards, so you can start with a photograph instead of a blank sheet. `raster`
carries each pixel back through the strokes to find where it came from:

```diffstatic_runner {data-lang=kotlin screenshot="assets/marbling/photo.png" alt="Two pictures side by side: the head of Vermeer’s Girl with a Pearl Earring, and the same painting combed downwards so her eyes, mouth and collar ripple into points, with the back of her blue turban wound into a spiral" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="12" scale="2" embed=true name="marbling-photo"}
import afield.geometry.marbling.*
import afield.media.image.*

val girl = javax.imageio.ImageIO.read(java.io.File("public/docs/assets/holder_dither/vermeer_face.jpg")).toImg()
val bath = marbling(544, 640) {
    comb(vec(0, 34), spacing = 30)
    swirl(420, 120, angle = -3.0, radius = 100)
}
showImgGrid(
    "the painting" to girl,
    "combed down, the turban turned" to bath.raster(544, photo = girl, samples = 3),
    columns = 2,
    cellSide = 460,
)
```

One map on its own can carry a picture as well:
[`photo.through(map)`](imaging_examples.md#pictures-through-any-map).

## Look closer

The curves are worked out from the drops and the strokes each time you ask, so there is no
resolution to run out of. Pass `within` a small rectangle and a small `tolerance` to draw one corner
of the sheet as finely as you like:

```diffstatic_runner {data-lang=kotlin screenshot="assets/marbling/zoom.png" alt="The same nonpareil sheet at 1×, 10× and 100×. The rows of tiny arches become a few large smooth arches, then clean diagonal bands of yellow, orange and dark purple" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="12" embed=true name="marbling-zoom"}
import afield.geometry.marbling.*

val bath = marbling(300, 300, paper = hexColor("#f4ead2")) {
    sprinkle(70, radius = 22, colors = [hexColor("#23153f")], seed = 1)
    sprinkle(70, radius = 22, colors = [hexColor("#d9481f")], seed = 2)
    sprinkle(80, radius = 18, colors = [hexColor("#f6c417")], seed = 3)
    thereAndBack(vec(120, 0), spacing = 48)
    comb(vec(0, 34), spacing = 14)
}
// the same bath through a smaller and smaller window, drawn afresh for each
fun near(size: Double) = Rect(158.0 - size / 2, 152.0 - size / 2, size, size)
val views = [300.0, 30.0, 3.0]
val panels = views.map { size ->
    "${(300 / size).i}×" to
        bath.lines(tolerance = size / 4000, within = near(size)).map {
            it * (300 / size) + vec(-near(size).x, -near(size).y) * (300 / size)
        }
}
showPlaneGrid(*panels.toTypedArray(), columns = 3, cellWidth = 280, cellHeight = 280, padding = 0.0)
```

## A sheet on a table

The drops, combs and swirls are [plane maps](fline_examples.md#bending-a-line-through), and so is the
`Homography` that puts a flat thing into perspective. So the finished sheet can go through one more map,
still as smooth outlines, and so can anything drawn around it. The knots in this wood are swirls too:

```diffstatic_runner {data-lang=kotlin screenshot="assets/marbling/table.png" alt="A sheet of marbled paper, combed and swirled in dark blue, red and gold, lying on a table of brown planks seen in perspective, the wood grain bending round knots" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="12" embed=true name="marbling-table"}
import afield.geometry.marbling.*
import afield.media.image.*

// a sheet of marbled paper, and a table top made of planks, both drawn flat
val sheet = marbling(400, 290, paper = hexColor("#f6ecd9")) {
    sprinkle(130, radius = 19, colors = [hexColor("#16324f"), hexColor("#c8402f"), hexColor("#e9b63a")], seed = 4)
    thereAndBack(vec(90, 0), spacing = 44)
    comb(vec(0, 26), spacing = 14)
    swirl(200, 145, angle = 2.2, radius = 80)
}
val paper = sheet.lines().map { it + vec(100, 75) }
val planks =
    (0 until 10).flatMap { k ->
        val wood = fline {
            rect(k * 60, 0, 60, 440)
            filled = true
            stroked = false
            color = [hexColor("#6b4226"), hexColor("#7d5030"), hexColor("#74492b")][(k * 7) % 3]
        }
        // the grain is straight lines pulled round a knot
        val knot = Swirl(vec(k * 60 + 30, 60 + (k * 137) % 320), angle = 1.4, radius = 26.0)
        [wood] +
            (1..7).map { g ->
                knot(
                    fline {
                        moveTo(k * 60 + g * 7.5, 0)
                        lineTo(k * 60 + g * 7.5, 440)
                        color = vec(0.16, 0.08, 0.03, 0.55)
                        thickness = 0.7
                    },
                )
            }
    }

fun draw(tilt: Double) {
    // the four corners of the table top, and where they go on the screen
    val far = 230 * tilt
    val table = findHomography(
        [vec(0, 0), vec(600, 0), vec(600, 440), vec(0, 440)],
        [vec(20 + far, 20 + far * 0.35), vec(700 - far, 20 + far * 0.35), vec(700, 460), vec(20, 460)],
    )
    showPlane(
        (planks + paper).through(table),
        window = Rect(0.0, 0.0, 720.0, 480.0),
        width = 720,
        height = 480,
        padding = 0.0,
    )
}

controlGroup("table") { slider("tilt", min = 0.0, max = 1.0, initialValue = 0.6) { draw(it) } }
draw(0.6)
```

`findHomography` takes four corners and where each should go. To do both at once, `line.through(comb then table)` joins the maps.

## For a pen plotter

No stroke can make two outlines cross, and `outlines()` leaves out whatever a word or shape laid on with `ink`
covers, so nothing is drawn twice. It gives each edge as a pen stroke in its ink's colour, cut off at the edge of
the paper. `plotterSvg` from [Knight tours and uncrossed paths](knight_tour_workshop.md#a-plotter-sheet)
writes them as an SVG:

```diffstatic_runner {data-lang=kotlin screenshot="assets/marbling/plotter.png" alt="Thin red and blue contour lines on white paper: two nests of rings pulled into long ripples, one wound round the other in a hook, no two lines touching" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="12" embed=true name="marbling-plotter"}
import afield.geometry.leaper.plotterSvg
import afield.geometry.marbling.*

val bath = marbling(297, 210, paper = hexColor("#ffffff")) {
    rings(110, 100, count = 22, radius = 100, colors = [hexColor("#16324f"), hexColor("#c8402f")])
    rings(215, 120, count = 16, radius = 70, colors = [hexColor("#16324f")])
    comb(vec(0, 40), spacing = 60)
    swirl(200, 90, 2.0, 60)
}
val pens = bath.outlines(thickness = 0.8)
val svg = plotterSvg(pens, widthMm = 297.0, heightMm = 210.0)
val file = java.io.File(System.getProperty("java.io.tmpdir"), "marbling.svg")
file.writeText(svg)
print("${pens.size} strokes in $file")

// the same strokes on screen
val white = fline {
    rect(bath.sheet)
    filled = true
    stroked = false
    color = bath.paper
}
showPlane([white] + pens, window = bath.sheet, width = 760, height = 537, padding = 0.0)
```

Here a word laid over rings of ink hides the rings it covers, and only its own edge is drawn:

```diffstatic_runner {data-lang=kotlin screenshot="assets/marbling/plotter_word.png" alt="Thin dark blue contour lines rippling across white paper and stopping at the edges of the word ebru, whose blackletter outline is drawn once in red" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="12" embed=true name="marbling-plotter-word"}
import afield.geometry.marbling.*
import afield.graphics.text.*

// a word laid over rings of ink, then combed
val word = layoutText("ebru", typeface("Serif", 150.0)).toFLine()
val b = word.fast2DBounds()
val bath = marbling(297, 150, paper = hexColor("#ffffff")) {
    rings(150, 75, count = 34, radius = 190, colors = [hexColor("#16324f")])
    ink(word + vec(148 - b.x - b.w / 2, 75 - b.y - b.h / 2), hexColor("#c8402f"))
    comb(vec(0, 14), spacing = 26)
}
val white = fline {
    rect(bath.sheet)
    filled = true
    stroked = false
    color = bath.paper
}
showPlane([white] + bath.outlines(thickness = 0.8), window = bath.sheet, width = 760, height = 384, padding = 0.0)
```

## How it works

A drop of radius *r* landing at *c* moves a point at distance *d* out to √(*d*² + *r*²). The disc
inside distance *d* has grown by exactly the drop's area, so nothing has been squeezed. A tine moves
each point parallel to itself by an amount that depends only on how far away it is, and a swirl turns
each circle about its centre as a whole. Neither can change an area. These formulas come from
[Mathematical Marbling](http://www.cad.zju.edu.cn/home/jin/cga2012/mmarbling.pdf) by Shufang Lu, Aubrey
Jaffer, Xiaogang Jin, Hanli Zhao and Xiaoyang Mao (2012).

Three details are Field's own:

- **A rounded comb.** The pull falls off beside a tine as 1 / (1 + (*d*/*w*)²). Added up over an endless
  row of tines that has a short closed form, so a comb costs no more than one tine.
- **A stick that stays local.** A straight tine drags ink right across the tray. `Stylus` breaks its
  path into short steps and makes each from two small swirls turning opposite ways, one on either side of
  the stick. The ink between them is carried forward and flows back round the outside.
- **Smooth curves from few points.** Each map moves a curve's direction as well as its position, which
  is what a cubic needs. New points go in only where the result bends, and each is carried from the
  original circle through every stroke, so ten combs are as accurate as one.

The same method works for any function that bends a line, not only these: see
[Bending a line](fline_examples.md#bending-a-line-through).

## Where to go next

- Open the [marbling starting point](agent_transcripts.md#marbling) to change these sheets, or to
  play with the one under *With your own hands*.
- [Draw a current](drawn_currents.md) turns a line into a stream that carries the ink along it, and keeps it inside a pond
  if you draw one.
- [FLine examples](fline_examples.md) has everything else you can do with the curves: cut them against
  other shapes, thicken them, morph between two sheets.
- [Drawing and Notation](drawing_and_notation.md) and [Drawing on iPad](drawing_on.md) bring in hand-drawn
  strokes to use as ink or as a stick's path.
- [Engraved maps](engraved_atlas.md) and [Hölder dither](holder_dither.md) make more sheets for a plotter.
- Aubrey Jaffer's [marbling pages](https://people.csail.mit.edu/jaffer/Marbling/) go further into the
  mathematics, with papers on how a real stick moves real paint.
- [WrapPresent](https://WrapPresent.com) has an Ebru bath to play with in the browser, drawn with WebGPU. It
  is what prompted this page.
- The source is [`MarblingMaps.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/geometry/marbling/MarblingMaps.kt)
  and [`MarblingBath.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/geometry/marbling/MarblingBath.kt).

Vermeer's *Girl with a Pearl Earring* (about 1665, Mauritshuis) is in the public domain
([Wikimedia Commons](https://commons.wikimedia.org/wiki/File:1665_Girl_with_a_Pearl_Earring.jpg)).
