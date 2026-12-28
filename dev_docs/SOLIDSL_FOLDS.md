# SolidSL folds: measurements

`Profile.Fold(child, degrees)` (`src/jvmMain/kotlin/afield/lang/solidsl/SolidExpr.kt`) reflects the
left side of a line through the origin onto the right, `p - 2 max(p·n, 0) n` with
`n = (-sin a, cos a)`, and evaluates the child once. `hexFolded()` is folds at 90°, 180°, 240°, 90°
(applied innermost-last: the child sees the point after all four), which maps the plane into the D6
wedge 60°–90°. The Koch builders are in `SolidFolds.kt`; method after Matt Keeter
(mattkeeter.com/blog/2026-11-23-snowflake) and Alexa Schor (alexaschor.com/into-the-portal).

Measured by `src/jvmTest/kotlin/afield/lang/solidsl/SolidSLFoldTest.kt` (2026-11-25):

| level | fold nodes | fold GLSL chars | naive nodes | naive GLSL chars |
| --- | --- | --- | --- | --- |
| 1 | 1 | 8,110 | 1 | 8,110 |
| 2 | 9 | 17,530 | 20 | 60,246 |
| 3 | 17 | 26,906 | 134 | 389,440 |
| 4 | 25 | 36,282 | 818 | 2,450,600 |
| 5 | 33 | 45,658 | 4,922 | not emitted |

- Fold nodes are `1 + 8(N-1)`; naive nodes satisfy `n(N) = 6 n(N-1) + 14`.
- Region equality, levels 2–4, 20,000 samples each in [-1.3, 1.3]²: 0 inside/outside disagreements,
  worst outside |fold − naive| 1.5e-15 (the union of exact fields is exact outside).
- `toGlsl2` read back by `GlslInterpreter` (SolidSLGlslTest): worst |Kotlin − GLSL| 0.0 at levels
  1–5; shaderc compiles each as a fragment shader.
- Level 4, 20,000 samples in [-1.5, 1.5]², central differences h = 1e-5: |∇d| within 1e-3 of 1 at
  99.99%, median error 4.8e-11.

Not measured: on-GPU values read back against the CPU (the agreement is via the interpreter and a
visual capture); Keeter's domain-repetition variant (Profile has no `mod`).

The heavy constant per fold level is the hexagram polygon (12 unrolled edges, ~8 kB of GLSL); the
emitter does not share it across levels because each level's copy sees different coordinates.

## 3D: Fold, Repeat, Menger, Sierpinski (2026-11-29)

`SolidExpr.Fold(child, n, offset)` is `p - 2 max(n·p - offset, 0) n`; `SolidExpr.Repeat` and
`Profile.Repeat` evaluate the child in the nearest cell, `p - s clamp(floor(p/s + 0.5), -n, n)`
(`repeatCell` in `SolidExpr.kt`, the same expression in GLSL and AD). Builders `folded`,
`octantFolded`, `tetraFolded`, `repeated`; fractals and naive twins in `SolidFolds.kt`.
Measured by `src/jvmTest/kotlin/afield/lang/solidsl/SolidSLSpaceFoldTest.kt`:

| level | Menger nodes | naive Menger | Sierpinski nodes | naive Sierpinski |
| --- | --- | --- | --- | --- |
| 1 | 7 | 7 | 18 | 61 |
| 2 | 12 | 142 | 23 | 253 |
| 3 | 17 | 3,787 | 28 | 1,021 |
| 4 | 22 | — | 33 | 4,093 |
| 5 | 27 | — | 38 | 16,381 |

- Menger `2 + 5N`, Sierpinski `13 + 5N`. GLSL statements: Menger 40/70/100/130/160 (levels 1–5),
  Sierpinski 58 + 19N.
- Region vs naive, 20,000 samples in [-1.3, 1.3]³: 0 sign disagreements; worst outside
  (folded/repeated − naive) 1.1e-16 (Menger 1–3), 1.8e-15 (Sierpinski 1–4).
- GLSL via `GlslInterpreter`: worst |Kotlin − GLSL| 0.0 for Menger 1–4 and Sierpinski 1–5,
  2.2e-16 for a profile repeat; shaderc compiles every `toRaymarchFragment()`.
- Distance bound: from 3,355 outside points (Menger 3) and 3,963 (Sierpinski 4), 60 probes each into
  the claimed-empty ball found 0 inside points (naive field as oracle); the largest `d / hit distance`
  was 0.995 and 0.996; the finite-difference slope never exceeded 1 (0.99975, 0.99995). Folds are
  1-Lipschitz, so they keep a lower bound; repeats keep it while the child is symmetric about its cell
  (`fieldNotes` flags a child that is not). stepScale is 1: `Difference` and `Intersect` are maxima of
  1-Lipschitz fields ([`SOLIDSL_MARCH.md`](SOLIDSL_MARCH.md)).
- Exact: bounded repeat lowers as the union of copies; `Fold` refuses (closable: needs a half-space
  on an arbitrary plane); unbounded repeat refuses.

Not measured: GPU single-precision values read back against the CPU. The GPU evidence is the two
native-window captures `menger_gpu.png`, `sierpinski_gpu.png` (looked at: correct shapes).
