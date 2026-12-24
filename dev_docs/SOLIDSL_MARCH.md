# How far a ray may step through a SolidSL field

User page: `public/docs/solid_notation.md#how-far-a-ray-may-step`. Code: `SolidSlope.kt` (the bound and the step function),
`SolidGlsl.kt` (`toGlslStep`), `study/SolidScene.kt` (the window's march, and `SolidCpuTracer.march`, which counts steps).
Tests: `SolidSLSlopeTest`, `SolidStudyTest`.

## What was wrong

Until 2026-12-24 the step scale was 1, 0.7 or 0.4, chosen by matching words in `fieldNotes()`. Two mistakes, in opposite directions:

- Booleans got 0.7 because a pointwise max was said to over-estimate distance. It does not: it takes its slope from
  one child, so it is no steeper than its steepest child. A max is not an *exact* distance outside an edge, but it reads
  less there, which is safe.
- Twists and gyroids got 0.4 however steep they were. A gyroid needs less once its scale passes 1.44, and a twist once its
  slope passes 2.5. A lopsided `Repeat` got 1, and jumps at its cell walls.

## The bounds

- Primitives 1. Booleans, smooth blends, offsets, shells, folds and scales keep their child's (a non-uniform scale multiplies by its smallest
  factor, which pays back what dividing the point costs). `Gyroid` √3·scale.
- Twist `ω` and taper `σ` per unit height, `s = 1 + σz`, profile field `f` with gradient `g` at the profile point `q`: the slope along z is
  `σ(f − g·q) + sω(g × q)`. For an exact profile, `q − f g` is the nearest outline point `c`, so the terms are `−σ g·c` and `sω g × c`,
  bounded by the outline's reach at any distance. The earlier KDoc said a twist steepens without limit away from the axis; that is
  only true when the profile has a non-uniform scale in it. `Profile.arm()` carries the bound through the profile's nodes.
- Non-uniformly scaled profile, twisted: bounded within twice the solid's radius. Beyond that the step function uses the distance to its cylinder.
- `Repeat`: keeps the child's slope when the child is its own mirror image about the cell's middle (`mirrorCentre` proves it from the tree and
  may fail to). Being inside the cell is neither needed nor enough. Otherwise the slope is a labelled guess (2.5 times the child's), and the
  step function stops short of the copies next door when the child is inside its cell.

`toStepField` uses each part's own slope: for an intersection the larger of its children's steps, for a union the smaller.
A `smoothUnion`, `smoothDifference`, `rounded` or `shelled` round a steep part falls back to one number for all of it.

## Measured, 2026-12-24

**Slopes** (`SolidSLSlopeTest`, 120,000 pairs of points each, 35 solids; for extrusions a third of the pairs lie near the walls where the rules change): none above its bound;
the steepest seen is within 5% of the bound on all but one, a twisted profile repeat at 90%. Control: a bound with 15% less climb is exceeded on
all six twists and tapers tried.

**Hits.** GPU, single precision, 640 × 480 rays, view 35°/24°. The reference is a march at a quarter of the proved scale or 0.05 that stops only
where the field is below 0. *Before* is the old shader's rule. A miss is no hit, or one more than 0.004 radii behind the reference.

| solid | old scale | steps a ray | reference hits | missed before | missed after |
| --- | --- | --- | --- | --- | --- |
| plate and boss | 0.7 | 11.88 → 8.12 | 79,990 | 0 | 0 |
| Menger 3 | 0.7 | 20.20 → 13.84 | 150,292 | 63 | 0 |
| Sierpinski 5 | 0.7 | 11.72 → 7.80 | 32,540 | 0 | 0 |
| gallery column | 0.4 | 19.14 → 9.93 | 73,876 | 21 | 0 |
| drilled block | 0.7 | 17.46 → 11.98 | 129,986 | 0 | 0 |
| gyroid ball | 0.4 | 24.55 → 10.99 | 68,019 | 63,342 | 81 |
| ribbon, 540° | 0.4 | 20.02 → 15.86 | 76,252 | 18,389 | 163 |
| assembly | 0.4 | 25.00 → 9.75 | 90,596 | 28,360 | 24 |

- Every miss *after* is a ray that used all 160 steps before it arrived. With 2,000 allowed there are none.
- The misses *before* are of three kinds. On the gyroid ball 18,600 rays ran out of steps, 30,108 went on to the background and 14,634 hit
  something further on (ribbon 7,828, 4,293 and 6,268; assembly 7,382, 7,924 and 13,054). Of 400 a solid checked along the ray, the
  median went through 0.014 to 0.025 radii of solid, against a smallest step of 0.0001. They are plain in the pictures, where the gyroid ball is in shreds and the ribbon's lower turns are torn.
- The 63 on the Menger sponge and the 21 on the gallery column ran out of steps.
- Both marches also report some hits early, because they stop within a small distance and the reference only inside: 2,035 against 2,018 on the
  plate, 3,827 against 3,572 on Sierpinski, 113 against 275 on the gyroid ball, 747 against 1,193 on the assembly.
- Second check, on the CPU in double precision against uniform samples R/4000 apart, 128 × 96 rays, 16 solids (`SolidSLSlopeTest`):
  0 passed after. The old scale passed 2,438 of 2,727 on the gyroid ball, 3,790 of 4,066 on a gyroid plate, 607 of 3,042 on the ribbon, 37 of 114 on a
  lopsided row. Up to 20 rays a solid run out of steps.
- On the CPU three solids take *more* steps now, because the old step was unsafe: the lopsided row (4.53 → 13.66), the gyroid plate
  (12.55 → 14.34) and the ribbon (14.62 → 15.88).

**GPU time.** Milliseconds for 24 marches a pixel at 2048 × 1536, median (min..max) of 7 interleaved runs, on AC power (47 to 48%, charging).
Other builds were running (load average about 20), so read the step counts first.

| solid | before | after |
| --- | --- | --- |
| plate and boss | 49.0 (48.9..51.9) | 41.6 (39.6..49.8) |
| Menger 3 | 127.8 (102.2..141.7) | 101.1 (89.6..118.8) |
| Sierpinski 5 | 65.7 (54.2..69.7) | 56.2 (47.0..85.5) |
| gallery column | 162.5 (127.7..169.0) | 108.3 (102.4..160.7) |
| drilled block | 145.9 (120.9..200.1) | 120.8 (105.0..132.3) |
| gyroid ball | 58.4 (54.2..61.5) | 33.1 (32.2..46.1) |
| ribbon | 37.6 (33.3..40.3) | 35.6 (31.9..48.9) |
| assembly | 135.4 (128.0..161.5) | 75.2 (72.8..99.8) |

Every median falls, but only the gyroid ball's and the assembly's ranges are clear of each other.

## Not done

- Steps for smooth blends of parts with different slopes. `min(a, b) − k/4` would give one.
- Over-relaxed tracing where the slope is 1.
- Ambient occlusion in the study shader reads the field itself, so on a steep field it still sees creases as more open than they are.
