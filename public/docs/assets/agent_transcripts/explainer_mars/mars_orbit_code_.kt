import afield.simulation.orbits.*

// The other way round: the Earth's path is known now, so two nights 687 days apart fix a place on Mars's.
fun flat(v: Xyz) = vec(v.x, v.y)
const val YEAR = 686.98

// Where two lines cross. They leave a and b in the directions u and v.
fun cross(a: Vec2, u: Vec2, b: Vec2, v: Vec2): Vec2 {
    val turn = u.x.d * v.y - u.y.d * v.x
    return a + u * (((b.x - a.x).d * v.y - (b.y - a.y).d * v.x) / turn)
}

val places =
    Truth.nights
        .map { it + Clock.first }
        .filter { it < Clock.first + Clock.DAYS - YEAR }
        .chunked(3)
        .map { it[0] }
        .mapNotNull { t ->
            val sights = [t, t + YEAR].map {
                flat(Planet.EARTH.position(it)) to Truth.toward(Planet.MARS.fromEarth(it).longitudeDeg)
            }
            val (one, two) = sights
            // Lines that are nearly parallel cross too vaguely to use.
            if (abs(one.second.x * two.second.y - one.second.y * two.second.x) < 0.35) null
            else cross(one.first, one.second, two.first, two.second)
        }

// Kepler's circle has its centre between the Sun and the point Mars turns evenly about. The ellipse is that circle,
// squeezed.
val aphelion = 154.23
val e = 0.0930
val a = 1.5237
val centre = Truth.toward(aphelion, a * e)
fun inward(p: Vec2) = a - (p - centre).length().d
fun ellipse(turn: Double) =
    Truth.toward(aphelion, a * cos(turn)) + Truth.toward(aphelion + 90, a * sqrt(1 - e * e) * sin(turn)) + centre

// Mars's direction from the Sun for each path, set going as well as it can be, against the real direction.
val truly = Truth.nights.map { Planet.MARS.position(Clock.first + it).longitudeDeg }
fun onCircle(p: DoubleArray, day: Double) =
    Truth.toward(p[2], p[3]).let { Truth.meets(it * 2.0, p[0] + p[1] * day, it, 1.0) }
fun onEllipse(p: DoubleArray, day: Double): Vec2 {
    // Equal areas in equal times, by way of Kepler's equation: m = x - e sin x.
    val m = Math.toRadians(p[0] + p[1] * day - p[2] - 180)
    var x = m
    repeat(6) { x -= (x - p[3] * sin(x) - m) / (1 - p[3] * cos(x)) }
    return Truth.toward(p[2] + 180, cos(x) - p[3]) + Truth.toward(p[2] + 270, sqrt(1 - p[3] * p[3]) * sin(x))
}
fun best(path: (DoubleArray, Double) -> Vec2): List<Double> {
    fun misses(p: DoubleArray) =
        Truth.nights.indices.map { 60 * Truth.apart(Truth.angle(path(p, Truth.nights[it])), truly[it]) }
    return misses(
        leastSquares([252.7, 0.524, 154.0, 0.093], LeastSquaresOptions(finiteDifferenceStep = 1e-6)) {
            misses(it).toDoubleArray()
        }.x,
    )
}
val circleMisses = best(::onCircle)
val ellipseMisses = best(::onEllipse)

var times = 25.0
// It moves its own slider until you take hold of it, or untick play.
var playing = true
var moving = false
var ready = false
controlGroup {
    slider("stretch", 1.0, 25.0, step = 1.0, initialValue = 25.0) {
        times = it
        if (ready && !moving) setControl("play", false)
    }
    checkbox("play", playing) { playing = it }
}
displayOpen("controls")
// Setting up a slider calls it once. Only what you do from here on counts.
ready = true

val W = 860.0
val H = 560.0
val size = 125.0
fun spot(v: Vec2) = vec(290 + size * v.x, 210 - size * v.y)
// How far a point lies inside the circle is drawn `times` larger than it is.
fun page(p: Vec2, by: Double) = spot(centre + (p - centre).normalize() * (a - by * inward(p)))
val chart = Rect(0.0, 416.0, W, H - 416.0)
fun curve(misses: List<Double>, c: Vec4, thick: Double) =
    Pen.path(misses.mapIndexed { i, m -> vec(14 + (W - 28) * i / misses.size, 494 - 5.6 * m) }, c, thick)

val began = AnimationClock.nowSeconds()
loop {
    val t = AnimationClock.nowSeconds() - began
    if (playing) {
        moving = true
        setControl("stretch", 13 - 12 * cos(2 * PI * t / 12).let { (1.5 * it).coerceIn(-1.0, 1.0) })
        moving = false
    }
    val path = 181 { ellipse(2 * PI * it / 180) }
    // Mars runs along it, fifteen years in a minute, and a mark keeps up with it in the strip below.
    val at = (t / 60).mod(1.0) * Truth.nights.size
    val mars = Planet.MARS.position(Clock.first + at * 5).let { flat(it) }
    val x = 14 + (W - 28) * at / Truth.nights.size
    lines(
        Pen.together(
            [
                Pen.panel(Rect(0.0, 0.0, W, 408.0)),
                Pen.panel(chart),
                Pen.ring(spot(centre), a * size, Pen.faded(Pen.white, 0.6), 1.5),
            ],
            [Pen.path(path.map { page(it, times) }, Pen.model, 2.0)],
            places.map { Pen.dot(page(it, times), 2.6, Pen.mars) },
            Pen.lamp(spot(vec(0, 0)), 8.0, Pen.sun),
            Pen.trail(
                30 { page(flat(Planet.MARS.position(Clock.first + at * 5 - 145 + 5 * it)), times) },
                Pen.mars,
                2.5,
            ),
            Pen.lamp(page(mars, times), 6.0, Pen.mars),
            [
                Pen.words("a circle", 560.0, 60.0, 18.0, Pen.white),
                Pen.words("an ellipse", 560.0, 90.0, 18.0, Pen.model),
                Pen.words("Mars, from pairs of nights", 560.0, 120.0, 18.0, Pen.mars),
                Pen.words("difference drawn ×${times.f0}", 560.0, 170.0, 18.0),
                Pen.words(
                    "at its widest, ${(100 * (1 - sqrt(1 - e * e))).f2}% of the radius",
                    560.0,
                    200.0,
                    18.0,
                    Pen.faded(Pen.white, 0.7),
                ),
                Pen.path([vec(x, 446), vec(x, H - 18)], Pen.faded(Pen.white, 0.5), 1.2),
                Pen.path([vec(14, 494), vec(W - 14, 494)], Pen.faded(Pen.white, 0.3), 1.0),
                curve(circleMisses, Pen.white, 1.6),
                curve(ellipseMisses, Pen.model, 2.0),
                Pen.words(
                    "direction from the Sun: the circle is out by up to ${circleMisses.maxOf { abs(it) }.f0}′",
                    14.0,
                    436.0,
                    16.0,
                ),
                Pen.words(
                    "the ellipse by up to ${ellipseMisses.maxOf { abs(it) }.f0}′",
                    W - 14,
                    436.0,
                    16.0,
                    Pen.model,
                    "end",
                ),
                Pen.words("1580", 14.0, H - 6, 14.0, Pen.faded(Pen.white, 0.6)),
                Pen.words("1595", W - 14, H - 6, 14.0, Pen.faded(Pen.white, 0.6), "end"),
            ],
        ),
        channel = "orbit",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
    )
    delay(16)
}
