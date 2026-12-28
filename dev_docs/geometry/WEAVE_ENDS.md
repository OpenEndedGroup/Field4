# The ends of woven bands

How `LineArrangement.weave(gap, width)` cuts a band where it goes under another, how the result is checked, and what is still wrong.
The code is `Weaver` in `src/jvmMain/kotlin/afield/geometry/path/LineWeave.kt`. The check is `WeaveFaults` beside `LineWeaveTest`.

## The rules

1. Where there is room, the end of the lower band is the exact offset curve of the top line, `gap` away from the top band's edge.
2. Two bands that cross, and cross back with the other one on top, share the space between them when there is not enough for both. A dividing
   line runs from beside the top band at the first crossing to beside the top band at the second, and moves across mostly where the lines are
   furthest apart. Each band keeps half a gap from it, so the gap is right all the way. Both bands find the same line.
3. Where there is no such pair and still no room, the gap is kept and the band gives way: a sliver, or a crossing with
   its top line missing. A band goes into the gap only when nothing would be left of it.
4. Lines without a width are cut as before, by less than half of the way to the next crossing.

An end that is not a plain offset curve is found as the zero line of "how far inside is this point", on a grid along and across the band, and then smoothed.

The old rule cut each edge of the band separately and stopped both at 45% of the way to the next crossing. Where that limit applied, the two
edges ended at places that had nothing to do with the line on top. That was the step.

## The numbers

`WeaveFaults.cases` is a fixed set of 99 drawings with 1089 crossings: straight lines at ten angles, pairs of bands that cross twice, circles near
a tangent, three lines near a point, close parallels, tight bends, the six drawings of `steps.png`, 14 moments of `glass.mp4`, and 20 random tangles.

| | bad | steps | folds | narrow gaps | lost | hidden |
| --- | --- | --- | --- | --- | --- | --- |
| before | 816 | 385 | 13 | 414 | 4 | 0 |
| after | 80 | 12 | 11 | 44 | 13 | 98 |

The KDoc of `WeaveFaults` defines each column. `hidden` is not counted in `bad`: it is what rule 3 costs. By kind of drawing, bad before and after: angle 3 and 0,
lens 50 and 2, tangent 40 and 0, three 16 and 0, close 10 and 0, bend 9 and 7, steps.png 306 and 18, glass 255 and 10, tangle 127 and 43.

A weave takes longer: 36 to 51 ms for a drawing of `steps.png`, 26 to 33 ms for the glass, 8 to 14 ms for a tangle (thread CPU time, on a busy machine).

Over a sweep of 161 drawings in which the space between two bands grows, no band changes by more than 0.81 widths squared from one drawing to the next (0.50 before).
Over 61 moments of the glass film it is 0.60 (0.62 before).

## What is still wrong

- Nearly parallel lines in the random tangles leave steps, slivers and stretches of band that are missing with nothing in the way.
- Three lines that nearly meet in a point leave a small hole with a scrap in it (step 5 of `steps.png`, and one moment of the glass film).
  In `steps.png` these holes are easier to see than the overlapping bands the old code left there.
- With a gap of 0 a chip of background shows at such a point. The glass film uses a gap of 0 for its leading, so coloured chips show at the five inner
  crossings at about 2 s and from 8 to 10 s.
- Letting a short run show wherever it goes over something, at the price of the gap, was tried: hidden 98 to 65, bad 80 to 97, and no better to look at.
- Folds at bends tighter than the band are much as they were (13 and 11). Most are a band running back against itself, which does not show in one colour.

## Traps

- A fault count that only looks at ends can be driven down by cutting bands away. `lost` and `hidden` are there to catch that; without them
  an earlier version scored 53 with long stretches of rope missing.
- Which side of the top line a point is on means nothing past the end of that line. Treat it as clear there.
- Follow the top line far enough and it can become the run you are cutting. A run must not keep clear of itself.
