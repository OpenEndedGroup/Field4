# Field Document: explainer_machines

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 15 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. family

<!-- field-box id="mach_family" index="0" -->

```edn [field-box id="mach_family" role="properties"]
{"id" "mach_family" "index" 0 "name" "family" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "family" "_tombstone" false "frame" #afield/rect [840.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_family_code_.kt" "lines" 81 "characters" 2719 "sha256" "7aabe05d169dadc16a8694186f387a2da7f839ff1d818b081d0ff2f183e4b165"}]}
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
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(20.0, 30.0, 455.0, 390.0),
        sizePanel = true,
        handles = ["O", "A", "B", "C"].map { LinesHandle.xy(it, pose.x(it), pose.y(it), radius = 14.0) },
        onDrag = ::drag,
    )
    delay(16)
}
```

## 2. three

<!-- field-box id="mach_three" index="1" -->

```edn [field-box id="mach_three" role="properties"]
{"id" "mach_three" "index" 1 "name" "three" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "three" "_tombstone" false "frame" #afield/rect [840.0 1880.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_three_code_.kt" "lines" 112 "characters" 3897 "sha256" "3479ff8522ba3ead7b462e0cafe69345234a8ee5f3416fb4193be7664006f48b"}]}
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
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(55.0, 45.0, 367.0, 315.0),
        sizePanel = true,
        handles = ["O", "C", "A", "B", "P"].map { LinesHandle.xy(it, pose.x(it), pose.y(it), radius = 14.0) },
        onDrag = ::drag,
    )
    markdown(
        "lengths",
        "From the third pivot: **${pose["B2"].distance(g).f3}** to orange, **${pose["B3"].distance(g).f3}** to green.",
    )
    delay(16)
}
```

## 3. legs

<!-- field-box id="mach_legs" index="2" -->

```edn [field-box id="mach_legs" role="properties"]
{"id" "mach_legs" "index" 2 "name" "legs" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "legs" "_tombstone" false "frame" #afield/rect [840.0 2780.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_legs_code_.kt" "lines" 38 "characters" 1647 "sha256" "09e0f9c468a9ac8ae445045c11db29a8234cab8df3b308ff9e40ea6bdad54b58"}]}
```

```kotlin [field-property box="mach_legs" name="code" path="mach_legs_code_.kt"]
import afield.geometry.kinematics.*

// Two of Jansen's legs on one crank pin, three times his lengths. The second is the first one's mirror image.
val s = 3.0
val legs = linkage {
    ground("O", 400, 130)
    crank("Z", about = "O", length = 15 * s)
    for ((n, way) in ["" to 1, "'" to -1]) {
        val left = if (way == 1) Side.LEFT else Side.RIGHT
        val right = left.other
        ground("Y$n", 400 - way * 38 * s, 130 + 7.8 * s)
        joint("X$n", "Z" to 50 * s, "Y$n" to 41.5 * s, side = right)
        joint("W$n", "Z" to 61.9 * s, "Y$n" to 39.3 * s, side = left)
        joint("V$n", "Y$n" to 40.1 * s, "X$n" to 55.8 * s, side = left)
        joint("U$n", "V$n" to 39.4 * s, "W$n" to 36.7 * s, side = right)
        joint("foot$n", "U$n" to 65.7 * s, "W$n" to 49 * s, side = right)
    }
}
val built = legs.assemble(width = 13, thickness = 5)
println(built)

var apart = 0.0
controlGroup { slider("pull the layers apart", 0.0, 40.0, initialValue = apart) { apart = it } }

val start = AnimationClock.nowSeconds()
loop {
    val pose = legs.at(legs.angleAt((AnimationClock.nowSeconds() - start) / 6))
    three(name = "legs", width = 640, height = 440) {
        for (p in built.pieces) {
            // The pins stay where they are, and each plate slides forward along them.
            val placed = p.at(pose).also { it[14] += (p.layer * apart).toFloat() }
            mesh(p.mesh, id = p.name, wireframe = false, style = ThreePartStyle.of(p.color), transform = placed)
        }
        fitTo(vec(150, -400, 0), vec(650, -30, 40))
        camera(yaw = 24.0, pitch = 14.0)
        studio(ground = false, grid = false)
    }
}
```

## 4. sheet

<!-- field-box id="mach_sheet" index="3" -->

```edn [field-box id="mach_sheet" role="properties"]
{"id" "mach_sheet" "index" 3 "name" "sheet" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "sheet" "_tombstone" false "frame" #afield/rect [2360.0 2780.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_sheet_code_.kt" "lines" 27 "characters" 834 "sha256" "4b1b6c82e84c2e550adebca5c7fdeb827e394a4913abf369e771727008801b80"}]}
```

```kotlin [field-property box="mach_sheet" name="code" path="mach_sheet_code_.kt"]
import afield.geometry.kinematics.*

// Peaucellier's seven bars. The rhombus folds flat at the ends of the crank's swing, so the crank stops short of them.
val machine = linkage {
    ground("F", 96, 190)
    ground("C", 170, 190)
    crank("Q", about = "C", length = 74)
    joint("A", "F" to 200, "Q" to 80)
    joint("B", "F" to 200, "Q" to 80, side = Side.RIGHT)
    joint("P", "A" to 80, "B" to 80)
}
val built = machine.assemble(width = 13, thickness = 3, swing = -1.1..1.1)

lines(
    built.cutSheet(kerf = 0.2, boards = true),
    channel = "sheet",
    w = 640.0,
    h = 313.0,
    framing = LinesFraming.fixed(-8.0, -8.0, 229.0, 112.0),
    sizePanel = true,
)
markdown(
    "pins",
    built.pins.joinToString("\n") {
        "- ${it.name}: ${it.length.f1} long${if (it.spacers > 0) ", with a spacer" else ""}"
    },
)
```

## 5. boards

<!-- field-box id="mach_boards" index="4" -->

```edn [field-box id="mach_boards" role="properties"]
{"id" "mach_boards" "index" 4 "name" "boards" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "boards" "_tombstone" false "frame" #afield/rect [1600.0 2780.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_boards_code_.kt" "lines" 38 "characters" 1254 "sha256" "e80a78ee3c5e419984d6bf7236877c12ef2b306d7dc73d43dbf9a28bf000a05e"}]}
```

```kotlin [field-property box="mach_boards" name="code" path="mach_boards_code_.kt"]
import afield.geometry.kinematics.*

// Both bars on the page go all the way round, each sweeping over the other one's fixed pivot.
val machine = linkage {
    ground("O", 0, 0)
    ground("C", 50, 0)
    crank("A", about = "O", length = 110)
    joint("B", "A" to 100, "C" to 120)
}
val refused = try {
    machine.assemble(width = 14, thickness = 6)
    ""
} catch (e: LinkageUnbuildable) {
        e.message!!
    }
markdown("one board", refused)

val built = machine.assemble(width = 14, thickness = 6, frame = LinkageFrame.BOTH)
val start = AnimationClock.nowSeconds()
loop {
    val pose = machine.at(machine.angleAt((AnimationClock.nowSeconds() - start) / 6))
    three(name = "two boards", channel = "two boards", width = 640, height = 440) {
        for (p in built.pieces) {
            val glass = p.name == "front board"
            mesh(
                p.mesh,
                id = p.name,
                wireframe = false,
                style = ThreePartStyle.of(p.color),
                opacity = if (glass) 0.15 else 1.0,
                transform = p.at(pose),
            )
        }
        fitTo(vec(-130, -140, 0), vec(190, 140, 30))
        camera(yaw = 32.0, pitch = 24.0)
        studio(ground = false, grid = false)
    }
}
```

## 6. four

<!-- field-box id="mach_four" index="5" -->

```edn [field-box id="mach_four" role="properties"]
{"id" "mach_four" "index" 5 "name" "four" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "four" "_tombstone" false "frame" #afield/rect [80.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_four_code_.kt" "lines" 58 "characters" 1771 "sha256" "cfa9952370cebea03676b03c8fea4c956b0d71a475422e4d99405d1bda77a6b3"}]}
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
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(100.0, 30.0, 420.0, 360.0),
        sizePanel = true,
        handles = pose.places.map { (name, p) -> LinesHandle.xy(name, p.x.d, p.y.d, radius = 14.0) },
        onDrag = ::drag,
    )
    markdown("crank", m.lock ?: "The crank goes all the way round.")
    delay(16) // sixty pictures a second is plenty
}
```

## 7. build

<!-- field-box id="mach_build" index="6" -->

```edn [field-box id="mach_build" role="properties"]
{"id" "mach_build" "index" 6 "name" "build" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "build" "_tombstone" false "frame" #afield/rect [80.0 2780.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_build_code_.kt" "lines" 101 "characters" 3362 "sha256" "28075392743713c73e792d4df0c6b97be610373b0fb0f548ddbaf68cae8fb49c"}]}
```

```kotlin [field-property box="mach_build" name="code" path="mach_build_code_.kt"]
import afield.geometry.kinematics.*

// Where the pivots are. Drag any of them: the bars are cut to fit, and the layers are worked out again.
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

var m = machine()
var ink: TriMesh? = null
var built: LinkageAssembly? = null
var works = false
var shown = m.at(m.start)
var says = ""
var second = false
var turns = 0.0
var held = false

// The pen is a rod that reaches the board. When the plates cannot be stacked, the last machine stays, faded.
fun build() {
    m = machine()
    val frame = if (second) LinkageFrame.BOTH else LinkageFrame.BACK
    try {
        built = m.assemble(width = 16, thickness = 5, pens = true, frame = frame)
        ink = tubeMesh(m.trace("P").transform { vec(it.x, -it.y, 0) }, radius = 1.0, sides = 6, samples = 400)
        works = true
        says = "**${built!!.layers} layers**, the fewest there can be. ${m.lock ?: ""}"
    } catch (e: LinkageUnbuildable) {
        works = false
        says = e.message!!
    }
}

fun drag(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) {
        held = true
        places = m.at(m.angleAt(turns)).places
    }
    if (e.handle != null) {
        places = places + (e.handle!! to vec(e.x, e.y))
        turns = 0.0
        build()
    }
    if (e.phase == LinesDragEvent.Phase.END) held = false
}

controlGroup {
    checkbox("a second board in front", second) {
        second = it
        build()
    }
}
build()

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 5
    last = now
    val pose = m.at(m.angleAt(turns))
    lines(
        pose.drawing(width = 16.0),
        channel = "drawing",
        w = 420.0,
        h = 330.0,
        framing = LinesFraming.fixed(100.0, 30.0, 420.0, 330.0),
        sizePanel = true,
        handles = pose.places.map { (name, p) -> LinesHandle.xy(name, p.x.d, p.y.d, radius = 14.0) },
        onDrag = ::drag,
    )
    built?.let { b ->
        if (works || shown.machine !== b.machine) shown = b.machine.at(b.machine.angleAt(turns))
        three(name = "built", channel = "built", width = 560, height = 420) {
            for (p in b.pieces) {
                val glass = p.name == "front board"
                mesh(
                    p.mesh,
                    id = p.name,
                    wireframe = false,
                    style = if (works) ThreePartStyle.of(p.color) else ThreePartStyle.muted(),
                    opacity = if (glass) 0.15 else 1.0,
                    transform = p.at(shown),
                )
            }
            // What the pen has drawn on the board.
            val pink = ThreePartStyle.of(vec(1.0, 0.1, 0.17, 1.0))
            mesh(ink!!, id = "ink", wireframe = false, style = if (works) pink else ThreePartStyle.muted())
            fitTo(vec(180, -300, 0), vec(480, -60, 20))
            camera(yaw = 28.0, pitch = 24.0)
            studio(ground = false, grid = false)
        }
    }
    markdown("stack", says)
}
```

## 8. deck

<!-- field-box id="mach_deck" index="7" -->

```edn [field-box id="mach_deck" role="properties"]
{"id" "mach_deck" "index" 7 "name" "deck" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "deck" "_tombstone" false "frame" #afield/rect [1600.0 1880.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_deck_code_.kt" "lines" 302 "characters" 13394 "sha256" "6bb333f92b2fc7d9211b69e83a1c7d5475abc1f0b9aa939c5ce59d87849aa164"}]}
```

```kotlin [field-property box="mach_deck" name="code" path="mach_deck_code_.kt"]
import kotlinx.html.*

// The talk. Every figure is a box beside this one, named as in figureBeside(...).
presentation(title = "Machines that draw") {
    step("Machines that draw", id = "opening") {
        audience {
            +"""
                # Machines that draw

                Take a few stiff bars, join them end to end with pins, and turn one of them with a
                crank. A pen anywhere on the machine draws a curve.

                Which curves? This talk goes from a bent loop to a perfectly straight line, then to
                legs that walk, and ends with a computer looking for the machine that draws
                **your** curve.

                Every figure is live. Anything with a pin in it can be dragged.""".md
            p(classes = "muted") { +"Words and figures made in Field." }
        }
        markdownNote("Four ideas: pens on bars, straight lines, legs, and working backwards from a curve. [[next]]")
    }

    section("A crank and a pen") {
        step("A crank and a pen", id = "crank") {
            audience {
                figureBeside("four") {
                    +"""
                        ## A crank and a pen

                        The orange bar is a **crank**. It turns about a pin fixed to the page, so
                        its end goes round in a circle.

                        The blue bar is pinned to that end, and the green bar holds the blue bar's
                        other end. Now fix a pen to the blue bar. It moves with the bar, and what
                        it draws is no longer a circle.

                        This is a **four-bar linkage**. The fourth bar is the page.""".md
                }
            }
            markdownNote(
                "Drag the pen first, then the pin where blue meets green. Make a bar too short and the crank can only rock; the line underneath says why. [[back]] [[next]]",
            )
        }
        step("Every pen at once", id = "family") {
            audience {
                figureBeside("family") {
                    +"""
                        ## Every pen at once

                        The pen could have been anywhere. Here the blue bar carries a plate with 63
                        holes in it, and there is a pen in every hole.

                        Near the crank the curves are almost circles. At the far end they are thin
                        arcs, because that end only swings to and fro. In between are beans,
                        teardrops and figures of eight.

                        One machine, 63 curves. Is any of them a straight line?""".md
                }
            }
            markdownNote(
                "Press on the plate to pick a hole. Drag a pin and all 63 curves change together. [[back]] [[next]]",
            )
        }
    }

    section("Straight lines") {
        step("Nearly straight", id = "watt") {
            audience {
                figureBeside("watt") {
                    +"""
                        ## Nearly straight

                        In 1784 James Watt needed one. His engine's piston went straight up and
                        down, but the beam it pushed swung in an arc.

                        He set two arcs against each other. The long bars curve opposite ways, and
                        half way along the short bar the two bends nearly cancel.

                        Nearly. On the right is the middle of the stroke, stretched a hundred times
                        sideways.""".md
                }
            }
            control("watt", "short bar", 100.0)
            cue("A longer short bar") { control("watt", "short bar", 200.0, glideMs = 2000) }
            markdownNote(
                "Next makes the short bar twice as long: the wobble halves, and is still there. No length gets rid of it. [[back]] [[next]]",
            )
        }
        step("Turning a circle inside out", id = "inversion") {
            audience {
                figureBeside("inversion") {
                    +"""
                        ## Turning a circle inside out

                        The exact answer came from geometry. Fix a point F. Give every point Q a
                        partner P on the same line out of F, so that

                        **FQ × FP is always the same number.**

                        Near points go far away and far points come near.

                        Send Q round a circle, and P goes round a circle too. Let Q's circle grow
                        until it touches F. What happens to P's?""".md
                }
            }
            markdownNote(
                "Ask before it happens. The grey circle grows by itself, waits at F, and shrinks again; drag its centre or its edge to take over. [[back]] [[next]]",
            )
        }
        step("Why it is a line", id = "why-a-line") {
            audience {
                figureBeside("inversion") {
                    +"""
                        ## Why it is a line

                        Wait for the circle to go through F. R is the point opposite F, and M is
                        R's partner.

                        F and R are the ends of a diameter, so Q sees them at a right angle.
                        FQ × FP = FR × FM makes the triangles FQR and FMP the same shape, so the
                        angle at M is a right angle too.

                        M never moves. So P is always on the line through M, square to FR.""".md
                }
            }
            markdownNote(
                "R, M and the triangle appear only while the circle goes through F. The circle does not reload between these two slides. [[back]] [[next]]",
            )
        }
        step("Exactly straight", id = "peaucellier") {
            audience {
                figureBeside("peaucellier") {
                    +"""
                        ## Exactly straight

                        Charles-Nicolas Peaucellier, a French army engineer, built that geometry
                        out of seven bars in 1864.

                        The four short bars keep F, Q and P in line, and

                        **FQ × FP = FA² − QA².**

                        FA and QA are bars. They cannot change length, so the product cannot
                        change either. The crank takes Q round a circle through F, and P draws a
                        straight line.""".md
                }
            }
            markdownNote(
                "Watch the product under the drawing. Drag C a little: the circle misses F and the line bends. Bring it back and it snaps straight. [[back]] [[next]]",
            )
        }
    }

    section("Legs") {
        step("A leg", id = "leg") {
            audience {
                figureBeside("leg") {
                    +"""
                        ## A leg

                        Theo Jansen builds animals that walk along the beach, pushed by the wind.
                        He wanted a different curve: flat along the ground while the foot carries
                        weight, then up and quickly forward.

                        Eleven bars and one crank do it. The dots are the foot at sixty equal
                        moments. Close together, it is moving slowly. Far apart, it is swinging
                        through the air.""".md
                }
            }
            markdownNote(
                "Drag a pin a little and see how much of the walk survives. The button puts Jansen's lengths back. [[back]] [[next]]",
            )
        }
        step("A walker", id = "walker") {
            audience {
                figureBeside("walker") {
                    +"""
                        ## A walker

                        One leg cannot walk: for part of each turn its foot is in the air. So add
                        its mirror image, on the same crank.

                        Two legs lurch. Put more pairs on the axle, with their cranks spread round
                        the turn, and another foot lands before the last one lifts.

                        Nothing here has any weight. Its shape alone moves it.""".md
                }
            }
            control("walker", "pairs of legs", 1.0)
            control("walker", "turns a second", 0.35)
            cue("Three pairs") { control("walker", "pairs of legs", 3.0) }
            markdownNote("It starts with one pair, dipping at every step. Next gives it three. [[back]] [[next]]")
        }
    }

    section("Working backwards") {
        step("Your curve", id = "finder") {
            audience {
                figureBeside("finder") {
                    +"""
                        ## Your curve

                        So far we chose a machine and saw what it drew. Now choose the drawing.

                        The computer throws dice: thousands of machines with random bars. It keeps
                        the closest, then slides all their pins and bars a little at a time towards
                        a better match.

                        Pink is the best so far. The faint blue ones are close behind.

                        **Who wants to draw one?** Any closed curve will do.""".md
                }
            }
            markdownNote(
                "Until someone draws, it works through four shapes of its own. Hand over the mouse: press, draw a loop on the dark panel, let go. A smooth blob does well and a star does badly, which is the next slide. [[back]] [[next]]",
            )
        }
        step("What it cannot draw", id = "gallery") {
            audience {
                figureBeside("gallery") {
                    +"""
                        ## What it cannot draw

                        Eight curves, each with the best machine the search found. The number is
                        how far apart the two curves typically are, as a share of the shape's
                        width.

                        An ellipse and an egg are easy. The heart loses its tip. The square and the
                        star come out as dented circles.

                        Nine numbers describe one of these machines. That is not enough to turn a
                        corner at every corner.""".md
                }
            }
            markdownNote(
                "The matches are worked out as you watch, and settle in about half a minute. [[back]] [[next]]",
            )
        }
        step("Three machines, one pen", id = "three") {
            audience {
                figureBeside("three") {
                    +"""
                        ## Three machines, one pen

                        Is the machine you find the only one? Never. Samuel Roberts and Pafnuty
                        Chebyshev each proved that every curve a four-bar machine draws is drawn by
                        **three** of them.

                        Here are all three, blue, orange and green, holding the same pen. They
                        share three fixed pins, and they turn together without a fight.""".md
                }
            }
            markdownNote(
                "Drag the pen, or any pin of the blue machine, and the other two rearrange themselves. [[back]] [[next]]",
            )
        }
    }

    section("Making one") {
        step("One you can build", id = "legs") {
            audience {
                figureBeside("legs") {
                    +"""
                        ## One you can build

                        Bars on a page slide through each other. Real ones have to lie in layers, and
                        a pin through three layers is in the way of whatever is in the middle.

                        Here is a pair of Jansen's legs as thirteen plates. The computer tried the
                        orders they could go in and found one with **five layers**. No order has
                        fewer.

                        Cut them from wood or plastic, and turn the crank.""".md
                }
            }
            control("legs", "pull the layers apart", 0.0)
            cue("Pull it apart") { control("legs", "pull the layers apart", 25.0) }
            markdownNote(
                "Next pulls the layers apart, so you can count them. The boxes beside this one have a machine that cannot be stacked, and a sheet of pieces to cut out. [[back]] [[next]]",
            )
        }
    }

    step("Further reading", id = "further-reading") {
        audience {
            +"""
                ## Further reading

                - Alfred Kempe, *How to Draw a Straight Line; A Lecture on Linkages*, 1877. Free at gutenberg.org/ebooks/25155.
                - Theo Jansen's beach animals: strandbeest.com.
                - Wikipedia on **Jansen's linkage**, **Cognate linkage** (the three machines) and
                  **Kempe's universality theorem**: with enough bars, there is a machine for any
                  piece of an algebraic curve.
                - Field's documentation has a page on all of this, with the code of every figure:
                  **Machines that draw**.

                Try it: put a second pen on Jansen's leg, at the knee.""".md
            p(classes = "muted") { +"Words and figures made in Field." }
        }
        markdownNote("The end. [[back]] [[finish]]")
    }
}.present()
```

## 9. finder

<!-- field-box id="mach_finder" index="8" -->

```edn [field-box id="mach_finder" role="properties"]
{"id" "mach_finder" "index" 8 "name" "finder" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "finder" "_tombstone" false "frame" #afield/rect [2360.0 980.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_finder_code_.kt" "lines" 94 "characters" 3289 "sha256" "9d10bc1c3caaf35b1232c5a218ba45222740519368f20971b1678e01701263f4"}]}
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
    while (steps < 200 && stroke.isEmpty() && now - stepped > 0.035) {
        search.step(throws = 100)
        steps++
        stepped = max(stepped + 0.035, now - 0.1)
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
        sizePanel = true,
        onDrag = ::drag,
    )
    markdown(
        "search",
        "${search.tried} machines tried · typical miss **${(100 * best.error).f2}%**, worst ${(100 * best.worst).f1}%",
    )
    delay(16)
}
```

## 10. walker

<!-- field-box id="mach_walker" index="9" -->

```edn [field-box id="mach_walker" role="properties"]
{"id" "mach_walker" "index" 9 "name" "walker" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "walker" "_tombstone" false "frame" #afield/rect [1600.0 980.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_walker_code_.kt" "lines" 110 "characters" 3529 "sha256" "c4edd39700428c6a4265ea39bdbaa3f36cfb918f49a8ae5f7ae9ef2543412590"}]}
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
        h = 375.0,
        framing = LinesFraming.fixed(30.0, 30.0, 580.0, 340.0),
        sizePanel = true,
    )
    delay(16)
}
```

## 11. peaucellier

<!-- field-box id="mach_peaucellier" index="10" -->

```edn [field-box id="mach_peaucellier" role="properties"]
{"id" "mach_peaucellier" "index" 10 "name" "peaucellier" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "peaucellier" "_tombstone" false "frame" #afield/rect [80.0 980.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_peaucellier_code_.kt" "lines" 88 "characters" 2569 "sha256" "20772691473cb1656c21c81cbaaff5b1e91ebb29cefb1abfc7dde8b1df244535"}]}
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
        "Q" to (p - q) * 0.3 + vec(-5, -20),
        "P" to vec(14, -8),
        "C" to vec(-6, -34),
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
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(-22.0, -10.0, 455.0, 390.0),
        sizePanel = true,
        handles = [LinesHandle.xy("C", c.x.d, c.y.d, radius = 18.0)],
        onDrag = ::drag,
    )
    markdown(
        "product",
        "FQ × FP = ${q.length().f1} × ${p.length().f1} = **${(q.length() * p.length()).f0}** · P is ${p.x.d.f3} across from F",
    )
    delay(16)
}
```

## 12. inversion

<!-- field-box id="mach_inversion" index="11" -->

```edn [field-box id="mach_inversion" role="properties"]
{"id" "mach_inversion" "index" 11 "name" "inversion" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "inversion" "_tombstone" false "frame" #afield/rect [2360.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_inversion_code_.kt" "lines" 109 "characters" 3628 "sha256" "156742c6c299d5c8c80d0a4904c8622c66ec2dcabb3b566d5c2325eb297d18e5"}]}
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
            caption = LineCaption(name, at.x + 10.0, at.y - 24.0, size = 18.0, color = vec(1, 1, 1, 1))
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
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(85.0, -5.0, 455.0, 390.0),
        sizePanel = true,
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
    delay(16)
}
```

## 13. gallery

<!-- field-box id="mach_gallery" index="12" -->

```edn [field-box id="mach_gallery" role="properties"]
{"id" "mach_gallery" "index" 12 "name" "gallery" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "gallery" "_tombstone" false "frame" #afield/rect [80.0 1880.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_gallery_code_.kt" "lines" 60 "characters" 2213 "sha256" "aca4d12aa82f8f9bbcbde8ba34043618f779763da27ca9a2b729f7e05daced49"}]}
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
    if (steps < 8 * 300) repeat(8) { searches[steps++ % 8].step() }

    val drawn: MutableList<FLine> = []
    for ((i, shape) in shapes.withIndex()) {
        val (name, target) = shape
        val best = searches[i].best
        val to = vec(72 + 140 * (i % 3), 62 + 148 * (i / 3))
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
                    to.y + 57.0,
                    size = 16.0,
                    anchor = "middle",
                    color = vec(1, 1, 1, 1),
                )
            }
    }
    lines(
        drawn,
        channel = "gallery",
        w = 460.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 425.0, 443.0),
        sizePanel = true,
    )
    delay(16)
}
```

## 14. watt

<!-- field-box id="mach_watt" index="13" -->

```edn [field-box id="mach_watt" role="properties"]
{"id" "mach_watt" "index" 13 "name" "watt" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "watt" "_tombstone" false "frame" #afield/rect [1600.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_watt_code_.kt" "lines" 83 "characters" 2383 "sha256" "e9e47e15833f7a4894099944c7632e3a859f64b9ede5b608b2a282add1e1ea08"}]}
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
            caption = LineCaption("the middle,", 545.0, 285.0, size = 20.0, anchor = "middle", color = vec(1, 1, 1, 1))
        }
    drawn = [
        eight,
        stroke,
        straight,
        magnified().apply {
            color = ink
            thickness = 2.5
            caption =
                LineCaption("100× wider", 545.0, 308.0, size = 20.0, anchor = "middle", color = vec(1, 1, 1, 1))
        },
    ]
    says = "Over 120 units the pen strays at most **${stray().maxOf { abs(it.x("P") - 230) }.f3}** from straight."
}

controlGroup {
    slider("short bar", 40.0, 220.0, initialValue = short) {
        short = it
        build()
    }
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
        h = 480.0,
        framing = LinesFraming.fixed(0.0, -30.0, 640.0, 480.0),
        sizePanel = true,
    )
    markdown("line", says)
    delay(16)
}
```

## 15. leg

<!-- field-box id="mach_leg" index="14" -->

```edn [field-box id="mach_leg" role="properties"]
{"id" "mach_leg" "index" 14 "name" "leg" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "leg" "_tombstone" false "frame" #afield/rect [840.0 980.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mach_leg_code_.kt" "lines" 108 "characters" 3414 "sha256" "b8f064b2497b88812ce85d9aa889fa1c5fbfd9a17777d603573087f972d19e54"}]}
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

// The foot at 60 equal moments of a turn: pink while it is within 2 units of the ground, grey in the air.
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
controlGroup {
    button("Jansen's lengths") { down ->
        if (down) {
            m = jansen
            footsteps()
        }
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
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(22.0, 5.0, 496.0, 425.0),
        sizePanel = true,
        handles = pose.places.map { (name, p) -> LinesHandle.xy(name, p.x.d, p.y.d, radius = 13.0) },
        onDrag = ::drag,
    )
    markdown("foot", says)
    delay(16) // sixty pictures a second is plenty
}
```

