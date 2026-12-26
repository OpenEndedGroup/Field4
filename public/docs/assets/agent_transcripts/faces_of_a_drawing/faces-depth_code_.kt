val petals = 9 { i ->
    val a = 2 * PI * i / 9
    FLine().circle(80 * cos(a), 80 * sin(a), 120.0)
}
val drawing = petals.arrangement()

val night = vec(0.05, 0.08, 0.25, 1.0)
val dawn = vec(1.0, 0.82, 0.45, 1.0)
val rust = vec(0.85, 0.25, 0.15, 1.0)
fun ramp(t: Double) = if (t < 0.5) night * (1 - 2 * t) + rust * (2 * t) else rust * (2 - 2 * t) + dawn * (2 * t - 1)

fun paint(value: (LineArrangement.Face) -> Double): List<FLine> {
    val low = drawing.faces.minOf(value)
    val high = drawing.faces.maxOf(value)
    return drawing.faces.map { face ->
        face.outline.copy {
            filled = true
            thickness = 1.0
            color = ramp((value(face) - low) / (high - low))
        }
    }
}

// depth: how many edges you cross to get in from the outside
val byDepth = paint { it.depth.toDouble() }
val byArea = paint { -ln(it.area) }
lines(byDepth + (byArea + vec(430.0, 0.0)), w = 860.0, h = 420.0, fitToSize = true)
