/*
The cluster DAG drawn by task and mesh shaders, on a GPU with mesh shaders (VK_EXT_mesh_shader).
ClusterLodView uploads the DAG once. The task shader runs one invocation per cluster, makes the
cut and a frustum test, and launches mesh workgroups only for the clusters it keeps; the mesh
shader emits their triangles. task, mesh and fragment are properties of this box.
*/
val (torusPos, torusIdx) = ClusterLod.torus(1024, 512, bumps = 0.05f)
val view = ClusterLodView(ClusterLod.build(torusPos, torusIdx))
view.camera.at = vec(2.05, 0.62, 1.0)
view.camera.target = vec(-0.1, -0.2, -0.55)
view.pixels = 6.0

val module = meshModuleHere()
renderer += "cluster-lod-mesh" to module
val clusters = view.attach(MeshMesh(renderer, module))
module += "clusters" to clusters

controlGroup("Cluster LOD") {
    slider("Error threshold (pixels)", min = 0.1, max = 10.0, initialValue = view.pixels) {
        view.pixels = it
        println("${it.f1} px: ${view.drawnTriangles()} triangles in the cut")
    }
}
displayOpen("Cluster LOD")
println(
    "${view.gpu.clusterCount} clusters, ${view.gpu.triangleCount} triangles over ${view.dag.levels} levels; ${clusters.x} task workgroups",
)
println("${view.pixels.f1} px: ${view.drawnTriangles()} triangles in the cut")
