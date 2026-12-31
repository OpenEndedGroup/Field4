"""Distances to a reference set of images: what `nov.*` and `front.*` are measured against. No torch.

    nov.<space>    mean distance to the 5 nearest reference images
    front.<space>  distance to the nearest one
An image never counts as its own neighbour: reference images with the same content are left out.
"""

import io
import json
import sqlite3
import urllib.error
import urllib.request
from pathlib import Path

import numpy as np

from .axes import K_NOVELTY, STATS_SPACE_AXES
from .targetscore import distance


class Unavailable(RuntimeError):
    pass


def stats_space(m: np.ndarray, mu: np.ndarray, sd: np.ndarray) -> np.ndarray:
    """Raw axis values (rows x axes) -> the `stats` embedding, z-scored with a corpus's mean and deviation."""
    return np.nan_to_num(np.clip((m - mu) / sd, -6, 6)) / np.sqrt(m.shape[1])


def nearest(space, Q, X, q_sha, x_sha, k=K_NOVELTY) -> tuple[np.ndarray, np.ndarray]:
    """(mean distance to the k nearest rows of X, distance to the nearest), for each row of Q; NaN if there are none."""
    ok = ~np.isnan(X).any(1)
    X, x_sha = X[ok], [s for s, o in zip(x_sha, ok) if o]
    if space == "stats" and len(X):
        mu, sd = X.mean(0), X.std(0) + 1e-6
        X, Q = stats_space(X, mu, sd), stats_space(Q, mu, sd)
    where = {}
    for j, s in enumerate(x_sha):
        where.setdefault(s, []).append(j)
    nov, front = np.full(len(Q), np.nan), np.full(len(Q), np.nan)
    for i0 in range(0, len(Q), 1024):
        D = distance(space, Q[i0:i0 + 1024], X) if len(X) else np.zeros((len(Q[i0:i0 + 1024]), 0))
        for i, s in enumerate(q_sha[i0:i0 + 1024]):
            D[i, where.get(s, [])] = np.inf
        if D.shape[1] > k:
            D = np.partition(D, k - 1, axis=1)[:, :k]
        m = np.isfinite(D)
        n = m.sum(1)
        with np.errstate(all="ignore"):
            nov[i0:i0 + 1024] = np.where(n > 0, np.where(m, D, 0).sum(1) / n, np.nan)
            front[i0:i0 + 1024] = np.where(n > 0, D.min(1, initial=np.inf), np.nan)
    return nov, front


def is_corpus(p: Path) -> bool:
    return (p / "novelty.sqlite").is_file()


def read_corpus(data: Path, space: str, model: str, pack=None) -> tuple[list[str], np.ndarray]:
    """(sha1s, vectors) of a novelty data directory, read without opening it for writing. model: what the vectors
    must come from. pack: the pack behind the space, when one adds it."""
    c = sqlite3.connect(f"{(data / 'novelty.sqlite').resolve().as_uri()}?mode=ro", uri=True)
    try:
        rows = c.execute("SELECT id, sha1, stats FROM images ORDER BY id").fetchall()
    finally:
        c.close()
    if space == "stats":
        st = [json.loads(r[2] or "{}") for r in rows]
        return [r[1] for r in rows], np.array([[_num(s.get(a)) for a in STATS_SPACE_AXES] for s in st], np.float32).reshape(len(st), -1)
    sha = {r[0]: r[1] for r in rows}
    ids, mats = [], []
    if pack is not None:
        for f in sorted((data / "scores" / pack.name / pack.key).glob("*.npz")):
            with np.load(f) as z:
                ids.append(z["ids"])
                mats.append(z["values"])
    else:
        d = data / "emb" / space
        mark = d / "model.txt"  # absent in a corpus from before models were recorded
        if mark.is_file() and (its := mark.read_text().strip()) != model:
            raise Unavailable(f"the corpus in {data}: its {space} vectors come from {its}, and these from {model}")
        for f in sorted(d.glob("*.ids.npy")):
            ids.append(np.load(f))
            mats.append(np.load(f.with_name(f.name.replace(".ids.npy", ".npy"))))
    if not ids:
        raise Unavailable(f"the corpus in {data} has no {space} embeddings")
    ids, mat = np.concatenate(ids), np.concatenate(mats)
    keep = [k for k, i in enumerate(ids) if int(i) in sha]
    return [sha[int(ids[k])] for k in keep], mat[keep]


def _num(v):
    return np.nan if v is None else v


# ---------------------------------------------------------------- a running explorer's corpus

def server_images(url: str, timeout=2.0) -> int | None:
    """How many images the explorer at url holds; None when nothing answers there."""
    try:
        with urllib.request.urlopen(f"{url}/api/health", timeout=timeout) as r:
            h = json.loads(r.read())
        return int(h["images"]) if h.get("service") == "novelty" else None
    except (OSError, ValueError, KeyError):
        return None


def ask_server(url: str, space: str, Q: np.ndarray, q_sha: list[str], model: str) -> tuple[np.ndarray, np.ndarray]:
    buf = io.BytesIO()
    np.savez(buf, vectors=Q.astype(np.float32), sha1=np.array(q_sha), space=space, model=model)
    req = urllib.request.Request(f"{url}/api/reference", data=buf.getvalue(), method="POST",
                                 headers={"content-type": "application/octet-stream"})
    try:
        with urllib.request.urlopen(req, timeout=300) as r:
            a = json.loads(r.read())
    except urllib.error.HTTPError as e:
        if e.code in (404, 405):
            raise Unavailable(f"the explorer at {url} is older than `novelty find` and can't be used as a reference; update it") from None
        try:
            why = json.loads(e.read())["error"]
        except (ValueError, KeyError, TypeError):
            why = str(e)
        raise Unavailable(f"the explorer at {url}: {why}") from None
    except OSError as e:
        raise Unavailable(f"the explorer at {url} stopped answering: {e}") from None
    return np.array(a["nov"], float), np.array(a["front"], float)  # null -> nan


def answer(blob: bytes, model_of, corpus) -> dict:
    """The server's side of ask_server. corpus(space) -> (sha1s, raw vectors)."""
    with np.load(io.BytesIO(blob)) as z:
        space, model, Q, q_sha = str(z["space"]), str(z["model"]), z["vectors"], z["sha1"].tolist()
    if model != model_of(space):
        raise Unavailable(f"its {space} vectors come from {model_of(space)}, and these from {model}")
    sha, X = corpus(space)
    if X.shape[1] != Q.shape[1]:
        raise Unavailable(f"its {space} vectors have {X.shape[1]} numbers, and these {Q.shape[1]}")
    nov, front = nearest(space, Q, X, q_sha, sha)
    clean = lambda c: [None if v != v else float(v) for v in c]
    return {"images": len(sha), "nov": clean(nov), "front": clean(front)}
