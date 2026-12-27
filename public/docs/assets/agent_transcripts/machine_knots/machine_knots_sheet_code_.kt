import afield.geometry.kinematics.*
import afield.geometry.leaper.plotterSvg

val places = 7
val step = 2
val pin = vec(-45, -260)

val m = linkage {
    ground("O", 0, 0)
    ground("C", 100, 0)
    crank("A", about = "O", length = 180)
    joint("B", "A" to 131.6, "C" to 170.8, side = Side.RIGHT)
    pen("P", on = "A" to "B", along = 0.625, off = 1.295)
}

fun Vec2.turned(a: Double) = vec(x * cos(a) - y * sin(a), x * sin(a) + y * cos(a))

val rope = cubicSplineFrom(
    (60 * places) { i ->
        val t = i / 60.0
        (m.at(m.angleAt(t))["P"] - pin).turned(2 * PI * step * t / places)
    },
    closed = true,
)

// The outline of every band: one closed stroke for each stretch of rope between two places where it goes under.
val outlines = rope.arrangement().weave(gap = 4, width = 11).lines.onEach {
    it.filled = false
    it.stroked = true
    it.thickness = 1.6
    it.color = hexColor("#16324f")
}
val file = java.io.File(System.getProperty("java.io.tmpdir"), "knot.svg")
file.writeText(plotterSvg(outlines, widthMm = 210.0, heightMm = 210.0))
print("${outlines.size} strokes in $file")

val middle = rope.tightBounds2D()
val side = max(middle.w, middle.h) + 40.0
val left = middle.x + middle.w / 2 - side / 2
val top = middle.y + middle.h / 2 - side / 2
val paper = fline {
    rect(left, top, side, side)
}
    .apply {
        filled = true
        stroked = false
        color = hexColor("#f7f1e3")
    }
lines([paper] + outlines, w = 640.0, h = 640.0, framing = LinesFraming.fixed(left, top, side, side), sizePanel = true)
