import afield.media.image.*

// Lines of equal brightness in the painting, and its edge.
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg", 3)
val soft = girl.luma().gaussianBlur(4.0)
val source =
    [0.25, 0.4, 0.6].flatMap { soft.isoContourFLines(it, cells = 130) }.filter { it.nodes.size > 26 } +
        fline { rect(0.0, 0.0, 544.0, 640.0) }
for (line in source) {
    line.color = vec(1.0, 0.85, 0.35, 1.0)
    line.thickness = 1.5
}

// Carried through the map as the frame is made, with the numbers the shader will use.
val layers = FLineLayers(renderer, samplesPerCubic = 6)
renderer.geometryProducers["the drawing"] = { layers.upload(source.through(warp, tolerance = 0.2)) }

val module = moduleHere {
    depthTest = false
    depthWrite = false
}
val strokes = Mesh()
module += "strokes" to strokes
strokes.vertices = { layers.strokes.buffer }
strokes.count = { layers.strokes.count }
strokes.view = { shown }
strokes.viewport = {
    val size = renderer.swapChain.swapChainExtent
    vec(size.width(), size.height())
}
renderer += "lines" to module

loop {
    // two triangles for each segment
    strokes.resize(6 * max(0, layers.strokes.count - 1))
    if (renderer.frameCounter % 30 == 0L) markdown("lines", "${layers.stats}")
}
