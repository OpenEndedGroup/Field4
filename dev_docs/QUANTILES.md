# One empirical quantile

`src/jvmMain/kotlin/afield/math/statistics/quantiles.kt` is the JVM's one empirical quantile:
`sortedQuantile(size, q, method) { at(i) }`, with `DoubleArray` / `List<Double>` overloads and the
`quantile(q, method)` / `median(method)` extensions, which sort a copy. Every form returns `NaN`
for an empty sample, rejects `q` outside `0..1`, and does not filter NaN (it sorts last).

`QuantileMethod` names the five conventions the old helpers used (h = q (n − 1)):

| Method | Rule | Former users |
| --- | --- | --- |
| `LINEAR` (default) | interpolate at h; NumPy default, R type 7 | `stats.kt`, `quantilewarp.kt`, `modelling.kt`, `SearchComparison`, `FieldProbe.percentile`, `Queries.quantileOfSorted`, `ShaderFieldQuantileWarpSmokeTest`; midpoint medians in `alignment.kt`, `Runloop`, `Server` GC stats |
| `LOWER` | sample at floor(h) | `PatTranscription` (pitch range, score), `SplatTiles`, `SplatSet`, `MotionSession`, `Img.normalizedPercentile`, `ShapeAsciiGpuSmoke`, `PortableOpticalFlowSmoke` |
| `HIGHER` | sample at ceil(h); at q = 0.5 this is `sorted[n / 2]` | medians in `CudaInteropProof`, `VsyncPacingProbe`, `OidnComputeSpike` |
| `NEAREST` | sample at h rounded half up | `alife_vehicles` `DistanceLog` |
| `NEAREST_RANK` | rank ceil(q n), R type 1 | `Runloop` and `Server` p95/p99 |

## Decisions

- **Every caller kept its own convention.** Captures, smoke thresholds (optical flow p95, pitch
  range) and reported p99s depend on the selecting methods returning an observed sample, so
  moving them to `LINEAR` would change results. The selecting methods are bit-identical to the
  code they replaced.
- `LINEAR` computes `a + (b − a) t`; some old helpers computed `a (1 − t) + b t`. These agree to
  the last ulp or so; `StatsSummaryTest` (ten decimal places) still passes.
- Empty-input behaviour stays with the caller where it differed: `alignment.kt` and
  `VsyncPacingProbe` still return 0.0, `SplatTiles` 0, `MotionSession` null, `DistanceLog` throws.
  `CudaInteropProof`'s median used to throw on empty input and now returns NaN.
- **Not unified:** weighted quantiles (`distribution/Queries.weightedQuantile`,
  `HarmonicPhaseTracker.weightedMedian`), the split-conformal rank (`GpConformal`, +∞ past n),
  coordinate-wise medians (`clustering.kt`), StackSL's `blastMedian` word, `Img.median` (a
  filter), the `QuantileWarp.quantile` interface member, the GPU `FieldStats` sketch, and a
  test-local median in `LpFanMapTest`.

`QuantilesTest` keeps verbatim copies of the replaced helpers and pins each method against them
over sizes 1–1000, with and without ties.

Counts: 20 private helpers in 20 files before, one shared implementation after; the migration
removed 93 lines and added 60 at the call sites.

Demo document: `dev_docs/quantiles_demo/` (two boxes; run each).
