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
    pad = gesture("bow", initialTake = swell, pen = true, size = 300) {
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
var drawn = -1
loop {
    val seconds = AnimationClock.nowSeconds() - start
    val picture = fiddle.picture
    // Twenty pictures a second is plenty, and leaves the sliders quick.
    if (picture != null && (seconds * 20).toInt() != drawn) {
        drawn = (seconds * 20).toInt()
        val phase = seconds * picture.hz / 300
        lines(picture.drawing(phase), channel = "string", w = 500.0, h = 280.0, sizePanel = true)
    }
} + audio(fiddle, gain = level)
