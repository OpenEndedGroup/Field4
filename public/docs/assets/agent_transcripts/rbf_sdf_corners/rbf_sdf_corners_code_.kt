// a rectangle's signed distance, negative inside, sampled on a coarse 10 x 10 grid over [-1, 1]²
fun rectangle(x: Double, y: Double): Double {
    val qx = abs(x - 0.04) - 0.57
    val qy = abs(y - 0.05) - 0.52
    return hypot(max(qx, 0.0), max(qy, 0.0)) + min(max(qx, qy), 0.0)
}
val n = 10
val field = rbfSdfReconstruction2D(::rectangle, extent = 1.0, n = n)
val marched = generateIsoContours(::rectangle, -1.0, 1.0, -1.0, 1.0, n, n, 0.0)
val rebuilt = generateIsoContours({ x, y -> field(x, y) }, -1.0, 1.0, -1.0, 1.0, 8 * n, 8 * n, 0.0)

fun outline(contours: List<List<Vec2>>, color: Vec4) =
    contours
        .filter { it.size >= 2 }
        .map { c ->
            polylineFrom(c, 0, closed = true).also {
                it.color = color
                it.thickness = 1.6
            }
        }
fun circle(cx: Double, cy: Double, r: Double) =
    polylineFrom(List(48) { vec(cx + r * cos(it * PI / 24), cy + r * sin(it * PI / 24)) }, 0, closed = true)

val truth = polylineFrom([vec(-0.53, -0.47), vec(0.61, -0.47), vec(0.61, 0.57), vec(-0.53, 0.57)], 0, closed = true).also {
    it.color = vec(1.0, 1.0, 1.0, 0.35)
    it.thickness = 1.0
}
val circles =
    field.bandSamples
        .filter { abs(it[2]) < 0.2 }
        .map { s ->
            circle(s[0], s[1], abs(s[2])).also {
                it.color = if (s[2] > 0) vec(0.98, 0.6, 0.4, 0.35) else vec(0.45, 0.7, 1.0, 0.35)
                it.thickness = 0.8
            }
        }
val implied = pointCloudFLine(field.impliedPoints, color = vec(1.0, 0.85, 0.3, 1.0), pointSize = 1.6)
val grid = pointCloudFLine(
    List((n + 1) * (n + 1)) { vec(-1.0 + 2.0 * (it % (n + 1)) / n, -1.0 + 2.0 * (it / (n + 1)) / n) },
    color = vec(1.0, 1.0, 1.0, 0.25),
    pointSize = 0.8,
)

showPlaneGrid(
    "tangent circles\nsamples within 0.2 of the edge; ${field.impliedPoints.size} implied points (yellow)" to
        (circles + truth + implied + grid),
    "marching squares, 10 x 10\ncorners cut off" to (listOf(truth, grid) + outline(marched, vec(0.62, 0.9, 1.0, 0.95))),
    "RBF through samples + implied points\nsame 10 x 10 samples" to
        (listOf(truth, grid) + outline(rebuilt, vec(1.0, 0.82, 0.42, 0.95))),
    columns = 3,
    cellWidth = 290,
    cellHeight = 290,
    yUp = true,
)
