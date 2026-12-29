import afield.simulation.orbits.*

// Fifteen years of the real Mars, 1580 to 1595. `held` is 0 with the Earth nailed to the page, 1 with the Sun.
var held = 0.0
// It moves its own slider until you take hold of it, or untick play.
var playing = true
var moving = false
var ready = false

controlGroup {
    slider("hold the Sun", 0.0, 1.0, initialValue = 0.0) {
        held = it
        if (ready && !moving) setControl("play", false)
    }
    checkbox("play", playing) { playing = it }
}
displayOpen("controls")
// Setting up a slider calls it once. Only what you do from here on counts.
ready = true

val W = 860.0
val H = 560.0
val nights = 1370 { it * 4.0 }
fun flat(v: Xyz) = vec(v.x, v.y)
val mars = nights.map { flat(Planet.MARS.position(Clock.first + it)) }
val earth = nights.map { flat(Planet.EARTH.position(Clock.first + it)) }
val loops = Planet.MARS.retrogrades(Clock.first, Clock.first + Clock.DAYS)
val back = nights.map { n -> loops.any { Clock.first + n in it.start..it.end } }

val began = AnimationClock.nowSeconds()
loop {
    val t = AnimationClock.nowSeconds() - began
    // Draw for fourteen seconds, then let go of the Earth and take hold of the Sun, and back.
    val turn = t.mod(24.0)
    if (playing) {
        moving = true
        setControl(
            "hold the Sun",
            (0.5 - 0.5 * cos(PI * ((turn - 15) / 3).coerceIn(0.0, 1.0))) * (1 - ((turn - 23) / 1).coerceIn(0.0, 1.0)),
        )
        moving = false
    }
    val far = min(nights.size, 2 + ((if (playing) turn else t) / 14 * nights.size).toInt())
    val now = far - 1

    // The page is drawn around the Earth, around the Sun, or around a point between them.
    val scale = 98 + 44 * held
    fun page(v: Vec2, i: Int) = (v - earth[i] * (1 - held)).let { vec(300 + scale * it.x, 280 - scale * it.y) }

    val drawn = MutableList(0) { fline {} }
    drawn += Pen.panel(Rect(0.0, 0.0, 600.0, H))
    if (held > 0.02)
        drawn += Pen.path((0 until min(far, 93)).map { page(earth[it], it) }, Pen.faded(Pen.earth, held), 1.8)
    if (held < 0.98)
        drawn += Pen.path((0 until min(far, 93)).map { page(vec(0, 0), it) }, Pen.faded(Pen.sun, 0.6 * (1 - held)), 1.8)
    // Mars, in runs: brighter where it goes backwards in the sky.
    var from = 0
    for (i in 1 until far) if (i == now || back[i] != back[from]) {
        drawn +=
            Pen.path(
                (from..i).map { page(mars[it], it) },
                if (back[from]) Pen.mars else Pen.faded(Pen.mars, 0.5),
                if (back[from]) 3.2 else 1.5,
            )
        from = i
    }
    drawn += Pen.path([page(earth[now], now), page(mars[now], now)], Pen.faded(Pen.white, 0.7), 1.2)
    drawn +=
        Pen.lamp(page(vec(0, 0), now), 8.0, Pen.sun) +
            Pen.lamp(page(earth[now], now), 5.5, Pen.earth) +
            Pen.lamp(page(mars[now], now), 5.0, Pen.mars)
    drawn += Pen.words(Clock.name(nights[now]), 14.0, 28.0, 17.0)
    drawn +=
        Pen.words(if (held < 0.5) "from the Earth" else "from the Sun", 14.0, H - 16, 17.0, Pen.faded(Pen.white, 0.7))

    // What the sky shows: the direction of the line from the Earth to Mars, whichever of them you hold still.
    val sky =
        SkyWindow(Rect(610.0, 0.0, 250.0, H), Planet.MARS.fromEarth(Clock.first + nights[now]).longitudeDeg, 0.0, 26.0)
    drawn += Pen.panel(sky.r)
    drawn += sky.stars(Clock.first + nights[now], names = false)
    val seen = (max(0, now - 40)..now).map { sky.at(Planet.MARS.fromEarth(Clock.first + nights[it])) }
    for (run in sky.runs(seen)) drawn += Pen.trail(run, Pen.mars, 3.0)
    drawn += Pen.lamp(sky.at(Planet.MARS.fromEarth(Clock.first + nights[now])), 6.0, Pen.mars)
    drawn += Pen.words("the sky", W - 14, H - 16, 17.0, Pen.faded(Pen.white, 0.7), "end")
    val turns = loops.count { it.start < Clock.first + nights[now] }
    drawn += Pen.words(if (turns == 1) "1 loop" else "$turns loops", W - 14, 28.0, 17.0, Pen.mars, "end")

    lines(drawn, channel = "years", w = W, h = H, framing = LinesFraming.fixed(0.0, 0.0, W, H), sizePanel = true)
    delay(16)
}
