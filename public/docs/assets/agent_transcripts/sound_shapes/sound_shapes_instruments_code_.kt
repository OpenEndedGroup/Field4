import afield.audio.engine.WavFloatArrayLoader

fun shape(file: String, lag: Int, count: Int, channel: String) {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("public/docs/assets/$file")
    val sound = TopoSplats.takens(wav.samples, lag = lag, count = count, start = TopoSplats.loudest(wav.samples, count))
    val layout = TopoSplats.normalized(TopoSplats.pca(sound.high))
    val fit = TopoSplats.fit(sound.high, layout, TopoSplats.knn(sound.high, 6, window = 4), surface = 0.0, scale = 0.7)
    showImage(
        TopoSplats.render(TopoSplats.pack(fit, sound.t), sound.size, Vector3f(0f, 0f, 3.4f), 480, 400),
        480,
        400,
        channel = channel,
    )
}

shape("eigendrum/disk-syahi.wav", lag = 10, count = 3000, channel = "tabla")
shape("sound_piano/piano-close.wav", lag = 60, count = 3000, channel = "piano")
