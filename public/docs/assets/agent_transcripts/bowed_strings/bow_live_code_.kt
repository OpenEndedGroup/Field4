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
