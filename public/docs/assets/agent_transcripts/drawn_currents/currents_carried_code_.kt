import afield.simulation.flow.*

// a stream that goes round a corner, and an eddy waiting beyond it
val flow = currentAlong(
    fline {
        moveTo(60, 90)
        cubicTo(420, 40, 300, 330, 700, 250)
    },
    speed = 100,
    width = 60,
) + Eddy(520, 170, radius = 200, speed = -60)

val disc = fline { circle(130, 95, 46) }
val hues = [hexColor("#5b8fd6"), hexColor("#4fb3bf"), hexColor("#e9b63a"), hexColor("#dd7a35"), hexColor("#c8402f")]
val later =
    hues.indices.map { k ->
        flow.carry(k * 1.6)(disc).also {
            it.color = hues[k]
            it.filled = true
            it.stroked = false
        }
    }
val streams = flow.streamlines(Rect(0.0, 0.0, 760.0, 380.0), count = 26).onEach {
    it.color = vec(0.55, 0.68, 0.9, 0.45)
    it.thickness = 0.8
}
showPlane(streams + later, window = Rect(0.0, 0.0, 760.0, 380.0), width = 760, height = 380, padding = 0.0)

print("areas: " + later.joinToString { abs(it.area2D()).f1 })
