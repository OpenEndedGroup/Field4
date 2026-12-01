/*
Noise grows away from the centre but the GP assumes it constant. The orange lines are the
GP-shaped conformal interval calibrated on 60 held-out points; green test points are
inside, red outside. Move alpha and read the measured coverage.
*/
val rng = java.util.Random(21)
fun measure(count: Int): Pair<DoubleArray, DoubleArray> {
    val xs = DoubleArray(count) { -2.0 + 4.0 * rng.nextDouble() }
    return xs to DoubleArray(count) { sin(2 * xs[it]) + (0.05 + 0.3 * abs(xs[it])) * rng.nextGaussian() }
}
val (trainX, trainY) = measure(20)
val (calX, calY) = measure(60)
val (testX, testY) = measure(400)
val gp = gp1D(trainX, trainY, kernel = GpKernels.rbf(lengthScale = 0.6), noiseStd = 0.3)
val grid = DoubleArray(201) { -2.0 + 4.0 * it / 200 }
var alpha = 0.1

fun plot(line: FLine) = line.transform { vec(it.x * 150, -it.y * 100, 0) }

fun redraw() {
    val c = gp.conformal(calX, calY, alpha, noiseStd = 0.3)
    fun edge(sign: Double) = plot(
        FLine().apply {
            grid.forEachIndexed { i, x ->
                val y = gp.mean(x) + sign * c.halfWidth(x)
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
        },
    ).apply { color = vec(1, 0.5, 0.2, 0.7) }
    fun dots(inside: Boolean, rgb: Vector4f) = plot(
        FLine().apply {
            testX.indices.filter { c.covers(testX[it], testY[it]) == inside }.forEach { moveTo(testX[it], testY[it]) }
        },
    ).apply {
        stroked = false
        pointed = true
        pointSize = 2.0
        color = rgb
    }
    val frame = plot(FLine().rect(-2.0, -3.0, 4.0, 6.0)).apply { color = vec(0.3, 0.3, 0.3, 1) }
    lines(
        [frame, edge(-1.0), edge(1.0), dots(true, vec(0.4, 0.8, 0.4, 0.8)), dots(false, vec(1, 0.3, 0.3, 1))],
        w = 640.0,
        h = 420.0,
        fitToSize = true,
    )
    display(
        "coverage",
        "<div>target ${(100 * (1 - alpha)).f0}%, measured ${(100 * c.coverage(testX, testY)).f1}% on 400 test points</div>",
    )
}

controlGroup("controls") {
    slider("alpha", min = 0.02, max = 0.5, initialValue = alpha) {
        alpha = it
        redraw()
    }.set(alpha)
}
redraw()
