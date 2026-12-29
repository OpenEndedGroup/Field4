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
- Nothing runs when neither the scene nor a setting has changed.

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

## Cost

`LitDrawingSmoke --time`, one sweep without bounces, median of five; the CPU column is clearing and drawing the
smoke's scene. An M1 Max laptop with a load average near 100 and other programs using the GPU, KosmicKrisp driver.
A bounce is another whole sweep.

| cells | K | columns a dispatch | GPU ms (five runs) | CPU ms |
| --- | --- | --- | --- | --- |
| 512 × 512 | 8 | 16 | 3.4 (3.2 to 3.6) | 1.2 |
| 900 × 600 | 8 | 16 | 6.9 (6.1 to 7.2) | 1.5 |
| 1024 × 1024 | 8 | 16 | 14.1 (2.1 to 15.0) | 4.0 |
| 1920 × 1080 | 8 | 16 | 24.9 (23.0 to 28.5) | 5.5 |
| 900 × 600 | 3 | 16 | 2.2 | 1.9 |
| 900 × 600 | 16 | 16 | 30.7 (29.1 to 32.4) | 1.4 |
| 900 × 600 | 8 | 1 | 20.7 (19.3 to 22.4) | |
| 900 × 600 | 8 | 4 | 9.1 (7.3 to 9.1) | |
| 900 × 600 | 8 | 8 | 8.1 (7.8 to 8.5) | |
| 900 × 600 | 8 | 32 | 10.1 (9.6 to 11.8) | |

So one dispatch per column, the obvious way to write it, is three times slower than 16 columns to a
dispatch. K = 16 costs 4.5 times K = 8 rather than twice; why was not looked into. An
earlier run the same day read within about 30% of these, except 1920 × 1080 (17.5).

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

## Measure it again

```
./gradlew jvmTest --tests afield.graphics.lighting.DrawnLightTest
uv run --project . --group backdoor python tools/field_backdoor.py --json --port <port> \
  --command 'run-jvm-main afield.examples.four.LitDrawingSmoke --arg=--time'
```

The first prints the whole error table into its XML report; the second compares the shader with the CPU sweep
and, with `--time`, prints milliseconds a sweep instead of running under validation.
