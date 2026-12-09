import afield.lang.solidsl.*

// The part. The search never sees this expression, only 900 samples of its field, most of
// them near its surface.
val truth =
    cuboid(2.4, 1.4, 0.25).at(0.0, 0.0, 0.125) +
        cylinder(0.6, 0.25).at(-0.6, 0.0, 0.55) +
        cylinder(0.6, 0.25).at(0.6, 0.0, 0.55)
val target = truth.sampleSurfaceField(count = 900, seed = 3)

val result = target.searchProgram()
println(result.report())
println()
println("IoU against the hidden part: %.3f".format(solidIoU(truth, result.best.toExpr())))

threeGrid(
    "target" to truth.march(resolution = 80),
    "recovered, ${result.best.features.size} features" to result.best.toExpr().march(resolution = 80),
    channel = "recovered",
    columns = 2,
    height = 300,
    sharedScale = true,
    view = MeshView(width = 320, height = 250, yawDegrees = 32.0, pitchDegrees = 28.0, wireframe = true),
)
