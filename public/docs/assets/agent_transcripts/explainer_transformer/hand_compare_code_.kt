// What is in the stream after the first layer: the text, and the text slid along by one, two and three letters.
// Drag along the text to ask on behalf of another letter.
val text = "ozravell at dawn. ozravell"
var sharp = 20.0
var asking = 21.0
var touched = false

controlGroup { slider("how sharp", 0.02, 20.0, initialValue = sharp, law = ControlLaw.LOGARITHMIC) { sharp = it } }

fun drag(e: LinesDragEvent) {
    touched = true
    asking = (e.x - 108) / 27.8
}

val W = 860.0
val H = 420.0
val gold = vec(1.0, 0.80, 0.36, 1.0)
val sky = vec(0.45, 0.78, 1.0, 1.0)
val mint = vec(0.36, 0.95, 0.82, 1.0)
val typed = Circuits.letters(text)
val size = Circuits.LETTERS.length

fun Vec4.faded(a: Double) = vec(x, y, z, a)

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "middle") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = ink.faded(0.0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "alphabetic")
}

fun ring(x: Double, y: Double, ink: Vec4, full: Boolean) = fline {
    circle(x, y, 14.5)
    filled = full
    stroked = !full
    thickness = 1.8
    color = ink
}

fun x(j: Int) = 108 + 27.8 * j
val rows = [50.0, 112.0, 162.0, 212.0]
val floor = 378.0

// The picture of letter i asking. `grown` runs from 0 to 1 as the question moves there from another letter.
fun picture(from: Int, i: Int, grown: Double): List<FLine> {
    val model = Circuits.copying(sharp = sharp)
    val stream = model.streams(typed)[1]
    val head = model.layers[1][0] as Head
    val scores = head.scores(stream)[i].map { it / 20 }
    val shares = head.attention(stream)[i]

    val drawn: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            stroked = false
            color = vec(0.035, 0.04, 0.085, 1.0)
        },
    ]
    ["letter", "1 back", "2 back", "3 back"].forEachIndexed { r, name ->
        drawn += words(name, 78.0, rows[r] + 5, 13.0, vec(1, 1, 1, 0.5), "end")
    }

    // A thread for each of the three letters the head compares, for every place that won a share.
    for (j in 1..i) if (shares[j] > 0.03f) {
        for (k in 0..2) {
            val same = typed.getOrNull(i - k) == typed.getOrNull(j - 1 - k)
            if (!same) continue
            for ((wide, alpha) in [8.0 to 0.10, 1.8 to 0.9]) {
                drawn += fline {
                    // Down from the letter that asks, along the gap between two rows, and into the letter it matches.
                    val gap = rows[k + 1] - 25
                    val bend = min(12.0, (x(i) - x(j)) / 2)
                    moveTo(x(i), rows[k] + 14.5)
                    cubicTo(x(i), gap, x(i), gap, x(i) - bend, gap)
                    lineTo(x(j) + bend, gap)
                    cubicTo(x(j), gap, x(j), gap, x(j), rows[k + 1] - 14.5)
                    color = mint.faded(alpha * grown * sqrt(shares[j]))
                    thickness = wide
                }
            }
            drawn += ring(x(j), rows[k + 1], mint.faded(0.22 * grown * shares[j]), true)
            drawn += ring(x(j), rows[k + 1], mint.faded(grown * shares[j]), false)
        }
        drawn += ring(x(j), rows[0], gold.faded(0.95 * grown * shares[j]), true)
    }
    for (k in 0..2) drawn += ring(x(from) + (x(i) - x(from)) * grown, rows[k], sky, false)

    // Every letter is drawn as strongly as its channel is lit, so a blurred look back shows as letters on top of each
    // other.
    for (j in typed.indices) for (r in 0..3) for (c in 0 until size) {
        val lit = stream[j][4 + r * size + c].toDouble()
        if (lit < 0.05) continue
        val open = if (j <= i) 1.0 else 0.25
        val bet = r == 0 && j in 1..i && shares[j] > 0.5f && grown > 0.5
        val ink =
            if (bet) vec(0.05, 0.05, 0.1, 1.0)
            else if (c == 0) gold.faded(lit * open) else vec(0.95, 0.96, 1.0, lit * open * if (r == 0) 1.0 else 0.8)
        drawn +=
            words(if (c == 0) "▸" else "${Circuits.LETTERS[c]}", x(j), rows[r] + 7, if (r == 0) 25.0 else 21.0, ink)
    }

    // The scores: 4 for the nearest letter, 2 for the next, 1 for the third. The start of the page always offers 5.5.
    for (j in 0..i) {
        val tall = 17.0 * scores[j] * if (j == 0) 1.0 else grown
        if (tall < 1) continue
        val ink = if (j == 0) gold else if (shares[j] > 0.03f) mint else vec(0.45, 0.5, 0.8, 1.0)
        drawn += fline {
            rect(x(j) - 7, floor - tall, 14, tall)
            filled = true
            stroked = false
            color = ink.faded(0.9)
        }
        if (scores[j] > 0.9) drawn += words(if (j == 0) "5.5" else scores[j].d.f0, x(j), floor - tall - 6, 12.0, ink)
    }
    drawn += seg(vec(x(0), floor - 17 * 5.5), vec(x(typed.size - 1) + 10, floor - 17 * 5.5), color = gold.faded(0.4))
    drawn += seg(vec(x(0) - 10, floor), vec(x(typed.size - 1) + 10, floor), color = vec(1, 1, 1, 0.25))
    drawn += words("score", 78.0, floor - 2, 13.0, vec(1, 1, 1, 0.5), "end")
    val winner = shares.indices.maxBy { shares[it] }
    val verdict =
        if (winner == 0) "nothing beats the start of the page: no bet"
        else "so the next letter should be ${Circuits.LETTERS[typed[winner]].toString().replace(" ", "a space")}"
    drawn += words(verdict, W / 2, floor + 30, 15.0, if (winner == 0) gold else mint)
    return drawn
}

fun column() = asking.roundToInt().coerceIn(1, typed.size - 1)

var last = ""
var from = column()
var here = from
var since = 0.0
val began = AnimationClock.nowSeconds()
loop {
    val time = AnimationClock.nowSeconds()
    // Until you take hold of it, the question steps along the last word.
    if (!touched) asking = 17.0 + ((time - began) * 0.9) % 9
    if (column() != here) {
        from = here
        here = column()
        since = time
    }
    val grown = ((time - since) / 0.6).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
    val now = "$here $sharp $grown"
    if (now != last) {
        last = now
        lines(
            picture(from, here, grown),
            channel = "picture",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
            onDrag = ::drag,
        )
    }
}
