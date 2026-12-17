# Unlimited-SVG in Field

Baidu's [Unlimited-SVG](https://huggingface.co/baidu/Unlimited-SVG) (MIT) turns an image into SVG
text. Field reads that text as it decodes and draws each element as FLines the moment its tag
closes.

- `python/fieldsvg` — loads the model off CUDA and streams its text (`python -m fieldsvg IMAGE`
  prints `[seconds, "text"]` JSON lines). Workarounds and timings: `python/fieldsvg/README.md`.
- `afield.graphics.nile.SvgStream` — incremental SVG reader over `GeziraSvg`: `feed(chunk)` gives
  back the FLines of every element the chunk completed; `<g>` transforms and styles apply.
- `afield.graphics.nile.UnlimitedSvg` — `decode(image) { chunk -> }` runs the subprocess;
  `read(file)` replays a saved decode.
- Recorded real decodes: `public/docs/assets/unlimited_svg/` (the model card logo, 1977 tokens in
  397 s; the polyvector sketch figure, 1321 tokens in 266 s), both in hybrid mode on an M-series Mac.
- Transcript: `dev_docs/agents/transcripts/unlimited_svg_strokes.yaml`.

## Findings

- MPS `masked_scatter_` corrupts the image-feature scatter in torch 2.6: decoding degenerates
  into `M512 0 512 0 ...`. Doing it on the CPU fixes it; CPU and patched MPS agree.
- Encoders on MPS, MoE decoder on the CPU is the fastest split (first token ~40–60 s, then
  5–10 tokens/s on a loaded machine).
- The model's environment pins transformers 4.46.3, incompatible with the repo `track` group; it
  is therefore a separate venv and a subprocess, not a `pyproject.toml` group or a Python box.
- On the polyvector sketch figure (a screenshot of two Field panels) the model drew the strokes as
  single straight segments and the panel chrome as rectangles; it is an icon/illustration
  vectorizer, not a centreline tracer like polyvector.

## Next

- A docs section with captures from the transcript (stroke-order filmstrip, side by side with
  polyvector on the same image) once a runner slot is free.
- Plotter export of the decoded FLines; editing the strokes after the decode.

## 2026-12-17 resume

- The docs section is now on `public/docs/polyvector.md` ("A learned vectorizer: Unlimited-SVG"),
  a runner capture of the recorded logo decode replayed through `SvgStream` (stroke-order frames
  plus the finished drawing outlined over the padded input).
- Upstream published a new revision (`63a509cb…`) after the 12-07 run. `snapshot_download` then
  starts a fresh 6.7 GB shard download that stalled on this machine. Pin the known-good snapshot:
  `FIELDSVG_MODEL=~/.cache/huggingface/hub/models--baidu--Unlimited-SVG/snapshots/b639846504cd82058351bd2db65da17c4a848b6c HF_HUB_OFFLINE=1`.
  The new revision is untested here.
- A fresh real decode, from a clean `.venv-svg` (torch 2.6.0, transformers 4.46.3), hybrid mode, of
  `public/docs/assets/arrows_arrow.png` (a Field screenshot of a boxes-and-arrows figure): load 37 s,
  first token 41 s, 1187 tokens, 147 s total, a complete SVG ending in `</svg>`. It read the figure
  as UI chrome (title bar, "lines" tab as `<text>`) plus four node rectangles and arrows as filled
  shaft and head polygons; it used `<use>` and `<text>`, which `SvgStream` / `GeziraSvg` skip.
  Recorded at `public/docs/assets/unlimited_svg/arrows_decode.jsonl`.
- Comparison with the raster route (`thin()` / `toSkeletonFLines` on the consolidate branch of
  the same night): thinning gives a centreline per stroke, pixel-faithful; the model gives closed,
  filled, semantically grouped shapes (`<g id="right-pointer">`) that need not match the pixels.
  They answer different questions; neither replaces the other.
- Live decode inside a Field box (transcript box `usvg_live`, env `FIELDSVG_PYTHON`, `FIELDSVG_MODEL`,
  `HF_HUB_OFFLINE=1` set before Field starts): completed, 1977 tokens, first token 36 s, 1892 s
  wall with every machine slot busy (vs 397 s on 12-07): decode speed tracks machine load.
