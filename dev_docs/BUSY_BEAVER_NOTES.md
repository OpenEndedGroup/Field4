# Busy beaver machines: implementation notes

Code: `src/jvmMain/kotlin/afield/simulation/machines/turing.kt`; tests:
`src/jvmFastTest/kotlin/afield/simulation/machines/TuringMachineTest.kt`; page
`public/docs/busy_beaver.md`; starting point `dev_docs/agents/transcripts/busy_beaver.yaml`.

## Measurements (2026-12-08, Apple silicon, fastTest JVM)

| run | result | cost |
| --- | --- | --- |
| BB(5) direct (`runTuring`) | 47,176,870 steps, 4098 ones | 0.31 s |
| BB(5) macro, block 1 | same | 73,460 moves |
| BB(5) macro, block 2 | same | 48,183 moves |
| BB(5) macro, block 3 | same | 26,528 moves, ~2 ms |
| `spaceTimeHistory` BB(5), 50 rows | full run twice + per-row tape scan | 0.59 s |

Tape span of the BB(5) run is about 12,000 cells (reported by the page's box).

## How the macro run works

Tape = two stacks of `(block, count)` runs either side of the head plus a facing direction.
A block transition `(state, block, entered-from-left)` is simulated on the base machine
until the head leaves the block, cached. If it leaves forward in the same state, the whole run
ahead is rewritten at once (`steps += perBlock * count`). This is the plain Marxen–Buntrock
block macro machine without proof-system rules, so it accelerates sweeps but not the
Collatz-like counter structure; it is enough to reach BB(5)'s halt in milliseconds.

## Traps

- A run of blank blocks beyond the written tape is treated as count 1, so a machine marching
  into blank tape forever never "crosses" it; the `maxSteps` bound stops it.
- A loop confined to one block sets `loopsInBlock` (bound `states * k * 2^k`).
- The docs captures print to the editor, not the output panel, so the counts in the prose
  are asserted by the test, not visible in the PNGs.
