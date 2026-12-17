import afield.simulation.pde.*

fun ring(cx: Double, cy: Double, r: Double) =
    FLine().also { f ->
        for (k in 0..64) {
            val a = 2 * PI * k / 64
            if (k == 0) f.moveTo(cx + r * cos(a), cy + r * sin(a)) else f.lineTo(cx + r * cos(a), cy + r * sin(a))
        }
    }

val boundary = WosBoundary.pieces(
    [
        FLine().moveTo(-1, 1).lineTo(1, 1) to 1.0,
        FLine().moveTo(-1, -1).lineTo(1, -1) to -1.0,
        FLine().moveTo(-1, -1).lineTo(-1, 1) to 0.0,
        FLine().moveTo(1, -1).lineTo(1, 1) to 0.0,
        ring(0.35, -0.2, 0.28) to 1.0,
        ring(-0.45, 0.4, 0.15) to -1.0,
    ],
)
val walks = CoupledWalks(WalkOnSpheres(boundary, epsilon = 0.005))

// a 64 x 64 grid of query points over the square
val n = 64
val xs = DoubleArray(n * n) { -1 + (it % n + 0.5) * 2.0 / n }
val ys = DoubleArray(n * n) { -1 + (it / n + 0.5) * 2.0 / n }

// the same 16 walks per point, independent and coupled in 0.25-wide clusters
val independent = walks.solve(xs, ys, walks = 16, coupled = false)
val coupled = walks.solve(xs, ys, walks = 16, clusterSize = 0.25)
// coupled again, with as many walks as the independent steps would pay for
val sameCostWalks = (16.0 * independent.steps / coupled.steps).toInt()
val sameCost = walks.solve(xs, ys, walks = sameCostWalks, clusterSize = 0.25, seed = 7)
// the reference: 1024 coupled walks per point, from a different seed
val reference = walks.solve(xs, ys, walks = 1024, clusterSize = 0.25, seed = 99)

fun rmse(a: DoubleArray) = sqrt(a.indices.sumOf { (a[it] - reference.values[it]).let { e -> e * e } } / a.size)
// error in the difference between horizontal neighbours: how speckled the picture is
fun speckle(a: DoubleArray): Double {
    var s = 0.0
    var count = 0
    for (i in a.indices) if (i % n < n - 1) {
        val e = (a[i + 1] - a[i]) - (reference.values[i + 1] - reference.values[i])
        s += e * e
        count++
    }
    return sqrt(s / count)
}

// side by side, with a blank column between: independent, coupled, coupled at the same cost
fun row(vararg images: DoubleArray, gap: Double = 0.0) =
    Array(n) { r ->
        images.flatMap { img -> (0 until n).map { img[r * n + it] } + List(3) { gap } }.dropLast(3).toDoubleArray()
    }
showHeatmap(
    row(independent.values, coupled.values, sameCost.values),
    colormap = "coolwarm",
    channel = "solution",
    width = 900,
    vmin = -1.0,
    vmax = 1.0,
    smooth = false,
)
val err = { a: DoubleArray -> DoubleArray(a.size) { a[it] - reference.values[it] } }
showHeatmap(
    row(err(independent.values), err(coupled.values), err(sameCost.values)),
    colormap = "coolwarm",
    channel = "error",
    width = 900,
    vmin = -0.4,
    vmax = 0.4,
    smooth = false,
)
markdown(
    "numbers",
    """
    | | walks per point | RMS error | neighbour-difference error | walk steps |
    |---|---|---|---|---|
    | independent | 16 | ${rmse(independent.values).f3} | ${speckle(independent.values).f3} | ${independent.steps} |
    | coupled | 16 | ${rmse(coupled.values).f3} | ${speckle(coupled.values).f3} | ${coupled.steps} |
    | coupled, same cost | $sameCostWalks | ${rmse(sameCost.values).f3} | ${speckle(sameCost.values).f3} | ${sameCost.steps} |""".trimIndent(),
)
