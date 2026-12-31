import afield.graphics.vulkan.util.WindowPointer
import afield.simulation.flow.*

val width = 80 // of a current, in window points
val speed = 170 // points a second

// two currents to begin with. Drag in the window to draw more
var strokes = [
    fline {
        moveTo(130, 620)
        cubicTo(120, 80, 560, 40, 610, 380)
        cubicTo(650, 700, 1030, 720, 1080, 170)
    },
    fline { circle(930, 480, 120) },
]
var pen = [vec(0, 0)]

// everything drawn, turned back at the edges of the window
val edge = fline { rect(4, 4, 1192, 752) }
fun flow() = strokes.map { currentAlong(it, speed, width) }.reduce { all, one -> all + one }.walledBy(edge)
prop(river) = flow()

// the shaders beneath read whatever `river` is now
currentHere("river") { river }

var drawing = false
WindowPointer(window, "river-pen") { p ->
    val here = vec(p.x, p.y)
    if (p.down && !drawing && p.inside) {
        drawing = true
        pen = [here]
    } else if (p.down && drawing && here.distance(pen.last()) > 12) {
        // the stroke so far is a current already, on top of the ones before it
        pen = pen + here
        if (pen.size == 3) strokes = strokes + polylineFrom(pen)
        if (pen.size > 3) strokes = strokes.dropLast(1) + polylineFrom(pen)
        if (pen.size > 2) river = flow()
    } else if (!p.down) drawing = false
}

controlGroup("river") {
    button("undo") { down ->
        if (down && strokes.size > 1) {
            strokes = strokes.dropLast(1)
            river = flow()
        }
    }
}
displayOpen("river")
