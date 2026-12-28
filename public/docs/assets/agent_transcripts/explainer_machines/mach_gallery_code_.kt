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
