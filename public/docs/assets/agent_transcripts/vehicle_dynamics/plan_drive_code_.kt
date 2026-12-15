import afield.geometry.path.planning.*
import afield.simulation.vehicles.*

// An 80 x 48 m yard with two walls. The plan keeps 2.5 m from them, turns no tighter than 5 m and
// asks the tyres for at most 4 m/s² sideways.
fun wall(x0: Double, y0: Double, x1: Double, y1: Double) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
}
val walls = [wall(25.0, 0.0, 28.0, 30.0), wall(52.0, 18.0, 55.0, 48.0)]
val world = FlatWorld(walls, 0.0, 0.0, 80.0, 48.0, clearance = 2.5)
val start = CarState(5.0, 5.0, 0.0, 5.0)
val goal = CarState(72.0, 42.0, PI / 2, 5.0)
val plan = planFlat(
    start,
    goal,
    world,
    r = 3,
    rho = 300.0,
    seed = 3L,
    iterations = 6000,
    maxEdge = 16.0,
    minSpeed = 3.0,
    maxSpeed = 7.0,
    speedLimit = 9.0,
    curvatureLimit = 1.0 / 5,
    lateralAccelerationLimit = 4.0,
)
val route = plan.toFLine(64)

// The Pacejka car, and a driver that steers it along the route at the speeds the plan asks for.
val car = Car()
val follower = PathFollower(route)
val view = CarView(car, scale = 10.0, follow = false)

// metres -> the drawing's pixels, the same mapping CarView uses with follow off
fun view(f: FLine) = f * vec(10.0, -10.0, 1.0)
val yard = view(wall(0.0, 0.0, 80.0, 48.0)).apply { color = vec(0.5, 0.5, 0.5, 1.0) }
val solid = walls.map {
    view(it).apply {
        filled = true
        stroked = false
        color = vec(0.55, 0.55, 0.6, 0.85)
    }
}
val tree = view(plan.treeFLine()).apply {
    color = vec(0.5, 0.7, 1.0, 0.2)
    thickness = 0.75
}
val planned = view(route).apply {
    color = vec(1.0, 0.85, 0.3, 0.9)
    thickness = 2.0
}

var worst = 0.0
var sumSq = 0.0
var samples = 0
var doneAt = -1.0

fun restart() {
    car.place(start.x, start.y, start.heading, start.speed)
    follower.reset()
    view.clear()
    worst = 0.0
    sumSq = 0.0
    samples = 0
    doneAt = -1.0
}

fun draw() {
    lines(
        *([yard] + solid + tree + planned + view.lines()).toTypedArray(),
        channel = "yard",
        framing = LinesFraming.fixed(-10.0, -490.0, 820.0, 500.0),
    )
    val rms = if (samples > 0) sqrt(sumSq / samples) else 0.0
    display(
        "readout",
        car.speed.f1 +
            " m/s, " +
            follower.distanceAlong.f0 +
            " of " +
            follower.length.f0 +
            " m; off the plan by " +
            follower.distanceTo(car.x, car.y).f2 +
            " m, worst " +
            worst.f2 +
            " m, rms " +
            rms.f2 +
            " m",
    )
}

restart()
println("plan: " + plan.path.size + " legs, " + plan.duration.f1 + " s, " + plan.tree.size + " tree edges")

// Twice real time: the car's 1 ms steps run for two seconds of its time per second of yours.
var clock = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    var left = (now - clock).coerceIn(0.0, 0.05) * 2
    clock = now
    while (left > 1e-9 && !follower.finished) {
        follower.drive(car, car.dt)
        car.step()
        val e = follower.distanceTo(car.x, car.y)
        worst = max(worst, e)
        sumSq += e * e
        samples++
        left -= car.dt
    }
    if (follower.finished && doneAt < 0) {
        doneAt = now
        println(
            "driven in " +
                car.time.f1 +
                " s; off the plan by at most " +
                worst.f2 +
                " m, rms " +
                sqrt(sumSq / samples).f2 +
                " m",
        )
    }
    if (doneAt > 0 && now - doneAt > 3.0) restart()
    view.record()
    draw()
}
