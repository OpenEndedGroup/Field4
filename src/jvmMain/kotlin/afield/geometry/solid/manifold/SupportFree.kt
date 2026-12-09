@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.geometry.solid.manifold

import afield.geometry.path.FLine
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Support-free layer printing: slice a [Solid] into planar layers and trim each layer so that no
 * part of it overhangs the layer below by more than a set distance.
 *
 * The method follows Zhi and Akbarzadeh, *Support-free planar shell printing*
 * ([arXiv:2611.00371](https://arxiv.org/abs/2611.00371)): go up the stack one layer at a time and
 * intersect each sliced layer with the layer below — already trimmed — grown by the overhang limit.
 * Because every operation is a Clipper region boolean, every trimmed layer is a set of closed
 * contours, outlines counter-clockwise and holes clockwise, and a continuous toolpath can be threaded
 * through them with [SupportFreeLayers.toolpath].
 */

/**
 * One layer of a [SupportFreeLayers] stack, in plain Kotlin coordinates (no native handles).
 *
 * @property z the cutting height, a layer midpoint.
 * @property sliced the layer as [Solid.slice] cut it, before trimming.
 * @property trimmed the layer after trimming; the part that can be printed without support.
 * @property overhang the measured overhang of [trimmed] over the layer below: the largest distance
 *   from any point of its boundary to the trimmed region underneath. `0.0` for the first layer.
 * @property slicedOverhang the same measurement for [sliced] against the untrimmed layer below, which
 *   is what the shape would ask of a printer with no trimming.
 */
class PrintLayer(
    val z: Double,
    val sliced: List<List<Pair<Double, Double>>>,
    val trimmed: List<List<Pair<Double, Double>>>,
    val overhang: Double,
    val slicedOverhang: Double,
) {
    /** Area of [sliced]. */
    val slicedArea: Double get() = sliced.sumOf { signedArea(it) }

    /** Area of [trimmed]. */
    val trimmedArea: Double get() = trimmed.sumOf { signedArea(it) }

    /** `true` when every trimmed contour is a real closed ring wound the way its nesting says. */
    val isConsistentlyOriented: Boolean get() = contoursConsistentlyOriented(trimmed)

    /** The trimmed contours as closed [FLine]s at height [z]. */
    fun toFLines(): List<FLine> = ringsToFLines(trimmed, z)

    /** The untrimmed contours as closed [FLine]s at height [z]. */
    fun slicedFLines(): List<FLine> = ringsToFLines(sliced, z)
}

/**
 * A stack of trimmed layers from [Solid.supportFreeLayers].
 *
 * ```kotlin
 * val stack = part.supportFreeLayers(layerHeight = 0.4, overhangLimit = 0.2)
 * println("max overhang ${stack.maxOverhang} of ${stack.overhangLimit}, kept ${stack.keptFraction}")
 * display(stack.toolpath())
 * ```
 */
class SupportFreeLayers(
    val layerHeight: Double,
    val overhangLimit: Double,
    val layers: List<PrintLayer>,
) {
    /** The largest measured [PrintLayer.overhang] across the stack; at most [overhangLimit] up to polygon tolerance. */
    val maxOverhang: Double get() = layers.maxOfOrNull { it.overhang } ?: 0.0

    /** The largest overhang the untrimmed slices have, for comparison. */
    val maxSlicedOverhang: Double get() = layers.maxOfOrNull { it.slicedOverhang } ?: 0.0

    /** Trimmed area over sliced area, summed over every layer: the share of the part that prints. */
    val keptFraction: Double
        get() {
            val total = layers.sumOf { it.slicedArea }
            return if (total <= 0.0) 0.0 else layers.sumOf { it.trimmedArea } / total
        }

    /** The overhang angle from vertical that [overhangLimit] allows at [layerHeight], in degrees. */
    val overhangAngleDegrees: Double get() = Math.toDegrees(kotlin.math.atan2(overhangLimit, layerHeight))

    /** Every trimmed contour, as closed [FLine]s at their layer heights. */
    fun toFLines(): List<FLine> = layers.flatMap { it.toFLines() }

    /** Every untrimmed contour, as closed [FLine]s at their layer heights. */
    fun slicedFLines(): List<FLine> = layers.flatMap { it.slicedFLines() }

    /**
     * One continuous path through every trimmed contour, bottom to top.
     *
     * Contours within a layer are visited nearest-first, and each one starts at its vertex nearest to
     * where the path already is, so consecutive layers line up and the step between them is short
     * wherever the shape allows. Each contour is closed back to its own start before the path moves on.
     * [toolpathJumps] gives the length of every connecting move.
     *
     * @param spiral on a layer with exactly one contour, climb steadily from the layer's height to the
     *   next one's over the length of the loop instead of printing it flat, the way a vase mode does,
     *   so a stack of single loops becomes one helix with no step between layers at all. Layers with
     *   several contours stay flat.
     */
    fun toolpath(spiral: Boolean = false): FLine = threadToolpath(spiral).first

    /** Length of each move between consecutive contours of [toolpath], in path order. */
    fun toolpathJumps(spiral: Boolean = false): List<Double> = threadToolpath(spiral).second

    private fun threadToolpath(spiral: Boolean): Pair<FLine, List<Double>> {
        val line = FLine()
        val jumps = ArrayList<Double>()
        var at: Triple<Double, Double, Double>? = null
        for (layer in layers) {
            val remaining = layer.trimmed.filter { it.size >= 3 }.toMutableList()
            while (remaining.isNotEmpty()) {
                var bestRing = 0
                var bestIndex = 0
                var bestDistance = Double.POSITIVE_INFINITY
                val here = at
                if (here != null) {
                    remaining.forEachIndexed { r, ring ->
                        ring.forEachIndexed { i, p ->
                            val d = hypot(p.first - here.first, p.second - here.second)
                            if (d < bestDistance) {
                                bestDistance = d
                                bestRing = r
                                bestIndex = i
                            }
                        }
                    }
                }
                val climbs = spiral && layer.trimmed.count { it.size >= 3 } == 1
                val ring = remaining.removeAt(bestRing)
                val perimeter = ring.indices.sumOf { i ->
                    val a = ring[i]
                    val b = ring[(i + 1) % ring.size]
                    hypot(b.first - a.first, b.second - a.second)
                }
                var travelled = 0.0
                var z = layer.z
                for (k in 0..ring.size) {
                    val p = ring[(bestIndex + k) % ring.size]
                    if (k > 0) {
                        val q = ring[(bestIndex + k - 1) % ring.size]
                        travelled += hypot(p.first - q.first, p.second - q.second)
                    }
                    z = if (climbs && perimeter > 0.0) layer.z + layerHeight * travelled / perimeter else layer.z
                    if (here == null && k == 0) {
                        line.moveTo(p.first, p.second, z)
                    } else {
                        if (k == 0) {
                            jumps += sqrt(
                                (p.first - here!!.first).let { it * it } +
                                    (p.second - here.second).let { it * it } +
                                    (z - here.third).let { it * it },
                            )
                        }
                        line.lineTo(p.first, p.second, z)
                    }
                }
                val end = ring[bestIndex]
                at = Triple(end.first, end.second, z)
            }
        }
        return line to jumps
    }
}

/**
 * The per-layer overhang distance that a printer able to bridge [degrees] from vertical allows at
 * [layerHeight]: `layerHeight * tan(degrees)`. 45 degrees at a 0.4 mm layer is 0.4 mm.
 */
fun overhangLimitForAngle(layerHeight: Double, degrees: Double): Double = layerHeight * tan(Math.toRadians(degrees))

/**
 * Slice this solid into layers [layerHeight] apart and trim each so it overhangs the trimmed layer
 * below by at most [overhangLimit].
 *
 * Layer `i` is cut at the midpoint `zMin + layerHeight * (i + 0.5)` (see [Solid.slice] for why
 * midpoints). The first layer is kept whole: it sits on the bed. Every later layer is
 * `slice(z) and below.offset(overhangLimit, ROUND)`, so its boundary stays within [overhangLimit] of
 * printed material. What is trimmed away is gone for every layer above it too, which is the price of
 * printing without support: a region that only overhangs is not printed at all.
 *
 * Every layer's overhang is measured, not assumed (see [PrintLayer.overhang]). Because the round
 * joins of the offset are polygon chords lying inside the true circle, the measured value does not
 * exceed [overhangLimit] beyond Clipper's rounding.
 *
 * @param minFeature when positive, each trimmed layer is opened by this radius (shrunk and regrown)
 *   to drop slivers thinner than a bead. Opening only removes material, so the overhang bound holds.
 * @param circularSegments segments in a full circle for the round offset.
 * @param tolerance each trimmed layer is simplified to within this distance. Without it, the round
 *   joins of every offset pile onto the next layer's boundary and the vertex count roughly doubles
 *   per layer: a gyroid sheet went from 1,400 to 52,000 vertices in six layers. The offset is
 *   shrunk by three times this amount to pay for the simplification, so the bound still holds.
 * @param shellThickness when positive, treat the part as a thin shell of about this horizontal wall
 *   thickness. A wall that flares out faster than the limit is then not cut away but leaned back:
 *   wherever a piece of the slice overhangs, the band of the reachable region (the layer below grown
 *   by the limit) that lies within [shellThickness] of that region's edge, on the side facing the
 *   piece, is printed in its place. The printed wall keeps its thickness and climbs at the limit
 *   angle instead of thinning to nothing within a few layers. Everything printed still lies inside
 *   the reachable region, so the overhang bound holds; a layer can then hold material that is not in
 *   the designed slice. This stands in for the curve-level shell treatment of the paper.
 */
fun Solid.supportFreeLayers(
    layerHeight: Double,
    overhangLimit: Double,
    minFeature: Double = 0.0,
    shellThickness: Double = 0.0,
    circularSegments: Int = 64,
    tolerance: Double = 0.02 * min(layerHeight, overhangLimit),
): SupportFreeLayers {
    require(tolerance >= 0.0 && (overhangLimit == 0.0 || 3.0 * tolerance <= overhangLimit)) {
        "tolerance must be between 0 and a third of overhangLimit, got $tolerance"
    }
    require(layerHeight > 0.0) { "layerHeight must be positive, got $layerHeight" }
    require(overhangLimit >= 0.0) { "overhangLimit must not be negative, got $overhangLimit" }
    require(shellThickness >= 0.0) { "shellThickness must not be negative, got $shellThickness" }
    val zMin = bounds.min.z.toDouble()
    val height = bounds.max.z.toDouble() - zMin
    val count = max(1, floor(height / layerHeight).toInt())
    val layers = ArrayList<PrintLayer>(count)
    var below: Section? = null
    var slicedBelow: List<List<Pair<Double, Double>>>? = null
    var trimmedBelow: List<List<Pair<Double, Double>>>? = null
    try {
        for (i in 0 until count) {
            val z = zMin + layerHeight * (i + 0.5)
            val cut = slice(z)
            val trimmed: Section = if (below == null) {
                cut.copy()
            } else {
                // Grow by a little less than the limit and simplify, so the result's error budget
                // (2 * tolerance from the two simplifications) keeps it inside the limit.
                val offset = below.offset(max(0.0, overhangLimit - 3.0 * tolerance), JoinType.ROUND, circularSegments = circularSegments)
                val grown = offset.simplified(tolerance)
                offset.close()
                var raw = cut and grown
                if (shellThickness > 0.0) {
                    val leaned = leanedShell(cut, grown, shellThickness, max(tolerance, 1e-6), circularSegments)
                    val joined = raw + leaned
                    leaned.close()
                    raw.close()
                    raw = joined
                }
                grown.close()
                if (minFeature > 0.0) {
                    val shrunk = raw.offset(-minFeature, JoinType.ROUND, circularSegments = circularSegments)
                    val opened = shrunk.offset(minFeature, JoinType.ROUND, circularSegments = circularSegments)
                    shrunk.close()
                    // Opening rounds outward a hair at chords; clip back so it can only remove.
                    val clipped = opened and raw
                    opened.close()
                    raw.close()
                    raw = clipped
                }
                val simple = raw.simplified(tolerance)
                raw.close()
                simple
            }
            val slicedRings = cut.toDoublePolygons()
            val trimmedRings = trimmed.toDoublePolygons()
            cut.close()
            val step = max(overhangLimit, layerHeight) / 8.0
            val overhang = trimmedBelow?.let { overhangOf(trimmedRings, it, step) } ?: 0.0
            val slicedOverhang = slicedBelow?.let { overhangOf(slicedRings, it, step) } ?: 0.0
            layers += PrintLayer(z, slicedRings, trimmedRings, overhang, slicedOverhang)
            below?.close()
            below = trimmed
            slicedBelow = slicedRings
            trimmedBelow = trimmedRings
        }
    } finally {
        below?.close()
    }
    return SupportFreeLayers(layerHeight, overhangLimit, layers)
}

/**
 * The material a thin shell prints in place of the parts of [cut] that lie outside [grown]: for each
 * overhanging piece, the rim of [grown] (its points within [thickness] of its edge) that lies within
 * the piece's distance to [grown] plus [thickness] of the piece. Always inside [grown].
 */
private fun leanedShell(cut: Section, grown: Section, thickness: Double, tolerance: Double, circularSegments: Int): Section {
    val grownRings = grown.toDoublePolygons()
    if (grownRings.isEmpty()) return Section.empty()
    val overhanging = cut - grown
    val pieces = overhanging.decompose()
    overhanging.close()
    val inner = grown.offset(-thickness, JoinType.ROUND, circularSegments = circularSegments)
    val rim = grown - inner
    inner.close()
    val region = RegionDistance(grownRings)
    val bands = ArrayList<Section>()
    for (piece in pieces) {
        val rings = piece.toDoublePolygons()
        // Slivers left by polygon rounding along a boundary that does not really overhang.
        if (rings.sumOf { signedArea(it) } > tolerance * thickness) {
            val gap = rings.minOf { ring -> ring.minOf { p -> region.distance(p.first, p.second) } }
            val reach = piece.offset(gap + thickness, JoinType.ROUND, circularSegments = circularSegments)
            bands += rim and reach
            reach.close()
        }
        piece.close()
    }
    rim.close()
    if (bands.isEmpty()) return Section.empty()
    val all = Section.union(bands)
    bands.forEach { it.close() }
    return all
}

/**
 * The overhang of region [upper] over region [lower]: the largest distance from a point on
 * [upper]'s boundary to [lower] (zero where the point is over [lower]). Both are contour lists wound
 * as [Section.toDoublePolygons] winds them, read under [FillRule.POSITIVE]. Boundary edges are
 * sampled at most [step] apart. An empty [upper] has overhang `0.0`; a non-empty [upper] over an
 * empty [lower] has infinite overhang.
 */
fun overhangOf(
    upper: List<List<Pair<Double, Double>>>,
    lower: List<List<Pair<Double, Double>>>,
    step: Double,
): Double {
    require(step > 0.0) { "step must be positive, got $step" }
    val rings = upper.filter { it.size >= 2 }
    if (rings.isEmpty()) return 0.0
    val region = RegionDistance(lower)
    if (region.isEmpty) return Double.POSITIVE_INFINITY
    var worst = 0.0
    for (ring in rings) {
        for (i in ring.indices) {
            val a = ring[i]
            val b = ring[(i + 1) % ring.size]
            val n = max(1, ceil(hypot(b.first - a.first, b.second - a.second) / step).toInt())
            for (k in 0 until n) {
                val t = k.toDouble() / n
                worst = max(worst, region.distance(a.first + (b.first - a.first) * t, a.second + (b.second - a.second) * t))
            }
        }
    }
    return worst
}

/**
 * `true` when every contour has at least three vertices and a non-zero area, and is wound
 * counter-clockwise when it is nested inside an even number of the others (an outline) and clockwise
 * when inside an odd number (a hole).
 */
fun contoursConsistentlyOriented(contours: List<List<Pair<Double, Double>>>): Boolean {
    for ((index, ring) in contours.withIndex()) {
        if (ring.size < 3) return false
        val area = signedArea(ring)
        if (abs(area) < 1e-14) return false
        // Test a point just inside an edge rather than a vertex, which can touch a neighbour.
        val probe = interiorProbe(ring)
        var depth = 0
        for ((other, otherRing) in contours.withIndex()) {
            if (other != index && windingOf(otherRing, probe.first, probe.second) != 0) depth++
        }
        if ((depth % 2 == 0) != (area > 0.0)) return false
    }
    return true
}

internal fun signedArea(ring: List<Pair<Double, Double>>): Double {
    var sum = 0.0
    for (i in ring.indices) {
        val a = ring[i]
        val b = ring[(i + 1) % ring.size]
        sum += a.first * b.second - b.first * a.second
    }
    return sum * 0.5
}

private fun interiorProbe(ring: List<Pair<Double, Double>>): Pair<Double, Double> {
    // The midpoint of the longest edge, nudged a little into the area the ring encloses: to the
    // left of a counter-clockwise ring, to the right of a clockwise one.
    var best = 0
    var bestLength = -1.0
    for (i in ring.indices) {
        val a = ring[i]
        val b = ring[(i + 1) % ring.size]
        val l = hypot(b.first - a.first, b.second - a.second)
        if (l > bestLength) {
            bestLength = l
            best = i
        }
    }
    val a = ring[best]
    val b = ring[(best + 1) % ring.size]
    val sign = if (signedArea(ring) > 0.0) 1.0 else -1.0
    val nx = -(b.second - a.second) / bestLength * sign
    val ny = (b.first - a.first) / bestLength * sign
    val eps = bestLength * 1e-4
    return Pair((a.first + b.first) * 0.5 + nx * eps, (a.second + b.second) * 0.5 + ny * eps)
}

private fun windingOf(ring: List<Pair<Double, Double>>, x: Double, y: Double): Int {
    var w = 0
    for (i in ring.indices) {
        val a = ring[i]
        val b = ring[(i + 1) % ring.size]
        w += crossing(a.first, a.second, b.first, b.second, x, y)
    }
    return w
}

private fun crossing(ax: Double, ay: Double, bx: Double, by: Double, x: Double, y: Double): Int {
    if (ay <= y) {
        if (by > y && (bx - ax) * (y - ay) - (x - ax) * (by - ay) > 0) return 1
    } else if (by <= y && (bx - ax) * (y - ay) - (x - ax) * (by - ay) < 0) {
        return -1
    }
    return 0
}

private fun ringsToFLines(rings: List<List<Pair<Double, Double>>>, z: Double): List<FLine> = rings.mapNotNull { ring ->
    if (ring.size < 2) return@mapNotNull null
    val line = FLine()
    ring.forEachIndexed { i, p -> if (i == 0) line.moveTo(p.first, p.second, z) else line.lineTo(p.first, p.second, z) }
    line.lineTo(ring[0].first, ring[0].second, z)
    line
}

/**
 * Distance from a point to a region under [FillRule.POSITIVE], with edges bucketed on a grid so a
 * layer of thousands of vertices can be queried thousands of times.
 */
private class RegionDistance(rings: List<List<Pair<Double, Double>>>) {
    private val ax: DoubleArray
    private val ay: DoubleArray
    private val bx: DoubleArray
    private val by: DoubleArray
    val isEmpty: Boolean
    private val x0: Double
    private val y0: Double
    private val cell: Double
    private val nx: Int
    private val ny: Int
    private val cells: Array<IntArray>
    private val rows: Array<IntArray>
    private val stamp: IntArray
    private var query = 0

    init {
        val edges = ArrayList<DoubleArray>()
        for (ring in rings) {
            if (ring.size < 3) continue
            for (i in ring.indices) {
                val a = ring[i]
                val b = ring[(i + 1) % ring.size]
                edges += doubleArrayOf(a.first, a.second, b.first, b.second)
            }
        }
        isEmpty = edges.isEmpty()
        ax = DoubleArray(edges.size) { edges[it][0] }
        ay = DoubleArray(edges.size) { edges[it][1] }
        bx = DoubleArray(edges.size) { edges[it][2] }
        by = DoubleArray(edges.size) { edges[it][3] }
        stamp = IntArray(edges.size)
        if (isEmpty) {
            x0 = 0.0; y0 = 0.0; cell = 1.0; nx = 1; ny = 1
            cells = arrayOf(IntArray(0))
            rows = arrayOf(IntArray(0))
        } else {
            val minX = min(ax.min(), bx.min())
            val minY = min(ay.min(), by.min())
            val maxX = max(ax.max(), bx.max())
            val maxY = max(ay.max(), by.max())
            val extent = max(max(maxX - minX, maxY - minY), 1e-9)
            val side = max(4, min(256, sqrt(edges.size.toDouble()).toInt()))
            cell = extent / side
            x0 = minX
            y0 = minY
            nx = max(1, ceil((maxX - minX) / cell).toInt() + 1)
            ny = max(1, ceil((maxY - minY) / cell).toInt() + 1)
            val cellLists = Array(nx * ny) { ArrayList<Int>() }
            val rowLists = Array(ny) { ArrayList<Int>() }
            for (e in edges.indices) {
                val cx0 = cx(min(ax[e], bx[e]))
                val cx1 = cx(max(ax[e], bx[e]))
                val cy0 = cy(min(ay[e], by[e]))
                val cy1 = cy(max(ay[e], by[e]))
                for (j in cy0..cy1) {
                    rowLists[j] += e
                    for (i in cx0..cx1) cellLists[j * nx + i] += e
                }
            }
            cells = Array(cellLists.size) { cellLists[it].toIntArray() }
            rows = Array(ny) { rowLists[it].toIntArray() }
        }
    }

    private fun cx(x: Double) = ((x - x0) / cell).toInt().coerceIn(0, nx - 1)

    private fun cy(y: Double) = ((y - y0) / cell).toInt().coerceIn(0, ny - 1)

    fun contains(x: Double, y: Double): Boolean {
        if (y < y0 || y > y0 + ny * cell) return false
        var w = 0
        for (e in rows[cy(y)]) w += crossing(ax[e], ay[e], bx[e], by[e], x, y)
        return w > 0
    }

    fun distance(x: Double, y: Double): Double {
        if (contains(x, y)) return 0.0
        query++
        if (query == Int.MAX_VALUE) {
            stamp.fill(0)
            query = 1
        }
        val qx = floor((x - x0) / cell).toInt()
        val qy = floor((y - y0) / cell).toInt()
        var best = Double.POSITIVE_INFINITY
        // Distance from the query to the grid's own box, so a far-away point starts at the right ring.
        val outside = max(0, max(max(-qx, qx - (nx - 1)), max(-qy, qy - (ny - 1))))
        var r = max(0, outside - 1)
        val maxRing = outside + max(nx, ny) + 1
        while (r <= maxRing) {
            for (j in qy - r..qy + r) {
                if (j < 0 || j >= ny) continue
                val edge = j == qy - r || j == qy + r
                var i = qx - r
                while (i <= qx + r) {
                    if (i in 0 until nx) {
                        for (e in cells[j * nx + i]) {
                            if (stamp[e] == query) continue
                            stamp[e] = query
                            best = min(best, segmentDistance(x, y, ax[e], ay[e], bx[e], by[e]))
                        }
                    }
                    i += if (edge || r == 0) 1 else 2 * r
                }
            }
            // Every edge not yet seen lies in a ring beyond r, at least r * cell away.
            if (best <= r * cell) break
            r++
        }
        return best
    }
}

private fun segmentDistance(x: Double, y: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
    val dx = bx - ax
    val dy = by - ay
    val l2 = dx * dx + dy * dy
    val t = if (l2 <= 0.0) 0.0 else (((x - ax) * dx + (y - ay) * dy) / l2).coerceIn(0.0, 1.0)
    return hypot(x - (ax + t * dx), y - (ay + t * dy))
}
