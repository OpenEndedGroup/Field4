// Partial 0 stays at the root. Partial +50 stays at its highest
// geometric frequency at every morph.
val root = 110.0
val spread = 1.04
val left = 68.0
val right = 695.0
val top = 58.0
val bottom = 370.0
val maxHz = 820.0
fun x(partial: Int): Double {
    return left + (partial + 50) * (right - left) / 100
}
fun y(hz: Double): Double {
    return bottom - hz.coerceIn(0.0, maxHz) * (bottom - top) / maxHz
}
fun segment(
    x1: Double,
    y1: Double,
    x2: Double,
    y2: Double,
    color: Vec4,
) = FLine().moveTo(x1, y1).lineTo(x2, y2).also {
    it.color = color
    it.thickness = 1.0
}
fun label(
    text: String,
    x: Double,
    y: Double,
    color: Vec4 = vec(0.72, 0.76, 0.84, 1),
    anchor: String = "start",
) = FLine().moveTo(x, y).also {
    it.color = color
    it.caption = LineCaption(
        text,
        x,
        y,
        14.0,
        color,
        anchor = anchor,
    )
}
val lines = mutableListOf<FLine>()
val grid = vec(0.40, 0.45, 0.55, 0.30)
for (hz in 0..800 step 200) {
    lines +=
        segment(
            left,
            y(hz.toDouble()),
            right,
            y(hz.toDouble()),
            grid,
        )
    lines +=
        label(
            "$hz Hz",
            left - 10,
            y(hz.toDouble()) - 5,
            anchor = "end",
        )
}
lines += segment(x(0), top, x(0), bottom, grid)
for (p in intArrayOf(-50, -25, 0, 25, 50)) {
    lines += label("$p", x(p), bottom + 12, anchor = "middle")
}
val styles = listOf(
    Triple(0.0, vec(0.25, 0.72, 1.0, 1.0), "geometric"),
    Triple(0.5, vec(0.65, 0.45, 1.0, 1.0), "halfway"),
    Triple(1.0, vec(1.0, 0.55, 0.20, 1.0), "arithmetic"),
)
for ((shape, color, name) in styles) {
    val law = FLine()
    for (p in -50..50) {
        val hz = SineLoomLaw.frequency(p, root, spread, shape)
        val point = vec(x(p), y(hz))
        if (p == -50) law.moveTo(point) else law.lineTo(point)
    }
    law.color = color
    law.thickness = 2.2
    lines += law
    val legendX =
        left +
            12 +
            styles.indexOfFirst {
                it.third == name
            } * 112
    lines += label(name, legendX, 24.0, color)
}
lines +=
    label(
        "signed partial",
        (left + right) / 2,
        bottom + 38,
        anchor = "middle",
    )
val rootNote = "Root 110 Hz; spread 1.04; "
val silenceNote = "negative arithmetic voices are silent."
showPlane(
    lines,
    title = "SineLoom: one law, three spacings",
    caption = rootNote + silenceNote,
    width = 720,
    height = 430,
    padding = 0.0,
    window = Rect(0.0, 0.0, 720.0, 430.0),
)
