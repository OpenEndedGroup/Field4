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
