"""Scoring one image's measures against an exported target package. No torch, no corpus."""

import json
from pathlib import Path

import numpy as np

from .axes import COSINE


def spaces_needed(spec: dict) -> list[str]:
    """The embedding spaces a package's score reads: its own space for the landmarks, CLIP for words."""
    norm = spec["normalisation"]
    return sorted(({spec["space"]} if norm.get("sim") else set()) | ({"clip"} if spec.get("text") and norm.get("text") else set()))


def distance(space: str, e: np.ndarray, P: np.ndarray) -> np.ndarray:
    """(M,D) x (N,D) -> (M,N), in the units STORE.dist_to uses: 1-cos, squared L2 (lpips) or L2 (stats)."""
    e, P = np.atleast_2d(e).astype(np.float32), np.atleast_2d(P).astype(np.float32)
    if space in COSINE:
        return 1 - e @ P.T
    d2 = np.maximum(0, (e * e).sum(1)[:, None] + (P * P).sum(1)[None] - 2 * e @ P.T)
    return d2 if space == "lpips" else np.sqrt(d2)


def join(xs) -> str:
    xs = list(xs)
    if len(xs) <= 1:
        return "".join(xs)
    return ", ".join(xs[:-1]) + " and " + xs[-1]


def range_report(spec_axes, ranges, st: dict) -> list[dict]:
    rep = []
    for axis, (lo, hi) in ranges.items():
        v = st.get(axis)
        if v is None:
            continue
        info = spec_axes.get(axis) or {}
        sd = info.get("std", 1.0)
        if v < lo:
            rep.append({"axis": axis, "value": v, "miss_sigma": (lo - v) / sd, "need": info.get("high", f"higher {axis}")})
        elif v > hi:
            rep.append({"axis": axis, "value": v, "miss_sigma": (v - hi) / sd, "need": info.get("low", f"lower {axis}")})
    rep.sort(key=lambda r: -r["miss_sigma"])
    return rep


def score_measures(spec: dict, vectors: dict, st: dict, emb: dict) -> dict:
    """st: axis -> value; emb: space -> (D,) vector, for each of spaces_needed(spec)."""
    space, mix = spec["space"], spec["mix"]
    r = {"stats": st, "components": {}}
    total = 0.0
    if f"{space}__pos" in vectors and spec["normalisation"].get("sim"):
        d = distance(space, emb[space], vectors[f"{space}__pos"]).mean()
        if f"{space}__neg" in vectors:
            d = d - 0.5 * distance(space, emb[space], vectors[f"{space}__neg"]).mean()
        mu, sd = spec["normalisation"]["sim"]
        z = (float(-d) - mu) / sd
        r["components"]["sim"] = z
        total += mix["sim"] * z
    rep = range_report(spec["axes"], spec["ranges"], st)
    if spec["ranges"]:
        pen = sum(x["miss_sigma"] for x in rep)
        r["components"]["ranges"] = -pen
        total += mix["ranges"] * -pen
    if spec.get("text") and "text" in vectors and spec["normalisation"].get("text"):
        s = float((vectors["text"] @ emb["clip"] * vectors["text_w"]).sum())
        mu, sd = spec["normalisation"]["text"]
        r["components"]["text"] = (s - mu) / sd
        total += mix["text"] * r["components"]["text"]
    r["score"] = total
    r["misses"] = rep
    r["advice"] = join([f"{m['need']} ({m['miss_sigma']:.1f}σ)" for m in rep[:4]]) if rep else "within every range"
    return r


def load_spec(d: Path):
    spec = json.loads((d / "target.json").read_text())
    with np.load(d / "vectors.npz") as z:
        return spec, {k: z[k] for k in z.files}


def open_package(path: Path):
    """(spec, vectors) from a package directory or the zip `export` writes beside it."""
    path = Path(path)
    if path.suffix != ".zip":
        return load_spec(path)
    import tempfile
    import zipfile
    with tempfile.TemporaryDirectory() as tmp:
        zipfile.ZipFile(path).extractall(tmp)
        return load_spec(Path(tmp))
