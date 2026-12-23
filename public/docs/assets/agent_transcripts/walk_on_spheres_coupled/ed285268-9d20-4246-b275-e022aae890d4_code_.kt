import afield.simulation.pde.*

// The square [-1, 1]², its walls at a temperature that moves: a hot spot runs anticlockwise
// round the walls and a cold one clockwise. p is the distance along the walls, 0 to 8.
fun along(x: Double, y: Double) =
    if (y <= -0.999) x + 1 else if (x >= 0.999) 3 + y else if (y >= 0.999) 5 - x else 7 - y
fun spot(p: Double, centre: Double): Double {
    val d = ((p - centre) % 8 + 12) % 8 - 4 // signed distance round the loop
    return exp(-d * d / 0.15)
}
fun wall(x: Double, y: Double, t: Double) = spot(along(x, y), 1.2 * t) - spot(along(x, y), 4 - 0.8 * t)

val square =
    WosBoundary.polygon(doubleArrayOf(-1.0, 1.0, 1.0, -1.0), doubleArrayOf(-1.0, -1.0, 1.0, 1.0)) { _, _ -> 0.0 }
// starts cold-neutral (0) everywhere; heat diffuses in from the walls
val heat = HeatWalks(square, kappa = 0.15, boundaryValue = ::wall)

val n = 48
val xs = DoubleArray(n * n) { -1 + (it % n + 0.5) * 2.0 / n }
val ys = DoubleArray(n * n) { -1 + (it / n + 0.5) * 2.0 / n }

// the walls as a one-cell frame round the solved grid
fun framed(values: DoubleArray, t: Double) =
    Array(n + 2) { r ->
        DoubleArray(n + 2) { c ->
            val x = -1 + (c - 0.5) * 2.0 / n
            val y = -1 + (r - 0.5) * 2.0 / n
            if (r == 0 || c == 0 || r == n + 1 || c == n + 1) wall(x.coerceIn(-1.0, 1.0), y.coerceIn(-1.0, 1.0), t)
            else values[(r - 1) * n + (c - 1)]
        }
    }

// Each frame solves the whole grid afresh at time t: 8 independent walks per point beside coupled
// walks given the same number of steps.
var t = 0.5
var coupledWalks = 8
loop {
    val independent = heat.solve(xs, ys, t, walks = 8, coupled = false, seed = t.hashCode().toLong())
    val coupled = heat.solve(xs, ys, t, walks = coupledWalks, clusterSize = 0.25, seed = t.hashCode().toLong())
    // keep the coupled solve at the independent one's cost
    coupledWalks = (coupledWalks * independent.steps.toDouble() / coupled.steps).toInt().coerceIn(8, 256)
    val a = framed(independent.values, t)
    val b = framed(coupled.values, t)
    val both = Array(n + 2) { r -> a[r] + DoubleArray(3) + b[r] }
    showHeatmap(both, colormap = "coolwarm", channel = "heat", width = 820, vmin = -0.6, vmax = 0.6, smooth = false)
    markdown(
        "about",
        "t = ${t.f2} · left: 8 independent walks per point · right: $coupledWalks coupled walks per point, " +
            "same steps (${independent.steps} vs ${coupled.steps})",
    )
    t += 0.1
}
