import afield.geometry.kinematics.*

// change these: how many places, what the paper turns about, and how thick the rope is
val places = 6
val pin = vec(170, 40)
val thick = 8.0

val m = linkage {
    ground("O", 0, 0)
    ground("C", 100, 0)
    crank("A", about = "O", length = 180)
    joint("B", "A" to 131.6, "C" to 170.8, side = Side.RIGHT)
    pen("P", on = "A" to "B", along = 0.625, off = 1.295)
}

tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

fun Vec2.turned(a: Double) = vec(x * cos(a) - y * sin(a), x * sin(a) + y * cos(a))

fun ropes(step: Int): List<FLine> {
    val count = gcd(places, step)
    val rounds = places / count
    return count { k ->
        cubicSplineFrom(
            (60 * rounds) { i ->
                val t = i / 60.0
                (m.at(m.angleAt(t))["P"] - pin).turned(2 * PI * (k + step * t) / places)
            },
            closed = true,
        )
    }
}

val inks = ["#f2c879", "#5fb3a8", "#e0705a", "#8aa2e0", "#c98bc4", "#a9bf6a"].map { hexColor(it) }
val sheet = places { step ->
    val ropes = ropes(step).onEachIndexed { k, rope -> rope.color = inks[k % inks.size] }
    val weave = ropes.arrangement().weave(gap = 3, width = thick)
    val at = vec(560.0 * (step % 3), 600.0 * (step / 3))
    val name = fline {
        circle(at.x, at.y + 285, 0.1)
    }
        .apply {
            caption = LineCaption(
                "step $step: ${ropes.size} rope${if (ropes.size == 1) "" else "s"}, ${weave.crossings.size} crossings",
                at.x.d,
                at.y + 285.0,
                size = 34.0,
                anchor = "middle",
                color = vec(1, 1, 1, 0.85),
            )
        }
    weave.lines.map { it + at } + name
}
lines(
    sheet.flatten(),
    w = 1080.0,
    h = 778.0,
    framing = LinesFraming.fixed(-280.0, -280.0, 1680.0, 1210.0),
    sizePanel = true,
)
