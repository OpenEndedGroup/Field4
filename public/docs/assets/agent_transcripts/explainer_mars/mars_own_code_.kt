import afield.simulation.orbits.*

// The machines as their makers left them: every number below is out of the books, and nothing is fitted.
// Numbers in base sixty, as both of them wrote.
fun sixty(vararg n: Int) = n.foldRight(0.0) { a, rest -> a + rest / 60 }

// Almagest IX to XI. Days are counted from the first year of Nabonassar, noon in Alexandria.
fun ptolemy(julian: Double): Double {
    val days = julian - (Frames.oldStyle(-746, 2, 26) + 0.5 - 2.0 / 24)
    val along = sixty(3, 32) + days * sixty(0, 31, 26, 36, 53, 51, 33)
    val round = sixty(327, 13) + days * sixty(0, 27, 41, 40, 19, 20, 58)
    val centre = Truth.toward(sixty(106, 40) + days / 36500, 6.0)
    return Truth.angle(Truth.meets(centre * 2.0, along, centre, 60.0) + Truth.toward(along + round, 39.5))
}

// De revolutionibus V, 15 to 19, from the opposition he saw on 22 February 1523. He counted from a star, the first of
// Aries.
fun copernicus(julian: Double): Double {
    val years = (julian - (Frames.oldStyle(1523, 2, 22) + 3.67 / 24)) / 365
    val behind = sixty(177, 4) + years * sixty(168, 28, 30, 36)
    val along = sixty(136, 16) + sixty(177, 4) + years * sixty(359, 44, 49, 7, 4) - behind
    val far = sixty(119, 40)
    val mars = Truth.toward(far, 1460.0) + Truth.toward(along, 10000.0) - Truth.toward(2 * along - far, 500.0)
    return Truth.angle(mars + Truth.toward(along + behind, 6580.0))
}
val firstOfAries = Star.bright.single { it.hip == 8832 }

// The real Mars, counted from where each of them counted: the equinox of the day, and the first star of Aries.
fun fromEquinox(julian: Double) = Ecliptic.ofDate(Planet.MARS.fromEarth(julian), julian).longitudeDeg
fun fromAries(julian: Double) = Planet.MARS.fromEarth(julian).longitudeDeg - firstOfAries.direction(julian).longitudeDeg

class Maker(val name: String, val c: Vec4, val year: Int, says: (Double) -> Double, really: (Double) -> Double) {
    // Twelve years, a night in five. Their clock is the turning Earth; the planets keep another, 2.6 hours on in
    // Ptolemy's day.
    val misses = 876 {
        Frames.oldStyle(year, 1, 1) + 5.0 * it
    }.map { 60 * Truth.apart(says(it), really(it + Frames.deltaT(it) / 86400)) }
    val shift = misses.average()
}

val both = [
    Maker("Ptolemy", vec(0.98, 0.78, 0.35, 1.0), 128, ::ptolemy, ::fromEquinox),
    Maker("Copernicus", vec(0.36, 0.68, 1.0, 1.0), 1518, ::copernicus, ::fromAries),
]

var taken = 0.0
controlGroup {
    slider("recentre", 0.0, 1.0, initialValue = 0.0) {
        taken = it
        draw()
    }
}
displayOpen("controls")

fun draw() {
    val W = 860.0
    val H = 470.0
    val scale = 0.55
    val drawn =
        both
            .mapIndexed { k, who ->
                val r = Rect(0.0, k * 238.0, W, 228.0)
                val zero = r.y + 110
                val misses = who.misses.map { it - taken * who.shift }
                val curve = misses.mapIndexed { i, m -> vec(14 + (W - 28) * i / misses.size, zero - m * scale) }
                [
                    Pen.panel(r),
                    Pen.panel(Rect(0.0, zero - 15.5 * scale, W, 31 * scale), vec(0.9, 0.9, 0.86, 0.17)),
                    Pen.path(curve, who.c, 2.2),
                    Pen.words("${who.name}, by his own numbers", 14.0, r.y + 24, 18.0, who.c),
                    Pen.words(
                        "misses by ${misses.map { abs(it) }.average().f0}′ on average",
                        W - 14,
                        r.y + 24,
                        18.0,
                        Pen.white,
                        "end",
                    ),
                    Pen.words("${who.year}", 14.0, r.y + r.h - 6, 14.0, Pen.faded(Pen.white, 0.6)),
                    Pen.words("${who.year + 12}", W - 14, r.y + r.h - 6, 14.0, Pen.faded(Pen.white, 0.6), "end"),
                    Pen.words("the Moon's width", W - 14, zero + 5, 14.0, Pen.faded(Pen.white, 0.6), "end"),
                ]
            }
            .flatten()
    lines(drawn, channel = "own", w = W, h = H, framing = LinesFraming.fixed(0.0, 0.0, W, H), sizePanel = true)
}
draw()
