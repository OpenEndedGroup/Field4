import afield.geometry.paper.PaperStrip

var lift = 40.0
var twist = 0.5
var sway = 40.0

fun redraw() {
    // the lower rail sways in the plane; the upper one rises by lift and its ends turn by ±twist
    val railA = fline {
        moveTo(vec(0, 0, 0))
        cubicTo(vec(70, sway, 0), vec(150, -sway, 0), vec(220, 0, 0))
    }
    val railB = fline {
        moveTo(vec(0, 60 * cos(twist), 60 * sin(twist)))
        cubicTo(
            vec(70, 60 + sway * 0.3, lift),
            vec(150, 60 - sway * 0.3, lift),
            vec(220, 60 * cos(twist), -60 * sin(twist)),
        )
    }

    val strip = PaperStrip.between(railA, railB, samples = 30)
    val pattern = strip.unfold()

    threeLines(strip.surfaceLines(), channel = "surface", height = 340)
    lines(*pattern.patternLines().toTypedArray(), channel = "pattern", w = 520.0, h = 260.0, fitToSize = true)
    markdown(
        "facts",
        "%d panels · paper %.0f in 3D, %.0f flat · bending %.3f"
            .format(strip.panels.size, strip.area(), pattern.area(), strip.bendingEnergy()),
    )
}

slider("lift", 0.0, 120.0, 1.0, lift, channel = "lift") {
    lift = it
    redraw()
}
slider("twist", -1.5, 1.5, 0.01, twist, channel = "twist") {
    twist = it
    redraw()
}
slider("sway", 0.0, 120.0, 1.0, sway, channel = "sway") {
    sway = it
    redraw()
}
redraw()
