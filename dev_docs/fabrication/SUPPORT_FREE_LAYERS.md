# Support-free layer trimming: method, numbers, traps

Code: `src/jvmMain/kotlin/afield/geometry/solid/manifold/SupportFree.kt`
(`Solid.supportFreeLayers`, `SupportFreeLayers.toolpath`, `overhangOf`). User page:
`public/docs/manifold.md#printing-without-supports`. Method after Zhi & Akbarzadeh,
arXiv:2611.00371 (CC BY-NC-SA; no figures reused).

## Method
- Slice at layer midpoints. Layer 0 is kept whole. Layer i = `slice(z_i) and offset(trimmed_{i-1}, d - 3*tol)`,
  optional opening by `minFeature` (clipped back to the raw trim so it only removes), then `simplified(tol)`.
- Overhang is *measured* after the fact: max over the layer boundary (edges sampled at
  `max(d, h)/8`) of the distance to the trimmed region below (0 inside, POSITIVE fill rule).
  Grid-bucketed edges; ring search stops once best <= r * cell.
- Toolpath: nearest-first loops, each started at the vertex nearest the current position;
  `spiral = true` ramps z by arc length over single-loop layers.

## Numbers (2026-12-08)
- Gyroid sheet (period 12, |g|<0.3, 24x24x15.4 mm, edge 0.4), h=0.5, 30 deg (d=0.289):
  untrimmed worst 4.772 mm, 29/30 layers over the limit; trimmed worst 0.277 mm, 0/30 over; 57.7% area kept.
  At 45 deg: trimmed worst 0.478 of 0.5, 89.4% kept.
- Twisted star vase (16 mm, scaleTop 2.2, twist 90), h=0.4, 30 deg (d=0.231): 40 single-loop layers,
  worst 0.834 -> 0.222 mm, spiral path with 39 between-loop moves, longest 0.611 mm.
- `SupportFreeTest`: cone shell (60 deg flare), T cantilever (45 deg ramp reach), gyroid sheet;
  all layers <= limit + 1e-6, consistently wound, untrimmed > 2x limit (non-vacuous).

## Traps
- Without the per-layer simplify, round-join vertices compound: gyroid layer vertices went
  1,400 -> 52,000 in six layers; the first test run sat 13 minutes inside Clipper offset.
- Untrimmed spikes (~4.8 mm on the gyroid) are new sheet pieces starting mid-air at tunnel bottoms.
- Thin-walled shells flaring faster than the limit lose almost everything (cone shell keeps 3%):
  trimming a region is not the paper's curve-level shell treatment; a mid-surface curve mode is future work.
