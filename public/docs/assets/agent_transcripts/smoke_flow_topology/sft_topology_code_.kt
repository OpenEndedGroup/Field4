import afield.geometry.topology.vectorfield.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
The skeleton of the smoke's flow. The velocity is read back from the GPU as an image,
one pixel per cell, blurred, and VectorFieldTopology finds where it stops and the
separatrices between those points. Three moments of the projected flow as the plume rises, then
the same last moment before the pressure solve, which still has sources and sinks.
*/

fun panel(s: SmokeFlow): Pair<String, Img> {
    // the raw grid is full of cell-sized eddies; blurred, only the rolls of the plume remain
    val raw = VectorFieldTopology.compute(s.flow, minStrength = 0.03).criticalPoints.size
    val topology =
        VectorFieldTopology.compute(s.flow.gaussianBlur(3.0), minStrength = 0.01, maxLength = 400.0, minSpeed = 0.05)
    val counts = topology.criticalPoints.groupingBy { it.type }.eachCount()
    println(
        "frame ${s.frame} ${if (s.projected) "projected" else "before projection"}: " +
            "${topology.criticalPoints.size} points $counts (raw $raw), ${topology.separatrices.size} separatrices, " +
            "readback %.1f ms + %.1f ms".format(s.gpuMillis, s.convertMillis),
    )
    val smoke =
        Img.generateRGB(s.flow.width, s.flow.height) { x, y ->
            val d = s.density.at(x, y)
            val g = 0.6f * d / (0.4f + d)
            Triple(g, g, g)
        }
    val lines =
        topology.streamlines(spacing = 8.0, length = 12.0, minSpeed = 0.05) +
            topology.toFLines() +
            topology.criticalPointsFLine(4.0)
    // a caption longer than about 32 characters is cut off under a 512-pixel panel
    val n = topology.criticalPoints.size
    val label = if (s.projected) "frame ${s.frame}: $n points / $raw raw" else "frame ${s.frame} pre-solve: $n points"
    return label to smoke.drawFLines(lines, scale = 2.0)
}

frames {
    val reads = mutableListOf<SmokeFlow>()
    for (wait in [100, 100, 200]) {
        repeat(wait) { frame() }
        reads += smoke.readFlow().await()
        println("read frame ${reads.last().frame}")
    }
    reads += smoke.readFlow(projected = false).await()
    // the analysis takes seconds per frame, so it runs off the frame loop
    val panels = withContext(Dispatchers.Default) { reads.map { panel(it) } }
    showImgGrid(*panels.toTypedArray(), columns = 4, cellSide = 512)
}
