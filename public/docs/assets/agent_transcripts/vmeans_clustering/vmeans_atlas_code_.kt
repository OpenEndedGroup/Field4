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

// Every distinct tree from τ = 0 up to 0.6, and when chosen pairs share a leaf.
val atlas = vec2VMeansAtlas(points, maxThreshold = 0.6)
val grid = atlas.compareWithGrid(step = 0.01, maxThreshold = 0.6)
val missed = grid.missedPairs.first()
// Points i and i + 5 come from one blob: take the pair that shares a leaf longest. Then the last
// point to join point 0, and the first pair the grid misses.
val steady = (0 until points.size - 5).maxBy { i -> atlas.intervals.indices.count { atlas.together(i, i + 5, it) } }
fun firstTogether(i: Int, j: Int) = atlas.intervals.indices.firstOrNull { atlas.together(i, j, it) } ?: -1
val late = (1 until points.size).maxBy { j -> firstTogether(0, j) }
val pairs = [steady to steady + 5, 0 to late, missed]
val colors = okhslSet(pairs.size, saturation = 0.8, lightness = 0.68)

// Left: the pairs on the cloud.
val joins = pairs.mapIndexed { k, (i, j) ->
    polylineFrom([points[i], points[j]]).also {
        it.color = colors[k]
        it.thickness = 2.4
        it.pointed = true
        it.pointSize = 3.0
    }
}
val cloud = pointCloudFLine(points, color = vec(0.75, 0.8, 0.9, 0.5), pointSize = 1.2)

// Middle: one row per pair across τ in [0, 0.6]; thick where the two share a leaf.
fun x(tau: Double) = -2.0 + tau / 0.6 * 14.0
fun rows(lo: Double, hi: Double, xOf: (Double) -> Double) = pairs.flatMapIndexed { k, (i, j) ->
    val y = 2.0 + 4.0 * k
    val base = polylineFrom([vec(xOf(lo), y), vec(xOf(hi), y)]).also {
        it.color = vec(0.6, 0.7, 0.85, 0.5)
        it.thickness = 1.0
    }
    val together = fline {
        for ((m, interval) in atlas.intervals.withIndex()) {
            val a = maxOf(lo, interval.lower)
            val b = minOf(hi, interval.upper)
            if (!atlas.together(i, j, m) || a >= b) continue
            moveTo(xOf(a), y, 0.0)
            lineTo(xOf(b), y, 0.0)
        }
    }
        .also {
            it.color = colors[k]
            it.thickness = 7.0
        }
    listOf(base, together)
}
fun ticks(lo: Double, hi: Double, step: Double, xOf: (Double) -> Double) = fline {
    var t = ceil(lo / step) * step
    while (t <= hi) {
        moveTo(xOf(t), -1.5, 0.0)
        lineTo(xOf(t), 12.0, 0.0)
        t += step
    }
}
    .also {
        it.color = vec(0.6, 0.7, 0.85, 0.35)
        it.thickness = 0.6
    }

// Right: zoomed onto the window where the missed pair parts, with the 0.01 grid as ticks.
val (mi, mj) = missed
val flip = atlas.intervals.first { atlas.together(mi, mj, atlas.intervals.indexOf(it)) != atlas.together(mi, mj, 0) }
val zlo = flip.lower - 0.012
val zhi = flip.upper + 0.012
fun zx(tau: Double) = -2.0 + (tau - zlo) / (zhi - zlo) * 14.0
val change = atlas.pair(mi, mj, 0.0)

showPlaneGrid(
    "one blob, a late join, the grid miss\n${atlas.intervals.size} intervals in [0, 0.6]" to (listOf(cloud) + joins),
    "τ from 0 to 0.6, thick = same leaf\nticks every 0.05" to (rows(0.0, 0.6, ::x) + ticks(0.0, 0.6, 0.05, ::x)),
    "pair ($mi, $mj) flips at %.5f\nand back at %.5f; grid ticks 0.01".format(change.above, flip.upper) to
        (rows(zlo, zhi, ::zx) + ticks(zlo, zhi, 0.01, ::zx)),
    columns = 3,
    cellWidth = 340,
    cellHeight = 340,
    window = window,
)
println(
    "${grid.changingPairs} pairs change in [0, 0.6]; the 0.01 grid visits ${grid.gridIntervalCount} of " +
        "${grid.intervalCount} intervals and misses ${grid.missedPairs.size} pairs: ${grid.missedPairs}",
)
