"""In-memory view of everything: id order, embedding matrices, scalar table, derived novelty."""

import json
import re
import threading
from pathlib import Path

import numpy as np
import torch

from . import config, db, packs
from .embed import model_id
from .features import PATCH_SPACE
from .stats import AXES

COSINE = {"clip", "dino", "dino_norm", "palette"}  # and the embedding packs that say so
K_NOVELTY = 5
# axes that make up the "stats" embedding space (structure + levels/colour, z-scored)
STATS_SPACE_AXES = [a for a in AXES if not a.startswith("boring") and a != "aspect"]


def _space_dir(space: str) -> Path:
    """Where a built-in space's vectors live. model.txt in it names the model they came from; when that is
    not the model in use, the directory is set aside as <space>@<model> and one kept from before returns."""
    want = model_id(PATCH_SPACE if space == "patches" else space)
    slug = lambda m: f"{space}@{re.sub(r'[^A-Za-z0-9._-]+', '-', m)}"
    d = config.EMB / space
    mark = d / "model.txt"
    if d.is_dir() and mark.is_file() and mark.read_text().strip() != want:
        d.rename(config.EMB / slug(mark.read_text().strip()))
    if not d.is_dir() and (config.EMB / slug(want)).is_dir():
        (config.EMB / slug(want)).rename(d)
    d.mkdir(parents=True, exist_ok=True)
    if not mark.is_file():
        mark.write_text(want + "\n")  # new, or from before models were recorded
    return d


def _write(space, batch, ids, mat):
    d = _space_dir(space)
    part = len(list(d.glob(f"{batch:06d}_*.ids.npy")))
    np.save(d / f"{batch:06d}_{part:03d}.ids.npy", ids)
    np.save(d / f"{batch:06d}_{part:03d}.npy", mat)


class Store:
    def __init__(self):
        self.lock = threading.RLock()
        self.version = 0
        self.ids = np.zeros(0, dtype=np.int64)
        self.emb: dict[str, np.ndarray] = {}
        self.patches: np.ndarray | None = None
        self.patch_ids = np.zeros(0, dtype=np.int64)
        self.packs: dict[str, packs.Pack] = {}      # active packs whose results are loaded
        self.scores: dict[str, np.ndarray] = {}     # scalar pack name -> value per image
        self.derived: dict[str, np.ndarray] = {}
        self._table = None
        self._gpu = {}

    # ------------------------------------------------------------ persistence
    def load(self):
        config.ensure_dirs()
        with self.lock:
            per_space = {}
            for space in sorted({d.name.split("@")[0] for d in config.EMB.iterdir() if d.is_dir()}):
                sd = _space_dir(space)
                ids, mats = [], []
                for f in sorted(sd.glob("*.ids.npy")):
                    m = f.with_name(f.name.replace(".ids.npy", ".npy"))
                    if m.exists():
                        ids.append(np.load(f))
                        mats.append(np.load(m))
                if ids:
                    per_space[sd.name] = (np.concatenate(ids), np.concatenate(mats))
            rows = db.q("SELECT id FROM images ORDER BY id")
            self.ids = np.array([r["id"] for r in rows], dtype=np.int64)
            pos = {int(i): k for k, i in enumerate(self.ids)}
            for name in list(self.packs):
                self.drop_pack(name)
            self.emb, self.patches, self.patch_ids = {}, None, np.zeros(0, dtype=np.int64)
            for space, (ids, mat) in per_space.items():
                if space == "patches":
                    order = np.argsort(ids)
                    self.patch_ids = ids[order]
                    self.patches = mat[order]
                    continue
                full = np.full((len(self.ids), mat.shape[1]), np.nan, dtype=np.float32)
                for i, row in zip(ids, mat):
                    if int(i) in pos:
                        full[pos[int(i)]] = row
                self.emb[space] = full
            for p in packs.scan()[0].values():
                ids, values = packs.cached(p)
                if len(ids):
                    self.set_pack(p, ids, values)
            self._changed()

    # ------------------------------------------------------------ packs and refills
    def set_pack(self, pack, ids, values):
        """Load a pack's results, replacing any under its name."""
        with self.lock:
            self.drop_pack(pack.name)
            full = np.full((len(self.ids),) + values.shape[1:], np.nan, np.float32)
            at = np.searchsorted(self.ids, ids)
            ok = at < len(self.ids)
            ok[ok] = self.ids[at[ok]] == ids[ok]
            full[at[ok]] = values[ok]
            if pack.kind == "scalar":
                self.scores[pack.name] = full
                AXES[pack.axis] = pack.meaning
            else:
                self.emb[pack.name] = full
                if pack.cosine:
                    COSINE.add(pack.name)
            self.packs[pack.name] = pack
            self._changed()

    def drop_pack(self, name):
        with self.lock:
            p = self.packs.pop(name, None)
            if p is None:
                return
            if p.kind == "scalar":
                del self.scores[name]
                AXES.pop(p.axis, None)
            else:
                del self.emb[name]
                COSINE.discard(name)
            self._changed()

    def missing(self, space) -> list[int]:
        """Images with no vector in a built-in space."""
        if space == "stats":
            return []
        m = self.emb.get(space)
        gone = np.ones(len(self.ids), bool) if m is None else np.isnan(m[:, 0])
        return self.ids[gone].tolist()

    def fill(self, ids, emb, patches):
        """Vectors computed later for images already here. Call touch() when done."""
        with self.lock:
            at = np.searchsorted(self.ids, ids)
            for space, mat in emb.items():
                _write(space, 0, ids, mat.astype(np.float32))
                old = self.emb.get(space)
                if old is None or old.shape[1] != mat.shape[1]:
                    old = self.emb[space] = np.full((len(self.ids), mat.shape[1]), np.nan, np.float32)
                old[at] = mat
            if patches is not None:
                _write("patches", 0, ids, patches.astype(np.float16))
                keep = ~np.isin(self.patch_ids, ids)
                self.patches = patches.astype(np.float16) if self.patches is None else np.concatenate([self.patches[keep], patches.astype(np.float16)])
                self.patch_ids = np.concatenate([self.patch_ids[keep], ids])
                order = np.argsort(self.patch_ids)
                self.patch_ids, self.patches = self.patch_ids[order], self.patches[order]

    def touch(self):
        with self.lock:
            self._changed()

    def append(self, batch: int, ids: np.ndarray, emb: dict, patches):
        with self.lock:
            for space, mat in emb.items():
                _write(space, batch, ids, mat.astype(np.float32))
            if patches is not None:
                _write("patches", batch, ids, patches.astype(np.float16))
            n0 = len(self.ids)
            self.ids = np.concatenate([self.ids, ids])
            for space, mat in emb.items():
                old = self.emb.get(space)
                if old is None:
                    old = np.full((n0, mat.shape[1]), np.nan, dtype=np.float32)
                self.emb[space] = np.concatenate([old, mat.astype(np.float32)])
            for space in list(self.emb):
                if space not in emb:
                    self.emb[space] = np.concatenate([self.emb[space], np.full((len(ids), self.emb[space].shape[1]), np.nan, np.float32)])
            for name, v in self.scores.items():
                self.scores[name] = np.concatenate([v, np.full(len(ids), np.nan, np.float32)])
            if patches is not None:
                self.patch_ids = np.concatenate([self.patch_ids, ids])
                self.patches = patches.astype(np.float16) if self.patches is None else np.concatenate([self.patches, patches.astype(np.float16)])
            self._changed()

    def remove(self, ids):
        """Forget images (rows + embeddings). Files on disk are left alone."""
        ids = set(int(i) for i in ids)
        with self.lock:
            db.conn().executemany("DELETE FROM images WHERE id=?", [(i,) for i in ids])
            db.conn().executemany("DELETE FROM labels WHERE image=?", [(i,) for i in ids])
            db.conn().commit()
            keep = np.array([int(i) not in ids for i in self.ids])
            self.ids = self.ids[keep]
            for s in self.emb:
                self.emb[s] = self.emb[s][keep]
            for s in self.scores:
                self.scores[s] = self.scores[s][keep]
            if self.patches is not None:
                pk = np.array([int(i) not in ids for i in self.patch_ids])
                self.patch_ids, self.patches = self.patch_ids[pk], self.patches[pk]
            self._changed()

    def _changed(self):
        self.version += 1
        self._table = None
        self._gpu = {}
        self.derived = {}

    # ------------------------------------------------------------ scalar table
    def table(self) -> dict:
        """Columnar: numeric columns (float lists, NaN->None), categorical columns (strings)."""
        with self.lock:
            if self._table is not None:
                return self._table
            rows = db.q("SELECT id, name, path, source, batch, added, width, height, meta, stats, recipe IS NOT NULL AS has_recipe FROM images ORDER BY id")
            n = len(rows)
            num: dict[str, np.ndarray] = {}
            cat: dict[str, list] = {"name": [r["name"] for r in rows], "source": [r["source"] for r in rows]}
            num["batch"] = np.array([r["batch"] for r in rows], dtype=np.float64)
            num["added"] = np.array([r["added"] for r in rows], dtype=np.float64)
            num["width"] = np.array([r["width"] for r in rows], dtype=np.float64)
            num["height"] = np.array([r["height"] for r in rows], dtype=np.float64)
            num["recipe"] = np.array([r["has_recipe"] for r in rows], dtype=np.float64)
            for i, r in enumerate(rows):
                for src in (json.loads(r["stats"] or "{}"), json.loads(r["meta"] or "{}")):
                    for k, v in src.items():
                        if isinstance(v, (int, float)) and not isinstance(v, bool) or v is None:
                            if v is None and k in cat:
                                continue
                            if k in cat:
                                continue
                            col = num.get(k)
                            if col is None:
                                col = num[k] = np.full(n, np.nan)
                            col[i] = np.nan if v is None else v
                        else:
                            col = cat.get(k)
                            if col is None:
                                col = cat[k] = [None] * n
                            col[i] = str(v)
            for name, v in self.scores.items():
                num[f"score.{name}"] = v.astype(np.float64)
            self._table = {"ids": [int(r["id"]) for r in rows], "num": num, "cat": cat}
            return self._table

    def stats_matrix(self, axes=None) -> np.ndarray:
        t = self.table()
        axes = [a for a in (axes or STATS_SPACE_AXES) if a in t["num"]]
        m = np.stack([t["num"][a] for a in axes], 1).astype(np.float32)
        mu = np.nanmean(m, 0)
        sd = np.nanstd(m, 0) + 1e-6
        z = (m - mu) / sd
        return np.nan_to_num(np.clip(z, -6, 6)) / np.sqrt(len(axes))

    # ------------------------------------------------------------ vectors
    def matrix(self, space: str) -> np.ndarray:
        if space == "stats":
            return self.stats_matrix()
        return self.emb[space]

    def spaces(self):
        s = [k for k in self.emb if not np.isnan(self.emb[k]).all()]
        if len(self.ids):
            s.append("stats")
        return s

    def gpu(self, space):
        with self.lock:
            g = self._gpu.get(space)
            if g is None:
                m = np.nan_to_num(self.matrix(space)).astype(np.float32)
                dev = config.device()
                g = torch.from_numpy(m).to(dev)
                self._gpu[space] = g
            return g

    def index_of(self, image_id: int) -> int:
        k = np.searchsorted(self.ids, image_id)
        if k >= len(self.ids) or self.ids[k] != image_id:
            raise KeyError(image_id)
        return int(k)

    def dist_to(self, space: str, q: torch.Tensor) -> torch.Tensor:
        """q: (M,D) -> (M,N) distances. cosine spaces: 1-cos. lpips: squared L2 (= LPIPS units). stats: L2."""
        X = self.gpu(space)
        q = q.to(X.device, X.dtype)
        if space in COSINE:
            return 1 - q @ X.T
        d2 = (q * q).sum(1, keepdim=True) + (X * X).sum(1)[None] - 2 * q @ X.T
        d2 = d2.clamp_min(0)
        return d2 if space == "lpips" else d2.sqrt()

    def novelty(self, space: str) -> tuple[np.ndarray, np.ndarray]:
        """(mean distance to K nearest others, distance to nearest image ingested earlier)."""
        key = f"nov:{space}"
        if key in self.derived:
            return self.derived[key], self.derived[f"front:{space}"]
        X = self.gpu(space)
        n = X.shape[0]
        knn = np.zeros(n, np.float32)
        front = np.full(n, np.nan, np.float32)
        k = min(K_NOVELTY, n - 1)
        if k <= 0:
            return knn, front
        valid = ~np.isnan(self.matrix(space)).any(1)
        bt = torch.from_numpy(self.table()["num"]["batch"].astype(np.float32)).to(X.device)
        bs = 1024
        for i0 in range(0, n, bs):
            D = self.dist_to(space, X[i0:i0 + bs])
            rows = torch.arange(D.shape[0], device=D.device)
            D[rows, rows + i0] = float("inf")
            D[:, torch.from_numpy(~valid).to(D.device)] = float("inf")
            knn[i0:i0 + bs] = D.topk(k, largest=False).values.mean(1).float().cpu().numpy()
            # earlier = from a strictly earlier batch: "did this break new ground when its batch arrived?"
            later = bt[None, :] >= bt[i0:i0 + bs, None]
            D[later] = float("inf")
            m = D.min(1).values.float().cpu().numpy()
            m[~np.isfinite(m)] = np.nan
            front[i0:i0 + bs] = m
        knn[~valid] = np.nan
        front[~valid] = np.nan
        self.derived[key] = knn
        self.derived[f"front:{space}"] = front
        return knn, front


STORE = Store()
