import afield.geometry.kinematics.*

// Jansen's leg about an axle at (0, 0), in his units, y down.
val leg = linkage {
    ground("O", 0, 0)
    ground("Y", -38, 7.8)
    crank("Z", about = "O", length = 15)
    joint("X", "Z" to 50, "Y" to 41.5, side = Side.RIGHT)
    joint("W", "Z" to 61.9, "Y" to 39.3)
    joint("V", "Y" to 40.1, "X" to 55.8)
    joint("U", "V" to 39.4, "W" to 36.7, side = Side.RIGHT)
    joint("foot", "U" to 65.7, "W" to 49, side = Side.RIGHT)
    plate("Y", "X", "V")
    plate("W", "U", "foot")
}

var pairs = 3
var speed = 0.35

// Leg i of the pairs, with the crank at `angle`. Odd legs are the mirror image, on the same crank pin.
fun pose(i: Int, angle: Double): Pose {
    val a = angle + 2 * PI * (i / 2) / pairs
    return leg.at(if (i % 2 == 0) a else PI - a)
}
fun side(i: Int) = if (i % 2 == 0) 1.0 else -1.0
fun footX(i: Int, angle: Double) = side(i) * pose(i, angle).x("foot")
fun footY(i: Int, angle: Double) = pose(i, angle).y("foot")
fun lowest(angle: Double) = (0 until 2 * pairs).maxBy { footY(it, angle) }

var angle = 0.0
var x = 0.0
val prints: MutableList<Double> = []
var planted = -1

// The lowest foot stays where it is on the ground, so the body moves by as much as that foot moves back.
fun advance(by: Double) {
    val foot = lowest(angle)
    if (foot != planted) prints += x + footX(foot, angle)
    planted = foot
    x -= footX(foot, angle + by) - footX(foot, angle)
    angle += by
}

controlGroup {
    slider("pairs of legs", 1.0, 5.0, step = 1.0, initialValue = 3.0) {
        pairs = it.toInt()
        prints.clear()
        planted = -1
    }
    slider("turns a second", 0.0, 1.0, initialValue = speed) { speed = it }
}
displayOpen("controls")

val zoom = 2.3
var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    val turn = 2 * PI * speed * min(0.1, now - last)
    last = now
    repeat(8) { advance(turn / 8) }

    // The camera follows the body along, and the ground stays put, so the body rides up and down on its feet.
    val level = 330.0
    val height = footY(lowest(angle), angle)
    fun place(l: FLine, mirror: Double) = l.transform {
        vec(320 + zoom * mirror * it.x, level + zoom * (it.y - height), 0)
    }
    val machine =
        (2 * pairs - 1 downTo 0).flatMap { i ->
            val deep = 1.0 - 0.75 * (i / 2) / pairs
            pose(i, angle).drawing(width = 5.0, fade = deep).map { place(it, side(i)) }
        }
    val ground = fline {
        moveTo(10, level + 6)
        lineTo(630, level + 6)
    }
        .apply {
            color = vec(0.6, 0.65, 0.72, 1.0)
            thickness = 3.0
        }
    val ticks = fline {
        for (k in -3..3) {
            val at = 320 + zoom * (40 * (k + floor(x / 40)) - x)
            if (at < 20 || at > 628) continue
            moveTo(at, level + 8)
            lineTo(at - 8, level + 20)
        }
    }
        .apply {
            color = vec(0.6, 0.65, 0.72, 0.6)
            thickness = 2.0
        }
    val marks =
        prints.takeLast(60).map { p ->
            fline { circle(320 + zoom * (p - x), level + 6, 5) }
                .apply {
                    filled = true
                    color = vec(1.0, 0.35, 0.45, 1.0)
                }
        }
    lines(
        [ground, ticks] + marks.filter { it.center().x in 15f..625f } + machine,
        channel = "walker",
        w = 640.0,
        h = 375.0,
        framing = LinesFraming.fixed(30.0, 30.0, 580.0, 340.0),
        sizePanel = true,
    )
    delay(16)
}
