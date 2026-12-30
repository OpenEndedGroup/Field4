import afield.geometry.path.planning.*

// Walls come from rectangles and ellipses on the drawing layer (Alt+D) inside the 500 px square
// below this box's top-left corner, at 50 px per planning unit; with none drawn, these two.
fun wall(x0: Double, y0: Double, x1: Double, y1: Double) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
}
val drawn =
    notation.shapes
        .map { mark ->
            (mark.toFLine() - vec(frame.x, frame.y, 0.0)) * vec(1.0 / 50, -1.0 / 50, 1.0) + vec(0.0, 10.0, 0.0)
        }
        .filter { f -> f.nodes.all { n -> n.toOrNull == null || (n.to.x in 0f..10f && n.to.y in 0f..10f) } }
val walls = drawn.ifEmpty { [wall(3.0, 0.0, 3.6, 6.5), wall(6.4, 3.5, 7.0, 10.0)] }
val world = FlatWorld(walls, 0.0, 0.0, 10.0, 10.0, clearance = 0.3)
val start = CarState(1.0, 1.0, PI / 2, 0.5)
val goal = CarState(9.0, 9.0, PI / 2, 0.5)

// planning units -> drawing units, with y up
fun view(f: FLine) = f * vec(50.0, -50.0, 1.0)

var order = 3
var rho = 1.0

fun replan() {
    val plan = planFlat(start, goal, world, r = order, rho = rho, seed = 3L, iterations = 1500, maxEdge = 2.5)
    val solid = walls.map {
        view(it).apply {
            filled = true
            stroked = false
            color = vec(0.55, 0.55, 0.6, 0.8)
        }
    }
    val tree = view(plan.treeFLine()).apply {
        color = vec(0.5, 0.7, 1.0, 0.35)
        thickness = 0.75
    }
    val path = view(plan.toFLine()).apply {
        color = vec(0.45, 0.85, 1.0, 1.0)
        thickness = 2.5
    }
    val room = view(wall(0.0, 0.0, 10.0, 10.0)).apply { color = vec(0.5, 0.5, 0.5, 1.0) }
    lines(room, *solid.toTypedArray(), tree, path, w = 500.0, h = 500.0, fitToSize = true)
    val top = plan.path.flatMap { s -> (0..20).map { s.speed(s.duration * it / 20) } }.maxOrNull() ?: 0.0
    markdown(
        "plan",
        "**r = $order, rho = ${rho.f2}**: " +
            (if (plan.found) "${plan.path.size} legs, ${plan.duration.f1} s, top speed ${top.f2}"
            else "no path in ${plan.iterations} samples"),
    )
}

slider("r", min = 1.0, max = 4.0, step = 1.0, initialValue = 3.0, channel = "order") {
    order = it.toInt()
    replan()
}
slider("rho", min = 0.05, max = 10.0, step = 0.05, initialValue = 1.0, channel = "rho") {
    rho = it
    replan()
}
replan()
