import afield.geometry.railcube.*

val layout = RailLayout.parse(RailCube.TREFOIL_47)
val metrics = layout.metrics()
var placed = layout.placed.size

fun draw() {
    three(name = "rail-trefoil", width = 760, height = 520) {
        railLayout(layout, upTo = placed)
        railCamera()
        title(layout.letters.take(placed))
        caption(if (placed == layout.placed.size) "$metrics" else "$placed of ${layout.placed.size} blocks")
    }
}

controlGroup("Rail Cube") {
    slider(
        "blocks placed",
        min = 1.0,
        max = layout.placed.size.toDouble(),
        step = 1.0,
        initialValue = placed.toDouble(),
    ) {
        placed = it.toInt()
        draw()
    }
}
draw()
println(metrics)
println("Alexander polynomial, lowest power first: ${metrics.alexander}")
