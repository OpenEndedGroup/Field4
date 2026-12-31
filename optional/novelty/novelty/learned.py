"""Scores learned from the user's own picks: learned.<name>, 0..1.

The examples are images liked and disliked under a name (table `labels`) and the landmarks of saved
targets. The model is a logistic regression on the embeddings and measures already computed for every
image, so it trains in well under a second and is trained again whenever the examples or the corpus change.

A head is plain numbers (see `train`), so it travels in a target package and scores new images without
the corpus. The held-out check leaves near-duplicates of an example out together with it, and picks the
regularisation inside each fold, so it says how the score does on pictures it has not seen.
"""

import hashlib
import json
import re
import time
import warnings

import numpy as np

from . import config, db
from .stats import AXES
from .store import STORE

DEFAULT = "like"
DEFAULT_SPACES = ["dino_norm", "dino", "clip"]
MEASURES = [a for a in AXES if a != "aspect" and not a.startswith("score.")]  # what `stats` stands for
C_GRID = (0.003, 0.03, 0.3, 3.0)
BACKGROUND = 400        # corpus images standing in for "nothing special"
TWIN = 0.03             # dino distance under which two images count as the same picture

_NAME = re.compile(r"[A-Za-z][A-Za-z0-9_]{0,39}")
_heads: dict[str, tuple] = {}  # name -> (state it was trained on, head or None, why not)


# ---------------------------------------------------------------- examples

def check_name(name) -> str:
    if not _NAME.fullmatch(name or ""):
        raise ValueError("a learned score's name is letters, digits and _, starting with a letter")
    return name


def label(name: str, ids, w: int):
    """Mark images as liked (1), disliked (-1) or neither (0) under a name."""
    check_name(name)
    if w not in (1, 0, -1):
        raise ValueError("w is 1, -1 or 0")
    ids = [int(i) for i in ids]
    for i in ids:
        STORE.index_of(i)  # KeyError for an image that isn't here
    c = db.conn()
    if w:
        c.executemany("INSERT OR REPLACE INTO labels(name, image, w, t) VALUES (?,?,?,?)", [(name, i, w, time.time()) for i in ids])
    else:
        c.executemany("DELETE FROM labels WHERE name=? AND image=?", [(name, i) for i in ids])
    c.commit()


def labels(name: str) -> dict[int, int]:
    return {r["image"]: r["w"] for r in db.q("SELECT image, w FROM labels WHERE name=? ORDER BY image", (name,))}


def definition(name: str) -> dict:
    """{spaces, axes, targets}: the inputs, and which saved targets' landmarks count as examples ("all" or ids)."""
    r = db.q("SELECT def FROM learned WHERE name=?", (name,))
    return {"spaces": None, "axes": ["stats"], "targets": "all" if name == DEFAULT else [], **(json.loads(r[0]["def"]) if r else {})}


def define(name: str, **changes):
    check_name(name)
    d = {**definition(name), **{k: v for k, v in changes.items() if v is not None}}
    if d["spaces"] is not None and (bad := [s for s in d["spaces"] if s not in STORE.emb]):
        raise ValueError(f"no embedding space {', '.join(bad)}")
    if bad := [a for a in d["axes"] if a != "stats" and a not in AXES]:
        raise ValueError(f"cannot learn from {', '.join(bad)}: axes are 'stats' (all the measures), single measures, or score.<pack>")
    if not d["axes"] and d["spaces"] == []:
        raise ValueError("nothing to learn from")
    db.x("INSERT OR REPLACE INTO learned(name, def) VALUES (?,?)", (name, json.dumps(d)))


def forget(name: str):
    db.x("DELETE FROM labels WHERE name=?", (name,))
    db.x("DELETE FROM learned WHERE name=?", (name,))


def names() -> list[str]:
    out = {r["name"] for r in db.q("SELECT DISTINCT name FROM labels UNION SELECT name FROM learned")}
    if any(t.get("landmarks") for t in db.targets()):
        out.add(DEFAULT)
    return sorted(out)


def examples(name: str) -> tuple[dict[int, int], int]:
    """({image: 1 | -1}, how many of them came from target landmarks). A like or dislike outranks a landmark."""
    here = set(STORE.ids.tolist())
    d, out = definition(name), {}
    for t in db.targets():
        if d["targets"] == "all" or t["id"] in d["targets"]:
            for l in t.get("landmarks") or []:
                out[l["id"]] = 1 if l.get("w", 1) > 0 else -1
    own = labels(name)
    n_landmarks = sum(i in here and i not in own for i in out)
    return {i: w for i, w in sorted({**out, **own}.items()) if i in here}, n_landmarks


# ---------------------------------------------------------------- features

def _inputs(name):
    d = definition(name)
    spaces = [s for s in (DEFAULT_SPACES if d["spaces"] is None else d["spaces"]) if s in STORE.emb]
    axes = []
    for a in d["axes"]:
        axes += MEASURES if a == "stats" else [a]
    num = STORE.table()["num"]
    return spaces, [a for a in dict.fromkeys(axes) if a in num]


def _measure_block(num, axes, mean, sd):
    """(N, len(axes)): z-scored, clipped, and scaled so the block weighs as much as one embedding."""
    z = (np.stack([np.asarray(num[a], np.float32) for a in axes], 1) - mean) / sd
    return np.nan_to_num(np.clip(z, -6, 6)) / np.sqrt(len(axes))


def _features(spaces, axes):
    """The corpus as one matrix, with what is needed to do the same to an image outside it. Every block is
    centred on the corpus and scaled to unit mean square length; a missing value sits at the corpus mean."""
    blocks, norm = [], {"spaces": {}, "axes": axes}
    for s in spaces:
        X = STORE.emb[s]
        mean = np.nanmean(X, 0)
        scale = float(np.sqrt(np.nanmean(((X - mean) ** 2).sum(1)))) + 1e-8
        blocks.append(np.nan_to_num((X - mean) / scale))
        norm["spaces"][s] = {"mean": mean.astype(np.float32), "scale": scale}
    if axes:
        num = STORE.table()["num"]
        cols = np.stack([num[a] for a in axes], 1)
        with warnings.catch_warnings():
            warnings.simplefilter("ignore", RuntimeWarning)  # an axis nobody has a value on
            norm["mean"], norm["sd"] = np.nan_to_num(np.nanmean(cols, 0)), np.nan_to_num(np.nanstd(cols, 0)) + 1e-9
        blocks.append(_measure_block(num, axes, norm["mean"], norm["sd"]))
    return np.concatenate(blocks, 1).astype(np.float32), norm


# ---------------------------------------------------------------- training

def _fit(X, y, w, C):
    from sklearn.linear_model import LogisticRegression
    return LogisticRegression(C=C, max_iter=500).fit(X, y, sample_weight=w)


def _auc(pos, neg):
    """How often a positive outranks a negative; ties count half."""
    d = np.asarray(pos)[:, None] - np.asarray(neg)[None, :]
    return float((d > 0).mean() + 0.5 * (d == 0).mean())


def _look():
    """Unit vectors to tell twins by, or None without a space for it."""
    s = next((s for s in ("dino", "dino_norm", "clip") if s in STORE.emb), None)
    return None if s is None else np.nan_to_num(STORE.emb[s])


def _groups(rows, y):
    """Examples that are the same picture, with the same verdict, share a group: they are held out together."""
    from scipy.sparse.csgraph import connected_components
    V = _look()
    if V is None:
        return np.arange(len(rows))
    twins = (1 - V[rows] @ V[rows].T < TWIN) & (y[:, None] == y[None, :])
    return connected_components(twins, directed=False)[1]


def _background(rows, y):
    """Corpus images standing in for the unremarkable: a fixed sample, without examples or twins of a like."""
    free = np.ones(len(STORE.ids), bool)
    free[rows] = False
    V = _look()
    if V is not None:
        free &= ~(1 - V @ V[rows[y == 1]].T < TWIN).any(1)
    free = np.flatnonzero(free)
    return np.sort(np.random.default_rng(0).choice(free, min(BACKGROUND, len(free)), replace=False))


class _Problem:
    """The examples plus the background. The background is a weak negative: as a whole it weighs as much as
    the likes when there are no dislikes, and a quarter of that when there are."""

    def __init__(self, X, rows, y, background):
        self.X, self.y, self.B = X[rows], y, X[background]
        self.groups = _groups(rows, y)

    def fit(self, idx, bg, C):
        y = self.y[idx]
        n1, n0 = (y == 1).sum(), (y == 0).sum()
        w = np.where(y == 1, 1.0, n1 / max(1, n0))
        wb = np.full(len(bg), n1 * (0.25 if n0 else 1.0) / max(1, len(bg)))
        return _fit(np.concatenate([self.X[idx], self.B[bg]]), np.concatenate([y, np.zeros(len(bg), int)]), np.concatenate([w, wb]), C)

    def folds(self, idx, most=5):
        """How many folds these examples support: each must hold out a like, and a dislike when those are judged."""
        n1, n0 = (len(np.unique(self.groups[idx][self.y[idx] == c])) for c in (1, 0))
        return min(most, n1, n0 if n0 >= 3 else most)

    def held_out(self, idx, bg, C, most=5, seed=0):
        """AUC on examples (and background) that the scoring model saw neither themselves nor as twins, averaged
        over folds: likes against dislikes, or against the background when there are fewer than 3 of those.
        C None: chosen again inside every fold."""
        k = self.folds(idx, most)
        if k < 2:
            return np.nan
        y, g = self.y[idx], self.groups[idx]
        rng = np.random.default_rng(seed)
        fold = np.zeros(len(idx), int)
        for c in (0, 1):
            for j, x in enumerate(rng.permutation(np.unique(g[y == c]))):
                fold[g == x] = j % k
        bfold = rng.permutation(len(bg)) % k
        judged = len(np.unique(g[y == 0])) >= 3
        got, weight = [], []
        for j in range(k):
            tr, te, btr, bte = idx[fold != j], idx[fold == j], bg[bfold != j], bg[bfold == j]
            m = self.fit(tr, btr, self.choose(tr, btr) if C is None else C)
            v, yt = m.decision_function(self.X[te]), self.y[te]
            neg = v[yt == 0] if judged else m.decision_function(self.B[bte]) if len(bte) else []
            if (yt == 1).any() and len(neg):
                got.append(_auc(v[yt == 1], neg))
                weight.append((yt == 1).sum())
        return float(np.average(got, weights=weight)) if got else np.nan

    def choose(self, idx, bg):
        """The strongest regularisation that does about as well as any, by cross-validation on idx."""
        got = [self.held_out(idx, bg, C, most=3) for C in C_GRID]
        if not np.isfinite(got).any():
            return C_GRID[1]
        return next(c for c, a in zip(C_GRID, got) if a >= np.nanmax(got) - 0.005)


def _state(name):
    return STORE.version, json.dumps([definition(name), examples(name)], sort_keys=True)


def head(name: str) -> dict | None:
    """The trained head for a name, training it if anything it rests on has changed. None: too few examples."""
    return _get(name)[1]


def _get(name):
    with config.GPU_LOCK:  # the only lock here: callers may already hold it
        st = _state(name)
        got = _heads.get(name)
        if got is None or got[0] != st:
            h, why = train(name)
            got = _heads[name] = (st, h, why)
        return got


def train(name: str) -> tuple[dict | None, str]:
    t0 = time.time()
    ex, n_lm = examples(name)
    n1, n0 = sum(w > 0 for w in ex.values()), sum(w < 0 for w in ex.values())
    counts = {"likes": n1, "dislikes": n0, "from_landmarks": n_lm}
    if n1 < 2:
        return None, "needs 2 likes"
    spaces, axes = _inputs(name)
    if not spaces and not axes:
        return None, "none of its inputs are computed"
    X, norm = _features(spaces, axes)
    rows = np.array([STORE.index_of(i) for i in ex])
    y = np.array([int(w > 0) for w in ex.values()])
    background = _background(rows, y)
    if not n0 and not len(background):
        return None, "needs something to compare with"
    P = _Problem(X, rows, y, background)
    everyone, bg = np.arange(len(rows)), np.arange(len(background))
    C = P.choose(everyone, bg)
    m = P.fit(everyone, bg, C)
    coef, at, h = m.coef_[0].astype(np.float32), 0, {"name": name, "spaces": {}, "axes": axes, "intercept": float(m.intercept_[0])}
    for s in spaces:
        d = len(norm["spaces"][s]["mean"])
        h["spaces"][s] = {**norm["spaces"][s], "coef": coef[at:at + d]}
        at += d
    if axes:
        h.update(mean=norm["mean"], sd=norm["sd"], coef=coef[at:])
    logit = X @ coef + h["intercept"]
    h["logit"] = logit
    h["report"] = {**counts, **_check(P, everyone, bg, rows, background), "C": C, "spaces": spaces, "axes": definition(name)["axes"], "seconds": round(time.time() - t0, 2)}
    return h, ""


def _check(P, everyone, bg, rows, background):
    """Held-out AUC over three shuffles, with the AUC of the fixed `interest` on the same question."""
    judged = len(np.unique(P.groups[P.y == 0])) >= 3
    out = {"auc": None, "against": "dislikes" if judged else "corpus"}
    if len(np.unique(P.groups[P.y == 1])) < 3:
        return out
    got = [P.held_out(everyone, bg, None, seed=seed) for seed in range(3)]
    if np.isfinite(got).any():
        out["auc"] = round(float(np.nanmean(got)), 3)
    v = interest()
    if v is not None and (judged or len(background)):
        v = np.nan_to_num(v)
        out["interest_auc"] = round(_auc(v[rows[P.y == 1]], v[rows[P.y == 0]] if judged else v[background]), 3)
    return out


def interest():
    """The default `interest`: (1 - boring) * rank(nov.dino_norm), or the first space there is."""
    spaces = STORE.spaces()
    s = "dino_norm" if "dino_norm" in spaces else next(iter(spaces), None)
    if s is None:
        return None
    with config.GPU_LOCK:
        nv = STORE.novelty(s)[0]
    r = np.argsort(np.argsort(np.nan_to_num(nv, nan=-np.inf))) / max(1, len(nv) - 1)
    return (1 - np.nan_to_num(STORE.table()["num"].get("boring", np.zeros(len(nv))))) * r


# ---------------------------------------------------------------- use

def sigmoid(v):
    return 1 / (1 + np.exp(-np.clip(np.asarray(v, np.float64), -40, 40)))


def column(name: str) -> np.ndarray | None:
    """learned.<name> for every image."""
    h = head(name)
    return None if h is None else sigmoid(h["logit"])


def columns() -> dict[str, np.ndarray]:
    return {f"learned.{n}": c for n in names() if (c := column(n)) is not None}


def apply(h: dict, emb: dict, measures: list[dict]) -> np.ndarray:
    """The head's logit for images outside the corpus: emb[space] (N, dim), measures one dict per image."""
    out = np.full(len(measures), h["intercept"], np.float64)
    for s, b in h["spaces"].items():
        out += np.nan_to_num((emb[s] - b["mean"]) / b["scale"]) @ b["coef"]
    if h["axes"]:
        num = {a: [np.nan if m.get(a) is None else m[a] for m in measures] for a in h["axes"]}
        out += _measure_block(num, h["axes"], np.asarray(h["mean"]), np.asarray(h["sd"])) @ h["coef"]
    return out


def meaning(name: str):
    r = report(name)
    auc = f", held-out AUC {r['auc']:.2f} against {'the dislikes' if r['against'] == 'dislikes' else 'the corpus'}" if r.get("auc") is not None else ""
    return f"learned from {r['likes']}+ {r['dislikes']}−{auc}", "less like your picks", "more like your picks"


def revision() -> str:
    """Moves when any label, definition or saved target does, so an open page knows to ask again."""
    r = db.q("SELECT (SELECT COUNT(*) || '/' || COALESCE(MAX(t),0) FROM labels) || '|' || (SELECT COALESCE(GROUP_CONCAT(name||def),'') FROM learned)"
             " || '|' || (SELECT COUNT(*) || '/' || COALESCE(MAX(updated),0) FROM targets) AS r")[0]["r"]
    return hashlib.sha1(r.encode()).hexdigest()[:12]


def report(name: str) -> dict:
    ex, n_lm = examples(name)
    _, h, why = _get(name)
    d = definition(name)
    base = {"name": name, "axis": f"learned.{name}", "targets": d["targets"], "labels": labels(name)}
    if h is None:
        return {**base, "likes": sum(w > 0 for w in ex.values()), "dislikes": sum(w < 0 for w in ex.values()),
                "from_landmarks": n_lm, "auc": None, "axes": d["axes"], "spaces": _inputs(name)[0], "waiting": why}
    return {**base, **h["report"]}
