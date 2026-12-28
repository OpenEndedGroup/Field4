// Type, and rings grow outwards, one for each letter. The gold slice is all the head needs in order to count.
var text = "how many letters is this"
var pull = 0.0
var touched = false

// What the model made of the text, and when each letter was typed. The loop at the bottom draws `page`.
class Page(val typed: List<Int>, val born: List<Double>, val shares: List<FloatArray>, val chances: List<FloatArray>)

var page = Page([], [], [], [])

fun read(again: Boolean = false) {
    val now = AnimationClock.nowSeconds()
    val typed = Circuits.letters(text.take(64))
    val born = typed.indices.map {
        if (again) now + 0.5 + it * 0.22 else if (it < page.typed.size) min(page.born[it], now) else now
    }
    val model = Circuits.counting(pull)
    page = Page(typed, born, (model.layers[0][0] as Head).attention(model.streams(typed)[0]), model.predict(typed))
}

read(again = true)

controlGroup {
    text("text", text, everyKey = true) {
        text = it
        touched = true
        read()
    }
    slider("extra pull", -2.0, 2.0, step = 0.01, initialValue = 0.0) {
        pull = it
        touched = true
        read()
    }
}
// Setting up a control calls it with the value it had last time. Only what you do from here on counts.
touched = false

val W = 860.0
val H = 470.0
val middle = vec(262, 235)
val gold = vec(1.0, 0.80, 0.36, 1.0)

fun Vec4.faded(a: Double) = vec(x, y, z, a)

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "middle") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = ink.faded(0.0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "alphabetic")
}

// A piece of a ring, between two fractions of a turn measured clockwise from the top.
fun slice(inner: Double, outer: Double, from: Double, to: Double, ink: Vec4) = fline {
    val pieces = max(3, ((to - from) * 150).toInt())
    fun at(r: Double, turn: Double) = middle + vec(sin(2 * PI * turn), -cos(2 * PI * turn)) * r
    for (k in 0..pieces) at(outer, from + (to - from) * k / pieces).let { if (k == 0) moveTo(it) else lineTo(it) }
    for (k in pieces downTo 0) lineTo(at(inner, from + (to - from) * k / pieces))
    close()
    filled = true
    stroked = false
    color = ink
}

// Each letter keeps its hue from ring to ring, so its slices line up into a feather.
fun feather(j: Int, of: Int) =
    okhsl(0.42 + 0.50 * j / max(of, 12), 0.82, 0.30 + 0.22 * j / max(of, 12)).let { vec(it.x, it.y, it.z, 1.0) }

fun Page.picture(now: Double): List<FLine> {
    val drawn: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            stroked = false
            color = vec(0.035, 0.04, 0.085, 1.0)
        },
    ]
    fun grown(i: Int) = ((now - born[i]) / 0.45).coerceIn(0.0, 1.0).let { 1 - (1 - it).pow(3) }
    val rings = typed.indices.sumOf { grown(it) }
    val wide = min(26.0, 216 / max(rings, 1.0))
    var inner = 0.0
    var arrived = 0
    for (i in typed.indices) {
        val outer = inner + wide * grown(i)
        if (outer - inner < 0.2) break
        arrived = i
        var from = 0.0
        val gap = min(1.6, wide * 0.14)
        for (j in 0..i) {
            val to = from + shares[i][j]
            // A hairline between neighbours, as wide as the one between rings.
            val hair = if (i == 0) 0.0 else min(0.25 * (to - from), gap / (2 * PI * outer) / 2)
            drawn +=
                slice(
                    if (i == 0) 0.0 else inner + gap,
                    outer,
                    from + hair,
                    to - hair,
                    if (j == 0) gold else feather(j, typed.size),
                )
            from = to
        }
        inner = outer
    }
    val chance = chances[arrived]
    val answer = chance.indices.maxBy { chance[it] }
    val right = answer == arrived
    val side = 690.0
    drawn += words("$answer", side, 262.0, 150.0, if (right) gold else vec(1.0, 0.36, 0.45, 1.0))
    drawn +=
        words(
            if (right) "letters and spaces, says the head" else "says the head; there are $arrived",
            side,
            300.0,
            17.0,
            vec(1, 1, 1, 0.8),
        )
    drawn += words("share of the start: ${(100 * shares[arrived][0]).d.f1}%", side, 330.0, 14.0, gold.faded(0.8))
    drawn += words(text.take(arrived).takeLast(30), side, 120.0, 17.0, vec(1, 1, 1, 0.55))
    return drawn
}

var last: Page? = null
loop {
    val now = AnimationClock.nowSeconds()
    // Until you change something, the line is typed again every so often.
    if (!touched && now > page.born.last() + 4) read(again = true)
    val here = page
    // There is nothing to redraw once the last ring has grown.
    if (here !== last || now < here.born.last() + 1) {
        last = here
        lines(
            here.picture(now),
            channel = "picture",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
        )
    }
}
