# Byte pictures

Any bytes as a picture whose width is a guess at the record length, and edits that break them. The user's page is
[`public/docs/files_as_pictures.md`](../public/docs/files_as_pictures.md). The idea of the view is scottvr's
[vizbin](https://github.com/scottvr/vizbin); the code is written from the description of the method, and none of its is used.

| file | holds |
| --- | --- |
| `src/jvmMain/kotlin/afield/media/image/byte_picture.kt` | `ByteLook`, `ByteGrid`, `bytesToImg`, `records`, `BytePick` |
| `src/jvmMain/kotlin/afield/media/image/byte_widths.kt` | `rowLikeness`, `likelyWidths` |
| `src/jvmMain/kotlin/afield/media/image/byte_glitch.kt` | `glitch`, `decodePicture`, `pngRows`, `fileParts` |
| `src/jvmMain/kotlin/afield/ui/visualization/ByteViewer.kt` | `Box.showBytes`, `ByteView` |
| `src/jvmMain/kotlin/afield/app/server/byteViewer.kt` | `GET /byte-viewer/{id}/{state,bytes,original,widths}` |
| `src/commonMain/resources/byte-viewer.js` | the panel, and a copy of the colours in JavaScript |

## Geometry

Every byte belongs to one pixel. A look has 1, 2, 3, 4 or 8 bytes in a pixel; a width that is not a multiple of that leaves a short pixel at the
end of each row, which is drawn dark grey and still answers for its bytes. `BytePick` is a start, a length, a stride and a count, all in
bytes, so it does not depend on the width it was picked at. `ByteGrid` in Kotlin and `Picture` in JavaScript do the same sums, and
`BytePictureTest` runs the script in node to compare colours and byte ranges.

## Guessing the width

For each width up to 8,192, 20,000 bytes are compared with the ones a row below. The likeness is the mean of two measures, each set so that chance is 0
and the same is 1: how often the two are equal, and how close they are in value. Equality alone misses smooth numbers; closeness alone is
swamped by float mantissas.

A width counts as a peak in one of two ways.

- **A spike**: it stands above the median of the 24 widths on each side. Records do this.
- **A hill**: it is the highest within a factor of 1.5, and there is a valley less than half as high on both sides. The rows of a picture do this, because
  they line up nearly as well a pixel out. Before this rule, an RGB picture was given 3 and never its row length.

A multiple is folded into the shortest width that explains it, unless it is a hill among the multiples of that width. That is what
keeps both 3 and 1,224 for an RGB picture, and folds 44 into 22. Guesses less than 0.25 as strong as the best are dropped.

Measured with the Kotlin in a box:

| set | first guess right |
| --- | --- |
| 500 random record layouts, seed 20261230: 1 to 8 fields of 11 kinds, 50 to 5,000 records, half with a random header | 469 |
| of those, the 450 with at least one regular field (a counter, a smooth number, an enum or a name) | 446 |
| the 42 with only random numbers | 23 |
| the 8 with only padding | 0 |
| all 81 JPEGs in `public/docs/assets`, decoded to raw RGB at up to 900 across | 55 |

Of the 4 misses with a regular field, 3 had fewer than 64 records and the fourth was a lone counter, whose low byte repeats every 256. Of the 26 pictures that
failed, 17 were given only 3: they are so smooth that no valley is half as low as the peak. In a numpy prototype, raising that valley limit from 0.5 to 0.9 gained one picture
in 27 and lost seven layouts in 400, so it stays at 0.5. `BytePictureTest` runs the same 500 layouts.

A stereo sound gives 2 rather than 4, because left and right are alike. A sound also gives the length of a strong low wave: 3,444 bytes in
the page's drum loop is 861 moments, one turn at 51 Hz.

## Drawing

The panel is a 2-D canvas that colours only the rows in view. WebGL was measured against it: the same 40 MB as one `R8UI` texture, drawn with a
full-panel triangle.

| | canvas | WebGL2 |
| --- | --- | --- |
| before the first draw | nothing | 89 to 126 ms to upload |
| a redraw | 3 to 6 ms median (grey, entropy, change, 32-bit float) | 2 to 4 ms median, `readPixels` included |
| largest file | what an `ArrayBuffer` holds | 16,384 × 16,384 texels here, less on other machines |
| looks | any code | each again in GLSL; entropy as a second texture |

Both are well inside a frame, so the canvas stays: one implementation of each look, no texture limit and no context to lose.

The processor time for one redraw does not depend on what else the machine is doing. Measured in node on a file of 40 MB, averaged over 30 redraws at 30 widths:

| look | picture | per redraw |
| --- | --- | --- |
| grey | 600 × 600 | 1.6 ms |
| change from above | 600 × 600 | 1.9 ms |
| RGB | 800 × 600 | 2.7 ms |
| entropy | 600 × 600 | 3.4 ms |
| `F32` | 600 × 600 | 6.0 ms |
| `F64` | 600 × 600 | 8.2 ms |
| grey, 5 to 1, while dragging | 800 × 600 | 5.7 ms |
| grey, 5 to 1, at rest | 800 × 600 | 21.8 ms |

Zoomed out, each point averages 2 × 2 samples while a hand is moving and 4 × 4 once it stops. It used to average every byte, which took a quarter of a second.

The panel drew once for every frame the browser gave it in each of seven live drags. Those frames came at 10 to 15 a second, and so did frames on a page
where nothing changed, because the machine had a load of 25 to 90 on 10 cores that night. The frame rate on a quiet machine has not been measured.

## Memory that changes

`ByteView.update` copies the memory and tells the page only when the page has fetched the last version, so a loop that updates thousands of times
a second sends no more than the page can show. The route clears the flag before it reads the bytes; the other way round, the last update of a
run could be lost. Widths are measured again at most every 1.5 s while bytes stream.

## Traps

- An output panel's HTML is kept as it was first displayed and sent again when a page reloads, so the settings in it go stale. The script asks for
  `/byte-viewer/{id}/state` before it loads anything.
- `ImageIO` passes a null `bands` to `IIOReadUpdateListener`. A Kotlin override that declares it non-null throws inside the decoder, and the
  picture comes back empty with that as its only complaint.
- A canvas in a flex row is 300 pixels wide until it is sized, which squeezed the picture to nothing in a narrow panel. The gutter and the strip have a width from the
  start.
- An output panel is 0 wide until it is opened, so the first fit has to be done again when it gets a width.
- Editing a 16-bit sound at an odd byte offset, or with a repeat that is not a whole number of moments, swaps the loud and quiet halves of every sample.
