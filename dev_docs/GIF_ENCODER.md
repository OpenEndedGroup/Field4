# The GIF encoder

`List<Img>.toGif(fps)` in `src/jvmMain/kotlin/afield/media/image/gif.kt`, over the LZW coder in `gif_lzw.kt`.
The user page is [`public/docs/explainer_gif.md`](../public/docs/explainer_gif.md) and the tests are
`src/jvmFastTest/kotlin/afield/media/image/GifTest.kt`. This note keeps the choices, the measurements behind them and the
traps.

## How a frame is written

1. **Scene.** A frame whose colours are far from the last palette's (`CUT`) starts a new scene and gets its own palette. A
   palette is k-means in OKLab on up to `SAMPLES` pixels of the scene, or the exact colours when there are few enough.
2. **Rectangle.** Only the box around the pixels that changed is written. A pixel that has not changed may only take the
   transparent index.
3. **Pixels.** With `bitPrice` 0 each pixel takes the nearest colour after Floyd–Steinberg diffusion. Above 0 a beam search of
   `BEAM` strings runs through the LZW dictionary as it stands, and scores a string as

   `bitPrice × (running bits a pixel) × (pixels) − (extra OKLab error, in units of 0.01²)`

   A pixel that has changed may also take the transparent index, at the error of what is on the screen.
4. **Code.** The chosen string is written and learnt before the next search begins, so the search always sees
   the decoder's dictionary.

A full dictionary is kept until the recent bits a pixel are `STALE` times worse than the best since the last clear.

## Accounting

`LzwStream.codes` records where each code starts, how many pixels it paints, and its place in the bit stream.
`Gif.bits(i)` divides each code's bits among its pixels. Those, plus `controlBits` (clear codes, the end code and the padding of
the last byte), equal eight times the image data's length. The tests check the codes against the file itself, not
against the encoder's own copy.

## Against other encoders

One synthetic clip, so read it as a check that nothing is badly wrong and not as a ranking: the page's lanterns, 30 frames of
320 × 180 at 10 fps, sky standing still. ffmpeg 9.0.2 used `palettegen=max_colors=N:stats_mode=full` and
`paletteuse=dither=sierra2_4a`, or `bayer:bayer_scale=5`. gifsicle 1.94 ran `-O3 --lossy=L` on ffmpeg's sierra2_4a output, so
it inherits that palette and dither. PSNR is the mean over frames in sRGB; "blurred" is after a Gaussian of σ = 1 on both
pictures, which is kinder to dithering. A perceptual metric was not tried, nor was gifski, which was not installed.

| Encoder | Bytes | PSNR | Blurred |
| --- | ---: | ---: | ---: |
| ffmpeg sierra, 64 / 128 / 256 colours | 630,576 / 741,704 / 851,453 | 37.8 / 41.0 / 44.5 | 45.4 / 48.2 / 51.3 |
| ffmpeg bayer, 64 / 128 / 256 | 500,646 / 653,864 / 805,393 | 40.0 / 42.2 / 44.5 | 44.4 / 46.9 / 49.4 |
| gifsicle -O3, 128 / 256 | 692,969 / 820,335 | 41.0 / 44.5 | 48.2 / 51.3 |
| gifsicle --lossy=20, 64 / 128 / 256 | 369,306 / 391,442 / 447,404 | 35.9 / 37.3 / 38.4 | 43.3 / 44.5 / 45.4 |
| gifsicle --lossy=80, 64 / 128 / 256 | 268,410 / 305,704 / 360,053 | 33.1 / 33.9 / 34.5 | 40.1 / 40.6 / 40.8 |
| Field, price 0, 64 / 128 / 255 | 536,823 / 689,098 / 854,985 | 39.8 / 42.8 / 45.5 | 47.0 / 50.6 / 52.7 |
| Field, price 1, 64 / 128 / 255 | 312,007 / 333,905 / 347,066 | 38.1 / 38.9 / 39.4 | 46.2 / 48.5 / 49.3 |
| Field, price 4, 64 / 128 / 255 | 227,815 / 243,632 / 259,667 | 35.1 / 35.3 / 35.5 | 44.5 / 45.4 / 45.8 |

Three clips from the docs' own captures, 320 pixels wide, 30 frames, 128 colours, `tolerance` 0. Bytes, then blurred PSNR:

| Clip | Price 0 | Price 1 | Price 4 |
| --- | ---: | ---: | ---: |
| Creature on a still background | 295,940 (64.5) | 125,233 (54.1) | 89,389 (51.0) |
| Marbling, with interface | 184,618 (51.6) | 105,314 (50.2) | 86,787 (46.0) |
| Optical flow, everything moves | 1,436,508 (35.3) | 1,214,210 (35.2) | 952,004 (34.7) |

The gain depends on the clip: 58% on the first, 15% on the last, at price 1.

## What tuning found

These were tried on the lantern clip only.

- Diffusing 0.8 of the error beats all of it, in bytes and in blurred PSNR.
- A beam of 8 is far better than taking the single best child, and 20 is no better than 8.
- Clearing the dictionary soon after it goes stale is slightly better than holding on.

## Traps

- **A still pixel must not be offered colours.** The search prefers strings it already has. If an unchanged pixel may be
  repainted, it always is, and the run of transparent pixels never gets started. The greedy choice looks right at every step
  and costs a third of the file.
- **The width can grow just before the end code.** The decoder adds an entry after the last string, so the end code may be
  one bit wider than the string before it.
- **ffprobe can end its line with a comma** (`1160,1000,`). `videoSize` in `videoFrames.kt` now allows for that.
- **Browsers slow very short delays down.** Hence the limit of 50 frames a second.
