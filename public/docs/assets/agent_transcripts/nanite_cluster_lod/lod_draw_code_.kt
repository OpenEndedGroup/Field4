/*
The cluster DAG's cut drawn beneath the renderer, each cluster in its own colour, twice: the
left torus at the slider's screen-space error threshold, the right at eight times it. A
cluster is drawn when its error, projected to pixels from the camera, is at most the
threshold and its group's error is above it. A torus's triangles are rebuilt whenever its
cut changes.
*/
val (torusPos, torusIdx) = ClusterLod.torus(384, 192)
val dag = ClusterLod.build(torusPos, torusIdx)

val module = moduleHere()
renderer += "cluster-lod" to module
val camera = Camera()
camera.at = vec(0.0, 2.0, 3.6)

var pixels = 1.0
controlGroup("Cluster LOD") {
    slider("Error threshold (pixels), left", min = 0.1, max = 10.0, initialValue = pixels) { pixels = it }
}
displayOpen("Cluster LOD")

// one Mesh per torus, offset left and right
class Copy(val dx: Float, val scale: Double) {
    val mesh = Mesh()
    var shown = listOf<Int>()
}
val copies = [Copy(-1.5f, 1.0), Copy(1.5f, 8.0)]
for ((i, c) in copies.withIndex()) {
    module += "torus$i" to c.mesh
    c.mesh.p = camera.p
    c.mesh.m = camera.m
}

loop {
    val eye = camera.at
    val projScale = (window.height / (2 * Math.tan(Math.toRadians(30.0)))).toFloat()
    for (c in copies) {
        // the eye relative to this copy, since the DAG lives at the origin
        val cut = dag.cutView((pixels * c.scale).toFloat(), eye.x - c.dx, eye.y, eye.z, projScale)
        val ids = cut.map { it.id }
        if (ids == c.shown) continue
        c.shown = ids
        val (p, col4) = dag.coloredSoup(cut)
        val n = p.size / 3
        c.mesh.set(n, n / 3) {
            for (i in 0 until n) {
                pos.add(p[3 * i] + c.dx, p[3 * i + 1], p[3 * i + 2])
                col.add(col4[4 * i], col4[4 * i + 1], col4[4 * i + 2], 1.0)
            }
            for (t in 0 until n / 3) tri.add(3 * t, 3 * t + 1, 3 * t + 2)
        }
        println("threshold ${(pixels * c.scale).f1} px: ${cut.size} clusters, ${n / 3} triangles")
    }
    frame()
    true
}
