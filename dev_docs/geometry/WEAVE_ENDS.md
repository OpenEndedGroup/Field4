# The ends of woven bands

How `LineArrangement.weave(gap, width)` cuts a band where it goes under another, how the result is checked, and what is still wrong.
The code is `Weaver` in `src/jvmMain/kotlin/afield/geometry/path/LineWeave.kt`. The check is `WeaveFaults` beside `LineWeaveTest`.

## The rules

1. Where there is room, the end of the lower band is the exact offset curve of the top line, `gap` away from the top band's edge.
2. Two bands that cross, and cross back with the other one on top, share the space between them when there is not enough for both. A dividing
   line runs from beside the top band at the first crossing to beside the top band at the second, and moves across mostly where the lines are
   furthest apart. Each band keeps half a gap from it, so the gap is right all the way. Both bands find the same line.
3. A band is whole at every crossing where it is on top. If the cuts at its ends would reach the middle of such a crossing, or one side of it, they stop
   short of it and the gap closes; the bands then touch or overlap. This is what happens where three or more bands nearly meet. With no gap asked for
   there is nothing to lose, so it happens sooner. A band is also whole where no other line is within a band and a gap of it.
   Otherwise, where there is no room, the gap is kept and the band underneath shrinks, to a sliver if it must.
4. Lines without a width are cut as before, by less than half of the way to the next crossing.

An end that is not a plain offset curve is found as the zero line of "how far inside is this point", on a grid along and across the band, and then smoothed.

The old rule cut each edge of the band separately and stopped both at 45% of the way to the next crossing. Where that limit applied, the two
edges ended at places that had nothing to do with the line on top. That was the step.

## The numbers

`WeaveFaults.cases` is a fixed set of 99 drawings with 1089 crossings: straight lines at ten angles, pairs of bands that cross twice, circles near
a tangent, three lines near a point, close parallels, tight bends, the six drawings of `steps.png`, 14 moments of `glass.mp4`, and 20 random tangles.

| | bad | steps | folds | lost | hidden | narrow gaps |
| --- | --- | --- | --- | --- | --- | --- |
| at first | 402 | 385 | 13 | 4 | 0 | 414 |
| rule 3 without its first half | 134 | 12 | 11 | 13 | 98 | 44 |
| now | 49 | 28 | 16 | 5 | 0 | 164 |

The KDoc of `WeaveFaults` defines each column. Narrow gaps are counted apart, since rule 3 closes gaps on purpose: 162 of the 164 are less than half of what was asked for,
where bands touch or overlap. Bad ends by kind of drawing, at first, then without the first half of rule 3, then now:

| angle | lens | tangent | three | close | bend | steps.png | glass | tangle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 2, 0, 0 | 26, 0, 0 | 20, 0, 0 | 3, 6, 0 | 4, 2, 0 | 4, 5, 4 | 156, 30, 0 | 125, 25, 0 | 62, 66, 45 |

A weave takes longer than at first: 35 to 56 ms for a drawing of `steps.png`, 28 to 30 ms for the glass, 7 to 18 ms for a tangle (thread CPU time, on a busy machine).

Steadiness, as the largest change of one band from one drawing to the next, in widths squared. Over 161 drawings in which the space between two bands grows: 0.50 at first, 0.81 now.
That is no jump: it comes at the flattest crossings, where the end of a band lengthens fast, and the steps on either side are nearly as large. Over 61 moments of
the glass film it is 0.62 at first and 0.92 now. Over a triangle of three bands that grows from nothing it is 0.20.

## What is still wrong

- Nearly parallel lines in the random tangles still leave steps (27), slivers, and 5 stretches of band missing with nothing in the way.
- With a gap closed, bands of different colours overlap where three or more nearly meet, and the order they are drawn in decides which is seen there.
- Folds are not better than at first (13, now 16). Most are a band running back against itself at a bend tighter than it is wide, which does not show in one colour.

## Traps

- A fault count that only looks at ends can be driven down by cutting bands away. `lost` and `hidden` are there to catch that; without them
  an earlier version scored 53 with long stretches of rope missing.
- Sharing a triple crossing out between the three bands, so that nothing overlaps, was tried. It makes a cluster of small lumps. Whole bands that overlap look better.
- Which side of the top line a point is on means nothing past the end of that line. Treat it as clear there.
- Follow the top line far enough and it can become the run you are cutting. A run must not keep clear of itself.
