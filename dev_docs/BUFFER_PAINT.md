# Buffer paint — editing a live buffer, seeing it unscaled

`afield.media.image.BufferCanvas` (`src/jvmMain/kotlin/afield/media/image/BufferCanvas.kt`) is a 2-D
window (offset, rowStride, channels 1–4, wrapX/wrapY) onto a `FloatArray`, `FloatBuffer` or
`ByteBuffer` or `ByteArray` (`U8` to `F64`, either byte order). It copies nothing; `paint`, `stroke`, `fill`, `copy`/`paste`,
`clone`, `blur`, `motionBlur`, `smudge` and `mapInPlace` write into the storage. User docs:
`public/docs/visualizers.md` "Painting into a live buffer". Demo: transcript
`dev_docs/agents/transcripts/buffer_paint.yaml`, saved document `dev_docs/agents/demos/buffer_paint/`.
Idea credit: citrons, "Paint in the memory of other programs" (2026-04-13).

## Decisions

- **Display is 1 element : 1 pixel** (`zoom` whole numbers only). The existing `Img` visualizer
  (`ImagingVisualizer`) downsamples to a long edge and auto-ranges, which is right for photos and
  wrong for raw memory, so `BufferCanvas.toHTML` does not delegate to it.
- **No silent rescaling.** `ValueMap.Raw` (default) shows 0..1 and *marks* the rest — blue below,
  red above, magenta NaN/inf — and the caption counts each. `Linear(lo, hi)` / `Signed(m)` are
  explicit and always named in the caption. Bytes read as 0..255, ints as themselves.
- Clipboard type is `Img` (so `copy` gives 3 channels for a 2-channel canvas).
- Names `CellRect` and `BufferElement` avoid clashing with the several `Rect` types already
  reachable from box code.

## Measured (2026-11-19)

- `src/jvmFastTest/kotlin/afield/media/image/BufferCanvasTest.kt`: 10 tests (stride/offset,
  paint opacity, exact copy/paste round trip incl. out-of-range, blur mass conservation on a
  wrapping canvas, motion blur direction, ring wrap in time, smudge carry, map marking, U8/F32/vec4).
- Delay line (22050 samples, 440 Hz pluck, 61-sample motion blur = moving-average low-pass): pluck
  RMS 0.244 → 0.122. Pasting a 0.7-opacity copy of pluck 1 into silence: 0.000 → 0.171.

## Not done

- The `<audio>` players render, but playback was not listened to in a headless browser (duration
  showed 0:00 there); the audio effect is verified by RMS only.

## GPU (transcript `buffer_paint_gpu.yaml`)

- Two `defaultBuffer` (host-visible, single, not per-frame) vec2 buffers, Gray-Scott compute with
  frameCounter parity (the gpu_state.md idiom). Edit protocol: `run = 0` push constant makes the
  shader return before writing; wait `numImages + 2` renderer frames; `mapAndWrite` A with a
  BufferCanvas over the mapped FloatBuffer; copy A into B; release. A first version without the
  early return (shader copying prev to state while held) can lose an edit to an in-flight copy.
- Display: fullscreen triangle, cell = `ivec2(gl_FragCoord.xy)`. The swapchain is sRGB: before the
  fix, window bytes along row 60 were 172 184 69 … for v/0.5 = 0.386 0.462 0.072 …, i.e. sRGB
  encoded. Writing `srgbToLinear(m)` gives 25 37 38 21 98 149 138 against expected m*255 =
  25 36 37 21 102 153 138 (readback a few frames apart from the screenshot).
- Drawing layer: real PointerEvents dispatched into Excalidraw's interactive canvas (the
  `tools/ui_regressions/canvas-split-drawing.js` method; script at
  `dev_docs/buffer_paint_gestures.js`) — freedraw, rectangle, ellipse, arrow over the "gpu buffer"
  frame. All four handlers fired (gestures channel) and each edit is visible in the native window and
  then grows.
- Readback for the box output: host-visible memory is unified on this Mac; on a discrete NVIDIA card
  plain `hosted()` is write-combined and reading it is slow (see field_probes.md); the readback is
  every 120 renderer frames for that reason. Switch to `streamReads()` for a read-heavy variant.
- Not done: no docs runner capture of the GPU path (the docs section has no figure); not run on
  Linux/NVIDIA.

### 2026-12-15: the transcript runs on the reaction-diffusion engine

The hand-written Gray-Scott compute and draw shaders are gone from `buffer_paint_gpu.yaml`; it now
runs `ReactionDiffusionGpu(RD_GRAY_SCOTT)` and edits through `rd.edit { BufferCanvas.() -> Unit }`,
which runs the same protocol (pause stepping, wait `numImages + 2` frames, edit A, copy into B) in
the engine's existing host-op queue. The canvas is four floats a cell (one per rule field). The
1 cell = 1 pixel sRGB draw notes above describe the old draw box; the engine's draw letterboxes
and colours through the rule's `color`. visualizers.md keeps the raw-buffer recipe as prose and a
static snippet, because the section's point is editing any storage buffer. Each engine is owned
ACCUMULATING by the run that made it, so re-running the box releases the previous engine's
buffers (checked live: three re-runs, each prior engine `isClosed`, all buffers `isReleased`, one
`rd-buffer-paint-simulation` key).

## Outline fields on the GPU (2026-11-20)

A drawn or coded closed outline becomes a field a GPU simulation reads, on the same buffer path:
`List<FLine>.signedDistance2D()` (union = pointwise min of each line's exact field, in
`afield/geometry/mesh/sdf_repair.kt`) and `BufferCanvas.sample(field, x0, y0, cell, channel)`
(cell-centred sampling into whatever storage the canvas views). Transcript:
`dev_docs/agents/transcripts/outline_field_gpu.yaml`; docs: visualizers.md "A drawn outline as a field".

- CPU test `OutlineFieldUploadTest` (direct FloatBuffer, as `mapAndWrite` hands it): 64x48 grid,
  circle (720-gon) + square, max |uploaded - CPU field| = 9.4e-7 (float rounding), max |uploaded -
  closed form| = 3.5e-4 cells.
- GPU run (port 9960, macOS, unified memory): the sim box reads the wall buffer back every 240
  renderer frames and compares with the CPU field: `max |wall buffer - CPU field| = 0.000 cells`
  at every report (frames 247..4082), before and after adding a star outline live.
- Live rewrite: the wall buffer is CPU-written and shader-read only, so a redraw is one
  `mapAndWrite` between frames with no hold. Adding the star from a fourth box changed the native
  window within a frame and the pattern grew across the circle/star overlap into the star
  (screenshots before/after looked at).
- Not measured: upload time per redraw (65,536 bucketed lookups at 256x256). Discrete-GPU
  (write-combined) readback cost as noted above applies to the 240-frame readback.
- Sign: subpaths are closed to their start, so an open scribble becomes the polygon it nearly
  encloses; self-intersections are even-odd (doubly wound regions are outside). Holes need the
  counter in the same FLine; separate lines union.
- alife_walls.kt keeps its private wall distance; not migrated.
