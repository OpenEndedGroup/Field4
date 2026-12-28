// Two sheets with the same lines on them. Drag the top one anywhere, or turn it by its orange knob.
val pitch = 10.0
var place = vec(280, 240)
var turn = 3.0
var top = true
var touched = false

// Upright lines, each half as wide as the space it has, turned about the middle of the sheet.
fun sheet(middle: Vec2, degrees: Double, w: Double, h: Double) =
    stripes(Rect(middle.x - w / 2, middle.y - h / 2, w, h), pitch)
        .byRotating2D((degrees * PI / 180).toFloat(), middle)
        .apply { color = vec(0.09, 0.10, 0.16, 1.0) }

fun knob() = place + vec(cos(turn * PI / 180), sin(turn * PI / 180)) * 205.0

controlGroup { checkbox("top sheet", initialValue = true) { top = it } }

var grab = vec(0, 0)
fun drag(e: LinesDragEvent) {
    touched = true
    val at = vec(e.x, e.y)
    if (e.phase == LinesDragEvent.Phase.START) grab = place - at
    if (e.handle == "turn") turn = atan2(at.y - place.y, at.x - place.x) * 180 / PI else place = at + grab
}

val page = fline {
    rect(10, 10, 540, 460)
    filled = true
    color = vec(0.97, 0.95, 0.90, 1.0)
}
val still = sheet(vec(280, 240), 0.0, 520.0, 440.0)

val began = AnimationClock.nowSeconds()
loop {
    // Until you take hold of it, the sheet turns slowly to and fro by itself.
    if (!touched) turn = 5.5 - 4.0 * cos((AnimationClock.nowSeconds() - began) * 0.5)
    val dot = fline {
        circle(knob().x, knob().y, 11)
        filled = true
        color = vec(0.98, 0.50, 0.20, 1.0)
    }
    val over: List<FLine> = if (top) [sheet(place, turn, 380.0, 340.0), dot] else []
    lines(
        [page, still] + over,
        channel = "sheets",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 560.0, 480.0),
        sizePanel = true,
        handles = if (top) [LinesHandle.xy("turn", knob().x.d, knob().y.d, radius = 18.0)] else [],
        onDrag = ::drag,
    )
    val wide = 1 / (2 * abs(sin(turn * PI / 360)))
    markdown(
        "bands",
        if (!top) "One sheet, and nothing but lines."
        else if (wide > 100) "The two sheets are in line."
        else "Turned by ${turn.f1}°. The bands are **${wide.f1} times** as far apart as the lines.",
    )
    delay(16)
}
