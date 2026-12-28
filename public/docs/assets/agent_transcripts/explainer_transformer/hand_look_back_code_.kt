// How a head finds the letter before. Drag along the line to ask on behalf of another letter.
val text = "by noon ozravell was far behind"
var back = 1
var sharp = 1.0
var asking = 14.0
var touched = false

controlGroup {
    slider("how sharp", 0.02, 20.0, initialValue = sharp, law = ControlLaw.LOGARITHMIC) { sharp = it }
    slider("letters back", 1.0, 3.0, step = 1.0, initialValue = 1.0) { back = it.toInt() }
}

fun drag(e: LinesDragEvent) {
    touched = true
    asking = (e.x - 30) / 25.8
}

val W = 860.0
val H = 380.0
val line = 292.0
val gold = vec(1.0, 0.78, 0.34, 1.0)
val sky = vec(0.45, 0.78, 1.0, 1.0)
val typed = Circuits.letters(text)

fun Vec4.faded(a: Double) = vec(x, y, z, a)

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "middle") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = ink.faded(0.0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "alphabetic")
}

fun disc(x: Double, y: Double, r: Double, ink: Vec4) = fline {
    circle(x, y, r)
    filled = true
    stroked = false
    color = ink
}

fun x(j: Double) = 30 + 25.8 * j

// A score one lower means a share e times smaller. Here one is 13 pixels.
fun y(below: Double) = 46 + 13 * below

// Letter i asks. `grown` runs from 0 to 1 as the question moves there from another letter.
fun picture(from: Int, i: Int, grown: Double): List<FLine> {
    val model = Circuits.copying(sharp = sharp)
    val head = model.layers[0][back - 1] as Head
    val stream = model.streams(typed)[0]
    val scores = head.scores(stream)[i]
    val before = head.attention(stream)[from]
    val after = head.attention(stream)[i]
    val shares = typed.indices.map { (before.getOrElse(it) { 0f } * (1 - grown) + after.getOrElse(it) { 0f } * grown) }
    val asks = from + (i - from) * grown
    val best = scores.max()

    val drawn: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            stroked = false
            color = vec(0.035, 0.04, 0.085, 1.0)
        },
    ]
    // The curve the scores lie on. Its top is `back` letters before the one that asks.
    val top = asks - back
    val curve = (0..400).map { -0.6 + (typed.size + 0.2) * it / 400 }.filter { sharp * (it - top).pow(2) < 15.6 }
    for ((wide, alpha) in [12.0 to 0.07, 5.0 to 0.13, 1.8 to 0.95]) {
        drawn += fline {
            curve.forEachIndexed { k, j ->
                vec(x(j), y(sharp * (j - top).pow(2))).let { if (k == 0) moveTo(it) else lineTo(it) }
            }
            color = sky.faded(alpha)
            thickness = wide
        }
    }
    for (j in typed.indices) {
        val open = j <= i // a head sees only what has already been written
        val share = if (open) shares[j] else 0.0
        // While the hill is on its way, a score rides on it.
        val riding = sharp * ((j - top).pow(2) - (j - i + back).d.pow(2))
        val below = if (open) best - scores[j] + riding else 99.0
        if (below < 15.6) {
            // From each score a line drops to its letter, as strong as the share it won.
            drawn +=
                seg(vec(x(j.d), y(below) + 6), vec(x(j.d), line - 24)).apply {
                    color = gold.faded(0.05 + 0.6 * share)
                    thickness = 1 + 5 * share
                }
            drawn += disc(x(j.d), y(below), 3.6, vec(1, 1, 1, 0.95))
        }
        if (share > 0.002) {
            for ((grow, alpha) in [2.1 to 0.10, 1.5 to 0.16, 1.0 to 0.85]) {
                drawn += disc(x(j.d), line - 6, 17 * sqrt(share) * grow, gold.faded(alpha))
            }
        }
        val glyph = if (j == 0) "▸" else text[j - 1].toString()
        val ink =
            if (share > 0.35) vec(0.05, 0.05, 0.1, 1)
            else if (j == 0) gold else vec(0.95, 0.96, 1.0, if (open) 1.0 else 0.28)
        drawn += words(glyph, x(j.d), line, 25.0, ink)
        if (share > 0.015) drawn += words("${(100 * share).f0}%", x(j.d), line + 32, 11.0, gold)
    }
    // The letter that asks.
    drawn += fline {
        circle(x(asks), line - 7, 17.0)
        color = sky
        thickness = 2.0
    }
    drawn += words("asks", x(asks), line + 52, 13.0, sky)
    return drawn
}

fun readout() {
    val model = Circuits.copying(sharp = sharp)
    val page = Circuits.letters("we sailed to ozravell at dawn. by noon ozravell")
    val chances = model.predict(page)
    val name = (page.size - 8 until page.size).sumOf { -log2(chances[it - 1][page[it]].toDouble()) }
    markdown("readout", "With all three look-back heads this sharp, the second *ozravell* costs **${name.f1} bits**.")
}

fun column() = asking.roundToInt().coerceIn(1, typed.size - 1)

var last = ""
var said = 0.0
var from = column()
var here = from
var since = 0.0
val began = AnimationClock.nowSeconds()
loop {
    val time = AnimationClock.nowSeconds()
    // Until you take hold of it, the question walks along the line.
    if (!touched) asking = 14.0 + 6.0 * sin((time - began) * 0.6)
    if (column() != here) {
        from = here
        here = column()
        since = time
    }
    val grown = ((time - since) / 0.4).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
    val now = "$here $sharp $back $grown"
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
    if (sharp != said) {
        said = sharp
        readout()
    }
}
