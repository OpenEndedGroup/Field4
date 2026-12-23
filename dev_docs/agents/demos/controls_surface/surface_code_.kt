val minCutoff = 20.0
val maxCutoff = 20000.0
var cutoff = 800.0
var orbit = Vector2f(0.3f, 0.2f)
var armed = true
var title = "orbit"
var tint = Vector4f(0.05f, 0.78f, 0.93f, 1f)

fun draw() {
    // Map the slider's log-frequency travel to a radius of 10..50 pixels.
    val travel = log10(cutoff / minCutoff) / log10(maxCutoff / minCutoff)
    val radius = 10 + 40 * travel
    val x = 150 + orbit.x * 120
    val y = 150 - orbit.y * 120
    val arm = fline {
        moveTo(150, 150)
        lineTo(x, y)
        color = vec(0.075, 0.38, 0.47, 1.0)
    }
    val disc = fline {
        circle(x, y, radius)
        filled = true
        stroked = false
        color = Vector4f(tint)
    }
    val figure: List<FLine> = if (armed) [arm, disc] else [arm]
    lines(
        figure,
        channel = "figure",
        w = 300.0,
        h = 300.0,
        framing = LinesFraming.fixed(0.0, 0.0, 300.0, 300.0),
    )
    markdown("caption", "**$title** · cutoff `${cutoff.toInt()} Hz`")
}

// Start from the values above; the group restores values from earlier runs.
controlGroup("controls") {
    slider("cutoff", min = minCutoff, max = maxCutoff, initialValue = cutoff, law = ControlLaw.LOGARITHMIC) {
        cutoff = it
        draw()
    }
    vec2Control("orbit", initialValue = orbit, step = 0.01) {
        orbit = it
        draw()
    }
    checkbox("armed", initialValue = armed) {
        armed = it
        draw()
    }
    stringInput("title", initialValue = title) {
        title = it
        draw()
    }
    colorPicker("tint", initialValue = tint) {
        tint = it
        draw()
    }
}

displayOpen("controls")
draw()
displayOpen("figure")
