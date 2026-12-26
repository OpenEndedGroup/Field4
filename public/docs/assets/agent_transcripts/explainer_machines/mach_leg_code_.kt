import afield.geometry.kinematics.*

// One leg of Theo Jansen's walking machines, from his published bar lengths. The page is three times his units.
val s = 3.0
val jansen = linkage {
    ground("O", 400, 130)
    ground("Y", 400 - 38 * s, 130 + 7.8 * s)
    crank("Z", about = "O", length = 15 * s)
    joint("X", "Z" to 50 * s, "Y" to 41.5 * s, side = Side.RIGHT)
    joint("W", "Z" to 61.9 * s, "Y" to 39.3 * s)
    joint("V", "Y" to 40.1 * s, "X" to 55.8 * s)
    joint("U", "V" to 39.4 * s, "W" to 36.7 * s, side = Side.RIGHT)
    joint("foot", "U" to 65.7 * s, "W" to 49 * s, side = Side.RIGHT)
    plate("Y", "X", "V")
    plate("W", "U", "foot")
}

// The same machine with its bars cut to fit wherever the pivots have been dragged.
fun rebuilt(at: Map<String, Vec2>) = linkage {
    ground("O", at["O"]!!)
    ground("Y", at["Y"]!!)
    crank("Z", about = "O", at = at["Z"]!!)
    joint("X", "Z", "Y", at = at["X"]!!)
    joint("W", "Z", "Y", at = at["W"]!!)
    joint("V", "Y", "X", at = at["V"]!!)
    joint("U", "V", "W", at = at["U"]!!)
    joint("foot", "U", "W", at = at["foot"]!!)
    plate("Y", "X", "V")
    plate("W", "U", "foot")
}

var m = jansen
var places = m.at(0.0).places
var turns = 0.0
var held = false
var steps = listOf<FLine>()
var says = ""

// The foot at 60 equal moments of a turn: pink while it is within 2 units of the ground, grey in the air.
fun footsteps() {
    val feet = m.poses(60).map { it["foot"] }
    val ground = feet.maxOf { it.y }
    val down = feet.map { it.y > ground - 2 * s }
    steps =
        feet.mapIndexed { i, p ->
            fline { circle(p.x, p.y, if (down[i]) 4.5 else 3.0) }
                .apply {
                    filled = true
                    color = if (down[i]) vec(1.0, 0.35, 0.45, 1.0) else vec(0.7, 0.75, 0.82, 0.8)
                }
        } +
            fline {
                moveTo(20, ground + 7)
                lineTo(660, ground + 7)
            }
                .apply {
                    color = vec(1.0, 1.0, 1.0, 0.4)
                    thickness = 2.0
                }
    says =
        m.lock
            ?: "The foot is on the ground for **${100 * down.count { it } / 60}%** of each turn, and lifts ${((ground - feet.minOf { it.y }) / s).f1} units."
}

fun drag(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) {
        held = true
        places = m.at(m.angleAt(turns)).places
    }
    if (e.handle != null) {
        places = places + (e.handle!! to vec(e.x, e.y))
        m = rebuilt(places)
        turns = 0.0
        footsteps()
    }
    if (e.phase == LinesDragEvent.Phase.END) held = false
}

footsteps()
controlGroup {
    button("Jansen's lengths") { down ->
        if (down) {
            m = jansen
            footsteps()
        }
    }
}
displayOpen("controls")

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 4
    last = now
    val pose = m.at(m.angleAt(turns))
    lines(
        steps + pose.drawing(width = 13.0),
        channel = "leg",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(22.0, 5.0, 496.0, 425.0),
        sizePanel = true,
        handles = pose.places.map { (name, p) -> LinesHandle.xy(name, p.x.d, p.y.d, radius = 13.0) },
        onDrag = ::drag,
    )
    markdown("foot", says)
    delay(16) // sixty pictures a second is plenty
}
