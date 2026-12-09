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

fun show(tau: Double) {
    val r = vec2VMeans(points, VMeansOptions(threshold = tau))
    showPlaneGrid(
        "τ = %.3f: %d clusters\nsame tree for τ in [%.3f, %.3f)".format(tau, r.leafCount, r.lower, r.upper) to
            (r.toFLines() + r.asLayer().toFLines(points, drawSpokes = false, pointSize = 1.4, pointAlpha = 0.45f)),
        columns = 1,
        cellWidth = 460,
        cellHeight = 460,
        window = window,
    )
}
slider("threshold", min = 0.05, max = 0.6, step = 0.005, initialValue = 0.25) { show(it) }
displayOpen("controls")
show(0.25)
