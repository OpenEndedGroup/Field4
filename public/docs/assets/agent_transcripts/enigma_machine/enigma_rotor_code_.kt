import afield.lang.emu.*

fun draw(position: Int) = lines(Enigma.rotorFigure("I", position = 'A' + position, key = 'A'), w = 720.0, h = 250.0)

controlGroup("Rotor I") {
    slider("position", min = 0.0, max = 25.0, step = 1.0, initialValue = 1.0, significantDigits = 0) {
        draw(it.toInt())
    }
}
displayOpen("Rotor I")
draw(1)
