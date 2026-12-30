# Light a drawing

Draw a lamp, a wall and a strip of coloured glass, and Field lights the drawing: shadows with soft
edges, colour thrown across the floor, all of it worked out again every frame. Here it is as a house
in the dark. The lamp wanders from room to room; moths fly to it, and green beetles run from it.

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="light_renderer" transcript="dev_docs/agents/transcripts/light_a_drawing.yaml" video="assets/drawn_light/house.mp4" video-width="1200" video-crf="20" duration="20" wait="2" timeout="400" embed=true hidden=true name="drawn-light-house" alt="A house plan drawn in dim blue lines. A bright lamp moves from room to room, throwing long soft shadows through the doorways. Beside four strips of stained glass the light turns red, amber, green and blue. Orange moths gather round the lamp and cast orange shadows; small green beetles glow in the dark rooms."}
// The transcript builds the window, the light and the house, and launches them.
```

[Open the starting point ↗](offline.html?file=assets/agent_transcripts/light_a_drawing/metadata.edn),
or in Field choose **light_a_drawing** under **Starting points**, and play with it in its window:

* drag the lamp. It stops wandering and goes where you put it.
* drag anywhere else to draw a wall. Shut a door, and the room behind it goes dark.
* tick **draw coloured glass** in the output of the `a dark house` box, and what you draw is glass.

Any drawing made of [`FLine`](fline_examples.md)s can be lit like this, and so can whatever you have
drawn by hand on [the drawing layer](#light-what-you-drew-by-hand).

## Lamps, walls and glass

`LitDrawing` is the lit picture. Put the box
[beneath a renderer](tour_gpu_graphics.md#a-renderer-and-a-box-beneath-it), make one, and draw in it:

```diffstatic_runner {data-lang=kotlin capture="native-window" screenshot="assets/drawn_light/three-kinds.png" max-width="1600" native-wait-frames="20" wait="1" timeout="200" trim-native=true graphics-context=true embed=true name="drawn-light-three-kinds" alt="A curved orange lamp on the left and a round blue one at the upper right, with a vertical wall between them. The lower half of the wall is a strip of red glass; orange light passes through it as a red fan, and the wall above keeps the orange and the blue apart."}
import afield.graphics.lighting.*

val light = LitDrawing(980, 600)
light.installInto()
light.exposure = 1.6

light.draw {
    wall(FLine().moveTo(420, 60).lineTo(420, 330), thickness = 10)
    filter(FLine().moveTo(420, 345).lineTo(420, 540), vec(1.0, 0.25, 0.1), thickness = 10)
    lamp(
        FLine().moveTo(140, 180).cubicTo(220, 80, 180, 420, 300, 330),
        color = vec(1.0, 0.6, 0.25),
        brightness = 3,
        thickness = 10,
    )
    lamp(720, 150, radius = 14, color = vec(0.3, 0.55, 1.0), brightness = 12)
}
```

`lamp` takes any line, or a place and a radius. `wall` stops light, and `filter` colours what passes
through. A line that is `filled` is solid all the way across. Coordinates are the drawing's own, with
y down; later shapes cover earlier ones.

`draw { }` starts from an empty drawing each time, so to animate, call it from a `loop { }`:

```diffstatic {data-lang=kotlin}
loop {
    val t = AnimationClock.nowSeconds()
    light.draw {
        wall(FLine().moveTo(420, 60).lineTo(420, 540))
        lamp(300 + 200 * cos(t), 300 + 200 * sin(t), radius = 12, brightness = 20)
    }
}
```

A few settings change the look:

* `light.exposure` brightens or dims the picture, like a camera's.
* `light.frames` is how many frames are averaged to [smooth the light](#more-directions-a-few-at-a-time).
* `light.bounces = 1` lets lit walls light their surroundings in turn, for another sweep's work.
* `light.scene.paper` is the colour of the floor, and `light.scene.ambient` a light from all round.
* `wall(line, glow = 0.08)` gives a wall a little light of its own. The house uses it so that you
  can see its walls in the dark.

## Ask how bright it is

`light.at(x, y)` tells a box what light has reached a place. `level` is its brightness, `color` its
colour, and `toward` points to where most of it comes from. Drawn as needles, one every fifteen
units:

```diffstatic_runner {data-lang=kotlin capture="box" screenshot="assets/drawn_light/needles.png" open-outputs="true" wait-output="true" wait-output-kind="display" wait-output-channel="needles" wait="0.5" timeout="200" w="760" h="60" embed=true name="drawn-light-needles" alt="Rows of short needles. In the open they all point straight to the lamp; below the bent wall they still point to the lamp past its end, and in the shadow behind it they fade to dots."}
import afield.graphics.lighting.*

val scene = LightScene(480, 300)
scene.lamp(120, 90, radius = 14, color = vec(1.0, 0.72, 0.42), brightness = 16)
scene.wall(FLine().moveTo(230, 0).lineTo(230, 150).lineTo(320, 210), thickness = 8)
val light = sweepLight(scene)

val needles = mutableListOf<FLine>()
for (y in 15..285 step 15) for (x in 15..465 step 15) {
    if (!scene.isClear(x, y)) continue
    val here = light.at(x, y)
    // longer where it is brighter, and pointing to where the light comes from
    val reach = here.toward * (min(12.0, 40.0 * here.level) / max(here.toward.length(), 1e-6f))
    needles +=
        FLine().moveTo(x, y).lineTo(x + reach.x, y + reach.y).also {
            it.color = vec(1.0, 0.8, 0.5, 0.25 + 0.75 * min(1f, here.level * 3))
            it.thickness = 1.5
        }
}
val wall = FLine().moveTo(230, 0).lineTo(230, 150).lineTo(320, 210)
wall.color = vec(0.5, 0.55, 0.7, 1.0)
wall.thickness = 8.0
lines(needles + wall, channel = "needles", w = 720.0, h = 450.0, framing = LinesFraming.Fixed(0.0, 0.0, 480.0, 300.0))
```

This one uses `sweepLight`, which lights a `LightScene` on the CPU and needs no renderer or window.
`LitDrawing.at` answers in the same way, from the last frame the GPU finished.

A moth in the house needs little more than that to steer. It turns toward the light until it is too
close, and a beetle always turns away:

```diffstatic {data-lang=kotlin}
val here = light.at(at)
val pull = if (moth) (if (here.level < 1.2) 1.0 else -1.6) else -1.0
val wish = atan2(here.toward.y.toDouble() * pull, here.toward.x.toDouble() * pull)
heading += 0.16 * sin(wish - heading)
```

The moths are drawn as thin filters and so throw shadows themselves, and the beetles glow. Read
`light.at(...).level` in a loop and anything else can follow it: a line's thickness, a synth's volume,
whether a door is open.

## Light what you drew by hand

Press ++alt+d++ and the drawing layer becomes a set of lamps. `light.draw { marks(...) }` reads its
marks by how they look: black and grey ones are walls, coloured ones are lamps, and coloured ones with
their opacity turned down are glass. This box draws a tree to start from. Launch it, then draw
around the tree; the window follows the pen.

```diffstatic_runner {data-lang=kotlin capture="native-window" execution="launch" screenshot="assets/drawn_light/tree.png" max-width="1600" native-wait-frames="30" wait="3" timeout="240" trim-native=true graphics-context=true embed=true name="drawn-light-tree" alt="A black branching tree on a ground line. A pale moon at the upper right lights the sky and throws the tree into blue shadow; a red lantern under the branches lights everything to its left red; a strip of blue glass turns the moonlight behind it blue-green."}
import afield.graphics.lighting.*
import afield.ui.notation.NotationBuilder

val light = LitDrawing(980, 600)
light.installInto()
light.exposure = 1.6
light.scene.paper = vec(0.46, 0.43, 0.4)

// the part of the canvas to light
val sheet = Rect(920.0, 40.0, 980.0, 600.0)

// something to start from: a tree under a moon, with a lantern in its branches
fun NotationBuilder.branch(at: Vec2, angle: Double, length: Double, depth: Int) {
    val end = vec(at.x + cos(angle) * length, at.y + sin(angle) * length)
    val bend = vec((at.x + end.x) / 2 + length * 0.06 * sin(depth * 2.0), (at.y + end.y) / 2)
    strokeWidth = [2.0, 2.0, 2.5, 3.5, 6.0][depth]
    stroke([at, bend, end])
    if (depth == 0) return
    branch(end, angle - 0.45 - 0.05 * depth, length * 0.74, depth - 1)
    branch(end, angle + 0.38 + 0.04 * depth, length * 0.7, depth - 1)
}
notation {
    branch(vec(1350, 600), -1.62, 140.0, 4)
    strokeWidth = 3.0
    line([vec(950, 604), vec(1870, 604)])
    ellipse(1690, 90, 70, 70, stroke = "#ffd8a8", fill = "#ffd8a8")
    ellipse(1290, 470, 18, 24, stroke = "#ff6b6b", fill = "#ff6b6b")
    rect(1500, 330, 14, 200, stroke = "#4dabf7", fill = "#4dabf7", opacity = 40)
}

// a little light from the sky, so that a shadow is not black
light.scene.ambient = vec(0.09, 0.13, 0.26)
loop { light.draw { marks(notation.marks, brightness = 14, within = sheet) } }
```

In the starting point this is the box called `light the drawing layer`. Stop `a dark house` before you
launch it, since both draw into the same window.

## How the light travels

The method is [Radiance Sweeping](https://jason.today/radiance-sweeping-post), by Jason McGhee, whose
post explains it with pictures you can drag. Light crosses the drawing one column of pixels at a time.
Each pixel takes the light arriving in a given direction from the two pixels behind it in the last
column, dims it by whatever is drawn there, adds what the pixel gives off, and passes it on. One
pass goes right; three more go left, down and up.

Every direction is swept separately. Here is one small lamp in the rightward pass, with each direction
in its own colour:

```diffstatic_runner {data-lang=kotlin capture="box" screenshot="assets/drawn_light/directions.png" open-outputs="true" wait-output="true" wait-output-kind="display" wait="0.5" timeout="200" w="760" h="60" embed=true name="drawn-light-directions" alt="Above, a lamp sends out two beams, pink going up and orange going down, each narrow at the lamp and wider and softer further away. Below, the same lamp sends out eight beams in eight colours, spread like a fan."}
import afield.graphics.lighting.*

val scene = LightScene(480, 270)
scene.lamp(24, 135, radius = 4, brightness = 1)
val hues = [
    vec(1.0, 0.35, 0.2),
    vec(1.0, 0.75, 0.2),
    vec(0.4, 0.9, 0.3),
    vec(0.2, 0.8, 0.9),
    vec(0.95, 0.3, 0.7),
    vec(0.6, 0.4, 1.0),
    vec(0.3, 0.5, 1.0),
    vec(0.2, 0.9, 0.6),
]
fun fan(perBin: Int): Img {
    val out = Img(480, 270, 3, FloatArray(480 * 270 * 3))
    sweepLight(scene, SweepDirections(perBin, refinement = 0.0), softness = 0.0) {
        pass,
        side,
        direction,
        x,
        y,
        light,
        _,
        _ ->
        if (pass == 0) {
            val hue = hues[(side * 4 + direction) % 8]
            for (c in 0..2) out.data[out.index(x, y, c)] += light * hue[c]
        }
    }
    return out.map { min(1f, it * 1.5f) }
}
showImgGrid("one direction either side" to fan(1), "four either side" to fan(4), columns = 1, cellSide = 480)
```

A beam widens as it goes, because at every column it is shared between two pixels. That softening costs
nothing and fills in much of the gap to the next beam. Add up all the directions of all four passes
and you have the light at a pixel. Drag the white dot to see what reaches it, direction by direction:

```diffstatic_runner {data-lang=kotlin capture="box" execution="launch" video="assets/drawn_light/wheel.mp4" duration="13" fps="12" open-outputs="true" wait-output="true" wait-output-kind="display" wait-output-channel="wheel" wait="0.5" timeout="300" w="760" h="60" embed=true name="drawn-light-wheel" alt="A wheel of 64 spokes round a white dot, wandering between two lamps, a wall and a strip of red glass. Behind the wall only the spokes toward the blue lamp are lit. Lower down, spokes toward the orange lamp light up, and the ones toward the blue lamp turn red where the glass stands in the way."}
import afield.graphics.lighting.*

val scene = LightScene(480, 300)
val lamps = [vec(90, 70) to vec(1.0, 0.72, 0.4), vec(400, 240) to vec(0.4, 0.65, 1.0)]
for ((p, c) in lamps) scene.lamp(p.x, p.y, radius = 12, color = c, brightness = 12)
val wall = FLine().moveTo(210, 0).lineTo(210, 170)
val glass = FLine().moveTo(300, 200).lineTo(300, 300)
scene.wall(wall, thickness = 8)
scene.filter(glass, vec(1.0, 0.25, 0.1), thickness = 8)
val directions = SweepDirections(8)

// the light arriving at one cell, direction by direction: where it comes from, and its colour
fun arriving(px: Int, py: Int): List<Pair<Double, Vec3>> {
    val found = java.util.Collections.synchronizedList(mutableListOf<Pair<Double, Vec3>>())
    sweepLight(scene, directions) { pass, side, k, column, row, r, g, b ->
        val x = [column, 479 - column, row, row][pass]
        val y = [row, row, column, 299 - column][pass]
        if (x == px && y == py) found += directions.angle(pass * 2 + side, k) + PI to vec(r, g, b)
    }
    return found
}

fun disc(x: Double, y: Double, r: Double) = FLine().apply {
    for (i in 0..48) polar(x, y, r, i * PI / 24).let { if (i == 0) moveTo(it) else lineTo(it) }
    filled = true
    stroked = false
}
fun polar(x: Double, y: Double, r: Double, a: Double) = vec(x + r * cos(a), y + r * sin(a))

var held = false

fun show(x: Double, y: Double) {
    val picture = mutableListOf<FLine>()
    picture +=
        wall.copy().also {
            it.color = vec(0.6, 0.6, 0.65, 1.0)
            it.thickness = 8.0
        }
    picture +=
        glass.copy().also {
            it.color = vec(1.0, 0.25, 0.1, 1.0)
            it.thickness = 8.0
        }
    for ((p, c) in lamps) picture += disc(p.x.d, p.y.d, 12.0).also { it.color = vec(c.x, c.y, c.z, 1.0) }
    picture += disc(x, y, 64.0).also { it.color = vec(0.0, 0.0, 0.0, 1.0) }
    for ((a, c) in arriving(x.toInt().coerceIn(1, 478), y.toInt().coerceIn(1, 298))) {
        // as bright as the light, keeping its hue
        val most = max(c.x, max(c.y, c.z)).d
        val shown = (1 - exp(-most)).pow(0.5) / max(most, 1e-6)
        val half = PI / 4 / 8 / 2
        val spoke =
            FLine()
                .moveTo(polar(x, y, 16.0, a))
                .lineTo(polar(x, y, 62.0, a - half))
                .lineTo(polar(x, y, 62.0, a + half))
                .close()
        spoke.filled = true
        spoke.stroked = false
        spoke.color = vec(0.07 + 0.93 * shown * c.x, 0.07 + 0.93 * shown * c.y, 0.09 + 0.91 * shown * c.z, 1.0)
        picture += spoke
    }
    picture += disc(x, y, 5.0).also { it.color = vec(1.0, 1.0, 1.0, 1.0) }
    lines(
        picture,
        channel = "wheel",
        w = 720.0,
        h = 450.0,
        framing = LinesFraming.Fixed(0.0, 0.0, 480.0, 300.0),
        handles = [LinesHandle.xy("eye", x, y, radius = 24.0)],
        onDrag = { e ->
            held = true
            if (e.handle == "eye") show(e.x, e.y)
        },
    )
}

// it wanders until you take hold of it
val began = AnimationClock.nowSeconds()
loop {
    val t = AnimationClock.nowSeconds() - began
    if (!held) show(262 + 30 * sin(t * 0.8), 170 + 80 * sin(t * 0.5 - 1.2))
}
```

### Too few directions

Each eighth of the circle is cut into a handful of directions. With only three, the light breaks into
spokes. `softness` lets neighbouring directions leak into each other as they travel, which hides the
spokes and also fills in shadows that should have stayed dark:

```diffstatic_runner {data-lang=kotlin capture="box" screenshot="assets/drawn_light/softness.png" open-outputs="true" wait-output="true" wait-output-kind="display" wait="0.5" timeout="200" w="880" h="60" embed=true name="drawn-light-softness" alt="A lamp beside a row of short walls and a strip of blue glass, four times. With 3 directions the light is a star of separate spokes. Blurred, the spokes merge but the shadows behind the walls wash out. With 8 directions the light is almost smooth, and blurred it is smooth with the shadows mostly kept."}
import afield.graphics.lighting.*

val scene = LightScene(480, 300)
scene.lamp(150, 110, radius = 14, color = vec(1.0, 0.72, 0.42), brightness = 14)
for (i in 0..4) scene.wall(FLine().moveTo(250, 40 + i * 55).lineTo(250, 65 + i * 55), thickness = 8)
scene.filter(FLine().moveTo(60, 190).lineTo(180, 210), vec(0.2, 0.45, 1.0), thickness = 8)

fun lit(perBin: Int, softness: Double) =
    sweepLight(scene, SweepDirections(perBin), softness).image(scene, exposure = 2.2)
showImgGrid(
    "3 directions" to lit(3, 0.0),
    "3, blurred" to lit(3, 2.0),
    "8 directions" to lit(8, 0.0),
    "8, blurred" to lit(8, 2.0),
    columns = 2,
    cellSide = 400,
)
```

Compare the shadow of the second wall down in the two pictures on the right.

### More directions, a few at a time

`LitDrawing` has a better way to hide the spokes. Each frame it sweeps eight directions to an eighth of
the circle, but not the same eight: they fall between those of the frames before. It shows the
average of the last four frames, so you see 32 directions and pay for eight. Here is what that does
with only three directions a frame:

```diffstatic_runner {data-lang=kotlin capture="box" screenshot="assets/drawn_light/frames.png" open-outputs="true" wait-output="true" wait-output-kind="display" wait="0.5" timeout="200" w="880" h="60" embed=true name="drawn-light-frames" alt="A lamp beside a row of short walls and a strip of blue glass, four times, always with 3 directions. One frame is a star of separate spokes. Two frames averaged have twice as many, fainter spokes. With four frames the light is nearly smooth and the shadows behind the walls are dark and clear. With eight it is smooth."}
import afield.graphics.lighting.*

val scene = LightScene(480, 300)
scene.lamp(150, 110, radius = 14, color = vec(1.0, 0.72, 0.42), brightness = 14)
for (i in 0..4) scene.wall(FLine().moveTo(250, 40 + i * 55).lineTo(250, 65 + i * 55), thickness = 8)
scene.filter(FLine().moveTo(60, 190).lineTo(180, 210), vec(0.2, 0.45, 1.0), thickness = 8)

fun averaged(frames: Int) =
    sweepLight(scene, SweepDirections(3, refinement = 0.0), softness = 0.0, frames = frames)
        .image(scene, exposure = 2.2)
showImgGrid(
    "1 frame" to averaged(1),
    "2 frames" to averaged(2),
    "4 frames" to averaged(4),
    "8 frames" to averaged(8),
    columns = 2,
    cellSide = 400,
)
```

What you give up is a little time. When a lamp moves, its light trails up to three frames behind it.
Once the drawing stops, the picture settles within four frames and then holds still, without a flicker.

* `light.frames` is how many are averaged, 1 to 8. More are smoother and trail further; 1 turns it off.
* `LitDrawing(900, 600, directionsPerBin = 4)` makes each frame cheaper, and the average still hides most
  of the spokes.
* `light.softness` is 0 unless you raise it. Try it when `frames` is 1.

### Beams near the diagonal

The blur cannot cross from one pass to the next, so along the diagonals, where the rightward pass
hands over to the downward one, a gap between two directions stays a gap. Packing the directions
more closely there closes it. With four directions to each eighth, against light
found by following 2048 rays from each point:

```diffstatic_runner {data-lang=kotlin capture="box" screenshot="assets/drawn_light/refinement.png" open-outputs="true" wait-output="true" wait-output-kind="display" wait="1" timeout="300" w="980" h="60" embed=true name="drawn-light-refinement" alt="A lamp shining through a gap between two walls, three times. With evenly spaced directions a black wedge splits the diagonal beam in two. With directions packed to the edge the wedge is filled, though streaks remain. The third picture, from 2048 rays, is one smooth beam with soft edges."}
import afield.graphics.lighting.*

// a round lamp, and a gap between two walls that lets a diagonal beam through
val scene = LightScene(400, 400)
scene.lamp(60, 60, radius = 16, brightness = 14)
scene.wall(FLine().moveTo(120, 20).lineTo(120, 108), thickness = 8)
scene.wall(FLine().moveTo(120, 160).lineTo(120, 300), thickness = 8)

fun swept(refinement: Double) =
    sweepLight(scene, SweepDirections(4, refinement), softness = 1.0).image(scene, exposure = 3)

// the answer, from 2048 rays at every fourth cell
val exact = Img(100, 100, 3, FloatArray(100 * 100 * 3))
(0 until 10000).toList().parallelStream().forEach { i ->
    val x = i % 100
    val y = i / 100
    val light = referenceLight(scene, x * 4 + 2, y * 4 + 2, rays = 2048).x
    for (c in 0..2) exact.data[exact.index(x, y, c)] = (1 - exp(-light * 3)).pow(1 / 2.2f)
}

showImgGrid(
    "evenly spaced" to swept(0.0),
    "packed to the edge" to swept(1.0),
    "2048 rays" to exact.scaleBy(4.0),
    columns = 3,
    cellSide = 300,
)
```

`light.refinement` sets how closely, from 0 to 1. It suits a blurred single frame: at eight directions,
0.5 takes away two fifths of the error across this beam. Averaged frames have no such gap, and packing
would only thin out the directions along the axes, so `LitDrawing` leaves it at 0.

## What it costs, and where it goes wrong

The work depends on the size of the grid and the number of directions, and not on what you draw. On an
M1 Max laptop, one sweep took:

| Grid | Directions in each eighth | Time on the GPU |
| --- | --- | --- |
| 512 × 512 | 8 | 3.4 ms |
| 900 × 600 | 3 | 2.5 ms |
| 900 × 600 | 8 | 7.9 ms |
| 900 × 600 | 16 | 33 ms |
| 1920 × 1080 | 8 | 29 ms |

Every bounce is one more sweep. A drawing that stays the same stops being swept after four frames. If a big window is too slow, make
the grid smaller: `LitDrawing(450, 300, view = Rect(0.0, 0.0, 900.0, 600.0))` lights the
same drawing with a quarter of the cells.

With eight directions the light is typically within 4% of the true answer, measured against the average
brightness of a test room. Its worst places were out by a quarter to two fifths of that average.

Two things to know when a picture looks wrong:

* **Streaks near a lamp, or far from it.** The light is only followed in so many directions, and a small
  lamp shows them as rays. Use a bigger, dimmer lamp, more `frames`, or more directions.
* **Light that lags behind a fast lamp,** or several faint copies of a shadow. That is the averaging.
  Lower `frames`, and add directions to make up for it.
* **A shadow is softer than it should be.** Light spreads a little at every column, so the edge of a
  shadow that has crossed the whole drawing is blurred even with `softness = 0`. A larger grid makes
  this smaller.

## Where to go next

* [Drawing and notation](drawing_and_notation.md) for everything else a box can do with the drawing layer.
* [Braitenberg vehicles](braitenberg_vehicles.md) for more animals that steer by light alone.
* [Direct lighting](direct_lighting.md) for area lights and shadows in three dimensions.
* [Graphics on the GPU](tour_gpu_graphics.md) for windows, renderers and shaders of your own.
