"""Thumbnail atlases: every image as a tile in a few sizes, packed into square JPEG pages.

The map and xy views draw thousands of images with WebGL from these pages instead of one <img>
per thumbnail. Row k of the corpus table is slot k, so a page holds a run of consecutive rows. A
page is named by a hash of the ids in it, which makes its URL immutable: ingest only ever appends
rows, so only the last page of each tier changes, and removals simply produce new names.
"""

import hashlib
import threading

import numpy as np
from PIL import Image

from . import config
from .store import STORE

PAGE = 2048          # page side in pixels (a WebGL texture-array layer)
TILES = (32, 128)    # tile sides: far and near levels of detail
_locks: dict = {}
_guard = threading.Lock()


def _dir(tile):
    d = config.CACHE / "atlas" / str(tile)
    d.mkdir(parents=True, exist_ok=True)
    return d


def per_page(tile):
    return (PAGE // tile) ** 2


def page_ids(tile, k, ids=None):
    ids = STORE.ids if ids is None else ids
    n = per_page(tile)
    return [int(i) for i in ids[k * n:(k + 1) * n]]


def page_hash(tile, ids):
    return hashlib.sha1(f"{tile}:{','.join(map(str, ids))}".encode()).hexdigest()[:12]


def index(tile):
    """What the client needs: page urls and each row's aspect (rows in table order)."""
    ids = STORE.ids.copy()
    n = per_page(tile)
    pages = []
    for k in range((len(ids) + n - 1) // n):
        pages.append(f"/atlas/{tile}/{k}/{page_hash(tile, page_ids(tile, k, ids))}.jpg")
    asp = STORE.table()["num"].get("aspect")
    aspect = [1.0] * len(ids) if asp is None else [float(a) if np.isfinite(a) and a > 0 else 1.0 for a in asp]
    return {"tile": tile, "page": PAGE, "cols": PAGE // tile, "per_page": n, "pages": pages, "aspect": aspect, "n": len(ids)}


def page_file(tile, k, h):
    """Path of a page image, building it if needed. None if the hash no longer matches the corpus."""
    ids = page_ids(tile, k)
    if not ids or page_hash(tile, ids) != h:
        return None
    path = _dir(tile) / f"{k}_{h}.jpg"
    if path.exists():
        return path
    with _guard:
        lock = _locks.setdefault((tile, k, h), threading.Lock())
    with lock:  # one build per page, however many requests arrive
        if path.exists():
            return path
        cols = PAGE // tile
        sheet = Image.new("RGB", (PAGE, PAGE), (0, 0, 0))
        for j, i in enumerate(ids):
            p = config.THUMBS / f"{i}.jpg"
            if not p.exists():
                continue
            try:
                im = Image.open(p)
                im.draft("RGB", (tile * 2, tile * 2))  # let the JPEG decoder downscale
                im = im.convert("RGB")
                im.thumbnail((tile, tile), Image.LANCZOS)
            except Exception:
                continue
            sheet.paste(im, ((j % cols) * tile, (j // cols) * tile))  # top-left of its cell
        tmp = path.with_suffix(".tmp")
        sheet.save(tmp, "JPEG", quality=84, optimize=True)
        tmp.replace(path)
        for old in _dir(tile).glob(f"{k}_*.jpg"):  # earlier versions of this page
            if old != path:
                old.unlink(missing_ok=True)
        return path


def prebuild(progress=None):
    """Build the far tier ahead of time so the first map view is immediate."""
    idx = index(TILES[0])
    for k, url in enumerate(idx["pages"]):
        page_file(TILES[0], k, url.rsplit("/", 1)[1][:-4])
        if progress:
            progress(k + 1, len(idx["pages"]))
