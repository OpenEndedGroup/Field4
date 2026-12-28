import afield.geometry.kinematics.*

// Two long bars from fixed pivots, and a short one between them with a pen half way along.
var short = 100.0
fun machine() = linkage {
    ground("O", 60, 200 - short / 2)
    ground("C", 400, 200 + short / 2)
    crank("A", about = "O", at = vec(230, 200 - short / 2))
    joint("B", "A", "C", at = vec(230, 200 + short / 2))
    pen("P", on = "A" to "B")
}

// How far the pen strays from the line x = 230 on its way from 60 above the middle to 60 below, with x stretched 100
// times.
fun stray() = m.poses(4000).filter { abs(it.y("P") - 200) <= 60 && abs(it.x("P") - 230) < 20 }
fun magnified() = fline {
    stray().forEachIndexed { i, p ->
        val x = 545 + 100 * (p.x("P") - 230)
        if (i == 0) moveTo(x, p.y("P")) else lineTo(x, p.y("P"))
    }
}

val ink = vec(1.0, 0.35, 0.45, 1.0)
val faint = vec(1.0, 1.0, 1.0, 0.35)
var m = machine()
var drawn = listOf<FLine>()
var says = ""

fun build() {
    m = machine()
    val eight = m.trace("P", whole = true).apply {
        color = vec(1.0, 0.35, 0.45, 0.4)
        thickness = 2.0
    }
    val stroke = m.trace("P").apply {
        color = ink
        thickness = 3.5
    }
    val straight = fline {
        moveTo(545, 125)
        lineTo(545, 275)
    }
        .apply {
            color = faint
            caption = LineCaption("the middle,", 545.0, 285.0, size = 20.0, anchor = "middle", color = vec(1, 1, 1, 1))
        }
    drawn = [
        eight,
        stroke,
        straight,
        magnified().apply {
            color = ink
            thickness = 2.5
            caption =
                LineCaption("100× wider", 545.0, 308.0, size = 20.0, anchor = "middle", color = vec(1, 1, 1, 1))
        },
    ]
    says = "Over 120 units the pen strays at most **${stray().maxOf { abs(it.x("P") - 230) }.f3}** from straight."
}

controlGroup {
    slider("short bar", 40.0, 220.0, initialValue = short) {
        short = it
        build()
    }
}
displayOpen("controls")
build()

val start = AnimationClock.nowSeconds()
loop {
    val pose = m.at(m.angleAt((AnimationClock.nowSeconds() - start) / 5))
    lines(
        drawn + pose.drawing(width = 13.0),
        channel = "machine",
        w = 640.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, -30.0, 640.0, 480.0),
        sizePanel = true,
    )
    markdown("line", says)
    delay(16)
}
