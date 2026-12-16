# Paper surfaces (`afield.geometry.paper`)

Strips of sheet material stretched between two rails, unfolded exactly to flat cutting patterns.
User page: `public/docs/paper_surfaces.md`. Demo: `dev_docs/agents/transcripts/paper_surfaces.yaml`.
Inspired by Commonplace Technologies' paper-surfaces kernel (Apache-2.0); no code taken from it.

## Model

- `PaperStrip(a, b, steps)`: two point rails and a monotone walk along them. Every panel is a
  triangle (two corners on one rail, one on the other), so every strip is piecewise flat and
  unfolds isometrically. `unfold()` places each new corner from the shared ruling by its two 3D
  distances, on the side that keeps the panel's winding positive, so the pattern never mirrors.
- `PaperStrip.between` picks `steps` by dynamic programming over (i, j, last step), minimising
  Σ fold² × ruling length plus 1e-3 × ruling length (tie-break) — Rose et al., SGP 2007.
- `foldAngle(r)` is signed (mountain/valley); `surfaceLines` / `patternLines` tint panels by the
  larger neighbouring crease; `toSvg` writes outline (red, cut) and rulings (blue, score; dashed
  for the other fold direction).

## Verified

`src/jvmFastTest/kotlin/afield/geometry/paper/PaperStripTest.kt` (`./gradlew fastTest --tests
'afield.geometry.paper.*'`): every edge length and the area are preserved; a cylinder unfolds to
its rectangle (polygon perimeter × height, within 0.2 % of r·θ); a cone frustum unfolds to an
annular sector about one apex with angle θ·r0/l0; the chosen rulings bend far less than a fan.

## Known limits / next steps

- Squared fold energy prefers spreading a bend over more rulings, so on a sampled cone it zig-zags
  between generators instead of choosing the straight generators; harmless for cutting, but a
  term rewarding planar ruling quads would pick the generators.
- Rails are sampled uniformly by `FLine.samplePoints`, not by arc length.
- One strip, two rails. Multi-strip assemblies with matched edge labels, glue tabs, DXF export,
  curved folds and tangent developables are not built.
