# Draw a current

Draw a line and it becomes a current: a stream that runs along it at the speed you ask for, dies away on
both sides, and carries whatever you put in. Here a curve has been drawn through a tray of ink.

```diffstatic_runner {data-lang=kotlin capture="box" screenshot="assets/drawn_currents/ink.png" open-outputs="true" wait-output="true" wait-output-kind="display" wait="0.5" timeout="200" w="800" h="60" embed=true name="drawn-currents-ink" alt="Marbled paper in navy, red, gold and cream. A stream enters at the lower left, arches up and over and runs out at the right, its drops pulled into long fine threads; beside it the drops are bent and turned, and further away they are still round"}
import afield.geometry.marbling.*
import afield.simulation.flow.*

val river = fline {
    moveTo(60, 330)
    cubicTo(220, 20, 380, 60, 420, 240)
    cubicTo(450, 400, 620, 400, 700, 120)
}
val current = currentAlong(river, speed = 100, width = 44)

val inks = [hexColor("#16324f"), hexColor("#c8402f"), hexColor("#e9b63a"), hexColor("#f6efdf")]
val bath = marbling(760, 440, paper = hexColor("#f4ead2")) {
    sprinkle(260, radius = 17, colors = inks, seed = 3)
    add(current.carry(2.5))
}
showPlane(bath.lines(), window = bath.sheet, width = 760, height = 440, padding = 0.0)
```

[`currentAlong`](reference/simulation.md#drawncurrent-kt--currentalong) takes the `speed` in units a second and the `width` in units, so this one crosses its own width more than twice a second.
The drops that were on the line have been pulled out along it. The ones beside it have been turned, because
what flows along the line has to come back.

A [`Current`](reference/simulation.md#current-kt-current) is a sum of soft round eddies, and nothing else. Each one is a centre, a radius and a speed, and you can
move, add or remove any of them. There is no grid of velocities and no fluid is simulated: ask for the velocity
anywhere and it is worked out from the eddies that reach there.

[Open the starting point ↗](offline.html?file=assets/agent_transcripts/drawn_currents/metadata.edn),
or in Field choose **drawn_currents** under **Starting points**. It has every box on this page.

## Take hold of it

Here are two eddies and a tray of ink. The box draws each eddy with three things to pull: its
middle, the tip of its arrow, which is how fast it turns and which way, and its left edge. Drag anywhere
else and you draw a current through both. It shows as you make it:

```diffstatic {data-lang=kotlin}
import afield.geometry.marbling.*
import afield.simulation.flow.*

val sheet = Rect(0.0, 0.0, 640.0, 420.0)
val inks = [hexColor("#16324f"), hexColor("#c8402f"), hexColor("#e9b63a"), hexColor("#f6efdf")]
val drops = marbling(640, 420, paper = hexColor("#f4ead2")) { sprinkle(130, radius = 21, colors = inks, seed = 3) }

val eddies = [Eddy(190, 200, radius = 170, speed = 90), Eddy(400, 230, radius = 150, speed = -80)].toMutableList()
val drawn = mutableListOf<Current>()
var seconds = 2.0
var pen = [vec(0, 0)]

fun current() = drawn.fold(Current(eddies)) { all, one -> all + one }

fun draw(extra: Current? = null, rough: Boolean = false) {
    val now = if (extra == null) current() else current() + extra
    val ink =
        marbling(640, 420, paper = drops.paper) {
            steps += drops.steps
            add(now.carry(seconds))
        }.lines(tolerance = if (rough) 0.5 else 0.12)

    val marks = eddies.map { e ->
        fline {
            circle(e.x, e.y, e.radius)
            circle(e.x, e.y, 4)
            // the velocity where this eddy is fastest: pull its tip to change it
            moveTo(e.x + e.radius * Eddy.FASTEST, e.y)
            lineTo(e.x + e.radius * Eddy.FASTEST, e.y + e.speed)
            circle(e.x + e.radius * Eddy.FASTEST, e.y + e.speed, 5)
            color = vec(0, 0, 0, 0.75)
            thickness = 1.5
        }
    }
    val handles =
        eddies.indices.flatMap { k ->
            val e = eddies[k]
            [
                LinesHandle.xy("middle $k", e.x, e.y, priority = 2, radius = 14.0),
                LinesHandle.xy("speed $k", e.x + e.radius * Eddy.FASTEST, e.y + e.speed, priority = 3, radius = 14.0),
                LinesHandle.xy("edge $k", e.x - e.radius, e.y, priority = 1, radius = 14.0),
            ]
        }
    lines(
        ink + marks,
        channel = "pool",
        w = sheet.w,
        h = sheet.h,
        sizePanel = true,
        framing = LinesFraming.Fixed(0.0, 0.0, sheet.w, sheet.h),
        handles = handles,
        onDrag = ::touch,
    )
}

fun touch(e: LinesDragEvent) {
    val here = vec(e.x, e.y)
    val done = e.phase == LinesDragEvent.Phase.END
    val k = e.handle?.substringAfter(' ')?.toInt()
    if (k != null) {
        val old = eddies[k]
        eddies[k] = when (e.handle!!.substringBefore(' ')) {
            "middle" -> old.at(here)
            "speed" -> old.copy(speed = here.y - old.y)
            else -> old.copy(radius = max(20.0, here.distance(old.center).d))
        }
        draw(rough = !done)
        return
    }
    // anywhere else, draw a current
    pen = if (e.phase == LinesDragEvent.Phase.START) [here] else pen + here
    if (pen.size < 3) return
    val stroke = currentAlong(polylineFrom(pen), speed = 110, width = 36)
    if (done) drawn += stroke
    draw(if (done) null else stroke, rough = !done)
}

controlGroup("time") {
    slider("seconds", min = 0.0, max = 6.0, initialValue = seconds) {
        seconds = it
        draw()
    }
    button("clear") { down ->
        if (down) {
            drawn.clear()
            draw()
        }
    }
}
draw()
displayOpen("time")
displayOpen("pool")
```

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="720x640" capture-box="currents_by_hand" video="assets/drawn_currents/by_hand.mp4" fps="30" video-width="960" video-crf="28" transcript="../../dev_docs/agents/transcripts/docs_capture/currents_by_hand.yaml" hide-toasts=true padding="8" wait="0" timeout="400" embed=true hidden=true name="drawn-currents-by-hand" alt="A tray of ink with two eddies drawn on it as circles. The pointer pulls the left eddy's arrow down, then up past its middle, and the ink there unwinds and winds the other way; it carries the right eddy round in a loop, pulls its edge wider, and draws a wavy line across the sheet that pulls the ink along behind it"}
// The page position of a point on the sheet, in the drawing's own coordinates.
fun at(x: Double, y: Double): Pair<Double, Double> {
    val r =
        ui.eval(
                "const r = document.querySelector('.nested-svg-stage path').getBoundingClientRect(); return [r.left, r.top, r.width, r.height].join(',')",
            )
            .toString()
            .trim('"')
            .split(',')
            .map { it.toDouble() }
    return r[0] + r[2] * x / 640 to r[1] + r[3] * y / 420
}

// Drag through points on the sheet, as a hand would.
fun drag(points: List<Pair<Double, Double>>, ms: Long = 14) {
    val page = points.map { at(it.first, it.second) }
    ui.moveMouse(page[0].first, page[0].second, 3)
    ui.pause(80)
    ui.mouseDown()
    for (p in page.drop(1)) {
        ui.moveMouse(p.first, p.second, 1)
        ui.pause(ms)
    }
    ui.pause(80)
    ui.mouseUp()
    ui.pause(200)
}

fun line(x0: Double, y0: Double, x1: Double, y1: Double, n: Int) =
    (0..n).map { x0 + (x1 - x0) * it / n to y0 + (y1 - y0) * it / n }

ui.pause(200)
// turn the left eddy faster, then backwards
drag(line(230.0, 290.0, 230.0, 335.0, 8) + line(230.0, 335.0, 230.0, 95.0, 24))
// carry the right one about
drag((0..28).map { 400.0 + 70 * sin(it * 0.2244) to 230.0 + 60 * (1 - cos(it * 0.2244)) })
// make it wider
drag(line(250.0, 230.0, 180.0, 230.0, 12))
// and draw a current through the lot
drag((0..36).map { 40.0 + it * 15.5 to 330.0 - 60.0 * sin(it * 0.2) })
ui.pause(300)
```

[`Eddy(x, y, radius, speed)`](reference/simulation.md#current-kt-eddy) has its fastest place a little under a quarter of the way out, and does nothing at all
beyond its radius. A `speed` above 0 turns clockwise on the canvas, where y points down.

## See where it goes

[`streamlines`](reference/simulation.md#current-kt--current--streamlines) draws lines that the flow runs along, crowded where it is fast. [`path`](reference/simulation.md#current-kt--current--path) follows one grain from
where you drop it. This is the current from the top of the page again:

```diffstatic_runner {data-lang=kotlin capture="box" screenshot="assets/drawn_currents/lines.png" open-outputs="true" wait-output="true" wait-output-kind="display" wait="0.5" timeout="200" w="800" h="60" embed=true name="drawn-currents-lines" alt="On navy, pale blue streamlines crowd together along an arching stream and close in wide loops on either side. Orange dashes show how far a grain goes in a third of a second: long on the stream, short dots away from it"}
import afield.simulation.flow.*

val river = fline {
    moveTo(60, 330)
    cubicTo(220, 20, 380, 60, 420, 240)
    cubicTo(450, 400, 620, 400, 700, 120)
}
val current = currentAlong(river, speed = 100, width = 44)
val sheet = Rect(0.0, 0.0, 760.0, 440.0)

val night = fline {
    rect(sheet)
    filled = true
    stroked = false
    color = hexColor("#0c1220")
}
// where the lines crowd together the flow is fast
val streams = current.streamlines(sheet, count = 40).onEach {
    it.color = vec(0.45, 0.62, 0.85, 0.7)
    it.thickness = 1.0
}
// and where a grain of dust would go in the next third of a second
val drifts =
    (0..18)
        .flatMap { i -> (0..11).map { j -> current.path(vec(20 + i * 40, j * 40), 0.33) } }
        .onEach {
            it.color = hexColor("#ffb35c")
            it.thickness = 2.4
        }
showPlane([night] + streams + drifts, window = sheet, width = 760, height = 440, padding = 0.0)

// how well it does what was asked, all along the line
val measured =
    (0..200).map { k ->
        val p = river.cursor().setD(river.length() * k / 200).position()
        current.velocity(vec(p.x, p.y)).length()
    }
print("asked for 100 along the line, and got ${measured.min().f1} to ${measured.max().f1}")
```

The box asked for 100 all along the line, and prints what it got: between 96.8 and 102.0. Curves
gentler than this come closer. A line that bends in less than its own width gets the nearest flow there is.

At any point you can ask for

* `velocity(p)`, which way it goes and how fast,
* `vorticity(p)`, how fast it spins,
* `gradient(p)`, how the velocity changes from place to place, and
* `stream(p)`, the function whose contours are the streamlines.

`toImg` samples the flow on a grid, which is what
[Vector field topology](vector_field_topology.md) takes to find its centres and saddles.

## Carry something

[`current.carry(seconds)`](reference/simulation.md#current-kt--current--carry) is a map from where things are to where they will be. Give it a line and
you get the line as it would be then, still smooth curves. Give it to a
[marbling bath](marbling.md) with `add`, as the first box does, and it moves all the ink. Here is one
disc at five times, 1.6 seconds apart:

```diffstatic_runner {data-lang=kotlin capture="box" screenshot="assets/drawn_currents/carried.png" open-outputs="true" wait-output="true" wait-output-kind="display" wait="0.5" timeout="200" w="800" h="60" embed=true name="drawn-currents-carried" alt="A blue disc at the upper left, and the same disc four times later, in teal, gold, orange and red. Each is further along the stream and more drawn out, until the red one is a long hollow ribbon with a round head at the lower right"}
import afield.simulation.flow.*

// a stream that goes round a corner, and an eddy waiting beyond it
val flow = currentAlong(
    fline {
        moveTo(60, 90)
        cubicTo(420, 40, 300, 330, 700, 250)
    },
    speed = 100,
    width = 60,
) + Eddy(520, 170, radius = 200, speed = -60)

val disc = fline { circle(130, 95, 46) }
val hues = [hexColor("#5b8fd6"), hexColor("#4fb3bf"), hexColor("#e9b63a"), hexColor("#dd7a35"), hexColor("#c8402f")]
val later =
    hues.indices.map { k ->
        flow.carry(k * 1.6)(disc).also {
            it.color = hues[k]
            it.filled = true
            it.stroked = false
        }
    }
val streams = flow.streamlines(Rect(0.0, 0.0, 760.0, 380.0), count = 26).onEach {
    it.color = vec(0.55, 0.68, 0.9, 0.45)
    it.thickness = 0.8
}
showPlane(streams + later, window = Rect(0.0, 0.0, 760.0, 380.0), width = 760, height = 380, padding = 0.0)

print("areas: " + later.joinToString { abs(it.area2D()).f1 })
```

The flow never squeezes anything, so the ribbon at the end covers as much paper as the disc did. The
box prints the five areas, which run from 6648.4 to 6651.2. `carry(-seconds)` says where things came from.

## Keep it in a pond

[`walledBy`](reference/simulation.md#drawncurrent-kt--walledby) takes a current and an outline, and adds eddies along the outline until the flow runs beside it and not
through. An outline can have several pieces, so this pond has an island:

```diffstatic_runner {data-lang=kotlin capture="box" screenshot="assets/drawn_currents/pond.png" open-outputs="true" wait-output="true" wait-output-kind="display" wait="0.5" timeout="240" w="800" h="60" embed=true name="drawn-currents-pond" alt="A pond of teal, blue, gold and white ink with a sand-coloured shore and a round island. The ink is wound into long bands that follow the bank and go round the island, and none of it crosses the shore"}
import afield.geometry.marbling.*
import afield.graphics.nile.*
import afield.simulation.flow.*

val sheet = Rect(0.0, 0.0, 760.0, 460.0)
val bank = fline {
    moveTo(60, 230)
    cubicTo(40, 60, 250, 20, 370, 80)
    cubicTo(520, 0, 740, 70, 715, 240)
    cubicTo(700, 440, 500, 440, 400, 390)
    cubicTo(250, 460, 80, 420, 60, 230)
    close()
    circle(450, 235, 55) // an island
    color = hexColor("#20160e")
    thickness = 4.0
}
val stroke = fline {
    moveTo(170, 310)
    cubicTo(60, 150, 260, 90, 360, 160)
    cubicTo(420, 200, 560, 60, 610, 190)
    cubicTo(650, 300, 540, 370, 430, 335)
}
val free = currentAlong(stroke, speed = 100, width = 40)
val kept = free.walledBy(bank)
print("crossing the bank, at most: ${free.crossing(bank).f3} before, ${kept.crossing(bank).f3} after")

val inks = [hexColor("#1d6f8a"), hexColor("#0f3b57"), hexColor("#e9b63a"), hexColor("#dfeee8")]
val water = marbling(760, 460, paper = hexColor("#8ec5c1")) {
    sprinkle(240, radius = 17, colors = inks, seed = 8)
}
// everything outside the bank, and the island, as one shape with a hole in it
val land = fline {
    rect(sheet)
    filled = true
    stroked = false
    color = hexColor("#d9c9a3")
}
land += bank
land.fillRule = FillRule.EVEN_ODD

val ink = marbling(760, 460, paper = water.paper) {
    steps += water.steps
    add(kept.carry(5.0))
}
showPlane(ink.lines() + land + bank, window = sheet, width = 760, height = 460, padding = 0.0)
```

The bank is close to watertight. Before, the current crossed it at up to 23.8 units a second, and after at
no more than 0.9. A smaller `grain` closes it further and takes longer.

## Draw it on the canvas

A stroke of [the drawing layer](drawing_and_notation.md) is a line like any other. Run this box, press ++alt+d++, pick
the pencil and draw on the sheet it puts beside itself. The ink moves when you lift the pen:

```diffstatic {data-lang=kotlin}
import afield.geometry.marbling.*
import afield.simulation.flow.*

val inks = [hexColor("#16324f"), hexColor("#c8402f"), hexColor("#e9b63a"), hexColor("#f6efdf")]
val drops = marbling(720, 420, paper = hexColor("#f4ead2")) { sprinkle(200, radius = 18, colors = inks, seed = 5) }

// where to draw: a sheet on the canvas, to the right of the picture
val corner = vec(frame.x + 860, frame.y)

fun pour() {
    val flow =
        notation.strokes
            .map { stroke ->
                currentAlong(stroke.toFLine() - corner, speed = 110, width = 36)
            }
            .fold(Current([])) { all, one -> all + one }
    val ink = marbling(720, 420, paper = drops.paper) {
        steps += drops.steps
        add(flow.carry(2.5))
    }
    showPlane(ink.lines(), window = ink.sheet, width = 720, height = 420, padding = 0.0)
    print("${notation.strokes.size} strokes, $flow")
}
notation("sheet") {
    roughness = 0.0
    rect(corner.x, corner.y, 720, 420, label = "draw here")
}
notation.onStroke { pour() }
pour()
```

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1850x640" capture-box="currents_layer" screenshot="assets/drawn_currents/canvas.png" transcript="../../dev_docs/agents/transcripts/docs_capture/currents_layer.yaml" hide-toasts=true padding="0" wait="0" timeout="400" embed=true hidden=true name="drawn-currents-canvas" alt="Field's canvas with the drawing tools open. On the right, in a frame labelled draw here, a pencil has drawn a wave, a ring and a short straight stroke. On the left the ink has been pulled along the same three lines"}
// The page position of a point on the canvas; the camera has not moved, so they are the same.
fun stroke(points: List<Pair<Double, Double>>) {
    ui.moveMouse(points[0].first, points[0].second, 12)
    ui.pause(300)
    ui.mouseDown()
    for ((x, y) in points.drop(1)) {
        ui.moveMouse(x, y, 1)
        ui.pause(40)
    }
    ui.mouseUp()
    ui.pause(1800)
}

ui.moveMouse(1400.0, 560.0)
ui.press("Alt+KeyD")
ui.pause(1500)
ui.press("p")
ui.pause(500)
stroke((0..60).map { 1150.0 + it * 10 to 330.0 + 110 * sin(it * 0.1) })
stroke((0..44).map { 1620.0 + 75 * cos(it * 0.1428) to 220.0 + 75 * sin(it * 0.1428) })
stroke((0..30).map { 1160.0 + it * 6 to 470.0 - it * 3 })
ui.pause(800)
```

## Pour in some dust

A shader can use a current too. `currentHere` gives one a name, and any shader in that box or beneath
it can then include it:

```diffstatic {data-lang=kotlin}
prop(river) = currentAlong(stroke, speed = 170, width = 80)
currentHere("river") { river }
```

```diffstatic {data-lang=glsl}
#include "currents/river"

vec2 v = river_velocity(p);         // which way, and how fast
vec2 q = river_carry(p, dt);        // where p will be
float w = river_vorticity(p);       // how fast it spins there
```

Assign a new current to `river` and the shader has it on the next frame. In the starting point it moves 65,536 grains
of a [particle sketch](agent_transcripts.md#particles_sketchbook), orange where the water turns one way and blue where it turns the
other. **Drag in the window to draw another current**, and press **undo** to take it back.

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="currents_renderer" transcript="../../dev_docs/agents/transcripts/docs_capture/currents_dust.yaml" video="assets/drawn_currents/dust.mp4" video-width="960" video-crf="31" duration="8" wait="6" timeout="400" embed=true hidden=true name="drawn-currents-dust" alt="Thousands of grains on black. An arch of bright dust climbs from the lower left, falls and runs into a small round whirl at the right, orange on the inside of each bend and blue on the outside, with faint grains drifting back around it"}
// The transcript builds the window, the river and the dust, and launches them.
```

These are the two boxes. The first turns strokes into the river, and walls it with the edge of the window so that no
dust is lost:

```diffstatic {data-lang=kotlin}
import afield.graphics.vulkan.util.WindowPointer
import afield.simulation.flow.*

val width = 80 // of a current, in window points
val speed = 170 // points a second

// two currents to begin with. Drag in the window to draw more
var strokes = [
    fline {
        moveTo(130, 620)
        cubicTo(120, 80, 560, 40, 610, 380)
        cubicTo(650, 700, 1030, 720, 1080, 170)
    },
    fline { circle(930, 480, 120) },
]
var pen = [vec(0, 0)]

// everything drawn, turned back at the edges of the window
val edge = fline { rect(4, 4, 1192, 752) }
fun flow() = strokes.map { currentAlong(it, speed, width) }.reduce { all, one -> all + one }.walledBy(edge)
prop(river) = flow()

// the shaders beneath read whatever `river` is now
currentHere("river") { river }

var drawing = false
WindowPointer(window, "river-pen") { p ->
    val here = vec(p.x, p.y)
    if (p.down && !drawing && p.inside) {
        drawing = true
        pen = [here]
    } else if (p.down && drawing && here.distance(pen.last()) > 12) {
        // the stroke so far is a current already, on top of the ones before it
        pen = pen + here
        if (pen.size == 3) strokes = strokes + polylineFrom(pen)
        if (pen.size > 3) strokes = strokes.dropLast(1) + polylineFrom(pen)
        if (pen.size > 2) river = flow()
    } else if (!p.down) drawing = false
}

controlGroup("river") {
    button("undo") { down ->
        if (down && strokes.size > 1) {
            strokes = strokes.dropLast(1)
            river = flow()
        }
    }
}
displayOpen("river")
```

and the second is a sheet of dust whose `compute` tab asks the river where to go:

```diffstatic {data-lang=glsl}
#version 450
#include "particles/sketch"
#include "currents/river"

void spawn(vec2 at) {
    p.pos = at;
    p.radius = 0.75;
}

void eachPair(Particle other, Pair pair) {
}

void update() {
    // the dust has no weight: its velocity is the flow's, taken half a step ahead
    p.vel = river_velocity(river_carry(p.pos, dt * 0.5));
    // a grain that slips past the edge starts again anywhere, so the scatter stays even
    if (any(lessThan(p.pos, vec2(0.0))) || any(greaterThan(p.pos, world.size))) {
        p.pos = vec2(random(), random()) * world.size;
        p.vel = vec2(0.0);
    }

    // coloured by which way it is spinning, and brighter where it is fast
    float spin = river_vorticity(p.pos) / 12.0;
    float fast = clamp(length(p.vel) / 170.0, 0.0, 1.0);
    vec3 still = vec3(0.20, 0.27, 0.42);
    vec3 warm = vec3(1.00, 0.62, 0.20);
    vec3 cool = vec3(0.25, 0.80, 0.90);
    vec3 moving = mix(cool, warm, smoothstep(-0.5, 0.5, spin));
    p.color = vec4(mix(still, moving + 0.25 * fast, smoothstep(0.02, 0.5, fast)), 0.16 + 0.6 * fast);
}

void draw() {
}
```

## Let the eddies carry each other

Until now the eddies have stayed where they were put. [`adrift`](reference/simulation.md#current-kt--current--adrift) lets each be carried by all the others. Two that turn the same
way circle each other, and two that turn opposite ways set off side by side. Here are two such pairs, one
behind the other, and the one behind keeps slipping through the one in front:

```diffstatic_runner {data-lang=kotlin capture="box" execution="launch" video="assets/drawn_currents/pairs.mp4" duration="12" fps="15" open-outputs="true" wait-output="true" wait-output-kind="display" wait="0.2" timeout="300" w="700" h="60" embed=true name="drawn-currents-pairs" alt="An orange target above a blue one on navy, with four small white rings between them. The rings move to the right in two pairs, the rear pair slipping through the front pair, and draw the targets out behind them into long striped leaves"}
import afield.geometry.marbling.*
import afield.simulation.flow.*

// two opposite pairs, one behind the other: the lower eddy of each turns clockwise and the upper one the other way
val pairs = Current(
    [150.0, 230.0].flatMap { x -> [Eddy(x, 175, radius = 170, speed = -70), Eddy(x, 265, radius = 170, speed = 70)] },
)
val drops = marbling(660, 440, paper = hexColor("#10182a")) {
    rings(190, 145, count = 8, radius = 78, colors = [hexColor("#f2b134"), hexColor("#10182a")])
    rings(190, 295, count = 8, radius = 78, colors = [hexColor("#4fb3bf"), hexColor("#10182a")])
}

val tick = 0.05
var now = pairs
val moves = mutableListOf<MarblingMap>()

loop {
    // carry the ink a little way, and then the eddies
    moves += now.carry(tick)
    now = now.adrift(tick)
    if (moves.size > 150) {
        moves.clear()
        now = pairs
    }
    val ink =
        marbling(660, 440, paper = drops.paper) {
            steps += drops.steps
            steps += moves
        }.lines(tolerance = 0.25)
    val middles = fline {
        now.eddies.forEach { circle(it.x, it.y, 4) }
        color = vec(1, 1, 1, 0.9)
        thickness = 1.5
    }
    showPlane(ink + middles, window = Rect(0.0, 0.0, 660.0, 440.0), width = 660, height = 440, padding = 0.0)
    delay(50)
}
```

This is the one part of the page that behaves like a fluid, and it is an approximation. Vortices in a thin sheet of water do
move each other about like this while they are far apart. When they are close they also pull each other out
of shape and merge, and these cannot: an eddy keeps its radius and its speed for ever.

## Fit one to a flow you have

[`fitCurrent`](reference/simulation.md#drawncurrent-kt--fitcurrent) goes the other way. Say where the eddies are and what the flow should do in some places, and it finds their speeds.
`currentAlong` and `walledBy` are both this underneath. The targets can come from anywhere. These ones run along
the contours of light and shade in Vermeer's *Girl with a Pearl Earring*, and the brush strokes then
follow the flow. There are 14,000 of them, a few seconds' work, so the box paints inside `go { }` and off Field's main loop:

```diffstatic_runner {data-lang=kotlin capture="box" screenshot="assets/drawn_currents/portrait.png" scale="1.4" open-outputs="true" wait-output="true" wait-output-kind="display" wait-output-channel="main" wait="1" timeout="300" w="940" h="60" embed=true name="drawn-currents-portrait" alt="Vermeer's girl with a pearl earring in brush strokes that curve with her cheek, her turban and the folds of her collar"}
import afield.geometry.topology.vectorfield.*
import afield.media.image.*
import afield.simulation.flow.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg", 3).resize(272, 320)

// the flow that runs along the contours of her brightness, with the light on one side
val shade = girl.luma().gaussianBlur(5.0)
val along = VectorFieldTopology.gradientOf(shade, rotate = true)

val gap = 12
val places = (0..320 step gap).flatMap { y -> (0..272 step gap).map { x -> Eddy(x, y, radius = 3.2 * gap, speed = 0) } }
val wanted =
    (2 until 320 step 4).flatMap { y ->
        (2 until 272 step 4).flatMap { x -> flowTargets(vec(x, y), vec(along.get(x, y, 0), along.get(x, y, 1)) * 1000) }
    }
val flow = fitCurrent(places, wanted, ridge = 1e-3)
print("$flow, fastest ${flow.eddies.maxOf { abs(it.speed) }.f1}")

// a brush stroke from each of these points, going where the flow goes, in the colour it starts on
val random = kotlin.random.Random(2)
fun strokes(count: Int, wide: Double, long: Double) = count { _ ->
    val p = vec(random.nextDouble() * 271, random.nextDouble() * 319)
    // the 8 keeps the strokes short enough to hold her likeness; take it out and the brush runs away with her
    val speed = flow.velocity(p).length().d * 8
    flow.path(p, long / max(speed, 2.0)).apply {
        color = vec(
            girl.sampleBilinear(p.x.d, p.y.d, 0),
            girl.sampleBilinear(p.x.d, p.y.d, 1),
            girl.sampleBilinear(p.x.d, p.y.d, 2),
            1,
        )
        thickness = wide * 4
    }
}

// painted over the picture itself, broad strokes first, while Field gets on with everything else
go {
    val painting = runInterruptible(Dispatchers.Default) {
        girl.drawFLines(strokes(5000, 4.5, 26.0) + strokes(9000, 1.6, 15.0), scale = 4.0)
    }
    showImg(painting, maxSide = 900)
}
```

### Let her look at the painting

The flow came from a picture, and now there is another picture. So read the light and shade in the painting, fit a flow to that,
and paint her again:

```diffstatic {data-lang=kotlin}
import afield.geometry.topology.vectorfield.*
import afield.media.image.*
import afield.simulation.flow.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg", 3).resize(272, 320)

// the flow that runs along the contours of a picture's brightness, with the light on one side
val gap = 12
val places = (0..320 step gap).flatMap { y -> (0..272 step gap).map { x -> Eddy(x, y, radius = 3.2 * gap, speed = 0) } }
fun contours(picture: Img): Current {
    val along = VectorFieldTopology.gradientOf(picture.luma().gaussianBlur(5.0), rotate = true)
    val wanted =
        (2 until 320 step 4).flatMap { y ->
            (2 until 272 step 4).flatMap { x ->
                flowTargets(vec(x, y), vec(along.get(x, y, 0), along.get(x, y, 1)) * 1000)
            }
        }
    return fitCurrent(places, wanted, ridge = 1e-3)
}

// a brush stroke from each of these points, going where the flow goes, in the colour it starts on
val random = kotlin.random.Random(2)
fun strokes(from: Img, flow: Current, count: Int, wide: Double, long: Double) = count { _ ->
    val p = vec(random.nextDouble() * 271, random.nextDouble() * 319)
    val speed = flow.velocity(p).length().d
    flow.path(p, long / max(speed, 2.0)).apply {
        color = vec(
            from.sampleBilinear(p.x.d, p.y.d, 0),
            from.sampleBilinear(p.x.d, p.y.d, 1),
            from.sampleBilinear(p.x.d, p.y.d, 2),
            1,
        )
        thickness = wide * 3
    }
}

// 1 paints from her every time; at 0 there is only the last painting to go by, and she melts
var remember = 1.0
controlGroup {
    slider("remember her", min = 0.0, max = 1.0, initialValue = remember) { remember = it }
}

// paint her, look at the painting, and paint her again along what you see
frames {
    var last = girl
    while (frame()) {
        val painting = runInterruptible(Dispatchers.Default) {
            val from = last.overlay(girl, opacity = remember)
            val flow = contours(last)
            from.drawFLines(strokes(from, flow, 5000, 2.5, 15.0) + strokes(from, flow, 9000, 0.6, 3.0), scale = 3.0)
        }
        showImg(painting, maxSide = 900)
        // back to her own size, or every painting would need more eddies than the one before
        last = painting.resize(272, 320)
    }
}
```

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="812x1092" capture-box="currents_again" video="assets/drawn_currents/again.mp4" fps="8" video-width="960" video-crf="28" transcript="../../dev_docs/agents/transcripts/docs_capture/currents_again.yaml" hide-toasts=true padding="8" wait="0" timeout="600" embed=true hidden=true name="drawn-currents-again" alt="A slider called remember her above the girl with a pearl earring in brush strokes. She is painted again about once a second, and her mouth, her turban and the folds of her collar move each time. The slider goes to 0 and she loses her eyes and mouth and softens into large shapes; it goes back to 1 and she returns, in rough strokes at first"}
// Wait for some more paintings to be shown.
var seen = ""
fun paintings(count: Int) {
    var left = count
    var tries = 0
    while (left > 0) {
        check(tries++ < 600) { "no new painting in a minute" }
        val now =
            ui.eval(
                    "const i = [...document.querySelectorAll('img')].filter(i => i.getBoundingClientRect().width > 200).pop(); return i ? i.src.length + ':' + i.src.slice(-200) : ''",
                )
                .toString()
                .trim('"')
        if (now.length > 2 && now != seen) {
            seen = now
            left--
            tries = 0
        }
        ui.pause(100)
    }
}

// Drag the slider to one end of its track.
fun remember(end: Int) {
    val (x, y, to) =
        ui.eval(
                "const v = document.querySelector('[data-slider-id] .field-slider-visual'); const t = v.querySelector('.slider-thumb').getBoundingClientRect(); const b = v.getBoundingClientRect(); return [t.x + t.width / 2, t.y + t.height / 2, $end ? b.right + 20 : b.left - 20].join(',')",
            )
            .toString()
            .trim('"')
            .split(',')
            .map { it.toDouble() }
    ui.moveMouse(x, y, 3)
    ui.mouseDown()
    ui.moveMouse(to, y, 16)
    ui.mouseUp()
    val now =
        ui.eval("return document.querySelector('[data-slider-id]').getAttribute('aria-valuenow')")
            .toString()
            .trim('"')
            .toDouble()
    check(now == end.toDouble()) { "the slider is at $now, not $end" }
}

ui.eval(
    "return window.fieldBackdoorPrepareBoxScreenshot({ uid: 'currents_again', openOutputs: true, expectOutputs: 'panel' });",
)
paintings(6)
remember(0)
paintings(14)
remember(1)
paintings(8)
```

Her colours are still her own, so she stays herself while the brush changes its mind. Take **remember her** down
and the colours come from the last painting too. Then every stroke smears what the one before it left, and she melts. Bring it back up
and she returns: roughly at first, because the strokes still follow the melted face, and then as herself.

## How it works

An eddy is a smooth hill, and water runs round a hill along its contours, faster where it is steeper. Any flow made that way
has as much coming into every place as going out. Hills add up to another hill, so the same is true of any number of
eddies, wherever you put them. That is why nothing has to be corrected after a drag.

The hill is a Wendland function, (1 − *r*)⁶(35*r*² + 18*r* + 3) with *r* the distance from the centre as a fraction of the radius. It
reaches 0 at the edge and flattens out so gently that the velocity and its first derivatives have no
step there. Because it stops, a point only has to ask the few eddies that reach it, in Kotlin and in the shader.

A drawn line gets three rows of eddies on either side, small ones close in and larger ones further out. Their speeds are the least-squares
answer to: full speed on the line, half of it half a width away, and still beyond that.

Describing a flow by the centres, radii and strengths of divergence-free kernels comes from
[SimDFKs](https://arxiv.org/abs/2601.17693) by Jingrui Xing, Yizao Tang, Xingyu Ni, Mengyu Chu and Baoquan Chen (2026).
They go on to simulate fluids with it, in two dimensions and three, by optimising the kernels at every step to follow the fluid equations.
This page takes the description and leaves out the simulation.

## Where to go next

- Open the [drawn_currents starting point](agent_transcripts.md#drawn_currents) and change the first line.
- [Marbling with lines](marbling.md) has drops, combs and swirls to use in the same bath as a current.
- [Vector field topology](vector_field_topology.md) finds the centres, saddles and boundaries in a flow.
- For a fluid that is really simulated, on the GPU, see [the lattice Boltzmann wind tunnel](afield_four_graphics.md#lattice-boltzmann)
  and the box of smoke after it.
- Something to try: `swell` sets the speed along the line, from 0 at its start to 1 at its end, so a pen's pressure could drive it. Another:
  move a few of a portrait's eddies in a loop and paint it again.
- The source is [`Current.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/simulation/flow/Current.kt),
  [`DrawnCurrent.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/simulation/flow/DrawnCurrent.kt)
  and [`ShaderCurrent.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/simulation/flow/ShaderCurrent.kt).
