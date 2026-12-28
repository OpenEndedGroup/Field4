import afield.geometry.path.*

// The same 361 samples as Stroke. Compare Depth 2 with Depth 3.
val ink =
    (0..360).map { i ->
        val t = i / 360.0
        val y = 32 * StrictMath.sin(10 * t) + 12 * StrictMath.sin(27 * t) + 2 * StrictMath.sin(91 * t)
        vec(i, y, 0)
    }
val drawingTree = ink.fitCurveTree(CurveFit(1.5))
val change = drawingTree.refinement(2)
val bands = change.shapes().onEach {
    it.filled = true
    it.stroked = false
    it.color = vec(0.4, 0.7, 1, 0.4)
}
val edges = change.blend(0.0).apply { color = vec(0.6, 0.8, 1, 0.7) }
val marks =
    change.coarse.errors(96).map { e ->
        fline {
            moveTo(e.approximation)
            lineTo(e.source)
            color = if ((e.lateral ?: 0.0) > 0) vec(1, 0.6, 0.2, 0.8) else vec(0.5, 0.8, 1, 0.8)
        }
    }
fun redraw(amount: Double) {
    val stroke = change.blend(amount).apply {
        color = vec(1, 1, 1, 1)
        thickness = 1.8
    }
    lines(bands + edges + marks + stroke, w = 720.0, h = 250.0, fitToSize = true)
}
redraw(1.0)
controlGroup {
    slider("refinement", -1.0, 2.0, step = 0.01, initialValue = 1.0) { redraw(it) }
}
