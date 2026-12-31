// Four points settle a cubic. Three more on the same curve are spare. Click a point to lose it; drag a white one to
// change it.
val places = [1.0, 3.0, 5.0, 7.0]
val message = mutableMapOf(1.0 to 3.0, 3.0 to 7.0, 5.0 to 2.0, 7.0 to 6.0)
val lost = mutableSetOf(3.0, 4.0)

// The height at x of the one curve through these points with no more bends than it needs.
fun through(points: Map<Double, Double>, x: Double) =
    points.entries.sumOf { (xi, yi) -> points.keys.filter { it != xi }.fold(yi) { t, xj -> t * (x - xj) / (xi - xj) } }

val W = 760.0
val H = 460.0
fun px(x: Double) = 50 + (x - 0.5) * 94
fun py(y: Double) = H - 60 - y * 38

val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
fun faded(c: Vec4, a: Double) = vec(c.x, c.y, c.z, a)

fun curve(points: Map<Double, Double>, ink: Vec4, wide: Double) = polylineFrom(
    (0..200).map { vec(px(0.5 + it * 0.035), py(through(points, 0.5 + it * 0.035)).coerceIn(-60.0, H + 60)) },
).apply {
    color = ink
    thickness = wide
}

fun draw() {
    val all = places.associateWith { message.getValue(it) } + [2.0, 4.0, 6.0].associateWith { through(message, it) }
    val left = all.filterKeys { it !in lost }
    val out: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            color = vec(0.04, 0.05, 0.08, 1.0)
        },
    ]
    for (x in 1..7) out += seg(vec(px(x.d), 10), vec(px(x.d), H - 34)).apply { color = vec(1, 1, 1, 0.07) }
    if (left.size >= 4) out += curve(left.entries.take(4).associate { it.key to it.value }, cyan, 2.5)
    else {
        // Too few to settle it: every one of these goes through all the points that are left.
        val free = lost.sorted().take(4 - left.size)
        for (k in 0..40) {
            val guess = free.withIndex().associate { (i, x) -> x to 5 + 4.5 * sin(k * 0.153 * (i + 1) + i * 2) }
            out += curve(left + guess, faded(orange, 0.35), 1.2)
        }
    }
    for ((x, y) in all) out += fline {
        circle(px(x), py(y), 11.0)
        val mine = if (x in message) vec(1, 1, 1, 1) else cyan
        filled = x !in lost
        // A lost point is drawn only when the others say where it was.
        color = if (x !in lost) mine else if (left.size >= 4) faded(mine, 0.8) else vec(0, 0, 0, 0)
        thickness = 2.0
    }
    for (x in 1..7) out += fline {
        moveTo(px(x.d), H - 16)
        lineTo(px(x.d) + 0.1, H - 16)
        color = vec(0, 0, 0, 0)
        val name = if (x.d in lost && left.size < 4) "?" else all.getValue(x.d).f1
        caption = LineCaption(
            name,
            px(x.d),
            H - 16,
            size = 18.0,
            color = vec(1, 1, 1, if (x.d in lost) 1.0 else 0.6),
            anchor = "middle",
            baseline = "middle",
        )
    }
    lines(
        out,
        channel = "curve",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
        onDrag = ::touch,
    )
    markdown(
        "left",
        if (left.size >= 4)
            "**${left.size}** points left. Any four of them draw the same curve, so the rest are still there to be read off it."
        else
            "**${left.size}** ${if (left.size == 1) "point" else "points"} left. All of these curves go through what is left. The message could be anything.",
    )
}

var held: Double? = null
var from = vec(0, 0)
var moved = false
fun touch(e: LinesDragEvent) {
    val here = vec(e.x, e.y)
    when (e.phase) {
        LinesDragEvent.Phase.START -> {
            held = (1..7).map { it.d }.minBy { abs(px(it) - e.x) }
            from = here
            moved = false
        }
        LinesDragEvent.Phase.MOVE -> {
            val x = held ?: return
            if ((here - from).length() > 5 && x in message) {
                moved = true
                message[x] = ((H - 60 - e.y) / 38).coerceIn(0.0, 10.0)
                lost -= x
                draw()
            }
        }
        LinesDragEvent.Phase.END -> {
            val x = held ?: return
            if (!moved) if (x in lost) lost -= x else lost += x
            draw()
        }
    }
}
draw()
