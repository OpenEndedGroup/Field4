val (pos, idx) = ClusterLod.torus(384, 192)
val dag = ClusterLod.build(pos, idx)
val thresholds = (0..40).map { 1e-5 * Math.pow(10.0, it / 10.0) }
val tris = thresholds.map { t -> dag.cut(t.toFloat()).sumOf { it.triangleCount } }
val chart = Chart(title = "triangles drawn", xLabel = "object-space error threshold", yLabel = "triangles")
chart.xKind = ScaleKind.LOG
chart.yKind = ScaleKind.LOG
chart.line("cut", thresholds, tris)
showChart(chart)
println(
    "${idx.size / 3} triangles, ${dag.levels} levels; ${tris.first()} at ${thresholds.first()}, ${tris.last()} at ${thresholds.last()}",
)
