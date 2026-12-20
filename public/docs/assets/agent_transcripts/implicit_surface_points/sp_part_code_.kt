import afield.lang.solidsl.*

// A shape with no parametrisation: a SolidSL program, blended and drilled.
val body = smoothUnion(cuboid(1.4, 0.7, 0.7), sphere(0.62).at(0.55, 0.0, 0.25), 0.18)
val part = smoothDifference(body, cylinder(2.0, 0.22, 0.22).turned(90.0, 0.0, 0.0).at(-0.3, 0.0, 0.0), 0.06)
val field = part.toScalarField()
val window = boundsAround(radius = 1.25)

// Finer where it bends: the fillets, the edges and the drill's lip get the most points.
// gradedSpacing spreads the small spacing at a sharp edge into a band, so the points there can settle.
val bendy = curvatureSpacing(field, hMin = 0.025, hMax = 0.07, sharpness = 3.0)
val points = SurfacePoints(field, window, spacing = gradedSpacing(bendy, window, slope = 0.3))
val start = points.spacingRatios().toList()
points.relax(150, tolerance = 0.02)
println(points.summary())
println("largest move over the last 20 steps: %.3f h".format(points.moveHistory.takeLast(20).max()))

three(name = "part_points", height = 420) {
    lines(points.dots(size = 0.9))
    camera(yaw = 32.0, pitch = 28.0, distance = 3.0)
    background("#06080a")
    helpers(false)
}
showChart(
    Chart(title = "nearest neighbour / h", xLabel = "ratio", yLabel = "points")
        .histogram("seeded", start, bins = 40)
        .histogram("relaxed", points.spacingRatios().toList(), bins = 40),
    channel = "spacing",
)
showChart(
    Chart(title = "point count and largest move per step", xLabel = "step")
        .line("count / ${points.count}", points.countHistory.map { it.toDouble() / points.count })
        .line("largest move / h", points.moveHistory),
    channel = "history",
)
