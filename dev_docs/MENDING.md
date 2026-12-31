# Reed–Solomon, QR codes and "Pictures that mend themselves"

Page: `public/docs/explainer_mending.md`. Boxes and talk: `dev_docs/agents/transcripts/explainer_mending.yaml`. Library:
`GaloisField`, `ReedSolomon` (with `Interleaved`) and `QrCode` in `src/jvmMain/kotlin/afield/math/coding/`. Tests: `ReedSolomonTest`,
`QrCodeTest` (`src/jvmFastTest`). `Box.lines(under = Img)` puts a picture under a drawing that still takes `onDrag`; it is tested in `LinesHandlesTest`.

## What the coder promises

- `GF256` is polynomial 0x11D with generator 2, the one QR codes use. `GF16` is 0x13. Sixteen polynomials make 2 a generator of the 256.
- `ReedSolomon(spares)` mends when 2 × mistakes + holes ≤ spares, and returns `null` otherwise. The decoder is syndromes, Berlekamp–Massey started from
  the holes, a search for the roots, and Forney's formula.
- **It can be fooled past the limit** when nobody says where the damage is. Words of 255 bytes with one mistake too many, 5,000 each, that came
  back "mended" into a different message:

| spares | fooled, of 5,000 |
| --- | --- |
| 2 | 4,956 |
| 4 | 2,422 |
| 6 | 746 |
| 8 | 177 |
| 32 | 0 |

- `Interleaved` deals a long message out to many words. Mending 734,400 bytes (2,880 words of 255) with a fifth of them gone took 57 to 100 ms on a MacBook Pro
  while other builds ran (load about 27).

Those numbers were measured in a box on 2026-12-31. The tests hold the promises, not the timings.

## The picture's tiles

17 columns by 15 rows of 40 × 24 pixels: twelve columns of photograph and five of spares. A tile holds one byte of each of the 2,880 words.
So a whole lost tile costs every word one byte, and tiles make a cliff at 75: all of it mends, or none. A pen stroke does not: thin stripes one
tile apart hit the same words again and again. A solid block over 29.4% of the picture costs the worst word 75 holes; stripes at the tile's spacing cost it 255.

When noise fills the tiles and nobody says which, 38 of them is one past the limit, and 383 of the 2,880 words still mend. A random byte is the right one by luck
one time in 256, so a word with 38 noisy bytes has only 37 wrong ones about 13% of the time.

## QR codes

`QrCode.of` writes sizes 1 to 10 (up to 57 squares across) in byte mode, at four levels, and chooses its mask by the standard's penalties. `QrCode.read` knows where the squares are, so it only tests the
code. OpenCV's detector is the outside check: it read 65 of 69 written codes straight away, and the other four with its Aruco-based detector or when given the corners. It also reads
the coloured figure with the cat on it from a screenshot. It stops reading once a stroke crosses the dotted timing line; our reader does not need that line.

## Traps

- Drawing only inside a control's callback leaves the panel empty: each box calls `draw()` itself after `controlGroup`.
- A `button` callback runs with `true` on press and `false` on release.
- `lines(sizePanel = true)` with a height that is not a whole number leaves the panel a fraction short, and a hidden scrollbar then takes 8 pixels from the right and bottom. It showed
  only on a slide. Use whole numbers.
- The `drawn` box works out where its picture is on the canvas from the box's frame: the first panel's picture starts at (x + 3, y + height + 32). Measured with
  real pencil strokes; a change to the output area's chrome moves it.
- A slider snaps to its default when let go close to it, so a value next to the default needs the arrow keys.
- The second pictures on the page come from `docs_capture/explainer_mending_after.yaml`, which moves the real controls with `setControl`. Its boxes are 1,400 apart, or their
  panels cover each other's edges.
- `tools/explainer_pages.py check` holds the page's fences and both capture transcripts equal to the talk's boxes.
- A figure whose `draw()` takes a while can finish an old picture after a control has asked for a new one. On the *edge* slide that showed 38 tiles
  where the slide had set 75. `cliff` and `times` draw inside `synchronized`, so the newest picture is the last.
- Once, on a busy machine, the `drawn` figure was captured with both photographs' panels 16 pixels high. It has not happened again in four tries. The capture now looks at
  the panels' height, opens them again if they are short, and fails rather than draw on nothing.
