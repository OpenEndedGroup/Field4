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

## Upsample, Squeeze, DeltaPalette, Spline (2026-12-18)

Ported from libjxl v0.12.0 (the tag matching Homebrew `jpeg-xl` 0.12.0); code in `jxl_art.kt`,
`jxl_art_splines.kt`, tables in `jxl_art_tables.kt`.

- **Channel list.** `decodeFrame` now builds a modular channel list (`JxlChannel`: w, h, hshift,
  vshift) and replays the encoder's transforms in `enc_modular.cc` order (palette, RCT, squeeze),
  so `c`, the channel sizes and the `Prev*` references are what libjxl's decoder sees. `Prev*` only
  reads earlier channels with the same w, h, hshift and vshift (`PrecomputeReferences`); a `Prev*`
  property past the last such channel reads 0. The global section holds meta-channels and every
  channel up to the group size; the rest go to AC groups with `c` counted within the group image.
- **DeltaPalette.** `jxl_from_tree` sets `lossy_palette` and `palette_colors = 0`. Probing the
  encoder with `jxl_from_tree` + `djxl` showed what it writes: nb_colors 0, nb_deltas 0, predictor
  `AvgAll` (Average4). So channel 0 is an empty (0x3) palette meta-channel and channel 1 the index
  channel; index < 0 adds `kDeltaPalette` (72 entries, sign by parity, scaled by 2^(bd-8) above 8
  bits) to the `AvgAll` prediction of each output channel; index >= 0 is the implicit 4x4x4 / 5x5x5
  cube. With `Squeeze` the palette still applies first and the index channel is squeezed. That is
  libjxl main's `enc_modular.cc` (`cparams_.lossy_palette || !(responsive && lossless)`, "lossy
  palette is still required for JXL art"); the v0.12.0 encoder skips palettes when squeezing, so
  for the ten DeltaPalette+Squeeze pieces today's `jxl_from_tree` output differs from the gallery's
  published files. Field matches the published files (nine exact; the tenth uses EPF/Gaborish).
- **Squeeze.** `DefaultSqueezeParameters` (chroma pair first when channels 1 and 2 match channel
  0, then alternating halvings down to 8), the `shift_cap = 7 + GroupShift` truncation from
  `enc_modular.cc`, `MetaSqueeze` and the scalar `InvHSqueeze`/`InvVSqueeze` with `SmoothTendency`.
  Only the single-group case is exact; a squeezed picture larger than one group would need the
  DC-group/AC-pass shift brackets and is reported as unsupported.
- **Upsample.** Float pipeline: `int * float(1/maxval)`, kernels built from `kWeights2/4/8` exactly
  as `UpsamplingStage`'s constructor does (the all-default header leaves the float defaults
  unquantised), the same multiply-add order with `Math.fma` (NEON fuses), clamp to the 5x5 window's
  min/max, edges mirrored. Then the write stage: `v * maxval`, plus `kDither` at
  `((y + 13c) % 32, (x + 23c) % 32)` for 8-bit output (after the orientation flips, before the
  transpose), clamp, round to nearest even. Without the dither, upsampled 8-bit pieces are off by
  one in about a third of samples.
- **Spline.** Quantised with `SplineQuantizationAdjustment` (jxl_from_tree's `SplineData` default
  is **1**) and dequantised with the same adjustment, as the gallery's published files are. libjxl
  v0.12.0's jxl_from_tree writes adjustment 0 regardless (`Splines::SetData` calls `Clear()`, which
  zeroes it), so its output for a piece with adjustment 20 has dots 3.5x too wide (*Peace Flag*
  becomes a white cloud instead of "PACE"). Colour correlation y_to_x = 0, y_to_b = 1. Drawing uses
  `kDistanceExp = 5` (libjxl's `JXL_HIGH_PRECISION` build): with 3 the tails were cut and 16-bit
  probes differed by up to 11. `FastCosf`, `FastErff` and the four-lane `ContinuousIDCT` sum are
  ported as written, and every expression clang contracts into an FMA is written with `Math.fma`.
  Splines are drawn in frame coordinates after upsampling, before the frame is
  placed on the canvas.

Still not implemented (parsed, listed in `JxlArtProgram.unsupported`): `FloatExpBits`, and the
combinations `Upsample` with layers/alpha/FramePos, `Gaborish`/`EPF`/`XYB`/`CbYCr`/`Spline` with
layers (libjxl blends those in float, after the colour stage), `Noise` with layers or `Upsample`,
`HiddenChannel` with `Squeeze`/`DeltaPalette`/`Upsample`. No gallery piece uses one.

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

## Sweep of 2026-12-18

Reference: `djxl` 0.12 decoding the `.jxl` files big_gallery.html publishes (base64 `data:` URIs
after each `zcode`), compared with `displaySamples()`. Re-encoding the sources with today's
`jxl_from_tree` is the wrong reference for two switches (DeltaPalette+Squeeze, spline adjustment;
see above).

- 181 of 194 exact (the 2026-12-17 count was 57).
- 2 spline pieces off by one step: *Lovebirds* (116 of 2359296 samples) and *Spliney* (132 of
  156306). Both have hundreds of overlapping wide dots; the rest is
  float rounding in those sums (`logf`/`hypotf` against Java's double-then-round are the untested
  suspects). Getting the other ten spline pieces exact needed the FMA contractions Apple clang makes
  under its default `-ffp-contract=on` (`tt` in Catmull-Rom, `SquaredNorm`, the `log` term of the
  maximum distance, `decorrelated` in quantisation); before those, seven were off by one.
- 11 use unsupported switches (XYB 2, CbYCr 1, HiddenChannel 1, Gaborish/EPF 7, of which one also
  has Noise and multi-group Squeeze).

`JxlArtTest` gained twelve pieces (Upsample 2/4/8, Squeeze, DeltaPalette, Squeeze+DeltaPalette,
Spline, Spline+DeltaPalette), pinned to the published files' digests, and small behaviour tests for
each switch.

## Sweep of 2026-12-19: the render-pipeline switches

Same reference and method as 2026-12-18. 181 -> 192 of 194 exact. `jxl_art_filters.kt` holds the
new stages, all on the float path (`displayFloat`), in libjxl's pipeline order: int to float
(XYB permuted, see below) -> Gaborish -> EPF -> upsampling -> splines -> noise -> colour transform ->
placement -> write (dither for <= 8 bits).

- **Gaborish / EPF** (`stage_gaborish.cc`, `stage_epf.cc`): six pieces. Default (non-custom)
  LoopFilter weights; `epf_sigma_for_modular` 1, so sigma is `kInvSigmaNum` everywhere; block
  borders (x or y mod 8 in {0, 7}) use `epf_border_sad_mul`. Each stage mirrors its own input at the
  frame edges. **Trap:** the source calls `ApproximateReciprocal` (NEON `vrecpe`, 8 bits) for the
  weight sum unless `JXL_HIGH_PRECISION`; an exact FRECPE emulation matched 0 of 6, plain `1 / w`
  matched 6 of 6. Homebrew's libjxl behaves as a high-precision build everywhere we looked
  (also the sRGB curve below, and `kDistanceExp` 5 in splines). EPF stage 0 (`EPF 3`) is written
  from the source but no piece exercises it.
- **CbYCr** (`stage_ycbcr.cc`): channel order Cb, Y, Cr; Y gets +128/255; FMA order kept. *Rift*.
- **XYB** (`dec_modular.cc` ModularImageToDecodedRect, `stage_xyb.cc`, `dec_xyb-inl.h`): the tree's
  channels are Y, X, B-Y; dequantised by `1/XYBFactors` (default 65536, 4096, 4096) stored as a half
  float of `128/f`; then XybToRgb with intensity target 255 and **`TF_SRGB::EncodedFromDisplay`**
  (rational polynomial in sqrt(x)). `FastLinearToSRGB` (the non-high-precision path) matched 0 of 2.
  *Sun in the sky* (with a spline in XYB space) and *The Organ* (with Gaborish/EPF).
- **HiddenChannel** (`jxl_from_tree.cc` + `enc_modular.cc`): n extra Optional channels, moved in
  front of the colours by permutation RCTs (28, 14); `decodeFrame` moves them back after RGB(A).
  `displaySamples` carries them (djxl's PAM has DEPTH 3+n); `render()` drops them. *Flag of
  Seychelles*.
- **Noise** (`dec_noise.cc`, `stage_noise.cc`, `xorshift128plus-inl.h`): per group, 3 planes from
  one 8-lane xorshift128+, 16-float batches per row; 5x5 high-pass; LUT strength at (Y +- X)/2 even
  on RGB; default colour correlation (YtoX 0, YtoB 1). **Trap:** `visible_frame_index` is
  incremented before the frame decodes, so the seed is (1, 0, x0, y0), not (0, 0, ...); with 0 the
  grain was uncorrelated with djxl's. *Merry jXl-mas!*.
- **Squeeze across groups**: `decodeFrame` now follows `DecodeGroup`'s shift brackets: channels
  with min(hshift, vshift) >= 3 go to ModularDC streams over DC-group rectangles (stream
  `1 + numDc + i`), the rest to ModularAC groups; each rectangle is the group's shifted down, not
  clipped to the frame first. Verified on two re-encoded Squeeze-only trees (1920x1080, 600x300)
  and by *Merry jXl-mas!*.

Not reached: *Lovebirds* and *Spliney* still differ by one step in 116 and 132 samples. Checked with the scratch harness on
2026-12-19 and not the cause there (conjecture, 2026-12-19; no committed reproducer): Apple libm `logf`/`hypotf` against Java (bit-identical on every input the two pieces
feed them), segment order, span rounding (diffs are spread across the picture, not at span
edges), `ContinuousIDCT` lane order, `FastCosf`/`FastErff`, dequantisation order. Untested
suspects: compiler contraction inside `DrawCentripetalCatmullRomSpline` across the inlined `Point`
operators, and `SumOfLanes`.

Scratch harness (not committed): extract the 194 sources and `.jxl` files from big_gallery.html
(zcode is URL-encoded base64url of raw deflate), `djxl` each to PAM, compile the four `jxl_art*.kt`
files standalone with the Kotlin 2.5 compiler jar from the Gradle cache (stubs for `Img` and the
completion annotation, `-Xcollection-literals`) and compare `displaySamples()` sample by sample.
A full sweep takes about four minutes on a loaded machine.

