val path = TopoSplats.lorenz(1500)
val layout = TopoSplats.pca(path.high)
val neighbours = TopoSplats.knn(path.high, 8)
val eye = Vector3f(0.3f, 0.6f, 4.2f)

val needles = TopoSplats.fit(path.high, layout, neighbours, surface = 0.0)
val discs = TopoSplats.fit(path.high, layout, neighbours, surface = 1.0)
showImage(TopoSplats.render(TopoSplats.pack(needles, path.t), path.size, eye), 420, 320, channel = "trajectory regime")
showImage(TopoSplats.render(TopoSplats.pack(discs, path.t), path.size, eye), 420, 320, channel = "surface regime")
