import afield.math.coding.*

// What you write in the dasher box, set in type. The more surprising a letter is, the bigger it gets.
val W = 860.0
val H = 130.0
val ids = letters.idsOf(said)
val sizes = letters.prices(ids).map { 16 + 6.5 * it }
val tint = dasherColour(letters.symbols)

// Shrink the line to fit once it is as wide as the page.
val fit = min(1.0, (W - 40) / max(1.0, sizes.sum() * 0.48))
var x = 20.0
val type =
    ids.indices.map { i ->
        val size = sizes[i] * fit
        fline {
            moveTo(x, 92.0)
            lineTo(x + 0.1, 92.0)
            color = vec(0, 0, 0, 0)
            caption = LineCaption(
                letters.symbols[ids[i]],
                x,
                92.0,
                size = size,
                color = tint(ids[i]) * 0.7f + vec(0.3, 0.3, 0.3, 0.3),
                baseline = "alphabetic",
            )
            x += size * 0.48
        }
    }
val ground = fline {
    rect(0, 0, W, H)
    filled = true
    color = vec(0.04, 0.05, 0.08, 1.0)
}
lines([ground] + type, channel = "poster", w = W, h = H, framing = LinesFraming.fixed(0.0, 0.0, W, H), sizePanel = true)
