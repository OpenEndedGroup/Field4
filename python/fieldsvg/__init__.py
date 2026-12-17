"""fieldsvg — Baidu Unlimited-SVG (image → SVG), streamed token by token for Field's boxes.

    import fieldsvg
    for chunk in fieldsvg.stream("photo.png"):
        ...  # hand each chunk to afield.graphics.nile.SvgStream.feed on the Kotlin side

The model (https://huggingface.co/baidu/Unlimited-SVG, MIT) ships CUDA-only inference code: it
calls ``.cuda()`` on its inputs and runs under ``torch.autocast("cuda")``. :func:`load` reroutes
those calls to Apple's MPS device (or the CPU) without editing the downloaded files.

Its pins (transformers 4.46.3, torch 2.6) conflict with the repo's other transformers groups, so it
runs from its own environment; see ``python/fieldsvg/README.md``.
"""

from .model import load, stream, vectorize

__all__ = ["load", "stream", "vectorize"]
