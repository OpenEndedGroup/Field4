// A magnifying glass over two sheets of lines. Drag it from a pale band to a dark one.
val pitch = 9.0
val zoom = 5.0
val middle = vec(280, 240)
var turn = 4.0
var glass = middle
var touched = false

val page = fline {
    rect(10, 10, 540, 460)
    filled = true
    color = vec(0.97, 0.95, 0.90, 1.0)
}

// A sheet cut to the page. Both have a line through the middle.
fun sheet(degrees: Double) =
    stripes(Rect(280 - 40.25 * pitch, -120.0, 80 * pitch, 720.0), pitch)
        .byRotating2D((degrees * PI / 180).toFloat(), middle)
        .byIntersectionWith(page)

fun disc(r: Double) = fline { circle(glass.x, glass.y, r) }

fun tinted(line: FLine, tint: Vec4) = line.apply {
    filled = true
    color = tint
}

// What the glass shows of a sheet: the sheet made larger about the middle of the glass, and cut to its rim.
fun magnified(sheet: FLine, tint: Vec4) =
    tinted(sheet.byScaling2D(zoom.toFloat(), glass).byIntersectionWith(disc(125.0)), tint)

val ink = vec(0.09, 0.10, 0.16, 1.0)
val still = tinted(sheet(0.0), ink)
var turned = tinted(sheet(turn), ink)
controlGroup {
    slider("turn", 1.0, 12.0, step = 0.1, initialValue = turn) {
        turn = it
        turned = tinted(sheet(turn), ink)
    }
}

fun drag(e: LinesDragEvent) {
    touched = true
    if (e.handle == "glass") glass = vec(e.x.coerceIn(80.0, 480.0), e.y.coerceIn(80.0, 400.0))
}

val began = AnimationClock.nowSeconds()
loop {
    // Until you take hold of it, the glass wanders up and down across the bands.
    if (!touched) glass = vec(280, 240 - 105 * sin((AnimationClock.nowSeconds() - began) * 0.5))
    lines(
        [
            page,
            still,
            turned,
            tinted(disc(134.0), vec(0.80, 0.82, 0.86, 1.0)),
            tinted(disc(125.0), page.color),
            magnified(still, vec(0.10, 0.36, 0.75, 0.85)),
            magnified(turned, vec(0.93, 0.42, 0.10, 0.85)),
        ],
        channel = "glass",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 560.0, 480.0),
        sizePanel = true,
        handles = [LinesHandle.xy("glass", glass.x.d, glass.y.d, radius = 120.0)],
        onDrag = ::drag,
    )

    // How far a line of the turned sheet is from the nearest line of the straight one, under the middle of the glass.
    val a = turn * PI / 180
    val lag = ((glass.x - 280) * (cos(a) - 1) + (glass.y - 240) * sin(a)) / pitch
    val apart = abs(lag - lag.roundToInt())
    markdown(
        "paper",
        "In the middle of the glass, **${(100 * (0.5 - apart)).f0}%** of the paper shows. " +
            if (apart < 0.13) "The lines hide behind each other."
            else if (apart > 0.37) "Each line fills a gap." else "",
    )
    delay(16)
}
