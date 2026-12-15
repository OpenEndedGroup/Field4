# Busy Beavers

A Turing machine with two symbols and a few states is about the smallest computer there is: a
tape of 0s and 1s, a head that reads one cell, and a table that says, for each state and each
symbol read, what to write, which way to move and which state to enter next. Start it on a blank
tape and it either halts or runs forever. The busy beaver question asks, among all the n-state
machines that do halt, how long the longest one runs. With two, three, four and five states,
the champions take 6, 21, 107 and 47,176,870 steps. As you add states, the busy beaver function
eventually outgrows every computable function.

This page runs those champions in Field and draws them as **space-time diagrams**, the tape across
and time downward, the same picture as [Wolfram's elementary rules](alife_examples.md#2-wolframs-elementary-rules).
The framing follows Scott Aaronson's survey
[The Busy Beaver Frontier](https://www.scottaaronson.com/papers/bb.pdf) (2020), which is a good
read on why the problem matters; the machines themselves are public, catalogued by the
[bbchallenge](https://bbchallenge.org) project, whose collaborators proved BB(5) = 47,176,870 in 2024.

## Writing a machine down

Machines are written in bbchallenge's text notation: one group per state (A, B, C, ...), separated
by underscores, each group the transition on reading 0 followed by the one on reading 1. A
transition gives the symbol to write, `L` or `R` for the direction to move, and the next state
(`Z` halts the machine). In `1RB1LB_1LA1RZ`, the `1RB` says to write 1, move right and go to B
when A reads 0. The `1LB` says to write 1, move left and go to B when A reads 1.
[`turingMachine`](reference/simulation.md#turing-kt--turingmachine) reads this notation.
The box uses [`runTuring`](reference/simulation.md#turing-kt--runturing) to run the three champions.

```diffstatic_runner {data-lang=kotlin screenshot="assets/busy_beaver/champions.png" capture="box" open-outputs="true" wait="4.0" padding="20" alt="Three space-time diagrams side by side, labelled BB(2), BB(3) and BB(4), time downward. Dark cells are 0s, pale cells 1s, and the head is a coloured square whose colour is its state. BB(2) is a seven-row staircase of 1s, BB(3) a taller column that widens to five cells, and BB(4) a tall, narrow diagram whose head zigzags back and forth across a block of 1s that shifts left as it grows"}
:::static
import afield.simulation.machines.*

val champions = [BusyBeavers.bb2, BusyBeavers.bb3, BusyBeavers.bb4]
for (k in champions) {
    val r = runTuring(k.machine)
    println(k.notation + ": halts after " + r.steps + " steps with " + r.ones + " ones")
}

showImg(
    montage(
        champions.map { it.name to it.machine.spaceTimeImg(it.steps!!.toInt(), cellPixels = 8) },
        columns = 3,
        cellSide = 900,
        textScale = 3,
    ),
    maxSide = 1000,
)
```

![Three space-time diagrams side by side, labelled BB(2), BB(3) and BB(4), time downward. Dark cells are 0s, pale cells 1s, and the head is a coloured square whose colour is its state. BB(2) is a seven-row staircase of 1s, BB(3) a taller column that widens to five cells, and BB(4) a tall, narrow diagram whose head zigzags back and forth across a block of 1s that shifts left as it grows](assets/busy_beaver/champions.png)

In [`spaceTimeDiagram`](reference/simulation.md#turing-kt--spacetimediagram) each row is the tape at one moment,
over just the cells the head ever visits, and the head's cell is coloured by its state, so you
can read the table off the picture: every time the four-state machine's head reaches the right end
of its block of 1s in one colour, it turns back in another.

## Five states: 47 million steps

The five-state champion, found by Heiner Marxen and Jürgen Buntrock in 1989, runs for 47,176,870
steps and leaves 4098 ones. Run one step at a time that takes Field about a third of a second, but
one row per step would be a picture 47 million rows tall. [`spaceTimeHistory`](reference/simulation.md#turing-kt--spacetimehistory)
draws the whole run anyway, by sampling it: each row is the tape at an evenly spaced moment, and
each pixel's brightness is the fraction of 1s among the cells it covers.

The second picture is the same run in **macro time**, which counts the moves of the accelerated
machine. [`runTuringAccelerated`](reference/simulation.md#turing-kt--runturingaccelerated) groups
the tape into runs of identical blocks, like 37 copies of `110` followed by one `000`. With a
block size of three, it runs the machine inside those three cells until the head leaves, then
remembers the result for that block and starting state. If the head exits the far side in
the state it entered with, it can cross the entire run in one move and multiply to recover the
original step count. The champion's history then takes about 26,500 moves
instead of 47 million steps, and each row of the macro-time picture is an equal share of those
moves. Each long sweep across the tape becomes one row, so the arches of the step-time picture
turn into straight-edged triangles, and the run shows itself as the same pattern repeated at
growing scale:

```diffstatic_runner {data-lang=kotlin screenshot="assets/busy_beaver/bb5.png" capture="box" open-outputs="true" wait="20.0" timeout="240" padding="20" alt="Two pictures of the five-state champion's whole run, time downward, labelled 47,176,870 steps and 26,528 macro moves. On the left, in steps, a series of ever larger pale arches of 1s, each growing out of the left edge of the last, with a grey region of alternating 1s and 0s to their right, and a scatter of coloured head positions. On the right, in macro moves, the same history as a staircase of pale triangles along a straight diagonal edge, because each long sweep across the tape takes a single move"}
:::static
import afield.simulation.machines.*

val bb5 = BusyBeavers.bb5.machine
val t0 = System.nanoTime()
val fast = runTuringAccelerated(bb5, blockSize = 3)
val ms = (System.nanoTime() - t0) / 1e6
println("macro run: " + fast.steps + " steps, " + fast.ones + " ones, in " + fast.macroSteps + " moves, " + ms.f0 + " ms")

val history = spaceTimeHistory(bb5, 50_000_000, rows = 700, columns = 520)
println("tape span " + (history.maxCell - history.minCell + 1) + " cells")

showImg(
    montage(
        [
            "47,176,870 steps" to history.img,
            "26,528 macro moves" to macroHistory(bb5, blockSize = 3, rows = 700, columns = 520),
        ],
        columns = 2,
        cellSide = 700,
    ),
)
```

![Two pictures of the five-state champion's whole run, time downward, labelled 47,176,870 steps and 26,528 macro moves. On the left, in steps, a series of ever larger pale arches of 1s, each growing out of the left edge of the last, with a grey region of alternating 1s and 0s to their right, and a scatter of coloured head positions. On the right, in macro moves, the same history as a staircase of pale triangles along a straight diagonal edge, because each long sweep across the tape takes a single move](assets/busy_beaver/bb5.png)

The macro run and the step-by-step run agree exactly, 47,176,870 steps and 4098 ones, and the
library's tests check both. Block size matters: one-cell blocks already need only 73,460 moves,
because the champion spends most of its time sweeping through long runs of identical cells.

## Edit the table

Each state fits in six characters, three for the transition on 0 and three for the transition on
1. Change a character in one of the text fields and the diagram redraws. How much of the
four-state champion's pattern survives your edit? The box follows the edited machine for up to
2000 steps.

```diffstatic_runner {data-lang=kotlin screenshot="assets/busy_beaver/edit.png" capture="box" open-outputs="true" wait="4.0" padding="20" alt="A controls panel with four text fields labelled A to D holding the four-state champion's transitions, 1RB1LB, 1LA0LC, 1RZ1LD and 1RD0RA, and below it the champion's space-time diagram with a line saying it halts after 107 steps with 13 ones"}
:::static
import afield.simulation.machines.*

var machine = BusyBeavers.bb4.machine

fun draw() {
    val r = runTuring(machine, 2000)
    val shown = minOf(r.steps, 300).toInt()
    val verdict =
        if (r.halted) "halts after " + r.steps + " steps with " + r.ones + " ones" else "still running after 2000 steps"
    showImg(machine.spaceTimeImg(shown, cellPixels = 6), caption = machine.notation + ": " + verdict)
}

controlGroup("Table") {
    for (s in 0 until machine.states) {
        val label = "" + ('A' + s)
        text(label, machine.transitionText(s, 0) + machine.transitionText(s, 1)) { v ->
            if (v.length == 6) {
                machine = machine.withTransition(s, 0, v.substring(0, 3)).withTransition(s, 1, v.substring(3))
                draw()
            }
        }
    }
}
displayOpen("Table")
draw()
```

![A controls panel with four text fields labelled A to D holding the four-state champion's transitions, 1RB1LB, 1LA0LC, 1RZ1LD and 1RD0RA, and below it the champion's space-time diagram with a line saying it halts after 107 steps with 13 ones](assets/busy_beaver/edit.png)

## A machine nobody can settle

With six states the problem runs into mathematics nobody knows how to do. Antihydra,
`1RB1RA_0LC1LE_1LD1LC_1LA0LB_1LF1RE_---0RA`, has an undefined transition for state F reading 0,
so it halts if it ever gets there. There is a [Collatz-like way to ask the same question](https://wiki.bbchallenge.org/wiki/Antihydra).
Start at 4 and repeat `n → ⌊3n/2⌋ + 2`. Count even and odd terms as you go. The machine halts
exactly if the odd count ever exceeds twice the even count. Whether that happens is open.

Close up, the run has a clear rhythm. Here are its first 1500 steps at one block per cell, cut
into five strips of 300 steps that read left to right. Inside a pale block of 1s the head zigzags,
red going one way and green the other, between two walls that drift a cell at a time. Every so often
a long purple diagonal carries the head across the block and the zigzag starts again with wider
swings. Each strip has fewer, longer zigzags than the one before:

```diffstatic_runner {data-lang=kotlin screenshot="assets/busy_beaver/antihydra_close.png" capture="box" open-outputs="true" wait="4.0" padding="8" alt="Antihydra's first 1500 steps as five side-by-side strips of 300 steps, time downward. Each strip is a pale block of 1s with dark vertical lines marking 0 cells. The head traces red and green diagonals that zigzag between a drifting dark wall and the block's edge, and long purple diagonals cross the block between runs of zigzags. From strip to strip the zigzags get fewer and longer"}
:::static
import afield.simulation.machines.*

val hydra = BusyBeavers.antihydra.machine
val cell = 3
val perStrip = 300
val whole = hydra.spaceTimeImg(5 * perStrip, cellPixels = cell)
val strips = (0 until 5).map { i ->
    val from = i * perStrip
    "steps " + from + "-" + (from + perStrip) to whole.crop(0, from * cell, whole.width, perStrip * cell)
}
showImg(montage(strips, columns = 5, cellSide = 920, textScale = 2), maxSide = 1000)
```

![Antihydra's first 1500 steps as five side-by-side strips of 300 steps, time downward. Each strip is a pale block of 1s with dark vertical lines marking 0 cells. The head traces red and green diagonals that zigzag between a drifting dark wall and the block's edge, and long purple diagonals cross the block between runs of zigzags. From strip to strip the zigzags get fewer and longer](assets/busy_beaver/antihydra_close.png)

From further away, here are its first ten million steps:

```diffstatic_runner {data-lang=kotlin screenshot="assets/busy_beaver/antihydra.png" capture="box" open-outputs="true" wait="8.0" timeout="180" padding="20" alt="Antihydra's first ten million steps, time downward: a pale block of 1s anchored at the left that widens to the right in a series of scalloped arches, each arch larger than the last, crossed by faint diagonal lines and a scatter of coloured head positions"}
:::static
import afield.simulation.machines.*

val hydra = BusyBeavers.antihydra.machine
val r = runTuringAccelerated(hydra, blockSize = 2, maxSteps = 10_000_000)
println("after " + r.steps + " steps: halted " + r.halted + ", " + r.ones + " ones")
val history = spaceTimeHistory(hydra, 10_000_000, rows = 500, columns = 700)
showImg(history.img)
```

![Antihydra's first ten million steps, time downward: a pale block of 1s anchored at the left that widens to the right in a series of scalloped arches, each arch larger than the last, crossed by faint diagonal lines and a scatter of coloured head positions](assets/busy_beaver/antihydra.png)

Watch the zigzags turn into hatching and then into arches. The clip starts with about a hundred
steps, where every cell is a square and the head's path looks like coloured strokes. It zooms out
until the frame holds ten million steps. The run grows much faster in time than across the tape,
so the zoom compresses the rows faster than it compresses the columns. At every scale, the
head stays a three-pixel dot in its state's colour.

```diffstatic_runner {data-lang=kotlin video="assets/busy_beaver/antihydra_zoom.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="14" fps="10" timeout="600" w="1040" embed=true name="antihydra-zoom" alt="A zoom out of Antihydra, time downward. It opens on its first hundred or so steps as a narrow pale column of cells in the middle of a dark frame, the head a chain of red, green and purple strokes zigzagging inside it. As the count in the corner climbs into the thousands the zigzags fill the column as fine diagonal hatching under a growing staircase edge; by tens of thousands the column has become a row of scalloped arches leaning right, full of scattered red and green head dots; the last frames hold the first ten million steps, a few huge arches filling the frame"}
:::static
import afield.simulation.machines.*

val hydra = BusyBeavers.antihydra.machine
val w = 960
val h = 720

// Frame f of 280 shows the first 100 * 100000^p steps, p = f / 280: a hundred steps to ten million.
// Cells start square; the square constraint fades as p grows, until the tape fills the width.
animateEvolution(
    0,
    totalSteps = 280,
    seconds = 14.0,
    framesTarget = 280,
    cellSide = w,
    step = { it + 1 },
    panels = { _, f ->
        val p = f / 280.0
        val steps = (100.0 * 100_000.0.pow(p)).toLong()
        val square = steps.toDouble() * w / h
        val view = spaceTimeZoom(hydra, steps, w, h, minCells = square.pow(1 - p).toLong())
        ["steps 0-" + steps to view]
    },
)
```

## Where to go next

* Open the [busy_beaver](agent_transcripts.md#busy_beaver) starting point for the champions, the
  five-state run and the editable table in one document.
* Scott Aaronson's [The Busy Beaver Frontier](https://www.scottaaronson.com/papers/bb.pdf) for
  what is known, what is open and why BB(n) outgrows every computable function.
* [bbchallenge.org](https://bbchallenge.org) and its [wiki](https://wiki.bbchallenge.org) for the
  proof of BB(5), the catalogue of holdouts and more machines to paste into the table.
* [Spatial Artificial Life](alife_examples.md#2-wolframs-elementary-rules) for space-time diagrams of
  one-dimensional cellular automata.
