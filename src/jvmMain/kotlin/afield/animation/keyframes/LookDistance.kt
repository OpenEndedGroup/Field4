package afield.animation.keyframes

import afield.data.graph.GraphEdge
import afield.data.graph.minimumSpanningForest
import afield.math.statistics.AgglomerativeLinkage
import afield.math.statistics.distanceMatrixAgglomerative
import afield.math.statistics.smileTsneDistances
import java.nio.file.Path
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
    val coordinates: Array<DoubleArray>? = null,
    /** One average-linkage tree per saved schema, in order of first appearance in [ids]. */
    val familiesBySchema: List<LookFamilyNode> = emptyList(),
    /** One average-linkage tree over every look, ignoring schema; null when nothing matched. */
    val families: LookFamilyNode? = null,
    /** The neighbour graph as index pairs into [ids]: see [connectedLookEdges]. */
    val edges: List<List<Int>> = emptyList()
)

/**
 * One node of a look-family dendrogram. A leaf has [index] (into the result's `ids`) and no
 * [children]; a join has two [children] and the average pairwise distance [height] between them.
 */
@Serializable
internal data class LookFamilyNode(
    val index: Int? = null,
    val height: Double = 0.0,
    val size: Int = 1,
    val children: List<LookFamilyNode>? = null
) {
    /** Indices of every look under this node, in dendrogram order. */
    fun leaves(): List<Int> = children?.flatMap { it.leaves() } ?: listOf(checkNotNull(index))
}

/**
 * Average-linkage (UPGMA) tree over the looks at [indices] of [matrix], built by
 * [distanceMatrixAgglomerative]. Join heights are recomputed exactly as the mean pairwise distance
 * between the two sides, because Smile stores proximities as floats.
 */
internal fun lookFamilyTree(matrix: Array<DoubleArray>, indices: List<Int>): LookFamilyNode {
    require(indices.isNotEmpty()) { "lookFamilyTree needs at least one look" }
    if (indices.size == 1) return LookFamilyNode(indices[0])
    val local = Array(indices.size) { i -> DoubleArray(indices.size) { j -> if (i == j) 0.0 else matrix[indices[i]][indices[j]] } }
    val clustering = distanceMatrixAgglomerative(local, AgglomerativeLinkage.AVERAGE)
    val nodes = ArrayList<LookFamilyNode>()
    indices.forEach { nodes.add(LookFamilyNode(it)) }
    for (pair in clustering.tree) {
        val (a, b) = pair.map { nodes[it] }.sortedBy { it.leaves().min() }
        val left = a.leaves()
        val right = b.leaves()
        val height = left.sumOf { i -> right.sumOf { j -> matrix[i][j] } } / (left.size * right.size)
        nodes.add(LookFamilyNode(null, height, a.size + b.size, listOf(a, b)))
    }
    return nodes.last()
}

/**
 * Split the tallest remaining join until there are [count] families or only leaves are left.
 * With one root this is the same cut as `AgglomerativeClustering.partition(count)`.
 */
internal fun cutLookFamilies(roots: List<LookFamilyNode>, count: Int): List<LookFamilyNode> {
    val families = roots.toMutableList()
    while (families.size < count) {
        val split = families.withIndex().filter { it.value.children != null }.maxByOrNull { it.value.height }?.index ?: break
        val node = families.removeAt(split)
        families.addAll(split, checkNotNull(node.children))
    }
    return families
}

/**
 * The browser's neighbour graph: the minimum spanning tree that connects every look, plus an edge
 * between two looks that are each other's nearest non-tree neighbour within the tree's longest edge.
 * Each look gains at most one such shortcut, so the graph stays sparse.
 */
internal fun connectedLookEdges(matrix: Array<DoubleArray>): List<List<Int>> {
    val n = matrix.size
    val all = buildList { for (i in 0 until n) for (j in i + 1 until n) add(GraphEdge(i, j, matrix[i][j])) }
    val tree = minimumSpanningForest(n, all)
    val cutoff = tree.maxOfOrNull { it.weight } ?: 0.0
    val treeNeighbours = Array(n) { HashSet<Int>() }
    tree.forEach { treeNeighbours[it.i].add(it.j); treeNeighbours[it.j].add(it.i) }
    val closest = IntArray(n) { i ->
        var next = -1
        for (j in 0 until n) {
            if (i == j || j in treeNeighbours[i] || matrix[i][j] > cutoff) continue
            if (next < 0 || matrix[i][j] < matrix[i][next]) next = j
        }
        next
    }
    return tree.map { listOf(minOf(it.i, it.j), maxOf(it.i, it.j)) } +
        (0 until n).filter { closest[it] > it && closest[closest[it]] == it }.map { listOf(it, closest[it]) }
}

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
    val bySchema = files.indices.groupBy { files[it].schemaVersion }.values.map { lookFamilyTree(matrix, it) }
    val all = files.indices.toList().takeIf { it.isNotEmpty() }?.let { lookFamilyTree(matrix, it) }
    return LookDistanceResult(
        files.map { it.id }, center?.id, reference?.id, matrix, neighbours, coordinates,
        bySchema, all, connectedLookEdges(matrix)
    )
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
    is KValue.Glsl -> value
    is KValue.RectSL -> value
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

/**
 * The saved looks in one folder, measured against each other the way the keyframe browser's
 * **Look distances** panel measures them, for use from box code.
 *
 * Get one with [KeyframeScope.savedLooks]. [names] are the files' paths relative to the folder
 * without `.json`; every call here takes and returns those names.
 */
class SavedLooks internal constructor(
    /** One name per look, in the order of [distances]. */
    val names: List<String>,
    /** The symmetric look-to-look distance matrix, rows and columns in the order of [names]. */
    val distances: Array<DoubleArray>,
    private val tree: LookFamilyNode?
) {
    private fun indexOf(name: String): Int =
        names.indexOf(name).takeIf { it >= 0 } ?: throw IllegalArgumentException("No saved look named \"$name\"; have ${names.joinToString()}")

    /** The distance between looks [a] and [b]: zero when every saved lane matches. */
    fun distance(a: String, b: String): Double = distances[indexOf(a)][indexOf(b)]

    /** Up to [count] other looks nearest to [name], closest first, with their distances. */
    fun nearest(name: String, count: Int = 3): List<Pair<String, Double>> {
        val i = indexOf(name)
        return names.indices.filter { it != i }.sortedBy { distances[i][it] }.take(count).map { names[it] to distances[i][it] }
    }

    /**
     * The looks split into [count] families by average linkage, the cut the browser's **Families**
     * slider shows with **Separate trees by schema** off. Each family lists its looks in
     * dendrogram order.
     */
    fun families(count: Int): List<List<String>> {
        val root = tree ?: return emptyList()
        require(count >= 1) { "families: count must be at least 1, found $count" }
        return cutLookFamilies(listOf(root), count).map { family -> family.leaves().map(names::get) }
    }

    /** The distance at which each family's looks join; zero for a family of one. Parallel to [families]. */
    fun familyHeights(count: Int): List<Double> {
        val root = tree ?: return emptyList()
        return cutLookFamilies(listOf(root), count).map { it.height }
    }

    /** The neighbour graph the browser draws, as pairs of look names. */
    fun neighbourLinks(): List<Pair<String, String>> =
        connectedLookEdges(distances).map { (i, j) -> names[i] to names[j] }
}

/**
 * Measure every saved look under [dir] (matching [pattern]) against every other, as the keyframe
 * browser's **Look distances** panel does with its default settings.
 *
 * Numeric lanes are compared component by component, divided by each component's spread across the
 * looks when [standardize] is true; code lanes by the fraction of tokens edited; missing lanes and
 * differing discrete values count [otherWeight] each. The three weights scale those parts.
 */
fun KeyframeScope.savedLooks(
    dir: Path,
    pattern: String = everyKeyGlob,
    standardize: Boolean = true,
    numericWeight: Double = 1.0,
    sourceWeight: Double = 1.0,
    otherWeight: Double = 1.0
): SavedLooks {
    val collection = KeyframeCollection.load(dir, pattern, this)
    val result = collection.measureLookDistance(
        LookDistanceOptions(
            standardize = standardize, numericWeight = numericWeight, sourceWeight = sourceWeight, otherWeight = otherWeight
        ),
        null
    )
    val names = result.ids.map { id -> checkNotNull(collection.file(id)).relative.removeSuffix(".json") }
    return SavedLooks(names, result.matrix, result.families)
}
