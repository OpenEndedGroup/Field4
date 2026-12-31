import afield.simulation.flow.*

val river = fline {
    moveTo(60, 330)
    cubicTo(220, 20, 380, 60, 420, 240)
    cubicTo(450, 400, 620, 400, 700, 120)
}
val current = currentAlong(river, speed = 100, width = 44)
val sheet = Rect(0.0, 0.0, 760.0, 440.0)

val night = fline {
    rect(sheet)
    filled = true
    stroked = false
    color = hexColor("#0c1220")
}
// where the lines crowd together the flow is fast
val streams = current.streamlines(sheet, count = 40).onEach {
    it.color = vec(0.45, 0.62, 0.85, 0.7)
    it.thickness = 1.0
}
// and where a grain of dust would go in the next third of a second
val drifts =
    (0..18)
        .flatMap { i -> (0..11).map { j -> current.path(vec(20 + i * 40, j * 40), 0.33) } }
        .onEach {
            it.color = hexColor("#ffb35c")
            it.thickness = 2.4
        }
showPlane([night] + streams + drifts, window = sheet, width = 760, height = 440, padding = 0.0)

// how well it does what was asked, all along the line
val measured =
    (0..200).map { k ->
        val p = river.cursor().setD(river.length() * k / 200).position()
        current.velocity(vec(p.x, p.y)).length()
    }
print("asked for 100 along the line, and got ${measured.min().f1} to ${measured.max().f1}")
