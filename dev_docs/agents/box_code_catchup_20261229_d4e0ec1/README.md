# Teaching code, 29 December 2026

The ledger starts at `863485c4bd816a1ac079112f79224af3e258a70d`. I froze local main at
`d4e0ec1f2963b5244f4cd83374cf9af5ed2b06de`. The inventory had 32 covered files, three revisits, 456 unreviewed,
124 prose-only and one deletion. This batch takes the three revisits together. The new
shader walkthrough and the tour share the same live document. The baseline stays put
for the 456 unreviewed files, starting with the demo instructions in `alife_walls`.

## What changed and how I checked it

- **Discrete energy.** The three changed declarations infer the types of the model,
  board function and clock from their initializers. The child boxes used all three.
  I kept the explicit buffer and upload types. With the original clues, the top left
  5 is white. Changing the first digit of `clues` from 5 to 0 makes it blue, a value
  the solver found. Both boards reached energy 0. At 40 steps both runs reported
  identical GPU and CPU assignments with maximum belief difference 1.0430813e-7.
  The first rerun picked up old output in the wait command. I used a fresh document
  with the edited transcript to check the second result.
- **Field probes.** The two stone captures, five excerpts and one sum capture all
  draw on `shader_line_counts.yaml`. I linked the setup function, class and four
  methods to the graphics reference. The compute shader and Kotlin loop both gave
  4,521,797 halvings and 2,241,899 triplings, matching `assets/field_probes/line-sum.png`.
  One group of 64 inputs gave 1,159 and 537. The input must be a multiple of 64
  because the dispatch divides by the local size. I kept the lesson's dispatch and
  arithmetic intact. The live highlight traced the edges shown in `line-pixels.png`.
  The editor heat overlay itself remains for the transcript review.
- **Fun features.** The new inferred root property published the timeline box.
  A separate reader saw its width change from 40 to 52 after rerunning the slider.
  The tour's stone edit from 0.8 to 0.2 increased the count at `return GAVE_UP`
  from 17,019 to about 1.88 million out of 2,073,600 pixels. The scene moves, so
  counts vary by frame. I used the module's Reload Shader action after a direct
  launch of the fragment property tried to parse GLSL as Kotlin.

Local receipts under `build/teaching/` in the review checkout include `shader.json`,
`default.png`, `edited.png`, `reload2.json`, `ring.png`, `ring-edited.png`,
`sudoku.json`, `edited-sudoku.json`, `board.png` and `board-final.png`.
Two scratch connections closed with code 1006 on 9478. The successful repeat
used 9479 with Playwright. All edits to running examples were confined to scratch
documents. The only authored change is to links around existing fences, so the
published figures and the transcript sources keep their original bytes. The
collection-literal check passed and a fresh completion scrape matched byte for byte.
