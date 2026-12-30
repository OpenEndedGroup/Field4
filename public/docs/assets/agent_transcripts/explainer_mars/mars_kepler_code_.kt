import afield.simulation.orbits.*

// Kepler's machine: two ellipses with the Sun at a focus of each, and equal areas swept in equal times.
var e = 0.093
var ellipse = true
val size = 1.5237 // Mars's path against the Earth's

// A place on a path. `mean` is an angle that grows evenly; `far` is the direction of the end farthest from the Sun.
fun place(radius: Double, e: Double, far: Double, mean: Double): Vec2 {
    if (!ellipse) return Truth.toward(far, e * radius).let { Truth.meets(it * 2.0, mean, it, radius) }
    // Kepler's equation: find the angle x for which x - e sin x is the share of the area swept so far.
    val swept = Math.toRadians(mean - far - 180)
    var x = swept
    repeat(8) { x -= (x - e * sin(x) - swept) / (1 - e * cos(x)) }
    return Truth.toward(far + 180, radius * (cos(x) - e)) + Truth.toward(far + 270, radius * sqrt(1 - e * e) * sin(x))
}

class Pose(p: DoubleArray, day: Double) {
    val mars = place(size, e, p[4], p[0] + p[1] * day)
    val earth = place(1.0, 0.0169, p[5], p[2] + p[3] * day)
}

var angles: DoubleArray = [252.7, 0.524, 115.4, 0.9856, 154.2, 281.6]
var misses = listOf<Double>()
fun build() {
    angles = Truth.fit(angles) { p, day -> Pose(p, day).let { it.mars - it.earth } }
    misses = Truth.misses { day -> Pose(angles, day).let { it.mars - it.earth } }
}

controlGroup {
    slider("off centre", 0.0, 0.2, step = 0.001, initialValue = e) {
        e = it
        build()
    }
    checkbox("ellipses, equal areas", ellipse) {
        ellipse = it
        build()
    }
}
displayOpen("controls")
build()

val scale = 106.0
fun page(v: Vec2) = vec(213.0 + scale * v.x, 200.0 - scale * v.y)
val origin = vec(0.0, 0.0)

loop {
    val day = Clock.day
    val now = Pose(angles, day)
    // Twelve slices of Mars's path, each swept in the same time. They all have the same area.
    val slices =
        (0 until 12 step 2).map { k ->
            val rim = 21 { place(size, e, angles[4], angles[4] + 30 * k + 1.5 * it) }
            Pen.path((rim + origin + rim.first()).map { page(it) }, vec(1.0, 1.0, 1.0, 0.07)).apply {
                filled = true
                stroked = false
            }
        }
    val before = 100 { Pose(angles, day - 396 + 4 * it) }
    val space = Pen.together(
        [Pen.panel(Desk.space)],
        slices,
        [
            Pen.path(121 { page(place(size, e, angles[4], 3.0 * it)) }, Pen.faded(Pen.white, 0.35), 1.4),
            Pen.path(121 { page(place(1.0, 0.0169, angles[5], 3.0 * it)) }, Pen.faded(Pen.white, 0.35), 1.4),
            Pen.path([page(now.earth), page(now.mars)], Pen.faded(Pen.model, 0.8), 1.2),
        ],
        Pen.trail(before.map { page(it.mars) }, Pen.model, 2.0),
        Pen.trail(before.takeLast(50).map { page(it.earth) }, Pen.earth, 2.0),
        Pen.lamp(page(origin), 8.0, Pen.sun),
        Pen.lamp(page(now.earth), 5.5, Pen.earth),
        Pen.lamp(page(now.mars), 5.0, Pen.model),
        [
            Pen.words(
                if (ellipse) "Kepler's ellipses" else "circles instead",
                14.0,
                386.0,
                16.0,
                Pen.faded(Pen.white, 0.7),
            ),
        ],
    )
    lines(
        space + Desk.sky(day) { d -> Pose(angles, d).let { it.mars - it.earth } } + Desk.strip(misses, day),
        channel = "machine",
        w = Desk.W,
        h = Desk.H,
        framing = LinesFraming.fixed(0.0, 0.0, Desk.W, Desk.H),
        sizePanel = true,
        onDrag = Desk::drag,
    )
    delay(16)
}
