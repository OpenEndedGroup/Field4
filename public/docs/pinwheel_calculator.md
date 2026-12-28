# The Pinwheel Calculator

For most of the twentieth century, office arithmetic was done on a desk machine with a row of
setting levers, a crank on the right and a sliding carriage of number wheels: the pinwheel
calculator, the family Willgodt Odhner started in the 1870s. It adds, subtracts, multiplies and
divides with no electricity, and the part that makes it work is a disk with nine retractable pins.

You can crank the machine in code, or in an FLine drawing driven by the same register model.
Turn the crank one event at a time and watch a carry travel from column to column.
The mechanism is as lcamtuf describes it in
[How did pinwheel calculators work?](https://blog.coredump.cx/p/how-did-pinwheel-calculators-work)
(2026), which has photographs and video of a real machine; the drawings here are new.

Here is one turn of the crank adding 1 to 9999. The single pin on the right-hand disk passes
under its gear, and then the carry runs leftwards one column at a time, each orange carry pin
reaching its gear just after the column to its right has rolled over:

```diffstatic_runner {data-lang=kotlin video="assets/pinwheel_calculator/ripple.mp4" capture="box" execution="launch" duration="11" fps="24" open-outputs="true" wait-output="true" wait-output-kind="display" timeout="300" w="800" embed=true name="pinwheel-ripple-video" alt="The machine drawn in line: four steel input disks under six brass gears and seven-segment digits reading 009999, a crank handle at the right. The handle turns once; the drum turns with it, the one pin on the right disk flares gold as it passes under its gear and the right digit rolls to 0. An orange wedge rises, the next disk's orange carry pin swings up and trips the next column, and the zeros spread leftwards one column at a time until the digits read 010000 and the blue counter below ticks to 1"}
:::static
import afield.simulation.machines.*

// One turn takes eight seconds, then the result holds for three.
val turnSeconds = 8.0
val holdSeconds = 3.0
val cycleSeconds = turnSeconds + holdSeconds

val start = AnimationClock.nowSeconds()
loop {
    val t = (AnimationClock.nowSeconds() - start) % cycleSeconds
    val calc = PinwheelCalculator()
    calc.setAccumulator(9999)
    calc.setInput(1)
    calc.beginTurn()
    calc.advanceTo(360.0 * minOf(t / turnSeconds, 1.0))
    lines(pinwheelDrawing(calc), w = 760.0, h = 340.0, fitToSize = true)
}
```

[`AnimationClock`](reference/workspace.md#runloop-kt-animationclock)'s
[`nowSeconds`](reference/workspace.md#runloop-kt--animationclock--nowseconds) follows the
animation during export. Each frame asks the [`PinwheelCalculator`](reference/simulation.md#pinwheel-kt-pinwheelcalculator)
to [`advanceTo`](reference/simulation.md#pinwheel-kt--pinwheelcalculator--advanceto) the
current crank angle, then draws it with [`pinwheelDrawing`](reference/simulation.md#pinwheel-drawing-kt--pinwheeldrawing).

## A digit is a number of pins

Each input digit is a disk with nine pins that can slide out of its rim. Moving the setting lever
for that digit turns a ring with a sloping track, and the track pushes out as many pins as the
digit: three pins for a 3, none for a 0.
[`PinwheelCalculator`](reference/simulation.md#pinwheel-kt-pinwheelcalculator) holds that state, and
[`pinwheelDrawing`](reference/simulation.md#pinwheel-drawing-kt--pinwheeldrawing) draws the input disks
in a row with the most significant on the left, the extended pins long and bright, and the
retracted ones as short studs.

```diffstatic_runner {data-lang=kotlin screenshot="assets/pinwheel_calculator/digit_three.png" embed=true alt="Four steel disks in a row, each with nine stud marks around the left of its rim. On the rightmost disk three of the studs are long bright pins. Above each disk a small brass gear, and above the gears a row of six seven-segment zeros; small blue zeros along the bottom, and a crank handle at the right"}
:::static
import afield.simulation.machines.*

val calc = PinwheelCalculator()
calc.setInput(3)
lines(pinwheelDrawing(calc), w = 640.0, h = 300.0, fitToSize = true)
```

Above each disk sits an intermediate gear, and above that a digit of the accumulator, the result
register. As each extended pin passes the top of a disk, it turns the gear there by one tooth.

## One turn of the crank adds

Turning the crank turns every disk once. Each extended pin passes under its gear and steps that
accumulator digit by one, so a disk set to 3 adds 3 to the digit above it, and all the columns add
at once. A counter along the bottom counts the turns. Here 1234 is set and cranked in, then 4321,
and the accumulator reads 5555 with the counter at 2:

```diffstatic_runner {data-lang=kotlin screenshot="assets/pinwheel_calculator/add.png" embed=true alt="Two drawings of the machine side by side. In the left one the disks carry one, two, three and four extended pins and the accumulator reads 001234 with the counter at 1. In the right one the disks carry four, three, two and one pins and the accumulator reads 005555 with the counter at 2"}
:::static
import afield.simulation.machines.*

val calc = PinwheelCalculator()
calc.setInput(1234)
calc.crank()
val first = pinwheelDrawing(calc)
calc.setInput(4321)
calc.crank()
lines(pinwheelGrid([first, pinwheelDrawing(calc)]), w = 760.0, h = 220.0, fitToSize = true)
```

Turning the crank backwards runs every pin past its gear the other way and subtracts. The counter
then counts backward turns, which the machine shows in red.

## The carry, frame by frame

Adding 1 to 9999 needs every column to roll over, and a pin can only move its own column. Each
accumulator digit has a cam that, at the moment the digit rolls from 9 to 0, pushes a wedge
(orange triangle, between the digits) into the path of a carry pin on the next disk. The carry pin
normally rides beside the gear and misses it; the wedge deflects it into the gear, which steps the
next column by one.

The carry pins sit further round the disks than the digit pins, and they are staggered: the
column-1 carry pin reaches its gear first, then column 2's, and so on. So a carry that rolls column
1 over arms column 2 in time for column 2's carry pin, still in the same turn.
[`step()`](reference/simulation.md#pinwheel-kt--pinwheelcalculator--step) moves the
crank to the next event that does something and returns it, and the drawing lights what it moved:

```diffstatic_runner {data-lang=kotlin screenshot="assets/pinwheel_calculator/ripple.png" embed=true alt="Seven drawings in rows of two. First: the accumulator reads 009999 and one pin stands on the rightmost disk. Second: the pin has passed and the rightmost digit is 0, with an orange wedge raised beside it and the next carry pin lit orange. Then three frames in which the zeros spread one column left each time as the wedge moves along. In the sixth the accumulator reads 010000, and in the last the counter has moved to 1"}
:::static
import afield.simulation.machines.*

val calc = PinwheelCalculator()
calc.setAccumulator(9999)
calc.setInput(1)
calc.beginTurn()
val frames = buildList {
    add(pinwheelDrawing(calc))
    while (calc.turning) add(pinwheelDrawing(calc, calc.step()))
}
// Rows of two: the start, the pin, four carries, and the counter at the end of the turn.
lines(pinwheelGrid(frames, columns = 2), w = 760.0, h = 820.0, fitToSize = true)
```

The pins and the carry pins pass at fixed angles of the crank (`PinwheelCalculator.events` lists
them), so the model and the drawing agree on where every pin is at any angle, not just at events.

## Scrub the crank

[`advanceTo(angle)`](reference/simulation.md#pinwheel-kt--pinwheelcalculator--advanceto) turns the crank to an angle
and applies every event up to that point. Drag the slider to see the pins sweep under the gears
and the columns roll over one after another.

```diffstatic_runner {data-lang=kotlin screenshot="assets/pinwheel_calculator/scrub.png" embed=true alt="A slider labelled crank angle, set part way, above the machine drawn mid-turn: the accumulator reads 009900, one carry wedge is raised and the orange carry pin of the third column is approaching the top of its disk"}
:::static
import afield.simulation.machines.*

fun at(angle: Double): PinwheelCalculator {
    // Replay the turn up to this angle, so dragging back works too.
    val calc = PinwheelCalculator()
    calc.setAccumulator(9999)
    calc.setInput(1)
    calc.beginTurn()
    calc.advanceTo(angle)
    return calc
}

controlGroup("Crank") {
    slider("crank angle", min = 0.0, max = 360.0, initialValue = 200.0) {
        lines(pinwheelDrawing(at(it)), w = 640.0, h = 300.0, fitToSize = true)
    }
}
displayOpen("Crank")
lines(pinwheelDrawing(at(200.0)), w = 640.0, h = 300.0, fitToSize = true)
```

## Multiplying is cranking and shifting

The accumulator and counter ride on a carriage that slides one column at a time along the input
disks. To multiply 79 by 123, set 79 and crank three times; shift the carriage one column, so each
turn now adds 790, and crank twice; shift again and crank once. That is 79 × 3 + 790 × 2 + 7900 ×
1, six turns instead of 123, and because the counter also counts at the carriage position it reads
the multiplier back as 123.

[`multiply()`](reference/simulation.md#pinwheel-kt--pinwheelcalculator--multiply) automates the sequence.
The box below shows each stage using
[`shiftCarriage()`](reference/simulation.md#pinwheel-kt--pinwheelcalculator--shiftcarriage) and [`crank()`](reference/simulation.md#pinwheel-kt--pinwheelcalculator--crank).
Change `multiplicand` to set different pins, or edit `shiftAndTurns` to try a different multiplier.
[`pinwheelGrid()`](reference/simulation.md#pinwheel-drawing-kt--pinwheelgrid) lines up the stages
so you can follow the carriage.

```diffstatic_runner {data-lang=kotlin screenshot="assets/pinwheel_calculator/multiply.png" embed=true alt="Three drawings in a row. After three turns the accumulator reads 000237 and the counter 003. After the first shift and two more turns the disks have moved one column left under the accumulator, which reads 001817, counter 023. After the second shift and one turn it reads 009717, with the counter reading 123"}
:::static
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
```

Here is the whole multiplication as it happens, a second a turn, with the drum sliding one
column along between runs of the crank:

```diffstatic_runner {data-lang=kotlin video="assets/pinwheel_calculator/multiply.mp4" capture="box" execution="launch" duration="12" fps="24" open-outputs="true" wait-output="true" wait-output-kind="display" timeout="300" w="800" embed=true name="pinwheel-multiply-video" alt="The machine with 79 set: seven and nine pins out on the two right-hand disks. The crank turns three times and the digits count up 79, 158, 237 with the counter at 3; the drum slides one column left and two more turns bring 1817 with the counter at 23; it slides again and one turn brings 9717, the counter reading 123"}
:::static
import afield.simulation.machines.*

// The operator's moves: crank three times, shift, twice, shift, once. A turn takes a second, a shift 0.7.
val moves = ["turn", "turn", "turn", "shift", "turn", "turn", "shift", "turn"]
val turnSeconds = 1.0
val shiftSeconds = 0.7
val holdSeconds = 4.6

fun seconds(move: String) = if (move == "turn") turnSeconds else shiftSeconds

val cycleSeconds = moves.sumOf { seconds(it) } + holdSeconds

val start = AnimationClock.nowSeconds()
loop {
    var t = (AnimationClock.nowSeconds() - start) % cycleSeconds
    val calc = PinwheelCalculator()
    calc.setInput(79)
    var slide = 0.0
    for (move in moves) {
        val part = minOf(t / seconds(move), 1.0)
        if (part <= 0.0) break
        if (move == "turn") {
            calc.beginTurn()
            calc.advanceTo(360.0 * part)
        } else if (part < 1.0) {
            slide = part
        } else {
            calc.shiftCarriage(1)
        }
        t -= seconds(move)
    }
    lines(pinwheelDrawing(calc, slide = slide), w = 760.0, h = 340.0, fitToSize = true)
}
```

Change `turnSeconds` or `shiftSeconds` and run the box again. The clock allows time for
every move, including each [`shiftCarriage`](reference/simulation.md#pinwheel-kt--pinwheelcalculator--shiftcarriage),
before holding the answer for 4.6 seconds.

## Dividing is subtracting until the bell

Division runs the other way. Load the dividend into the accumulator, set the divisor, shift the
carriage as far left as it goes, and crank backwards until the accumulator goes below zero: the
borrow runs off the top column and rings a bell. Crank forwards once to undo the last turn, shift
the carriage one column right and repeat. The counter, counting backward turns, ends up holding the
quotient and the accumulator the remainder.
[`divide()`](reference/simulation.md#pinwheel-kt--pinwheelcalculator--divide) follows that procedure:

```diffstatic_runner {data-lang=kotlin screenshot="assets/pinwheel_calculator/divide.png" embed=true alt="The machine after dividing: the carriage is home, the accumulator reads 000050 and the counter reads 123 in red"}
:::static
import afield.simulation.machines.*

val calc = PinwheelCalculator()
calc.setAccumulator(9767)
calc.setInput(79)
calc.divide()
println("9767 ÷ 79 = ${-calc.counterValue} remainder ${calc.accumulatorValue}")
lines(pinwheelDrawing(calc), w = 640.0, h = 300.0, fitToSize = true)
```

Real machines had interlocks to keep you from shifting the carriage mid-turn, and clearing wings
for each register. `shiftCarriage` refuses to move during a turn, and `clear()` resets the model.

??? aside "How this page was made"
    The register model and drawing are `afield.simulation.machines` (`pinwheel.kt`,
    `pinwheel_drawing.kt`), tested by `PinwheelCalculatorTest`. The crank angles of pins, carry
    pins and counter are made-up but fixed constants, chosen so the stagger is visible; the article
    does not give a real machine's timing. The counter carries between its own digits, which some
    real counters do not.

## Where to go next

* Open the [pinwheel_calculator](agent_transcripts.md#pinwheel_calculator) starting point to crank
  the machine yourself, with a crank-angle slider.
* lcamtuf's [How did pinwheel calculators work?](https://blog.coredump.cx/p/how-did-pinwheel-calculators-work)
  for the real machine, with photographs, the setting ring and video.
* [Folding Hinged Cubes](hinged_cubes.md) for another mechanism modelled as state plus a drawing.
* [Moving Parts and Clearance](swept_clearance.md) for parts that move in three dimensions.
