import afield.lang.emu.*

val theta = 1.0

fun draw(shown: Int) = lines(Briggs8087.rotationDrawing(theta, shown = shown, stages = 24), w = 380.0, h = 380.0)

controlGroup("CORDIC rotation") {
    slider("stage", min = 0.0, max = 24.0, step = 1.0, initialValue = 6.0, significantDigits = 0) { draw(it.toInt()) }
}
displayOpen("CORDIC rotation")
draw(6)

val (s, c) = Briggs8087.sinCos(theta, stages = 50)
println("50 stages: sin " + s + " (error " + (s - sin(theta)) + "), cos " + c + " (error " + (c - cos(theta)) + ")")
