# The Manchester Baby

The Manchester Baby, properly the Small-Scale Experimental Machine, ran the first stored program
on 21 June 1948. It had 32 words of 32 bits, held as dots on a Williams-tube CRT, one
accumulator, and seven instructions. It is small enough that you can see the whole of its memory
at once, which makes it a good machine to watch from a box.

`afield.lang.emu` has the Baby as a Field-native core: [`Ssem.assemble`](reference/index.md) turns
a string of assembly into a store, `SsemMachine` steps or runs it, and `crt()` draws the store as
FLines the way the CRT showed it.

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

The core covers every documented 8080 instruction except `DAA`, and does not keep the auxiliary
carry flag; `writes` records every memory write the way the Baby's does. `input` holds characters
for the program to read with `IN 1`.

??? aside "Why not emuStudio"
    This page came from a plan to host [emuStudio](https://www.emustudio.net/) 0.50 (GPL-3.0) in
    process. Only its plugin API, `net.emustudio:emulib`, is on Maven Central; the CPU, memory and
    assembler plugins ship inside the release zip and are wired together by emuStudio's own
    application context, so hosting them would mean vendoring unpinned jars. The Baby's
    instruction set is small enough to write from the 1948 description instead, and the 8080 from
    Intel's; no emuStudio code is copied here. A ZX Spectrum and its AY chip are still open.

## Where to go next

* Open the [manchester_baby](agent_transcripts.md#manchester_baby) starting point for both programs
  and the Altair in one document.
* [How the 8087 takes a logarithm](intel_8087_logarithm.md) for the shift-and-add arithmetic
  inside Intel's floating-point coprocessor, rebuilt bit for bit.
* [Busy Beavers](busy_beaver.md) for another very small computer, run to the end and drawn whole.
* The [University of Manchester's Baby pages](https://www.cs.manchester.ac.uk/about/history/baby/)
  for the machine's history and the reconstruction.
