import afield.geometry.marbling.*
import afield.simulation.flow.*

val sheet = Rect(0.0, 0.0, 640.0, 420.0)
val inks = [hexColor("#16324f"), hexColor("#c8402f"), hexColor("#e9b63a"), hexColor("#f6efdf")]
val drops = marbling(640, 420, paper = hexColor("#f4ead2")) { sprinkle(130, radius = 21, colors = inks, seed = 3) }

val eddies = [Eddy(190, 200, radius = 170, speed = 90), Eddy(400, 230, radius = 150, speed = -80)].toMutableList()
val drawn = mutableListOf<Current>()
var seconds = 2.0
var pen = [vec(0, 0)]

fun current() = drawn.fold(Current(eddies)) { all, one -> all + one }

fun draw(extra: Current? = null, rough: Boolean = false) {
    val now = if (extra == null) current() else current() + extra
    val ink =
        marbling(640, 420, paper = drops.paper) {
            steps += drops.steps
            add(now.carry(seconds))
        }.lines(tolerance = if (rough) 0.5 else 0.12)

    val marks = eddies.map { e ->
        fline {
            circle(e.x, e.y, e.radius)
            circle(e.x, e.y, 4)
            // the velocity where this eddy is fastest: pull its tip to change it
            moveTo(e.x + e.radius * Eddy.FASTEST, e.y)
            lineTo(e.x + e.radius * Eddy.FASTEST, e.y + e.speed)
            circle(e.x + e.radius * Eddy.FASTEST, e.y + e.speed, 5)
            color = vec(0, 0, 0, 0.75)
            thickness = 1.5
        }
    }
    val handles =
        eddies.indices.flatMap { k ->
            val e = eddies[k]
            [
                LinesHandle.xy("middle $k", e.x, e.y, priority = 2, radius = 14.0),
                LinesHandle.xy("speed $k", e.x + e.radius * Eddy.FASTEST, e.y + e.speed, priority = 3, radius = 14.0),
                LinesHandle.xy("edge $k", e.x - e.radius, e.y, priority = 1, radius = 14.0),
            ]
        }
    lines(
        ink + marks,
        channel = "pool",
        w = sheet.w,
        h = sheet.h,
        sizePanel = true,
        framing = LinesFraming.Fixed(0.0, 0.0, sheet.w, sheet.h),
        handles = handles,
        onDrag = ::touch,
    )
}

fun touch(e: LinesDragEvent) {
    val here = vec(e.x, e.y)
    val done = e.phase == LinesDragEvent.Phase.END
    val k = e.handle?.substringAfter(' ')?.toInt()
    if (k != null) {
        val old = eddies[k]
        eddies[k] = when (e.handle!!.substringBefore(' ')) {
            "middle" -> old.at(here)
            "speed" -> old.copy(speed = here.y - old.y)
            else -> old.copy(radius = max(20.0, here.distance(old.center).d))
        }
        draw(rough = !done)
        return
    }
    // anywhere else, draw a current
    pen = if (e.phase == LinesDragEvent.Phase.START) [here] else pen + here
    if (pen.size < 3) return
    val stroke = currentAlong(polylineFrom(pen), speed = 110, width = 36)
    if (done) drawn += stroke
    draw(if (done) null else stroke, rough = !done)
}

controlGroup("time") {
    slider("seconds", min = 0.0, max = 6.0, initialValue = seconds) {
        seconds = it
        draw()
    }
    button("clear") { down ->
        if (down) {
            drawn.clear()
            draw()
        }
    }
}
draw()
displayOpen("time")
displayOpen("pool")
