"""One call computes every feature for a batch, locally or on a remote worker (same code)."""

import io
import json
import urllib.request

import numpy as np
import torch

from . import config, embed, stats

PATCH_SPACE = "dino_norm"


def to_tensor(arrs: list[np.ndarray]) -> torch.Tensor:
    x = torch.from_numpy(np.stack(arrs)).permute(0, 3, 1, 2).float() / 255.0
    return x.to(config.device())


def compute_local(arrs: list[np.ndarray], spaces: list[str], want_stats=True, want_patches=True) -> dict:
    with config.GPU_LOCK:
        return _compute_local(arrs, spaces, want_stats, want_patches)


def _compute_local(arrs, spaces, want_stats=True, want_patches=True):
    x = to_tensor(arrs)
    out = {"stats": stats.compute(x) if want_stats else None, "emb": {}, "patches": None}
    if "palette" in spaces:
        out["emb"]["palette"] = stats.palette(x)
    if "clip" in spaces:
        out["emb"]["clip"] = embed.clip_image(x)
    if "dino" in spaces:
        out["emb"]["dino"], p = embed.dino(x, patches=want_patches and PATCH_SPACE == "dino")
        if p is not None:
            out["patches"] = p
    if "dino_norm" in spaces:
        out["emb"]["dino_norm"], p = embed.dino(x, normalise_levels=True, patches=want_patches and PATCH_SPACE == "dino_norm")
        if p is not None:
            out["patches"] = p
    if "lpips" in spaces:
        out["emb"]["lpips"] = embed.lpips_sketch(x)
    return out


def pack(res: dict) -> bytes:
    buf = io.BytesIO()
    arrays = {f"emb__{k}": v for k, v in res["emb"].items()}
    if res["patches"] is not None:
        arrays["patches"] = res["patches"]
    arrays["stats_json"] = np.frombuffer(json.dumps(res["stats"]).encode(), dtype=np.uint8)
    np.savez(buf, **arrays)
    return buf.getvalue()


def unpack(blob: bytes) -> dict:
    z = np.load(io.BytesIO(blob))
    res = {"stats": json.loads(z["stats_json"].tobytes().decode()), "emb": {}, "patches": None}
    for k in z.files:
        if k.startswith("emb__"):
            res["emb"][k[5:]] = z[k]
    if "patches" in z.files:
        res["patches"] = z["patches"]
    return res


def compute(arrs: list[np.ndarray], spaces: list[str], want_stats=True, want_patches=True) -> dict:
    """want_stats/want_patches=False skips that work locally; a remote worker always returns both."""
    if not config.WORKER:
        return compute_local(arrs, spaces, want_stats, want_patches)
    buf = io.BytesIO()
    np.savez_compressed(buf, images=np.stack(arrs))
    req = urllib.request.Request(
        f"{config.WORKER}/worker/features?spaces={','.join(spaces)}",
        data=buf.getvalue(),
        headers={"Content-Type": "application/octet-stream"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=600) as r:
        return unpack(r.read())
