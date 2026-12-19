import afield.audio.engine.WavFloatArrayLoader

// Point this at any .wav; the loudest 3000 samples are drawn.
val clip = "public/docs/assets/eigendrum/disk-syahi.wav"
val wav = WavFloatArrayLoader.loadWavToFloatArray(clip)
val count = 3000
val start = TopoSplats.loudest(wav.samples, count)

fun draw(lag: Int) {
    val sound = TopoSplats.takens(wav.samples, lag = lag, count = count, start = start)
    val layout = TopoSplats.normalized(TopoSplats.pca(sound.high))
    val fit = TopoSplats.fit(sound.high, layout, TopoSplats.knn(sound.high, 6, window = 4), surface = 0.0, scale = 0.7)
    showImage(
        TopoSplats.render(TopoSplats.pack(fit, sound.t), sound.size, Vector3f(0f, 0f, 3.4f), 720, 540),
        720,
        540,
        channel = "shape",
    )
}
slider("lag (samples)", 1.0, 48.0, 1.0, 10.0, channel = "lag") { draw(it.toInt()) }
draw(10)
