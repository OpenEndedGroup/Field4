"""Scoring one image's measures against an exported target package. No torch, no corpus."""

import json
from pathlib import Path

import numpy as np

from .axes import COSINE, SPACES, reference_space


NO_VALUE = 3.0  # what a range costs an image that has no value on its axis, in σ
DEFAULT_MIX = {"sim": 1.0, "ranges": 1.0, "text": 0.5, "learned": 0.0}


def complete(spec: dict) -> dict:
    """A spec with what packages from before learned scores and packs leave out."""
    return {"heads": {}, "packs": {}, "learned": "like", **spec, "mix": {**DEFAULT_MIX, **spec["mix"]}}


def wanted(spec: dict) -> list[str]:
    """The learned scores a package's own score depends on."""
    n = {a[8:] for a in spec["ranges"] if a.startswith("learned.")}
    if spec["mix"].get("learned"):
        n.add(spec["learned"])
    return [x for x in spec["heads"] if x in n]


def needs(spec: dict, heads=None) -> tuple[set, set]:
    """(built-in spaces, packs) a package's score reads, for the given learned scores (default: all it holds).
    The spaces: its own for the landmarks, CLIP for words, and each learned score's."""
    norm = spec["normalisation"]
    spaces = ({spec["space"]} if norm.get("sim") else set()) | ({"clip"} if spec.get("text") and norm.get("text") else set())
    axes = set(spec["ranges"]) & set(spec["axes"])
    for h in spec["heads"] if heads is None else heads:
        spaces |= set(spec["heads"][h]["spaces"])
        axes |= set(spec["heads"][h]["axes"])
    builtin = spaces & {*SPACES, "stats"}
    return builtin, (spaces - builtin) | {a[6:] for a in axes if a.startswith("score.")}


def reference_axes(spec: dict) -> dict[str, str]:
    """{nov.<space> or front.<space>: space} for the ranges that are distances to a reference set. The package holds
    none, so needs() leaves them out: whoever has a set puts the distances among an image's measures."""
    return {a: s for a in spec["ranges"] if a in spec["axes"] and (s := reference_space(a))}


# ---------------------------------------------------------------- learned scores, applied (learned.py trains them)

def sigmoid(v):
    return 1 / (1 + np.exp(-np.clip(np.asarray(v, np.float64), -40, 40)))


def measure_block(num, axes, mean, sd):
    """(N, len(axes)): z-scored, clipped, and scaled so the block weighs as much as one embedding."""
    z = (np.stack([np.asarray(num[a], np.float32) for a in axes], 1) - mean) / sd
    return np.nan_to_num(np.clip(z, -6, 6)) / np.sqrt(len(axes))


def head_of(spec: dict, vectors: dict, n: str) -> dict:
    """The learned score `n` a package carries, as learned.train made it."""
    h = spec["heads"][n]
    return {**h, "coef": np.asarray(h.get("coef", []), np.float64),
            "spaces": {s: {"scale": c, "mean": vectors[f"learned/{n}/{s}/mean"], "coef": vectors[f"learned/{n}/{s}/coef"]}
                       for s, c in h["spaces"].items()}}


def apply_head(h: dict, emb: dict, measures: list[dict]) -> np.ndarray:
    """The head's logit for images outside the corpus: emb[space] (N, dim), measures one dict per image."""
    out = np.full(len(measures), h["intercept"], np.float64)
    for s, b in h["spaces"].items():
        out += np.nan_to_num((emb[s] - b["mean"]) / b["scale"]) @ b["coef"]
    if h["axes"]:
        num = {a: [np.nan if m.get(a) is None else m[a] for m in measures] for a in h["axes"]}
        out += measure_block(num, h["axes"], np.asarray(h["mean"]), np.asarray(h["sd"])) @ h["coef"]
    return out


# ---------------------------------------------------------------- the score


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
    """The ranges an image misses, worst first. One whose axis is in neither spec_axes nor st is not scored."""
    rep = []
    for axis, (lo, hi) in ranges.items():
        if axis not in st or axis not in spec_axes:
            continue
        v, info = st[axis], spec_axes[axis]
        sd = info.get("std", 1.0)
        if v is None or not np.isfinite(v):
            rep.append({"axis": axis, "value": None, "miss_sigma": NO_VALUE, "need": f"a value on {axis}"})
        elif v < lo:
            rep.append({"axis": axis, "value": v, "miss_sigma": (lo - v) / sd, "need": info.get("high", f"higher {axis}")})
        elif v > hi:
            rep.append({"axis": axis, "value": v, "miss_sigma": (v - hi) / sd, "need": info.get("low", f"lower {axis}")})
    rep.sort(key=lambda r: -r["miss_sigma"])
    return rep


def advice(misses: list[dict], ranges, unscored) -> str:
    if misses:
        return join([f"{m['need']} ({m['miss_sigma']:.1f}σ)" for m in misses[:4]])
    if not unscored:
        return "within every range"
    return "no range scored" if len(unscored) == len(ranges) else "within the ranges scored"


def score_measures(spec: dict, vectors: dict, st: dict, emb: dict, heads: dict | None = None) -> dict:
    """spec: from load_spec. st: axis -> value, packs' score.<name> included; emb: space -> (D,) vector, for all
    that needs() names. heads: the learned scores to compute (name -> head_of); default, those the score depends on."""
    space, mix = spec["space"], spec["mix"]
    heads = {n: head_of(spec, vectors, n) for n in wanted(spec)} if heads is None else heads
    logits = {n: float(apply_head(h, {s: emb[s][None] for s in h["spaces"]}, [st])[0]) for n, h in heads.items()}
    st = {**st, **{f"learned.{n}": float(sigmoid(v)) for n, v in logits.items()}}
    r = {"stats": st, "components": {}, "scores": {a: v for a, v in st.items() if a.startswith(("learned.", "score."))}}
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
    r["unscored"] = [a for a in spec["ranges"] if a not in st or a not in spec["axes"]]
    if len(r["unscored"]) < len(spec["ranges"]):
        pen = sum(x["miss_sigma"] for x in rep)
        r["components"]["ranges"] = -pen
        total += mix["ranges"] * -pen
    if spec.get("text") and "text" in vectors and spec["normalisation"].get("text"):
        s = float((vectors["text"] @ emb["clip"] * vectors["text_w"]).sum())
        mu, sd = spec["normalisation"]["text"]
        r["components"]["text"] = (s - mu) / sd
        total += mix["text"] * r["components"]["text"]
    if mix["learned"] and spec["learned"] in logits:
        mu, sd = spec["heads"][spec["learned"]]["logit"]
        r["components"]["learned"] = (logits[spec["learned"]] - mu) / sd
        total += mix["learned"] * r["components"]["learned"]
    r["score"] = total
    r["misses"] = rep
    r["advice"] = advice(rep, spec["ranges"], r["unscored"])
    return r


def load_spec(d: Path):
    spec = json.loads((d / "target.json").read_text())
    with np.load(d / "vectors.npz") as z:
        return complete(spec), {k: z[k] for k in z.files}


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
