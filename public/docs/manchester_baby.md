# The Manchester Baby

The Manchester Baby, properly the Small-Scale Experimental Machine, ran the first stored program
on 21 June 1948. It had 32 words of 32 bits, held as dots on a Williams-tube CRT, one
accumulator, and seven instructions. It is small enough that you can see the whole of its memory
at once, which makes it a good machine to watch from a box.

You can run the Baby in a Field box with `afield.lang.emu`. [`Ssem.assemble`](reference/index.md) turns
a string of assembly into the contents of its memory. `SsemMachine` steps through instructions
or runs the program, and `crt()` draws the store as FLines as it appeared on the CRT.

## A program in a box

A line of assembly is a store line number, an instruction and its operand. `LDN n` loads the
*negative* of store line `n` into the accumulator, `SUB n` subtracts, `STO n` stores, `CMP` skips
the next instruction when the accumulator is negative, `JMP n` jumps to the address held in line
`n`, `JRP n` jumps relative, and `STP` stops. `NUM` puts a number in the store. The control
instruction is incremented before each fetch, so a program starts at line 1, and `JMP 23` with 0
in line 23 goes back to line 1. This one counts line 20 down from 5 until it goes negative:

```diffstatic_runner {data-lang=kotlin screenshot="assets/manchester_baby/countdown.png" capture="box" open-outputs="true" wait="3.0" padding="20" embed=true alt="The Baby's store as a 32 by 32 grid of green dots on a dark background, bright where a bit is set and faint where it is clear. The program's instructions fill rows 1 to 8, row 20 holds minus one as a full row of bright dots, and the accumulator is drawn as a separate row underneath"}
:::static
import afield.lang.emu.*

val source = """
    01 LDN 20   ; A = -count
    02 STO 21
    03 LDN 21   ; A = count
    04 SUB 22   ; A = count - 1
    05 STO 20
    06 CMP      ; skip the jump once A < 0
    07 JMP 23   ; store[23] = 0, and CI is incremented first: back to line 1
    08 STP
    20 NUM 5
    22 NUM 1
    23 NUM 0
"""
val baby = SsemMachine(Ssem.assemble(source))
println("stopped after " + baby.run() + " steps; count = " + baby.store[20])
lines(baby.crt(), w = 340.0, h = 360.0)
```

Each row of the picture is a store line, with bit 0 at the left as on the original tube; the row
the control instruction points at is drawn in amber, and the accumulator is the row beneath the
store. `step()` runs one instruction, so you can redraw between steps and watch the store change.

## The first program: highest factor

The program that ran in 1948 found the highest proper factor of 2^18 by repeated subtraction,
because the Baby could not divide. This version uses the same method: for each candidate `b`
counting down from N − 1, subtract it from N until the result goes negative, and stop when the
remainder is zero. It takes about as many instructions as the original's 3.5 million, and Field
runs them in a fraction of a second. `lastWriteTo(28)` says which instruction last wrote the
answer, and `listing()` prints the store with each word's disassembly:

```diffstatic_runner {data-lang=kotlin screenshot="assets/manchester_baby/factor.png" capture="box" open-outputs="true" wait="4.0" padding="20" embed=true alt="The Baby's CRT after the highest-factor search: the program fills rows 1 to 23, and row 28 holds 131072 as a single bright dot at bit 17"}
:::static
import afield.lang.emu.*

val source = """
    01 LDN 27   ; r = N
    02 STO 31
    03 LDN 31
    04 STO 29
    05 LDN 29   ; r = r - b, until r < 0
    06 STO 31
    07 LDN 31
    08 SUB 28
    09 STO 29
    10 CMP
    11 JMP 23
    12 LDN 29   ; A = -(r + b), the remainder negated
    13 SUB 28
    14 CMP
    15 STP      ; remainder 0: b divides N
    16 LDN 28   ; b = b - 1, start again
    17 STO 31
    18 LDN 31
    19 SUB 30
    20 STO 28
    21 JMP 22
    22 NUM 0
    23 NUM 4
    27 NUM 262144
    28 NUM 262143
    30 NUM 1
"""
val baby = SsemMachine(Ssem.assemble(source))
baby.run(10_000_000)
println("highest factor " + baby.store[28] + " after " + baby.steps + " instructions")
val w = baby.lastWriteTo(28)!!
println("store[28] last written by line " + w.fromLine + " at step " + w.step + ": " + w.old + " -> " + w.value)
println(baby.listing())
lines(baby.crt(), w = 340.0, h = 360.0)
```

## Watching it run

`step()` runs one instruction, so a `frames` loop can redraw the store every few of them. This is
the same search for the highest factor of 36, four instructions to a frame: the amber row is the
instruction the Baby is on, rows 28 and 29 count down as `b` and `r`, and it stops on line 15
with 18 in row 28.

```diffstatic_runner {data-lang=kotlin video="assets/manchester_baby/running.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="8" fps="20" timeout="180" embed=true name="baby-running-video" alt="The Baby's CRT store animated while the highest-factor search for 36 runs: the amber current-instruction row hops between the program's lines while the rows holding b and r below change as the search runs"}
:::static
import afield.lang.emu.*

val source = """
    01 LDN 27   ; r = N
    02 STO 31
    03 LDN 31
    04 STO 29
    05 LDN 29   ; r = r - b, until r < 0
    06 STO 31
    07 LDN 31
    08 SUB 28
    09 STO 29
    10 CMP
    11 JMP 23
    12 LDN 29   ; A = -(r + b), the remainder negated
    13 SUB 28
    14 CMP
    15 STP      ; remainder 0: b divides N
    16 LDN 28   ; b = b - 1, start again
    17 STO 31
    18 LDN 31
    19 SUB 30
    20 STO 28
    21 JMP 22
    22 NUM 0
    23 NUM 4
    27 NUM 36
    28 NUM 35
    30 NUM 1
"""
val baby = SsemMachine(Ssem.assemble(source))
println("running the highest-factor search for 36")
frames {
    while (!baby.stopped) {
        repeat(4) { baby.step() }
        lines(baby.crt(), w = 340.0, h = 360.0)
        delay(50)
    }
}
```

## Where a value came from

Every `STO` is recorded in `writes`, so for any store line you can ask which instruction last
wrote it and when. Pass that write to `crt(trace = ...)` and the picture outlines the written row
and the `STO` that wrote it, joined by a bracket on the right:

```diffstatic_runner {data-lang=kotlin screenshot="assets/manchester_baby/trace.png" capture="box" open-outputs="true" wait="3.0" padding="20" embed=true alt="The Baby's CRT after the search for 36 has stopped, with two rows outlined in blue: line 20, the STO 28 instruction, and line 28, which holds 18, joined by a bracket on the right with an arrow pointing into row 28"}
:::static
import afield.lang.emu.*

val source = """
    01 LDN 27   ; r = N
    02 STO 31
    03 LDN 31
    04 STO 29
    05 LDN 29   ; r = r - b, until r < 0
    06 STO 31
    07 LDN 31
    08 SUB 28
    09 STO 29
    10 CMP
    11 JMP 23
    12 LDN 29   ; A = -(r + b), the remainder negated
    13 SUB 28
    14 CMP
    15 STP      ; remainder 0: b divides N
    16 LDN 28   ; b = b - 1, start again
    17 STO 31
    18 LDN 31
    19 SUB 30
    20 STO 28
    21 JMP 22
    22 NUM 0
    23 NUM 4
    27 NUM 36
    28 NUM 35
    30 NUM 1
"""
val baby = SsemMachine(Ssem.assemble(source))
baby.run()
val w = baby.lastWriteTo(28)!!
println("store[28] = " + baby.store[28] + ", written by the STO on line " + w.fromLine + " at step " + w.step + " (was " + w.old + ")")
lines(baby.crt(trace = w), w = 370.0, h = 360.0)
```

## An 8080 and the Altair terminal

`I8080` is the same idea for the Intel 8080 in an Altair 8800: `I8080.assemble` takes ordinary
8080 assembly with labels, `EQU`, `ORG` and `DB`, and `I8080Machine` runs it with an 88-SIO serial
board on ports 0 and 1. Waiting on the status port and writing to the data port is how an Altair
program talks to its terminal, and what it writes collects in `terminal`:

```diffstatic_runner {data-lang=kotlin screenshot="assets/manchester_baby/altair_hello.png" capture="box" open-outputs="true" wait="3.0" padding="20" embed=true alt="The box's terminal output channel, a plain monospaced text block reading HELLO, WORLD and, on the next line, THIS IS AN 8080 IN A FIELD BOX"}
:::static
import afield.lang.emu.*

val source = """
            LXI H, msg
    next:   MOV A, M
            ORA A
            JZ done
    wait:   IN 0          ; 88-SIO status: bit 7 low when the terminal can take a byte
            ANI 80h
            JNZ wait
            MOV A, M
            OUT 1         ; 88-SIO data: one character to the terminal
            INX H
            JMP next
    done:   HLT
    msg:    DB "HELLO, WORLD", 13, 10, "THIS IS AN 8080 IN A FIELD BOX", 13, 10, 0
"""
val altair = I8080Machine(I8080.assemble(source))
println("halted after " + altair.run() + " instructions")
markdown("terminal", "~~~text\n" + altair.terminal.toString().replace("\r", "") + "~~~")
println(altair.dump(0, 64))
```

The core covers every documented 8080 instruction, including `DAA` and the auxiliary carry flag
(`auxCarry`) it reads, so packed-BCD arithmetic works; `writes` records every memory write the way the Baby's does. `input` holds characters
for the program to read with `IN 1`.

??? aside "Why not emuStudio"
    This page came from a plan to host [emuStudio](https://www.emustudio.net/) 0.50 (GPL-3.0) in
    process. Only its plugin API, `net.emustudio:emulib`, is on Maven Central; the CPU, memory and
    assembler plugins ship inside the release zip and are wired together by emuStudio's own
    application context, so hosting them would mean vendoring unpinned jars. The Baby's
    instruction set is small enough to write from the 1948 description instead, and the 8080 from
    Intel's; no emuStudio code is copied here. A ZX Spectrum and its AY chip are still open.

## The 8087 takes a logarithm

The 8080's successors had a partner chip, the 8087 floating-point coprocessor (1980), which
can compute a logarithm with a remarkably simple series of shifts and adds. It multiplies its argument by factors of the form
1 + 2^-k, each of which is a shift and an add, until the product reaches 1, and adds up a stored
table of ln(1 + 2^-k) as it goes. Henry Briggs used the same idea to build his tables of
logarithms in 1617. Ken Shirriff's
[The Intel 8087 chip: logarithm algorithms](http://www.righto.com/2026/12/intel-8087-logarithm-microcode.html)
reads the method out of the chip's microcode, and has the die photos that show the constant ROM
holding the table.

[`Briggs8087`](reference/index.md) has the method in the arithmetic the chip uses: integers with
64 fractional bits, the width of the 8087's significand. `trace(x, stages)` runs it on one
argument and keeps every step. `staircase()` draws the run, `errorCurve()` measures it against a
60-digit reference, and `rotation()` runs the same loop as a CORDIC rotation for sine and cosine.

### Shift, add, and look up

Take m = 0.73. Multiplying by 1 + 2^-1 = 1.5 gives 1.095, which is past 1, so that factor is
skipped. 1 + 2^-2 gives 0.9125, which is still below 1, so the factor is used and ln 1.25 goes
into the sum. Then k = 3, 4, and so on. Each multiplication is `product + (product >> k)`, and
each stage either uses its factor or skips it, which makes one quotient bit. When the product gets
to 1, the sum of the table entries is −ln 0.73.

The figure plots both quantities on a log scale of the distance each still has to go. The wide
amber staircase is the product, the cyan one on top of it is the sum, and the row of lamps shows
which factors were used. The two gaps stay almost equal all the way, because ln(1 − e) is close
to −e. A stage that uses its factor closes the gap by about a bit or more; a stage that skips it
leaves the gap where it was, which is the long flat step from k = 6 to 10 for 0.73. Drag
`stages shown` to step through the run:

```diffstatic_runner {data-lang=kotlin screenshot="assets/intel_8087_logarithm/staircase.png" capture="box" open-outputs="true" wait="4.0" padding="20" embed=true alt="Two staircases on a dark background climbing from lower left to upper right, a wide amber one for the product approaching 1 and a thin cyan one on top of it for the sum of table logarithms approaching minus ln 0.73, bright for the first ten stages and faint for the rest. Beneath them is a row of sixteen green lamps, lit where a factor one plus two to the minus k was used, with a slider labelled stages shown"}
:::static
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
    slider("stages shown", min = 0.0, max = 16.0, step = 1.0, initialValue = 10.0, significantDigits = 0) { draw(it.toInt()) }
}
displayOpen("Pseudo-division")
draw(10)
```

The sum stops short by the remainder. After 16 stages the product is 1 − e, with e below
2^-15, so the table sum alone is good to about 15 bits, which is what Shirriff's worked example
gets for 0.73.

### The table

Each stage needs one constant, ln(1 + 2^-k). The 8087 keeps fourteen of them (as base-2
logarithms) in its constant ROM. Briggs computed his by taking repeated square roots by hand.
Look at the ratio in the last column. From about k = 20 onwards, ln(1 + 2^-k) is so close to
2^-k that a table hardly needs the entry:

```diffstatic_runner {data-lang=kotlin screenshot="assets/intel_8087_logarithm/table.png" capture="box" open-outputs="true" wait="3.0" padding="20" embed=true alt="A Markdown table with columns k, factor, ln of one plus two to the minus k, and the ratio of that logarithm to two to the minus k, which starts at 0.81 for k equals 1 and approaches 1 as k grows"}
:::static
import afield.lang.emu.*
import java.util.Locale

val rows = (1..16).joinToString("\n") { k ->
    val factor = 1.0 + Math.scalb(1.0, -k)
    val entry = Briggs8087.tableValue(k)
    "| $k | $factor | ${"%.20f".format(Locale.ROOT, entry)} | ${(entry / Math.scalb(1.0, -k)).f6} |"
}
markdown("table", "| k | 1 + 2^-k | ln(1 + 2^-k) | ln(1 + 2^-k) / 2^-k |\n|---|---|---|---|\n" + rows)
```

### The rational step

The 8087 does not run 64 stages. It stops after about sixteen, while the remainder e is still
small, and computes ln(1 − e) with a rational function. When e is below 2^-16 a low-order
rational is already exact to the last bit. Here that is −2·atanh(z), with z = e / (2 − e) and
atanh z ≈ z(15 − 4z²) / (15 − 9z²), all in the same 64-bit fixed point. The figure takes the worst
error over 40 arguments across [0.5, 1) and plots it against the number of stages. The table sum
alone (amber) gains one bit a stage. With the correction (cyan) the error falls about seven times
as fast, and reaches the last few bits of the mantissa, near 2^-64, after about eight stages:

```diffstatic_runner {data-lang=kotlin screenshot="assets/intel_8087_logarithm/error.png" capture="box" open-outputs="true" wait="6.0" padding="20" embed=true alt="Error on a log scale from 2 to the 0 at the top to 2 to the minus 68 at the bottom against stages 1 to 24. The amber line for the table sum alone falls in a straight diagonal of one bit per stage; the cyan line with the rational correction falls steeply and flattens at the bottom near 2 to the minus 64 after about eight stages"}
:::static
import afield.lang.emu.*

lines(Briggs8087.errorCurve(maxStages = 24, samples = 40), w = 620.0, h = 320.0)

for (stages in [4, 8, 16]) {
    val raw = Briggs8087.errorUlps(0.61, stages, correct = false)
    val corrected = Briggs8087.errorUlps(0.61, stages, correct = true)
    println("ln 0.61, $stages stages: sum alone off by $raw, corrected off by $corrected units of 2^-64")
}
```

Arguments outside [0.5, 1) are split into m · 2^n first, and n · ln 2 is added at the end. The
8087 handles the exponent separately in the same way. `Briggs8087Test` checks the corrected
result against Kotlin's `ln` and against the 60-digit reference: over 200 arguments and the edge
cases (1, 2, 10^±30) the worst error is a few units of 2^-64.

### The same loop, turned sideways

Jack Volder's CORDIC (1959) uses the same shift-and-add stage to rotate a vector. Turning
(x, y) by ±atan(2^-k) is `x − d·(y >> k)`, `y + d·(x >> k)` up to a constant scale, and the
table holds atan(2^-k) instead of ln(1 + 2^-k). Each stage turns towards the target angle, so the
vector closes in on it from alternate sides. Start at length 1/K, which cancels the scale every
stage adds, and the vector finishes as (cos θ, sin θ). Drag `stage` to watch it close in:

```diffstatic_runner {data-lang=kotlin screenshot="assets/intel_8087_logarithm/rotation.png" capture="box" open-outputs="true" wait="4.0" padding="20" embed=true alt="A unit circle on a dark background with a thin grey line at the target angle of one radian and a fan of amber vectors from the centre, faint for early stages, swinging back and forth across the target, with the latest vector bright and almost on it; text gives the angle still to go and the current cosine and sine"}
:::static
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
```

The 8087's trigonometric functions are said to use CORDIC. Its logarithm does not use the
original hyperbolic CORDIC; it uses the Briggs and Meggitt method shown above.

??? aside "Briggs, Meggitt and Feynman"
    Briggs published the 1617 table *Logarithmorum chilias prima*, and the radix method behind it
    in *Arithmetica Logarithmica* (1624). J. E. Meggitt's 1962 IBM paper on pseudo-division
    generalised it, using factors 1 + 10^-n for decimal machines. The 8087 uses the binary form.
    A story told by Danny Hillis in 1989 credits Richard Feynman with inventing the method at Los
    Alamos. Shirriff argues that this is unlikely, and suggests "Briggs' algorithm" as the
    better name. This page reimplements the textbook algorithm. The text and photographs of
    Shirriff's post are CC BY-SA and none of them are copied here.

## Where to go next

* Open the [manchester_baby](agent_transcripts.md#manchester_baby) starting point for both programs
  and the Altair in one document.
* Open the [intel_8087_logarithm](agent_transcripts.md#intel_8087_logarithm) starting point for
  the 8087 staircase, error curve and rotating vector with their sliders, and Ken Shirriff's
  [8087 logarithm post](http://www.righto.com/2026/12/intel-8087-logarithm-microcode.html) for the
  microcode, the constant ROM and the die.
* [The Enigma machine](enigma.md) for a cipher machine built up the same way, from its wiring.
* [Busy Beavers](busy_beaver.md) for another very small computer, run to the end and drawn whole.
* The [University of Manchester's Baby pages](https://www.cs.manchester.ac.uk/about/history/baby/)
  for the machine's history and the reconstruction.
