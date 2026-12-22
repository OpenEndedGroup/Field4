import afield.lang.solidsl.*

// Launch it (Alt-R). Points on a torus, relaxed and as many as a spacing of 0.06 asks for.
val window = boundsAround(radius = 1.3)
val torus = SurfacePoints(sdfTorus(0.8, 0.3), window, spacing = { 0.06 }).relax(150)

// The same number on a SolidSL rounded cube: choose its spacing from the cube's area,
// then hold the count still (adaptEvery = 0) so the two clouds can be paired one to one.
val cube = smoothUnion(cuboid(1.1, 1.1, 1.1), sphere(0.72), 0.15).toScalarField()
val estimate = SurfacePoints(cube, window, spacing = { 0.06 }).predictedCount
val h = 0.06 * sqrt(estimate.toDouble() / torus.count)
val cubePoints = SurfacePoints(cube, window, spacing = { h }, initialCount = torus.count, adaptEvery = 0).relax(150)

val from = torus.positions()
val to = cubePoints.positions()
val n = min(from.size, to.size)
val pairs = matchPointsExact(from.take(n), to.take(n))
println(
    "torus ${torus.count}, cube ${cubePoints.count}; matched $n, mean squared move %.4f"
        .format(pairs.meanSquaredDistance),
)

var frame = 0
loop {
    val t = 0.5 - 0.5 * cos(frame++ * 0.04)
    val dots = FLine()
    for (i in 0 until n) {
        val a = from[i]
        val b = to[pairs.targetOfSource[i]]
        dots.moveTo(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)
    }
    dots.pointed = true
    dots.pointSize = 1.2
    dots.color = vec(1.0, 0.85, 0.6, 1.0)
    three(name = "morph", height = 380) {
        lines(dots)
        camera(yaw = 30.0, pitch = 35.0, distance = 3.6)
        background("#06080a")
        helpers(false)
    }
}
