import afield.simulation.orbits.*

// Copernicus's Mars. The lengths are his: 10,000 for its big circle, 1,460 off centre, a wheel of 500, and 6,580 for
// the Earth's path.
var off = 1460.0
var wheel = 500.0
var earthSize = 6580.0

class Pose(p: DoubleArray, day: Double) {
    val along = p[0] + p[1] * day
    val centre = Truth.toward(p[4], off)
    val arm = centre + Truth.toward(along, 10000.0)
    // The wheel turns twice for each turn of the big circle. It does the work of Ptolemy's second point.
    val mars = arm - Truth.toward(p[4] + 2 * (along - p[4]), wheel)
    val earth = Truth.toward(p[2] + p[3] * day, earthSize)
}

var angles: DoubleArray = [252.7, 0.524, 115.4, 0.9856, 149.8]
var misses = listOf<Double>()
fun build() {
    angles = Truth.fit(angles) { p, day -> Pose(p, day).let { it.mars - it.earth } }
    misses = Truth.misses { day -> Pose(angles, day).let { it.mars - it.earth } }
}

controlGroup {
    slider("off centre", 0.0, 2500.0, step = 10.0, initialValue = off) {
        off = it
        build()
    }
    slider("little wheel", 0.0, 1000.0, step = 10.0, initialValue = wheel) {
        wheel = it
        build()
    }
    slider("Earth's circle", 5000.0, 8000.0, step = 10.0, initialValue = earthSize) {
        earthSize = it
        build()
    }
}
displayOpen("controls")
build()

val size = 0.0162
fun page(v: Vec2) = vec(213.0 + size * v.x, 200.0 - size * v.y)

loop {
    val day = Clock.day
    val now = Pose(angles, day)
    val before = 100 { Pose(angles, day - 396 + 4 * it) }
    val space = Pen.together(
        [
            Pen.panel(Desk.space),
            Pen.ring(page(now.centre), 10000 * size, Pen.faded(Pen.white, 0.25)),
            Pen.ring(page(vec(0, 0)), earthSize * size, Pen.faded(Pen.white, 0.25)),
            Pen.ring(page(now.arm), max(1.0, wheel * size), Pen.white, 1.2),
            Pen.path([page(now.centre), page(now.arm), page(now.mars)], Pen.faded(Pen.white, 0.5), 1.3),
            Pen.path([page(now.earth), page(now.mars)], Pen.faded(Pen.model, 0.8), 1.2),
        ],
        Pen.trail(before.map { page(it.mars) }, Pen.model, 2.0),
        Pen.trail(before.takeLast(50).map { page(it.earth) }, Pen.earth, 2.0),
        Pen.lamp(page(vec(0, 0)), 8.0, Pen.sun),
        Pen.lamp(page(now.earth), 5.5, Pen.earth),
        Pen.lamp(page(now.mars), 5.0, Pen.model),
        [
            Pen.dot(page(now.centre), 2.5, Pen.white),
            Pen.words("Copernicus's circles", 14.0, 386.0, 16.0, Pen.faded(Pen.white, 0.7)),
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
