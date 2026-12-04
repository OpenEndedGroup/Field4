package afield.animation.keyframes

import afield.math.statistics.smileTsneDistances
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.sqrt

@Serializable
internal data class LookDistanceOptions(
    val schema: Int? = null,
    val namePattern: String = "",
    val changedLanePattern: String = "",
    val standardize: Boolean = true,
    val normalizeSource: Boolean = true,
    val numericWeight: Double = 1.0,
    val sourceWeight: Double = 1.0,
    val otherWeight: Double = 1.0,
    val project: Boolean = false
)

@Serializable
internal data class LookDistanceLane(val name: String, val kind: String, val distance: Double)

@Serializable
internal data class LookNeighbour(val id: Int, val lanes: List<LookDistanceLane>)

@Serializable
internal data class LookDistanceResult(
    val ids: List<Int>,
    val centerId: Int?,
    val referenceId: Int?,
    val matrix: Array<DoubleArray>,
    val neighbours: List<LookNeighbour>,
    val coordinates: Array<DoubleArray>? = null
)

internal fun KeyframeCollection.measureLookDistance(options: LookDistanceOptions, selection: Int?): LookDistanceResult {
    val nameFilter = options.namePattern.takeIf(String::isNotEmpty)?.let(::Regex)
    val laneFilter = options.changedLanePattern.takeIf(String::isNotEmpty)?.let(::Regex)
    val reference = selection?.let(::file)
    require(laneFilter == null || reference != null) { "Select a reference look before filtering changed lanes." }

    val files = files.filter { candidate ->
        (options.schema == null || candidate.schemaVersion == options.schema) &&
            (nameFilter == null || nameFilter.containsMatchIn(candidate.relative)) &&
            (laneFilter == null || candidate.id == reference?.id || (candidate.values.keys + checkNotNull(reference).values.keys).any { lane ->
                laneFilter.containsMatchIn(lane) && candidate.values[lane] != reference.values[lane]
            })
    }
    require(files.size <= 160) { "${files.size} looks match. Filter to at most 160 for pairwise analysis." }
    val center = files.find { it.id == selection } ?: files.firstOrNull()
    val weights = listOf(options.numericWeight, options.sourceWeight, options.otherWeight)
    require(weights.all { it.isFinite() && it in 0.0..1000.0 }) { "Weights must be between 0 and 1000." }
    val matrix = Array(files.size) { DoubleArray(files.size) }
    val neighbours = mutableListOf<LookNeighbour>()
    val distance = LookDistance(files, options)
    for ((i, left) in files.withIndex()) {
        for (j in i + 1 until files.size) {
            val right = files[j]
            val contributions = if (center == left || center == right) mutableListOf<LookDistanceLane>() else null
            val score = distance.between(left, right, contributions)
            require(score.isFinite()) { "Distance overflow. Try lower weights or a narrower filter." }
            matrix[i][j] = score
            matrix[j][i] = score
            if (contributions != null) {
                val neighbour = if (center == left) right else left
                neighbours.add(LookNeighbour(neighbour.id, contributions.sortedByDescending { it.distance }))
            }
        }
    }
    val coordinates = if (options.project && files.size >= 4 && matrix.any { row -> row.any { it > 0.0 } }) {
        val maximum = matrix.maxOf { it.max() }
        // Smile's matrix overload expects squared dissimilarities. Rescale first to keep its
        // affinity search in a useful numerical range without changing relative distances.
        val squared = Array(files.size) { i ->
            DoubleArray(files.size) { j -> (matrix[i][j] / maximum).let { it * it } }
        }
        smileTsneDistances(
            squared, dimensions = 3, label = "look distance", perplexity = ((files.size - 1) / 3.0).coerceIn(2.0, 25.0)
        ).coordinates.takeIf { rows -> rows.all { row -> row.all(Double::isFinite) } }
    } else null
    return LookDistanceResult(files.map { it.id }, center?.id, reference?.id, matrix, neighbours, coordinates)
}

private data class NumericLane(val name: String, val dimensions: Int)

private class LookDistance(files: List<KeyframeFile>, private val options: LookDistanceOptions) {
    private val numeric = files.associate { file ->
        file.id to file.values.mapNotNull { (name, value) -> value.components()?.let { name to it } }.toMap()
    }
    private val scales = if (options.standardize && options.numericWeight > 0) {
        numeric.values.flatMap { it.entries }.groupBy({ NumericLane(it.key, it.value.size) }, { it.value })
            .mapValues { (lane, samples) ->
                DoubleArray(lane.dimensions) { i ->
                    val mean = samples.map { it[i] }.average()
                    sqrt(samples.sumOf { (it[i] - mean).let { delta -> delta * delta } } / samples.size)
                        .takeIf { it.isFinite() && it > 0.0 } ?: 1.0
                }
            }
    } else emptyMap()
    private val sourceEdits = SourceEdits(options.normalizeSource)

    fun between(a: KeyframeFile, b: KeyframeFile, contributions: MutableList<LookDistanceLane>?): Double {
        var total = 0.0
        for (name in a.values.keys + b.values.keys) {
            val left = a.values[name]
            val right = b.values[name]
            if (left == right) continue
            val x = numeric.getValue(a.id)[name]
            val y = numeric.getValue(b.id)[name]
            val kind: String
            val distance: Double
            when {
                x != null && y != null && x.size == y.size -> {
                    if (options.numericWeight == 0.0) continue
                    val scale = scales[NumericLane(name, x.size)]
                    kind = "Numeric"
                    distance = x.indices.sumOf { abs(x[it] - y[it]) / (scale?.get(it) ?: 1.0) } * options.numericWeight
                }
                left != null && right != null && left::class == right::class &&
                    left.sourceText() != null -> {
                    if (options.sourceWeight == 0.0) continue
                    kind = "Source"
                    distance = sourceEdits.distance(checkNotNull(left.sourceText()), checkNotNull(right.sourceText())) *
                        options.sourceWeight
                }
                else -> {
                    kind = if (left == null || right == null) "Missing" else "Discrete"
                    distance = options.otherWeight
                }
            }
            if (distance == 0.0) continue
            total += distance
            contributions?.add(LookDistanceLane(name, kind, distance))
        }
        return total
    }
}

private fun KValue.components(): DoubleArray? = when (this) {
    is KValue.Num -> doubleArrayOf(value)
    is KValue.LongValue -> doubleArrayOf(value.toDouble())
    is KValue.Vec2 -> doubleArrayOf(x.toDouble(), y.toDouble())
    is KValue.Vec3 -> doubleArrayOf(x.toDouble(), y.toDouble(), z.toDouble())
    is KValue.Vec4 -> doubleArrayOf(x.toDouble(), y.toDouble(), z.toDouble(), w.toDouble())
    else -> null
}

private fun KValue.sourceText(): String? = when (this) {
    is KValue.StackSL -> value
    is KValue.SourceBlock -> source
    is KValue.SourceFunction -> source
    else -> null
}

private class SourceEdits(private val normalize: Boolean) {
    private val tokenPattern = Regex("""[\p{L}\p{N}_]+(?:\.[\p{N}]+)?|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|\S""")
    private val variants = mutableMapOf<String, Int>()
    private val tokens = mutableListOf<List<String>>()
    private val distances = mutableMapOf<Pair<Int, Int>, Double>()
    private var comparedCells = 0L

    private fun variant(source: String): Int = variants.getOrPut(source) {
        tokens.add(tokenPattern.findAll(source).map { it.value }.toList())
        tokens.lastIndex
    }

    fun distance(left: String, right: String): Double {
        if (left == right) return 0.0
        val a = variant(left)
        val b = variant(right)
        val key = minOf(a, b) to maxOf(a, b)
        return distances.getOrPut(key) {
            val x = tokens[a]
            val y = tokens[b]
            if (x == y) return@getOrPut 0.0
            val longer = maxOf(x.size, y.size)
            comparedCells += x.size.toLong() * y.size
            require(comparedCells <= 100_000_000L) { "Source comparison is too large. Narrow the look filter or set Source weight to zero." }
            val edits = if (minOf(x.size, y.size) == 0) longer else editDistance(x, y)
            if (normalize) edits.toDouble() / longer else edits.toDouble()
        }
    }

    private fun editDistance(left: List<String>, right: List<String>): Int {
        var previous = IntArray(right.size + 1) { it }
        var current = IntArray(right.size + 1)
        for ((i, token) in left.withIndex()) {
            current[0] = i + 1
            for (j in right.indices) {
                val substitution = if (token == right[j]) 0 else 1
                current[j + 1] = minOf(previous[j + 1] + 1, current[j] + 1, previous[j] + substitution)
            }
            val spare = previous
            previous = current
            current = spare
        }
        return previous.last()
    }
}
