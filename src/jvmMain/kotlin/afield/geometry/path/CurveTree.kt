package afield.geometry.path

import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Multipliers on peak error during model selection. Reported errors stay in drawing units. */
data class CurveCosts(val line: Double = 1.0, val arc: Double = 1.0, val quadratic: Double = 1.35) {
    init { require(listOf(line, arc, quadratic).all { it.isFinite() && it > 0 }) }

    internal fun of(piece: CurvePiece) = when (piece) {
        is CurvePiece.Line -> line
        is CurvePiece.Arc -> arc
        is CurvePiece.Quadratic -> quadratic
    }
}

/** Tolerance is in drawing units. Caps may stop subdivision before the target is met. */
data class CurveFit(
    val tolerance: Double,
    val maxPieces: Int = 128,
    val maxDepth: Int = 24,
    /** Returning spans always use a quadratic parent because their chord has zero length. */
    val quadratics: Boolean = true,
    val arcs: Boolean = true,
    val blendFraction: Double = 0.2,
    val kernel: CurveKernel = CurveKernel.WENDLAND,
    val costs: CurveCosts = CurveCosts()
) {
    init {
        require(tolerance.isFinite() && tolerance >= 0)
        require(maxPieces >= 1 && maxDepth >= 0 && blendFraction in 0.0..0.5)
    }
}

/** Inclusive original vertex indices. Children share the split vertex. */
class CurveNode internal constructor(
    val range: IntRange,
    val depth: Int,
    val piece: CurvePiece,
    val maxError: Double,
    val rmsError: Double,
    val worstIndex: Int
) {
    var children: List<CurveNode> = emptyList()
        internal set
}

/** Peak and length-weighted RMS include quarter-edge samples and extra probes inside each join. */
data class CurveCut(
    val nodes: List<CurveNode>,
    val curve: BlendedCurve,
    val maxError: Double,
    val rmsError: Double,
    val meetsTolerance: Boolean,
    val maxErrorAt: Double,
    internal val tree: CurveTree
) {
    /** Distances measured along the input, one for each boundary of this cut. */
    val sourceKnots = nodes.map { tree.distanceAtVertex(it.range.first) } + tree.sourceLength

    /** Re-measure the edited join, retaining exactly the requested width even if over tolerance. */
    fun withBlend(join: Int, width: Double = curve.widths[join], basis: CurveBasis = curve.bases[join]) =
        tree.measure(nodes, curve.withBlend(join, width, basis), autoNarrow = false)
}

class CurveTree internal constructor(
    val root: CurveNode,
    val fit: CurveFit,
    private val points: List<Vec3>,
    private val distances: DoubleArray
) {
    /** A defensive copy of the stroke, in the vertex order used by each node range. */
    fun sourcePoints(): List<Vec3> = points.map { Vec3(it) }

    val sourceLength get() = distances.last()
    fun distanceAtVertex(index: Int): Double = distances[index]

    /** Point on the original polyline at a clamped distance. */
    fun sourceAt(s: Double): Vec3 {
        require(s.isFinite())
        val hit = distances.binarySearch(s.coerceIn(0.0, distances.last()))
        if (hit >= 0) return Vec3(points[hit])
        val i = -hit - 2
        val t = (s - distances[i]) / (distances[i + 1] - distances[i])
        return Vec3(points[i]).lerp(points[i + 1], t.toFloat())
    }

    /** Stop early at any node, for example to keep a region coarse while refining the rest. */
    fun cut(
        depth: Int = fit.maxDepth,
        blendFraction: Double = fit.blendFraction,
        kernel: CurveKernel = fit.kernel,
        autoNarrow: Boolean = true,
        keep: (CurveNode) -> Boolean = { false }
    ): CurveCut {
        require(depth >= 0 && blendFraction in 0.0..0.5)
        val nodes = mutableListOf<CurveNode>()
        fun visit(node: CurveNode) {
            if (node.children.isEmpty() || node.depth >= depth || keep(node)) nodes.add(node)
            else node.children.forEach(::visit)
        }
        visit(root)
        val pieces = nodes.map { it.piece }
        val widths = pieces.zipWithNext { l, r -> min(l.length, r.length) * blendFraction }
        return measure(nodes, BlendedCurve(pieces, widths, kernel), autoNarrow)
    }

    internal fun measure(nodes: List<CurveNode>, initial: BlendedCurve, autoNarrow: Boolean): CurveCut {
        val pieces = initial.pieces
        val widths = initial.widths.toMutableList()
        var curve = initial
        // Windows are disjoint. Halve only the windows responsible for excess error.
        while (true) {
            val narrow = mutableSetOf<Int>()
            var peak = 0.0
            var sum = 0.0
            var worst = 0.0
            nodes.forEachIndexed { i, node ->
                val start = distances[node.range.first]
                val span = distances[node.range.last] - start
                val samples = sortedSetOf<Double>()
                for (v in node.range.first until node.range.last) {
                    val edge = distances[v + 1] - distances[v]
                    repeat(4) { samples.add(distances[v] + edge * it / 4) }
                }
                samples.add(distances[node.range.last])
                // A narrow window can lie entirely between quarter-edge probes.
                for (j in i - 1..i) if (j in widths.indices && widths[j] > 0.0) {
                    val half = span * widths[j] / node.piece.length
                    for (k in 1..8) samples.add(start + if (j == i) span - half * k / 8 else half * k / 8)
                }
                var previous = start
                var previousSquared = 0.0
                for (original in samples) {
                    val t = (original - start) / span
                    val s = curve.knots[i] + t * node.piece.length
                    val error = curve.at(s).distance(sourceAt(original)).toDouble()
                    if (error > peak) {
                        peak = error
                        worst = original
                    }
                    val squared = error * error
                    sum += (squared + previousSquared) * (original - previous) / 2
                    previous = original
                    previousSquared = squared
                    if (error > max(fit.tolerance, node.maxError)) {
                        for (j in i - 1..i) if (j in widths.indices && abs(s - curve.knots[j + 1]) < widths[j]) {
                            narrow.add(j)
                        }
                    }
                }
            }
            if (!autoNarrow || narrow.isEmpty()) {
                return CurveCut(nodes, curve, peak, sqrt(sum / distances.last()), peak <= fit.tolerance, worst, this)
            }
            for (j in narrow) {
                val half = widths[j] / 2
                widths[j] = if (half < 1e-7 * min(pieces[j].length, pieces[j + 1].length)) 0.0 else half
            }
            curve = BlendedCurve(pieces, widths, initial.kernel, initial.bases)
        }
    }
}

/** Fit a single contour. Preserve the actual vertices of an open polyline. */
fun FLine.fitCurveTree(fit: CurveFit, samples: Int = 256): CurveTree {
    require(nodes.count { it is FLine.MoveTo } == 1) { "Fit one contour at a time" }
    val points = if (nodes.all { it is FLine.MoveTo || it is FLine.LineTo }) nodes.map { it.to }
    else samplePoints(samples)
    return points.fitCurveTree(fit)
}

fun List<Vec2>.fitCurveTree2D(fit: CurveFit) = map { Vec3(it.x, it.y, 0f) }.fitCurveTree(fit)

/** Best-first subdivision. Every accepted parent and both child fits remain available. */
fun List<Vec3>.fitCurveTree(fit: CurveFit): CurveTree {
    require(size >= 2 && all { it.isFinite() })
    val points = map { Vec3(it) }
    val distances = DoubleArray(size)
    for (i in 1..lastIndex) distances[i] = distances[i - 1] + points[i].distance(points[i - 1])
    require(distances.last().isFinite() && distances.last() > 0) { "Need a nonzero stroke" }
    val fitter = SpanFitter(points, distances, fit)
    val root = fitter.best(0..lastIndex, 0)
    val queue = PriorityQueue(compareByDescending<CurveNode> { it.maxError }.thenBy { it.range.first })
    queue.add(root)
    var count = 1
    while (queue.isNotEmpty() && count < fit.maxPieces) {
        val node = queue.remove()
        if (node.maxError <= fit.tolerance || node.depth >= fit.maxDepth) continue
        node.children = fitter.split(node)
        if (node.children.isNotEmpty()) {
            count++
            queue.addAll(node.children)
        }
    }
    return CurveTree(root, fit, points, distances)
}

// Composite trapezoid weights keep dense runs of vertices from dominating the fit.
private inline fun probe(
    points: List<Vec3>, distances: DoubleArray, range: IntRange,
    visit: (Double, Vec3, Double, Int) -> Unit
) {
    val origin = distances[range.first]
    val length = distances[range.last] - origin
    for (i in range.first until range.last) {
        val step = distances[i + 1] - distances[i]
        if (step == 0.0) continue
        for (k in 0..4) {
            val t = (distances[i] - origin + step * (k / 4.0)) / length
            val p = Vec3(points[i]).lerp(points[i + 1], k / 4f)
            visit(t, p, step / if (k == 0 || k == 4) 8 else 4, if (k < 2) i else i + 1)
        }
    }
}

private class SpanFitter(val points: List<Vec3>, val distances: DoubleArray, val fit: CurveFit) {
    private fun cost(node: CurveNode) = fit.costs.of(node.piece) * node.maxError

    fun split(node: CurveNode): List<CurveNode> {
        val a = node.range.first
        val b = node.range.last
        val mid = (distances[a] + distances[b]) / 2
        val interior = (a + 1 until b).filter { distances[it] > distances[a] && distances[it] < distances[b] }
        if (interior.isEmpty()) return emptyList()
        val center = interior.minBy { abs(distances[it] - mid) }
        val corner = interior.maxBy { i ->
            val l = Vec3(points[i]).sub(points[i - 1])
            val r = Vec3(points[i + 1]).sub(points[i])
            if (l.lengthSquared() == 0f || r.lengthSquared() == 0f) 0f else 1f - l.normalize().dot(r.normalize())
        }
        val worst = interior.minBy { abs(it - node.worstIndex) }
        return setOf(center, corner, worst).map { k ->
            listOf(best(a..k, node.depth + 1), best(k..b, node.depth + 1))
        }.minBy { pair ->
            // Combine squared errors over the whole stroke interval. Adding two RMS values
            // gives a split that isolates a single perfect edge an artificial advantage.
            val sum = pair.sumOf { child ->
                val span = distances[child.range.last] - distances[child.range.first]
                val rms = fit.costs.of(child.piece) * child.rmsError
                span * rms * rms
            }
            pair.maxOf(::cost) + 0.1 * sqrt(sum / (distances[b] - distances[a]))
        }
    }

    fun best(range: IntRange, depth: Int): CurveNode {
        val a = points[range.first]
        val b = points[range.last]
        val length = distances[range.last] - distances[range.first]
        fun score(piece: CurvePiece): CurveNode {
            var peak = 0.0
            var worst = range.first
            var sum = 0.0
            probe(points, distances, range) { t, p, weight, index ->
                val e = p.distance(piece.at(t * piece.length)).toDouble()
                if (e > peak) {
                    peak = e
                    worst = index
                }
                sum += e * e * weight
            }
            return CurveNode(range, depth, piece, peak, sqrt(sum / length), worst)
        }

        val line = CurvePiece.Line(a, b)
        var winner = score(line)
        if (line.length > 0 && cost(winner) <= fit.tolerance && winner.maxError <= fit.tolerance) return winner

        // Endpoint-constrained least squares for the Bézier handle, initialized in chord time.
        val offset = Vec3()
        var denominator = 0.0
        probe(points, distances, range) { t, p, weight, _ ->
            val basis = 2 * t * (1 - t)
            offset.fma((weight * basis / length).toFloat(), p.sub(Vec3(a).lerp(b, t.toFloat())))
            denominator += weight * basis * basis / length
        }
        val mid = Vec3(a).lerp(b, 0.5f)
        val handle = Vec3(mid).fma((1 / denominator).toFloat(), offset)
        fun consider(candidate: CurveNode) {
            if (candidate.piece.length > 0 && (winner.piece.length == 0.0 ||
                    cost(candidate) < cost(winner))) winner = candidate
        }
        if (fit.arcs && line.length > 0) {
            // Project onto the plane suggested by the residual, then solve for
            // the circle center on the perpendicular bisector of the chord.
            val axis = Vec3(b).sub(a).normalize()
            val up = Vec3(offset).fma(-axis.dot(offset), axis)
            if (up.length() > length * 1e-7) {
                up.normalize()
                val half = line.length / 2
                var xy = 0.0
                var yy = 0.0
                for (i in range.first + 1 until range.last) {
                    val v = Vec3(points[i]).sub(mid)
                    val x = v.dot(axis).toDouble()
                    val y = v.dot(up).toDouble()
                    val weight = distances[i + 1] - distances[i - 1]
                    xy += weight * y * (x * x + y * y - half * half)
                    yy += weight * y * y
                }
                if (yy > 0) {
                    val h = xy / (2 * yy)
                    val bow = h + sqrt(h * h + half * half)
                    if (bow > max(half * 1e-5, mid.length() * 1e-6) && bow <= length) {
                        consider(score(CurvePiece.Arc(a, Vec3(mid).fma(bow.toFloat(), up), b)))
                    }
                }
            }
        }
        if (winner.piece.length > 0 && cost(winner) <= fit.tolerance && winner.maxError <= fit.tolerance) return winner
        // A returning span needs a nonzero parent even when the endpoints coincide.
        if (fit.quadratics || line.length == 0.0) {
            if (handle.distance(a) == 0f && line.length == 0.0) handle.set(points[range.maxBy { points[it].distance(a) }])
            var quadratic = score(CurvePiece.Quadratic(a, handle, b))
            consider(quadratic)
            // Correct the chord-time estimate against distance-time residuals.
            // Keep a step only if the actual peak improves.
            for (iteration in 0 until 5) {
                if (quadratic.maxError <= fit.tolerance) break
                val delta = Vec3()
                probe(points, distances, range) { t, p, weight, _ ->
                    val residual = p.sub(quadratic.piece.at(t * quadratic.piece.length))
                    delta.fma((weight * 2 * t * (1 - t) / length / denominator).toFloat(), residual)
                }
                handle.add(delta)
                val trial = score(CurvePiece.Quadratic(a, handle, b))
                if (trial.maxError >= quadratic.maxError) break
                quadratic = trial
                consider(trial)
            }
        }
        return winner
    }
}
