// Two sheets whose lines are almost equally close: 21 on the top one in the space of 20 below. Drag the top sheet
// sideways.
val below = 10.5
val above = 10.0
val gain = below / (below - above)
var pushed = 0.0
var touched = false

val paper = vec(0.97, 0.95, 0.90, 1.0)
val ink = vec(0.09, 0.10, 0.16, 1.0)
val orange = vec(0.98, 0.50, 0.20, 1.0)
val pink = vec(1.0, 0.30, 0.45, 1.0)

fun block(x: Double, y: Double, w: Double, h: Double, tint: Vec4) = fline {
    rect(x, y, w, h)
    filled = true
    color = tint
}

// A small triangle pointing down at (x, y).
fun pointer(x: Double, y: Double, tint: Vec4) = polylineFrom([vec(x, y), vec(x - 11, y - 20), vec(x + 11, y - 20)], closed = true).apply {
    filled = true
    color = tint
}

fun words(text: String, x: Double, y: Double, tint: Vec4) =
    LineCaption(text, x, y, size = 18.0, anchor = "middle", color = tint)

controlGroup {
    slider("push", -20.0, 20.0, step = 0.1, initialValue = 0.0) {
        touched = true
        pushed = it
    }
}

var from = 0.0
fun drag(e: LinesDragEvent) {
    touched = true
    if (e.phase == LinesDragEvent.Phase.START) from = pushed - e.x
    setControl("push", (from + e.x).coerceIn(-20.0, 20.0)) // moves the slider too
}

val began = AnimationClock.nowSeconds()
loop {
    // Until you push it, the sheet creeps two lines to the right and back.
    if (!touched) pushed = above * (1 - cos((AnimationClock.nowSeconds() - began) * 0.45))
    val frame = Rect(30.0, 70.0, 500.0, 340.0)
    val still = stripes(frame, below, below / 2).apply { color = ink }
    // The sheet itself: its lines, cut to the page, and its two edges.
    val moving = stripes(Rect(30.0, 70.0, 500.0, 340.0), above, above / 2, shift = pushed).apply { color = ink }
    val band = 30 + 2.6 + ((pushed * gain) % (above * gain) + above * gain) % (above * gain)
    lines(
        [
            block(frame.x, frame.y, frame.w, frame.h, paper),
            still,
            moving,
            pointer(280 + pushed, 442.0, orange).byScaling2D(1f, -1f, vec(280, 432)).apply {
                caption = words("the sheet", 280 + pushed, 448.0, orange)
            },
            fline {
                moveTo(280, 412)
                lineTo(280, 446)
                color = vec(1, 1, 1, 0.5)
                thickness = 1.5
            },
        ] +
            (0..2).map { band + it * above * gain }.filter { it < 528 }.map { pointer(it, 66.0, pink) } +
            pointer(280.0, -200.0, pink).apply { caption = words("a pale band", 280.0, 18.0, pink) },
        channel = "push",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 560.0, 480.0),
        sizePanel = true,
        onDrag = ::drag,
    )
    markdown(
        "moved",
        "The sheet has moved **${pushed.f1}**. The bands have moved **${(pushed * gain).f0}**, ${gain.f0} times as far.",
    )
    delay(16)
}
