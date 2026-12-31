"""Embedding models. Every function takes a batch (B,3,S,S) float [0,1] tensor on the model device."""

import os
import threading

import numpy as np
import torch
import torch.nn.functional as F

from . import config
from .stats import levels_normalise

_lock = threading.Lock()
_models = {}

CLIP_MODEL = os.environ.get("NOVELTY_CLIP", "ViT-B-32:laion2b_s34b_b79k")
DINO_MODEL = os.environ.get("NOVELTY_DINO", "vit_small_patch14_dinov2.lvd142m")
LPIPS_DIM = 2048
LPIPS_RES = 128


def model_id(space: str) -> str:
    """What a built-in space is computed with. Stored beside its vectors, so another model starts afresh."""
    return {"clip": CLIP_MODEL, "dino": DINO_MODEL, "dino_norm": DINO_MODEL, "lpips": f"alex-{LPIPS_RES}-{LPIPS_DIM}"}.get(space, "1")


CLIP_MEAN = torch.tensor([0.48145466, 0.4578275, 0.40821073]).view(1, 3, 1, 1)
CLIP_STD = torch.tensor([0.26862954, 0.26130258, 0.27577711]).view(1, 3, 1, 1)
IN_MEAN = torch.tensor([0.485, 0.456, 0.406]).view(1, 3, 1, 1)
IN_STD = torch.tensor([0.229, 0.224, 0.225]).view(1, 3, 1, 1)


def _get(name):
    with _lock:
        if name in _models:
            return _models[name]
        dev = config.device()
        if name == "clip":
            import open_clip
            arch, pre = CLIP_MODEL.split(":")
            model, _, _ = open_clip.create_model_and_transforms(arch, pretrained=pre)
            tok = open_clip.get_tokenizer(arch)
            m = (model.eval().to(dev), tok)
        elif name == "dino":
            import timm
            model = timm.create_model(DINO_MODEL, pretrained=True, dynamic_img_size=True, num_classes=0)
            m = model.eval().to(dev)
        elif name == "lpips":
            import lpips
            net = lpips.LPIPS(net="alex", verbose=False).eval().to(dev)
            g = torch.Generator().manual_seed(1234)
            # count-sketch tables are built lazily per layer size
            m = {"net": net, "gen": g, "tables": {}}
        else:
            raise KeyError(name)
        _models[name] = m
        return m


def clip_image(x):
    model, _ = _get("clip")
    x = F.interpolate(x, size=(224, 224), mode="bilinear", antialias=True, align_corners=False)
    x = (x - CLIP_MEAN.to(x.device)) / CLIP_STD.to(x.device)
    with torch.no_grad():
        e = model.encode_image(x).float()
    return F.normalize(e, dim=-1).cpu().numpy()


def clip_text(texts: list[str]) -> np.ndarray:
    model, tok = _get("clip")
    dev = next(model.parameters()).device
    with torch.no_grad():
        e = model.encode_text(tok(texts).to(dev)).float()
    return F.normalize(e, dim=-1).cpu().numpy()


def dino(x, normalise_levels=False, patches=False):
    """Global (CLS) embedding, plus optionally an (B, G*G, D) pooled patch-token grid."""
    model = _get("dino")
    if normalise_levels:
        yn, _, _ = levels_normalise(x)
        x = yn.expand(-1, 3, -1, -1)
    x = F.interpolate(x, size=(224, 224), mode="bilinear", antialias=True, align_corners=False)
    x = (x - IN_MEAN.to(x.device)) / IN_STD.to(x.device)
    with torch.no_grad():
        t = model.forward_features(x).float()
    npref = getattr(model, "num_prefix_tokens", 1)
    cls = F.normalize(t[:, 0], dim=-1).cpu().numpy()
    if not patches:
        return cls, None
    p = t[:, npref:]
    g = int(round(p.shape[1] ** 0.5))
    p = p.transpose(1, 2).reshape(p.shape[0], -1, g, g)
    p = F.adaptive_avg_pool2d(p, config.PATCH_GRID)
    p = F.normalize(p.flatten(2).transpose(1, 2), dim=-1)
    return cls, p.cpu().numpy().astype(np.float16)


def _lpips_layers(x):
    m = _get("lpips")
    net = m["net"]
    x = F.interpolate(x, size=(LPIPS_RES, LPIPS_RES), mode="bilinear", antialias=True, align_corners=False)
    x = net.scaling_layer(x * 2 - 1)
    feats = net.net(x)
    out = []
    for f, lin in zip(feats, net.lins):
        w = lin.model[-1].weight.view(1, -1, 1, 1).clamp_min(0)
        f = f / (torch.sqrt((f * f).sum(1, keepdim=True)) + 1e-10)
        f = f * torch.sqrt(w) / (f.shape[2] * f.shape[3]) ** 0.5
        out.append(f.flatten(1))
    return out


def lpips_sketch(x):
    """Count-sketch of the LPIPS feature stack: ||a - b||^2 ~= LPIPS(a, b) (alex, 128px)."""
    m = _get("lpips")
    with torch.no_grad():
        layers = _lpips_layers(x)
        out = torch.zeros(x.shape[0], LPIPS_DIM, device=x.device)
        for li, f in enumerate(layers):
            n = f.shape[1]
            key = (li, n)
            if key not in m["tables"]:
                g = torch.Generator().manual_seed(1000 + li)
                idx = torch.randint(0, LPIPS_DIM, (n,), generator=g)
                sgn = torch.randint(0, 2, (n,), generator=g).float() * 2 - 1
                m["tables"][key] = (idx.to(x.device), sgn.to(x.device))
            idx, sgn = m["tables"][key]
            out.index_add_(1, idx, f * sgn)
    return out.cpu().numpy().astype(np.float32)


def lpips_exact(a, b):
    """Exact LPIPS between two batches of equal length (B,3,S,S) in [0,1]."""
    with torch.no_grad():
        la = _lpips_layers(a)
        lb = _lpips_layers(b)
        return sum(((p - q) ** 2).sum(1) for p, q in zip(la, lb)).cpu().numpy()
