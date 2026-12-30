# A Dancer in Two Sheets

Six drawings of a dancer are printed on top of one another on one sheet of paper. Lay a sheet of black stripes over it and only one of
them shows. Slide the stripes and the dancer moves.

```diffstatic_runner {data-lang=kotlin video="assets/chain_paper_dancer/dancer.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="20" real-time=true timeout="300" w="640" clip="14,36,720,640" embed=true name="paper-dancer-sheets" alt="The dark shape of a dancer behind black and yellow stripes. The arms open, one leg swings up behind as the body tips forward and turns, and the dancer comes upright with arms open again, over and over."}
// Six moments of a recorded dance on one page, and a striped sheet that shows them one at a time, in millimetres.
import afield.animation.mocap.*
import afield.io.mocap.Bvh

val page = Rect(0.0, 0.0, 180.0, 160.0)
val paper = vec(1.0, 0.80, 0.33, 1.0)
val ink = vec(0.07, 0.06, 0.13, 1.0)

:::fold the dancer's body, a skirt and the bare bones
// Ten strokes from joint to joint, with a radius at every joint. In these units the dancer stands about 27 high.
val sides =
    ["Left", "Right"].flatMap { side ->
        [
            ["UpLeg" to 1.6, "Leg" to 1.0, "Foot" to 0.5, "ToeBase" to 0.5, "ToeBase_end" to 0.3].map { (joint, r) ->
                side + joint to r
            },
            ["Arm" to 0.9, "ForeArm" to 0.6, "Hand" to 0.42, "HandIndex1_end" to 0.28].map { (joint, r) ->
                side + joint to r
            },
            ["${side}UpLeg" to 1.6, "Spine" to 1.35, "Spine1" to 1.45, "${side}Arm" to 0.95],
        ]
    }
val middle: List<List<Pair<String, Double>>> = [
    ["LeftUpLeg" to 1.6, "RightUpLeg" to 1.6],
    ["LeftArm" to 0.9, "Neck1" to 0.75, "RightArm" to 0.9],
    ["Spine1" to 1.6, "Neck1" to 0.75, "Head" to 0.7],
    ["Head" to 1.1, "Head_end" to 1.0],
]

// Where a joint falls on the paper, seen from `view` degrees around the dancer.
fun seen(p: Vec3, view: Double) = vec(p.x * cos(view * PI / 180) + p.z * sin(view * PI / 180), -p.y)

fun body(pose: Map<String, Vec3>, view: Double) =
    (sides + middle).map { stroke ->
        val knots = stroke.map { (joint, radius) -> seen(pose.getValue(joint), view).let { vec(it.x, it.y, radius) } }
        sweptCircleStroke(knots, samplesPerSegment = 2, flatness = 0.02, corners = knots.indices.toList()).shell
    }

// A long skirt is the hull of the hips and both shins.
fun skirt(pose: Map<String, Vec3>, view: Double) = fline {
    for (side in ["Left", "Right"]) {
        val hip = seen(pose.getValue("${side}UpLeg"), view)
        val hem = seen(pose.getValue("${side}Leg") * 0.4 + pose.getValue("${side}Foot") * 0.6, view)
        circle(hip.x, hip.y, 1.6)
        circle(hem.x, hem.y, 1.3)
    }
}.byConvexHull2D()

// The bare skeleton, all one thin width.
fun bones(pose: Map<String, Vec3>, view: Double) =
    (sides + middle).map { stroke ->
        val knots = stroke.map { (joint, _) -> seen(pose.getValue(joint), view).let { vec(it.x, it.y, 0.2) } }
        sweptCircleStroke(knots, samplesPerSegment = 2, flatness = 0.02, corners = knots.indices.toList()).shell
    }
:::endfold

// Each take, and where to stand to watch it.
val takes = ["05_07" to 30.0, "05_18" to 100.0, "05_14" to 150.0, "05_02" to 60.0]
var take = 0
var turn = 0
var around = 0.0
var figure = 0
var count = 6
var strip = 0.5

// Thirty poses a second, and the stretches of the dance that come back to where they began.
val dances = takes.map { (name, _) -> Bvh.read("public/docs/assets/temporal_memory/cmu_05/$name.bvh.gz") }
val poses = dances.map { dance -> (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) } }
val turns = poses.map { it.loops(dt = 1 / 30.0, count = 3) }

fun drawings(): List<List<FLine>> {
    val view = takes[take].second + around
    val figures =
        poses[take].closed(turns[take][turn], count).map { pose ->
            when (figure) {
                0 -> body(pose, view)
                1 -> body(pose, view) + skirt(pose, view)
                else -> bones(pose, view)
            }
        }
    // As large as the page allows, standing on the same floor in every drawing.
    val all = fline { figures.flatten().forEach { nodes.addAll(it.nodes) } }.tightBounds2D()
    val scale = min((page.w - 12) / all.w, (page.h - 12) / all.h)
    val corner = vec(page.w / 2 - (all.x + all.w / 2) * scale, page.h - 6 - (all.y + all.h) * scale)
    return figures.map { lines -> lines.map { (it * scale + corner).apply { filled = true } } }
}

var grid = barrierGrid(drawings(), strip, page, ink)
fun redraw() {
    grid = barrierGrid(drawings(), strip, page, ink)
}

var at = 0.0
var speed = 1.0
var striped = true

val yellow = fline {
    rect(page)
    filled = true
    color = paper
}
fun bars(at: Double, over: Rect = page) = grid.bars(at, over = over).apply { color = ink }

// Two pages of 200 by 180 mm: the dancer for bright paper, and the stripes, a little wider, for clear film.
val folder = FileManager.current()
fun save() {
    val pages = ["dancer.svg" to grid.picture, "dancer-stripes.svg" to bars(0.0, over = Rect(-8.0, -6.0, 196.0, 172.0))]
    val files = pages.map { (name, drawing) ->
        folder.path("%document/$name").toFile().apply {
            writeText(drawToSVGPage([drawing + vec(10, 10)], 200.0, 180.0))
        }
    }
    markdown(
        "saved",
        "Print both at 100%, the dancer on bright paper and the stripes on clear film:\n\n" +
            files.joinToString("\n") { "- `$it`" },
    )
}

// Dragging slides the sheet by hand.
var held = false
var grab = 0.0
fun drag(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) grab = at - e.x / strip
    at = grab + e.x / strip
    held = e.phase != LinesDragEvent.Phase.END
}

// Left to itself the sheet rests on each drawing and then steps to the next.
fun rest(at: Double) = floor(at) + ((at - floor(at) - 0.35) / 0.3).coerceIn(0.0, 1.0)

// `at` is the drawing under the slits; between two whole numbers there is some of each.
fun show(at: Double) = lines(
    [yellow, grid.picture, bars(at)].take(if (striped) 3 else 2),
    channel = "dancer",
    w = 720.0,
    h = 640.0,
    fitToSize = true,
    framing = LinesFraming.fixed(0.0, 0.0, page.w, page.h),
    sizePanel = true,
    onDrag = ::drag,
)
show(0.0)

controlGroup("dance") {
    keys("05_07", "05_18", "05_14", "05_02") { key, down ->
        if (down) {
            take = key
            turn = 0
            redraw()
        }
    }
    keys("first turn", "second", "third") { key, down ->
        if (down) {
            turn = key.coerceAtMost(turns[take].lastIndex)
            redraw()
        }
    }
    keys("body", "skirt", "bones") { key, down ->
        if (down) {
            figure = key
            redraw()
        }
    }
}
controlGroup("sheet") {
    slider("walk around", -180.0, 180.0, step = 5.0, initialValue = 0.0) {
        around = it
        redraw()
    }
    slider("drawings", 3.0, 10.0, step = 1.0, initialValue = 6.0) {
        count = it.toInt()
        redraw()
    }
    slider("strip width", 0.3, 1.5, step = 0.1, initialValue = strip) {
        strip = it
        redraw()
    }
    slider("speed", 0.0, 2.0, step = 0.1, initialValue = speed) { speed = it }
    checkbox("striped sheet", initialValue = true) { striped = it }
    button("save both sheets to print") { down -> if (down) save() }
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    val stretch = turns[take][turn]
    val seconds = (stretch.end - stretch.start) / 30.0
    // At speed 1 the drawings pass as fast as the dancer moved.
    if (!held) at += speed * count / seconds * (now - last)
    last = now
    val sheet = if (held) at else rest(at)
    show(sheet)
    markdown(
        "moment",
        "Drawing **${sheet.roundToInt().mod(count) + 1}** of $count, from **${seconds.f1}** seconds of the dance.",
    )
    delay(16)
}
```

The dance is a [motion capture recording](motion_recordings.md#living-motion-trees) of a modern dancer, from Carnegie Mellon's
library. The sheets are a [barrier grid](explainer_moire.md#a-picture-that-walks): each drawing keeps every sixth strip of itself, so all six fit on
one page, and the slits between the bars uncover the strips of one drawing at a time.

- **Drag the figure** to slide the sheet by hand. Half a millimetre brings up the next drawing. Slide it back and the dance runs backwards.
- **05_07** to **05_02** choose the recording, and **first turn**, **second** and **third** a stretch of it.
- **Skirt** and **bones** give you another figure.
- **Walk around** moves you round the dancer.
- **Drawings** and **strip width** set how the page is cut. More drawings make a smoother dance and a darker one, because less of the paper
  shows through the slits.
- Clear **striped sheet** to see the page underneath, all six drawings at once.

Left alone, the sheet moves at the speed of the dance, and rests for a moment on each drawing.

## Find a turn that comes back

Push the sheet by six strips and you are back at the first drawing. So the dance on the paper has to end where it began, and a
recorded dance hardly ever does. It does come close now and then: a dancer who turns on the spot is soon facing the same way with the
arms open again. [`loops`](reference/animation.md#motionloops-kt--loops) looks for those places. This box shows the best one in take 05_07, and how near it comes:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_paper_dancer/turn.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" wait="2" timeout="300" padding="12" scale="2" embed=true name="paper-dancer-turn" alt="Above, on yellow paper, the dark shape of a dancer with arms open over a red one in nearly the same pose, then six dark drawings of a turn on one leg. Below, a curve of the distance from the first pose over ten seconds: it is zero at 4.9 seconds, climbs to 0.4, and drops to about 0.1 at 6.3 seconds."}
// Where a recorded dance comes back to a pose it has already been in, and six drawings from that stretch.
import afield.animation.mocap.*
import afield.io.mocap.Bvh

val take = "05_07"
val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/$take.bvh.gz")
val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) } // 30 a second
val turn = poses.loops(dt = 1 / 30.0).first()
val cycle = poses.closed(turn, 6)

:::fold the dancer's body
// Ten strokes from joint to joint, with a radius at every joint. In these units the dancer stands about 27 high.
val sides =
    ["Left", "Right"].flatMap { side ->
        [
            ["UpLeg" to 1.6, "Leg" to 1.0, "Foot" to 0.5, "ToeBase" to 0.5, "ToeBase_end" to 0.3].map { (joint, r) ->
                side + joint to r
            },
            ["Arm" to 0.9, "ForeArm" to 0.6, "Hand" to 0.42, "HandIndex1_end" to 0.28].map { (joint, r) ->
                side + joint to r
            },
            ["${side}UpLeg" to 1.6, "Spine" to 1.35, "Spine1" to 1.45, "${side}Arm" to 0.95],
        ]
    }
val middle: List<List<Pair<String, Double>>> = [
    ["LeftUpLeg" to 1.6, "RightUpLeg" to 1.6],
    ["LeftArm" to 0.9, "Neck1" to 0.75, "RightArm" to 0.9],
    ["Spine1" to 1.6, "Neck1" to 0.75, "Head" to 0.7],
    ["Head" to 1.1, "Head_end" to 1.0],
]

// Where a joint falls on the paper, seen from `view` degrees around the dancer.
fun seen(p: Vec3, view: Double) = vec(p.x * cos(view * PI / 180) + p.z * sin(view * PI / 180), -p.y)

fun body(pose: Map<String, Vec3>, view: Double) =
    (sides + middle).map { stroke ->
        val knots = stroke.map { (joint, radius) -> seen(pose.getValue(joint), view).let { vec(it.x, it.y, radius) } }
        sweptCircleStroke(knots, samplesPerSegment = 2, flatness = 0.02, corners = knots.indices.toList()).shell
    }
:::endfold

fun drawn(pose: Map<String, Vec3>, color: Vec4) =
    body(pose, view = 30.0).map { line ->
        line.apply {
            filled = true
            this.color = color
        }
    }

// The first pose, and in red the one that comes back to it, both standing on the same spot.
fun home(pose: Map<String, Vec3>) =
    pose.getValue("Hips").let { hips -> pose.mapValues { it.value - vec(hips.x, 0, hips.z) } }
val ends =
    drawn(home(poses[turn.end]), vec(0.86, 0.22, 0.12, 1.0)) +
        drawn(home(poses[turn.start]), vec(0.07, 0.06, 0.13, 1.0))
val six = cycle.flatMapIndexed { i, pose -> drawn(home(pose), vec(0.07, 0.06, 0.13, 1.0)) + vec(36 + 27 * i, 0) }
val sheet = fline {
    rect(-16, -42, 204, 52)
    filled = true
    color = vec(1.0, 0.80, 0.33, 1.0)
}
lines([sheet] + ends + six, channel = "one turn", w = 1020.0, h = 260.0, fitToSize = true, sizePanel = true)

// How far every joint is from where it was at the start of the turn, on average, in heights of the dancer.
val first = home(poses[turn.start])
val apart = poses.map { pose -> home(pose).map { (joint, p) -> p.distance(first.getValue(joint)) }.average() / 27 }
showSignals(
    "distance from the first pose" to apart,
    x = poses.indices.map { it / 30.0 },
    channel = "distance",
    xTitle = "seconds into the dance",
    yTitle = "distance, in heights",
    marks = ["first pose" to turn.start / 30.0, "back again" to turn.end / 30.0],
    width = 1020,
    height = 300,
)
displayOpen("one turn")
displayOpen("distance")
```

On the left, the black figure is the first pose and the red one is where the dancer is 1.4 seconds later. In between, one leg goes up behind,
the body tips over and the whole figure turns once around. The curve shows how far the dancer is from that first pose through the whole
take. It dips again at 6.3 seconds, when the turn is complete.

`poses.loops(dt)` compares the poses at both ends of every stretch from 0.8 to 3 seconds long. A stretch is good when its two ends agree in pose and
speed and plenty happens in between, so standing still does not count. Each result has:

- `start` and `end`, the two poses that match;
- `gap`, how far apart they are, as a fraction of the dancer's height;
- `motion`, how much the body moves in between, in the same measure.

`poses.closed(turn, 6)` then takes six evenly spaced poses and spreads what is left of the gap over them. Travel across the floor is part of the
gap, so a dancer who crosses the room while turning stays in the middle of the page.

## Give the dancer a body

A recording holds the positions of the joints, 38 points in the air. A skeleton drawn through them nearly vanishes behind the stripes. Here is
one moment of the turn as bones, as a body, and in a long skirt, each seen through the same slits:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_paper_dancer/inks.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" wait="2" timeout="300" padding="12" scale="2" embed=true name="paper-dancer-ink" alt="Six panels of one pose, one leg up behind and an arm reaching high. In the top row yellow strips on black show a skeleton, a body and a body in a skirt, all broken into thin lines. In the bottom row the same three are solid black shapes against yellow and black stripes."}
// One moment of the turn as bones, a body and a skirt: bright ink on a dark page, then dark ink on a bright one.
import afield.animation.mocap.*
import afield.io.mocap.Bvh

val bright = vec(1.0, 0.80, 0.33, 1.0)
val dark = vec(0.07, 0.06, 0.13, 1.0)
val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/05_07.bvh.gz")
val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) }
val cycle = poses.closed(poses.loops(dt = 1 / 30.0).first(), 6)

:::fold the dancer's body, a skirt and the bare bones
// Ten strokes from joint to joint, with a radius at every joint. In these units the dancer stands about 27 high.
val sides =
    ["Left", "Right"].flatMap { side ->
        [
            ["UpLeg" to 1.6, "Leg" to 1.0, "Foot" to 0.5, "ToeBase" to 0.5, "ToeBase_end" to 0.3].map { (joint, r) ->
                side + joint to r
            },
            ["Arm" to 0.9, "ForeArm" to 0.6, "Hand" to 0.42, "HandIndex1_end" to 0.28].map { (joint, r) ->
                side + joint to r
            },
            ["${side}UpLeg" to 1.6, "Spine" to 1.35, "Spine1" to 1.45, "${side}Arm" to 0.95],
        ]
    }
val middle: List<List<Pair<String, Double>>> = [
    ["LeftUpLeg" to 1.6, "RightUpLeg" to 1.6],
    ["LeftArm" to 0.9, "Neck1" to 0.75, "RightArm" to 0.9],
    ["Spine1" to 1.6, "Neck1" to 0.75, "Head" to 0.7],
    ["Head" to 1.1, "Head_end" to 1.0],
]

// Where a joint falls on the paper, seen from `view` degrees around the dancer.
fun seen(p: Vec3, view: Double) = vec(p.x * cos(view * PI / 180) + p.z * sin(view * PI / 180), -p.y)

fun body(pose: Map<String, Vec3>, view: Double) =
    (sides + middle).map { stroke ->
        val knots = stroke.map { (joint, radius) -> seen(pose.getValue(joint), view).let { vec(it.x, it.y, radius) } }
        sweptCircleStroke(knots, samplesPerSegment = 2, flatness = 0.02, corners = knots.indices.toList()).shell
    }

// A long skirt is the hull of the hips and both shins.
fun skirt(pose: Map<String, Vec3>, view: Double) = fline {
    for (side in ["Left", "Right"]) {
        val hip = seen(pose.getValue("${side}UpLeg"), view)
        val hem = seen(pose.getValue("${side}Leg") * 0.4 + pose.getValue("${side}Foot") * 0.6, view)
        circle(hip.x, hip.y, 1.6)
        circle(hem.x, hem.y, 1.3)
    }
}.byConvexHull2D()

// The bare skeleton, all one thin width.
fun bones(pose: Map<String, Vec3>, view: Double) =
    (sides + middle).map { stroke ->
        val knots = stroke.map { (joint, _) -> seen(pose.getValue(joint), view).let { vec(it.x, it.y, 0.2) } }
        sweptCircleStroke(knots, samplesPerSegment = 2, flatness = 0.02, corners = knots.indices.toList()).shell
    }
:::endfold

val figures: List<(Map<String, Vec3>) -> List<FLine>> =
    [{ bones(it, 30.0) }, { body(it, 30.0) }, { body(it, 30.0) + skirt(it, 30.0) }]
val page = Rect(0.0, 0.0, 100.0, 92.0)
val at = 3.0 // the fourth drawing, or 3.5 for half way to the fifth

val middle6 = cycle.map { it.getValue("Hips") }.reduce { a, b -> a + b } / 6.0
val shown = ArrayList<FLine>()
for ((row, colors) in [bright to dark, dark to bright].withIndex()) for ((column, figure) in figures.withIndex()) {
    val (ink, paper) = colors
    val drawings = cycle.map { pose ->
        val centred = pose.mapValues { it.value - vec(middle6.x, 0, middle6.z) }
        figure(centred).map { (it * 2.7 + vec(56, 88)).apply { filled = true } }
    }
    val grid = barrierGrid(drawings, strip = 0.4, area = page, ink = ink)
    val sheet = fline {
        rect(page)
        filled = true
        color = paper
    }
    // The bars are dark both times.
    shown += [sheet, grid.picture, grid.bars(at).apply { color = dark }].map { it + vec(column * 104, row * 96) }
}
lines(shown, channel = "inks", w = 1080.0, h = 660.0, fitToSize = true, sizePanel = true)
```

The body is ten strokes, each with a radius at every joint it passes: a leg is a stroke that narrows from the hip to the toes.
[`sweptCircleStroke`](fline_examples.md#variable-width-strokes-the-swept-circle-envelope) draws the outline. Change a radius and the dancer
changes build. The skirt is the convex hull of the hips and the two shins, so it swings out whenever a leg does.

The bottom row is why the dancer reads so well. Both rows let the same light through, one strip in six. Print the figure in a bright ink and you
see a sixth of the figure. Print it in the colour of the bars and the bars complete it: the figure is solid, and it is the paper around it that is
cut into strips.

## Another dance

Every take has a stretch that nearly closes. This box finds one in each of the four on the keys:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_paper_dancer/dances.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" wait="2" timeout="300" padding="12" scale="2" embed=true name="paper-dancer-dances" alt="Four rows of six dark dancers on yellow, orange, green and cream paper: a turn on one leg, a run of high kicks and a leap, a balance with one knee drawn up, and a slow twist with sweeping arms."}
// Four recorded dances, and for each the stretch that comes nearest to closing, in six drawings.
import afield.animation.mocap.*
import afield.io.mocap.Bvh

// Each take, where to stand to watch it, and a paper for it.
val takes = [
    Triple("05_07", 30.0, "#ffcc54"),
    Triple("05_18", 100.0, "#f08a5d"),
    Triple("05_14", 150.0, "#8fc1a9"),
    Triple("05_02", 60.0, "#e9d9b6"),
]

:::fold the dancer's body
// Ten strokes from joint to joint, with a radius at every joint. In these units the dancer stands about 27 high.
val sides =
    ["Left", "Right"].flatMap { side ->
        [
            ["UpLeg" to 1.6, "Leg" to 1.0, "Foot" to 0.5, "ToeBase" to 0.5, "ToeBase_end" to 0.3].map { (joint, r) ->
                side + joint to r
            },
            ["Arm" to 0.9, "ForeArm" to 0.6, "Hand" to 0.42, "HandIndex1_end" to 0.28].map { (joint, r) ->
                side + joint to r
            },
            ["${side}UpLeg" to 1.6, "Spine" to 1.35, "Spine1" to 1.45, "${side}Arm" to 0.95],
        ]
    }
val middle: List<List<Pair<String, Double>>> = [
    ["LeftUpLeg" to 1.6, "RightUpLeg" to 1.6],
    ["LeftArm" to 0.9, "Neck1" to 0.75, "RightArm" to 0.9],
    ["Spine1" to 1.6, "Neck1" to 0.75, "Head" to 0.7],
    ["Head" to 1.1, "Head_end" to 1.0],
]

// Where a joint falls on the paper, seen from `view` degrees around the dancer.
fun seen(p: Vec3, view: Double) = vec(p.x * cos(view * PI / 180) + p.z * sin(view * PI / 180), -p.y)

fun body(pose: Map<String, Vec3>, view: Double) =
    (sides + middle).map { stroke ->
        val knots = stroke.map { (joint, radius) -> seen(pose.getValue(joint), view).let { vec(it.x, it.y, radius) } }
        sweptCircleStroke(knots, samplesPerSegment = 2, flatness = 0.02, corners = knots.indices.toList()).shell
    }
:::endfold

val rows = ArrayList<FLine>()
for ((row, choice) in takes.withIndex()) {
    val (take, view, paper) = choice
    val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/$take.bvh.gz")
    val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) }
    val turn = poses.loops(dt = 1 / 30.0).first()
    print("$take: ${((turn.end - turn.start) / 30.0).f1} s, starting at ${(turn.start / 30.0).f1} s")

    val down = 41.0 * row
    rows += fline {
        rect(-16, down - 37, 200, 40)
        filled = true
        color = hexColor(paper)
    }
    val cycle = poses.closed(turn, 6)
    val start = cycle[0].getValue("Hips")
    for ((i, pose) in cycle.withIndex()) {
        val here = pose.mapValues { it.value - vec(start.x, 0, start.z) }
        rows +=
            body(here, view).map { line ->
                (line + vec(32 * i, down)).apply {
                    filled = true
                    color = vec(0.07, 0.06, 0.13, 1.0)
                }
            }
    }
}
lines(rows, channel = "dances", w = 1020.0, h = 860.0, fitToSize = true, sizePanel = true)
```

The closer the ends, the smoother the join. A `gap` near 0.1 passes unnoticed. In 05_18, the orange row, it is 0.15, and you can
see the dancer drop from the last kick to the first step.

For a recording of your own, change the path to any `.bvh` file and make the names in the ten strokes match its joints. `dance.joints.map { it.name }` lists
them. The poses of a [motion recording](motion_recordings.md#open-a-recording) or a tracked body go into `loops` just as well.

## Print it

**Save both sheets to print** writes two pages beside the document, each 200 by 180 mm:

- `dancer.svg` is the picture. Print it on bright paper; the file has no background of its own.
- `dancer-stripes.svg` is the striped sheet, for clear film. It is 16 mm wider than the picture, so there is room to slide it.

Print both at 100%, not fitted to the page, on A4 or Letter turned sideways. Lay the film on the paper with the bars upright, and line it up so that one dancer stands clear.
The strips are half a millimetre wide. If your printer cannot keep them sharp, raise **strip width** and save again.

## Where to go next

- Open the [two sheets starting point](agent_transcripts.md#paper_dancer) for every box on this page.
- [When patterns meet](explainer_moire.md) explains what stripes over stripes do, and has a walking machine to cut up in the same way.
- [A Dancer Combs the Ink](chain_danced_marbling.md) marbles a sheet of paper with the same dances.
- [Letters That Dance](chain_dancing_letters.md) pins the letters of a word to the same dancer.
- [Living motion trees](motion_recordings.md#living-motion-trees) draws them as branches, in three dimensions.
- [Variable-width strokes](fline_examples.md#variable-width-strokes-the-swept-circle-envelope) has more to do with a line that swells and narrows.
- Things to try: put two takes on one page by joining their drawings; give the dancer a longer skirt, or a hat; cut ten drawings of a slow
  turn with strips of 0.3 mm.

The motion comes from [mocap.cs.cmu.edu](http://mocap.cs.cmu.edu). The database was created with funding from NSF EIA-0196217.
