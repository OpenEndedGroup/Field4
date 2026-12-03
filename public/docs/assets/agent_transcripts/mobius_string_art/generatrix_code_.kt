val pins = 160
val strings = 320
var family = Generatrix(offset = 0.0, multiplier = 2.0)

fun redraw() {
    val ring =
        (0 until pins).map { i ->
            val a = -PI / 2 + 2 * PI * i / pins
            vec(150 * cos(a), 150 * sin(a), 0.0)
        }
    val chords =
        family.chords(strings, pins).map { (a, b) ->
            FLine().moveTo(ring[a]).lineTo(ring[b]).also {
                it.color = vec(1.0, 1.0, 1.0, 0.25)
                it.thickness = 0.6
            }
        }
    val pinDots =
        FLine().also { f ->
            ring.forEach { f.moveTo(it) }
            f.stroked = false
            f.pointed = true
            f.pointSize = 0.8
            f.color = vec(1.0, 0.55, 0.25, 0.9)
        }
    val corner = vec(190.0, -150.0)
    val strip = pinPairStrip(width = 300.0, height = 300.0) + family.stripCurve(pins, 300.0, 300.0)
    lines(chords + pinDots + strip.map { it + corner }, w = 640.0, h = 300.0, fitToSize = true)
}

slider("multiplier", min = -3.0, max = 5.0, step = 0.05, initialValue = 2.0) {
    family = family.copy(multiplier = it)
    redraw()
}
slider("offset", min = 0.0, max = 160.0, step = 1.0, initialValue = 0.0) {
    family = family.copy(offset = it)
    redraw()
}
slider("amplitude", min = 0.0, max = 40.0, step = 0.5, initialValue = 0.0) {
    family = family.copy(amplitude = it, frequency = 3.0)
    redraw()
}
slider("span", min = 0.05, max = 1.0, step = 0.01, initialValue = 1.0) {
    family = family.copy(span = it)
    redraw()
}
redraw()
