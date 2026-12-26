# Field Document: explainer_machines

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 10 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 8 — A machine for a drawn curve

<!-- field-box id="mach_finder" index="0" -->

```edn [field-box id="mach_finder" role="properties"]
{"id" "mach_finder" "index" 0 "name" "8 — A machine for a drawn curve" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "8 — A machine for a drawn curve" "_tombstone" false "frame" #afield/rect [2360.0 840.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_finder_code_.kt" "lines" 92 "characters" 3218 "sha256" "1c4b85e7f81fe2da04d64b29211417d1b7b0713ceef2e138d20e43afeb75c901"}]}
```

```kotlin [field-property box="mach_finder" name="code" path="mach_finder_code_.kt"]
import afield.geometry.kinematics.*

// Shapes to start from, about the middle of the page. `a` goes once round.
fun shape(n: Int = 120, at: (Double) -> Vec2) = fline {
    for (i in 0 until n) at(2 * PI * i / n).let { if (i == 0) moveTo(it) else lineTo(it) }
    close()
} + vec(320, 200)
val bean = shape { a -> vec(95 * cos(a) + 12 * cos(2 * a), 60 * sin(a) + 34 * cos(2 * a)) }
val eight = shape { a -> vec(110 * cos(a), 55 * sin(2 * a)) }
val heart = shape { a ->
    vec(5.6 * 16 * sin(a).pow(3), -5.6 * (13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a)))
}
val star = shape(10) { a -> vec(sin(a), -cos(a)) * if ((a / PI * 5).roundToInt() % 2 == 0) 105 else 45 }

val shapes = [bean, eight, heart, star]

var curve = bean
// Every pivot has to stay on the page.
val page = Rect(20.0, 20.0, 600.0, 360.0)
var search = LinkageSearch(curve, within = page)
var steps = 0
var stepped = 0.0
var touring = true
val stroke: MutableList<Vec2> = []

fun find(target: FLine) {
    curve = target
    search = LinkageSearch(curve, within = page)
    steps = 0
}

controlGroup("shapes") {
    keys("bean", "eight", "heart", "star") { key, down ->
        if (down) {
            touring = false
            find(shapes[key])
        }
    }
}
displayOpen("shapes")

// Draw on the page: when you let go, the search starts on your curve.
fun drag(e: LinesDragEvent) {
    touring = false
    if (e.phase == LinesDragEvent.Phase.START) stroke.clear()
    stroke += vec(e.x, e.y)
    if (e.phase == LinesDragEvent.Phase.END) {
        if (stroke.size > 8) find(polylineFrom(stroke.toList(), closed = true))
        stroke.clear()
    }
}

val began = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    // Seven seconds of looking, a little at a time, so that you can watch it.
    if (steps < 200 && stroke.isEmpty() && now - stepped > 0.035) {
        search.step(throws = 100)
        steps++
        stepped = now
    }
    // Until you draw something, go on to the next shape three seconds after finishing this one.
    if (touring && steps == 200 && now - stepped > 3) find(shapes[(shapes.indexOf(curve) + 1) % 4])
    val fits = search.fits(if (steps < 200) 8 else 1)
    val best = fits.first()
    val pose = best.machine.at(best.machine.angleAt((now - began) / 4))
    val others = fits.drop(1).map { it.machine.trace("P", pieces = 40).apply { color = vec(0.5, 0.8, 1.0, 0.45) } }
    val drawing = if (stroke.size > 1) polylineFrom(stroke.toList()) else curve.copy()
    drawing.color = vec(1.0, 1.0, 1.0, 0.5)
    drawing.thickness = 9.0
    val found =
        if (stroke.isEmpty())
            others +
                best.machine.trace("P").apply {
                    color = vec(1.0, 0.35, 0.45, 1.0)
                    thickness = 3.0
                } +
                pose.drawing(width = 11.0)
        else []
    lines(
        [drawing] + found,
        channel = "page",
        w = 640.0,
        h = 400.0,
        framing = LinesFraming.fixed(0.0, 0.0, 640.0, 400.0),
        onDrag = ::drag,
    )
    markdown(
        "search",
        "${search.tried} machines tried · typical miss **${(100 * best.error).f2}%**, worst ${(100 * best.worst).f1}%",
    )
}
```

## 2. 7 — Six legs on one crank

<!-- field-box id="mach_walker" index="1" -->

```edn [field-box id="mach_walker" role="properties"]
{"id" "mach_walker" "index" 1 "name" "7 — Six legs on one crank" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "7 — Six legs on one crank" "_tombstone" false "frame" #afield/rect [1600.0 840.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_walker_code_.kt" "lines" 108 "characters" 3489 "sha256" "28c1f797050f147d58569340ef784a22bbb50e43554294f0742760f668d67194"}]}
```

```kotlin [field-property box="mach_walker" name="code" path="mach_walker_code_.kt"]
import afield.geometry.kinematics.*

// Jansen's leg about an axle at (0, 0), in his units, y down.
val leg = linkage {
    ground("O", 0, 0)
    ground("Y", -38, 7.8)
    crank("Z", about = "O", length = 15)
    joint("X", "Z" to 50, "Y" to 41.5, side = Side.RIGHT)
    joint("W", "Z" to 61.9, "Y" to 39.3)
    joint("V", "Y" to 40.1, "X" to 55.8)
    joint("U", "V" to 39.4, "W" to 36.7, side = Side.RIGHT)
    joint("foot", "U" to 65.7, "W" to 49, side = Side.RIGHT)
    plate("Y", "X", "V")
    plate("W", "U", "foot")
}

var pairs = 3
var speed = 0.35

// Leg i of the pairs, with the crank at `angle`. Odd legs are the mirror image, on the same crank pin.
fun pose(i: Int, angle: Double): Pose {
    val a = angle + 2 * PI * (i / 2) / pairs
    return leg.at(if (i % 2 == 0) a else PI - a)
}
fun side(i: Int) = if (i % 2 == 0) 1.0 else -1.0
fun footX(i: Int, angle: Double) = side(i) * pose(i, angle).x("foot")
fun footY(i: Int, angle: Double) = pose(i, angle).y("foot")
fun lowest(angle: Double) = (0 until 2 * pairs).maxBy { footY(it, angle) }

var angle = 0.0
var x = 0.0
val prints: MutableList<Double> = []
var planted = -1

// The lowest foot stays where it is on the ground, so the body moves by as much as that foot moves back.
fun advance(by: Double) {
    val foot = lowest(angle)
    if (foot != planted) prints += x + footX(foot, angle)
    planted = foot
    x -= footX(foot, angle + by) - footX(foot, angle)
    angle += by
}

controlGroup {
    slider("pairs of legs", 1.0, 5.0, step = 1.0, initialValue = 3.0) {
        pairs = it.toInt()
        prints.clear()
        planted = -1
    }
    slider("turns a second", 0.0, 1.0, initialValue = speed) { speed = it }
}
displayOpen("controls")

val zoom = 2.3
var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    val turn = 2 * PI * speed * min(0.1, now - last)
    last = now
    repeat(8) { advance(turn / 8) }

    // The camera follows the body along, and the ground stays put, so the body rides up and down on its feet.
    val level = 330.0
    val height = footY(lowest(angle), angle)
    fun place(l: FLine, mirror: Double) = l.transform {
        vec(320 + zoom * mirror * it.x, level + zoom * (it.y - height), 0)
    }
    val machine =
        (2 * pairs - 1 downTo 0).flatMap { i ->
            val deep = 1.0 - 0.75 * (i / 2) / pairs
            pose(i, angle).drawing(width = 5.0, fade = deep).map { place(it, side(i)) }
        }
    val ground = fline {
        moveTo(10, level + 6)
        lineTo(630, level + 6)
    }
        .apply {
            color = vec(0.6, 0.65, 0.72, 1.0)
            thickness = 3.0
        }
    val ticks = fline {
        for (k in -3..3) {
            val at = 320 + zoom * (40 * (k + floor(x / 40)) - x)
            if (at < 20 || at > 628) continue
            moveTo(at, level + 8)
            lineTo(at - 8, level + 20)
        }
    }
        .apply {
            color = vec(0.6, 0.65, 0.72, 0.6)
            thickness = 2.0
        }
    val marks =
        prints.takeLast(60).map { p ->
            fline { circle(320 + zoom * (p - x), level + 6, 5) }
                .apply {
                    filled = true
                    color = vec(1.0, 0.35, 0.45, 1.0)
                }
        }
    lines(
        [ground, ticks] + marks.filter { it.center().x in 15f..625f } + machine,
        channel = "walker",
        w = 640.0,
        h = 320.0,
        framing = LinesFraming.fixed(10.0, 50.0, 620.0, 310.0),
    )
}
```

## 3. 5 — Peaucellier's exact line

<!-- field-box id="mach_peaucellier" index="2" -->

```edn [field-box id="mach_peaucellier" role="properties"]
{"id" "mach_peaucellier" "index" 2 "name" "5 — Peaucellier's exact line" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "5 — Peaucellier's exact line" "_tombstone" false "frame" #afield/rect [80.0 840.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_peaucellier_code_.kt" "lines" 86 "characters" 2512 "sha256" "040afee592b4d6bad2d3561b8ee3c6f9dc0c480842953b2cf2509adec76f72a0"}]}
```

```kotlin [field-property box="mach_peaucellier" name="code" path="mach_peaucellier_code_.kt"]
import afield.geometry.kinematics.*

// Seven bars: two of 200 from F, a rhombus of four 80s, and a crank of 74 from C that keeps Q on a circle.
var c = vec(170, 190)
fun machine() = linkage {
    ground("F", 96, 190)
    ground("C", c)
    crank("Q", about = "C", length = 74)
    joint("A", "F" to 200, "Q" to 80)
    joint("B", "F" to 200, "Q" to 80, side = Side.RIGHT)
    joint("P", "A" to 80, "B" to 80)
}

val ink = vec(1.0, 0.35, 0.45, 1.0)
var m = machine()
var path = m.trace("P")
var turns = 0.0

fun drag(e: LinesDragEvent) {
    if (e.handle == null) return
    // Within five units of the right place, go there.
    val to = vec(e.x, e.y)
    c = if (to.distance(vec(170, 190)) < 5) vec(170, 190) else to
    val next = machine()
    if (next.atOrNull(0.0) == null) return
    m = next
    path = m.trace("P")
}

val began = AnimationClock.nowSeconds()
loop {
    val pose = m.at(m.angleAt((AnimationClock.nowSeconds() - began) / 5))
    val q = pose["Q"] - pose["F"]
    val p = pose["P"] - pose["F"]
    val round = fline {
        circle(c.x, c.y, 74)
    }
        .apply {
            color = vec(0.98, 0.56, 0.24, 0.45)
            thickness = 2.0
        }
    val ray = fline {
        moveTo(pose["F"])
        lineTo(pose["P"])
    }.apply { color = vec(1.0, 1.0, 1.0, 0.4) }
    val names = [
        "F" to vec(-24, -20),
        "Q" to vec(-6, -30),
        "P" to vec(14, -8),
        "C" to vec(-6, 26),
        "A" to vec(-6, -30),
        "B" to vec(-6, 16),
    ].map { (name, by) ->
        fline { circle(pose.x(name), pose.y(name), 1) }
            .apply {
                color = vec(1.0, 1.0, 1.0, 0.0)
                caption = LineCaption(
                    name,
                    pose.x(name) + by.x,
                    pose.y(name) + by.y,
                    size = 16.0,
                    color = vec(1, 1, 1, 1),
                )
            }
    }
    lines(
        [
            round,
            path.apply {
                color = ink
                thickness = 3.5
            },
            ray,
        ] + pose.drawing(width = 13.0) + names,
        channel = "machine",
        w = 640.0,
        h = 320.0,
        framing = LinesFraming.fixed(-125.0, 20.0, 680.0, 340.0),
        handles = [LinesHandle.xy("C", c.x.d, c.y.d, radius = 18.0)],
        onDrag = ::drag,
    )
    markdown(
        "product",
        "FQ × FP = ${q.length().f1} × ${p.length().f1} = **${(q.length() * p.length()).f0}** · P is ${p.x.d.f3} across from F",
    )
}
```

## 4. 4 — A circle turned inside out

<!-- field-box id="mach_inversion" index="3" -->

```edn [field-box id="mach_inversion" role="properties"]
{"id" "mach_inversion" "index" 3 "name" "4 — A circle turned inside out" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "4 — A circle turned inside out" "_tombstone" false "frame" #afield/rect [2360.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_inversion_code_.kt" "lines" 107 "characters" 3588 "sha256" "b805ae099131b4284eeb6adf9d0cafae934236d8a4d67af6d74c530adddf43ab"}]}
```

```kotlin [field-property box="mach_inversion" name="code" path="mach_inversion_code_.kt"]
import afield.geometry.kinematics.*

// Q goes round the grey circle. P is on the ray from F through Q, placed so that FQ × FP is always k.
val f = vec(120, 190)
val k = 140.0 * 140.0
var centre = vec(255, 190)
var radius = 85.0
var touched = false

fun partner(q: Vec2) = f + (q - f) * (k / (q - f).lengthSquared())
fun onCircle(a: Double) = centre + vec(cos(a), sin(a)) * radius

// The path of P, leaving out what is far off the page.
fun path() = fline {
    var inside = false
    for (i in 0..720) {
        val p = partner(onCircle(2 * PI * (i + 0.5) / 720))
        val now = p.x.isFinite() && abs(p.x) < 900 && abs(p.y) < 900
        if (now) if (inside) lineTo(p) else moveTo(p)
        inside = now
    }
}

fun drag(e: LinesDragEvent) {
    touched = true
    if (e.handle == "centre") centre = vec(e.x, e.y)
    if (e.handle == "size") radius = max(12.0, abs(e.x - centre.x))
    // Close to passing through F, pass through F.
    val toF = centre.distance(f).d
    if (abs(toF - radius) < 5) radius = toF
}

val start = AnimationClock.nowSeconds()
loop {
    val t = AnimationClock.nowSeconds() - start
    // Until you take hold of it, the circle swells until it reaches F, waits there, and shrinks again.
    if (!touched) radius = 85.0 + 50.0 * (0.5 - 0.8 * cos(2 * PI * t / 12)).coerceIn(0.0, 1.0)
    val throughF = abs(radius - centre.distance(f)) < 1e-3
    val q = onCircle(t * 0.9)
    val p = partner(q)
    val grey = vec(0.62, 0.70, 0.80, 1.0)
    val ink = vec(1.0, 0.35, 0.45, 1.0)
    fun dot(at: Vec2, r: Double, c: Vec4, name: String) = fline {
        circle(at.x, at.y, r)
    }
        .apply {
            filled = true
            color = c
            caption = LineCaption(name, at.x + 10.0, at.y - 20.0, size = 15.0, color = vec(1, 1, 1, 1))
        }
    val circle = fline {
        circle(centre.x, centre.y, radius)
    }
        .apply {
            color = grey
            thickness = 3.0
        }
    val ray = fline {
        moveTo(f)
        lineTo(if (p.distance(f) > q.distance(f)) p else q)
    }.apply { color = vec(1.0, 1.0, 1.0, 0.4) }
    val grips =
        [centre, centre + vec(radius, 0)].map { at ->
            fline { circle(at.x, at.y, 6) }
                .apply {
                    color = grey
                    thickness = 1.5
                }
        }
    val dots = [dot(f, 6.0, vec(1, 1, 1, 1), "F"), dot(q, 7.0, vec(0.98, 0.56, 0.24, 1.0), "Q"), dot(p, 7.0, ink, "P")]
    val r = f + (centre - f) * 2.0
    val proof = MutableList(0) { fline {} }
    if (throughF) {
        proof +=
            fline {
                moveTo(f)
                lineTo(r)
                lineTo(q)
            }.apply { color = vec(1.0, 1.0, 1.0, 0.4) }
        proof += dot(r, 4.0, vec(1, 1, 1, 1), "R")
        proof += dot(partner(r), 4.0, vec(1, 1, 1, 1), "M")
    }
    lines(
        [
            path().apply {
                color = ink
                thickness = 3.0
            },
            circle,
            ray,
        ] + proof + grips + dots,
        channel = "inversion",
        w = 640.0,
        h = 320.0,
        framing = LinesFraming.fixed(40.0, 20.0, 680.0, 340.0),
        handles = [
            LinesHandle.xy("size", centre.x.d + radius, centre.y.d, priority = 1, radius = 14.0),
            LinesHandle.xy("centre", centre.x.d, centre.y.d, radius = 16.0),
        ],
        onDrag = ::drag,
    )
    markdown(
        "shape",
        if (throughF) "The circle goes **through F**, and P draws a straight line."
        else "The circle misses F, and P draws another circle.",
    )
}
```

## 5. 2 — Every pen on the bar at once

<!-- field-box id="mach_family" index="4" -->

```edn [field-box id="mach_family" role="properties"]
{"id" "mach_family" "index" 4 "name" "2 — Every pen on the bar at once" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 — Every pen on the bar at once" "_tombstone" false "frame" #afield/rect [840.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_family_code_.kt" "lines" 79 "characters" 2680 "sha256" "bb42cd74a13af53c2deacb15d6e0b18b1341a4519e14dcd72ca7752c9c80d901"}]}
```

```kotlin [field-property box="mach_family" name="code" path="mach_family_code_.kt"]
import afield.geometry.kinematics.*

var places = ["O" to vec(205, 285), "A" to vec(238, 260), "B" to vec(362, 185), "C" to vec(385, 290)].toMap()

// A plate riding on the bar A–B, drilled with 63 holes: 9 along the bar, 7 across it.
val holes = 7 { row -> 9 { col -> -0.3 + 0.2 * col to -0.35 + 0.2 * row } }.flatten()

fun machine() = linkage {
    ground("O", places["O"]!!)
    ground("C", places["C"]!!)
    crank("A", about = "O", at = places["A"]!!)
    joint("B", "A", "C", at = places["B"]!!)
    for ((k, hole) in holes.withIndex()) pen("hole $k", on = "A" to "B", along = hole.first, off = hole.second)
}

fun ink(k: Int, alpha: Double) = okhsl(20.0 + 38.0 * (k % 9), 0.9, 0.52 + 0.05 * (k / 9), alpha)

// Every hole's curve, all the way round. The chosen one is drawn heavily.
var chosen = 40
fun curves() =
    holes.indices.map { k ->
        m.trace("hole $k", pieces = 32).apply {
            thickness = if (k == chosen) 5.0 else 1.3
            color = ink(k, if (k == chosen) 1.0 else 0.75)
        }
    }

var m = machine()
var paths = curves()
var turns = 0.0
var held = false

fun drag(e: LinesDragEvent) {
    val pose = m.at(m.angleAt(turns))
    if (e.phase == LinesDragEvent.Phase.START) {
        held = true
        places = pose.places
        // A press away from the pivots picks the nearest hole.
        if (e.handle == null) chosen = holes.indices.minBy { pose["hole $it"].distance(vec(e.x, e.y)) }
    }
    if (e.handle != null) {
        places = places + (e.handle!! to vec(e.x, e.y))
        m = machine()
        turns = 0.0
    }
    paths = curves()
    if (e.phase == LinesDragEvent.Phase.END) held = false
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 6
    last = now

    val pose = m.at(m.angleAt(turns))
    val pins =
        holes.indices.map { k ->
            val at = pose["hole $k"]
            fline { circle(at.x, at.y, if (k == chosen) 6.0 else 2.6, segments = if (k == chosen) 0 else 8) }
                .apply {
                    filled = true
                    color = ink(k, 1.0)
                }
        }
    val plate = polylineFrom([0, 8, 62, 54].map { pose["hole $it"] }, closed = true).apply {
        filled = true
        color = vec(0.36, 0.62, 0.86, 0.18)
    }
    lines(
        [plate] + paths + pose.drawing(width = 12.0, pen = null) + pins,
        channel = "family",
        w = 640.0,
        h = 320.0,
        framing = LinesFraming.fixed(-65.0, 62.0, 640.0, 320.0),
        handles = ["O", "A", "B", "C"].map { LinesHandle.xy(it, pose.x(it), pose.y(it), radius = 14.0) },
        onDrag = ::drag,
    )
}
```

## 6. 9 — Eight curves and the best machine for each

<!-- field-box id="mach_gallery" index="5" -->

```edn [field-box id="mach_gallery" role="properties"]
{"id" "mach_gallery" "index" 5 "name" "9 — Eight curves and the best machine for each" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "9 — Eight curves and the best machine for each" "_tombstone" false "frame" #afield/rect [80.0 1600.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_gallery_code_.kt" "lines" 52 "characters" 2126 "sha256" "094db3d5967abe98dae1c52461d9ecdadc4f132ef03e55b9b18084e703f6aa06"}]}
```

```kotlin [field-property box="mach_gallery" name="code" path="mach_gallery_code_.kt"]
import afield.geometry.kinematics.*

fun shape(n: Int = 120, at: (Double) -> Vec2) = fline {
    for (i in 0 until n) at(2 * PI * i / n).let { if (i == 0) moveTo(it) else lineTo(it) }
    close()
}
fun corners(vararg p: Vec2) = polylineFrom(p.toList(), closed = true)

val shapes = [
    "ellipse" to shape { a -> vec(50 * cos(a), 28 * sin(a)) },
    "egg" to shape { a -> vec(50 * cos(a), (34 + 9 * cos(a)) * sin(a)) },
    "drop" to shape { a -> vec(50 * cos(a), 40 * sin(a) * sin(a / 2)) },
    "eight" to shape { a -> vec(50 * cos(a), 26 * sin(2 * a)) },
    "heart" to
        shape { a -> vec(48 * sin(a).pow(3), -3 * (13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a))) },
    "triangle" to corners(vec(0, -46), vec(50, 40), vec(-50, 40)),
    "square" to corners(vec(-42, -42), vec(42, -42), vec(42, 42), vec(-42, 42)),
    "star" to shape(10) { a -> vec(sin(a), -cos(a)) * if ((a / PI * 5).roundToInt() % 2 == 0) 50 else 21 },
]

val searches = shapes.map { LinkageSearch(it.second) }
var steps = 0
loop {
    // Each search does a little every frame, one after another, until all have had 300 goes.
    if (steps < 8 * 300) repeat(4) { searches[steps++ % 8].step() }

    val drawn: MutableList<FLine> = []
    for ((i, shape) in shapes.withIndex()) {
        val (name, target) = shape
        val best = searches[i].best
        val to = vec(82 + 159 * (i % 4), 75 + 160 * (i / 4))
        drawn +=
            (target + to).apply {
                color = vec(1.0, 1.0, 1.0, 0.35)
                thickness = 7.0
            }
        drawn +=
            (best.machine.trace("P") + to).apply {
                color = vec(1.0, 0.35, 0.45, 1.0)
                thickness = 2.0
                caption = LineCaption(
                    "$name  ${(100 * best.error).f1}%",
                    to.x.d,
                    to.y + 60.0,
                    size = 13.0,
                    anchor = "middle",
                    color = vec(1, 1, 1, 1),
                )
            }
    }
    lines(drawn, channel = "gallery", w = 640.0, h = 320.0, framing = LinesFraming.fixed(0.0, 0.0, 640.0, 320.0))
}
```

## 7. 10 — Three machines, one pen

<!-- field-box id="mach_three" index="6" -->

```edn [field-box id="mach_three" role="properties"]
{"id" "mach_three" "index" 6 "name" "10 — Three machines, one pen" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "10 — Three machines, one pen" "_tombstone" false "frame" #afield/rect [840.0 1600.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_three_code_.kt" "lines" 110 "characters" 3858 "sha256" "d408a71da2d7f8652a09759a66ab92156cb3406bc13574ff1362f11854e44d82"}]}
```

```kotlin [field-property box="mach_three" name="code" path="mach_three_code_.kt"]
import afield.geometry.kinematics.*

var places =
    ["O" to vec(150, 270), "A" to vec(190, 245), "B" to vec(320, 190), "C" to vec(345, 300), "P" to vec(270, 110)]
        .toMap()

// How far along the bar A–B the pen is, and how far off it, as fractions of the bar.
fun along() = (places["B"]!! - places["A"]!!).let { it.dot(places["P"]!! - places["A"]!!) / it.lengthSquared() }.d
fun off() =
    (places["B"]!! - places["A"]!!)
        .let { b -> (places["P"]!! - places["A"]!!).let { p -> (p.x * b.y - p.y * b.x) / b.lengthSquared() } }
        .d

fun machine() = linkage {
    // The first machine.
    ground("O", places["O"]!!)
    ground("C", places["C"]!!)
    crank("A", about = "O", at = places["A"]!!)
    joint("B", "A", "C", at = places["B"]!!)
    pen("P", on = "A" to "B", along(), off())

    // The second is hung from it by a parallelogram O A P A2, and carries the same triangle as the first, turned and
    // scaled.
    joint("A2", "O", "P", at = places["O"]!! + places["P"]!! - places["A"]!!)
    pen("B2", on = "A2" to "P", along(), off())
    // The third, from the other end, by a parallelogram C B P A3.
    joint("A3", "C", "P", at = places["C"]!! + places["P"]!! - places["B"]!!)
    pen("B3", on = "A3" to "P", 1 - along(), -off())
}

// Where the third fixed pivot has to be: it sits on O–C as the pen sits on A–B.
fun third(): Vec2 {
    val d = places["C"]!! - places["O"]!!
    return places["O"]!! + d * along() + vec(d.y, -d.x) * off()
}

val colours = [vec(0.36, 0.62, 0.86, 1.0), vec(0.98, 0.72, 0.30, 1.0), vec(0.42, 0.78, 0.58, 1.0)]
var m = machine()
var path = m.trace("P")
var turns = 0.0
var held = false

fun drag(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) {
        held = true
        places = m.at(m.angleAt(turns)).places
    }
    if (e.handle != null) {
        places = places + (e.handle!! to vec(e.x, e.y))
        m = machine()
        turns = 0.0
        path = m.trace("P")
    }
    if (e.phase == LinesDragEvent.Phase.END) held = false
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 5
    last = now
    val pose = m.at(m.angleAt(turns))
    val g = third()

    // One machine: two bars from the page, and a plate between them with the pen at its third corner.
    fun drawn(from: Vec2, a: String, b: String, to: Vec2, colour: Vec4) = [
        polylineFrom([pose[a], pose[b], pose["P"]], closed = true).apply {
            filled = true
            color = vec(colour.x, colour.y, colour.z, 0.3)
        },
        bar(from, pose[a], 9.0, colour),
        bar(to, pose[b], 9.0, colour),
        bar(pose[a], pose[b], 9.0, colour),
    ]
    val dots = [pose["O"], pose["C"], g].map {
        fline { circle(it.x, it.y, 6) }
            .apply {
                filled = true
                color = vec(1, 1, 1, 1)
            }
    }
    val pen = fline {
        circle(pose.x("P"), pose.y("P"), 7)
    }
        .apply {
            filled = true
            color = vec(1.0, 0.35, 0.45, 1.0)
        }
    lines(
        drawn(pose["O"], "A", "B", pose["C"], colours[0]) +
            drawn(pose["O"], "A2", "B2", g, colours[1]) +
            drawn(pose["C"], "A3", "B3", g, colours[2]) +
            path.apply {
                color = vec(1.0, 0.35, 0.45, 1.0)
                thickness = 3.0
            } +
            dots +
            pen,
        channel = "three",
        w = 640.0,
        h = 320.0,
        framing = LinesFraming.fixed(-40.0, 58.0, 540.0, 270.0),
        handles = ["O", "C", "A", "B", "P"].map { LinesHandle.xy(it, pose.x(it), pose.y(it), radius = 14.0) },
        onDrag = ::drag,
    )
    markdown(
        "lengths",
        "From the third pivot: **${pose["B2"].distance(g).f3}** to orange, **${pose["B3"].distance(g).f3}** to green.",
    )
}
```

## 8. 3 — Watt's nearly straight line

<!-- field-box id="mach_watt" index="7" -->

```edn [field-box id="mach_watt" role="properties"]
{"id" "mach_watt" "index" 7 "name" "3 — Watt's nearly straight line" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 — Watt's nearly straight line" "_tombstone" false "frame" #afield/rect [1600.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_watt_code_.kt" "lines" 78 "characters" 2196 "sha256" "ee2d29edcae1c1c9f03ec52307b78d4f46eea6b0cb99a74151033a4417e69b2a"}]}
```

```kotlin [field-property box="mach_watt" name="code" path="mach_watt_code_.kt"]
import afield.geometry.kinematics.*

// Two long bars from fixed pivots, and a short one between them with a pen half way along.
var short = 100.0
fun machine() = linkage {
    ground("O", 60, 200 - short / 2)
    ground("C", 400, 200 + short / 2)
    crank("A", about = "O", at = vec(230, 200 - short / 2))
    joint("B", "A", "C", at = vec(230, 200 + short / 2))
    pen("P", on = "A" to "B")
}

// How far the pen strays from the line x = 230 on its way from 60 above the middle to 60 below, with x stretched 100
// times.
fun stray() = m.poses(4000).filter { abs(it.y("P") - 200) <= 60 && abs(it.x("P") - 230) < 20 }
fun magnified() = fline {
    stray().forEachIndexed { i, p ->
        val x = 545 + 100 * (p.x("P") - 230)
        if (i == 0) moveTo(x, p.y("P")) else lineTo(x, p.y("P"))
    }
}

val ink = vec(1.0, 0.35, 0.45, 1.0)
val faint = vec(1.0, 1.0, 1.0, 0.35)
var m = machine()
var drawn = listOf<FLine>()
var says = ""

fun build() {
    m = machine()
    val eight = m.trace("P", whole = true).apply {
        color = vec(1.0, 0.35, 0.45, 0.4)
        thickness = 2.0
    }
    val stroke = m.trace("P").apply {
        color = ink
        thickness = 3.5
    }
    val straight = fline {
        moveTo(545, 125)
        lineTo(545, 275)
    }
        .apply {
            color = faint
            caption =
                LineCaption("the middle, 100× wider", 545.0, 290.0, anchor = "middle", color = vec(1.0, 1.0, 1.0, 0.7))
        }
    drawn = [
        eight,
        stroke,
        straight,
        magnified().apply {
            color = ink
            thickness = 2.5
        },
    ]
    says = "Over 120 units the pen strays at most **${stray().maxOf { abs(it.x("P") - 230) }.f3}** from straight."
}

slider("short bar", 40.0, 220.0, initialValue = short) {
    short = it
    build()
}
displayOpen("controls")
build()

val start = AnimationClock.nowSeconds()
loop {
    val pose = m.at(m.angleAt((AnimationClock.nowSeconds() - start) / 5))
    lines(
        drawn + pose.drawing(width = 13.0),
        channel = "machine",
        w = 640.0,
        h = 320.0,
        framing = LinesFraming.fixed(0.0, 40.0, 640.0, 320.0),
    )
    markdown("line", says)
}
```

## 9. 6 — One of Theo Jansen's legs

<!-- field-box id="mach_leg" index="8" -->

```edn [field-box id="mach_leg" role="properties"]
{"id" "mach_leg" "index" 8 "name" "6 — One of Theo Jansen's legs" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "6 — One of Theo Jansen's legs" "_tombstone" false "frame" #afield/rect [840.0 840.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_leg_code_.kt" "lines" 104 "characters" 3311 "sha256" "e39c50abc33e8c602b77c07487f023aeb40ccb8f09d70f7717f40cdfc64fa44b"}]}
```

```kotlin [field-property box="mach_leg" name="code" path="mach_leg_code_.kt"]
import afield.geometry.kinematics.*

// One leg of Theo Jansen's walking machines, from his published bar lengths. The page is three times his units.
val s = 3.0
val jansen = linkage {
    ground("O", 400, 130)
    ground("Y", 400 - 38 * s, 130 + 7.8 * s)
    crank("Z", about = "O", length = 15 * s)
    joint("X", "Z" to 50 * s, "Y" to 41.5 * s, side = Side.RIGHT)
    joint("W", "Z" to 61.9 * s, "Y" to 39.3 * s)
    joint("V", "Y" to 40.1 * s, "X" to 55.8 * s)
    joint("U", "V" to 39.4 * s, "W" to 36.7 * s, side = Side.RIGHT)
    joint("foot", "U" to 65.7 * s, "W" to 49 * s, side = Side.RIGHT)
    plate("Y", "X", "V")
    plate("W", "U", "foot")
}

// The same machine with its bars cut to fit wherever the pivots have been dragged.
fun rebuilt(at: Map<String, Vec2>) = linkage {
    ground("O", at["O"]!!)
    ground("Y", at["Y"]!!)
    crank("Z", about = "O", at = at["Z"]!!)
    joint("X", "Z", "Y", at = at["X"]!!)
    joint("W", "Z", "Y", at = at["W"]!!)
    joint("V", "Y", "X", at = at["V"]!!)
    joint("U", "V", "W", at = at["U"]!!)
    joint("foot", "U", "W", at = at["foot"]!!)
    plate("Y", "X", "V")
    plate("W", "U", "foot")
}

var m = jansen
var places = m.at(0.0).places
var turns = 0.0
var held = false
var steps = listOf<FLine>()
var says = ""

// The foot at 60 equal moments of a turn: orange while it is within 2 units of the ground, grey in the air.
fun footsteps() {
    val feet = m.poses(60).map { it["foot"] }
    val ground = feet.maxOf { it.y }
    val down = feet.map { it.y > ground - 2 * s }
    steps =
        feet.mapIndexed { i, p ->
            fline { circle(p.x, p.y, if (down[i]) 4.5 else 3.0) }
                .apply {
                    filled = true
                    color = if (down[i]) vec(1.0, 0.35, 0.45, 1.0) else vec(0.7, 0.75, 0.82, 0.8)
                }
        } +
            fline {
                    moveTo(20, ground + 7)
                    lineTo(660, ground + 7)
                }
                .apply {
                    color = vec(1.0, 1.0, 1.0, 0.4)
                    thickness = 2.0
                }
    says =
        m.lock
            ?: "The foot is on the ground for **${100 * down.count { it } / 60}%** of each turn, and lifts ${((ground - feet.minOf { it.y }) / s).f1} units."
}

fun drag(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) {
        held = true
        places = m.at(m.angleAt(turns)).places
    }
    if (e.handle != null) {
        places = places + (e.handle!! to vec(e.x, e.y))
        m = rebuilt(places)
        turns = 0.0
        footsteps()
    }
    if (e.phase == LinesDragEvent.Phase.END) held = false
}

footsteps()
button("Jansen's lengths") { down ->
    if (down) {
        m = jansen
        footsteps()
    }
}
displayOpen("controls")

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 4
    last = now
    val pose = m.at(m.angleAt(turns))
    lines(
        steps + pose.drawing(width = 13.0),
        channel = "leg",
        w = 640.0,
        h = 400.0,
        framing = LinesFraming.fixed(20.0, 25.0, 640.0, 400.0),
        handles = pose.places.map { (name, p) -> LinesHandle.xy(name, p.x.d, p.y.d, radius = 13.0) },
        onDrag = ::drag,
    )
    markdown("foot", says)
}
```

## 10. 1 — A pen on the moving bar draws

<!-- field-box id="mach_four" index="9" -->

```edn [field-box id="mach_four" role="properties"]
{"id" "mach_four" "index" 9 "name" "1 — A pen on the moving bar draws" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 — A pen on the moving bar draws" "_tombstone" false "frame" #afield/rect [80.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_four_code_.kt" "lines" 56 "characters" 1693 "sha256" "57593a3e87ab35a06475dc321c697ab02807f784f1ddd82d271c34401cddc5cb"}]}
```

```kotlin [field-property box="mach_four" name="code" path="mach_four_code_.kt"]
import afield.geometry.kinematics.*

// Where the pivots are. Drag any of them and the bars are cut to fit.
var places =
    ["O" to vec(215, 265), "A" to vec(262, 225), "B" to vec(385, 130), "C" to vec(465, 265), "P" to vec(300, 85)]
        .toMap()

fun machine() = linkage {
    ground("O", places["O"]!!)
    ground("C", places["C"]!!)
    crank("A", about = "O", at = places["A"]!!)
    joint("B", "A", "C", at = places["B"]!!)
    pen("P", on = "A" to "B", at = places["P"]!!)
}

val ink = vec(1.0, 0.35, 0.45, 1.0)
var m = machine()
var path = m.trace("P")
var turns = 0.0
var held = false

// Pressing stops the crank. Moving a pivot builds the machine again around where everything is now.
fun drag(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) {
        held = true
        places = m.at(m.angleAt(turns)).places
    }
    if (e.handle != null) {
        places = places + (e.handle!! to vec(e.x, e.y))
        m = machine()
        turns = 0.0
        path = m.trace("P")
    }
    if (e.phase == LinesDragEvent.Phase.END) held = false
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 4
    last = now

    val pose = m.at(m.angleAt(turns))
    path.color = ink
    path.thickness = 3.0
    lines(
        [path] + pose.drawing(width = 14.0),
        channel = "machine",
        w = 640.0,
        h = 320.0,
        framing = LinesFraming.fixed(40.0, 72.0, 550.0, 275.0),
        handles = pose.places.map { (name, p) -> LinesHandle.xy(name, p.x.d, p.y.d, radius = 14.0) },
        onDrag = ::drag,
    )
    markdown("crank", m.lock ?: "The crank goes all the way round.")
}
```

