// a closed line through 26 random points
val random = java.util.Random(11)
val points = 26 { vec(random.nextDouble(620.0), random.nextDouble(380.0)) }
val tangle = hobbySplineFrom(points, closed = true)

val drawing = tangle.arrangement()
val side = drawing.twoColouring()!!
val inked =
    drawing.faces
        .filter { side[it.index] == 1 }
        .map { face ->
            face.outline.apply {
                filled = true
                stroked = false
                color = vec(0.96, 0.80, 0.42, 1.0)
            }
        }
tangle.thickness = 1.5
tangle.color = vec(0.96, 0.80, 0.42, 1.0)
lines(
    inked + tangle,
    w = 720.0,
    h = 460.0,
    fitToSize = true,
    framing = tangle.tightBounds2D().let { LinesFraming.Fixed(it.x - 5, it.y - 5, it.w + 10, it.h + 10) },
)
