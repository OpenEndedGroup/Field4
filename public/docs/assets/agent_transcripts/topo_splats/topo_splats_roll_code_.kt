val roll = TopoSplats.swissRoll(1500)
val layout = TopoSplats.tsne(roll) // Smile's exact t-SNE, into 3D
val fit = TopoSplats.fit(roll.high, layout, TopoSplats.knn(roll.high, 12), surface = 1.0, scale = 0.7)

val eye = Vector3f(0f, 0f, 3f)
showImage(TopoSplats.render(TopoSplats.packPoints(layout, roll.t), roll.size, eye), 420, 320, channel = "t-SNE as dots")
showImage(TopoSplats.render(TopoSplats.pack(fit, roll.t), roll.size, eye), 420, 320, channel = "fitted splats")
