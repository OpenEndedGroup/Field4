val path = TopoSplats.lorenz()
val layout = TopoSplats.normalized(TopoSplats.pca(path.high))
val spatial = TopoSplats.knn(path.high, 6) // nearest in space only, no time window
val crossed = TopoSplats.fit(path.high, layout, spatial, surface = 0.0, scale = 0.7)
showImage(
    TopoSplats.render(TopoSplats.pack(crossed, path.t), path.size, Vector3f(0f, 0f, 3.4f), 720, 540),
    720,
    540,
    channel = "needles, space only",
)
