# Field Document: machine_knots

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 5 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. outlines for a plotter

<!-- field-box id="machine_knots_sheet" index="0" -->

```edn [field-box id="machine_knots_sheet" role="properties"]
{"id" "machine_knots_sheet" "index" 0 "name" "outlines for a plotter" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "outlines for a plotter" "_tombstone" false "frame" #afield/rect [1060.0 1100.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "machine_knots_sheet_code_.kt" "lines" 49 "characters" 1551 "sha256" "3982e55dbb5509f4ddd364b3fc70cb5965145cdd2dbf9836f5ac16a12dc0b70a"}]}
```

```kotlin [field-property box="machine_knots_sheet" name="code" path="machine_knots_sheet_code_.kt"]
import afield.geometry.kinematics.*
import afield.geometry.leaper.plotterSvg

val places = 7
val step = 2
val pin = vec(-45, -260)

val m = linkage {
    ground("O", 0, 0)
    ground("C", 100, 0)
    crank("A", about = "O", length = 180)
    joint("B", "A" to 131.6, "C" to 170.8, side = Side.RIGHT)
    pen("P", on = "A" to "B", along = 0.625, off = 1.295)
}

fun Vec2.turned(a: Double) = vec(x * cos(a) - y * sin(a), x * sin(a) + y * cos(a))

val rope = cubicSplineFrom(
    (60 * places) { i ->
        val t = i / 60.0
        (m.at(m.angleAt(t))["P"] - pin).turned(2 * PI * step * t / places)
    },
    closed = true,
)

// The outline of every band: one closed stroke for each stretch of rope between two places where it goes under.
val outlines = rope.arrangement().weave(gap = 4, width = 11).lines.onEach {
    it.filled = false
    it.stroked = true
    it.thickness = 1.6
    it.color = hexColor("#16324f")
}
val file = java.io.File(System.getProperty("java.io.tmpdir"), "knot.svg")
file.writeText(plotterSvg(outlines, widthMm = 210.0, heightMm = 210.0))
print("${outlines.size} strokes in $file")

val middle = rope.tightBounds2D()
val side = max(middle.w, middle.h) + 40.0
val left = middle.x + middle.w / 2 - side / 2
val top = middle.y + middle.h / 2 - side / 2
val paper = fline {
    rect(left, top, side, side)
}
    .apply {
        filled = true
        stroked = false
        color = hexColor("#f7f1e3")
    }
lines([paper] + outlines, w = 640.0, h = 640.0, framing = LinesFraming.fixed(left, top, side, side), sizePanel = true)
```

## 2. six steps

<!-- field-box id="machine_knots_steps" index="1" -->

```edn [field-box id="machine_knots_steps" role="properties"]
{"id" "machine_knots_steps" "index" 1 "name" "six steps" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "six steps" "_tombstone" false "frame" #afield/rect [2060.0 60.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "machine_knots_steps_code_.kt" "lines" 60 "characters" 1889 "sha256" "dae9814f66b74a0c9576f71c3e7582cb2f30bf72c217eebddbea838234449c9c"}]}
```

```kotlin [field-property box="machine_knots_steps" name="code" path="machine_knots_steps_code_.kt"]
import afield.geometry.kinematics.*

// change these: how many places, what the paper turns about, and how thick the rope is
val places = 6
val pin = vec(170, 40)
val thick = 8.0

val m = linkage {
    ground("O", 0, 0)
    ground("C", 100, 0)
    crank("A", about = "O", length = 180)
    joint("B", "A" to 131.6, "C" to 170.8, side = Side.RIGHT)
    pen("P", on = "A" to "B", along = 0.625, off = 1.295)
}

tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

fun Vec2.turned(a: Double) = vec(x * cos(a) - y * sin(a), x * sin(a) + y * cos(a))

fun ropes(step: Int): List<FLine> {
    val count = gcd(places, step)
    val rounds = places / count
    return count { k ->
        cubicSplineFrom(
            (60 * rounds) { i ->
                val t = i / 60.0
                (m.at(m.angleAt(t))["P"] - pin).turned(2 * PI * (k + step * t) / places)
            },
            closed = true,
        )
    }
}

val inks = ["#f2c879", "#5fb3a8", "#e0705a", "#8aa2e0", "#c98bc4", "#a9bf6a"].map { hexColor(it) }
val sheet = places { step ->
    val ropes = ropes(step).onEachIndexed { k, rope -> rope.color = inks[k % inks.size] }
    val weave = ropes.arrangement().weave(gap = 3, width = thick)
    val at = vec(560.0 * (step % 3), 600.0 * (step / 3))
    val name = fline {
        circle(at.x, at.y + 285, 0.1)
    }
        .apply {
            caption = LineCaption(
                "step $step: ${ropes.size} rope${if (ropes.size == 1) "" else "s"}, ${weave.crossings.size} crossings",
                at.x.d,
                at.y + 285.0,
                size = 34.0,
                anchor = "middle",
                color = vec(1, 1, 1, 0.85),
            )
        }
    weave.lines.map { it + at } + name
}
lines(
    sheet.flatten(),
    w = 1080.0,
    h = 778.0,
    framing = LinesFraming.fixed(-280.0, -280.0, 1680.0, 1210.0),
    sizePanel = true,
)
```

## 3. a trefoil from three bars

<!-- field-box id="machine_knots_tie" index="2" -->

```edn [field-box id="machine_knots_tie" role="properties"]
{"id" "machine_knots_tie" "index" 2 "name" "a trefoil from three bars" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a trefoil from three bars" "_tombstone" false "frame" #afield/rect [60.0 60.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "machine_knots_tie_code_.kt" "lines" 95 "characters" 3534 "sha256" "41e70ede7c127309b2046860bcf033150d5f1e179e5a90339b44fe84fb08c02e"}]}
```

```kotlin [field-property box="machine_knots_tie" name="code" path="machine_knots_tie_code_.kt"]
import afield.geometry.kinematics.*

// Three bars and a pen. Drag any pivot, and the bars are cut to fit.
fun machine(at: Map<String, Vec2>) = linkage {
    ground("O", at["O"]!!)
    ground("C", at["C"]!!)
    crank("A", about = "O", at = at["A"]!!)
    joint("B", "A", "C", at = at["B"]!!)
    pen("P", on = "A" to "B", at = at["P"]!!)
}

var m = machine(
    ["O" to vec(235, 310), "C" to vec(345, 310), "A" to vec(400, 420), "B" to vec(530, 357), "P" to vec(394, 214)]
        .toMap(),
)
val pieces = 96
var knot = m.trace("P", pieces)
var turns = 0.0
var held = false

fun drag(e: LinesDragEvent) {
    held = e.phase != LinesDragEvent.Phase.END
    val name = e.handle ?: return
    m = machine(m.at(m.angleAt(turns)).places + (name to vec(e.x, e.y)))
    knot = m.trace("P", pieces)
    turns = 1.0 // the rope is all there, and the crank starts from where it is
}

val cream = hexColor("#f3e6c4")
val width = 17.0
var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 6
    last = now

    val pose = m.at(m.angleAt(turns))
    knot.color = cream
    val plan = knot.arrangement().weave(gap = 4, width = width)

    // How far round the knot the pen is, and whether it is over or under at the crossing nearest to it.
    val at = (turns % 1.0) * pieces
    fun apart(t: Float) = abs(t - at).let { min(it, pieces - it) }
    val near = plan.crossings.minByOrNull { x -> ([x.top] + x.under).minOf { apart(it.at) } }
    val under = near != null && near.under.any { apart(it.at) < apart(near.top.at) }

    // On the first turn there is only the rope laid so far, woven the way the finished knot will be.
    val bands =
        if (turns >= 1 || !m.turnsFully) plan.lines
        else {
            val laid = knot.trim(0f, knot.cursor().apply { setT(at.toFloat()) }.location()?.distance ?: 0f)
            laid.color = cream
            laid
                .arrangement()
                .weave(gap = 4, width = width) { x ->
                    val meant = plan.crossings.minBy { it.point.distance(x.point) }
                    val firstOver = meant.top.at < meant.under.first().at
                    if ((x.passes[0].at < x.passes[1].at) == firstOver) 0 else 1
                }
                .lines
        }
    val (above, below) = bands.partition { under && it.contains2D(near!!.point) }
    val pen = fline {
        circle(pose.x("P"), pose.y("P"), 9)
    }
        .apply {
            filled = true
            color = vec(1.0, 0.35, 0.45, 1.0)
        }
    val plate = polylineFrom(["A", "B", "P"].map { pose[it] }, closed = true).apply {
        filled = true
        color = vec(0.36, 0.62, 0.86, 0.25)
    }
    lines(
        below + pen + above + plate + pose.drawing(width = 13.0, pen = null, fade = 0.75),
        channel = "machine",
        w = 640.0,
        h = 540.0,
        framing = LinesFraming.fixed(20.0, 80.0, 560.0, 472.0),
        sizePanel = true,
        handles = pose.places.map { (name, p) -> LinesHandle.xy(name, p.x.d, p.y.d, radius = 14.0) },
        onDrag = ::drag,
    )
    markdown(
        "knot",
        if (!m.turnsFully) "The bars are cut too short for the crank to get all the way round."
        else
            when (plan.crossings.size) {
                3 -> "Three crossings: a **trefoil**."
                0 -> "No crossings: just a loop."
                1 -> "One crossing: pull it and it falls open."
                else -> "${plan.crossings.size} crossings."
            },
    )
}
```

## 4. turn the paper too

<!-- field-box id="machine_knots_turntable" index="3" -->

```edn [field-box id="machine_knots_turntable" role="properties"]
{"id" "machine_knots_turntable" "index" 3 "name" "turn the paper too" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "turn the paper too" "_tombstone" false "frame" #afield/rect [1060.0 60.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "machine_knots_turntable_code_.kt" "lines" 142 "characters" 4709 "sha256" "987fd8ccaa14ab1a350359c770d50a2dc2eacf130effe0e2b2b677e5ef13c6fe"}]}
```

```kotlin [field-property box="machine_knots_turntable" name="code" path="machine_knots_turntable_code_.kt"]
import afield.geometry.kinematics.*

// The same three bars, over a disc of paper that turns `step` places out of `places` for each turn of the crank.
val m = linkage {
    ground("O", 190, 190)
    ground("C", 275, 190)
    crank("A", about = "O", length = 153)
    joint("B", "A" to 112, "C" to 145, side = Side.RIGHT)
    pen("P", on = "A" to "B", along = 0.625, off = 1.295)
}
var pin = vec(335, 224) // what the paper turns about
var places = 6
var step = 1

tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

fun Vec2.turned(a: Double) = vec(x * cos(a) - y * sin(a), x * sin(a) + y * cos(a))

// What the pen leaves on the paper, about the pin: gcd(places, step) ropes, each closed after `rounds` turns of the
// crank.
val fine = 60
var rounds = 0
var ropes = listOf<FLine>()
var plan = ropes.arrangement().weave(0)

fun build() {
    val count = gcd(places, step)
    rounds = places / count
    ropes = count { k ->
        cubicSplineFrom(
            (fine * rounds) { i ->
                val t = i.toDouble() / fine
                (m.at(m.angleAt(t))["P"] - pin).turned(2 * PI * (k + step * t) / places)
            },
            closed = true,
        ).apply { color = okhsl(75.0 + 360.0 * k / count, 0.75, 0.82, 1.0) }
    }
    plan = ropes.arrangement().weave(gap = 3, width = 9)
}
build()

var turns = 0.0
controlGroup("paper") {
    slider("places", 1.0, 12.0, step = 1.0, initialValue = 6.0) {
        places = it.toInt()
        build()
        turns = 0.0
    }
    slider("step", 0.0, 11.0, step = 1.0, initialValue = 1.0) {
        step = it.toInt()
        build()
        turns = 0.0
    }
}

fun drag(e: LinesDragEvent) {
    if (e.handle != "pin") return
    pin = vec(e.x, e.y)
    build()
    if (turns < places) turns = places.toDouble()
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    turns += (now - last) / 2
    last = now

    val rope = (turns / rounds).toInt() % ropes.size
    val t = turns % rounds
    val pose = m.at(m.angleAt(t))
    val paper = 2 * PI * (rope + step * t) / places

    // Is the pen over or under at the crossing nearest to it?
    val at = t * fine
    fun apart(p: LineArrangement.Pass) = if (p.line != rope) 1e9 else abs(p.at - at).let { min(it, rounds * fine - it) }
    val near = plan.crossings.minByOrNull { x -> min(apart(x.top), x.under.minOf(::apart)) }
    val under = near != null && near.under.any { apart(it) < apart(near.top) }

    // Until every rope is laid, weave what there is, over and under as in the finished knot.
    val bands =
        if (turns >= places) plan.lines
        else {
            val whole = ropes[rope]
            val head = whole.trim(0f, whole.cursor().apply { setT(at.toFloat()) }.location()?.distance ?: 0f)
            head.color = whole.color
            fun first(a: LineArrangement.Pass, b: LineArrangement.Pass) =
                a.line < b.line || a.line == b.line && a.at < b.at
            (ropes.take(rope) + head)
                .arrangement()
                .weave(gap = 3, width = 9) { x ->
                    val meant = plan.crossings.minBy { it.point.distance(x.point) }
                    if (first(x.passes[0], x.passes[1]) == first(meant.top, meant.under[0])) 0 else 1
                }
                .lines
        }
    fun onPage(l: FLine) = l.rot(-paper, vec(0.0, 0.0)) + pin
    val (above, below) = bands.partition { under && it.contains2D(near!!.point) }

    val disc = fline {
        circle(pin.x, pin.y, 222)
    }
        .apply {
            filled = true
            color = hexColor("#16202e")
        }
    val pen = fline {
        circle(pose.x("P"), pose.y("P"), 6)
    }
        .apply {
            filled = true
            color = vec(1.0, 0.35, 0.45, 1.0)
        }
    val plate = polylineFrom(["A", "B", "P"].map { pose[it] }, closed = true).apply {
        filled = true
        color = vec(0.36, 0.62, 0.86, 0.25)
    }
    val spindle = fline {
        circle(pin.x, pin.y, 5)
    }
        .apply {
            filled = true
            color = vec(1, 1, 1, 1)
        }
    lines(
        [disc] +
            below.map(::onPage) +
            pen +
            above.map(::onPage) +
            plate +
            pose.drawing(width = 11.0, pen = null, fade = 0.75) +
            spindle,
        channel = "table",
        w = 640.0,
        h = 560.0,
        framing = LinesFraming.fixed(25.0, -14.0, 544.0, 476.0),
        sizePanel = true,
        handles = [LinesHandle.xy("pin", pin.x.d, pin.y.d, radius = 16.0)],
        onDrag = ::drag,
    )
    markdown("knot", "${plan.crossings.size} crossings on **${ropes.size}** rope${if (ropes.size == 1) "" else "s"}")
}
```

## 5. glass

<!-- field-box id="machine_knots_glass" index="4" -->

```edn [field-box id="machine_knots_glass" role="properties"]
{"id" "machine_knots_glass" "index" 4 "name" "glass" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "glass" "_tombstone" false "frame" #afield/rect [60.0 1100.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "machine_knots_glass_code_.kt" "lines" 131 "characters" 4816 "sha256" "4af0e261604c550764b1c33d672e9960fc3bf080f8502aa8133009bea38d123a"}]}
```

```kotlin [field-property box="machine_knots_glass" name="code" path="machine_knots_glass_code_.kt"]
import afield.geometry.kinematics.*

// Drag any pivot, or the pin the paper turns about.
var places = 5
var step = 1
var at =
    ["O" to vec(205, 200), "C" to vec(290, 200), "A" to vec(82, 292), "B" to vec(193, 308), "P" to vec(173, 159)]
        .toMap()
var pin = vec(247, 268)

fun machine() = linkage {
    ground("O", at["O"]!!)
    ground("C", at["C"]!!)
    crank("A", about = "O", at = at["A"]!!)
    joint("B", "A", "C", at = at["B"]!!)
    pen("P", on = "A" to "B", at = at["P"]!!)
}

tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

fun Vec2.turned(a: Double) = vec(x * cos(a) - y * sin(a), x * sin(a) + y * cos(a))

fun ropes(m: Linkage): List<FLine> {
    val count = gcd(places, step)
    val rounds = places / count
    return count { k ->
        cubicSplineFrom(
            (60 * rounds) { i ->
                val t = i / 60.0
                (m.at(m.angleAt(t))["P"] - pin).turned(2 * PI * (k + step * t) / places)
            },
            closed = true,
        )
    }
}

controlGroup("paper") {
    slider("places", 1.0, 12.0, step = 1.0, initialValue = 5.0) { places = it.toInt() }
    slider("step", 0.0, 11.0, step = 1.0, initialValue = 1.0) { step = it.toInt() }
}

val glass = ["#c8553d", "#1f4e79", "#e0a030", "#2a8c82", "#6b2d5c", "#e8dcc0", "#7a9e4f"].map { hexColor(it) }
val tracker = FaceTracker()
val stained = HashMap<Int, Int>() // the glass each pane has, by the pane's lasting number
var m = machine()
var touched = false

fun drag(e: LinesDragEvent) {
    val name = e.handle ?: return
    touched = true
    if (name == "pin") pin = vec(e.x, e.y)
    else {
        at = at + (name to vec(e.x, e.y))
        m = machine()
    }
}

val began = AnimationClock.nowSeconds()
loop {
    // Until you take hold of something, the pin wanders.
    val t = (AnimationClock.nowSeconds() - began) / 14 * 2 * PI
    if (!touched) pin = vec(247 + 22 * sin(t), 268 - 10 * (1 - cos(t)))

    val drawing = ropes(m).onEach { it.color = hexColor("#f6ead0") }.arrangement()
    val number = tracker.follow(drawing)

    // Turning the paper by one place takes a pane to another like it. Give all of those the same glass: what most of
    // them had before, or for new ones the glass used least next door.
    val sets =
        drawing.faces.groupBy { pane ->
            (0 until places).minOf { drawing.faceAt(pane.inside.turned(2 * PI * it / places)).index }
        }
    for (set in sets.values) {
        val had = set.mapNotNull { stained[number[it.index]] }.groupingBy { it }.eachCount()
        val next = set.flatMap { it.neighbours }.mapNotNull { stained[number[it.index]] }
        val pick =
            had.maxByOrNull { it.value }?.key
                ?: glass.indices.minBy { g -> 100 * next.count { it == g } + stained.values.count { it == g } }
        set.forEach { stained[number[it.index]] = pick }
    }
    stained.keys.retainAll(number.toSet())

    val panes =
        drawing.faces.map { pane ->
            pane.outline.apply {
                filled = true
                stroked = false
                color = glass[stained[number[pane.index]]!!]
            }
        }
    val lead = drawing.weave(gap = 0, width = 11).lines.onEach { it.color = hexColor("#120d16") }
    val rope = drawing.weave(gap = 2, width = 7).lines
    val pose = m.at(m.start)
    lines(
        (panes + lead + rope).map { it + pin } +
            pose.drawing(width = 9.0, fade = 0.7) +
            fline { circle(pin.x, pin.y, 6) }
                .apply {
                    filled = true
                    color = vec(1, 1, 1, 1)
                },
        channel = "glass",
        w = 640.0,
        h = 640.0,
        framing = LinesFraming.fixed(-10.0, 0.0, 520.0, 520.0),
        sizePanel = true,
        handles =
            pose.places.map { (name, p) -> LinesHandle.xy(name, p.x.d, p.y.d, radius = 14.0) } +
                LinesHandle.xy("pin", pin.x.d, pin.y.d, priority = 1, radius = 14.0),
        onDrag = ::drag,
    )

    // A crossing with the same pane on two of its corners is only a twist, and turning part of the knot over takes it
    // out.
    val firm =
        drawing.components == 1 &&
            drawing.vertices
                .filter { it.degree == 4 }
                .all { v ->
                    drawing.edges
                        .filter { it.start === v || it.end === v }
                        .flatMap { [it.left, it.right] }
                        .distinct()
                        .size == 4
                }
    markdown(
        "knot",
        "**${drawing.crossings.size}** crossings, **${drawing.faces.size}** panes, ${gcd(places, step)} rope${if (gcd(places, step) == 1) "" else "s"}. " +
            if (firm) "It cannot be tied with fewer." else "Some of it is only twisted.",
    )
}
```

