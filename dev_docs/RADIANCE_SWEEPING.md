# Radiance Sweeping: lighting a flat drawing

`LitDrawing` (GPU) and `sweepLight` (CPU) in `src/jvmMain/kotlin/afield/graphics/lighting/`. The page is
`public/docs/drawn_light.md`; the demo is `dev_docs/agents/transcripts/light_a_drawing.yaml`. The method is
Jason McGhee's, <https://jason.today/radiance-sweeping-post>, built from the description; the post states no
licence, so no code was taken from it. This note is for whoever changes the sweep: what was measured, how to
measure it again, and what went wrong on the way.

## The shape of it

- The circle is 8 bins of 45°, each cut into K directions (`directionsPerBin`, 8). Two bins share a pass.
- Along a pass, a direction's light at a cell is `mix(previous[row], previous[row ∓ 1], slope)`, then
  `out = in · T + S · (1 − T)`, with T raised to the length of the step for that slope.
- The GPU takes `SWEEP_BLOCK` = 16 columns to a dispatch. A workgroup is 64 rows of one bin; light moves at most
  one row to a column, so 16 of them are a halo and 48 are finished. The halo is recomputed by the neighbour,
  which is the price of one barrier per 16 columns instead of one per column.
- The blur between directions runs once per block, not per column, and its strength is scaled by the longer
  side, so `softness` means the same at any resolution.
- `publish()` compares the packed scene with the last one it sent, so drawing the same thing every frame costs the
  drawing and the comparison but no sweep. A new setting, or a new drawing, is swept once a frame for `frames` frames.
- `SweepDirections(K, refinement, frame, frames)` cuts the bin into `K * frames` parts and takes every `frames`-th one.
  The even parts go first, so frames next to each other in time are not next to each other in angle. The shader is the
  same for every frame; only the table of slopes it is pointed at differs.
- The gather keeps the last `frames` totals, and the same for `at()`, and writes their average. The first frame, a
  changed `frames` and a `snapshot()` do all the sweeps at once.

## Accuracy

`DrawnLightTest` compares the sweep with `referenceLight` (4096 rays a cell, walked cell by cell, no
interpolation) on one room with two lamps, walls and a filter, at every (size / 32)th cell. rms error over the
mean light, refinement 0.5:

| cells a side | K = 3, softness 0 | K = 3, softness 2 | K = 8, softness 0 | K = 8, softness 2 | K = 16, softness 0 |
| --- | --- | --- | --- | --- | --- |
| 128 | 12.5% | 6.1% | 3.7% | 3.7% | 3.8% |
| 256 | 16.9% | 7.3% | 3.0% | 2.7% | 2.5% |
| 512 | 20.5% | 8.7% | 3.9% | 2.4% | 2.0% |

The worst cell stays between 24% and 39% of the mean for K = 8 and 16 at every size, so more directions do not fix it.
Which cells those are was not looked into.

**Refinement matters on the diagonal and nearly nowhere else.** Over the whole room it changes the K = 8 error
little. Across a beam that leaves a gap at 45° (241 points across it, 400 × 400 cells, 8192 rays; the scene is
the last figure of the page) the rms error over the brightest point, softness 1, is:

| K | evenly spaced | 0.5 | 1 |
| --- | --- | --- | --- |
| 3 | 42% | 31% | 29% |
| 4 | 32% | 21% | 18% |
| 8 | 9.3% | 5.5% | 5.6% |

The reason is that the blur stops at 45°: the bin on the other side belongs to another pass.

A penumbra with its edges found by a ruler (a strip lamp and one wall edge) comes out within 2.5% rms of the
full light. The same check with the two interpolation weights swapped reads 15.9%, and the test asserts that
it fails its threshold.

## Averaging frames

`averagedFramesHaveFewerStreaks` lights a 300 × 200 drawing (one lamp, four short walls) and prints the rms difference,
in 8-bit levels as shown, from 128 directions to the bin. "Moving" is a lamp going two cells a frame.
Refinement is 0.5 for a single frame and 0 for the averages.

| K | frames | softness | still | moving |
| --- | --- | --- | --- | --- |
| 8 | 1 | 0 | 8.3 | 7.7 |
| 8 | 1 | 2 | 14.4 | 13.4 |
| 8 | 2 | 0 | 1.7 | 2.2 |
| 8 | 4 | 0 | 0.49 | 3.6 |
| 8 | 4 | 0.5 | 1.9 | 4.0 |
| 8 | 8 | 0 | 0.10 | 7.3 |
| 4 | 4 | 0 | 1.7 | 5.1 |
| 3 | 4 | 0 | 2.6 | 6.2 |

- Four frames is the default because eight trails too far behind a moving lamp and two leaves streaks at K = 3.
- `softness` is 0 by default in `LitDrawing` because, once frames are averaged, blur adds more error than it hides. `sweepLight`, which
  lights one picture and averages nothing unless asked, keeps 2.
- `refinement` is 0 by default in `LitDrawing`. It packs directions to the diagonal because the blur stops there; without the
  blur it only thins them out along the axes, where faint streaks showed in the first film. In a NumPy copy of the sweep
  (900 × 600, one small lamp, 8 directions over 4 frames; run once by hand, no committed reproducer) the rms within 6° of
  an axis was 1.8 levels at refinement 0 and 3.4 at 0.5; within 6° of a diagonal, 1.9 and 0.6; everywhere, 0.95 and 1.26.
- A plain average of exactly `frames` sweeps, and not a running blend of old and new, is what lets a still picture hold still:
  every set of directions is in it once. A blend weights the newest most, and flickers as the sets take turns.

## Cost

`LitDrawingSmoke --time`, one sweep without bounces, median of five; the CPU column is clearing and drawing the
smoke's scene. An M1 Max laptop on battery, load average 18, KosmicKrisp driver.
A bounce is another whole sweep.

| cells | K | columns a dispatch | GPU ms (five runs) | CPU ms |
| --- | --- | --- | --- | --- |
| 512 × 512 | 8 | 16 | 3.4 (3.4 to 3.4) | 1.9 |
| 900 × 600 | 8 | 16 | 7.9 (7.2 to 8.0) | 1.5 |
| 1024 × 1024 | 8 | 16 | 15.3 (14.7 to 15.5) | 3.9 |
| 1920 × 1080 | 8 | 16 | 28.8 (26.9 to 30.7) | 5.4 |
| 900 × 600 | 3 | 16 | 2.5 (2.4 to 2.7) | 1.6 |
| 900 × 600 | 16 | 16 | 32.6 (32.3 to 32.8) | 1.7 |
| 900 × 600 | 8 | 1 | 20.7 (19.8 to 21.0) | |
| 900 × 600 | 8 | 4 | 9.7 (9.3 to 9.9) | |
| 900 × 600 | 8 | 8 | 8.2 (8.1 to 8.4) | |
| 900 × 600 | 8 | 32 | 10.8 (10.8 to 11.8) | |

Averaging four frames cost nothing that could be measured: the same table taken with it on (load average 27, on mains power) read
7.1 ms for 900 × 600 at K = 8, 2.4 at K = 3 and 25.8 for 1920 × 1080.

So one dispatch per column, the obvious way to write it, is 2.6 times slower than 16 columns to a
dispatch. K = 16 costs four times K = 8 rather than twice; why was not looked into. A run two hours
earlier, with a load average near 100, agreed within about 15% on every row. The house demo, with 34 insects and no
bounce, drew and lit 108 frames a second (300 frames), 4 ms of each on the CPU; under heavy load it fell to about 25.

## Traps

- **GPU timestamps read zero** around these dispatches on KosmicKrisp. The smoke times a sweep by running it k and 2k
  times a frame and taking the difference (`LitDrawing.repeats`).
- **`toward` needs its own channel.** Built from the eight bins alone it snapped to their middles, up to 22° off a
  small lamp. Each bin now also carries the way its light travels (`flows`), and the
  worst of 48 places round a lamp is 0.6° off.
- **`vec3` arrays through a scalar buffer reference** failed spirv-val (stride 12), so the lines between
  dispatches are plain floats.
- **Packing the whole grid each frame** cost more than the sweep (61 to 400 ms a draw on a loaded machine). `LightScene`
  now tracks the cells that were drawn on and repacks only those.
- **`LightScene` members win inside `draw { }`.** A box variable called `lamp`, `wall`, `paper` or `view` is
  hidden there by the member of the same name. Field warns about the function case; `paper` fails to compile.
- **A room with closed, glowing walls fills with their glow**, to about the brightness of the walls themselves.
  Keep `glow` under 0.1 and the paper darker than the walls.

- **Controls that share a channel replace each other** unless they are in one `controlGroup`. The demo's sliders
  showed only the last one until they were.

- **The film's codec draws a grid of 16.** H.264 works in blocks of 16 pixels, and a 900-pixel film of a 900-cell
  drawing puts them 16 cells apart, which is also `SWEEP_BLOCK`. In the house film at crf 26 the small steps between
  neighbouring pixels were 1.6 to 1.8 times larger at every 16th; at every 15th or 17th, no more than 1.07. The sweep
  is not the cause (conjecture, 2026-12-30; measured once by hand, no committed reproducer): the GPU's own light read
  back has no such grid, and in a NumPy copy of the sweep with one lamp, blurring every column instead of every 16
  changed no pixel by more than one 8-bit level.
  Filming at 1200 pixels and crf 20 moves the blocks to 12 cells and smooths what is inside them. It does not remove
  the steps at their edges, which stay about a fifth of an 8-bit level larger than the rest.
- **A box beneath `LitDrawing` inherits its scene's settings** from whichever box ran last, `ambient` among them.
  `draw { }` clears the shapes only.

## Measure it again

```
./gradlew jvmTest --tests afield.graphics.lighting.DrawnLightTest
uv run --project . --group backdoor python tools/field_backdoor.py --json --port <port> \
  --command 'run-jvm-main afield.examples.four.LitDrawingSmoke --arg=--time --timeout 200'
```

The first prints the whole error table into its XML report; the second compares the shader with the CPU sweep
and, with `--time`, prints milliseconds a sweep instead of running under validation.
