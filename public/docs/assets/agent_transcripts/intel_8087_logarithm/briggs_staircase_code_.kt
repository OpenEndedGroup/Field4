import afield.lang.emu.*

val x = 0.73
val run = Briggs8087.trace(x, stages = 16)

println("factors used, k = 1..16: " + run.factors)
println("table sum alone   " + run.cordicOnly + "   (remainder e = " + run.remainder + ")")
println("with correction   " + run.corrected)
println("kotlin ln         " + ln(x))
println("64-bit result     0x" + run.correctedFixed.toString(16))

fun draw(shown: Int) = lines(run.staircase(shown), w = 620.0, h = 380.0)

controlGroup("Pseudo-division") {
    slider("stages shown", min = 0.0, max = 16.0, step = 1.0, initialValue = 10.0, significantDigits = 0) {
        draw(it.toInt())
    }
}
displayOpen("Pseudo-division")
draw(10)
