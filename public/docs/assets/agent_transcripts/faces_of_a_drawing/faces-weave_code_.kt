var gap = 3.0
var width = 13.0
controlGroup("weave") {
    slider("gap", min = 0.0, max = 12.0, step = 0.5, initialValue = 3.0) { gap = it }
    slider("width", min = 2.0, max = 24.0, step = 0.5, initialValue = 13.0) { width = it }
}

// a line that goes round `turns` times while it swings in and out `lobes` times
fun knot(turns: Int, lobes: Int, swing: Double, tint: Vec4) = hobbySplineFrom(
    (24 * lobes) { i ->
        val t = 2 * PI * i / (24 * lobes)
        val r = 100 * (1 + swing * cos(lobes * t))
        vec(r * cos(turns * t), r * sin(turns * t))
    },
    closed = true,
).apply { color = tint }

val gold = vec(0.93, 0.74, 0.33, 1.0)
val sea = vec(0.36, 0.70, 0.66, 1.0)
val clay = vec(0.86, 0.42, 0.32, 1.0)
val knots = [
    [knot(2, 3, 0.5, clay)],
    [knot(3, 8, 0.38, sea)],
    [knot(2, 5, 0.42, gold), knot(2, 5, 0.42, sea).rot(PI / 5, vec(0.0, 0.0))],
]

loop {
    lines(
        knots.flatMapIndexed { i, knot -> knot.arrangement().weave(gap, width).lines + vec(325.0 * i, 0.0) },
        w = 980.0,
        h = 330.0,
        framing = LinesFraming.Fixed(-165.0, -165.0, 980.0, 330.0),
    )
}
