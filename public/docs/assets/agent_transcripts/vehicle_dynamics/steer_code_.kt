import afield.geometry.path.planning.*

// Two car states: leaving east at speed 1, arriving heading north at speed 1.
val start = CarState(0.0, 0.0, 0.0, 1.0)
val goal = CarState(4.0, 3.0, PI / 2, 1.0)
val r = 3
val rho = 1.0

val best = FlatPlanning.optimalDuration(start, goal, r, rho)
val bestCost = FlatPlanning.cost(start, goal, r, rho, best)
val colors = [vec(0.4, 0.7, 1.0, 1.0), vec(1.0, 0.85, 0.3, 1.0), vec(1.0, 0.5, 0.3, 1.0), vec(0.8, 0.4, 1.0, 1.0)]
val factors = [0.6, 1.0, 2.0, 4.0]

// planning units -> drawing units, with y up
fun view(f: FLine) = f * vec(60.0, -60.0, 1.0)

val curves = factors.mapIndexed { i, f ->
    val s = FlatPlanning.steer(start, goal, best * f, r, rho)
    val peak = (0..40).maxOf { s.speed(s.duration * it / 40) }
    println("T = " + s.duration.f2 + "   cost " + s.cost.f2 + "   peak speed " + peak.f2)
    view(s.toFLine(80)).apply {
        color = colors[i]
        thickness = if (f == 1.0) 3.0 else 1.5
    }
}

// J(T) = effort + rho T beside the curves, clipped at three times the minimum
val plotLeft = 360.0
val tMax = best * 4.4
fun plotPoint(t: Double) = vec(
    plotLeft + t / tMax * 300.0,
    -FlatPlanning.cost(start, goal, r, rho, t).coerceAtMost(3 * bestCost) / (3 * bestCost) * 200.0,
    0.0,
)
val cost = fline {
    for (i in 0..300) {
        val t = best * 0.45 + i / 300.0 * (tMax - best * 0.45)
        if (i == 0) moveTo(plotPoint(t)) else lineTo(plotPoint(t))
    }
    color = vec(0.85, 0.85, 0.85, 1.0)
    thickness = 1.5
}
val marks = factors.mapIndexed { i, f ->
    fline {
        moveTo(plotPoint(best * f))
        pointed = true
        pointSize = 2.5
        stroked = false
        color = colors[i]
    }
}
val axes = fline {
    moveTo(plotLeft, -210.0)
    lineTo(plotLeft, 0.0)
    lineTo(plotLeft + 310.0, 0.0)
    color = vec(0.5, 0.5, 0.5, 1.0)
}

lines(*(curves + marks + cost + axes).toTypedArray(), w = 900.0, h = 300.0, fitToSize = true)
