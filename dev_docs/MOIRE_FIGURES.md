# The figures of "When patterns meet"

Page: `public/docs/explainer_moire.md`. Boxes and talk: `dev_docs/agents/transcripts/explainer_moire.yaml`. Library:
`src/jvmMain/kotlin/afield/geometry/path/BarrierGrid.kt` (`stripes`, `barrierGrid`) and `drawToSVGPage` in `someSkiko.kt`. Tests:
`BarrierGridTest` (`jvmFastTest`).

## Bands that belong to the screen

A display's pixels are a third sheet. A grating close to one or two pixels a line makes bands with them that no sheet has, and any
resizing of a capture adds a fourth. What keeps the figures honest:

- Lines and gaps are 4.5 to 5 units wide in the grating figures, so at one pixel to the unit an edge is antialiased and the average over a line is right.
- `moire_camera` and `moire_halftone` are images. The first draws each sensor as a block of 2 × 2 pixels. Look at both at their own size: a browser
  zoom of 90% puts its own bands on the halftone.
- To check a grating, take one sheet alone and average the picture over exactly one line spacing. It must come out flat.

Measured on 2026-12-27 from Field's own pictures of the boxes, at two pixels to the unit:

| Figure | Setting | Predicted | Measured |
| --- | --- | --- | --- |
| `moire_sheets`, one sheet | averaged over one line | flat | 134.5 to 134.5 of 255 |
| the slide of one sheet, as captured and at 960 px | averaged over one line | flat | 131 to 138 of 255 |
| `moire_sheets` | turned by 5° | 114.6 between bands | 114.8 |
| `moire_sheets` | turned by 8° | 71.7 | 71.8 |
| `moire_push` | nothing pushed | 210 | 210.25 |
| `moire_push` | pushed by 5 | bands move 105 | 105.0 |

The slide is resized to fit its window, so a line is 21.6 pixels there, not a whole number, and its edges are shaded unevenly: a ripple of 7 where the real bands
go from 30 to 135. It cannot be seen.

The formula is `p / (2 sin(θ/2))` for two sheets of spacing `p` turned by `θ`. At 3° the sheet holds one and a half bands, too few to measure: the same
script says 196 to 201 where 191 is expected.

## On a projector

A projector is a grid too, and it usually resizes what it is given. Before a class, clear **top sheet** in `moire_sheets` and look at the wall. If one sheet alone
shows bands, set the computer's display to the projector's own resolution, turn off keystone correction, and make the window larger. If they stay, say so: it is the
subject of the talk. The talk's notes repeat this on the first two steps.

## The barrier grid

With `n` drawings and strips `s` wide, the striped sheet has slits `s` wide every `n · s`. A slit wider than `s` shows part of a neighbour, and `1/n` of the
light gets through, which is why the walk is pale on dark. Five drawings at 0.6 mm is a compromise between smooth and bright. `BarrierGridTest` checks that each drawing comes back
whole where the slits are and that nothing of the other four shows.

Ghosting, measured in Field's own picture of `moire_walk`'s two grids at 6 pixels to the millimetre, against each drawing alone under the same slits (2026-12-27).
"Ghost" is the share of the visible ink more than a pixel from the drawing that should be there:

| | Slits on the strips | Slits half way to the next strips |
| --- | --- | --- |
| Person, five drawings | 0.00% each | 24% to 39% |
| Machine, five drawings | 0.00% each | 32% to 39% |

Half way, two drawings show at once by construction. A slit narrower than a strip shortens that time and loses light in proportion.

On paper what matters is that both sheets are printed at the same scale. If one is "fitted to page" at 97% and the other is not, the stripes and the strips get
out of step by a whole drawing every 20 mm or so, and all five show at once. Both at 97% only makes the figure smaller. Printing both at 100% is the easy way to be sure.

## Films

Moving stripes are about the hardest thing to compress: every edge moves in every frame. The page's budget is 4 MiB a film and box films are always written at the
recorder's own quality (`video-crf` reaches native-window films only). So the patterns slide apart and then rest, the fish are filmed at 8 frames a second, and the halftone, where
every dot moves, is a still: as a film it was 25 MB. The hill's straight sheet moves a line every two seconds; at one every four, the
recorder refused the film as nearly a still.

## The dancer in two sheets

Page: `public/docs/chain_paper_dancer.md`. Boxes: `dev_docs/agents/transcripts/paper_dancer.yaml`. Library: `loops` and `closed` in
`src/jvmMain/kotlin/afield/animation/mocap/MotionLoops.kt`, tested by `MotionLoopsTest`.

- **Ink in the colour of the bars.** `1/n` of the light gets through either way. A pale figure on dark is seen as `1/n` of itself. A dark figure on
  bright paper is joined up by the dark bars, so its outline is broken only where the slits show paper. A third choice, white bars and dark ink on white paper, is as
  thin as the first.
- **Rest on each drawing.** Half way between two drawings a slit shows half of each. Left to itself the sheet stands still for 70% of the time and crosses in the other 30%.
- **Straight limbs are cheap only with few stations.** A first body of 23 limbs, with `sweptCircleStroke` at its default 24 samples a segment, gave a page of 27,000 nodes that took 7.8 s to cut. Two
  samples describe a straight tapered limb just as well: the ten strokes on the page make 4,300 nodes in 0.1 s (six drawings, measured 2026-12-28).
- **The best loops** at 30 poses a second, 0.8 to 3 s long: 05_07 poses 146 to 188 (gap 0.11 of the dancer's height, motion 0.29), 05_14 62 to 141 (0.12, 0.20), 05_02 121 to 197
  (0.11, 0.20), 05_18 312 to 388 (0.15, 0.30). 05_09 has none under 0.24.
- **The printed files.** In `dancer.svg`, 200 × 180 mm, all 826 pieces lie inside their own 0.5 mm strip. In `dancer-stripes.svg` every slit is 0.5 mm wide, every 3 mm, and lies over the
  first drawing's strips. Laid over each other as pictures and moved 0.5 mm at a time, the two files show the six drawings in turn. Nobody has printed them yet.
