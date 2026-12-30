import afield.math.coding.*

// Dasher over tunes. Steer up for higher notes. What is likely comes from the nine old songs below.
val songs =
    """
    c1 c1 g1 g1 a1 a1 g2 f1 f1 e1 e1 d1 d1 c2 g1 g1 f1 f1 e1 e1 d2 g1 g1 f1 f1 e1 e1 d2 c1 c1 g1 g1 a1 a1 g2 f1 f1 e1 e1 d1 d1 c2
    c1 d1 e1 c1 c1 d1 e1 c1 e1 f1 g2 e1 f1 g2 g½ a½ g½ f½ e1 c1 g½ a½ g½ f½ e1 c1 c1 G1 c2 c1 G1 c2
    e1 e1 f1 g1 g1 f1 e1 d1 c1 c1 d1 e1 e1 d1 d2 e1 e1 f1 g1 g1 f1 e1 d1 c1 c1 d1 e1 d1 c1 c2
    e1 d1 c1 d1 e1 e1 e2 d1 d1 d2 e1 g1 g2 e1 d1 c1 d1 e1 e1 e1 e1 d1 d1 e1 d1 c4
    c1 c1 c1 d1 e2 d2 c1 e1 d1 d1 c4 c1 c1 c1 d1 e2 d2 c1 e1 d1 d1 c4 d1 d1 d1 d1 A2 A2 d1 c1 B1 A1 G4 c1 c1 c1 d1 e2 d2 c1 e1 d1 d1 c4
    g1 a1 g1 f1 e1 f1 g2 d1 e1 f2 e1 f1 g2 g1 a1 g1 f1 e1 f1 g2 d2 g2 e1 c2
    c1 e1 f1 g4 c1 e1 f1 g4 c1 e1 f1 g2 e2 c2 e2 d4 e1 e1 d1 c2 c1 e2 g2 g1 f4 e1 f1 g2 e2 c2 d2 c4
    G1 c2 e½ c½ e2 d1 c2 A1 G2 G1 c2 e½ c½ e2 d1 g4 e1 g2 g½ e½ c2 G1 A2 c½ A½ G2 G1 c2 e½ c½ e2 d1 c4
    g1 e1 e2 f1 d1 d2 c1 d1 e1 f1 g1 g1 g2 g1 e1 e2 f1 d1 d2 c1 e1 g1 g1 c4
""".trim()
        .split(Regex("\\s+"))

val keyOf =
    ["G" to 55, "A" to 57, "B" to 59, "c" to 60, "d" to 62, "e" to 64, "f" to 65, "g" to 67, "a" to 69, "b" to 71]
        .toMap()
fun pitch(note: String) = keyOf.getValue(note.take(1))
fun beats(note: String) = if (note.endsWith("½")) 0.5 else note.drop(1).toDouble()

// The notes in the order they are stacked: the highest on top, and short before long.
val notes = songs.distinct().sortedWith(compareBy({ -pitch(it) }, { beats(it) }))
val tunes = ContextModel(notes, [notes.let { n -> IntArray(songs.size) { n.indexOf(songs[it]) } }], order = 4)

// In its box a long note has a long tail: g♪, g, g–, g–––.
fun name(note: String) = note.take(1) + if (beats(note) < 1) "♪" else "–".repeat(beats(note).toInt() - 1)

fun ink(note: Int) =
    okhsl(0.95 - 0.055 * (pitch(notes[note]) - 55), 0.78, 0.44 + 0.05 * beats(notes[note]).coerceAtMost(2.0))

// ---- sound: off until you ask ----
var sound = false
var hz = 220f
var strike = -1f // when the last note was struck, by the audio clock; NaN asks for it to be struck now
var length = 0.5f
fun strike(note: Int) {
    hz = (440 * 2.0.pow((pitch(notes[note]) - 69) / 12.0)).toFloat()
    length = (0.45 * beats(notes[note])).toFloat()
    strike = Float.NaN
}
val voice =
    TriOsc(Param { hz }) *
        Param {
            if (strike.isNaN()) strike = time
            if (!sound || strike < 0) 0f else exp(-(time - strike) / length)
        }.smoothed(0.006f)

// ---- the steering, and the page of music beside it ----
var written = 0
var playing = -1 // which note is being played back
var next = 0.0 // and when the one after it is due

val page = dasher(tunes, noun = "note", colour = ::ink, label = ::name, height = 440, speed = 0.6) {
    // A new note sounds as it is written. Going back is silent.
    if (it.written.size > written) strike(it.written.last())
    written = it.written.size
}
page.follow(tunes.idsOf("e1 e1 f1 g1 g1 f1 e1 d1 c1 c1 d1 e1 f1 g2 a1 a1 g2 c4".split(" ")))

controlGroup {
    checkbox("sound", initialValue = false) { sound = it }
    slider("speed", 0.2, 3.0, step = 0.1, initialValue = 0.6) { page.speed = it }
    button("play it") {
        playing = 0
        next = AnimationClock.nowSeconds()
    }
}

val W = 860.0
val H = 230.0
fun high(note: Int) = 18 + 12.0 * (71 - pitch(notes[note]))

fun bar(x: Double, note: Int, wide: Double, c: Vec4, thick: Double) = fline {
    moveTo(x + thick / 2, high(note))
    lineTo(x + max(thick / 2 + 0.1, wide * beats(notes[note]) - thick / 2 - 2), high(note))
    thickness = thick
    color = c
}

// What is written, and pale beside it all the ways it is likely to go on.
fun score(): List<FLine> {
    val beat = 24.0
    val played = page.written
    val before = played.sumOf { beats(notes[it]) }
    val from = max(0.0, before * beat - 480)
    val out: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            color = vec(0.04, 0.05, 0.08, 1.0)
        },
    ]
    for (line in [64, 67, 71]) out +=
        seg(vec(0, 18 + 12.0 * (71 - line)), vec(W, 18 + 12.0 * (71 - line))).apply { color = vec(1, 1, 1, 0.07) }
    // Each way of going on is drawn once, however many longer ones begin with it.
    val done: MutableSet<List<Int>> = mutableSetOf()
    for (future in tunes.futures(played, atLeast = 0.01, longest = 10)) {
        var x = 20 + before * beat - from
        for (k in future.symbols.indices) {
            val note = future.symbols[k]
            if (done.add(future.symbols.take(k + 1)))
                out +=
                    bar(
                        x,
                        note,
                        beat,
                        ink(note).let { vec(it.x, it.y, it.z, (0.12 + 0.8 * sqrt(future.chance)).coerceAtMost(0.7)) },
                        5.0,
                    )
            x += beats(notes[note]) * beat
        }
    }
    var x = 20 - from
    for ((k, note) in played.withIndex()) {
        val wide = beats(notes[note]) * beat
        if (x + wide > 0)
            out +=
                bar(
                    x,
                    note,
                    beat,
                    if (k == playing - 1) vec(1, 1, 1, 1) else ink(note) * 0.8f + vec(0.2, 0.2, 0.2, 0.2),
                    10.0,
                )
        x += wide
    }
    return out
}

var drawn = [-2] to 0
val scene = loop {
    val now = AnimationClock.nowSeconds()
    if (playing in page.written.indices && now >= next) {
        strike(page.written[playing])
        next += 0.45 * beats(notes[page.written[playing]])
        playing++
    } else if (playing >= page.written.size && now >= next) playing = -1
    val state = page.written.toList() to playing
    if (state != drawn) {
        drawn = state
        lines(score(), channel = "score", w = W, h = H, framing = LinesFraming.fixed(0.0, 0.0, W, H), sizePanel = true)
    }
}
scene + audio(voice, gain = 0.12f)
