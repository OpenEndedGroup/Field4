import afield.geometry.marbling.*
import afield.simulation.flow.*

val inks = [hexColor("#16324f"), hexColor("#c8402f"), hexColor("#e9b63a"), hexColor("#f6efdf")]
val drops = marbling(720, 420, paper = hexColor("#f4ead2")) { sprinkle(200, radius = 18, colors = inks, seed = 5) }

// where to draw: a sheet on the canvas, to the right of the picture
val corner = vec(frame.x + 860, frame.y)

fun pour() {
    val flow =
        notation.strokes
            .map { stroke ->
                currentAlong(stroke.toFLine() - corner, speed = 110, width = 36)
            }
            .fold(Current([])) { all, one -> all + one }
    val ink = marbling(720, 420, paper = drops.paper) {
        steps += drops.steps
        add(flow.carry(2.5))
    }
    showPlane(ink.lines(), window = ink.sheet, width = 720, height = 420, padding = 0.0)
    print("${notation.strokes.size} strokes, $flow")
}
notation("sheet") {
    roughness = 0.0
    rect(corner.x, corner.y, 720, 420, label = "draw here")
}
notation.onStroke { pour() }
pour()
