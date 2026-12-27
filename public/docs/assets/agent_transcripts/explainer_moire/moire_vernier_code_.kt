// A calliper. The slide's marks are 0.9 mm apart and the rule's are 1 mm apart. Drag the slide.
val mm = 21.0
val left = 50.0
val rule = 210.0 // where the slide meets the rule
var size = 7.4
var touched = false

val steel = vec(0.80, 0.83, 0.87, 1.0)
val brass = vec(0.93, 0.80, 0.50, 1.0)
val ink = vec(0.09, 0.10, 0.16, 1.0)
val pink = vec(1.0, 0.25, 0.42, 1.0)

fun plate(tint: Vec4, vararg corners: Vec2) = polylineFrom(corners.toList(), closed = true).apply {
    filled = true
    color = tint
}

fun mark(x: Double, y0: Double, y1: Double, tint: Vec4, width: Double) = fline {
    moveTo(x, y0)
    lineTo(x, y1)
    color = tint
    thickness = width
}

fun number(n: Int, x: Double, y: Double, tint: Vec4 = ink) = mark(x, y, y, vec(0, 0, 0, 0), 1.0).apply {
    caption = LineCaption("$n", x, y, size = 18.0, anchor = "middle", color = tint)
}

var grab = 0.0
fun drag(e: LinesDragEvent) {
    touched = true
    if (e.phase == LinesDragEvent.Phase.START) grab = size - e.x / mm
    size = (e.x / mm + grab).coerceIn(1.0, 13.0)
}

val began = AnimationClock.nowSeconds()
loop {
    // Until you take hold of it, the ball between the jaws swells and shrinks.
    if (!touched) size = 7.0 - 3.5 * cos((AnimationClock.nowSeconds() - began) * 0.3)
    val zero = left + size * mm
    val tenth = (size * 10).roundToInt()
    val agrees = tenth % 10

    val fixedJaw = plate(
        steel,
        vec(10, 120),
        vec(550, 120),
        vec(550, rule),
        vec(left, rule),
        vec(left, 440),
        vec(26, 400),
        vec(10, 330),
    )
    val slide = plate(
        brass,
        vec(zero, rule),
        vec(zero + 10.6 * mm, rule),
        vec(zero + 10.6 * mm, 290),
        vec(zero + 44, 290),
        vec(zero + 40, 330),
        vec(zero + 24, 400),
        vec(zero, 440),
    )
    val ball = fline {
        circle(left + size * mm / 2, 360, size * mm / 2)
        filled = true
        color = vec(0.45, 0.72, 0.95, 1.0)
    }
    val rules = (0..23).map { mark(left + it * mm, rule, if (it % 5 == 0) 158.0 else 175.0, ink, 2.2) }
    val slides = (0..10).map { mark(zero + it * 0.9 * mm, rule, if (it % 5 == 0) 258.0 else 243.0, ink, 2.2) }
    val meets = zero + agrees * 0.9 * mm
    lines(
        [fixedJaw, slide, ball] +
            rules +
            slides +
            [0, 5, 10, 15, 20].map { number(it, left + it * mm, 133.0) } +
            [0, 5, 10].map { number(it, zero + it * 0.9 * mm + if (it == 0) 8.0 else 0.0, 262.0) } +
            mark(meets, 158.0, 258.0, pink, 5.0),
        channel = "calliper",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 52.0, 560.0, 480.0),
        sizePanel = true,
        onDrag = ::drag,
    )
    markdown(
        "reading",
        "The slide's 0 is past **${tenth / 10}** on the rule, and its mark number **$agrees** is the one in line: **${tenth / 10}.$agrees mm**.",
    )
    delay(16)
}
