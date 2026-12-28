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
