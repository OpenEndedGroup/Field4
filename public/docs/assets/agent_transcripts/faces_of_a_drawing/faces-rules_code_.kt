// one line with loops that turn both ways
val scribble = hobbySplineFrom(
    [
        vec(150.0, 85.0),
        vec(85.0, 25.0),
        vec(20.0, 85.0),
        vec(80.0, 145.0),
        vec(130.0, 90.0),
        vec(85.0, 50.0),
        vec(45.0, 85.0),
        vec(85.0, 118.0),
        vec(160.0, 75.0),
        vec(225.0, 25.0),
        vec(285.0, 85.0),
        vec(225.0, 145.0),
        vec(180.0, 90.0),
        vec(225.0, 55.0),
        vec(255.0, 85.0),
        vec(225.0, 115.0),
    ],
    closed = true,
)
val drawing = scribble.arrangement()

val rules: Map<String, (Int) -> Boolean> = mapOf(
    "non-zero" to { it != 0 },
    "even-odd" to { it % 2 != 0 },
    "positive" to { it > 0 },
    "negative" to { it < 0 },
)

val out: MutableList<FLine> = []
rules.entries.forEachIndexed { i, (name, inside) ->
    val at = vec(320.0 * (i % 2), 185.0 * (i / 2))
    // the faces the rule picks, joined into one outline
    out +=
        (drawing.region { inside(it.winding[0]) } + at).apply {
            filled = true
            stroked = false
            color = vec(0.35, 0.68, 0.92, 0.8)
        }
    out +=
        (scribble + at).apply {
            thickness = 1.5
            color = vec(1.0, 1.0, 1.0, 0.9)
            caption = LineCaption(
                name,
                at.x + 152.0,
                at.y + 168.0,
                size = 15.0,
                color = vec(1.0, 1.0, 1.0, 1.0),
                anchor = "middle",
            )
        }
    for (face in drawing.faces) {
        val p = face.inside + at
        out +=
            FLine().circle(p.x, p.y, 0.1).apply {
                stroked = false
                caption = LineCaption(
                    "${face.winding[0]}",
                    p.x.toDouble(),
                    p.y.toDouble(),
                    size = 15.0,
                    color = vec(1.0, 0.95, 0.7, 1.0),
                    anchor = "middle",
                    baseline = "middle",
                )
            }
    }
}
lines(out, w = 720.0, h = 460.0, framing = LinesFraming.Fixed(0.0, 0.0, 625.0, 390.0))
