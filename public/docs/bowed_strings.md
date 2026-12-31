# A Bowed String You Can Play

[`BowedStrings`](reference/synthesis.md#bowedstrings-kt-bowedstrings) is a violin's four strings, a body for them to shake, and a bow. The bow has a speed, a
force and a place on the string. Whether you get a note or a scratch is decided by the friction
between hair and string, moment by moment.

Here is the open G under a steady bow, slowed down about four hundred times:

```diffstatic_runner {data-lang=kotlin video="assets/bowed_strings/corner.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="4" fps="15" timeout="240" w="760" embed=true name="bowed-corner" alt="A string pulled into two nearly straight lines that meet at a rounded corner. The corner travels round the string while an orange bow near the left end holds it, and a dot follows the velocity under the bow: flat for most of the trip, then one deep dip, when the bow turns white and the string slips back"}
val fiddle = BowedStrings(speed = Param(0.2f), force = Param(0.4f), pitch = Param(55f))
bowedRender(1.0, fiddle)
val picture = fiddle.picture!!

val start = AnimationClock.nowSeconds()
loop {
    val trips = (AnimationClock.nowSeconds() - start) / 2
    lines(picture.drawing(trips), channel = "string", w = 640.0, h = 300.0)
}
```

The string is two almost straight lines with a corner between them, and the corner runs round and
round: 196 trips a second for this G. While it is away, the bow holds the string and carries it along.
When it comes back it knocks the string loose, and the string flies back under the hair until the bow
catches it again. Helmholtz saw this in the 1860s. Nothing in the model says it should happen.

And here is a phrase on the same instrument:

```diffstatic_runner {data-lang=kotlin audio="assets/bowed_strings/phrase-vibrato.wav" audio-spec="phrase-vibrato" audio-renderer="afield.audio.synth.BowedDocs" embed=true hidden=true name="bowed-phrase-vibrato-audio"}
// bowedRender(9.0, BowedStrings(pitch = vibrato)) { play(tune, cycles = 4, cps = 0.5, startFrame = 0) }
```

To play straight away, search for **bowed strings** among the **Starting points** on the welcome
screen, open it, and launch `hold the bow` or `draw a stroke`.
[Browse it ↗](offline.html?file=assets/agent_transcripts/bowed_strings/metadata.edn)

## Hold the bow

Every part of the bow is a [`Param`](sound.md#every-control-is-a-param), so it can be a number, a
slider or another signal. This box puts three on sliders, and you can launch it as it is:

```diffstatic {data-lang=kotlin}
val speed = Param(0.2f)
val force = Param(0.4f)
val position = Param(0.13f)
val fiddle = BowedStrings(speed = speed, force = force, position = position, pitch = Param(55f))

controlGroup("bow") {
    slider("speed, m/s", -0.8, 0.8, initialValue = 0.2) { speed.base = it.toFloat() }
    slider("force, N", 0.02, 4.0, initialValue = 0.4, law = ControlLaw.LOGARITHMIC) { force.base = it.toFloat() }
    slider("from the bridge", 0.02, 0.3, initialValue = 0.13) { position.base = it.toFloat() }
}
audio(fiddle, gain = 0.8f)
```

Speed is in metres a second, and its sign is the direction of the stroke. Force is in newtons; a
violinist uses anything from a tenth of one to a couple. Position is a fraction of the string,
measured from the bridge. `pitch` is a MIDI note, and the instrument picks the highest string that can
play it; set `string` to choose one yourself (0 is the G).

[`fiddle.picture`](reference/synthesis.md#bowedstrings-kt--bowedstrings--picture) is the string's latest period, taken from the audio thread. Draw it in a `loop` as
above and you can see what each slider does. `hold the bow` in the starting point does that.

## Draw a stroke

A pointer can be the bow. [`drag`](reference/synthesis.md#bowedstrings-kt--bowedstrings--drag) takes how much hair has gone by, in metres, and works out the speed;
when the calls stop, the bow lifts. On this pad, sideways is bowing and higher is harder:

```diffstatic {data-lang=kotlin}
val fiddle = BowedStrings(pitch = Param(62f))
lateinit var pad: GestureHandle
controlGroup("bow") {
    pad = gesture("bow", pen = true, size = 300) {
        fiddle.drag(travel = 0.25 * it.x, force = 0.1 * 10.0.pow(0.5 * (it.y + 1)))
    }
    button("play the take") { if (it) fiddle.stroke(BowStroke.fromPen(pad.penSamples, metres = 0.25)) }
}
audio(fiddle, gain = 0.8f)
```

++shift++-drag to record a stroke. If you use a pen, the take keeps its pressure, and
[`BowStroke.fromPen`](reference/synthesis.md#bowedstrings-kt--bowstroke-companion--frompen) turns that into the bow's force: go sideways to bow, press to dig in, and move up
or down to slide the bow along the string. Give it `pitches = -12.0..12.0` and height bends the note
instead.

A [`BowStroke`](reference/synthesis.md#bowedstrings-kt-bowstroke) is only a list of moments, each with a time, speed, force, position and pitch. You can
write one from numbers, or from a line you drew.

## Notes and patterns

For a tune, use [`play`](reference/synthesis.md#bowedstrings-kt--bowedstrings--play), as on the [piano](sound.md#starting-notes-patterns-and-midi). Every note gets a
stroke, down-bow and up-bow by turns. `velocity` moves speed and force together, and `slur = 2` puts
two notes under one stroke. Vibrato is a slow sine on the pitch. This is the phrase at the top of the
page:

```diffstatic {data-lang=kotlin}
// A stroke to a note, down-bow and up-bow by turns, with a little vibrato from the left hand.
val tune = pat("<[g3 b3 d4 g4] [a4 fs4 d4 a3] [b3 d4 g4 b4] g4>")
val vibrato = Param(0f).modulate(SineOsc(freq = Param(5.5f)) * 0.18f)
val r = bowedRender(9.0, BowedStrings(pitch = vibrato)) { play(tune, cycles = 4, cps = 0.5, startFrame = 0) }
showAudio(r, "phrase")
```

[`noteOn`](reference/synthesis.md#bowedstrings-kt--bowedstrings--noteon), [`noteOff`](reference/synthesis.md#bowedstrings-kt--bowedstrings--noteoff) and [`bow`](reference/synthesis.md#bowedstrings-kt--bowedstrings--bow) are there for single notes and for your own hand on the bow. Everything
adds: notes, a stroke and the `Param`s can all push the same bow. [`bowedRender`](reference/synthesis.md#bowedstrings-kt--bowedrender) runs the instrument
offline, as fast as it can, and gives you samples to play, plot or save.

## Stick, slip

[`bowOneString`](reference/synthesis.md#bowedmeasure-kt--bowonestring) bows a single string and hands back a
[`BowedRun`](reference/synthesis.md#bowedmeasure-kt-bowedrun) with everything it did. Here is how fast the string moves
under the bow, over a little more than two periods:

```diffstatic_runner {data-lang=kotlin screenshot="assets/bowed_strings/velocity.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" timeout="240" embed=true name="bowed-velocity" alt="Two signals against time in milliseconds. The string's velocity lies on the bow's, a flat line at 0.2 metres a second, except for two narrow dips to about minus 1.4, five milliseconds apart"}
// One steady stroke on the open G. The string moves with the hair, then lets go and flies back,
// once a period. The slip is as wide a part of the period as the bow is far from the bridge.
val run = bowOneString(speed = 0.2, force = 0.4, position = 0.13, seconds = 1.0)
val velocity = run.lastPeriods(run.velocity, 2.3)
showSignals(
    "string" to velocity.toList(),
    "bow" to velocity.map { 0.2 },
    x = velocity.indices.map { 1000 * it / run.rate },
    channel = "velocity",
    title = "Open G under the bow, two periods",
    xTitle = "ms",
    yTitle = "m/s",
    width = 600,
    height = 340,
)
println(
    "%s: %.2f slips a period, %.3f of it wide with the bow at 0.13; %.1f cents from the note"
        .format(run.motion, run.slipsPerPeriod, run.slipWidth, run.cents),
)
```

For most of the period the two lines are one: the string has the bow's speed because the bow has hold
of it. Then it slips, once, and goes back about seven times as fast. The width of the slip is set by where
you bow. At 0.13 of the string from the bridge, the dip is 0.13 of a period wide, measured halfway down.
Move the bow nearer the bridge and the slip gets shorter and faster, and the note louder.

## Too light, too heavy

Bow the G at one speed and press harder and harder, from 0.03 to 3 newtons over eight seconds:

```diffstatic_runner {data-lang=kotlin audio="assets/bowed_strings/force.wav" audio-spec="force" audio-renderer="afield.audio.synth.BowedDocs" embed=true hidden=true name="bowed-force-audio"}
// force goes from 0.03 N to 3 N, a hundred times harder, over eight seconds
```

It is a note until a little past five seconds, at about 0.6 N. After that the corner can no longer knock
the string loose on time, and the slips come when they like.

There is a limit on the light side as well, and both move with the bow. In 1973 John Schelleng worked
out where they should be: [`schellengMost`](reference/synthesis.md#bowedmeasure-kt--schellengmost) and
[`schellengLeast`](reference/synthesis.md#bowedmeasure-kt--schellengleast). The box below doesn't use his formulas to play: it tries 784 bows, colours each by what the
string does, and draws his two limits on top.

```diffstatic_runner {data-lang=kotlin screenshot="assets/bowed_strings/wedge.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" timeout="240" embed=true name="bowed-wedge" alt="A grid of coloured dots: bow force from 0.02 to 4 newtons upward, bow position from 0.02 to 0.24 of the string across, both logarithmic. A broad blue region, one slip a period, runs through the middle. Orange dots, no rhythm, fill the top and most of the top right corner, and dark violet dots, two or more slips, fill the bottom left. Two white lines slope down to the right near the two borders"}
import space.kscience.plotly.Plotly
import space.kscience.plotly.layout
import space.kscience.plotly.models.AxisType
import space.kscience.plotly.models.ScatterMode
import space.kscience.plotly.scatter

/*
Each cell starts the open G moving properly, then asks whether a bow at that place, pressing
that hard, keeps it going. Schelleng's limits are the two lines: his upper one falls as one
over the distance from the bridge, his lower one as one over its square.
*/
val n = 28
val g = BowedString.violin[0]
val body = BowedBody.violin()
val places = List(n) { 0.02 * 12.0.pow(it / (n - 1.0)) }
val forces = List(n) { 0.02 * 200.0.pow(it / (n - 1.0)) }
val cells =
    places
        .flatMap { b -> forces.map { f -> b to f } }
        .parallelStream()
        .map { (b, f) ->
            Triple(b, f, bowOneString(g, speed = 0.2, force = f, position = b, started = true).motion)
        }
        .toList()

val plot = Plotly.plot {
    fun dots(label: String, tint: String, vararg motions: BowedMotion) = scatter {
        val those = cells.filter { it.third in motions }
        name = label
        mode = ScatterMode.markers
        x.set(those.map { it.first })
        y.set(those.map { it.second })
        marker {
            size = 11
            color(tint)
        }
    }
    fun limit(label: String, force: (Double) -> Double) = scatter {
        name = label
        mode = ScatterMode.lines
        val inside = places.filter { force(it) in 0.02..4.0 }
        x.set(inside)
        y.set(inside.map(force))
        line { color("#ffffff") }
    }
    dots("one slip: the note", "#7ad9ff", BowedMotion.Helmholtz)
    dots("two or more: thin", "#5b5f8a", BowedMotion.ManySlips, BowedMotion.Sliding)
    dots("no rhythm: scratch", "#ff9e4a", BowedMotion.Raucous)
    limit("Schelleng's most") { schellengMost(g, 0.2, it) }
    limit("Schelleng's least") { schellengLeast(g, 0.2, it, body) }
    layout {
        title = "Open G, bowed at 0.2 m/s"
        width = 700
        height = 440
        xaxis {
            type = AxisType.log
            title = "bow to bridge, fraction of the string"
        }
        yaxis {
            type = AxisType.log
            title = "bow force, N"
        }
    }
}
display("wedge", plot.darkMode())
```

Blue is the player's territory. Out by the fingerboard a light bow is enough. Near the bridge the string
wants more force, and can take more: at 0.03 of the string, 0.05 N isn't enough to stop it slipping two or
more times a period.
The border on the heavy side falls somewhat below Schelleng's line over most of the map. His sum
assumes a perfectly sharp corner, and a real string rounds it.

Each of these strings was given the right motion and asked to keep it. Starting one from rest is harder,
as anyone who has begun the violin knows. Change `started = true` to `false` to see that map.

## Hot rosin

Rosin melts a little every time the string slips. [`Rosin.Curve`](reference/synthesis.md#bowedmodel-kt-rosin), the default, ignores that: friction
depends on sliding speed alone. `Rosin.Thermal` keeps track of the contact's temperature, and hotter
rosin grips less. Here is one slip under each:

```diffstatic_runner {data-lang=kotlin screenshot="assets/bowed_strings/rosin.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" timeout="240" embed=true name="bowed-rosin" alt="Friction over bow force against sliding speed up to 1.6 metres a second. The blue curve is a single line, falling from 0.4 to 0.35. The orange thermal one is a loop: it starts near 1.15, falls to about 0.17 at the fastest, and comes back along a lower path to 0.4"}
import space.kscience.plotly.Plotly
import space.kscience.plotly.layout
import space.kscience.plotly.models.ScatterMode
import space.kscience.plotly.scatter

/*
Friction against sliding speed over one period, for the two laws. The curve goes out and back
along one line. The thermal law makes a loop: the slip heats the rosin, so it holds less on
the way back than it did on the way out.
*/
val plot = Plotly.plot {
    for (law in Rosin.entries) scatter {
        val run = bowOneString(speed = 0.2, force = 0.4, position = 0.13, seconds = 1.0, rosin = law)
        val slip = run.lastPeriods(run.slip, 1.0)
        val friction = run.lastPeriods(run.friction, 1.0)
        val slipping = slip.indices.filter { slip[it] != 0f }
        name = law.name
        mode = ScatterMode.lines
        x.set(slipping.map { slip[it] })
        y.set(slipping.map { friction[it] / 0.4 })
        line { color(signalPalette[law.ordinal]) }
    }
    layout {
        title = "Friction over one slip"
        width = 560
        height = 360
        xaxis { title = "sliding speed, m/s" }
        yaxis { title = "friction over bow force" }
    }
}
display("friction", plot.darkMode())
```

The curve goes out and back along the same line. The thermal law makes a loop, because the rosin that
comes back is warmer than the rosin that let go. Bow machines measure loops like it. Here is a plain
phrase, without vibrato, with the curve and then with hot rosin:

```diffstatic_runner {data-lang=kotlin audio="assets/bowed_strings/phrase.wav" audio-spec="phrase" audio-renderer="afield.audio.synth.BowedDocs" embed=true hidden=true name="bowed-phrase-audio"}
// BowedStrings()
```

```diffstatic_runner {data-lang=kotlin audio="assets/bowed_strings/phrase-thermal.wav" audio-spec="phrase-thermal" audio-renderer="afield.audio.synth.BowedDocs" embed=true hidden=true name="bowed-phrase-thermal-audio"}
// BowedStrings(rosin = Rosin.Thermal)
```

## The strings you don't bow

All four strings stand on one bridge, so each can shake the others. This box bows a D on the G string,
stops after two seconds, and follows the energy in all four:

```diffstatic_runner {data-lang=kotlin screenshot="assets/bowed_strings/sympathy.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" timeout="240" embed=true name="bowed-sympathy" alt="Energy in decibels against time for four strings. The bowed G string rises at once and holds near minus 31 until two seconds, then falls. The open D climbs to within about six decibels of it in the first second, and after three seconds is the louder of the two. The open A and E stay far below"}
// A D bowed on the G string for two seconds. The open D string is tuned to it, and starts to
// ring without being touched.
val energy = List(4) { mutableListOf<Double>() }
val times = mutableListOf<Double>()
val r = bowedRender(
    4.0,
    BowedStrings(room = Param(0f)),
    blockFrames = 512,
    eachBlock = { b ->
        times += b.frame / 48_000.0
        b.energies.forEachIndexed { s, e -> energy[s] += 10 * log10(e + 1e-12) }
    },
) {
    noteOn(62, 0.7, atFrame = 0, onString = 0)
    noteOff(62, atFrame = 96_000)
}
showSignals(
    "G string, bowed" to energy[0],
    "open D" to energy[1],
    "open A" to energy[2],
    "open E" to energy[3],
    x = times,
    channel = "energy",
    title = "Energy in each string, a D bowed on the G",
    xTitle = "s",
    yTitle = "dB re 1 J",
    width = 520,
    height = 320,
)
showAudio(r, "sound")
```

The open D string is tuned to that note, and nobody touches it. In a second it holds a quarter as much energy as the
string under the bow, and after the bow stops it rings longest. The A picks up a little: one of its
overtones is one of the D's. The E has almost nothing in common with it.

```diffstatic_runner {data-lang=kotlin audio="assets/bowed_strings/sympathy.wav" audio-spec="sympathy" audio-renderer="afield.audio.synth.BowedDocs" embed=true hidden=true name="bowed-sympathy-audio"}
// BowedStrings(room = Param(0f)) { noteOn(62, 0.7, atFrame = 0, onString = 0); noteOff(62, atFrame = 96_000) }
```

## A light finger

Rest a finger on the string without pressing it down, and every mode that moves there dies away. At the
middle, that takes the odd ones, and the note jumps an octave. `touch` is how firm the finger is, and `touchAt` where:

```diffstatic_runner {data-lang=kotlin screenshot="assets/bowed_strings/harmonics.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" timeout="240" embed=true name="bowed-harmonics" alt="Two spectra from 0 to 1200 hertz. The open G has tall peaks at every multiple of 196. With the finger at the middle, the peaks at 196 and 980 are gone, those at 392, 784 and 1176 stay, and a shorter one remains at 588"}
// The open G, then a finger resting lightly on its middle. The finger stops every mode that
// moves there, and the note jumps an octave.
val touch = Param(0f).also { p -> p.supplier = { if (time < 2f) 0f else 0.5f } }
val fiddle = BowedStrings(
    speed = Param(0.3f),
    force = Param(0.35f),
    position = Param(0.09f),
    pitch = Param(55f),
    touch = touch,
    touchAt = Param(0.5f),
    room = Param(0f),
)
val r = bowedRender(4.0, fiddle)
fun spectrum(from: Double) = pianoSpectrumDb(r.mono, startSample = (from * 48_000).toInt(), fftSize = 32_768).take(820).map {
    max(it.toDouble(), -30.0)
}
val open = spectrum(1.0)
showSignals(
    "open G" to open,
    "finger at the middle" to spectrum(3.0),
    x = open.indices.map { it * 48_000.0 / 32_768 },
    channel = "spectrum",
    title = "An open G and its first harmonic",
    xTitle = "Hz",
    yTitle = "dB",
    width = 600,
    height = 320,
)
showAudio(r, "sound")
```

The peak left at 588 Hz is mostly not the G. It is the open D's second mode, which the G set going before the
finger came down and which is still ringing. In this clip the finger goes to the middle, then to a third
of the way along:

```diffstatic_runner {data-lang=kotlin audio="assets/bowed_strings/harmonics.wav" audio-spec="harmonics" audio-renderer="afield.audio.synth.BowedDocs" embed=true hidden=true name="bowed-harmonics-audio"}
// touch: 0, 0.5, 0.3; touchAt: 0.5, 0.5, 1/3; three seconds each
```

## Your own body

Without a body, a string hardly moves the air. The body here is a list of resonances, shaken at the
bridge and shaking back. [`BowedBody.violin(seed)`](reference/synthesis.md#bowedmodel-kt--bowedbody-companion--violin) makes one up, with its lowest few where a violin's are. Or
draw it: [Eigendrum](eigendrum.md) finds the ways any outline can vibrate, and [`BowedBody.drawn`](reference/synthesis.md#bowedmodel-kt--bowedbody-companion--drawn) hangs
the strings on them.

```diffstatic_runner {data-lang=kotlin screenshot="assets/bowed_strings/body.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" timeout="240" embed=true name="bowed-body" alt="The fourth mode of a hand-drawn shape with a hooked head, a stubby arm and a notched back, drawn in triangles: orange, blue and orange patches down the body, with the head and the arm grey, hardly moving"}
import afield.audio.modal.drumMesh

/*
The body is a shape drawn by hand, as a list of points. Its modes are found as Eigendrum finds a
drum's, tuned so the lowest is at 270 Hz, and the strings push it at the bridge.
*/
val mesh = drumMesh(BowedDocs.drawnOutline, 1.0 / 32)
val modes = mesh.modes(60)
val body = BowedBody.drawn(modes, bridgeX = mesh.x.average() + 0.035, bridgeY = mesh.y.average(), lowestHz = 270.0)

lines(modes.modeMesh(3), channel = "body", w = 300.0, h = 300.0, fitToSize = true)
val r = bowedRender(9.0, BowedStrings(body = body)) {
    play(pat("<[g3 b3 d4 g4] [a4 fs4 d4 a3] [b3 d4 g4 b4] g4>"), cycles = 4, cps = 0.5, startFrame = 0)
}
showAudio(r, "sound")
println("${body.hz.size} of ${modes.count} modes move at the bridge")
```

```diffstatic_runner {data-lang=kotlin audio="assets/bowed_strings/phrase-drawn.wav" audio-spec="phrase-drawn" audio-renderer="afield.audio.synth.BowedDocs" embed=true hidden=true name="bowed-phrase-drawn-audio"}
// BowedStrings(body = BowedBody.drawn(mesh.modes(60), mesh.x.average() + 0.035, mesh.y.average()))
```

To draw your own, open **bowed strings** from the starting points. Press ++alt+d++, draw a closed shape
with the pencil, press ++alt+d++ again, and run `your own body`. It takes your last stroke:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1000x500" screenshot="assets/bowed_strings/draw-body.png" transcript="../../dev_docs/agents/transcripts/docs_capture/bowed_draw_body.yaml" document="docs-bowed-draw-body" fresh-document=true hide-toasts=true padding="0" wait="1" timeout="240" embed=true hidden=true name="bowed-draw-body" alt="Field's canvas. On the right, a wild closed outline drawn by hand, with a hooked head, an arm and a notched back. On the left, the box your own body, and under it the same shape filled with orange and blue patches, one of its modes, over an audio player"}
// The drawing is a stroke on the drawing layer. The box reads it with notation.strokes.last().
```

```diffstatic {data-lang=kotlin}
val stroke = notation.strokes.last().toFLine()
val mesh = drumMeshFitted(stroke, 32)
val body = BowedBody.drawn(mesh.modes(60), bridgeX = mesh.x.average() + 0.035, bridgeY = mesh.y.average())
```

The 32 is how many cells of the mesh fit across the shape. A finer mesh is smoother and much slower: twice
as many cells take about eight times as long.

This is a drum skin in the shape you drew, not a wooden box. Some
notes jump out, where a string meets a resonance. Move `bridgeX` and `bridgeY`, and different
modes are left out.

## How it works

Each string is a bank of [modes](explainer_sound.md), up to 16 kHz: 81 of them for the open G. A mode is a
swinging mass whose motion between two steps is known exactly, so the strings can't drift or blow up
however long the note. The strings can twist as well as swing, which softens the bow's hold a little
(`torsion = false` turns that off).

The bow is the only hard part. 96,000 times a second, the model asks what force would keep the string
moving with the hair. If friction can supply it, the string sticks. If not, it slips, and the force is
where the friction law meets the string's own response. Sometimes they meet twice, and then the string
keeps doing what it was doing.

On an M-series laptop the four strings, the body and the bow take about 7% of one core. `fiddle.load`
tells you what it is on yours.

## What it leaves out

- The bow is one hair wide. A real ribbon of hair can slip at one edge while it sticks at the other.
- The stick doesn't bend or bounce, so there is no spiccato unless you draw it, stroke by stroke.
- The strings move in one plane, and the body is invented. It isn't measured from any violin.
- Press near the upper limit and the pitch sags, as a violin's does. At 0.9 N the open G was 89 cents
  flat. Notes from `play` were within ten cents, and most within five.

## Where to go next

- Bow the [piano](sound.md#playing-other-sounds-through-the-piano): push `BowedStrings().toMono()` into
  `bridgeInput` with the pedal down, and all the piano's strings answer.
- Give `BowedStrings` your own `strings`. A [`BowedString`](reference/synthesis.md#bowedmodel-kt-bowedstring) is a note, a tension, a mass per metre, a
  stiffness and a length, so a cello is four lines. So is something ten metres long.
- Put `position` on a slow sine, or let a [pattern](pattern_language.md) move the force.
- Draw a [ring, a star or a letter](eigendrum.md) for the body.
- [A string is many masses](explainer_sound.md#a-string-is-many-masses) builds the modes a string rings in, and [How to make sound in Field](sound_paths.md) compares this with every other way of making a sound here.

## Reference and credits

[`BowedStrings`](reference/synthesis.md#bowedstrings-kt-bowedstrings) and
[`BowedBody`](reference/synthesis.md#bowedmodel-kt-bowedbody) have every parameter. The idea came from
Virtu.is's [simulated violin](https://www.virtu.is/p/simulated-violin). All of these are free to read:

- Graham Percival, [*Physical modelling meets machine learning*](https://theses.gla.ac.uk/4253): a bowed string
  in modes, and the string measurements used here.
- Hossein Mansour, Jim Woodhouse and Gary Scavone, *Enhanced wave-based modelling of musical strings*,
  [part 1](https://www.repository.cam.ac.uk/handle/1810/261228) (damping and twisting) and
  [part 2](https://caml.music.mcgill.ca/lib/exe/fetch.php?media=publications%3Amansour_stringmodellingpt2_aauwa_2016.pdf) (bowed strings).
- Jim Woodhouse, *Euphonics*: [Schelleng's limits](https://euphonics.org/9-3-1-shellengs-bow-force-limits/),
  [friction and rosin](https://euphonics.org/9-6-friction-and-rosin-a-sticky-problem/) and
  [thermal friction](https://euphonics.org/9-6-2-varieties-of-thermal-friction-model/).
- Jim Woodhouse and Paul Galluzzo, [the friction measurements behind the thermal law](https://link.springer.com/article/10.1007/s11249-025-02062-4).
