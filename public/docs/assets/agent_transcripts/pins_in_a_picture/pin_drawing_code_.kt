import afield.geometry.conformal.*
import afield.media.image.*

var triangles = false
controlGroup("drawing") {
    checkbox("triangles", initialValue = triangles) { triangles = it }
}

// lines of equal brightness in the painting
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg", 3)
val soft = girl.luma().gaussianBlur(4.0)
val contours = [0.25, 0.4, 0.6].flatMap { soft.isoContourFLines(it, cells = 130) }.filter { it.nodes.size > 26 }
for (line in contours) {
    line.color = vec(1.0, 0.85, 0.35, 1.0)
    line.thickness = 1.5
}
traced.clear()
traced += contours

fun edges(map: MeshMap) = fline {
    val t = map.mesh.triangles
    for (i in t.indices) {
        val a = t[i]
        val b = t[if (i % 3 == 2) i - 2 else i + 1]
        if (a < b) {
            moveTo(map.u[a], map.v[a])
            lineTo(map.u[b], map.v[b])
        }
    }
    color = vec(1.0, 1.0, 1.0, 0.35)
    thickness = 1.0
}

fun ring(at: Vec2, radius: Double, ink: Vec4) = fline {
    circle(at.x, at.y, radius)
    color = ink
    thickness = 3.0
}

// Carried through the map as the frame is made, with the numbers the shader will use.
val layers = FLineLayers(renderer, samplesPerCubic = 6)
renderer.geometryProducers["the drawing"] = {
    val map = bend.map as MeshMap
    val drawn = ArrayList<FLine>()
    drawn += traced.through(map, tolerance = 0.2)
    if (triangles) drawn += edges(map)
    for ((_, at) in pinned) {
        drawn += ring(at, 7.5, vec(0.1, 0.1, 0.1, 1.0))
        drawn += ring(at, 5.0, vec(1.0, 0.3, 0.2, 1.0))
    }
    layers.upload(drawn)
}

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
