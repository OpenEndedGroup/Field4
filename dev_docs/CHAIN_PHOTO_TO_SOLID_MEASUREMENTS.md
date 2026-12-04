# `chain.photo-to-solid` — the level-set reproducibility run, and how it was populated

**Historical evidence, superseded:** the current level-set API is sequential and the public page
now compares grid and marched volumes. The earlier parallel-path discussion below records the
original experiment; it does not describe the current page or an available `parallel` option.

Displaced from `public/docs/chain_photo_to_solid.md` by the seventeenth documentation-voice-pass
firing (2026-09-16). The page then recommended `parallel = false` and warned that the parallel
path could be *confidently* wrong rather than visibly noisy. The population and sameness criterion
for that experiment live here.

**Nothing below was asserted as a number.** In the original experiment the `parallel = true`
column varied between recaptures; the sequential column read `1/8` on every row. The former
figure and its capture behavior are not the current page's contract.

## Population

- Depth maps of one photograph (`assets/vision/fline-viewer.jpg`), at two smoothing levels.
- Five regimes, selected by `floor`. Within a regime the field, the bounds and the edge length are
  identical; only `floor` varies, which erodes the plaque so that progressively nearer parts of the
  photograph survive as islands.
- Eight runs each way — sequential and parallel — for **80 marches** in total.
- Plus a **twelve-point component scan** to locate the regimes in the first place. The regimes are
  not round numbers; they are where the component count changes.

## What counts as two answers being the same

Two marches count as the same answer only if the triangle count, the component count *and* the
volume to twelve decimal places all agree. Volume alone would hide a retriangulation, and the
component count alone would hide a shell mis-classification.

## The intermediate-floor result that is not in the page's table

At one `floor` between the tabulated regimes, the parallel path returned **one component on all
eight runs** where the sequential path returned **two**. This is the reason the page warns about
confident wrongness rather than noise: eight-for-eight agreement on a wrong count is not
distinguishable from a correct answer by repetition alone.

## Open

- **At the time, nothing guarded this.** `PhotoToSolidChain` printed the table into the figure; no test
  asserts the `1/8` shape of the `parallel = false` column, so a regression that made the
  sequential path non-deterministic would change the figure and fail nothing. The cheap guard is
  the shape, not the values: assert that the sequential column is `1/8` on every row.
- `Solid.levelSet`'s KDoc records the original 46/47/48-component observation that prompted this
  run. It has not been re-dated to this measurement.
