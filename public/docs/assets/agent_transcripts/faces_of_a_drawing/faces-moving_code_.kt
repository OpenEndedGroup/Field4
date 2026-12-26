val glass = [
    vec(0.80, 0.12, 0.16, 1.0),
    vec(0.10, 0.27, 0.62, 1.0),
    vec(0.95, 0.70, 0.18, 1.0),
    vec(0.09, 0.50, 0.42, 1.0),
    vec(0.45, 0.18, 0.52, 1.0),
    vec(0.93, 0.90, 0.80, 1.0),
]

// eleven points on a star, each going round its own small circle
val random = java.util.Random(4)
val phases = 11 { random.nextDouble(2 * PI) }
fun tangle(t: Double) = cubicSplineFrom(
    11 { i ->
        val a = 2 * PI * i * 4 / 11
        vec(240 * cos(a) + 55 * cos(t + phases[i]), 170 * sin(a) + 55 * sin(t + phases[i]))
    },
    closed = true,
)

val tracker = FaceTracker()
loop {
    val line = tangle(AnimationClock.nowSeconds() * 0.6).apply {
        thickness = 4.0
        color = vec(0.05, 0.05, 0.07, 1.0)
    }
    val drawing = line.arrangement()
    tracker.follow(drawing)
    val colour = tracker.colours(glass.size)
    val panes =
        drawing.faces.map { face ->
            face.outline.apply {
                filled = true
                stroked = false
                color = glass[colour[face.index]]
            }
        }
    lines(panes + line, w = 660.0, h = 500.0, framing = LinesFraming.Fixed(-330.0, -250.0, 660.0, 500.0))
}
