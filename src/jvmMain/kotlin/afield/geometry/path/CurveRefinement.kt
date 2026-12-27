package afield.geometry.path

import afield.math.linalg.Vec3
import kotlin.math.min

/**
 * A sample at [distance] along the original stroke. [residual] points from the approximation
 * to the input. [lateral] is its component along normal cross tangent, or null at a singularity.
 * With a +Z normal, positive means left in XY coordinates with Y up.
 */
data class CurveError(
    val distance: Double,
    val source: Vec3,
    val approximation: Vec3,
    val residual: Vec3,
    val lateral: Double?,
    val pieceIndex: Int
) {
    val magnitude: Double get() = residual.length().toDouble()
}

private fun CurveCut.indexAt(s: Double): Int {
    val hit = sourceKnots.binarySearch(s)
    return if (hit >= 0) min(hit, nodes.lastIndex) else -hit - 2
}

private fun CurveCut.coordinate(i: Int, s: Double): Double {
    val fraction = (s - sourceKnots[i]) / (sourceKnots[i + 1] - sourceKnots[i])
    return curve.knots[i] + curve.pieces[i].length * fraction
}

/** Address a cut by input distance. The fitted pieces can be shorter or longer than the stroke. */
fun CurveCut.atSource(distance: Double): Vec3 {
    require(distance.isFinite())
    val s = distance.coerceIn(0.0, tree.sourceLength)
    val hit = sourceKnots.binarySearch(s)
    return if (hit >= 0) curve.at(curve.knots[hit]) else curve.at(coordinate(-hit - 2, s))
}

/** Measure a residual against the actual blended curve, using the tangent near this sample. */
fun CurveCut.errorAt(distance: Double, normal: Vec3 = Vec3(0f, 0f, 1f)): CurveError {
    require(distance.isFinite() && normal.isFinite() && normal.lengthSquared() > 0)
    val s = distance.coerceIn(0.0, tree.sourceLength)
    val i = indexAt(s)
    val d = coordinate(i, s)
    val source = tree.sourceAt(s)
    val approximation = atSource(s)
    val residual = Vec3(source).sub(approximation)
    val h = curve.pieces[i].length * 1e-4
    val tangent = curve.at(d + h).sub(curve.at(d - h))
    val side = Vec3(normal).cross(tangent)
    val lateral = if (side.lengthSquared() > 0f) side.normalize().dot(residual).toDouble() else null
    return CurveError(s, source, approximation, residual, lateral, i)
}

/** Uniform samples along the source. Include the two endpoints. */
fun CurveCut.errors(samples: Int = 256, normal: Vec3 = Vec3(0f, 0f, 1f)): List<CurveError> {
    require(samples >= 2)
    return List(samples) { errorAt(tree.sourceLength * it / (samples - 1), normal) }
}

/** Corresponding edges of a strip, ordered in the direction of the original stroke. */
data class CurveBand(
    val sourceRange: IntRange,
    val distances: List<Double>,
    val coarse: List<Vec3>,
    val fine: List<Vec3>
) {
    /** Follow the parent forwards and its refinement backwards. May cross itself or be nonplanar. */
    fun outline(): FLine = FLine().apply {
        moveTo(coarse.first())
        for (i in 1..coarse.lastIndex) lineTo(coarse[i])
        for (i in fine.lastIndex downTo 0) lineTo(fine[i])
        close()
    }
}

/** Two cuts of a single tree, matched through the stroke even when their join layouts differ. */
class CurveRefinement(val coarse: CurveCut, val fine: CurveCut) {
    init { require(coarse.tree === fine.tree) { "Both cuts must refer to the same input stroke" } }

    /** Zero is the first cut, one the second. Values outside this interval extrapolate. */
    fun at(distance: Double, amount: Double): Vec3 {
        require(amount.toFloat().isFinite())
        if (amount == 0.0) return coarse.atSource(distance)
        if (amount == 1.0) return fine.atSource(distance)
        return coarse.atSource(distance).lerp(fine.atSource(distance), amount.toFloat())
    }

    // Merge both sets of transfer points before sampling. A narrow window on either side
    // gets the same number of samples even if the other level hasn't split there.
    private val breaks = sortedSetOf<Double>().apply {
        for (cut in listOf(coarse, fine)) {
            addAll(cut.sourceKnots)
            for (i in cut.curve.pieces.indices) {
                val a = cut.sourceKnots[i]
                val b = cut.sourceKnots[i + 1]
                val scale = (b - a) / cut.curve.pieces[i].length
                add(a + scale * cut.curve.widths.getOrElse(i - 1) { 0.0 })
                add(b - scale * cut.curve.widths.getOrElse(i) { 0.0 })
            }
        }
    }

    private fun sampleGrid(perSpan: Int): List<Double> = buildList {
        require(perSpan > 0)
        for ((a, b) in breaks.zipWithNext()) {
            repeat(perSpan) { add(a + (b - a) * it / perSpan) }
        }
        add(breaks.last())
    }

    /** Interpolate or exaggerate the displacement field. No fitting is done here. */
    fun blend(amount: Double, perSpan: Int = 16): FLine = FLine().apply {
        sampleGrid(perSpan).forEachIndexed { i, s ->
            if (i == 0) moveTo(at(s, amount)) else lineTo(at(s, amount))
        }
    }

    /** One strip per changed parent. Keep the sample pairs to draw crossbars or build a mesh. */
    fun bands(perSpan: Int = 16): List<CurveBand> {
        val grid = sampleGrid(perSpan)
        return coarse.nodes.mapIndexedNotNull { i, node ->
            val start = grid.binarySearch(coarse.sourceKnots[i])
            val end = grid.binarySearch(coarse.sourceKnots[i + 1])
            val distances = grid.subList(start, end + 1)
            val a = distances.map(coarse::atSource)
            val b = distances.map(fine::atSource)
            if (a == b) null else CurveBand(node.range, distances, a, b)
        }
    }

    /** Closed outlines in 2D or 3D, ready for lines(...). */
    fun shapes(perSpan: Int = 16): List<FLine> = bands(perSpan).map { it.outline() }
}

/** Compare a depth with the next refinement or choose any two depths. */
fun CurveTree.refinement(depth: Int, toDepth: Int = depth + 1): CurveRefinement =
    CurveRefinement(cut(depth), cut(toDepth))
