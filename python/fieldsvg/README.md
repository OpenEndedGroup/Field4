# fieldsvg

Baidu's [Unlimited-SVG](https://huggingface.co/baidu/Unlimited-SVG) (MIT code and weights) turns an
image into SVG text. `fieldsvg.stream(image)` yields that text as the model decodes it, and
`afield.graphics.nile.SvgStream` on the Kotlin side turns each completed element into FLines, so a
box can draw the picture stroke by stroke.

## Environment

The model's remote code needs `transformers==4.46.3`, which conflicts with the repo's other
transformers groups (`track` needs 4.57), so it is not a `pyproject.toml` group. Make its own venv:

```bash
uv venv .venv-svg --python 3.12
uv pip install --python .venv-svg/bin/python torch==2.6.0 torchvision==0.21.0 transformers==4.46.3 \
  tokenizers==0.20.3 safetensors pillow einops addict easydict accelerate huggingface_hub==0.36.0
```

Weights: 6.7 GB, fetched to the HF cache on first `load()`, or point `FIELDSVG_MODEL` at a snapshot.
The workarounds below were tested against revision `b639846504cd82058351bd2db65da17c4a848b6c`; upstream
has since published another, so pin that snapshot with `FIELDSVG_MODEL` and `HF_HUB_OFFLINE=1`.

## Running off CUDA

The published inference code is CUDA-only. `fieldsvg.load` / `stream` work around it without
editing the downloaded files:

- `Tensor.cuda()` is rerouted to the chosen device and `torch.autocast("cuda")` becomes a no-op
  for the duration of a decode.
- `PYTORCH_ENABLE_MPS_FALLBACK=1`: DeepEncoder's antialiased bicubic resize
  (`aten::_upsample_bicubic2d_aa`) has no MPS kernel in torch 2.6.
- On MPS, `masked_scatter_` (image features into the prompt embeddings) writes wrong values and the
  decode degenerates into `M512 0 512 0 ...`; it is done on the CPU instead. CPU and MPS then
  produce the same tokens.
- Default device on Apple silicon is `hybrid`: the SAM and CLIP encoders on MPS, the MoE decoder on
  the CPU. Measured on an M-series Mac (64 GB): all-CPU prefill ~10 min for a 2048² image; MPS
  decode ~0.2–1 s/token; hybrid ~55 s to the first token then ~0.1–0.2 s/token.
  `FIELDSVG_DEVICE=cpu|mps` overrides it.
