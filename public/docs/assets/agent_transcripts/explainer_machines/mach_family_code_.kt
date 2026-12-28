import afield.geometry.kinematics.*

var places = ["O" to vec(205, 285), "A" to vec(238, 260), "B" to vec(362, 185), "C" to vec(385, 290)].toMap()

// A plate riding on the bar A–B, drilled with 63 holes: 9 along the bar, 7 across it.
val holes = 7 { row -> 9 { col -> -0.3 + 0.2 * col to -0.35 + 0.2 * row } }.flatten()

fun machine() = linkage {
    ground("O", places["O"]!!)
    ground("C", places["C"]!!)
    crank("A", about = "O", at = places["A"]!!)
    joint("B", "A", "C", at = places["B"]!!)
    for ((k, hole) in holes.withIndex()) pen("hole $k", on = "A" to "B", along = hole.first, off = hole.second)
}

fun ink(k: Int, alpha: Double) = okhsl(20.0 + 38.0 * (k % 9), 0.9, 0.52 + 0.05 * (k / 9), alpha)

// Every hole's curve, all the way round. The chosen one is drawn heavily.
var chosen = 40
fun curves() =
    holes.indices.map { k ->
        m.trace("hole $k", pieces = 32).apply {
            thickness = if (k == chosen) 5.0 else 1.3
            color = ink(k, if (k == chosen) 1.0 else 0.75)
        }
    }

var m = machine()
var paths = curves()
var turns = 0.0
var held = false

fun drag(e: LinesDragEvent) {
    val pose = m.at(m.angleAt(turns))
    if (e.phase == LinesDragEvent.Phase.START) {
        held = true
        places = pose.places
        // A press away from the pivots picks the nearest hole.
        if (e.handle == null) chosen = holes.indices.minBy { pose["hole $it"].distance(vec(e.x, e.y)) }
    }
    if (e.handle != null) {
        places = places + (e.handle!! to vec(e.x, e.y))
        m = machine()
        turns = 0.0
    }
    paths = curves()
    if (e.phase == LinesDragEvent.Phase.END) held = false
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 6
    last = now

    val pose = m.at(m.angleAt(turns))
    val pins =
        holes.indices.map { k ->
            val at = pose["hole $k"]
            fline { circle(at.x, at.y, if (k == chosen) 6.0 else 2.6, segments = if (k == chosen) 0 else 8) }
                .apply {
                    filled = true
                    color = ink(k, 1.0)
                }
        }
    val plate = polylineFrom([0, 8, 62, 54].map { pose["hole $it"] }, closed = true).apply {
        filled = true
        color = vec(0.36, 0.62, 0.86, 0.18)
    }
    lines(
        [plate] + paths + pose.drawing(width = 12.0, pen = null) + pins,
        channel = "family",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(20.0, 30.0, 455.0, 390.0),
        sizePanel = true,
        handles = ["O", "A", "B", "C"].map { LinesHandle.xy(it, pose.x(it), pose.y(it), radius = 14.0) },
        onDrag = ::drag,
    )
    delay(16)
}
