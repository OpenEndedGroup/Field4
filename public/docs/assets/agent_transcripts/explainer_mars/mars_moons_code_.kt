import afield.simulation.orbits.*

/*
Every machine again, in a line or two each, all set as well as they can be to the same fifteen years. The numbers p
are the starting angles, how far they turn in a day, and which way each path is off centre.
*/
fun Truth.kepler(size: Double, e: Double, far: Double, mean: Double): Vec2 {
    val swept = Math.toRadians(mean - far - 180)
    var x = swept
    repeat(8) { x -= (x - e * sin(x) - swept) / (1 - e * cos(x)) }
    return toward(far + 180, size * (cos(x) - e)) + toward(far + 270, size * sqrt(1 - e * e) * sin(x))
}
fun Truth.circle(size: Double, off: Double, far: Double, mean: Double) =
    toward(far, off).let { meets(it * 2.0, mean, it, size) }

class Machine(val name: String, val c: Vec4, val place: (DoubleArray, Double) -> Vec2) {
    val misses =
        Truth.fit([252.6, 0.524, 295.4, 0.9856, 154.0, 281.6]) { p, day -> place(p, day) }
            .let { p -> Truth.misses { place(p, it) } }
    val average = misses.map { abs(it) }.average()
}

fun small(p: DoubleArray, day: Double) = Truth.toward(p[2] + p[3] * day, 39.5)
val machines = with(Truth) {
    [
        Machine("two wheels", vec(0.62, 0.55, 1.0, 1.0)) { p, day ->
            toward(p[0] + p[1] * day, 60.0) + small(p, day)
        },
        Machine("off centre", vec(0.86, 0.50, 0.95, 1.0)) { p, day ->
            toward(p[4], 12.0) + toward(p[0] + p[1] * day, 60.0) + small(p, day)
        },
        Machine("Copernicus", vec(0.36, 0.68, 1.0, 1.0)) { p, day ->
            val along = p[0] + p[1] * day
            toward(p[4], 1460.0) + toward(along, 10000.0) - toward(2 * along - p[4], 500.0) +
                small(p, day) * (6580 / 39.5)
        },
        Machine("Ptolemy", vec(0.98, 0.78, 0.35, 1.0)) { p, day ->
            circle(60.0, 6.0, p[4], p[0] + p[1] * day) + small(p, day)
        },
        Machine("the best circles", vec(1.0, 0.55, 0.45, 1.0)) { p, day ->
            circle(1.52, 0.141, p[4], p[0] + p[1] * day) - circle(1.0, 0.0174, p[5], p[2] + 180 + p[3] * day)
        },
        Machine("Kepler", vec(0.36, 0.95, 0.80, 1.0)) { p, day ->
            kepler(1.5237, 0.093, p[4], p[0] + p[1] * day) - kepler(1.0, 0.0169, p[5], p[2] + 180 + p[3] * day)
        },
    ]
}

var zoom = 0.0
// It moves its own slider until you take hold of it, or untick play.
var playing = true
var moving = false
var ready = false
controlGroup {
    slider("zoom", 0.0, 1.0, initialValue = 0.0) {
        zoom = it
        if (ready && !moving) setControl("play", false)
    }
    checkbox("play", playing) { playing = it }
}
displayOpen("controls")
// Setting up a slider calls it once. Only what you do from here on counts.
ready = true

val W = 860.0
val H = 560.0
val middle = vec(430.0, 280.0)
val moon = 31.0
val began = AnimationClock.nowSeconds()
loop {
    val t = (AnimationClock.nowSeconds() - began).mod(26.0)
    if (playing) {
        moving = true
        setControl(
            "zoom",
            ((t - 2) / 16).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) } * (1 - ((t - 24) / 2).coerceIn(0.0, 1.0)),
        )
        moving = false
    }
    // Minutes of arc from the middle to the top of the picture: 480 to begin with, 2 at the end.
    val reach = 480 * (2.0 / 480).pow(zoom)
    val scale = 270 / reach
    val drawn: MutableList<FLine> = [Pen.panel(Rect(0.0, 0.0, W, H))]
    // The full Moon, centred on Mars, at the scale of everything else.
    drawn += Pen.dot(middle, moon / 2 * scale, vec(0.9, 0.9, 0.86, 0.13))
    drawn += Pen.ring(middle, moon / 2 * scale, vec(0.9, 0.9, 0.86, 0.6), 1.2)
    // Names sit beside their circles, or under the small ones, and leave with them.
    machines.forEachIndexed { k, m ->
        val r = m.average * scale
        if (r > 900) return@forEachIndexed
        drawn += Pen.ring(middle, r, m.c, 2.6)
        val name = "${m.name}  ${m.average.let { if (it < 9.95) it.f1 else it.f0 }}′"
        // Ptolemy's circle is just inside Copernicus's, so his name goes outside both.
        val beside =
            middle +
                Truth.toward(-24.0 + 12 * k, max(r, if (m.name == "Ptolemy") machines[k - 1].average * scale else 0.0))
        if (k >= 4 && r > 34 && r < 220) drawn += Pen.words(name, 430.0, 280 + r + 24, 18.0, m.c, "middle")
        if (k < 4 && r > 60 && beside.x < W - 160 && beside.y > 60)
            drawn += Pen.words(name, beside.x + 10.0, beside.y + 5.0, 18.0, m.c)
    }
    if (scale in 8.0..22.0)
        drawn += Pen.words("the full Moon", 430.0, 280 - 10 * scale, 18.0, vec(0.9, 0.9, 0.86, 0.9), "middle")
    drawn += Pen.lamp(middle, 4.0, Pen.mars)
    drawn += Pen.panel(Rect(0.0, 0.0, W, 42.0))
    drawn += Pen.words("Mars, and how far from it each machine points on average", 16.0, 30.0, 18.0)
    // Every machine's average miss, and its worst.
    drawn += Pen.panel(Rect(W - 270, H - 162, 270.0, 162.0), vec(0.028, 0.032, 0.075, 0.96))
    drawn += Pen.words("average", W - 76, H - 142, 14.0, Pen.faded(Pen.white, 0.6), "end")
    drawn += Pen.words("worst", W - 16, H - 142, 14.0, Pen.faded(Pen.white, 0.6), "end")
    drawn += machines.flatMapIndexed { k, m ->
        val y = H - 120 + 21 * k
        listOf(
            Pen.words(m.name, W - 260, y, 15.0, m.c),
            Pen.words("${m.average.f1}′", W - 76, y, 15.0, Pen.white, "end"),
            Pen.words("${m.misses.maxOf { abs(it) }.f0}′", W - 16, y, 15.0, Pen.white, "end"),
        )
    }
    // A ruler for the corner.
    val ruler = [600.0, 300.0, 60.0, 30.0, 10.0, 5.0, 1.0].first { it * scale < 260 }
    drawn += Pen.path([vec(16, H - 20), vec(16 + ruler * scale, H - 20)], Pen.white, 2.0)
    drawn += Pen.words(if (ruler >= 60) "${(ruler / 60).f0}°" else "${ruler.f0}′", 16.0, H - 30, 17.0)
    lines(drawn, channel = "moons", w = W, h = H, framing = LinesFraming.fixed(0.0, 0.0, W, H), sizePanel = true)
    delay(16)
}
