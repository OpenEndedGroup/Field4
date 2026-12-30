# Field Document: bowed_strings

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 9 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. under the bow

<!-- field-box id="bow_contact" index="0" -->

### Narrative

From `code`

One steady stroke on the open G. The string moves with the hair, then lets go and flies back,
once a period. The slip is as wide a part of the period as the bow is far from the bridge.

```edn [field-box id="bow_contact" role="properties"]
{"id" "bow_contact" "index" 0 "name" "under the bow" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "under the bow" "_tombstone" false "frame" #afield/rect [760.0 1120.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bow_contact_code_.kt" "lines" 20 "characters" 815 "sha256" "665df2e2138981ed0f74e1e39fb1dc2f72085cab08148bf8014f060671f95bfc"}]}
```

```kotlin [field-property box="bow_contact" name="code" path="bow_contact_code_.kt"]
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
displayOpen("velocity")
```

## 2. draw a stroke

<!-- field-box id="bow_pen" index="1" -->

### Narrative

From `code`

The pad is the string and your pointer is the bow. Launch, then drag: how fast you go sideways
is the bow's speed, and how high you are is how hard it presses. Shift-drag (or press rec)
records a stroke; with a pen it keeps the pressure, and "play the take" presses as you did.

```edn [field-box id="bow_pen" role="properties"]
{"id" "bow_pen" "index" 1 "name" "draw a stroke" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "draw a stroke" "_tombstone" false "frame" #afield/rect [760.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bow_pen_code_.kt" "lines" 40 "characters" 1620 "sha256" "a5a278d994603e91dd88449e1d4d81e89fafaf54fb8a04cac52a63e9b1f057dc"}]}
```

```kotlin [field-property box="bow_pen" name="code" path="bow_pen_code_.kt"]
/*
The pad is the string and your pointer is the bow. Launch, then drag: how fast you go sideways
is the bow's speed, and how high you are is how hard it presses. Shift-drag (or press rec)
records a stroke; with a pen it keeps the pressure, and "play the take" presses as you did.
*/
val note = Param(62f)
val level = Param(0.8f)
val fiddle = BowedStrings(pitch = note)

// Until you record one: down-bow swelling to the middle, then a quicker up-bow.
val swell =
    (0..160).map { i ->
        val t = i / 80.0
        val x = if (t < 1.2) -0.9 + 1.8 * t / 1.2 else 0.9 - 1.8 * (t - 1.2) / 0.8
        t to Vector2f(x.toFloat(), 0f)
    }
lateinit var pad: GestureHandle
controlGroup("bow") {
    pad =
        gesture("bow", initialTake = swell, pen = true, size = 300) {
            fiddle.drag(travel = 0.25 * it.x, force = 0.1 * 10.0.pow(0.5 * (it.y + 1)))
        }
    button("play the take") { if (it) fiddle.stroke(BowStroke.fromPen(pad.penSamples, metres = 0.25)) }
    slider("note", 55.0, 88.0, step = 1.0, initialValue = 62.0) { note.base = it.toFloat() }
    slider("level", 0.0, 1.0, step = 0.01, initialValue = 0.8) { level.base = it.toFloat() }
}
displayOpen("bow")
displayOpen("string")

// Launching plays it once.
fiddle.stroke(BowStroke.fromPen(pad.penSamples, metres = 0.25))

val start = AnimationClock.nowSeconds()
loop {
    val picture = fiddle.picture
    if (picture != null) {
        val phase = (AnimationClock.nowSeconds() - start) * picture.hz / 300
        lines(picture.drawing(phase), channel = "string", w = 500.0, h = 280.0, sizePanel = true)
    }
} + audio(fiddle, gain = level)
```

## 3. hold the bow

<!-- field-box id="bow_live" index="2" -->

### Narrative

From `code`

Launch this box, then move the sliders. Press harder and the note turns to a scratch. Slide the
bow close to the bridge and press very lightly, and it thins out: the string slips twice a trip.

```edn [field-box id="bow_live" role="properties"]
{"id" "bow_live" "index" 2 "name" "hold the bow" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "hold the bow" "_tombstone" false "frame" #afield/rect [20.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bow_live_code_.kt" "lines" 31 "characters" 1407 "sha256" "fde4ddbf4ca88f227a3d331b5d94a60b3292bd09917b5394677ea0c07534e34a"}]}
```

```kotlin [field-property box="bow_live" name="code" path="bow_live_code_.kt"]
/*
Launch this box, then move the sliders. Press harder and the note turns to a scratch. Slide the
bow close to the bridge and press very lightly, and it thins out: the string slips twice a trip.
*/
val speed = Param(0.2f)
val force = Param(0.4f)
val position = Param(0.13f)
val note = Param(55f)
val level = Param(0.8f)
val fiddle = BowedStrings(speed = speed, force = force, position = position, pitch = note)

controlGroup("bow") {
    slider("speed, m/s", -0.8, 0.8, step = 0.01, initialValue = 0.2) { speed.base = it.toFloat() }
    slider("force, N", 0.02, 4.0, initialValue = 0.4, law = ControlLaw.LOGARITHMIC) { force.base = it.toFloat() }
    slider("from the bridge", 0.02, 0.3, step = 0.002, initialValue = 0.13) { position.base = it.toFloat() }
    slider("note", 55.0, 88.0, step = 1.0, initialValue = 55.0) { note.base = it.toFloat() }
    slider("level", 0.0, 1.0, step = 0.01, initialValue = 0.8) { level.base = it.toFloat() }
}

displayOpen("bow")
displayOpen("string")

// The picture is one real period of the string, played back slowly: three seconds or less a trip.
val start = AnimationClock.nowSeconds()
loop {
    val picture = fiddle.picture
    if (picture != null) {
        val phase = (AnimationClock.nowSeconds() - start) * picture.hz / 300
        lines(picture.drawing(phase), channel = "string", w = 500.0, h = 280.0, sizePanel = true)
    }
} + audio(fiddle, gain = level)
```

## 4. harmonics

<!-- field-box id="bow_harmonics" index="3" -->

### Narrative

From `code`

The open G, then a finger resting lightly on its middle. The finger stops every mode that
moves there, and the note jumps an octave.

```edn [field-box id="bow_harmonics" role="properties"]
{"id" "bow_harmonics" "index" 3 "name" "harmonics" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "harmonics" "_tombstone" false "frame" #afield/rect [20.0 2320.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bow_harmonics_code_.kt" "lines" 21 "characters" 951 "sha256" "b69579b53809fc86933ede80a89ddcf1afbe25871ebf0ecb21ce5d799318eeb6"}]}
```

```kotlin [field-property box="bow_harmonics" name="code" path="bow_harmonics_code_.kt"]
// The open G, then a finger resting lightly on its middle. The finger stops every mode that
// moves there, and the note jumps an octave.
val touch = Param(0f).also { p -> p.supplier = { if (time < 2f) 0f else 0.5f } }
val fiddle = BowedStrings(speed = Param(0.3f), force = Param(0.35f), position = Param(0.09f), pitch = Param(55f), touch = touch, touchAt = Param(0.5f), room = Param(0f))
val r = bowedRender(4.0, fiddle)
fun spectrum(from: Double) = pianoSpectrumDb(r.mono, startSample = (from * 48_000).toInt(), fftSize = 32_768).take(820).map { max(it.toDouble(), -30.0) }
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
displayOpen("spectrum")
displayOpen("sound")
```

## 5. sympathy

<!-- field-box id="bow_sympathy" index="4" -->

### Narrative

From `code`

A D bowed on the G string for two seconds. The open D string is tuned to it, and starts to
ring without being touched.

```edn [field-box id="bow_sympathy" role="properties"]
{"id" "bow_sympathy" "index" 4 "name" "sympathy" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "sympathy" "_tombstone" false "frame" #afield/rect [760.0 1720.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bow_sympathy_code_.kt" "lines" 28 "characters" 902 "sha256" "b63478d7b7a5cc39ce6d24cf3fa813240cc6b6ce03121e7084079c348c09abe3"}]}
```

```kotlin [field-property box="bow_sympathy" name="code" path="bow_sympathy_code_.kt"]
// A D bowed on the G string for two seconds. The open D string is tuned to it, and starts to
// ring without being touched.
val energy = List(4) { mutableListOf<Double>() }
val times = mutableListOf<Double>()
val r =
    bowedRender(4.0, BowedStrings(room = Param(0f)), blockFrames = 512, eachBlock = { b ->
        times += b.frame / 48_000.0
        b.energies.forEachIndexed { s, e -> energy[s] += 10 * log10(e + 1e-12) }
    }) {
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
displayOpen("energy")
displayOpen("sound")
```

## 6. hot rosin

<!-- field-box id="bow_rosin" index="5" -->

```edn [field-box id="bow_rosin" role="properties"]
{"id" "bow_rosin" "index" 5 "name" "hot rosin" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "hot rosin" "_tombstone" false "frame" #afield/rect [760.0 2320.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bow_rosin_code_.kt" "lines" 33 "characters" 1278 "sha256" "a7ff8c882e579bde8bbda0b7330fbb70b5a3c31ba4ef046ed0cf808267f89a33"}]}
```

```kotlin [field-property box="bow_rosin" name="code" path="bow_rosin_code_.kt"]
import space.kscience.plotly.Plotly
import space.kscience.plotly.layout
import space.kscience.plotly.models.ScatterMode
import space.kscience.plotly.scatter

/*
Friction against sliding speed over one period, for the two laws. The curve goes out and back
along one line. The thermal law makes a loop: the slip heats the rosin, so it holds less on
the way back than it did on the way out.
*/
val plot =
    Plotly.plot {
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
displayOpen("friction")
```

## 7. your own body

<!-- field-box id="bow_body" index="6" -->

```edn [field-box id="bow_body" role="properties"]
{"id" "bow_body" "index" 6 "name" "your own body" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "your own body" "_tombstone" false "frame" #afield/rect [20.0 2920.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bow_body_code_.kt" "lines" 18 "characters" 768 "sha256" "60544339dfa8f6e631b0838f3491c002fbb2909e7ca8db1ab19d6c1c5edc7697"}]}
```

```kotlin [field-property box="bow_body" name="code" path="bow_body_code_.kt"]
import afield.audio.modal.drumMesh

/*
The body is whatever you draw. Change the outline and run: its modes are found as Eigendrum
finds a drum's, tuned so the lowest is at 270 Hz, and the strings push it at the bridge.
*/
val outline = BowedDocs.violinOutline
val modes = drumMesh(outline, 0.05).modes(60)
val body = BowedBody.drawn(modes, bridgeX = 0.28, bridgeY = 0.45, lowestHz = 270.0)

lines(modes.modeMesh(3), channel = "body", w = 300.0, h = 300.0, fitToSize = true)
val r = bowedRender(9.0, BowedStrings(body = body)) {
    play(pat("<[g3 b3 d4 g4] [a4 fs4 d4 a3] [b3 d4 g4 b4] g4>"), cycles = 4, cps = 0.5, startFrame = 0)
}
showAudio(r, "sound")
println("${body.hz.size} of ${modes.count} modes move at the bridge")
displayOpen("body")
displayOpen("sound")
```

## 8. phrase

<!-- field-box id="bow_phrase" index="7" -->

### Narrative

From `code`

A stroke to a note, down-bow and up-bow by turns, with a little vibrato from the left hand.

```edn [field-box id="bow_phrase" role="properties"]
{"id" "bow_phrase" "index" 7 "name" "phrase" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "phrase" "_tombstone" false "frame" #afield/rect [20.0 1120.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bow_phrase_code_.kt" "lines" 6 "characters" 386 "sha256" "254c8ad93d2b31cf650ca893cf23c845bb26da4dce30b212a0f771c81eff86c1"}]}
```

```kotlin [field-property box="bow_phrase" name="code" path="bow_phrase_code_.kt"]
// A stroke to a note, down-bow and up-bow by turns, with a little vibrato from the left hand.
val tune = pat("<[g3 b3 d4 g4] [a4 fs4 d4 a3] [b3 d4 g4 b4] g4>")
val vibrato = Param(0f).modulate(SineOsc(freq = Param(5.5f)) * 0.18f)
val r = bowedRender(9.0, BowedStrings(pitch = vibrato)) { play(tune, cycles = 4, cps = 0.5, startFrame = 0) }
showAudio(r, "phrase")
displayOpen("phrase")
```

## 9. where it plays

<!-- field-box id="bow_wedge" index="8" -->

```edn [field-box id="bow_wedge" role="properties"]
{"id" "bow_wedge" "index" 8 "name" "where it plays" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "where it plays" "_tombstone" false "frame" #afield/rect [20.0 1720.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bow_wedge_code_.kt" "lines" 63 "characters" 2392 "sha256" "318e00b9daf0b9c552f07defbe7fb206eb470541a28b0a56be299b4ccd652ace"}]}
```

```kotlin [field-property box="bow_wedge" name="code" path="bow_wedge_code_.kt"]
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
    places.flatMap { b -> forces.map { f -> b to f } }.parallelStream().map { (b, f) ->
        Triple(b, f, bowOneString(g, speed = 0.2, force = f, position = b, started = true).motion)
    }.toList()

val plot =
    Plotly.plot {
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
displayOpen("wedge")
```

