import afield.geometry.kinematics.*

// Seven bars: two of 200 from F, a rhombus of four 80s, and a crank of 74 from C that keeps Q on a circle.
var c = vec(170, 190)
fun machine() = linkage {
    ground("F", 96, 190)
    ground("C", c)
    crank("Q", about = "C", length = 74)
    joint("A", "F" to 200, "Q" to 80)
    joint("B", "F" to 200, "Q" to 80, side = Side.RIGHT)
    joint("P", "A" to 80, "B" to 80)
}

val ink = vec(1.0, 0.35, 0.45, 1.0)
var m = machine()
var path = m.trace("P")
var turns = 0.0

fun drag(e: LinesDragEvent) {
    if (e.handle == null) return
    // Within five units of the right place, go there.
    val to = vec(e.x, e.y)
    c = if (to.distance(vec(170, 190)) < 5) vec(170, 190) else to
    val next = machine()
    if (next.atOrNull(0.0) == null) return
    m = next
    path = m.trace("P")
}

val began = AnimationClock.nowSeconds()
loop {
    val pose = m.at(m.angleAt((AnimationClock.nowSeconds() - began) / 5))
    val q = pose["Q"] - pose["F"]
    val p = pose["P"] - pose["F"]
    val round = fline {
        circle(c.x, c.y, 74)
    }
        .apply {
            color = vec(0.98, 0.56, 0.24, 0.45)
            thickness = 2.0
        }
    val ray = fline {
        moveTo(pose["F"])
        lineTo(pose["P"])
    }.apply { color = vec(1.0, 1.0, 1.0, 0.4) }
    val names = [
        "F" to vec(-24, -20),
        "Q" to (p - q) * 0.3 + vec(-5, -20),
        "P" to vec(14, -8),
        "C" to vec(-6, -34),
        "A" to vec(-6, -30),
        "B" to vec(-6, 16),
    ].map { (name, by) ->
        fline { circle(pose.x(name), pose.y(name), 1) }
            .apply {
                color = vec(1.0, 1.0, 1.0, 0.0)
                caption = LineCaption(
                    name,
                    pose.x(name) + by.x,
                    pose.y(name) + by.y,
                    size = 16.0,
                    color = vec(1, 1, 1, 1),
                )
            }
    }
    lines(
        [
            round,
            path.apply {
                color = ink
                thickness = 3.5
            },
            ray,
        ] + pose.drawing(width = 13.0) + names,
        channel = "machine",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(-22.0, -10.0, 455.0, 390.0),
        sizePanel = true,
        handles = [LinesHandle.xy("C", c.x.d, c.y.d, radius = 18.0)],
        onDrag = ::drag,
    )
    markdown(
        "product",
        "FQ × FP = ${q.length().f1} × ${p.length().f1} = **${(q.length() * p.length()).f0}** · P is ${p.x.d.f3} across from F",
    )
    delay(16)
}
