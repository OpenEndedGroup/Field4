// A sheet of straight lines over a sheet whose lines are lifted by two hills. Drag a hill.
val pitch = 9.0
val hills = ["first" to vec(200, 200), "second" to vec(380, 300)].toMap().toMutableMap()
var height = 5.0
var straight = true

fun sheet(area: Rect, tint: Vec4) = fline {
    rect(area)
    filled = true
    color = tint
}
val ink = vec(0.09, 0.10, 0.16, 1.0)
val page = sheet(Rect(10.0, 10.0, 540.0, 460.0), vec(0.97, 0.95, 0.90, 1.0))
val printed = sheet(Rect(20.0, 24.0, 520.0, 430.0), ink)

// How high the ground is, counted in lines.
fun ground(p: Vec2) =
    height * exp(-(p - hills["first"]!!).lengthSquared() / 7000.0) +
        0.7 * height * exp(-(p - hills["second"]!!).lengthSquared() / 4200.0)

fun level(count: Int, slid: Double = 0.0) = fline {
    for (k in 0 until count) rect(20.0, 24 + pitch * (k + slid), 520.0, pitch / 2)
    filled = true
    color = ink
}

// A line is moved up the page by as many lines as the ground is high.
fun bent() =
    level(58)
        .through { p -> vec(p.x, p.y - pitch * ground(p)) }
        .byIntersectionWith(printed)
        .apply {
            filled = true
            color = ink
        }

var lifted = bent()
controlGroup {
    slider("height", 0.0, 8.0, step = 0.1, initialValue = height) {
        height = it
        lifted = bent()
    }
    checkbox("straight sheet", initialValue = true) { straight = it }
}

// Where the top of a hill is seen: a line there has been moved up the page.
fun top(p: Vec2) = vec(p.x, p.y - pitch * ground(p))

var grab = vec(0, 0)
fun drag(e: LinesDragEvent) {
    val name = e.handle ?: return
    if (e.phase == LinesDragEvent.Phase.START) grab = hills[name]!! - vec(e.x, e.y)
    val p = vec(e.x, e.y) + grab
    hills[name] = vec(p.x.d.coerceIn(60.0, 500.0), p.y.d.coerceIn(112.0, 440.0))
    lifted = bent()
}

val began = AnimationClock.nowSeconds()
loop {
    val tops = fline {
        for (p in hills.values.map(::top)) circle(p.x, p.y, 9)
        filled = true
        color = vec(0.98, 0.50, 0.20, 1.0)
    }
    // The straight sheet slides up by one line every two seconds, so each contour climbs to the next.
    val over: List<FLine> = if (straight) [level(47, 1 - (AnimationClock.nowSeconds() - began) / 2 % 1.0)] else []
    lines(
        [page, lifted] + over + tops,
        channel = "hills",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 560.0, 480.0),
        sizePanel = true,
        handles = hills.map { (name, p) -> LinesHandle.xy(name, top(p).x.d, top(p).y.d, radius = 20.0) },
        onDrag = ::drag,
    )
    markdown(
        "count",
        if (straight) "The big hill is **${height.f1} lines** high. Count the rings from its foot to its top."
        else "The bent sheet alone. Where are the tops, and how high are they?",
    )
    delay(16)
}
