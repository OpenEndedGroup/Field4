// Five Gaussian blobs of uneven size and width: 240 points (the dataset VMeansTest uses).
val rng = java.util.Random(1)
val centres = List(5) { vec(rng.nextDouble() * 10, rng.nextDouble() * 10) }
val widths = List(5) { 0.3 + rng.nextDouble() * 0.9 }
val points =
    List(240) { i ->
        val c = (i * 7) % 5
        vec(centres[c].x + rng.nextGaussian() * widths[c], centres[c].y + rng.nextGaussian() * widths[c])
    }
val window = Rect(-4.0, -4.0, 18.0, 18.0)

// The cloud coloured by leaf, the sector extents as roses and the boundary rays in orange.
fun splits(tau: Double): Pair<String, List<FLine>> {
    val r = vec2VMeans(points, VMeansOptions(threshold = tau))
    val title = "τ = %.2f: %d clusters\nsame tree for τ in [%.3f, %.3f)".format(tau, r.leafCount, r.lower, r.upper)
    return title to
        (r.toFLines() + r.asLayer().toFLines(points, drawSpokes = false, pointSize = 1.4, pointAlpha = 0.45f))
}

showPlaneGrid(splits(0.10), splits(0.25), splits(0.50), columns = 3, cellWidth = 340, cellHeight = 340, window = window)
