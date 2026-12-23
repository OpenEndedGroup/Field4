import afield.simulation.pde.*

// harmonic data on the unit disk, so the exact answer is known everywhere
val u = { x: Double, y: Double -> x * x - y * y + 0.5 * x }
val n = 128
val disk = WosBoundary.polygon(
    DoubleArray(n) { cos(2 * PI * it / n) },
    DoubleArray(n) { sin(2 * PI * it / n) },
    u,
)
val walks = CoupledWalks(WalkOnSpheres(disk, epsilon = 1e-3))

// a 16 x 16 grid of points over the middle of the disk
val xs = DoubleArray(256) { -0.6 + 0.08 * (it % 16) }
val ys = DoubleArray(256) { -0.6 + 0.08 * (it / 16) }

// for each walk count, RMS error over the grid and steps per point, both averaged over 6 runs
fun curve(coupled: Boolean): Pair<List<Double>, List<Double>> {
    val cost = ArrayList<Double>()
    val error = ArrayList<Double>()
    for (count in [4, 8, 16, 32, 64, 128]) {
        var se = 0.0
        var steps = 0L
        for (run in 0 until 6) {
            val r = walks.solve(xs, ys, count, clusterSize = 0.32, coupled = coupled, seed = 10L + run)
            steps += r.steps
            se += xs.indices.sumOf { (r.values[it] - u(xs[it], ys[it])).let { e -> e * e } }
        }
        cost += steps / 6.0 / xs.size
        error += sqrt(se / 6 / xs.size)
    }
    return cost to error
}
val (ic, ie) = curve(coupled = false)
val (cc, ce) = curve(coupled = true)

val chart = Chart(
    title = "Error against cost, 256 points on the unit disk",
    xLabel = "walk steps per point",
    yLabel = "RMS error",
)
chart.xKind = ScaleKind.LOG
chart.yKind = ScaleKind.LOG
chart.line("independent", ic, ie)
chart.points("independent", ic, ie)
chart.line("coupled", cc, ce)
chart.points("coupled", cc, ce)
showChart(chart)
