import afield.geometry.marbling.*

val bath = marbling(300, 300, paper = hexColor("#f4ead2")) {
    sprinkle(70, radius = 22, colors = [hexColor("#23153f")], seed = 1)
    sprinkle(70, radius = 22, colors = [hexColor("#d9481f")], seed = 2)
    sprinkle(80, radius = 18, colors = [hexColor("#f6c417")], seed = 3)
    thereAndBack(vec(120, 0), spacing = 48)
    comb(vec(0, 34), spacing = 14)
}
// the same bath through a smaller and smaller window, drawn afresh for each
fun near(size: Double) = Rect(158.0 - size / 2, 152.0 - size / 2, size, size)
val views = [300.0, 30.0, 3.0]
val panels = views.map { size ->
    "${(300 / size).i}×" to
        bath.lines(tolerance = size / 4000, within = near(size)).map {
            it * (300 / size) + vec(-near(size).x, -near(size).y) * (300 / size)
        }
}
showPlaneGrid(*panels.toTypedArray(), columns = 3, cellWidth = 280, cellHeight = 280, padding = 0.0)
