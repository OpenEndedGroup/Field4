import afield.geometry.path.planning.*

// A 10 x 10 room with three walls; the car is 0.3 wide, so walls are grown by that.
fun wall(x0: Double, y0: Double, x1: Double, y1: Double) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
}
val walls = [wall(2.5, 0.0, 3.1, 6.5), wall(5.2, 3.5, 5.8, 10.0), wall(7.6, 0.0, 8.2, 6.0)]
val world = FlatWorld(walls, 0.0, 0.0, 10.0, 10.0, clearance = 0.3)

val start = CarState(1.0, 1.0, PI / 2, 0.5)
val goal = CarState(9.2, 9.0, PI / 2, 0.5)
val plan = planFlat(start, goal, world, r = 3, rho = 1.0, seed = 3L, iterations = 2500, maxEdge = 2.5)
println(
    "found " +
        plan.found +
        " after " +
        plan.iterations +
        " samples, " +
        plan.tree.size +
        " tree edges, " +
        plan.path.size +
        " legs, " +
        plan.duration.f1 +
        " s, cost " +
        plan.cost.f1,
)

// planning units -> drawing units, with y up
fun view(f: FLine) = f * vec(50.0, -50.0, 1.0)

fun car(s: CarState) = fline {
    val corners = [[-0.24, -0.12], [0.24, -0.12], [0.34, 0.0], [0.24, 0.12], [-0.24, 0.12]]
    corners.forEachIndexed { i, (u, v) ->
        val px = s.x + u * cos(s.heading) - v * sin(s.heading)
        val py = s.y + u * sin(s.heading) + v * cos(s.heading)
        if (i == 0) moveTo(px, py) else lineTo(px, py)
    }
    close()
    color = vec(1.0, 0.75, 0.3, 1.0)
    thickness = 1.5
}

val room = view(wall(0.0, 0.0, 10.0, 10.0)).apply { color = vec(0.5, 0.5, 0.5, 1.0) }
val solid = walls.map {
    view(it).apply {
        filled = true
        stroked = false
        color = vec(0.55, 0.55, 0.6, 0.8)
    }
}
val tree = view(plan.treeFLine()).apply {
    color = vec(0.5, 0.7, 1.0, 0.4)
    thickness = 0.75
}
val path = view(plan.toFLine()).apply {
    color = vec(0.45, 0.85, 1.0, 1.0)
    thickness = 2.5
}
val cars = (0..24).map { view(car(plan.stateAt(plan.duration * it / 24))) }

lines(room, *solid.toTypedArray(), tree, path, *cars.toTypedArray(), w = 560.0, h = 560.0, fitToSize = true)
