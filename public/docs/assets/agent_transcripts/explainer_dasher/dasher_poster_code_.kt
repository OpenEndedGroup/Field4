import afield.math.coding.*

// What you write in the dasher box, set in type. The more surprising a letter is, the bigger it gets.
val W = 860.0
val H = 130.0
val ids = letters.idsOf(said)
val sizes = letters.prices(ids).map { min(112.0, 28 + 11 * it) }
val tint = dasherColour(letters.symbols)

// Shrink the line to fit once it is as wide as the page.
val fit = min(1.0, (W - 40) / max(1.0, sizes.sum() * 0.48))

// This box runs again for every letter. How big each one had grown is kept in between, so that nothing jumps.
prop<List<Double>>(grown, [])

fun type(): List<FLine> {
    var x = 20.0
    return ids.indices.map { i ->
        fline {
            moveTo(x, 96.0)
            lineTo(x + 0.1, 96.0)
            color = vec(0, 0, 0, 0)
            caption = LineCaption(
                letters.symbols[ids[i]],
                x,
                96.0,
                size = grown[i],
                color = tint(ids[i]) * 0.7f + vec(0.3, 0.3, 0.3, 0.3),
                baseline = "alphabetic",
            )
            x += grown[i] * 0.48
        }
    }
}
val ground = fline {
    rect(0, 0, W, H)
    filled = true
    color = vec(0.04, 0.05, 0.08, 1.0)
}

var before = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    val part = 1 - exp(-(now - before) * 7)
    before = now
    grown = sizes.mapIndexed { i, size ->
        val was = grown.getOrElse(i) { 1.0 }
        was + (size * fit - was) * part
    }
    lines(
        [ground] + type(),
        channel = "poster",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
    )
    if (sizes.indices.all { abs(grown[it] - sizes[it] * fit) < 0.05 }) end()
}
