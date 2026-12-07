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
