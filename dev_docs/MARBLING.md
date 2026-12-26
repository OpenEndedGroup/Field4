# Marbling (`afield.geometry.marbling`)

The user page is [`marbling.md`](../public/docs/marbling.md). This note is for whoever changes the code.

- **The tracer is general.** `trace` lives in `geometry/path/PlaneMap.kt` and serves every plane map; what it does at breaks and
  how it is tested is in [`PLANE_MAPS.md`](PLANE_MAPS.md). A `MarblingMap` is a `PlaneMap` that preserves area.
- **Refinement never works from an already-sampled curve.** `trace` evaluates the whole list of maps on the
  original circle or segment for every new point. Resampling after each stroke would put new points on chords,
  not on the curve, and nested rings would start to cross.
- **Tangents are pushed with positions** (`MapPoint.dx/dy`), so a piece is a Hermite cubic and needs few points.
  A new map must transform both; `MarblingTest.pushedTangentsAreTheRealDerivative` checks it against finite
  differences and `everyMapPreservesArea` takes the determinant from the same tangents.
- **`MapPoint.detail(amount, scale)` stops refinement stepping over a tine.** The error is tested only at the
  middle of a piece, and a comb is periodic, so a long piece could land on matching points of two teeth and look
  straight. Each map reports how fast the curve is crossing its own local feature size. `scale` has to vary by no
  more than about the distance moved (`sqrt(d² + w²)` does), or the guard is not safe.
- **The mid-point error is doubled** before it is compared with `tolerance`. Undoubled, the worst true
  error over a circle through four maps was about 3 times the tolerance.
- **`trimmed` projects outside pieces onto the rectangle.** Moving outside points to the nearest edge is a
  deformation that never enters the sheet, so the fill inside is unchanged. It is not a boolean and needs none.
- **The comb is a sum of Lorentzians**, not the paper's `αλ/(d + λ)`, because the infinite sum has a closed form
  that is smooth between tines, and because it is scaled so that ink midway between tines does not move.
- **Browsers draw very thin slivers with few coverage samples**, so a fine nonpareil as SVG speckles slightly at
  1×. `raster(samples = 3)` averages properly; the page uses it for the shawl and the bouquet.
- **`outlines()` hides only behind `InkShape`s.** Drops push each other aside, so they cover nothing. Each earlier outline is cut where a later
  shape's flattened edge crosses it and the pieces inside are dropped; the rest stay cubics.

## A bath driven by recorded motion

[`chain_danced_marbling.md`](../public/docs/chain_danced_marbling.md) drives a bath from a mocap take. What it taught:

- **An exact raster of a long bath is slow.** `raster` runs every step backwards for every pixel. Ten seconds of
  dance is several hundred `Stylus` steps, and one 900 px frame took about 10 s on a host at load 30–50. Most of
  that is the `exp`/`sin`/`cos` in `Stylus` and `Swirl`.
- **Film from a picture of the bath.** `raster(across, photo)` starts a bath from an image, so keep an 1800 px picture
  for each whole second and raster only the steps after it. A frame then took about 0.5 s on the same loaded host, and
  a 12 s film took about 11 minutes instead of 48. Each hand-over resamples the image once, so the ink blurs slightly
  each second. Use the exact raster for a still. Key pictures at the output's own size blur visibly; twice the size does not.
- **Inside `marbling { }`, `steps` is the bath's own list.** A script variable called `steps` is hidden there, and
  the error points somewhere else. Name yours differently.
- **`footfalls` is measured in body heights**, so one set of thresholds covers takes in any unit
  (`MotionFootfallsTest.unitsDoNotMatter`). A foot is allowed to be twice as high and twice as fast before it counts as
  leaving, or a trembling foot would land several times. It assumes one flat floor, which it takes from the
  5th percentile of the foot heights: a dance on stairs or a trampoline would lose its higher landings.
- **Level lines make the hands legible.** Without them a stroke through clear water shows nothing.
