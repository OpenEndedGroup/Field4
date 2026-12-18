# The Shape of a Sound

<!-- capture-sources: src/jvmMain/kotlin/afield/graphics/render/TopoSplats.kt src/jvmMain/kotlin/afield/audio/engine/WavFloatArrayLoader.kt -->

What does a sound look like if you stop drawing it against time? Take a few milliseconds of a
recording and plot each sample against the sample a moment later, and the moment after that. A
steady tone comes back to the same place once per period, so it draws a closed loop; harmonics
bend and knot the loop; a decaying drum spirals inwards. This is a *delay embedding*, the idea
behind Takens' theorem: enough delayed copies of one measurement recover the shape of the system
that made it.

We'll load a `.wav`, embed it with `TopoSplats.takens`, project it to 3D with PCA, and draw the
trajectory as the neighbourhood-fitted Gaussian splats from
[Splats fitted to a point cloud's neighbourhoods](geometry_from_disk.md#splats-fitted-to-a-point-clouds-neighbourhoods).
Three subsystems that do not know about each other: the audio loader, the embedding, and the splat
fit and rasterizer.

Here is the flute from [Waveform Morphing](waveform_morph.md), 68 ms of its loudest note:

<audio controls preload="metadata" src="assets/waveform_morph/flute-source.wav"></audio>

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_sound_shapes/flute.png" wait="30.0" capture="box" open-outputs="true" padding="20" scale="1.5" alt="A flute note's delay embedding drawn as glowing tubes on a dark background: three nested, slightly tilted rings, each with a row of small kinks along it, coloured purple through green to yellow by time so the colours wind round every ring"}
import afield.audio.engine.WavFloatArrayLoader

val wav = WavFloatArrayLoader.loadWavToFloatArray("public/docs/assets/waveform_morph/flute-source.wav")
val count = 1500 // samples to draw, 68 ms at 22050 Hz
val start = TopoSplats.loudest(wav.samples, count)

// Each row is 8 samples, 4 apart: the signal now, 0.18 ms later, 0.36 ms later, ...
val sound = TopoSplats.takens(wav.samples, lag = 4, dims = 8, count = count, start = start)
val layout = TopoSplats.normalized(TopoSplats.pca(sound.high))
// Neighbours close in the embedding and within 4 samples in time, so each tube stays on its own loop.
val neighbours = TopoSplats.knn(sound.high, 6, window = 4)
val fit = TopoSplats.fit(sound.high, layout, neighbours, surface = 0.0, scale = 0.7)
showImage(TopoSplats.render(TopoSplats.pack(fit, sound.t), sound.size, Vector3f(0f, 0f, 3.4f), 720, 540), 720, 540, channel = "flute")
```

![A flute note's delay embedding drawn as glowing tubes: nested tilted rings with small kinks, coloured by time](assets/chain_sound_shapes/flute.png)

The note's period is the trip round one ring. There is more than one ring because the note is not
perfectly steady: its loudness and its breath noise move the loop from one period to the next, and
time-coloured strands show the drift. The kinks are the flute's upper harmonics.

## Three instruments, three shapes

The same few lines, wrapped in a function, on a struck drum head loaded like a tabla's, from [Eigendrum](eigendrum.md), and a note of
[the physically modelled piano](sound.md#a-physically-modelled-piano):

<audio controls preload="metadata" src="assets/eigendrum/disk-syahi.wav"></audio>
<audio controls preload="metadata" src="assets/sound_piano/piano-close.wav"></audio>

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_sound_shapes/instruments.png" wait="40.0" capture="box" open-outputs="true" padding="20" alt="Two delay embeddings side by side. The tabla stroke is a tight spiral of tubes winding from a wide purple outer edge in to a yellow ring around an empty centre. The piano note is a tangle: wandering purple strands at the edge closing into a dense knot of red, green and yellow loops in the middle"}
import afield.audio.engine.WavFloatArrayLoader

fun shape(file: String, lag: Int, count: Int, channel: String) {
    val wav = WavFloatArrayLoader.loadWavToFloatArray("public/docs/assets/$file")
    val sound = TopoSplats.takens(wav.samples, lag = lag, count = count, start = TopoSplats.loudest(wav.samples, count))
    val layout = TopoSplats.normalized(TopoSplats.pca(sound.high))
    val fit = TopoSplats.fit(sound.high, layout, TopoSplats.knn(sound.high, 6, window = 4), surface = 0.0, scale = 0.7)
    showImage(TopoSplats.render(TopoSplats.pack(fit, sound.t), sound.size, Vector3f(0f, 0f, 3.4f), 480, 400), 480, 400, channel = channel)
}

shape("eigendrum/disk-syahi.wav", lag = 10, count = 3000, channel = "tabla")
shape("sound_piano/piano-close.wav", lag = 60, count = 3000, channel = "piano")
```

![The tabla stroke as an inward spiral, the piano note as a tangled knot](assets/chain_sound_shapes/instruments.png)

The tabla's drum head rings at one dominant mode and loses energy every cycle, so it spirals in: the
outer purple edge is the strike, the yellow ring the decay. The piano note is anything but a loop.
Its strings are slightly inharmonic, so the partials never line up the same way twice and the
trajectory never closes; what you see is the attack (the wandering outer strands) settling into a
knotted bundle.

## The lag

The lag is the one number that matters. Too small and every coordinate is nearly the same sample,
so the trajectory collapses onto the diagonal; around a quarter of the fundamental period the loop
opens; much larger and the coordinates stop being related, so the shape folds over itself. The
flute at three lags:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_sound_shapes/lags.png" wait="40.0" capture="box" open-outputs="true" padding="20" alt="The flute embedded three times. At lag 1 it is a long thin needle-like ellipse; at lag 4 it is the open nested rings; at lag 16 the rings fold into a crumpled, self-crossing figure"}
import afield.audio.engine.WavFloatArrayLoader

val wav = WavFloatArrayLoader.loadWavToFloatArray("public/docs/assets/waveform_morph/flute-source.wav")
val start = TopoSplats.loudest(wav.samples, 1500)
for (lag in [1, 4, 16]) {
    val sound = TopoSplats.takens(wav.samples, lag = lag, count = 1500, start = start)
    val layout = TopoSplats.normalized(TopoSplats.pca(sound.high))
    val fit = TopoSplats.fit(sound.high, layout, TopoSplats.knn(sound.high, 6, window = 4), surface = 0.0, scale = 0.7)
    showImage(TopoSplats.render(TopoSplats.pack(fit, sound.t), sound.size, Vector3f(0f, 0f, 3.4f), 360, 300), 360, 300, channel = "lag $lag")
}
```

![The flute at lag 1, 4 and 16: a thin ellipse, open rings, a folded figure](assets/chain_sound_shapes/lags.png)

`normalized` rescales every layout to the same size, which is why the lag-1 picture is not a dot:
it is a very flat loop, stretched to fill the frame.

The [`sound_shapes`](agent_transcripts.md#sound_shapes) starting point puts the lag on a slider and
the clip in a variable, so you can drag through the fold and point it at any `.wav`.

??? aside "What this is, and what it is not"

    The pictures are a PCA projection of an eight-dimensional delay embedding, not the embedding
    itself, so a crossing in the picture can be two strands that are apart in eight dimensions. The
    time window in `knn` keeps a tube from fusing with a strand it only crosses in the projection.
    `takens` is checked by `TopoSplatsTakensTest`: a sine at a quarter-period lag embeds as a flat
    circle of constant radius, noise fills all three principal directions, and the flute goes
    through this page's route to pixels.

## Where to go next

* [Geometry From Disk](geometry_from_disk.md#splats-fitted-to-a-point-clouds-neighbourhoods) for
  the splat fit, its regimes and the time window.
* [Audio Curves](audio_curves.md) for the other ways a box reads a `.wav`.
* [A Cellular Automaton You Can Hear](chain_ca_sound.md), a chain that goes the other way, from
  a picture to a sound.
