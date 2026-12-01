/*
Expected cost of holding reserve r against a GP forecast of wind at hour 20. Reserve costs
1 per unit, each unit short costs `penalty`. The orange dot is the best reserve under the
whole predictive distribution; the white dot is what a single fit would choose.
*/
val hours = doubleArrayOf(4.0, 7.0, 9.0, 12.0, 14.0, 16.0, 17.0)
val wind = doubleArrayOf(6.1, 5.2, 5.8, 4.1, 3.7, 3.9, 3.0)
val gp = gp1D(hours, wind, kernel = GpKernels.rbf(lengthScale = 4.0, variance = 4.0), mean = { 4.5 }, noiseStd = 0.4)
val forecast = gp.predictObservation(doubleArrayOf(20.0), noiseStd = 0.4)
val demand = 6.0
val rng = java.util.Random(8)
val shortfall = DoubleArray(20000) { demand - (forecast.mean + sqrt(forecast.variance) * rng.nextGaussian()) }
val reserves = DoubleArray(161) { 8.0 * it / 160 }
var penalty = 6.0

fun plot(line: FLine) = line.transform { vec(it.x * 80, -it.y * 30, 0) }

fun redraw() {
    fun cost(r: Double) = r + penalty * shortfall.sumOf { max(0.0, it - r) } / shortfall.size
    val best = reserves.minBy { cost(it) }
    val oneFit = demand - forecast.mean
    val curve = plot(
        FLine().apply {
            reserves.forEachIndexed { i, r -> if (i == 0) moveTo(r, cost(r)) else lineTo(r, cost(r)) }
        },
    ).apply {
        color = vec(1, 0.5, 0.2, 1)
        thickness = 2.5
    }
    fun marker(r: Double, c: Vector4f) = plot(FLine().moveTo(r, cost(r))).apply {
        stroked = false
        pointed = true
        pointSize = 5.0
        color = c
    }
    val axis = plot(FLine().moveTo(0.0, 0.0).lineTo(8.0, 0.0)).apply { color = vec(0.4, 0.4, 0.4, 1) }
    lines(
        [axis, curve, marker(best, vec(1, 0.5, 0.2, 1)), marker(oneFit, vec(1, 1, 1, 1))],
        w = 640.0,
        h = 420.0,
        fitToSize = true,
    )
    display(
        "decision",
        "<div>one fit: reserve ${oneFit.f2}, cost ${cost(oneFit).f2}<br>whole distribution: reserve ${best.f2}, cost ${cost(best).f2}</div>",
    )
}

controlGroup("controls") {
    slider("penalty per unit short", min = 1.5, max = 20.0, initialValue = penalty) {
        penalty = it
        redraw()
    }.set(penalty)
}
redraw()
