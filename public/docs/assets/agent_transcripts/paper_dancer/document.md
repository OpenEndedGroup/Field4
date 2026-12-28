# Field Document: paper_dancer

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. two inks

<!-- field-box id="paper_dancer_inks" index="0" -->

### Narrative

From `code`

One moment of the turn as bones, a body and a skirt: bright ink on a dark page, then dark ink on a bright one.

```edn [field-box id="paper_dancer_inks" role="properties"]
{"id" "paper_dancer_inks" "index" 0 "name" "two inks" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "two inks" "_tombstone" false "frame" #afield/rect [2500.0 60.0 260.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "paper_dancer_inks_code_.kt" "lines" 79 "characters" 3755 "sha256" "98c66ff9c1d0c662ff380739f6f8ac4ed41f8981f82b7333a0bc37bb84d07251"}]}
```

```kotlin [field-property box="paper_dancer_inks" name="code" path="paper_dancer_inks_code_.kt"]
// One moment of the turn as bones, a body and a skirt: bright ink on a dark page, then dark ink on a bright one.
import afield.animation.mocap.*
import afield.io.mocap.Bvh

val bright = vec(1.0, 0.80, 0.33, 1.0)
val dark = vec(0.07, 0.06, 0.13, 1.0)
val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/05_07.bvh.gz")
val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) }
val cycle = poses.closed(poses.loops(dt = 1 / 30.0).first(), 6)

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

## 2. one turn

<!-- field-box id="paper_dancer_turn" index="1" -->

### Narrative

From `code`

Where a recorded dance comes back to a pose it has already been in, and six drawings from that stretch.

```edn [field-box id="paper_dancer_turn" role="properties"]
{"id" "paper_dancer_turn" "index" 1 "name" "one turn" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "one turn" "_tombstone" false "frame" #afield/rect [1200.0 60.0 260.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "paper_dancer_turn_code_.kt" "lines" 76 "characters" 3341 "sha256" "a7c58e348688ce7a3e9a28c48c283a8dead5b83194f217d43a5dd3f7ede217d1"}]}
```

```kotlin [field-property box="paper_dancer_turn" name="code" path="paper_dancer_turn_code_.kt"]
// Where a recorded dance comes back to a pose it has already been in, and six drawings from that stretch.
import afield.animation.mocap.*
import afield.io.mocap.Bvh

val take = "05_07"
val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/$take.bvh.gz")
val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) } // 30 a second
val turn = poses.loops(dt = 1 / 30.0).first()
val cycle = poses.closed(turn, 6)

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

## 3. two sheets

<!-- field-box id="paper_dancer_sheets" index="2" -->

### Narrative

From `code`

Six moments of a recorded dance on one page, and a striped sheet that shows them one at a time, in millimetres.

```edn [field-box id="paper_dancer_sheets" role="properties"]
{"id" "paper_dancer_sheets" "index" 2 "name" "two sheets" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "two sheets" "_tombstone" false "frame" #afield/rect [60.0 60.0 260.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "paper_dancer_sheets_code_.kt" "lines" 197 "characters" 7249 "sha256" "28888d45e166fb517731e2f36732024b8c20f7950a937e309e9035bd4789d327"}]}
```

```kotlin [field-property box="paper_dancer_sheets" name="code" path="paper_dancer_sheets_code_.kt"]
// Six moments of a recorded dance on one page, and a striped sheet that shows them one at a time, in millimetres.
import afield.animation.mocap.*
import afield.io.mocap.Bvh

val page = Rect(0.0, 0.0, 180.0, 160.0)
val paper = vec(1.0, 0.80, 0.33, 1.0)
val ink = vec(0.07, 0.06, 0.13, 1.0)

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

## 4. four dances

<!-- field-box id="paper_dancer_dances" index="3" -->

### Narrative

From `code`

Four recorded dances, and for each the stretch that comes nearest to closing, in six drawings.

```edn [field-box id="paper_dancer_dances" role="properties"]
{"id" "paper_dancer_dances" "index" 3 "name" "four dances" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "four dances" "_tombstone" false "frame" #afield/rect [1200.0 960.0 260.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "paper_dancer_dances_code_.kt" "lines" 69 "characters" 2881 "sha256" "b93f24a0e175163eb1940ab3e7cd65e8098b805ddbb5ef923a4aca7d28cb0861"}]}
```

```kotlin [field-property box="paper_dancer_dances" name="code" path="paper_dancer_dances_code_.kt"]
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

