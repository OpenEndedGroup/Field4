package afield.geometry.path

import afield.math.linalg.Vec3
import afield.ui.output.PortableFigure
import afield.ui.output.portableFigure
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val viewer = "/afield/figures/curve-construction.html"

private fun constructionViewer(models: JsonArray): PortableFigure {
    val template = checkNotNull(CurveTree::class.java.getResource(viewer)) { "Missing $viewer" }.readText()
    return portableFigure("Curve construction", template, models)
}

private fun Vec3.coordinates() = buildJsonArray { add(x); add(y); add(z) }

private fun BlendedCurve.drawing(nodes: List<CurveNode>, peak: Double, rms: Double) = buildJsonObject {
    put("peak", peak)
    put("rms", rms)
    putJsonArray("pieces") {
        pieces.forEachIndexed { i, piece ->
            val a = knots[i]
            val b = knots[i + 1]
            val left = widths.getOrElse(i - 1) { 0.0 }
            val right = widths.getOrElse(i) { 0.0 }
            add(buildJsonObject {
                put("range", nodes.getOrNull(i)?.range?.toString() ?: i.toString())
                put("length", piece.length)
                put("right", right)
                put("left", left)
                when (piece) {
                    is CurvePiece.Arc -> {
                        put("type", "Arc")
                        put("center", piece.center.coordinates())
                        put("mid", piece.middle.coordinates())
                        put("sweep", piece.sweep)
                    }
                    is CurvePiece.Line -> put("type", "Line")
                    is CurvePiece.Quadratic -> {
                        put("type", "Quadratic")
                        put("control", piece.control.coordinates())
                    }
                }
                // Sample windows independently so even a tiny blend on a long piece is visible.
                putJsonArray("points") {
                    val spans = listOf(a, a + left, b - right, b)
                    for ((j, pair) in spans.zipWithNext().withIndex()) {
                        val (lo, hi) = pair
                        if (hi <= lo) continue
                        val count = if (j == 1) 80 else 24
                        repeat(count) { add(at(lo + (hi - lo) * it / count).coordinates()) }
                    }
                    add(piece.end.coordinates())
                }
            })
        }
    }
    putJsonArray("zones") {
        widths.forEachIndexed { i, width ->
            add(buildJsonArray {
                for (k in -24..24) add(at(knots[i + 1] + width * k / 24).coordinates())
            })
        }
    }
}

private fun CurveTree.model(spatial: Boolean): JsonElement = buildJsonObject {
    val source = sourcePoints()
    put("spatial", spatial)
    putJsonArray("source") { source.forEach { add(it.coordinates()) } }
    val depth = cut().nodes.maxOf { it.depth }
    putJsonArray("cuts") {
        for (level in 0..depth) {
            val cut = cut(level)
            add(cut.curve.drawing(cut.nodes, cut.maxError, cut.rmsError))
        }
    }
}

/**
 * Export the cuts of this fit. The browser can change depth and camera without refitting.
 * Use spatial = true to rotate a stroke in 3D. The model includes all cuts and the source points.
 */
fun CurveTree.constructionFigure(spatial: Boolean = false): PortableFigure =
    constructionViewer(buildJsonArray { add(model(spatial)) })

/** The stroke, helix and single editable join used in the construction drawing lesson. */
fun curveConstructionFigure(): PortableFigure {
    val stroke = (0..360).map { i ->
        val t = i / 360.0
        val y = 32 * StrictMath.sin(10 * t) + 12 * StrictMath.sin(27 * t) + 2 * StrictMath.sin(91 * t)
        Vec3(i.toFloat(), y.toFloat(), 0f)
    }
    val helix = (0..10000).map { i ->
        val t = i / 10000.0 * 12 * Math.PI
        Vec3((StrictMath.cos(t) * 25).toFloat(), (StrictMath.sin(t) * 25).toFloat(),
            (3 * t + 4 * StrictMath.sin(3 * t)).toFloat())
    }
    val join = Vec3(120f, 80f, 0f)
    val chain = BlendedCurve(listOf(
        CurvePiece.Line(Vec3(0f, 80f, 0f), join),
        CurvePiece.Arc(join, Vec3(200f, 0f, 0f), Vec3(280f, 80f, 0f))
    )).withWidth(0, 48.0)
    return constructionViewer(buildJsonArray {
        add(stroke.fitCurveTree(CurveFit(1.5)).model(false))
        add(helix.fitCurveTree(CurveFit(0.5)).model(true))
        add(buildJsonObject {
            putJsonArray("source") { chain.withWidth(0, 0.0).sample(96).forEach { add(it.coordinates()) } }
            putJsonArray("cuts") { add(chain.drawing(emptyList(), 0.0, 0.0)) }
        })
    })
}
