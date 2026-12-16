import afield.lang.emu.*

val message = "WETTERBERICHT"
val machine = Enigma.Machine(["I", "II", "III"], positions = "ADU")
val presses = message.map { machine.press(it) }
println("cipher " + presses.map { it.lamp }.joinToString(""))

fun draw(n: Int) {
    val p = presses[n]
    println("press " + (n + 1) + ": windows " + p.before + " -> " + p.after + ", " + p.key + " lights " + p.lamp)
    lines(Enigma.pathFigure(p), w = 720.0, h = 520.0)
}

controlGroup("Typing") {
    slider(
        "key press",
        min = 0.0,
        max = (message.length - 1).toDouble(),
        step = 1.0,
        initialValue = 2.0,
        significantDigits = 0,
    ) {
        draw(it.toInt())
    }
}
displayOpen("Typing")
draw(2)
