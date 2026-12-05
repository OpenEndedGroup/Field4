import afield.geometry.topology.flag.*

// A wheel: hub 6 joined to a rim of six; then 7 joined to rim vertices 0 and 1, and 8 to 1 and 7.
val rim = (0 until 6).map { it to (it + 1) % 6 } + (0 until 6).map { it to 6 }
val graph = FlagGraph.of(9, rim + listOf(0 to 7, 1 to 7, 1 to 8, 7 to 8))
val trace = FlagReducer.reduce(graph)
val positions =
    circleLayout(FlagGraph.cycle(6), 100.0, 100.0, 60.0) +
        mapOf(6 to doubleArrayOf(100.0, 100.0), 7 to doubleArrayOf(170.0, 25.0), 8 to doubleArrayOf(185.0, 85.0))
val black = Img(200, 200, 3, FloatArray(200 * 200 * 3))

fun show(i: Int) {
    val panel = if (i < trace.steps.size) {
        val s = trace.steps[i]
        "step ${i + 1}: " +
            (if (s.vertex != null) "vertex ${s.vertex}" else "edge ${s.edge!!.first}-${s.edge!!.second}") to
            black.drawFLines(
                s.before.toFLines(
                    positions,
                    highlight = s.link,
                    mark = listOfNotNull(s.vertex) + (s.edge?.toList() ?: emptyList()),
                ),
                scale = 2.0,
            )
    } else {
            "done: ${trace.end.vertices.size} vertex left" to
                black.drawFLines(trace.end.toFLines(positions), scale = 2.0)
        }
    showImgGrid(panel, columns = 1, cellSide = 420)
}
controlGroup("reduction") {
    slider("step", min = 0.0, max = trace.steps.size.toDouble(), step = 1.0, initialValue = 0.0) { show(it.toInt()) }
}
show(0)
