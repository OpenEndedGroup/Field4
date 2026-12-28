import afield.geometry.kinematics.*

// Three bars and a pen. Drag any pivot, and the bars are cut to fit.
fun machine(at: Map<String, Vec2>) = linkage {
    ground("O", at["O"]!!)
    ground("C", at["C"]!!)
    crank("A", about = "O", at = at["A"]!!)
    joint("B", "A", "C", at = at["B"]!!)
    pen("P", on = "A" to "B", at = at["P"]!!)
}

var m = machine(
    ["O" to vec(235, 310), "C" to vec(345, 310), "A" to vec(400, 420), "B" to vec(530, 357), "P" to vec(394, 214)]
        .toMap(),
)
val pieces = 96
var knot = m.trace("P", pieces)
var turns = 0.0
var held = false

fun drag(e: LinesDragEvent) {
    held = e.phase != LinesDragEvent.Phase.END
    val name = e.handle ?: return
    m = machine(m.at(m.angleAt(turns)).places + (name to vec(e.x, e.y)))
    knot = m.trace("P", pieces)
    turns = 1.0 // the rope is all there, and the crank starts from where it is
}

val cream = hexColor("#f3e6c4")
val width = 17.0
var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 6
    last = now

    val pose = m.at(m.angleAt(turns))
    knot.color = cream
    val plan = knot.arrangement().weave(gap = 4, width = width)

    // How far round the knot the pen is, and whether it is over or under at the crossing nearest to it.
    val at = (turns % 1.0) * pieces
    fun apart(t: Float) = abs(t - at).let { min(it, pieces - it) }
    val near = plan.crossings.minByOrNull { x -> ([x.top] + x.under).minOf { apart(it.at) } }
    val under = near != null && near.under.any { apart(it.at) < apart(near.top.at) }

    // On the first turn there is only the rope laid so far, woven the way the finished knot will be.
    val bands =
        if (turns >= 1 || !m.turnsFully) plan.lines
        else {
            val laid = knot.trim(0f, knot.cursor().apply { setT(at.toFloat()) }.location()?.distance ?: 0f)
            laid.color = cream
            laid
                .arrangement()
                .weave(gap = 4, width = width) { x ->
                    val meant = plan.crossings.minBy { it.point.distance(x.point) }
                    val firstOver = meant.top.at < meant.under.first().at
                    if ((x.passes[0].at < x.passes[1].at) == firstOver) 0 else 1
                }
                .lines
        }
    val (above, below) = bands.partition { under && it.contains2D(near!!.point) }
    val pen = fline {
        circle(pose.x("P"), pose.y("P"), 9)
    }
        .apply {
            filled = true
            color = vec(1.0, 0.35, 0.45, 1.0)
        }
    val plate = polylineFrom(["A", "B", "P"].map { pose[it] }, closed = true).apply {
        filled = true
        color = vec(0.36, 0.62, 0.86, 0.25)
    }
    lines(
        below + pen + above + plate + pose.drawing(width = 13.0, pen = null, fade = 0.75),
        channel = "machine",
        w = 640.0,
        h = 540.0,
        framing = LinesFraming.fixed(20.0, 80.0, 560.0, 472.0),
        sizePanel = true,
        handles = pose.places.map { (name, p) -> LinesHandle.xy(name, p.x.d, p.y.d, radius = 14.0) },
        onDrag = ::drag,
    )
    markdown(
        "knot",
        if (!m.turnsFully) "The bars are cut too short for the crank to get all the way round."
        else
            when (plan.crossings.size) {
                3 -> "Three crossings: a **trefoil**."
                0 -> "No crossings: just a loop."
                1 -> "One crossing: pull it and it falls open."
                else -> "${plan.crossings.size} crossings."
            },
    )
}
