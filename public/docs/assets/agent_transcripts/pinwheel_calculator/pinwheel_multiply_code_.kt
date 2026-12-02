import afield.simulation.machines.*

val calc = PinwheelCalculator()
calc.setInput(79)
// Three turns, shift, two turns, shift, one turn: a drawing after each.
val stages =
    [0 to 3, 1 to 2, 1 to 1].map { (shift, turns) ->
        calc.shiftCarriage(shift)
        calc.crank(turns)
        pinwheelDrawing(calc)
    }
lines(pinwheelGrid(stages), w = 760.0, h = 160.0, fitToSize = true)
println("79 × 123 = ${calc.accumulatorValue}, counter ${calc.counterValue}")
