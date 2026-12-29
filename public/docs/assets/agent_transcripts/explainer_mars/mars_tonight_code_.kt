import afield.simulation.orbits.*
import java.time.*
import java.time.format.*

// Where Mars is now. The place is Tycho's island, Hven, until you move it.
var north = 55.9
var east = 12.7
var hours = 0.0
// It moves its own slider until you take hold of it, or untick play.
var playing = true
var moving = false
var ready = false

val now = Frames.julianOf(Instant.now())
fun look(v: Xyz, t: Double) = Observer(north, east).look(Frames.temeToEcef(Ecliptic.toEquator(v, t) * Sun.AU_KM, t))
fun sunHeight(t: Double) = look(Ecliptic.sunFromEarth(t), t).elevationDeg

// In the next day, the moment Mars stands highest in a dark sky. In a summer without darkness, the highest of all.
fun best() = 289 {
    now + it / 288.0
}
    .let { all -> all.filter { sunHeight(it) < -8 }.ifEmpty { all } }
    .maxBy { look(Planet.MARS.fromEarth(it), it).elevationDeg }
var highest = best()

controlGroup {
    slider("latitude", -65.0, 65.0, initialValue = north) {
        north = it
        highest = best()
    }
    slider("longitude", -180.0, 180.0, initialValue = east) {
        east = it
        highest = best()
    }
    slider("hours", -8.0, 8.0, initialValue = 0.0) {
        hours = it
        if (ready && !moving) setControl("play", false)
    }
    checkbox("play", playing) { playing = it }
}
displayOpen("controls")
// Setting up a slider calls it once. Only what you do from here on counts.
ready = true

val W = 860.0
val H = 560.0
val dome = Rect(0.0, 0.0, W, 320.0)
val ahead = Rect(0.0, 330.0, W, 230.0)
val clock = DateTimeFormatter.ofPattern("d MMMM, HH:mm")

// The next time it stops and turns back, and the loop it makes there.
val loop = Planet.MARS.retrogrades(now - 90, now + 900).first { it.end > now }
val opposite = Planet.MARS.oppositions(loop.start - 5, loop.end + 5).first()
fun day(t: Double) = Frames.calendarDate(t).let { "${it.day} ${it.monthName}" }

val map = SkyWindow(
    ahead,
    Planet.MARS.fromEarth(opposite).longitudeDeg,
    Planet.MARS.fromEarth(opposite).latitudeDeg - 1.0,
    62.0,
)
val track = 131 { min(now, loop.start - 40) + 2 * it }
val months = track.map { it to map.at(Planet.MARS.fromEarth(it)) }
val dated =
    [loop.start to "stops", opposite to "opposite the Sun", loop.end to "goes on"].map { (t, what) ->
        Triple(map.at(Planet.MARS.fromEarth(t)), "${day(t)}: $what", t)
    }

val began = AnimationClock.nowSeconds()
loop {
    val s = AnimationClock.nowSeconds() - began
    if (playing) {
        moving = true
        setControl("hours", 3.5 * sin(2 * PI * s / 30) - 1)
        moving = false
    }
    val t = highest + hours / 24
    val mars = look(Planet.MARS.fromEarth(t), t)
    val facing = look(Planet.MARS.fromEarth(highest), highest).azimuthDeg
    val degree = 4.8
    // Height is drawn evenly, and the ground is at the bottom.
    fun at(l: LookAngles) = vec(
        W / 2 + Truth.apart(l.azimuthDeg, facing) * degree * cos(Math.toRadians(min(l.elevationDeg, 60.0) * 0.6)),
        282 - l.elevationDeg * 4.0,
    )
    fun up(p: Vec2) = p.x > 4 && p.x < W - 4 && p.y > 4 && p.y < 280
    val dark = ((-4 - sunHeight(t)) / 10).coerceIn(0.0, 1.0)
    val drawn: MutableList<FLine> =
        [Pen.panel(dome, vec(0.03 + 0.25 * (1 - dark), 0.035 + 0.38 * (1 - dark), 0.085 + 0.55 * (1 - dark), 1.0))]
    for (star in Star.bright) {
        if (star.magnitude > 4.0) break
        val l = look(star.direction(t), t)
        val p = at(l)
        if (l.elevationDeg < 0 || !up(p)) continue
        drawn += Pen.dot(p, 0.7 + 0.6 * (4.4 - star.magnitude).coerceIn(0.0, 5.0), Pen.faded(Pen.white, 0.85 * dark))
        if (star.name != "" && p.x < W - 100 && p.y > 40)
            drawn += Pen.words(star.name, p.x + 8.0, p.y + 5.0, 14.0, Pen.faded(Pen.white, 0.5 * dark))
    }
    if (mars.elevationDeg > 0 && up(at(mars))) {
        val p = at(mars)
        val right = p.x < W - 80
        drawn += Pen.lamp(p, 6.5, Pen.mars)
        drawn +=
            Pen.words(
                "Mars",
                p.x + (if (right) 14.0 else -14.0),
                p.y + 6.0,
                17.0,
                Pen.mars,
                if (right) "start" else "end",
            )
    }
    drawn += Pen.panel(Rect(0.0, 282.0, W, 38.0), vec(0.02, 0.03, 0.035, 1.0))
    val points = [
        "north" to 0,
        "north-east" to 45,
        "east" to 90,
        "south-east" to 135,
        "south" to 180,
        "south-west" to 225,
        "west" to 270,
        "north-west" to 315,
    ]
    for ((name, azimuth) in points) {
        val x = W / 2 + Truth.apart(azimuth.toDouble(), facing) * degree
        if (x > 60 && x < W - 60) drawn += Pen.words(name, x, 306.0, 16.0, Pen.faded(Pen.white, 0.75), "middle")
    }
    // The time by the Sun at that place, which is within an hour or so of the clock on the wall.
    val local = Frames.instantOf(t + east / 360).atZone(ZoneOffset.UTC).format(clock)
    drawn += Pen.words("$local, by the Sun", 14.0, 26.0, 17.0)
    drawn +=
        Pen.words(
            if (mars.elevationDeg > 0) "${mars.elevationDeg.f0}° up" else "Mars has set, or not risen",
            W - 14,
            26.0,
            17.0,
            Pen.mars,
            "end",
        )

    drawn += Pen.panel(ahead)
    drawn += map.stars(now)
    for (run in map.runs(months.map { it.second })) drawn += Pen.path(run, Pen.faded(Pen.mars, 0.45), 1.8)
    for ((p, words, _) in dated) {
        drawn += Pen.ring(p, 4.5, Pen.white, 1.4)
        val beside = if (words.contains("goes")) 24 else if (words.contains("Sun")) -28 else -14
        drawn += Pen.words(words, p.x.d, p.y.d + beside, 15.0, Pen.white, "middle")
    }
    // A light runs along the path, a month in two seconds.
    val runner = now + (s * 15).mod(loop.end + 30 - now)
    val here = map.at(Planet.MARS.fromEarth(runner))
    if (map.holds(here)) drawn += Pen.lamp(here, 5.0, Pen.mars)
    val today = map.at(Planet.MARS.fromEarth(now))
    drawn += Pen.ring(today, 9.0, Pen.mars, 1.6)
    drawn += Pen.words("now", today.x.d, today.y.d + 28, 15.0, Pen.mars, "middle")
    drawn += Pen.words("the months ahead: ${Frames.calendarDate(runner)}", 14.0, ahead.y + 24, 17.0)
    val distance = Planet.MARS.fromEarth(now).length
    drawn +=
        Pen.words(
            "tonight it is ${(distance * Sun.AU_KM / 1e6).f0} million km away",
            W - 14,
            ahead.y + ahead.h - 12,
            16.0,
            Pen.faded(Pen.white, 0.75),
            "end",
        )
    lines(drawn, channel = "tonight", w = W, h = H, framing = LinesFraming.fixed(0.0, 0.0, W, H), sizePanel = true)
    delay(16)
}
