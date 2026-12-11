// the largest |field| on the rectangle's outline, binned by distance to the nearest corner in cells
fun rectangle(x: Double, y: Double): Double {
    val qx = abs(x - 0.04) - 0.57
    val qy = abs(y - 0.05) - 0.52
    return hypot(max(qx, 0.0), max(qy, 0.0)) + min(max(qx, qy), 0.0)
}
val n = 16
val cell = 2.0 / n
val corners = [vec(-0.53, -0.47), vec(0.61, -0.47), vec(0.61, 0.57), vec(-0.53, 0.57)]
val outline =
    (0 until 1600).map { k ->
        val a = corners[k / 400]
        val b = corners[(k / 400 + 1) % 4]
        val t = (k % 400) / 400.0
        vec(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
    }
val snapOff = RbfSdfReconstruction2D(::rectangle, -1.0, 1.0, -1.0, 1.0, n, n, flatTolerance = 0.0)
val snapOn = rbfSdfReconstruction2D(::rectangle, extent = 1.0, n = n)
val bins = (0 until 8).map { it * 0.5 + 0.25 }
fun worst(field: RbfSdfReconstruction2D) = bins.map { mid ->
    outline
        .filter { p ->
            abs(corners.minOf { hypot((p.x - it.x).toDouble(), (p.y - it.y).toDouble()) } / cell - mid) < 0.25
        }
        .maxOf { abs(field(it.x.toDouble(), it.y.toDouble())) }
}
val chart = Chart(
    "rectangle, 16 cells: edge error by distance from the corner",
    "cells from the nearest corner",
    "largest |field|",
    null,
)
chart.line("RBF only (flatTolerance = 0)", bins, worst(snapOff))
chart.line("with tangent-line snap (default)", bins, worst(snapOn))
showChart(chart, channel = "edge")
