import afield.geometry.marbling.*

val inks = [hexColor("#c8402f"), hexColor("#e9b63a"), hexColor("#2f7f78"), hexColor("#16324f"), hexColor("#f6efdf")]
var ink = 0
var tool = "drop"

val bath = marbling(560, 400, paper = hexColor("#f6efdf")) {
    sprinkle(220, radius = 19, colors = inks, seed = 3)
}

// draw what is on the bath, and what the hand is doing now, if anything
fun draw(doing: MarblingMap? = null) {
    val sheet = marbling(560, 400, paper = bath.paper) {
        steps += bath.steps
        if (doing != null) add(doing)
    }
    lines(
        sheet.lines(tolerance = if (doing == null) 0.08 else 0.4),
        channel = "bath",
        w = 560.0,
        h = 400.0,
        framing = LinesFraming.Fixed(0.0, 0.0, 560.0, 400.0),
        onDrag = ::touch,
    )
}

var path = [vec(0, 0)]
fun touch(e: LinesDragEvent) {
    val here = vec(e.x, e.y)
    path = if (e.phase == LinesDragEvent.Phase.START) [here] else path + here
    val from = path.first()
    val pull = here - from
    val step = when (tool) {
        // press, and pull outwards for a bigger drop
        "drop" -> Drop(from, 12.0 + pull.length(), inks[ink])
        // pull the comb the way you want the ink to go
        "comb" -> Comb(pull, spacing = 40.0, through = from)
        // pull sideways to wind it up
        "swirl" -> Swirl(from, angle = pull.x / 40.0, radius = 70.0)
        else -> Stylus(path, radius = 16.0)
    }
    if (e.phase == LinesDragEvent.Phase.END) {
        bath.add(step)
        draw()
    } else draw(step)
}

controlGroup("tools") {
    keys("drop", "comb", "swirl", "stick") { key, down -> if (down) tool = ["drop", "comb", "swirl", "stick"][key] }
    keys("red", "gold", "teal", "undo") { key, down ->
        if (down && key < 3) ink = key
        if (down && key == 3) {
            bath.steps.removeLastOrNull()
            draw()
        }
    }
}
draw()
displayOpen("tools")
displayOpen("bath")
