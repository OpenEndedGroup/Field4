package afield.geometry.path

import afield.math.linalg.Vec3
import afield.ui.output.PortableFigure
import afield.ui.output.portableFigure
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * A multiscale drawing. Each detail is the vector difference between consecutive
 * cuts at the same distance along the input. All operations retain the Z coordinate.
 */
class CurvePyramid(val tree: CurveTree) {
    private val last = tree.cut()
    val depth = last.nodes.maxOf { it.depth }
    val cuts = List(depth) { tree.cut(it) } + last

    /** Displacement from level i to i + 1. */
    fun detail(i: Int, distance: Double): Vec3 =
        cuts[i + 1].atSource(distance).sub(cuts[i].atSource(distance))

    /** Gain i multiplies detail i. Zeroes give the root and ones give the final fit. */
    fun at(distance: Double, gains: List<Double>): Vec3 {
        require(gains.size == depth && gains.all { it.toFloat().isFinite() })
        // Collect coefficients of each cut first. Unit runs cancel exactly.
        val point = Vec3()
        for (i in cuts.indices) {
            val weight = gains.getOrElse(i - 1) { 1.0 } - gains.getOrElse(i) { 0.0 }
            if (weight != 0.0) point.fma(weight.toFloat(), cuts[i].atSource(distance))
        }
        return point
    }

    /** Include all piece and blend boundaries, even for very short spans. */
    fun distances(perSpan: Int = 8): List<Double> = buildList {
        require(perSpan > 0)
        val breaks = sortedSetOf(0.0, tree.sourceLength)
        cuts.forEach { it.addBreaksTo(breaks) }
        for ((a, b) in breaks.zipWithNext()) repeat(perSpan) { add(a + (b - a) * it / perSpan) }
        add(tree.sourceLength)
    }

    /** Sample the recombined stroke. Negative gains reverse the corresponding displacement. */
    fun reconstruct(gains: List<Double>, perSpan: Int = 8) = FLine().apply {
        distances(perSpan).forEachIndexed { i, s ->
            if (i == 0) moveTo(at(s, gains)) else lineTo(at(s, gains))
        }
    }
}

/** Six simultaneous XY studies. Supply several named pyramids to switch between drawings. */
fun ornamentFigure(drawings: Map<String, CurvePyramid>): PortableFigure {
    require(drawings.isNotEmpty())
    val template = checkNotNull(CurvePyramid::class.java.getResource("/afield/figures/ornament.html")).readText()
    fun Vec3.xy() = buildJsonArray { add(x); add(y) }
    val model = buildJsonArray {
        for ((name, pyramid) in drawings) add(buildJsonObject {
            put("name", name)
            val grid = (pyramid.distances(4) + (0..512).map { pyramid.tree.sourceLength * it / 512 }).distinct().sorted()
            putJsonArray("s") { grid.forEach { add(it) } }
            putJsonArray("source") { pyramid.tree.sourcePoints().forEach { add(it.xy()) } }
            putJsonArray("levels") {
                for (cut in pyramid.cuts) add(buildJsonObject {
                    putJsonArray("path") { grid.forEach { add(cut.atSource(it).xy()) } }
                    putJsonArray("pieces") {
                        cut.curve.pieces.forEachIndexed { i, p ->
                            add(buildJsonObject {
                                put("start", grid.binarySearch(cut.sourceKnots[i]))
                                put("end", grid.binarySearch(cut.sourceKnots[i + 1]))
                                put("a", p.start.xy())
                                put("b", p.end.xy())
                                when (p) {
                                    is CurvePiece.Line -> Unit
                                    is CurvePiece.Quadratic -> put("control", p.control.xy())
                                    is CurvePiece.Arc -> {
                                        put("center", p.center.xy())
                                        put("sweep", p.sweep)
                                        put("radius", p.radius)
                                        put("tangent", p.direction(false).xy())
                                    }
                                }
                                val l = cut.curve.widths.getOrElse(i - 1) { 0.0 }
                                val r = cut.curve.widths.getOrElse(i) { 0.0 }
                                putJsonArray("transfers") {
                                    for (d in listOf(l, p.length - r)) {
                                        val h = p.length / 1000
                                        add(buildJsonArray {
                                            add(p.at(d).xy())
                                            add(p.at(d + h).sub(p.at(d - h)).xy())
                                        })
                                    }
                                }
                            })
                        }
                    }
                })
            }
        })
    }
    return portableFigure("Six studies of a stroke", template, model)
}

/** Compare the six constructions on a single stroke in a portable viewer. */
fun CurveTree.ornamentFigure(): PortableFigure = ornamentFigure(mapOf("Stroke" to CurvePyramid(this)))
