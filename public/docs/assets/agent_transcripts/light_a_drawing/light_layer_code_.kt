/*
Stop the house and run this one, then press Alt+D and draw around the tree. Black and
grey marks are walls, coloured ones are lamps, and coloured ones with their opacity
turned down are glass.
*/
import afield.ui.notation.NotationBuilder

val sheet = Rect(1240.0, 40.0, 900.0, 600.0)

// something to start from: a tree under a moon, with a lantern in its branches
fun NotationBuilder.branch(at: Vec2, angle: Double, length: Double, depth: Int) {
    val end = vec(at.x + cos(angle) * length, at.y + sin(angle) * length)
    val bend = vec((at.x + end.x) / 2 + length * 0.06 * sin(depth * 2.0), (at.y + end.y) / 2)
    strokeWidth = [2.0, 2.0, 2.5, 3.5, 6.0][depth]
    stroke([at, bend, end])
    if (depth == 0) return
    branch(end, angle - 0.45 - 0.05 * depth, length * 0.74, depth - 1)
    branch(end, angle + 0.38 + 0.04 * depth, length * 0.7, depth - 1)
}
notation {
    branch(vec(1630, 600), -1.62, 140.0, 4)
    strokeWidth = 3.0
    line([vec(1270, 604), vec(2110, 604)])
    ellipse(1970, 90, 70, 70, stroke = "#ffd8a8", fill = "#ffd8a8")
    ellipse(1570, 470, 18, 24, stroke = "#ff6b6b", fill = "#ff6b6b")
    rect(1780, 330, 14, 200, stroke = "#4dabf7", fill = "#4dabf7", opacity = 40)
}

// a little light from the sky, so that a shadow is not black
light.scene.ambient = vec(0.09, 0.13, 0.26)
loop { light.draw { marks(notation.marks, brightness = 14, within = sheet) } }
