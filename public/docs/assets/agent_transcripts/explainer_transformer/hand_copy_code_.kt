// Type in the text field. A name costs a lot the first time and almost nothing the second.
var text = "we sailed to ozravell at dawn. by noon ozravell was far behind."
var bet = 10.0
var need = 2
var touched = false

// What the model made of the text, and when each letter was typed. The loop at the bottom draws `page`.
class Page(val typed: List<Int>, val born: List<Double>, val attention: List<FloatArray>, val chances: List<FloatArray>)

var page = Page([], [], [], [])

fun read(again: Boolean = false) {
    val now = AnimationClock.nowSeconds()
    val typed = Circuits.letters(text.take(72))
    val same = if (again) 0 else typed.zip(page.typed).takeWhile { it.first == it.second }.size
    val born = typed.indices.map {
        if (it < same) page.born[it] else if (again) now + 0.5 + it * 0.11 else now + (it - same) * 0.03
    }
    val model = Circuits.copying(bet, need)
    page = Page(typed, born, (model.layers[1][0] as Head).attention(model.streams(typed)[1]), model.predict(typed))
}

// What letter i cost: the bits needed to say it, given the chances the model gave before seeing it.
fun Page.bits(i: Int) = -log2(chances[i - 1][typed[i]].toDouble())

read(again = true)

controlGroup {
    text("text", text, everyKey = true) {
        text = it
        touched = true
        read()
    }
    slider("bet", 0.0, 16.0, step = 0.5, initialValue = bet) {
        bet = it
        touched = true
        read()
    }
    slider("must match", 1.0, 3.0, step = 1.0, initialValue = 2.0) {
        need = it.toInt()
        touched = true
        read()
    }
}
// Setting up a control calls it with the value it had last time. Only what you do from here on counts.
touched = false

val W = 860.0
val H = 450.0
val line = 236.0
val coral = vec(1.0, 0.36, 0.45, 1.0)

fun Vec4.faded(a: Double) = vec(x, y, z, a)

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "middle") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = ink.faded(0.0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "alphabetic")
}

// A rectangle with round corners.
fun pill(r: Rect, round: Double, ink: Vec4, full: Boolean = true) = fline {
    val k = min(round, min(r.w, r.h) / 2)
    val c = k * 0.45
    val (right, low) = r.x + r.w to r.y + r.h
    moveTo(r.x + k, r.y)
    lineTo(right - k, r.y)
    cubicTo(right - c, r.y, right, r.y + c, right, r.y + k)
    lineTo(right, low - k)
    cubicTo(right, low - c, right - c, low, right - k, low)
    lineTo(r.x + k, low)
    cubicTo(r.x + c, low, r.x, low - c, r.x, low - k)
    lineTo(r.x, r.y + k)
    cubicTo(r.x, r.y + c, r.x + c, r.y, r.x + k, r.y)
    close()
    filled = full
    stroked = !full
    thickness = 1.4
    color = ink
}

// From teal, through violet, to a hot pink: 0 bits to 14.
fun heat(bits: Double) =
    okhsl((0.50 + 0.47 * (bits / 14).coerceIn(0.0, 1.0)), 0.85, 0.62).let { vec(it.x, it.y, it.z, 1.0) }

// Half an ellipse over the line, drawn as far as `upTo`.
fun thread(from: Double, to: Double, upTo: Double, base: Double) = fline {
    // The further along the page it starts, the higher it goes, so that neighbours do not run together.
    val high = min(145.0, 24 + (to - from) * 0.32) + min(from, 420.0) * 0.12
    for (k in 0..40) {
        val a = PI * upTo * k / 40
        val p = vec((from + to) / 2 - (to - from) / 2 * cos(a), base - high * sin(a))
        if (k == 0) moveTo(p) else lineTo(p)
    }
}

fun Page.picture(now: Double): List<FLine> {
    val drawn: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            stroked = false
            color = vec(0.035, 0.04, 0.085, 1.0)
        },
    ]
    val step = min(21.0, (W - 84) / max(typed.size, 24))
    fun x(i: Int) = 14 + (W - step * (typed.size - 1)) / 2 + step * (i - 0.5)
    for (b in [5, 10, 15]) {
        drawn +=
            seg(vec(x(1) - step, line + 14 + b * 11), vec(x(typed.size - 1) + step, line + 14 + b * 11)).apply {
                color = vec(1, 1, 1, 0.08)
            }
        drawn +=
            words(
                if (b == 5) "5 bits" else "$b",
                x(1) - step - 6,
                line + 18.0 + b * 11,
                10.0,
                vec(1, 1, 1, 0.45),
                "end",
            )
    }
    for (i in 1 until typed.size) {
        val grown = ((now - born[i]) / 0.5).coerceIn(0.0, 1.0).let { 1 - (1 - it).pow(3) }
        if (grown <= 0) continue
        val row = attention[i - 1]
        val guess = row.indices.drop(1).maxByOrNull { row[it] }
        // Threads run from each letter the head attended to, to the letter it was betting on.
        for (j in 1 until row.size) if (row[j] > 0.04 && bet > 0) {
            val right = typed[j] == typed[i]
            val ink = if (right) okhsl(0.42 + 0.20 * i / typed.size, 0.9, 0.74) else coral
            for ((wide, alpha) in [7.0 to 0.09, 1.5 to if (right) 0.95 else 0.55]) {
                drawn +=
                    thread(x(j), x(i), grown, line - if (right) 25 else 34).apply {
                        color = ink.faded(alpha * sqrt(row[j]))
                        thickness = wide
                    }
            }
            if (!right && j == guess)
                drawn += words("${Circuits.LETTERS[typed[j]]}", x(i), line - 20.0, 11.0, coral.faded(0.8 * grown))
        }
        val cost = bits(i)
        val ink = heat(cost)
        val tall = min(cost, 17.0) * 11 * grown
        drawn += pill(Rect(x(i) - step * 0.46, line + 12, step * 0.92, tall + 6), step, ink.faded(0.16))
        drawn += pill(Rect(x(i) - step * 0.27, line + 14, step * 0.54, tall + 2), step, ink.faded(0.95))
        val letter = Circuits.LETTERS[typed[i]].toString()
        drawn += words(letter, x(i), line, step * 1.45, vec(0.95, 0.96, 1.0, grown))
    }
    return drawn
}

fun Page.readout() {
    val all = (1 until typed.size).sumOf { bits(it) }
    val clean = typed.drop(1).map { Circuits.LETTERS[it] }.joinToString("")
    val name =
        Regex("[a-z]+").findAll(clean).groupBy { it.value }.filter { it.value.size > 1 }.maxByOrNull { it.key.length }
    fun cost(m: MatchResult) = m.range.sumOf { bits(it + 1) }.f1
    markdown(
        "readout",
        "${all.f0} bits for ${typed.size - 1} letters, **${(all / max(1, typed.size - 1)).f2}** each." +
            (name?.let {
                " **${it.key}** costs ${cost(it.value[0])} bits the first time and **${cost(it.value[1])}** the second."
            } ?: ""),
    )
}

var last: Page? = null
loop {
    val now = AnimationClock.nowSeconds()
    // Until you change something, the line is typed again every so often.
    if (!touched && now > page.born.last() + 4) read(again = true)
    val here = page
    // There is nothing to redraw once the last letter has settled.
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
        here.readout()
    }
}
