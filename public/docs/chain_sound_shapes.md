# The Shape of a Sound

<!-- capture-sources: src/jvmMain/kotlin/afield/graphics/render/TopoSplats.kt src/jvmMain/kotlin/afield/audio/engine/WavFloatArrayLoader.kt -->

What does a sound look like if you stop drawing it against time? Take a short stretch of a
recording and plot each sample against the sample a moment later, and the moment after that. A
steady tone comes back to the same place once per period, so it draws a closed loop; harmonics
bend and knot the loop; a decaying drum spirals inwards. This is a *delay embedding*, the idea
behind Takens' theorem: enough delayed copies of one measurement recover the shape of the system
that made it.

We'll load a `.wav`, embed it with `TopoSplats.takens`, project it to 3D with PCA, and draw the
trajectory as the neighbourhood-fitted Gaussian splats from
[Splats fitted to a point cloud's neighbourhoods](geometry_from_disk.md#splats-fitted-to-a-point-clouds-neighbourhoods).
The audio loader reads our samples, `takens` makes the point cloud and the splat fitter gives
each point its shape.

Listen to a struck drum head loaded like a tabla's, from [Eigendrum](eigendrum.md), and a note of
[the physically modelled piano](sound.md#a-physically-modelled-piano). Then look at the shapes
these two sounds make:

<audio controls preload="metadata" src="assets/eigendrum/disk-syahi.wav"></audio>
<audio controls preload="metadata" src="assets/sound_piano/piano-close.wav"></audio>

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_sound_shapes/instruments.png" wait="40.0" capture="box" open-outputs="true" padding="20" alt="Two delay embeddings, one above the other. The tabla stroke is a tight spiral of tubes winding from a wide purple outer edge in to a yellow ring around an empty centre. The piano note is a tangle: wandering purple strands at the edge closing into a dense knot of teal, green and yellow loops in the middle"}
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
```

![The tabla stroke as an inward spiral, the piano note as a tangled knot](assets/chain_sound_shapes/instruments.png)

The tabla's drum head rings at one dominant mode and loses energy every cycle, so it spirals in: the
outer purple edge is the strike, the yellow ring the decay. The piano note is anything but a loop.
A stiff string's partials are slightly inharmonic, so the partials never line up the same way twice and the
trajectory never closes; what you see is the attack (the wandering outer strands) settling into a
knotted bundle.

## The lag

The lag (the number of samples between coordinates) makes a big difference to the picture.
At a small lag neighbouring coordinates are nearly equal, so the loop is squashed towards the
diagonal. At around a quarter of the fundamental period it opens into a round spiral. With a
much larger lag the loops tilt out of their plane and cross in the projection. Here is the
drum at three lags:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_sound_shapes/lags.png" wait="40.0" capture="box" open-outputs="true" padding="20" alt="The drum stroke embedded at three lags as thin glowing tubes coloured purple to yellow by time: at lag 2 a flattened ellipse of nested loops, at lag 10 a round inward spiral around an empty centre, at lag 40 loops tilted against each other and crossing"}
import afield.audio.engine.WavFloatArrayLoader

val wav = WavFloatArrayLoader.loadWavToFloatArray("public/docs/assets/eigendrum/disk-syahi.wav")
val start = TopoSplats.loudest(wav.samples, 3000)
for (lag in [2, 10, 40]) {
    val sound = TopoSplats.takens(wav.samples, lag = lag, count = 3000, start = start)
    val layout = TopoSplats.normalized(TopoSplats.pca(sound.high))
    val fit = TopoSplats.fit(sound.high, layout, TopoSplats.knn(sound.high, 6, window = 4), surface = 0.0, scale = 0.5)
    showImage(
        TopoSplats.render(TopoSplats.pack(fit, sound.t), sound.size, Vector3f(0f, 0f, 3.4f), 360, 300),
        360,
        300,
        channel = "lag $lag",
    )
}
```

![The drum stroke at lag 2, 10 and 40: a flattened ellipse, a round spiral, crossing tilted loops](assets/chain_sound_shapes/lags.png)

`normalized` rescales every layout to the same size, so a flat loop at a small lag still fills the
frame.

The [`sound_shapes`](agent_transcripts.md#sound_shapes) starting point puts the lag on a slider and
the clip in a variable. Try it with your own `.wav` and see how the shape changes as you vary the lag.

??? aside "What this is, and what it is not"

    The pictures are a PCA projection of an eight-dimensional delay embedding, not the embedding
    itself, so a crossing in the picture can be two strands that are apart in eight dimensions. The
    time window in `knn` keeps a tube from fusing with a strand it only crosses in the projection.
    `takens` is checked by `TopoSplatsTakensTest`: a sine at a quarter-period lag embeds as a flat
    circle of constant radius, noise fills all three principal directions, and a tracked flute clip goes through this page's route to pixels.

## Where to go next

* [Geometry From Disk](geometry_from_disk.md#splats-fitted-to-a-point-clouds-neighbourhoods) for
  the splat fit, choosing needles or discs, and the time window.
* [Audio Curves](audio_curves.md) for the other ways a box reads a `.wav`.
* [A Cellular Automaton You Can Hear](chain_ca_sound.md), a chain that goes the other way, from
  a picture to a sound.
