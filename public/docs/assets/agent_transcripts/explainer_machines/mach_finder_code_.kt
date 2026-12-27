import afield.geometry.kinematics.*

// Shapes to start from, about the middle of the page. `a` goes once round.
fun shape(n: Int = 120, at: (Double) -> Vec2) = fline {
    for (i in 0 until n) at(2 * PI * i / n).let { if (i == 0) moveTo(it) else lineTo(it) }
    close()
} + vec(320, 200)
val bean = shape { a -> vec(95 * cos(a) + 12 * cos(2 * a), 60 * sin(a) + 34 * cos(2 * a)) }
val eight = shape { a -> vec(110 * cos(a), 55 * sin(2 * a)) }
val heart = shape { a ->
    vec(5.6 * 16 * sin(a).pow(3), -5.6 * (13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a)))
}
val star = shape(10) { a -> vec(sin(a), -cos(a)) * if ((a / PI * 5).roundToInt() % 2 == 0) 105 else 45 }

val shapes = [bean, eight, heart, star]

var curve = bean
// Every pivot has to stay on the page.
val page = Rect(20.0, 20.0, 600.0, 360.0)
var search = LinkageSearch(curve, within = page)
var steps = 0
var stepped = 0.0
var touring = true
val stroke: MutableList<Vec2> = []

fun find(target: FLine) {
    curve = target
    search = LinkageSearch(curve, within = page)
    steps = 0
}

controlGroup("shapes") {
    keys("bean", "eight", "heart", "star") { key, down ->
        if (down) {
            touring = false
            find(shapes[key])
        }
    }
}
displayOpen("shapes")

// Draw on the page: when you let go, the search starts on your curve.
fun drag(e: LinesDragEvent) {
    touring = false
    if (e.phase == LinesDragEvent.Phase.START) stroke.clear()
    stroke += vec(e.x, e.y)
    if (e.phase == LinesDragEvent.Phase.END) {
        if (stroke.size > 8) find(polylineFrom(stroke.toList(), closed = true))
        stroke.clear()
    }
}

val began = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    // Seven seconds of looking, a little at a time, so that you can watch it.
    while (steps < 200 && stroke.isEmpty() && now - stepped > 0.035) {
        search.step(throws = 100)
        steps++
        stepped = max(stepped + 0.035, now - 0.1)
    }
    // Until you draw something, go on to the next shape three seconds after finishing this one.
    if (touring && steps == 200 && now - stepped > 3) find(shapes[(shapes.indexOf(curve) + 1) % 4])
    val fits = search.fits(if (steps < 200) 8 else 1)
    val best = fits.first()
    val pose = best.machine.at(best.machine.angleAt((now - began) / 4))
    val others = fits.drop(1).map { it.machine.trace("P", pieces = 40).apply { color = vec(0.5, 0.8, 1.0, 0.45) } }
    val drawing = if (stroke.size > 1) polylineFrom(stroke.toList()) else curve.copy()
    drawing.color = vec(1.0, 1.0, 1.0, 0.5)
    drawing.thickness = 9.0
    val found =
        if (stroke.isEmpty())
            others +
                best.machine.trace("P").apply {
                    color = vec(1.0, 0.35, 0.45, 1.0)
                    thickness = 3.0
                } +
                pose.drawing(width = 11.0)
        else []
    lines(
        [drawing] + found,
        channel = "page",
        w = 640.0,
        h = 400.0,
        framing = LinesFraming.fixed(0.0, 0.0, 640.0, 400.0),
        sizePanel = true,
        onDrag = ::drag,
    )
    markdown(
        "search",
        "${search.tried} machines tried · typical miss **${(100 * best.error).f2}%**, worst ${(100 * best.worst).f1}%",
    )
    delay(16)
}
