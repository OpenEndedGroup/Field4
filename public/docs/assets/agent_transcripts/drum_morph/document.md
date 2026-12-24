# Field Document: drum_morph

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 5 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 1 - a drum you bend while it rings

<!-- field-box id="dm_play" index="0" -->

```edn [field-box id="dm_play" role="properties"]
{"id" "dm_play" "index" 0 "name" "1 - a drum you bend while it rings" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - a drum you bend while it rings" "_tombstone" false "frame" #afield/rect [60.0 60.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dm_play_code_.kt" "lines" 101 "characters" 3512 "sha256" "15b0bd6e556964d925c5be4e3fe87a152a4f2de499f725495f1bbcd039b81834"}]}
```

```kotlin [field-property box="dm_play" name="code" path="dm_play_code_.kt"]
import afield.audio.modal.*

// Drums r = 1 + u cos 2θ + v cos 3θ: u squeezes the circle to an oval, v gives it three corners.
val family = DrumFamily(-0.3..0.3, -0.3..0.3, uSamples = 13, vSamples = 13) { u, v -> PolarShape.of(u, v) }
var pose = family.at(0.0, 0.0)
val drum = ModalDrum(pose, fundamental = 110.0, alpha = 0.9, beta = 0.1, glide = 0.03)

// Launch the box, then drag on the pad to change the shape. On each curve two modes share a pitch.
var target = 0.0 to 0.0
var wander = true
val edge = polygonFLine([-0.3, -0.3, 0.3, -0.3, 0.3, 0.3, -0.3, 0.3]).apply { color = vec(0.45, 0.45, 0.45, 1.0) }
val curves =
    family.crossings(modes = 8).map { c ->
        c.line.apply { color = hsl(c.rank / 7.0, 0.75, 0.62) }
    }
fun pad() {
    val here = fline {
        circle(pose.u, pose.v, 0.012)
    }
        .apply {
            filled = true
            color = vec(1, 1, 1, 1)
        }
    lines(
        curves + edge + here,
        channel = "shape",
        w = 300.0,
        h = 300.0,
        fitToSize = true,
        onDrag = { e ->
            wander = false
            target = e.x.coerceIn(-0.3, 0.3) to e.y.coerceIn(-0.3, 0.3)
        },
    )
}
pad()
controlGroup("controls") {
    button("wander", hoverText = "Let the shape move by itself again.") { down -> if (down) wander = true }
}

// Click the head to strike it there.
fun strike(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) drum.strike(e.x, e.y, 0.05)
}

val start = AnimationClock.nowSeconds()
var last = start
var nextStrike = start
var nextPicture = start
loop {
    val t = AnimationClock.nowSeconds()
    if (wander) {
        target = 0.27 * sin(0.7 * (t - start)) to 0.27 * sin(1.1 * (t - start))
    }
    // Keep striking, whoever is moving the shape.
    if (t >= nextStrike) {
        drum.strike(0.35, 0.2, 0.05)
        nextStrike = t + 0.5
    }

    // Ease toward the target, however fast the loop runs.
    val ease = 1 - exp(-8 * (t - last))
    last = t
    val u = pose.u + ease * (target.first - pose.u)
    val v = pose.v + ease * (target.second - pose.v)
    if (abs(u - pose.u) + abs(v - pose.v) > 1e-5) {
        pose = family.follow(pose, u, v)
        drum.retune(pose)
    }

    // The head as it moves, slowed 150 times, and a bar per mode: across is pitch, up is loudness.
    val now = drum.ringing
    if (t >= nextPicture && now != null) {
        nextPicture = t + 0.04
        pad()
        val modes = (now.modes as DrumPose).modes
        val pitch = now.modes.ratios()
        val swing = pitch.mapIndexed { k, f -> now.levels[k] * sin(2 * PI * 110 * f * now.frame / 48000 / 150) }
        val height = DoubleArray(modes.mesh.nodeCount) { n -> swing.indices.sumOf { swing[it] * modes.shapes[it][n] } }
        val bars =
            pitch.indices.map { k ->
                fline {
                    moveTo(1.6 + 0.9 * (pitch[k] - 1), 1.3)
                    lineTo(1.6 + 0.9 * (pitch[k] - 1), 1.29 - 1.6 * now.levels[k].coerceAtMost(1.5))
                }
                    .apply {
                        color = hsl(k / 20.0, 0.75, 0.62)
                        thickness = 4.0
                    }
            }
        val head = modes.mesh.displacementMesh(height, levels = 10, peak = 1.5)
        lines(
            head + bars,
            channel = "drum",
            w = 560.0,
            h = 300.0,
            framing = LinesFraming.Fixed(-1.6, -1.6, 6.0, 3.2),
            onDrag = ::strike,
        )
    }
} + audio(drum, gain = 1f)
```

## 2. 2 - a mode crosses another

<!-- field-box id="dm_crossing" index="1" -->

```edn [field-box id="dm_crossing" role="properties"]
{"id" "dm_crossing" "index" 1 "name" "2 - a mode crosses another" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - a mode crosses another" "_tombstone" false "frame" #afield/rect [1060.0 60.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dm_crossing_code_.kt" "lines" 46 "characters" 1836 "sha256" "e908bb1a271fffc6a8ea0fb41200745f3a6a3d66395666be526cc8a48c31e9ee"}]}
```

```kotlin [field-property box="dm_crossing" name="code" path="dm_crossing_code_.kt"]
import afield.audio.modal.*

// Cross the ovals with the corners held at v = 0.12. Mode k of each drum is mode k of the one before.
val family = DrumFamily(-0.3..0.3, -0.3..0.3, uSamples = 13, vSamples = 13) { u, v -> PolarShape.of(u, v) }
val path = family.path(-0.3, 0.3, v0 = 0.12, steps = 121)
fun across(u: Double) = 1667 * u + 500
fun up(pitch: Double) = -300 * ln(pitch) / ln(2.0)

// Eight modes in grey, with the sixth in orange and the seventh in blue.
val orange = vec(1.0, 0.65, 0.25, 1.0)
val blue = vec(0.4, 0.7, 1.0, 1.0)
val out = ArrayList<FLine>()
for (k in 0 until 8) {
    out +=
        fline {
            path.forEachIndexed { i, p ->
                if (i == 0) moveTo(across(p.u), up(p.ratios()[k])) else lineTo(across(p.u), up(p.ratios()[k]))
            }
        }
            .apply {
                color = if (k == 5) orange else if (k == 6) blue else vec(0.55, 0.55, 0.55, 1.0)
                thickness = if (k == 5 || k == 6) 3.0 else 1.5
            }
}

// White rings are full solves of drums that lie between the family's samples.
for (i in 0 until 12) {
    val u = -0.275 + 0.05 * i
    family.exact(u, 0.12).lambda.take(8).forEach { l ->
        out +=
            fline { circle(across(u), up(sqrt(l / family.referenceLambda)), 4.0) }.apply { color = vec(1, 1, 1, 0.9) }
    }
}

// The two modes on five of those drums: the picture stays with the line.
for ((row, k) in [5, 6].withIndex()) for (i in 0..4) {
    val p = path[i * 30]
    fun FLine.place() = copy().apply { transform { v -> v.mul(75f).add(i * 250f, 130f + row * 225f, 0f) } }
    out += p.modes.modeMesh(k, 12).map { it.place() }
    out +=
        p.modes.nodalLines(k).place().apply {
            color = if (k == 5) orange else blue
            thickness = 2.0
        }
}
lines(out, w = 600.0, h = 520.0, fitToSize = true)
```

## 3. 5 - a rhythm on a changing drum

<!-- field-box id="dm_rhythm" index="2" -->

```edn [field-box id="dm_rhythm" role="properties"]
{"id" "dm_rhythm" "index" 2 "name" "5 - a rhythm on a changing drum" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "5 - a rhythm on a changing drum" "_tombstone" false "frame" #afield/rect [3360.0 60.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dm_rhythm_code_.kt" "lines" 122 "characters" 5202 "sha256" "124cb498d9e28d3194e0ac80d68c6786f694f2d45a0117c2b1bda685a6c868c0"}]}
```

```kotlin [field-property box="dm_rhythm" name="code" path="dm_rhythm_code_.kt"]
import afield.audio.modal.*

// Two patterns play one drum. The first says where to strike it, the second what shape to bend it into.
// Launch the box, then change a word in either and launch it again.
val beat = pat("c e [m m] e c [e m] s <e*3 m>")
val bend = pat("round oval <pick bean>")
val cps = 0.5

// The words the patterns use: places on the head, and shapes r = 1 + u cos 2θ + v cos 3θ.
val places = mapOf("c" to (0.0 to 0.0), "m" to (0.35 to 0.2), "e" to (0.6 to 0.1), "s" to (-0.1 to 0.55))
val shapes = mapOf("round" to (0.0 to 0.0), "oval" to (0.3 to 0.0), "pick" to (0.0 to 0.3), "bean" to (-0.25 to 0.25))

val family = DrumFamily(-0.3..0.3, -0.3..0.3, uSamples = 9, vSamples = 9) { u, v -> PolarShape.of(u, v) }
var pose = family.at(0.0, 0.0)
val drum = ModalDrum(pose, fundamental = 98.0, alpha = 1.2, beta = 0.25, glide = 0.03)

// At 0 the drum stays round.
var amount = 1.0
controlGroup("controls") {
    slider("bend", 0.0, 1.0, initialValue = 1.0) { amount = it }
}

// The picture: the head now, and to its left the last three seconds of every mode.
class Moment(val at: Double, val pitch: DoubleArray, val level: DoubleArray)
val past = ArrayDeque<Moment>()
val marks = ArrayDeque<Pair<Double, String>>()
fun colorOf(place: String) = hsl(places.keys.indexOf(place) / 4.0 + 0.1, 0.8, 0.65)

fun picture(t: Double) {
    val now = drum.ringing ?: return
    while (past.isNotEmpty() && past.first().at < t - 3) past.removeFirst()
    while (marks.isNotEmpty() && marks.first().first < t - 3) marks.removeFirst()
    fun across(at: Double) = -1.6 + 1.6 * (at - t)

    // A ribbon per mode: up is pitch, wide is loud.
    val out = ArrayList<FLine>()
    for (k in 0 until family.size) {
        out +=
            fline {
                past.forEachIndexed { i, m ->
                    val y = 2.4 - 1.5 * m.pitch[k] - 0.09 * m.level[k].coerceAtMost(1.5) - 0.004
                    if (i == 0) moveTo(across(m.at), y) else lineTo(across(m.at), y)
                }
                past.reversed().forEach { m ->
                    lineTo(across(m.at), 2.4 - 1.5 * m.pitch[k] + 0.09 * m.level[k].coerceAtMost(1.5) + 0.004)
                }
            }
                .apply {
                    filled = true
                    color = hsl(k / 22.0, 0.7, 0.6)
                }
    }
    // Under the ribbons, the words the two patterns said: a dot per strike, an outline per shape.
    for ((at, word) in marks) {
        if (at > t) continue
        val shape = shapes[word]
        out +=
            if (shape == null) {
                fline { circle(across(at), 1.2 + 0.12 * places.keys.indexOf(word), 0.05) }
                    .apply {
                        filled = true
                        color = colorOf(word)
                    }
            } else {
                PolarShape.of(amount * shape.first, amount * shape.second).outline(48).apply {
                    transform { v -> v.mul(0.17f).add(across(at).toFloat(), 1.85f, 0f) }
                    color = vec(0.8, 0.8, 0.8, 1.0)
                }
            }
    }

    // The head, slowed 150 times, and the places the rhythm can strike.
    val modes = (now.modes as DrumPose).modes
    val swing = now.modes.ratios().mapIndexed { k, f -> now.levels[k] * sin(2 * PI * 98 * f * now.frame / 48000 / 150) }
    val height = DoubleArray(modes.mesh.nodeCount) { n -> swing.indices.sumOf { swing[it] * modes.shapes[it][n] } }
    out += modes.mesh.displacementMesh(height, levels = 10, peak = 1.5)
    for ((name, p) in places) {
        val hit = marks.any { (at, word) -> word == name && t - at in 0.0..0.12 }
        out +=
            fline { circle(p.first, p.second, if (hit) 0.13 else 0.05) }
                .apply {
                    filled = hit
                    color = colorOf(name)
                    thickness = 2.0
                }
    }
    lines(out, channel = "drum", w = 620.0, h = 330.0, framing = LinesFraming.Fixed(-6.5, -2.2, 8.0, 4.2))
}

var target = 0.0 to 0.0
var last = AnimationClock.nowSeconds()
var nextPicture = last

beat.respondAhead(ahead = 0.1, cps = cps) { event ->
    val (x, y) = places[event.value] ?: return@respondAhead
    drum.strike(x, y, 0.05, after = event.start - now)
    marks.addLast(AnimationClock.nowSeconds() + event.start - now to event.value)
    __m("beat").patOverline(event)
} +
    bend.respond(cps = cps) { event ->
        target = shapes[event.value] ?: target
        marks.addLast(AnimationClock.nowSeconds() to event.value)
        __m("bend").patOverline(event, color = "#fa0")
    } +
    loop {
        // Ease toward the shape the pattern asked for, however fast the loop runs.
        val t = AnimationClock.nowSeconds()
        val ease = 1 - exp(-10 * (t - last))
        last = t
        pose = family.follow(
            pose,
            pose.u + ease * (amount * target.first - pose.u),
            pose.v + ease * (amount * target.second - pose.v),
        )
        drum.retune(pose)
        drum.ringing?.let { past.addLast(Moment(t, it.modes.ratios(), it.levels)) }
        if (t >= nextPicture) {
            nextPicture = t + 0.04
            picture(t)
        }
    } +
    audio(drum, gain = 0.8f)
```

## 4. 3 - slowly or quickly past a near miss

<!-- field-box id="dm_near_miss" index="3" -->

```edn [field-box id="dm_near_miss" role="properties"]
{"id" "dm_near_miss" "index" 3 "name" "3 - slowly or quickly past a near miss" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 - slowly or quickly past a near miss" "_tombstone" false "frame" #afield/rect [1960.0 60.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dm_near_miss_code_.kt" "lines" 51 "characters" 2232 "sha256" "8dffc6e428843d88908e5cee76891586a7fbccec4b1ad6a71de1b81e0ab1f87b"}]}
```

```kotlin [field-property box="dm_near_miss" name="code" path="dm_near_miss_code_.kt"]
import afield.audio.engine.WavFloatArrayWriter
import afield.audio.modal.*

// Two modes of the same symmetry come within a third of a semitone and part again.
val family = DrumFamily(-0.3..0.3, -0.3..0.3, uSamples = 13, vSamples = 13) { u, v -> PolarShape.of(u, v) }

/*
Ring the lower of the two alone, bend the drum past the place in `sweep` seconds, and let it ring on.
The pickup sits where both modes move about equally. Across is time and up is pitch. Each line is a
mode, thick when it holds the energy.
*/
val out = ArrayList<FLine>()
for ((panel, sweep) in [2.0, 0.02].withIndex()) {
    var pose = family.at(0.15, 0.2)
    val drum = ModalDrum(pose, fundamental = 220.0, alpha = 0.4, beta = 0.02, pickupX = -0.65, pickupY = 0.0)
    drum.ring(5)
    var next = 0.0
    var energy = [0.0]
    val sound =
        drum.record(3.5) { seconds ->
            val u = 0.15 + 0.13 * ((seconds - 0.5) / sweep).coerceIn(0.0, 1.0)
            pose = family.follow(pose, u, 0.2)
            drum.retune(pose)

            val now = drum.ringing
            if (now != null && seconds >= next) {
                next += 0.02
                val order = (now.modes as DrumPose).byPitch()
                energy = order.map { now.levels[it] * now.levels[it] }
                for (rank in 5..6) {
                    val share = energy[rank] / energy.sum()
                    val x = panel * 620 + 160 * seconds
                    val y = -4500 * ln(now.modes.ratios()[order[rank]] / 2.4) / ln(2.0)
                    out +=
                        fline {
                            moveTo(x, y)
                            lineTo(x + 3.2, y)
                        }
                            .apply {
                                color = if (rank == 5) vec(1.0, 0.65, 0.25, 1.0) else vec(0.4, 0.7, 1.0, 1.0)
                                thickness = 1 + 11 * share
                            }
                }
            }
        }
    display("in $sweep s", WavFloatArrayWriter.encodeMono16(sound, 44100))
    println(
        "in $sweep s: ${(100 * energy[5] / energy.sum()).f1}% in the lower mode, ${(100 * energy[6] / energy.sum()).f1}% in the upper",
    )
}
lines(out, w = 600.0, h = 280.0, fitToSize = true)
```

## 5. 4 - from one drawing to another

<!-- field-box id="dm_drawn" index="4" -->

```edn [field-box id="dm_drawn" role="properties"]
{"id" "dm_drawn" "index" 4 "name" "4 - from one drawing to another" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "4 - from one drawing to another" "_tombstone" false "frame" #afield/rect [2660.0 60.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dm_drawn_code_.kt" "lines" 20 "characters" 1093 "sha256" "aad024a0d4e5369cddbd39738090709ca734f2bc0aac2f2a33b10c37e7b238f0"}]}
```

```kotlin [field-property box="dm_drawn" name="code" path="dm_drawn_code_.kt"]
import afield.audio.modal.*

// Draw two closed shapes on the drawing layer (Alt+D, freedraw), then run this box: the drum morphs
// from one to the other and back. With fewer than two it uses a heart and a four-cornered star.
val drawn = notation.strokes.takeLast(2).map { PolarShape.fromLine(it.toFLine(), 8) }
val (from, to) =
    if (drawn.size == 2) drawn else [PolarShape.fromPolygon(EigendrumDocs.heart, 8), PolarShape.of(0.0, 0.0, 0.3)]
val family = DrumFamily(0.0..1.0, uSamples = 17) { t, _ -> from.blend(to, t) }
val path = family.path(0.0, 1.0, steps = 65)

// Seven drums on the way, and one mode followed from end to end.
val out = ArrayList<FLine>()
for (i in 0..6) {
    val drum = path[i * 64 / 6].modes
    fun FLine.place() = copy().apply { transform { v -> v.add(i * 2.8f, 0f, 0f) } }
    out += drum.modeMesh(4, 12).map { it.place() }
    out += drum.nodalLines(4).place().apply { color = vec(1, 1, 1, 1) }
}
lines(out, w = 640.0, h = 110.0, fitToSize = true)
ModalDrum(path[0], fundamental = 130.0, every = 0.6, autoX = 0.3, autoY = 0.2, morph = path, morphPeriod = 4.0)
```

