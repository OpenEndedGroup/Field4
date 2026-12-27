import afield.geometry.kinematics.*

// Five drawings cut into strips and printed as one, and a striped sheet to slide over them. One unit is a millimetre.
val count = 5
val strip = 0.6
val page = Rect(0.0, 0.0, 112.0, 92.0)
val dark = vec(0.03, 0.04, 0.08, 1.0)
val pale = vec(1.0, 0.86, 0.52, 1.0)

// the drawings.
// A chain of limbs from `from`. Each has an angle from straight down in degrees, a length and a width.
fun chain(from: Vec2, vararg limbs: List<Double>): List<Pair<Vec2, FLine>> {
    var at = from
    return limbs.map { (angle, length, width) ->
        val a = at
        at = a + vec(sin(angle * PI / 180), cos(angle * PI / 180)) * length
        at to bar(a, at, width, pale)
    }
}

// Somebody walking, `t` of the way through one step. Both legs are in one ink, so one step is enough for a loop.
fun person(t: Double): List<FLine> {
    val hip = vec(56, 0)
    val shoulder = vec(58.5, -22)
    val legs =
        [PI * t, PI * t + PI].flatMap { phase ->
            val thigh = 27 * sin(phase) + 4
            val shin = thigh - 8 - 58 * max(0.0, cos(phase + 0.5)).pow(1.6)
            chain(hip, [thigh, 18.6, 7.5], [shin, 17.7, 6.0], [shin + 86 - 22 * max(0.0, -sin(phase)), 7.0, 4.5])
        }
    val arms =
        [PI * t, PI * t + PI].flatMap { phase ->
            chain(shoulder, [-24 * sin(phase), 12.0, 4.5], [26 - 24 * sin(phase), 12.0, 4.0])
        }
    val head = fline {
        circle(60, -32.5, 6)
        filled = true
    }
    // The lower foot stands on the ground.
    return ((legs + arms).map { it.second } + bar(hip, shoulder, 10.0, pale) + head) +
        vec(0, 81.5 - legs.maxOf { it.first.y })
}

// The walker from "Machines that draw": four of Theo Jansen's legs on one crank.
val jansen = linkage {
    ground("O", 0, 0)
    ground("Y", -38, 7.8)
    crank("Z", about = "O", length = 15)
    joint("X", "Z" to 50, "Y" to 41.5, side = Side.RIGHT)
    joint("W", "Z" to 61.9, "Y" to 39.3)
    joint("V", "Y" to 40.1, "X" to 55.8)
    joint("U", "V" to 39.4, "W" to 36.7, side = Side.RIGHT)
    joint("foot", "U" to 65.7, "W" to 49, side = Side.RIGHT)
}
fun machine(t: Double): List<FLine> {
    val poses = [PI * t, PI * t + PI].flatMap { [1.0 to jansen.at(it), -1.0 to jansen.at(PI - it)] }
    val lowest = poses.maxOf { it.second.y("foot") }
    return poses.flatMap { (side, pose) -> pose.drawing(width = 3.5, pen = null) * vec(0.62 * side, 0.62) } +
        vec(56, 82.5 - 0.62 * lowest)
}

fun printed(drawing: (Double) -> List<FLine>) = barrierGrid(count { drawing(it.toDouble() / count) }, strip, page, pale)

val pictures = [printed(::person), printed(::machine)]
var grid = pictures[0]
var at = 0.0
var speed = 5.0
var striped = true

controlGroup("picture") { keys("person", "machine") { key, down -> if (down) grid = pictures[key] } }
controlGroup {
    slider("strips a second", 0.0, 12.0, step = 0.5, initialValue = speed) { speed = it }
    checkbox("striped sheet", initialValue = true) { striped = it }
    button("save both sheets to print") { down -> if (down) save() }
}

fun sheet(area: Rect) = fline {
    rect(area)
    filled = true
    color = dark
}
fun bars(at: Double, over: Rect = page) = grid.bars(at, over = over).apply { color = dark }

// Two pages in millimetres, for paper and for clear film.
val folder = FileManager.current()
fun save() {
    val pages = [
        "picture.svg" to [sheet(page), grid.picture],
        "stripes.svg" to [bars(0.0, over = Rect(-10.0, -8.0, 132.0, 108.0))],
    ]
    val files = pages.map { (name, drawing) ->
        folder.path("%document/$name").toFile().apply { writeText(drawToSVGPage(drawing + vec(14, 14), 140.0, 120.0)) }
    }
    markdown("saved", "Print both at 100%, the stripes on clear film:\n\n" + files.joinToString("\n") { "- `$it`" })
}

// Dragging slides the sheet by hand.
var held = false
var grab = 0.0
fun drag(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) grab = at - e.x / strip
    at = grab + e.x / strip
    held = e.phase != LinesDragEvent.Phase.END
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) at += speed * (now - last)
    last = now
    val shown = if (striped) [sheet(page), grid.picture, bars(at)] else [sheet(page), grid.picture]
    lines(
        shown,
        channel = "walk",
        w = 560.0,
        h = 460.0,
        fitToSize = true,
        framing = LinesFraming.fixed(0.0, 0.0, page.w, page.h),
        sizePanel = true,
        onDrag = ::drag,
    )
    markdown(
        "sheet",
        if (striped) "Drawing **${at.mod(count.toDouble()).toInt() + 1}** of $count is under the slits."
        else "All $count drawings at once.",
    )
    delay(16)
}
