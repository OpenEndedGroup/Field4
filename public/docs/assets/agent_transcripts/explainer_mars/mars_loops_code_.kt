import afield.simulation.orbits.*

// Five times that Mars turned back, each on its own patch of sky. All five run together, 80 days before opposition to
// 80 after.
val loops = Planet.MARS.retrogrades(Frames.julianDate(2018, 1, 1), Frames.julianDate(2027, 6, 1))
val middles = Planet.MARS.oppositions(Frames.julianDate(2018, 1, 1), Frames.julianDate(2027, 6, 1))

val W = 860.0
val H = 470.0
val wide = 280.0
val tall = 226.0
fun patch(i: Int) = Rect((i % 3) * (wide + 10), (i / 3) * (tall + 18), wide, tall)

val still =
    loops.indices.map { i ->
        val r = patch(i)
        val ends = [loops[i].start, loops[i].end].map { Planet.MARS.fromEarth(it) }
        val sky =
            SkyWindow(r, Planet.MARS.fromEarth(middles[i]).longitudeDeg, ends.map { it.latitudeDeg }.average(), 27.0)
        val whole = 161 { sky.at(Planet.MARS.fromEarth(middles[i] - 80 + it)) }
        // The two nights it stands still, and the width between them.
        val stops = ends.map { Pen.ring(sky.at(it), 5.0, Pen.white, 1.4) }
        val year = Frames.calendarDate(middles[i]).year
        Triple(
            sky,
            whole,
            Pen.together(
                [Pen.panel(r)],
                sky.stars(middles[i]),
                sky.runs(whole).map { Pen.path(it, Pen.faded(Pen.mars, 0.3), 1.5) },
                stops,
                [
                    Pen.words("$year", r.x + 12, r.y + 24, 18.0),
                    Pen.words("${loops[i].widthDeg.f1}° back", r.x + r.w - 12, r.y + 24, 16.0, Pen.mars, "end"),
                ],
            ),
        )
    }

// The sixth patch is the view from above: the Sun, the Earth's path, and Mars's, with a line for each of the five
// nights.
val above = patch(5)
fun fromAbove(v: Xyz) = vec(above.x + above.w / 2 + 62 * v.x, above.y + above.h / 2 - 62 * v.y)
fun round(planet: Planet, days: Double) = 121 { fromAbove(planet.position(middles[0] + days * it / 120)) }
val orbits = Pen.together(
    [
        Pen.panel(above),
        Pen.path(round(Planet.EARTH, 365.26), Pen.faded(Pen.earth, 0.6), 1.5),
        Pen.path(round(Planet.MARS, 686.98), Pen.faded(Pen.mars, 0.6), 1.5),
    ],
    Pen.lamp(fromAbove(Xyz(0.0, 0.0, 0.0)), 4.0, Pen.sun),
    middles.flatMap { t ->
        val e = fromAbove(Planet.EARTH.position(t))
        val m = fromAbove(Planet.MARS.position(t))
        val out = (m - fromAbove(Xyz(0.0, 0.0, 0.0))).normalize() * 13.0
        listOf(
            Pen.path([e, m], Pen.faded(Pen.white, 0.7), 1.3),
            Pen.dot(e, 2.6, Pen.earth),
            Pen.dot(m, 3.2, Pen.mars),
            Pen.words(
                "${Frames.calendarDate(t).year}".takeLast(2),
                m.x + out.x.d,
                m.y + out.y.d + 5,
                14.0,
                Pen.white,
                "middle",
            ),
        )
    },
)

val began = AnimationClock.nowSeconds()
loop {
    // Eight seconds across, and two more to look at it.
    val day = min(160.0, 20 * (AnimationClock.nowSeconds() - began).mod(10.0))
    val moving = still.flatMap { (sky, whole, _) ->
        val done = whole.take(day.toInt() + 1)
        sky.runs(done).flatMap { Pen.trail(it, Pen.mars, 3.0) } +
            (if (sky.holds(done.last())) Pen.lamp(done.last(), 5.5, Pen.mars) else emptyList())
    }
    lines(
        still.flatMap { it.third } + orbits + moving,
        channel = "loops",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
    )
    delay(16)
}
