/*
The cluster DAG drawn beneath the renderer, with the cut made on the GPU. ClusterLodView uploads the
DAG once. This box's vertex shader reads it, tests every triangle of every level against the cut
and collapses the ones outside it; its fragment shader colours what is left by cluster. Both are
properties of this box: open them with the property switcher and edit them while it runs.
Back left: the slider's threshold. Back right: eight times it.
*/
val (torusPos, torusIdx) = ClusterLod.torus(384, 192)
val view = ClusterLodView(ClusterLod.build(torusPos, torusIdx))
view.camera.at = vec(0.0, 3.4, 3.9)

val module = moduleHere()
renderer += "cluster-lod" to module
// attach each mesh before adding it to the module, so it is never drawn unbound
val near = view.attach(Mesh(renderer, module), place = vec(-1.5, 0.0, -1.3))
val far = view.attach(Mesh(renderer, module), place = vec(1.5, 0.0, -1.3), scale = 8.0)
module += "threshold" to near
module += "eight-times" to far

controlGroup("Cluster LOD") {
    slider("Error threshold (pixels)", min = 0.1, max = 10.0, initialValue = view.pixels) { view.pixels = it }
}
displayOpen("Cluster LOD")
println(
    "${view.gpu.clusterCount} clusters, ${view.gpu.triangleCount} triangles over ${view.dag.levels} levels, uploaded once",
)
