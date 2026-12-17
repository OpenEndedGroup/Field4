val path = TopoSplats.lorenz(1500)
val layout = TopoSplats.pca(path.high)
val neighbours = TopoSplats.knn(path.high, 8)
val eye = Vector3f(0.3f, 0.6f, 4.2f)

// 0 = trajectory (needles along the path), 1 = surface (discs in the local plane).
fun draw(surface: Double) {
    val fit = TopoSplats.fit(path.high, layout, neighbours, surface = surface)
    showImage(TopoSplats.render(TopoSplats.pack(fit, path.t), path.size, eye), 420, 320, channel = "splats")
}
slider("regime: trajectory to surface", 0.0, 1.0, 0.05, 0.0, channel = "regime") { draw(it) }
draw(0.0)
