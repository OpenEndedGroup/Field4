import afield.geometry.marbling.*
import afield.media.image.*

val girl =
    transportDensity(imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear().resize(384, 452))
val rows =
    (0 until 150).map { k ->
        fline {
            moveTo(0, (k + 0.5) * 452 / 150)
            lineTo(384, (k + 0.5) * 452 / 150)
            color = vec(1.0, 0.94, 0.84, 1.0)
        }
    }

var twist = 2.4
var pull = 26.0
fun draw() {
    // The picture is one map among others: wind up her turban, then draw a comb down through everything.
    val swirl = Swirl(vec(235, 70), angle = twist, radius = 70.0)
    val comb = Comb(vec(0, pull), spacing = 64.0)
    val drawn = rows.inkThrough(girl then swirl then comb, width = 0.62, tolerance = 0.15)
    val sheet = fline {
        rect(-10.0, -40.0, 404.0, 532.0)
        filled = true
        stroked = false
        color = vec(0.04, 0.04, 0.06, 1.0)
    }
    showPlane([sheet] + drawn, window = Rect(-10.0, -40.0, 404.0, 532.0), width = 760, height = 1000, padding = 0.0)
}
controlGroup("then") {
    slider("twist", min = -6.0, max = 6.0, initialValue = twist) {
        twist = it
        draw()
    }
    slider("pull", min = 0.0, max = 60.0, initialValue = pull) {
        pull = it
        draw()
    }
}
draw()
