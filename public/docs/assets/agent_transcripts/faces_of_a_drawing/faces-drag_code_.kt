val points =
    (10 { i ->
            val a = 2 * PI * i * 3 / 10
            val r = if (i % 2 == 0) 170 else 95
            vec(300 + r * cos(a), 215 + r * sin(a))
        })
        .toMutableList()
val tracker = FaceTracker()

fun draw() {
    val knot = hobbySplineFrom(points, closed = true).apply { color = vec(0.98, 0.93, 0.80, 1.0) }
    val drawing = knot.arrangement()
    val ids = tracker.follow(drawing)
    // a hue for each face's lasting number
    val panes =
        drawing.faces.map { face ->
            face.outline.apply {
                filled = true
                stroked = false
                val hue = 2 * PI * ids[face.index] * 0.381966
                color = vec(0.42 + 0.3 * cos(hue), 0.40 + 0.3 * cos(hue - 2.1), 0.45 + 0.3 * cos(hue + 2.1), 1.0)
            }
        }
    val dots = points.map { p ->
        FLine().circle(p.x, p.y, 5.0).apply {
            filled = true
            color = vec(0.85, 0.25, 0.2, 1.0)
        }
    }
    lines(
        panes + drawing.weave(gap = 4.0, width = 8.0).lines + dots,
        w = 640.0,
        h = 460.0,
        framing = LinesFraming.Fixed(0.0, 0.0, 600.0, 430.0),
        handles = points.mapIndexed { i, p -> LinesHandle.xy("$i", p.x.toDouble(), p.y.toDouble(), radius = 14.0) },
        onDrag = { e ->
            e.handle?.let {
                points[it.toInt()] = vec(e.x, e.y)
                draw()
            }
        },
    )
}

draw()
