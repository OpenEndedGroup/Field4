import afield.simulation.orbits.*

// The same two arms, end to end, in either order. `step` goes from 0, Ptolemy's order, to 1, the other order, to 2,
// with the Sun held still.
var step = 0.0
// It moves its own slider until you take hold of it, or untick play.
var playing = true
var moving = false
var ready = false

controlGroup {
    slider("swap", 0.0, 2.0, initialValue = 0.0) {
        step = it
        if (ready && !moving) setControl("play", false)
    }
    checkbox("play", playing) { playing = it }
}
displayOpen("controls")
// Setting up a slider calls it once. Only what you do from here on counts.
ready = true

// Ptolemy's lengths, and the angles that suit them best (see the machine's own box).
fun long(day: Double) =
    Truth.toward(150.5, 6.0).let { centre ->
        Truth.meets(centre * 2.0, 252.6 + 0.52407 * day, centre, 60.0)
    }
fun short(day: Double) = Truth.toward(295.7 + 0.98552 * day, 39.5)

val W = 860.0
val H = 560.0
val size = 2.35
val shrink = 60 / 39.5
// From 0 to 1 between two times, starting and stopping gently.
fun eased(t: Double, from: Double, to: Double) =
    ((t - from) / (to - from)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

val began = AnimationClock.nowSeconds()

loop {
    val t = AnimationClock.nowSeconds() - began
    // Until you take the slider it goes there and back by itself, waiting at each stop.
    if (playing) {
        moving = true
        val s = t.mod(24.0)
        setControl("swap", eased(s, 5.0, 7.0) + eased(s, 11.0, 13.5) - 2 * eased(s, 21.5, 24.0))
        moving = false
    }
    val swapped = step.coerceIn(0.0, 1.0)
    val held = (step - 1).coerceIn(0.0, 1.0)
    val day = t * 45

    // Holding the Sun still slides the whole page along with it.
    fun page(v: Vec2, on: Double) = (v - short(on) * held).let { vec(430 + size * it.x, 290 - size * it.y) }
    val earth = vec(0.0, 0.0)
    val a = long(day)
    val b = short(day)
    val seen = 170 { day - 680 + 4 * it }

    val first = [
        Pen.ring(page(Truth.toward(150.5, 6.0), day), 60 * size, Pen.faded(Pen.white, 0.3 * (1 - swapped))),
        Pen.ring(page(a, day), 39.5 * size, Pen.faded(Pen.white, 0.3 * (1 - swapped))),
        Pen.path([page(earth, day), page(a, day)], Pen.faded(Pen.white, 0.9 * (1 - swapped)), 3.0),
        Pen.path([page(a, day), page(a + b, day)], Pen.faded(Pen.sun, 0.9 * (1 - swapped)), 3.0),
        Pen.dot(page(a, day), 4.0, Pen.faded(Pen.white, 1 - swapped)),
    ]
    val other = [
        Pen.ring(
            page(if (held < 0.5) earth else b, day),
            39.5 * size,
            Pen.faded(Pen.white, 0.3 * swapped * abs(1 - 2 * held)),
        ),
        Pen.ring(page(b + Truth.toward(150.5, 6.0), day), 60 * size, Pen.faded(Pen.white, 0.3 * swapped)),
        Pen.path([page(earth, day), page(b, day)], Pen.faded(Pen.sun, 0.9 * swapped), 3.0),
        Pen.path([page(b, day), page(a + b, day)], Pen.faded(Pen.white, 0.9 * swapped), 3.0),
    ]
    val said = when {
        step < 0.5 -> "Big wheel first, then the small one."
        step < 1.5 ->
            "Small wheel first, then the big one. Mars has not moved. Something else now goes round the Earth."
        else -> "Hold that still, and the small wheel is the Earth's own path. It is the Sun."
    }
    lines(
        Pen.together(
            [Pen.panel(Rect(0.0, 0.0, W, H))],
            first,
            other,
            Pen.trail(seen.map { page(long(it) + short(it), it) }, Pen.mars, 2.5, 24),
            if (held > 0) Pen.trail(seen.takeLast(90).map { page(earth, it) }, Pen.faded(Pen.earth, held), 2.0) else [],
            Pen.lamp(page(b, day), 9.0, Pen.faded(Pen.sun, swapped)),
            Pen.lamp(page(earth, day), 7.0, Pen.earth),
            Pen.lamp(page(a + b, day), 6.0, Pen.mars),
            [
                Pen.words("Earth", page(earth, day).x + 14.0, page(earth, day).y + 24.0, 17.0, Pen.earth),
                Pen.words("Mars", page(a + b, day).x + 14.0, page(a + b, day).y + 6.0, 17.0, Pen.mars),
                Pen.words(
                    "the Sun",
                    page(b, day).x + 18.0,
                    page(b, day).y + 6.0,
                    17.0,
                    Pen.faded(Pen.sun, (2 * step - 2).coerceIn(0.0, 1.0)),
                ),
                Pen.words(said, 16.0, 30.0, 18.0),
                Pen.words("60 ÷ 39½ = ${shrink.f2}", W - 16, H - 16, 18.0, Pen.faded(Pen.white, swapped), "end"),
            ],
        ),
        channel = "wheels",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
    )
    delay(16)
}
