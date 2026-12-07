"""Load Unlimited-SVG off CUDA and stream its SVG text as it decodes."""

import contextlib
import os
import threading
import time
from pathlib import Path
from tempfile import TemporaryDirectory

# DeepEncoder resizes its position embedding with antialiased bicubic interpolation, which MPS lacks
# (torch 2.6); this sends that one op to the CPU. Set before torch is imported.
os.environ.setdefault("PYTORCH_ENABLE_MPS_FALLBACK", "1")

_MODEL = None


def _device():
    import torch
    want = os.environ.get("FIELDSVG_DEVICE")
    if want:
        return want
    return "hybrid" if torch.backends.mps.is_available() else "cpu"


def _encoders_on(model, gpu):
    """Run the two image encoders (SAM, CLIP) on ``gpu`` while the MoE decoder stays on the CPU.

    On an M-series Mac the encoders take ~10 min for a 2048² image on the CPU and seconds on MPS,
    while token-by-token decoding is ~4x faster on the CPU (~11 tokens/s) than on MPS.
    """
    import torch
    inner = model.model
    for name in ("sam_model", "vision_model"):
        module = getattr(inner, name)
        module.to(gpu)
        forward = module.forward

        def wrapped(*a, _forward=forward, **k):
            a = [x.to(gpu) if torch.is_tensor(x) else x for x in a]
            out = _forward(*a, **k)
            return out.to("cpu")

        module.forward = wrapped


@contextlib.contextmanager
def _off_cuda(device):
    """Make ``Tensor.cuda()`` mean ``.to(device)`` and ``autocast("cuda")`` a no-op for the block."""
    import torch
    cuda, autocast = torch.Tensor.cuda, torch.autocast

    class _Autocast(contextlib.nullcontext):
        def __init__(self, *a, **k):
            super().__init__()

    scatter = torch.Tensor.masked_scatter_

    def masked_scatter_(self, mask, source):
        # On MPS this in-place scatter of the image features into the prompt embeddings writes wrong
        # values (the decode then degenerates into "0 0 0 ..."); do it on the CPU and copy back.
        if self.device.type != "mps":
            return scatter(self, mask, source)
        return self.copy_(scatter(self.cpu(), mask.cpu(), source.cpu()).to(self.device))

    target = "cpu" if device == "hybrid" else device
    torch.Tensor.cuda = lambda self, *a, **k: self.to(target)
    torch.autocast = _Autocast
    torch.Tensor.masked_scatter_ = masked_scatter_
    try:
        yield
    finally:
        torch.Tensor.cuda, torch.autocast, torch.Tensor.masked_scatter_ = cuda, autocast, scatter


def load(path=None):
    """The model and tokenizer, loaded once. ``path`` is a local snapshot (``FIELDSVG_MODEL``, else the HF hub)."""
    global _MODEL
    if _MODEL is not None:
        return _MODEL
    import torch
    from transformers import AutoModel, AutoTokenizer
    path = path or os.environ.get("FIELDSVG_MODEL") or "baidu/Unlimited-SVG"
    if not Path(path).exists():
        from huggingface_hub import snapshot_download
        path = snapshot_download(path)
    device = _device()
    tok = AutoTokenizer.from_pretrained(path, trust_remote_code=True)
    options = {"low_cpu_mem_usage": True}
    weights = list(Path(path).glob("model*.safetensors"))
    if len(weights) == 1:
        # The published shard has no safetensors metadata, which transformers 4.46 refuses; hand it the tensors.
        from safetensors import safe_open
        from safetensors.torch import load_file
        with safe_open(str(weights[0]), framework="pt", device="cpu") as shard:
            if shard.metadata() is None:
                options = {"low_cpu_mem_usage": False, "state_dict": load_file(str(weights[0]))}
    model = AutoModel.from_pretrained(path, trust_remote_code=True, use_safetensors=True, torch_dtype=torch.bfloat16,
                                      attn_implementation="eager", **options).eval()
    if device == "hybrid":
        _encoders_on(model, "mps")
    else:
        model.to(device)
    _MODEL = (model, tok, device)
    return _MODEL


def _prepare(image_path, directory, size):
    from PIL import Image, ImageOps
    with Image.open(image_path) as im:
        im = ImageOps.exif_transpose(im)
        if im.mode in ("RGBA", "LA", "PA") or "transparency" in im.info:
            rgba = im.convert("RGBA")
            white = Image.new("RGB", rgba.size, (255, 255, 255))
            white.paste(rgba, mask=rgba.getchannel("A"))
            im = white
        else:
            im = im.convert("RGB")
        out = Path(directory) / "input.png"
        ImageOps.pad(im, (size, size), method=Image.Resampling.BICUBIC, color=(127, 127, 127)).save(out)
        return out


def stream(image_path, max_new_tokens=30000, size=2048, stats=None):
    """Yield the SVG text as the model decodes it, a few characters per token.

    ``stats``, a dict if given, receives ``device``, ``tokens``, ``first_token_s`` and ``seconds``.
    """
    import torch
    from transformers import TextIteratorStreamer
    model, tok, device = load()
    streamer = TextIteratorStreamer(tok, skip_prompt=True, skip_special_tokens=False)
    original = model.generate
    error = []

    def generate(*a, **k):
        k.pop("temperature", None)
        k.update(max_new_tokens=max_new_tokens, no_repeat_ngram_size=0, do_sample=False,
                 repetition_penalty=1, streamer=streamer)
        return original(*a, **k)

    def run(directory, prepared):
        try:
            with _off_cuda(device), torch.inference_mode():
                model.infer(tok, prompt="<image> SVG:", image_file=str(prepared), output_path=directory,
                            base_size=size, image_size=size, crop_mode=False, eval_mode=True)
        except BaseException as e:  # surfaced to the consumer below
            error.append(e)
            streamer.end()

    t0 = time.time()
    with TemporaryDirectory() as directory:
        prepared = _prepare(image_path, directory, size)
        model.generate = generate
        worker = threading.Thread(target=run, args=(directory, prepared), daemon=True)
        worker.start()
        n = 0
        try:
            for chunk in streamer:
                if n == 0 and stats is not None:
                    stats["first_token_s"] = time.time() - t0
                n += 1
                yield chunk
            worker.join()
        finally:
            model.generate = original
        if error:
            raise error[0]
    if stats is not None:
        stats.update(device=device, tokens=n, seconds=time.time() - t0)


def vectorize(image_path, **kw):
    """The whole SVG for ``image_path`` (see :func:`stream`)."""
    return "".join(stream(image_path, **kw))
