import afield.geometry.kinematics.*

// Where the pivots are. Drag any of them and the bars are cut to fit.
var places =
    ["O" to vec(215, 265), "A" to vec(262, 225), "B" to vec(385, 130), "C" to vec(465, 265), "P" to vec(300, 85)]
        .toMap()

fun machine() = linkage {
    ground("O", places["O"]!!)
    ground("C", places["C"]!!)
    crank("A", about = "O", at = places["A"]!!)
    joint("B", "A", "C", at = places["B"]!!)
    pen("P", on = "A" to "B", at = places["P"]!!)
}

val ink = vec(1.0, 0.35, 0.45, 1.0)
var m = machine()
var path = m.trace("P")
var turns = 0.0
var held = false

// Pressing stops the crank. Moving a pivot builds the machine again around where everything is now.
fun drag(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) {
        held = true
        places = m.at(m.angleAt(turns)).places
    }
    if (e.handle != null) {
        places = places + (e.handle!! to vec(e.x, e.y))
        m = machine()
        turns = 0.0
        path = m.trace("P")
    }
    if (e.phase == LinesDragEvent.Phase.END) held = false
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 4
    last = now

    val pose = m.at(m.angleAt(turns))
    path.color = ink
    path.thickness = 3.0
    lines(
        [path] + pose.drawing(width = 14.0),
        channel = "machine",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(100.0, 30.0, 420.0, 360.0),
        sizePanel = true,
        handles = pose.places.map { (name, p) -> LinesHandle.xy(name, p.x.d, p.y.d, radius = 14.0) },
        onDrag = ::drag,
    )
    markdown("crank", m.lock ?: "The crank goes all the way round.")
    delay(16) // sixty pictures a second is plenty
}
