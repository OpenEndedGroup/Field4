// a grid of squares around 0, and what each formula does to it
val grid =
    (-10..10).flatMap { k ->
        val at = k / 5.0 + 0.0001 // just off the axes, where some of these jump
        val shade = if (k % 5 == 0) vec(1.0, 0.7, 0.35, 1.0) else vec(0.55, 0.8, 1.0, 0.7)
        [
            fline {
                moveTo(at, -2)
                lineTo(at, 2)
                color = shade
            },
            fline {
                moveTo(-2, at)
                lineTo(2, at)
                color = shade
            },
        ]
    }
val view = Rect(-3.0, -3.0, 6.0, 6.0)
fun after(f: (Complexd) -> Complexd) = grid.through(complexMap(map = f), within = view)

showPlaneGrid(
    "z" to grid,
    "z * z" to after { z -> z * z },
    "1 / z" to after { z -> 1 / z },
    "(z - 1) / (z + 1)" to after { z -> (z - 1) / (z + 1) },
    "z.exp()" to after { z -> z.exp() },
    "z.ln()" to after { z -> z.ln() },
    "z.sin()" to after { z -> z.sin() },
    "z + 1 / z" to after { z -> z + 1 / z },
    columns = 4,
    cellWidth = 210,
    cellHeight = 210,
    padding = 0.0,
    window = view,
    yUp = true,
)
