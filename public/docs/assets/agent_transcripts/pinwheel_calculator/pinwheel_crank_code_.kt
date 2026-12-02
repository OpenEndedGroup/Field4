import afield.simulation.machines.*

var start = 9999L
var add = 1L

fun at(angle: Double): PinwheelCalculator {
    // Replay the turn up to this angle, so dragging back works too.
    val calc = PinwheelCalculator()
    calc.setAccumulator(start)
    calc.setInput(add)
    calc.beginTurn()
    calc.advanceTo(angle)
    return calc
}

fun draw(angle: Double) = lines(pinwheelDrawing(at(angle)), w = 640.0, h = 300.0, fitToSize = true)

controlGroup("Crank") {
    slider("crank angle", min = 0.0, max = 360.0, initialValue = 0.0) { draw(it) }
}
displayOpen("Crank")
draw(0.0)
