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
