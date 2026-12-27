import afield.geometry.kinematics.*

// The same three bars, over a disc of paper that turns `step` places out of `places` for each turn of the crank.
val m = linkage {
    ground("O", 190, 190)
    ground("C", 275, 190)
    crank("A", about = "O", length = 153)
    joint("B", "A" to 112, "C" to 145, side = Side.RIGHT)
    pen("P", on = "A" to "B", along = 0.625, off = 1.295)
}
var pin = vec(335, 224) // what the paper turns about
var places = 6
var step = 1

tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

fun Vec2.turned(a: Double) = vec(x * cos(a) - y * sin(a), x * sin(a) + y * cos(a))

// What the pen leaves on the paper, about the pin: gcd(places, step) ropes, each closed after `rounds` turns of the
// crank.
val fine = 60
var rounds = 0
var ropes = listOf<FLine>()
var plan = ropes.arrangement().weave(0)

fun build() {
    val count = gcd(places, step)
    rounds = places / count
    ropes = count { k ->
        cubicSplineFrom(
            (fine * rounds) { i ->
                val t = i.toDouble() / fine
                (m.at(m.angleAt(t))["P"] - pin).turned(2 * PI * (k + step * t) / places)
            },
            closed = true,
        ).apply { color = okhsl(75.0 + 360.0 * k / count, 0.75, 0.82, 1.0) }
    }
    plan = ropes.arrangement().weave(gap = 3, width = 9)
}
build()

var turns = 0.0
controlGroup("paper") {
    slider("places", 1.0, 12.0, step = 1.0, initialValue = 6.0) {
        places = it.toInt()
        build()
        turns = 0.0
    }
    slider("step", 0.0, 11.0, step = 1.0, initialValue = 1.0) {
        step = it.toInt()
        build()
        turns = 0.0
    }
}

fun drag(e: LinesDragEvent) {
    if (e.handle != "pin") return
    pin = vec(e.x, e.y)
    build()
    if (turns < places) turns = places.toDouble()
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    turns += (now - last) / 2
    last = now

    val rope = (turns / rounds).toInt() % ropes.size
    val t = turns % rounds
    val pose = m.at(m.angleAt(t))
    val paper = 2 * PI * (rope + step * t) / places

    // Is the pen over or under at the crossing nearest to it?
    val at = t * fine
    fun apart(p: LineArrangement.Pass) = if (p.line != rope) 1e9 else abs(p.at - at).let { min(it, rounds * fine - it) }
    val near = plan.crossings.minByOrNull { x -> min(apart(x.top), x.under.minOf(::apart)) }
    val under = near != null && near.under.any { apart(it) < apart(near.top) }

    // Until every rope is laid, weave what there is, over and under as in the finished knot.
    val bands =
        if (turns >= places) plan.lines
        else {
            val whole = ropes[rope]
            val head = whole.trim(0f, whole.cursor().apply { setT(at.toFloat()) }.location()?.distance ?: 0f)
            head.color = whole.color
            fun first(a: LineArrangement.Pass, b: LineArrangement.Pass) =
                a.line < b.line || a.line == b.line && a.at < b.at
            (ropes.take(rope) + head)
                .arrangement()
                .weave(gap = 3, width = 9) { x ->
                    val meant = plan.crossings.minBy { it.point.distance(x.point) }
                    if (first(x.passes[0], x.passes[1]) == first(meant.top, meant.under[0])) 0 else 1
                }
                .lines
        }
    fun onPage(l: FLine) = l.rot(-paper, vec(0.0, 0.0)) + pin
    val (above, below) = bands.partition { under && it.contains2D(near!!.point) }

    val disc = fline {
        circle(pin.x, pin.y, 222)
    }
        .apply {
            filled = true
            color = hexColor("#16202e")
        }
    val pen = fline {
        circle(pose.x("P"), pose.y("P"), 6)
    }
        .apply {
            filled = true
            color = vec(1.0, 0.35, 0.45, 1.0)
        }
    val plate = polylineFrom(["A", "B", "P"].map { pose[it] }, closed = true).apply {
        filled = true
        color = vec(0.36, 0.62, 0.86, 0.25)
    }
    val spindle = fline {
        circle(pin.x, pin.y, 5)
    }
        .apply {
            filled = true
            color = vec(1, 1, 1, 1)
        }
    lines(
        [disc] +
            below.map(::onPage) +
            pen +
            above.map(::onPage) +
            plate +
            pose.drawing(width = 11.0, pen = null, fade = 0.75) +
            spindle,
        channel = "table",
        w = 640.0,
        h = 560.0,
        framing = LinesFraming.fixed(25.0, -14.0, 544.0, 476.0),
        sizePanel = true,
        handles = [LinesHandle.xy("pin", pin.x.d, pin.y.d, radius = 16.0)],
        onDrag = ::drag,
    )
    markdown("knot", "${plan.crossings.size} crossings on **${ropes.size}** rope${if (ropes.size == 1) "" else "s"}")
}
