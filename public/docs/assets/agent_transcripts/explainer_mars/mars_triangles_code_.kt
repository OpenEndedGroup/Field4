import afield.simulation.orbits.*

/*
Four nights on which Mars was back at the same place in its orbit, from Kepler's Astronomia nova, chapter 26. Each has
three directions, in degrees. Mars from the Earth is Tycho's reading, which Kepler moved to the moment of the return.
The Sun from the Earth is Tycho's calculation, and Mars from the Sun is Kepler's, from his earlier theory of Mars.
*/
class Night(val julian: Double, val mars: Double, val sun: Double, val fromSun: Double)

fun degrees(sign: Int, degree: Number, minutes: Number) = 30 * sign + degree.toDouble() + minutes.toDouble() / 60
fun evening(year: Int, month: Int, day: Int, hour: Number) =
    Frames.oldStyle(year, month, day) + (12 + hour.toDouble()) / 24

val tycho = [
    Night(evening(1590, 3, 4, 7.17), degrees(0, 24, 20), degrees(11, 24, 0.4), degrees(1, 14, 15.1)),
    Night(evening(1592, 1, 20, 6.75), degrees(0, 9, 24), degrees(10, 10, 17.1), degrees(1, 14, 16.7)),
    Night(evening(1593, 12, 7, 6.25), degrees(0, 3, 4.5), degrees(8, 25, 53.4), degrees(1, 14, 18.3)),
    Night(evening(1595, 10, 25, 5.75), degrees(1, 19, 42), degrees(7, 11, 41.6), degrees(1, 14, 19.9)),
]

// The same thing with calculated directions, for seventeen returns of Mars.
val epoch = tycho[0].julian
fun ofDay(v: Xyz) = Ecliptic.ofDate(v, epoch)
val calculated = 17 { k ->
    val t = epoch + k * 686.98
    Night(
        t,
        ofDay(Planet.MARS.fromEarth(t)).longitudeDeg,
        ofDay(Ecliptic.sunFromEarth(t)).longitudeDeg,
        ofDay(Planet.MARS.position(epoch)).longitudeDeg,
    )
}

// A triangle with all its angles known. Call the side from the Sun to Mars 1, and the law of sines gives the Earth's.
fun Night.earth(): Vec2 {
    val atMars = Math.toRadians(fromSun - mars)
    val atEarth = Math.toRadians(mars - sun)
    return Truth.toward(sun + 180, abs(sin(atMars) / sin(atEarth)))
}

// The circle that passes as near as it can to all the points: its centre and its radius.
fun circle(points: List<Vec2>): Pair<Vec2, Double> {
    val best =
        leastSquares([0.0, 0.0, 0.67]) { p -> points.map { (it - vec(p[0], p[1])).length().d - p[2] }.toDoubleArray() }
            .x
    return vec(best[0], best[1]) to best[2]
}

var nights = tycho
// The equinox slides 1.6 minutes of arc between returns, and Kepler's directions slide with it. This takes that back
// out.
fun Night.settled() =
    if (nights === tycho) (fromSun - tycho[0].fromSun).let { Night(julian, mars - it, sun - it, fromSun - it) }
    else this
var began = AnimationClock.nowSeconds()

controlGroup {
    checkbox("seventeen returns, calculated", false) {
        nights = if (it) calculated else tycho
        began = AnimationClock.nowSeconds()
    }
}
displayOpen("controls")

val W = 860.0
val H = 560.0
val size = 225.0
fun page(v: Vec2) = vec(300 + size * v.x, 272 - size * v.y)
val origin = vec(0.0, 0.0)

// Where a planet really is, on the same page: Mars's distance on the first night is 1.
val unit = 1 / Planet.MARS.position(epoch).length
fun really(planet: Planet, julian: Double) = (ofDay(planet.position(julian)) * unit).let { vec(it.x, it.y) }
val earthPath = 121 { really(Planet.EARTH, epoch + 3.05 * it) }
val marsPath = 121 { really(Planet.MARS, epoch + 5.73 * it) }

loop {
    val t = AnimationClock.nowSeconds() - began
    val list = nights.map { it.settled() }
    // For each night the planets go round until Mars is back, and then the lines are drawn. With many nights, only the
    // lines.
    val many = list.size > 4
    val each = if (many) 0.6 else 3.6
    val trip = if (many) 0.0 else 0.65
    val turn = t / each + trip
    val shown = turn.toInt().coerceAtMost(list.size)
    val points = list.map { it.earth() }
    val mars = Truth.toward(list[0].fromSun)
    val drawn: MutableList<FLine> = [
        Pen.panel(Rect(0.0, 0.0, W, H)),
        Pen.path(marsPath.map { page(it) }, Pen.faded(Pen.mars, 0.3), 1.2),
        Pen.path([origin, mars].map { page(it) }, Pen.faded(Pen.white, 0.6), 1.5),
    ]

    for (k in 0 until min(shown + 1, list.size)) {
        val grown = ((turn - k - trip) / (1 - trip) * 1.3).coerceIn(0.0, 1.0)
        val e = points[k]
        val strength = if (k == shown) 1.0 else 0.35
        // Both lines of sight, drawn until they meet.
        if (grown > 0) {
            drawn += Pen.path([page(mars), page(mars + (e - mars) * grown)], Pen.faded(Pen.mars, strength), 1.6)
            drawn += Pen.path([page(origin), page(e * grown)], Pen.faded(Pen.sun, strength), 1.6)
        }
        if (grown >= 1) {
            drawn += Pen.lamp(page(e), 5.0, Pen.earth)
            if (!many) {
                val out = page(e + e * (26 / size / e.length()))
                val day = Frames.calendarDate(list[k].julian, oldStyle = true)
                drawn +=
                    Pen.words(
                        "$day",
                        out.x.d + (if (e.x < 0) -4 else 4),
                        out.y.d + 5,
                        16.0,
                        Pen.white,
                        if (e.x < -0.2) "end" else if (e.x > 0.2) "start" else "middle",
                    )
            }
        }
    }
    if (!many) {
        // The planets on their way, 687 days for each night, and on again after the last.
        val whole = turn.toInt()
        val now = epoch + 686.98 * max(0.0, whole - 1 + min(1.0, (turn - whole) / trip))
        drawn += Pen.trail(24 { page(really(Planet.MARS, now - 92 + 4 * it)) }, Pen.mars, 2.0)
        drawn += Pen.trail(24 { page(really(Planet.EARTH, now - 92 + 4 * it)) }, Pen.earth, 2.0)
        drawn += Pen.dot(page(really(Planet.EARTH, now)), 4.0, Pen.earth)
        drawn += Pen.dot(page(really(Planet.MARS, now)), 4.0, Pen.mars)
        drawn += Pen.words("${Frames.calendarDate(now, oldStyle = true)}", W - 16, 30.0, 17.0, Pen.white, "end")
    }
    if (shown == list.size) {
        val (centre, radius) = circle(points)
        val far = points.zip(list) { p, n -> (p - really(Planet.EARTH, n.julian)).length().d / radius }
        drawn += Pen.ring(page(centre), radius * size, Pen.earth, 2.0)
        drawn += Pen.path(earthPath.map { page(it) }, Pen.faded(Pen.white, 0.55), 1.0)
        drawn += Pen.dot(page(centre), 3.0, Pen.earth)
        val offBy = centre.length().d / radius
        drawn +=
            Pen.words(
                "centre of the blue circle: ${(100 * offBy).f1}% of its radius from the Sun",
                W - 16,
                H - 42,
                17.0,
                Pen.earth,
                "end",
            )
        drawn +=
            Pen.words(
                "really 1.7%; the points are within ${(100 * far.max()).f1}% of the Earth's true places",
                W - 16,
                H - 18,
                17.0,
                Pen.faded(Pen.white, 0.75),
                "end",
            )
    }
    drawn += Pen.lamp(page(origin), 8.0, Pen.sun) + Pen.lamp(page(mars), 6.0, Pen.mars)
    drawn += Pen.words("Mars, every 687 days", page(mars).x + 16.0, page(mars).y + 6.0, 17.0, Pen.mars)
    lines(drawn, channel = "triangles", w = W, h = H, framing = LinesFraming.fixed(0.0, 0.0, W, H), sizePanel = true)
    delay(16)
}
