import afield.media.image.*

// Dark ink on light paper has to crowd where the picture is dark, so turn the picture's light round.
val photo = imgFromFile("public/docs/assets/holder_dither/lincoln.jpg").toLinear().luma().resize(384, 518)
val lincoln = transportDensity(photo.map { 1 - it })

// one line from the middle to beyond the corners
val gap = 3.0
val start = lincoln.inverse(vec(174, 282))!! // the place that will land on the tip of his nose
val spiral = fline {
    val step = PI / 4
    val z = { a: Double -> Complexd(start.x, start.y) + Complexd(0.0, a).exp() * (gap * a / (2 * PI)) }
    val slope = { a: Double -> Complexd(0.0, a).exp() * Complexd(1.0, a) * (gap / (2 * PI)) }
    moveTo(start.x, start.y)
    for (k in 0 until 1200) {
        val a = z(k * step) + slope(k * step) * (step / 3)
        val b = z((k + 1) * step) - slope((k + 1) * step) * (step / 3)
        val c = z((k + 1) * step)
        cubicTo(a.re, a.im, b.re, b.im, c.re, c.im)
    }
}

val drawn = spiral.inkThrough(lincoln, width = 1.4, tolerance = 0.15)
drawn.color = vec(0.08, 0.07, 0.1, 1.0)
val sheet = fline {
    rect(0.0, 0.0, 384.0, 518.0)
    filled = true
    stroked = false
    color = vec(0.96, 0.94, 0.9, 1.0)
}
showPlane([sheet, drawn], window = Rect(0.0, 0.0, 384.0, 518.0), width = 760, height = 1026, padding = 0.0)
