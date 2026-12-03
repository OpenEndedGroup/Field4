# Teaching-code catch-up, 2 December 2026

The baseline was `863485c4bd816a1ac079112f79224af3e258a70d`, the fallback specified by the routine.
It is an ancestor of the pinned local-main target `4f54357b3718f40d6b6e79abffa83b697c39202f`.
There was no newer landed review trailer. This is a bounded pass, so the next run starts at the
same checkpoint.

The inventory scanned 2,180 added or modified paths across public docs, transcripts, demos and
templates. It shortlisted 89 candidate text files and found 357 changed code occurrences with
274 distinct language-and-content hashes. Generated reference, starting-place and publication
copies were excluded as edit targets. The local review manifest records source locations,
hashes and the pending bodies in `build/teaching-code-review/scope.json`.

## Pinwheel Calculator

Reviewed eight lesson fences and the two starting-place box bodies. The multiplication example
is shared across both sources. It was the one body revised. The crank-angle slider already names
its starting accumulator and addend in the starting place. The lesson's other examples show the
digit settings, the event sequence, the carriage animation or the operands at the point of use.

- The input used to appear as a literal inside the setup. `multiplicand` now sits at the top.
- The shift-and-turn pairs used to be inside the map. `shiftAndTurns` now names the sequence and
  explains which action comes first.
- The readout used to say `79 × 123` after either operand changed. It now prints the chosen
  multiplicand and the counter's actual multiplier.
- The model and drawing names now link to the reference entries for `PinwheelCalculator`,
  `pinwheelDrawing` and `pinwheelGrid`.
- The carry, scrub, multiply and divide passages now link to the relevant methods, including
  the two calls that carry out each multiplication stage.

Field's import formatter kept the required import. Ktfmt put the map assignment on one line,
and the lesson and starting place use the same formatted body. The box-idiom check
passed for both source files. In a scratch Field workspace with JVM Playwright, the original and
revised defaults both printed `79 × 123 = 9717, counter 123` and produced byte-identical SVG output.
Changing `multiplicand` to `81L` and the first stage from three to four turns printed
`81 × 124 = 10044, counter 124`. The edited drawing showed accumulator values `000324`,
`001944` and `010044`, with `124` on the final counter. The three screenshots and the runtime
receipt are under `build/teaching-code-review/` in the topic worktree.

The runner recaptured `public/docs/assets/pinwheel_calculator/multiply.png` from the revised
fence. The inspected image had the expected three stages and matched the previous PNG byte
for byte. The generated starting-place sidecar matches the authored fence. The named publication
replay captured all three channels with no warnings. The completion harvest added the two
Pinwheel manifest entries, and the scraped completion fixture file had no changes. The source
anchor check found 19,897 links and zero broken anchors.

## Deferred review

The other 347 inventoried occurrences remain open, including the Text One template, waveform
studies, FieldCV, SolidSL, and GPU lessons and capture drivers. Their defaults, live edits and
hardware captures were outside this pass. The original handoff and notes stay open.
