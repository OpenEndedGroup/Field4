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
