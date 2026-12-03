/*
Move the slider to add measurements (noise 0.25, none in the middle gap). The blue band
(the function) collapses where they land; the orange band (a new measurement) cannot
narrow below the noise.
*/
val noise = 0.25
val grid = DoubleArray(201) { -2.0 + 4.0 * it / 200 }
var count = 8

fun plot(line: FLine) = line.transform { vec(it.x * 150, -it.y * 120, 0) }

fun redraw() {
    val rng = java.util.Random(11)
    val xs = DoubleArray(count) { if (it % 2 == 0) -1.9 + 1.3 * rng.nextDouble() else 0.6 + 1.3 * rng.nextDouble() }
    val ys = DoubleArray(count) { sin(2 * xs[it]) + noise * rng.nextGaussian() }
    val function = gp1D(xs, ys, kernel = GpKernels.rbf(lengthScale = 0.5), noiseStd = noise).posterior(grid)
    val measurement = function.withObservationNoise(DoubleArray(grid.size) { noise })
    fun band(joint: GpJoint, c: Vector4f) = joint.intervalFLines(grid).toList().map {
        plot(it).apply {
            color = c
            thickness = 2.0
        }
    }
    val mean = plot(function.meanFLine(grid)).apply {
        color = vec(1, 0.5, 0.2, 1)
        thickness = 2.5
    }
    val dots = plot(FLine().apply { xs.indices.forEach { moveTo(xs[it], ys[it]) } }).apply {
        stroked = false
        pointed = true
        pointSize = 3.0
        color = vec(1, 1, 1, 1)
    }
    val frame = plot(FLine().rect(-2.0, -2.2, 4.0, 4.4)).apply { color = vec(0.3, 0.3, 0.3, 1) }
    lines(
        [frame] + band(measurement, vec(1, 0.5, 0.2, 0.45)) + band(function, vec(0.3, 0.65, 0.9, 1)) + mean + dots,
        w = 640.0,
        h = 380.0,
        fitToSize = true,
    )
}

controlGroup("controls") {
    slider("measurements", min = 2.0, max = 120.0, initialValue = count.toDouble()) {
        count = it.roundToInt()
        redraw()
    }.set(count.toDouble())
}
redraw()
