# v-Means in clustering.kt

Source: Liantian Shan and Robert S. Laramee, *v-Means: A Visible and Explainable Clustering
Algorithm*, [arXiv:2612.02951](https://arxiv.org/abs/2612.02951) (arXiv licence). The paper's
ancillary Python has no licence, so `vec2VMeans` / `vec2VMeansAtlas` were written from the
paper's description; no code was copied. Public page:
`public/docs/spatial_geometry_examples.md`, "Explainable clustering: v-Means". Demo:
`dev_docs/agents/transcripts/vmeans_clustering.yaml`. Test:
`src/jvmFastTest/kotlin/afield/math/statistics/VMeansTest.kt` (`./gradlew fastTest --tests
'afield.math.statistics.VMeansTest'`).

## Interpretation choices

- Root centre is the mean, `R` the largest distance from it. Sector `k` covers angles
  `[k·2π/s, (k+1)·2π/s)` from +x; extent = farthest point's distance, 0 when empty.
- Edge `e` joins sectors `e` and `(e+1) mod s`; score `q_e = |r_e − r_{e+1}| / R`; boundary when
  `τ < q_e` (strict, as the paper). Comparing `τ` with the normalised score, rather than `τ·R`
  with the difference, makes interval endpoints exact in binary64 (the paper searches for the
  first float whose product reaches the difference).
- Fewer than two rays, or one point, or `depth > maxDepth`: a leaf. `maxDepth = 1` (paper's
  desktop default, "one child level") means the root and its children are analysed.
- Children use `max(2, s/2)` sectors around their own centroid; thresholds stay fractions of the
  root `R`.
- Interval of a trace: `[max q over non-boundary edges, min q over boundary edges)`. The atlas
  starts at τ = 0 and rebuilds at each `upper`, so consecutive intervals share endpoints and cover
  `[0, ∞)`. Adjacent intervals can have the same partition (the paper saw this too).

## Measured (seeded 5-blob mixture, 240 points, `VMeansTest.SEED = 1`)

- 213 intervals over `[0, ∞)`; 207 in `[0, 0.6]`.
- Brute force: 4 424 thresholds (4 000 uniform random plus both sides of every interval edge)
  built directly agree label-for-label with the atlas.
- 0.01 grid over `[0, 1]`: visits 34 of 213 intervals; 28 620 changing pairs; misses 2. Over
  `[0, 0.6]`: visits 30 of 207; 9 348 changing pairs; misses 2, `(22, 29)` and `(72, 192)`.
  Pair (22, 29) is apart only on `[0.0619736, 0.0620591)`.
- Over seeds 1..40 of the same generator the grid missed 0–13 pairs; four seeds missed none.
- τ = 0.25 gives 9 leaves, stable on `[0.2487, 0.4097)`.

"Changing pairs" counts every pair whose same-leaf relation is not constant over the range. From
τ = 0 almost everything starts apart, so over `[0, 1]` nearly every pair changes; the paper counts
within bands around a reference threshold, so its totals are not comparable to ours.

## Traps

- In box code, `[a, b]` as the last expression of a `flatMapIndexed` lambda is ambiguous
  (Iterable vs Sequence overload); use `listOf`.
- A blob containing the root centre is sliced by rays through it: v-Means is directional.
