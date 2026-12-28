import afield.graphics.nile.fillRule

// Two copies of one pattern, on round sheets. Drag the top one.
val names = ["rings", "spirals", "rays", "closing rings"]
var kind = 0
var offset = vec(60, 0)
var touched = false
val r = 200.0
val centre = vec(280, 240)

val paper = vec(0.97, 0.95, 0.90, 1.0)
val ink = vec(0.09, 0.10, 0.16, 1.0)

fun rings() = fline { for (k in 1..19) circle(0, 0, 10.0 * k) }.apply { thickness = 5.0 }

// Five arms, each moving out by five rings in one turn.
fun spirals() = fline {
    for (arm in 0 until 5) for (i in 0..220) {
        val d = 10.0 + 185.0 * i / 220
        val a = 2 * PI * (d / 50 + arm / 5.0)
        val p = vec(d * cos(a), d * sin(a))
        if (i == 0) moveTo(p) else lineTo(p)
    }
    thickness = 5.0
}

// Seventy-two wedges with equal gaps between them.
fun rays() = fline {
    for (k in 0 until 72) {
        val a = 2 * PI * k / 72
        val b = a + PI / 72
        moveTo(48 * cos(a), 48 * sin(a))
        lineTo(195 * cos(a), 195 * sin(a))
        lineTo(195 * cos(b), 195 * sin(b))
        lineTo(48 * cos(b), 48 * sin(b))
        close()
    }
    filled = true
}

// Rings of equal area: the k-th is at the square root of k.
fun closing() = fline {
    for (k in 0..12) for (at in [sqrt(k + 0.5), sqrt(k + 1.0)]) circle(0, 0, 54.0 * at)
    filled = true
    fillRule = FLineFillRule.EVEN_ODD
}

val made = [rings(), spirals(), rays(), closing()]
val says = [
    "Each band keeps the same **difference** of distances to the two middles: a hyperbola.",
    "A spiral is rings and rays at once. The rings win: nearly the same fan, **twisted** near the middles.",
    "Rays from two points make **circles** that pass through both.",
    "These rings crowd together outwards, and the bands come out **straight**.",
]

controlGroup("pattern") {
    keys("rings", "spirals", "rays", "closing rings") { key, down ->
        if (down) {
            touched = true
            kind = key
        }
    }
}

var grab = vec(0, 0)
fun drag(e: LinesDragEvent) {
    touched = true
    if (e.phase == LinesDragEvent.Phase.START) grab = offset - vec(e.x, e.y)
    offset = vec(e.x, e.y) + grab
}

// The paper, and the clear round sheet over it.
val page = fline {
    rect(10, 10, 540, 460)
    filled = true
    color = paper
}

fun clear(at: Vec2) = fline {
    circle(at.x, at.y, r)
    filled = true
    color = vec(0.45, 0.65, 0.95, 0.13)
}

val began = AnimationClock.nowSeconds()
loop {
    val t = AnimationClock.nowSeconds() - began
    // Until you touch it, a new pattern comes every five seconds: the top sheet slides away from the other one, and
    // rests.
    if (!touched) {
        kind = (t / 5).toInt() % names.size
        val away = (t % 5 / 1.6).coerceAtMost(1.0)
        offset = vec(cos(0.6 * kind), sin(0.6 * kind)) * (55 * away * away * (3 - 2 * away))
    }
    val pattern = made[kind].apply { color = ink }
    lines(
        [page, pattern + centre, clear(centre + offset), pattern + (centre + offset)],
        channel = "patterns",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 560.0, 480.0),
        sizePanel = true,
        onDrag = ::drag,
    )
    markdown("shape", "**${names[kind]}**: ${says[kind]}")
    delay(16)
}
