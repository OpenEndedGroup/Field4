// A page covered in copies of one tiny drawing, under a sheet of tiny lenses or of pinholes. Draw your own in the
// square.
import afield.graphics.nile.fillRule

val cell = 9.0 // from one tiny drawing to the next
val ratio = 0.97 // that, as a share of the distance from one lens to the next
val view = Rect(190.0, 10.0, 440.0, 420.0)
val stamp = Rect(10.0, 10.0, 160.0, 160.0)
val middle = vec(view.cx, view.cy)
val dark = vec(0.02, 0.03, 0.07, 1.0)
val unlit = vec(0.09, 0.11, 0.17, 1.0)
val glow = vec(1.0, 0.88, 0.45, 1.0)

fun filled(tint: Vec4, draw: FLine.() -> Unit) = fline {
    draw()
    filled = true
    fillRule = FLineFillRule.EVEN_ODD
    color = tint
}

// The drawing, in a square one unit across with 0, 0 in the middle. A loop inside another one is a hole.
val fish = filled(glow) {
    val outline = [-46, 0, -25, -26, 2, -28, 20, -7, 44, -30, 44, 30, 20, 7, 2, 28, -25, 26]
    for ((x, y) in outline.chunked(2)) lineTo(x / 100.0, y / 100.0)
    close()
    circle(-0.2, -0.07, 0.07, segments = 6)
}
var drawing = fish

// Every copy, all in one line.
fun copies() = filled(glow) {
    for (j in -23..23) for (i in -24..24) nodes.addAll((drawing * (0.9 * cell) + middle + vec(i, j) * cell).nodes)
}

// How much ink a lens finds at each place in the drawing. It gathers light from a small spot, not a point.
fun inked() =
    Img.generate(45, 45) { x, y -> if (drawing.contains2D(vec(x - 22, y - 22) / 45.0)) 1f else 0f }.gaussianBlur(1.2)

var page = copies()
var ink = inked()
var turn = 0.0
var pushed = vec(0, 0)
var covered = true
var lenses = true
var touched = false

// Where the sheet has a lens or a pinhole: a square grid, a little wider than the drawings' own.
fun places() = buildList {
    val u = vec(cos(turn * PI / 180), sin(turn * PI / 180)) * (cell / ratio)
    for (j in -36..36) for (i in -36..36) {
        val at = middle + pushed + u * i + vec(-u.y, u.x) * j
        if (abs(at.x - middle.x) < view.w / 2 - 5 && abs(at.y - middle.y) < view.h / 2 - 5) add(at)
    }
}

// Each lens shows, all over, the one spot of the page that is under its middle.
fun lensed(): List<FLine> {
    val shades = 5 { k -> filled(unlit * (1 - k / 4.0) + glow * (k / 4.0)) {} }
    for (at in places()) {
        fun across(d: Float) = (d / cell).let { (it - it.roundToInt()) / 0.9 * 45 + 22 }
        val light = ink.sampleBilinear(across(at.x - middle.x), across(at.y - middle.y), border = Border.ZERO)
        shades[(light * 4).roundToInt()].circle(at.x, at.y, 4.3, segments = 8)
    }
    return shades
}

// A dark sheet with a hole at every place.
fun pinholes() = filled(dark) {
    rect(view)
    for (at in places()) rect(at.x - 1.4, at.y - 1.4, 2.8, 2.8)
}

controlGroup {
    slider("turn", -8.0, 8.0, step = 0.05, initialValue = 0.0) {
        touched = true
        turn = it
    }
    checkbox("sheet", initialValue = true) { covered = it }
    checkbox("lenses", initialValue = true) { lenses = it }
    button("fish") { down -> if (down) show(fish) }
}

fun show(what: FLine) {
    drawing = what
    page = copies()
    ink = inked()
}

/*
drawing your own, and pushing the sheet.
In the square you draw. Over the page the giant follows your hand. For that the sheet moves by the difference between
your hand's step and the same step turned and stretched as the sheet is.
*/
val pen: MutableList<Vec2> = []
var last = vec(0, 0)
var penDown = false
fun drag(e: LinesDragEvent) {
    val at = vec(e.x, e.y)
    if (e.phase == LinesDragEvent.Phase.START) {
        penDown = e.x < 180
        last = at
    }
    if (penDown) {
        val p = (at - vec(stamp.cx, stamp.cy)) / stamp.w
        pen += vec(p.x.coerceIn(-0.48f, 0.48f), p.y.coerceIn(-0.48f, 0.48f))
    } else {
        touched = true
        val step = at - last
        val c = cos(turn * PI / 180) / ratio
        val s = sin(turn * PI / 180) / ratio
        pushed += step - vec(c * step.x - s * step.y, s * step.x + c * step.y)
        last = at
    }
    if (penDown && e.phase == LinesDragEvent.Phase.END) {
        // Your first loop replaces the fish. Later ones are added to it, or cut holes in it.
        val loop = polylineFrom(pen.toList(), closed = true).bySimplifying(0.02f)
        if (pen.size > 3)
            show(filled(glow) { nodes.addAll((if (drawing === fish) [] else drawing.nodes) + loop.nodes) })
        pen.clear()
    }
}

val square = fline {
    rect(stamp)
    color = vec(1, 1, 1, 0.4)
    thickness = 2.0
}
square.caption =
    LineCaption("draw a loop here", stamp.cx, stamp.bottom + 8.0, size = 18.0, anchor = "middle", color = glow)

val began = AnimationClock.nowSeconds()
loop {
    // Until you touch it, the sheet turns a few degrees each way.
    if (!touched) turn = 2.6 * sin((AnimationClock.nowSeconds() - began) * 0.55)
    val stroke = polylineFrom(pen.toList()) * stamp.w + vec(stamp.cx, stamp.cy)
    val seen = if (!covered) [page] else if (lenses) lensed() else [page, pinholes()]
    val yours = [square, drawing * stamp.w + vec(stamp.cx, stamp.cy), stroke]
    lines(
        [filled(dark) { rect(view) }] + seen + yours,
        channel = "giant",
        w = 640.0,
        h = 440.0,
        framing = LinesFraming.fixed(0.0, 0.0, 640.0, 440.0),
        sizePanel = true,
        onDrag = ::drag,
    )
    val a = turn * PI / 180
    val times = 1 / hypot(1 - ratio * cos(a), ratio * sin(a))
    markdown(
        "size",
        if (covered) "Turned by ${turn.f1}°: each tiny drawing, **${times.f0} times** as large."
        else "2303 tiny drawings.",
    )
    delay(30)
}
