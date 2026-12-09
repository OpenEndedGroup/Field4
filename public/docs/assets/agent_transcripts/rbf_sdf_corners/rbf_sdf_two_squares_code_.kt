// two overlapping squares, the second turned by 1/14 of a turn: convex corners on the outside, and
// two concave corners where the edges cross
fun square(x: Double, y: Double, cx: Double, cy: Double, half: Double, angle: Double): Double {
    val dx = x - cx
    val dy = y - cy
    val u = abs(cos(angle) * dx + sin(angle) * dy) - half
    val v = abs(-sin(angle) * dx + cos(angle) * dy) - half
    return hypot(max(u, 0.0), max(v, 0.0)) + min(max(u, v), 0.0)
}
fun union(x: Double, y: Double) = min(square(x, y, -0.22, -0.17, 0.42, 0.0), square(x, y, 0.27, 0.21, 0.38, PI / 7))

val n = 12
val field = rbfSdfReconstruction2D(::union, extent = 1.0, n = n)
val marched = generateIsoContours(::union, -1.0, 1.0, -1.0, 1.0, n, n, 0.0)
val rebuilt = generateIsoContours({ x, y -> field(x, y) }, -1.0, 1.0, -1.0, 1.0, 8 * n, 8 * n, 0.0)
// the true outline, traced finely, to draw underneath
val truth = generateIsoContours(::union, -1.0, 1.0, -1.0, 1.0, 400, 400, 0.0)

fun outline(contours: List<List<Vec2>>, color: Vec4, thickness: Double) =
    contours
        .filter { it.size >= 2 }
        .map { c ->
            polylineFrom(c, 0, closed = true).also {
                it.color = color
                it.thickness = thickness
            }
        }
val under = outline(truth, vec(1.0, 1.0, 1.0, 0.4), 1.0)
val grid = pointCloudFLine(
    List((n + 1) * (n + 1)) { vec(-1.0 + 2.0 * (it % (n + 1)) / n, -1.0 + 2.0 * (it / (n + 1)) / n) },
    color = vec(1.0, 1.0, 1.0, 0.25),
    pointSize = 0.8,
)
val implied = pointCloudFLine(field.impliedPoints, color = vec(1.0, 0.85, 0.3, 1.0), pointSize = 1.4)

showPlaneGrid(
    "implied points\n${field.impliedPoints.size} from ${field.bandSamples.size} samples" to (under + grid + implied),
    "marching squares, 12 x 12\nevery corner cut" to (under + grid + outline(marched, vec(0.62, 0.9, 1.0, 0.95), 1.6)),
    "RBF from the same samples\nconvex corners sharp, concave ones still soft" to
        (under + grid + outline(rebuilt, vec(1.0, 0.82, 0.42, 0.95), 1.6)),
    columns = 3,
    cellWidth = 290,
    cellHeight = 290,
    yUp = true,
)
