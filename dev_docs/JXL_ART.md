# JPEG XL art interpreter: design and verification notes

User page: `public/docs/jxl_art.md`. Code: `src/jvmMain/kotlin/afield/media/image/jxl_art.kt`
(parser and decoder), `jxl_art_gallery.kt` (published pieces with credit), test
`src/jvmFastTest/kotlin/afield/media/image/JxlArtTest.kt`. Demo:
`dev_docs/agents/transcripts/jxl_art.yaml`.

## What it is

A port of the two halves of libjxl (BSD-3-Clause) that a `jxl_from_tree` program touches when every
residual is zero:

- `tools/jxl_from_tree.cc` `ParseNode`: the token grammar, property names (0..15 plus four `Prev*`
  per earlier channel from 16), predictor names, header keywords. Defaults as in `JxlFromTree`:
  1024x1024, bit depth 8, `GroupShift 3` (group side 1024), `RCT 0`.
- The modular decoder: `lib/jxl/modular/encoding/context_predict.h` for property computation,
  edge substitution (`W` falls back to `N` then 0, `N` to `W`, `NE` to `N`, and so on), property 8
  using the *previous pixel's* `W+N-NW` (reset to 0 per row), and the weighted predictor (header
  mode 0, the all-default header the encoder writes); `transform/rct.cc` for inverse RCT
  (`permutation * 7 + type`, 42 variants).
- Stream ids for property `g`: 0 when the frame fits one group (it is coded in the global section),
  otherwise `1 + 3 * numDcGroups + 17 + groupIndex` (`ModularStreamId::ModularAC`, 17 quant tables).
  *Tropical Island Sunset*'s `if g > 21` depends on this.
- Layers: frames after the first default to `kBlend` (ImageBundle's default blend mode with
  `blend = true` in `jxl_from_tree`), blended in float, non-premultiplied, with alpha
  `a + ua(1 - a)`. The canvas is the first frame's `width + x0` by `height + y0`.
- Output: clamp to `0 .. 2^bitDepth - 1`, then EXIF orientation as `djxl` applies it.

Not implemented (parsed and listed in `JxlArtProgram.unsupported`): `Spline` (needs XYB, the
spline DCT and Gaussian rendering), `Squeeze` (inverse squeeze transform on the decoded channels),
`Upsample > 1` (float 5x5 kernels from `image_metadata.cc`, F16-quantised weights, then min/max
clamp, see `render_pipeline/stage_upsampling.cc`), `XYB`, `DeltaPalette`, `Noise`, `Gaborish`,
`EPF`. Upsample is the most valuable next step: about 40 of the 194 gallery pieces use it.

## How it was verified (2026-12-17)

1. Extracted every source from `https://jpegxl.info/art/big_gallery.html` (194 pieces; the zcode
   parameter is base64url of raw-deflate text) and the four sourced featured pieces on
   `https://jpegxl.info/art/`. Each `<h3>` title belongs to the `zcode` inside the following `<p>`;
   the published `.jxl` follows as a `data:` URI.
2. Encoded each with Homebrew `jpeg-xl` 0.12.0 `jxl_from_tree`, decoded with `djxl` to PAM, hashed the
   samples (display order, big-endian 16-bit). 175 of the 194 gallery `.jxl` files decode to the
   same samples as today's re-encode of their source.
3. Compared with `JxlArtProgram.displaySamples()`. 57 of 198 matched exactly: all 56 that use only
   supported features, plus one whose unsupported switch has no visible effect. Every mismatch
   uses an unsupported feature.
4. `JxlArtTest` pins the digest for every `JxlArtGallery` piece.

Iceberg (0b5vr, 34 bytes, the Inércia 2022 winner) has no published source, so it is not reproduced.
Rubin golden vase (totocaca, 81 bytes) needs splines.
