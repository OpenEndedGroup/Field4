import afield.simulation.machines.*

val multiplicand = 79L
// Each pair shifts the carriage by this many columns, then turns the crank.
val shiftAndTurns = [0 to 3, 1 to 2, 1 to 1]

val calc = PinwheelCalculator()
calc.setInput(multiplicand)
val stages = shiftAndTurns.map { (shift, turns) ->
    calc.shiftCarriage(shift)
    calc.crank(turns)
    pinwheelDrawing(calc)
}

lines(pinwheelGrid(stages), w = 760.0, h = 160.0, fitToSize = true)
println("$multiplicand × ${calc.counterValue} = ${calc.accumulatorValue}, counter ${calc.counterValue}")
