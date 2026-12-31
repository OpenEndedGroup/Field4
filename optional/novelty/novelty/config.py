import os
from pathlib import Path

# $NOVELTY_DATA, else ./data beside the package when it exists (a standalone checkout), else ~/.field4/novelty
# (the copy in Field's optional/novelty keeps its corpus out of the checkout).
_BESIDE = Path(__file__).resolve().parent.parent / "data"
DATA = Path(os.environ.get("NOVELTY_DATA") or (_BESIDE if _BESIDE.is_dir() else Path.home() / ".field4" / "novelty"))
THUMBS = DATA / "thumbs"
IMAGES = DATA / "images"
EMB = DATA / "emb"
EXPORTS = DATA / "exports"
CACHE = DATA / "cache"
DB_PATH = DATA / "novelty.sqlite"

# Remote feature worker, e.g. http://a0:8765 (run `novelty worker` there). Empty = compute locally.
WORKER = os.environ.get("NOVELTY_WORKER", "").rstrip("/")

# Which embedding spaces to compute. "stats" and "palette" need no model weights.
SPACES = [s for s in os.environ.get("NOVELTY_SPACES", "clip,dino,dino_norm,lpips,stats,palette").split(",") if s]

CLIP_MODEL = os.environ.get("NOVELTY_CLIP", "ViT-B-32:laion2b_s34b_b79k")
DINO_MODEL = os.environ.get("NOVELTY_DINO", "vit_small_patch14_dinov2.lvd142m")

THUMB_SIZE = 320
PATCH_GRID = 8  # dino patch tokens pooled to PATCH_GRID x PATCH_GRID per image
IMAGE_EXT = {".png", ".jpg", ".jpeg", ".webp", ".bmp", ".tif", ".tiff"}


def device():
    import torch  # here, not at the top: `novelty find` answers from its cache without loading torch

    pref = os.environ.get("NOVELTY_DEVICE")
    if pref:
        return torch.device(pref)
    if torch.cuda.is_available():
        return torch.device("cuda")
    if torch.backends.mps.is_available():
        return torch.device("mps")
    return torch.device("cpu")


def ensure_dirs():
    for p in (DATA, THUMBS, IMAGES, EMB, EXPORTS, CACHE):
        p.mkdir(parents=True, exist_ok=True)

import threading

GPU_LOCK = threading.RLock()  # one GPU user at a time: ingest chunks and interactive queries interleave
