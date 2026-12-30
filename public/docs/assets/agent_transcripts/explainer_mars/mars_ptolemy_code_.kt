import afield.simulation.orbits.*

// Ptolemy's machine for Mars. The lengths are his, from the Almagest: the big wheel's radius is 60.
var small = 39.5
var off = 6.0
var second = true

// The angles p are where each wheel stood on 1 January 1580, how far it turns in a day, and which way the centre is
// off.
class Pose(p: DoubleArray, day: Double) {
    val centre = Truth.toward(p[4], off)
    // The big wheel turns evenly as seen from here, not from its own centre.
    val even = if (second) centre * 2.0 else centre
    val arm = Truth.meets(even, p[0] + p[1] * day, centre, 60.0)
    val mars = arm + Truth.toward(p[2] + p[3] * day, small)
}

var angles: DoubleArray = [252.6, 0.524, 295.7, 0.9855, 150.5]
var misses = listOf<Double>()

// After every change, set the wheels as well as they can be set.
fun build() {
    angles = Truth.fit(angles) { p, day -> Pose(p, day).mars }
    misses = Truth.misses { Pose(angles, it).mars }
}

controlGroup {
    slider("off centre", 0.0, 12.0, step = 0.1, initialValue = off) {
        off = it
        build()
    }
    slider("small wheel", 25.0, 50.0, step = 0.1, initialValue = small) {
        small = it
        build()
    }
    checkbox("even about a second point", second) {
        second = it
        build()
    }
}
displayOpen("controls")
build()

val size = 1.72
fun page(v: Vec2) = vec(213.0 + size * v.x, 200.0 - size * v.y)

loop {
    val day = Clock.day
    val now = Pose(angles, day)
    val seen = 150 { Pose(angles, day - 600 + 4 * it).mars }.map { page(it) }
    val space = Pen.together(
        [
            Pen.panel(Desk.space),
            Pen.ring(page(now.centre), 60 * size, Pen.faded(Pen.white, 0.35)),
            Pen.ring(page(now.arm), small * size, Pen.faded(Pen.white, 0.35)),
        ],
        Pen.trail(seen, Pen.model, 2.0),
        [
            Pen.path([page(now.even), page(now.arm), page(now.mars)], Pen.faded(Pen.white, 0.55), 1.5),
            Pen.path([page(vec(0, 0)), page(now.mars)], Pen.faded(Pen.model, 0.8), 1.2),
            Pen.dot(page(now.centre), 2.5, Pen.white),
            Pen.ring(page(now.even), 4.0, Pen.white, 1.2),
            Pen.dot(page(now.arm), 3.0, Pen.white),
        ],
        Pen.lamp(page(vec(0, 0)), 6.0, Pen.earth),
        Pen.lamp(page(now.mars), 5.0, Pen.model),
        [
            Pen.words("Earth", page(vec(0, 0)).x - 10.0, page(vec(0, 0)).y + 22.0, 15.0, Pen.earth, "end"),
            Pen.words("Ptolemy's wheels", 14.0, 386.0, 16.0, Pen.faded(Pen.white, 0.7)),
        ],
    )
    lines(
        space + Desk.sky(day) { Pose(angles, it).mars } + Desk.strip(misses, day),
        channel = "machine",
        w = Desk.W,
        h = Desk.H,
        framing = LinesFraming.fixed(0.0, 0.0, Desk.W, Desk.H),
        sizePanel = true,
        onDrag = Desk::drag,
    )
    delay(16)
}
