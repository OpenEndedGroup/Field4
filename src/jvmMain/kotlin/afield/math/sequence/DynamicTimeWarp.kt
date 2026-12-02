package afield.math.sequence

import kotlin.math.ceil
import kotlin.math.floor

/** Index pair on a monotone alignment path. Both indices are zero based. */
data class WarpMatch(val first: Int, val second: Int)

/** End-to-end alignment. [cost] is the sum of local costs and any non-diagonal step penalties. */
data class TimeWarp(val path: List<WarpMatch>, val cost: Double) {
    val meanCost: Double get() = cost / path.size
}

/**
 * Align two sampled sequences using steps (1,1), (1,0), or (0,1). Supply the distance between
 * any two indices, in the units appropriate to the data. Equal costs prefer diagonal steps.
 *
 * [radius] constrains the difference in normalized sequence position (0 through 1).
 * [stepPenalty] is added to horizontal and vertical steps. Positive infinity from [distance]
 * blocks a cell. Returns null if the endpoints cannot be joined within those constraints.
 * A singleton sequence can align to an entire sequence regardless of radius.
 *
 * Time and traceback storage scale with the number of cells inside the band. Only two
 * rows of accumulated costs are retained.
 */
fun dynamicTimeWarp(
    firstSize: Int,
    secondSize: Int,
    radius: Double = 1.0,
    stepPenalty: Double = 0.0,
    distance: (Int, Int) -> Double,
): TimeWarp? {
    require(firstSize > 0 && secondSize > 0)
    require(radius in 0.0..1.0 && stepPenalty.isFinite() && stepPenalty >= 0.0)
    val width = secondSize - 1
    val starts = IntArray(firstSize)
    val directions = Array(firstSize) { i ->
        val center = if (firstSize == 1) 0.0 else i.toDouble() / (firstSize - 1)
        val lo = if (firstSize == 1) 0 else ceil((center - radius) * width - 1e-9).toInt().coerceAtLeast(0)
        val hi = if (firstSize == 1) width else floor((center + radius) * width + 1e-9).toInt().coerceAtMost(width)
        starts[i] = lo
        ByteArray((hi - lo + 1).coerceAtLeast(0))
    }
    var previous = DoubleArray(0)
    var previousStart = 0
    for (i in directions.indices) {
        val row = directions[i]
        val start = starts[i]
        val current = DoubleArray(row.size)
        for (k in row.indices) {
            val j = start + k
            val local = distance(i, j)
            require(local >= 0.0) { "Invalid DTW distance at ($i, $j): $local" }
            var best = previous.getOrElse(j - 1 - previousStart) { Double.POSITIVE_INFINITY }
            var direction: Byte = 1
            val up = previous.getOrElse(j - previousStart) { Double.POSITIVE_INFINITY } + stepPenalty
            if (up < best) {
                best = up
                direction = 2
            }
            val left = current.getOrElse(k - 1) { Double.POSITIVE_INFINITY } + stepPenalty
            if (left < best) {
                best = left
                direction = 3
            }
            current[k] = local + if (i == 0 && j == 0) 0.0 else best
            row[k] = direction
        }
        previous = current
        previousStart = start
    }
    val cost = previous.getOrElse(width - previousStart) { Double.POSITIVE_INFINITY }
    if (!cost.isFinite()) return null
    val path = ArrayList<WarpMatch>()
    var i = firstSize - 1
    var j = width
    while (i != 0 || j != 0) {
        path.add(WarpMatch(i, j))
        when (directions[i][j - starts[i]].toInt()) {
            1 -> { i--; j-- }
            2 -> i--
            3 -> j--
        }
    }
    path.add(WarpMatch(0, 0))
    path.reverse()
    return TimeWarp(path, cost)
}
