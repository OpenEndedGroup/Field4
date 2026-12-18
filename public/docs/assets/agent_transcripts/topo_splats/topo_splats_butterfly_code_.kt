val path = TopoSplats.lorenz() // about 30 loops, lifted into 10 dimensions
val layout = TopoSplats.normalized(TopoSplats.pca(path.high))
// Neighbours must be close in space and within 4 samples in time.
val neighbours = TopoSplats.knn(path.high, 6, window = 4)
val eye = Vector3f(0f, 0f, 3.4f)

fun draw(surface: Double) {
    val fit = TopoSplats.fit(path.high, layout, neighbours, surface = surface, scale = 0.7)
    showImage(
        TopoSplats.render(TopoSplats.pack(fit, path.t), path.size, eye, 720, 540),
        720,
        540,
        channel = "butterfly",
    )
}
slider("regime: tube to sheet", 0.0, 1.0, 0.05, 0.0, channel = "regime") { draw(it) }
draw(0.0)
