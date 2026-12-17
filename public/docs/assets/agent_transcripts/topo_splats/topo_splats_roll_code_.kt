val roll = TopoSplats.swissRoll(1500) // 1,500 samples in 10 dimensions
val layout = TopoSplats.jitteredPca(roll, jitter = 0.04)
val neighbours = TopoSplats.knn(roll.high, 12) // neighbours in the original space
val fit = TopoSplats.fit(roll.high, layout, neighbours, surface = 1.0, scale = 0.7)

val eye = Vector3f(0.6f, 2.0f, 3.6f)
val points = TopoSplats.render(TopoSplats.packPoints(layout, roll.t), roll.size, eye)
val splats = TopoSplats.render(TopoSplats.pack(fit, roll.t), roll.size, eye)
showImage(points, 420, 320, channel = "points")
showImage(splats, 420, 320, channel = "fitted splats")
