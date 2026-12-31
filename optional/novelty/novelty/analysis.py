"""Layouts, hierarchy, queries. Everything returns per-image columns aligned with STORE.ids."""

import threading
from concurrent.futures import Future

import numpy as np
import torch
from PIL import Image

from . import config, embed
from .progress import task
from .store import COSINE, STORE

_cache: dict = {}
_running: dict[tuple, Future] = {}  # being computed now: later callers wait for the first one's result
_cache_lock = threading.Lock()      # guards both dicts; never held while computing
# UMAP runs Numba's parallel code, whose default threading layer aborts the process when two threads enter it.
_layout_lock = threading.Lock()
DIRECT_LINKAGE_MAX = 3000
MICRO_CLUSTERS = 768


def _cached(key, fn):
    key = (STORE.version,) + key
    with _cache_lock:
        if key in _cache:
            return _cache[key]
        f = _running.get(key)
        first = f is None
        if first:
            f = _running[key] = Future()
    if not first:
        return f.result()
    try:
        v = fn()
    except BaseException as e:
        with _cache_lock:
            del _running[key]
        f.set_exception(e)
        raise
    with _cache_lock:
        for k in [k for k in _cache if k[0] != STORE.version]:
            del _cache[k]
        _cache[key] = v
        del _running[key]
    f.set_result(v)
    return v


def _prep(space):
    X = np.nan_to_num(STORE.matrix(space).astype(np.float32))
    if space in COSINE:
        X = X / (np.linalg.norm(X, axis=1, keepdims=True) + 1e-8)
    return X


# ---------------------------------------------------------------- layouts

def layout(space: str, method: str = "umap", dim: int = 2) -> np.ndarray:
    def run():
        with _layout_lock, task(f"{method} {dim}d · {space}"):
            return _layout(space, method, dim)

    return _cached(("layout", space, method, dim), run)


def _layout(space, method, dim):
    if True:
        X = _prep(space)
        n = len(X)
        if n < 4:
            return np.zeros((n, dim), np.float32)
        if X.shape[1] > 64 and n > 64:
            from sklearn.decomposition import PCA
            Xp = PCA(n_components=min(50, n - 1), random_state=0).fit_transform(X)
        else:
            Xp = X
        if method == "pca":
            from sklearn.decomposition import PCA
            Y = PCA(n_components=dim, random_state=0).fit_transform(X)
        elif method == "tsne":
            from sklearn.manifold import TSNE
            Y = TSNE(n_components=dim, perplexity=min(30, max(2, (n - 1) / 3)), init="pca", random_state=0).fit_transform(Xp)
        else:
            import umap
            metric = "cosine" if space in COSINE else "euclidean"
            Y = umap.UMAP(n_components=dim, n_neighbors=min(15, n - 1), min_dist=0.1, metric=metric,
                          random_state=0, init="random" if n < 10 else "spectral").fit_transform(X if n < 5000 else Xp)
        Y = Y - Y.mean(0)
        Y = Y / (np.quantile(np.abs(Y), 0.98) + 1e-8)
        return Y.astype(np.float32)


# ---------------------------------------------------------------- hierarchy

def emeans(X: np.ndarray, k: int, spherical: bool) -> tuple[np.ndarray, np.ndarray]:
    """e-means (faiss.contrib) in a subprocess (see emeans_worker). Returns (centroids, labels)."""
    import subprocess
    import sys
    import tempfile
    from pathlib import Path
    X = np.ascontiguousarray(X, dtype=np.float32)
    if spherical:
        X = X / (np.linalg.norm(X, axis=1, keepdims=True) + 1e-8)
    with tempfile.TemporaryDirectory() as d:
        src, dst = Path(d) / "x.npy", Path(d) / "out.npz"
        np.save(src, X)
        r = subprocess.run([sys.executable, "-m", "novelty.emeans_worker", str(src), str(int(k)), "1" if spherical else "0", str(dst)],
                           capture_output=True, text=True, cwd=str(Path(__file__).resolve().parent.parent))
        if r.returncode != 0:
            raise RuntimeError(f"e-means failed: {r.stderr.strip().splitlines()[-1] if r.stderr.strip() else r.returncode}")
        z = np.load(dst)
        return z["centroids"], z["labels"].astype(int)


def emeans_tree(space: str) -> dict:
    """e-means clusters as leaves, Ward above them."""
    def run():
        from scipy.cluster.hierarchy import linkage
        X = _prep(space)
        n = len(X)
        k = int(min(256, max(2, n // 4)))
        with task(f"e-means k={k} · {space}", 2) as t:
            C, labels = emeans(X, k, space in COSINE)
            t.update(1)
            used = np.unique(labels)
            remap = -np.ones(k, int)
            remap[used] = np.arange(len(used))
            labels, C = remap[labels], C[used]
            Z = linkage(C, method="ward") if len(C) > 1 else np.zeros((0, 4))
            t.update(2)
        return _tree_from(Z, labels, len(C))

    return _cached(("emeans", space), run)


def _tree_from(Z, leaf_of, nl):
    w = np.bincount(leaf_of, minlength=nl).astype(float)
    nodes, sizes = [], list(w)
    for i, (a, b, h, _) in enumerate(Z):
        a, b = int(a), int(b)
        sizes.append(sizes[a] + sizes[b])
        nodes.append({"id": nl + i, "left": a, "right": b, "height": float(h), "size": int(sizes[-1])})
    return {"leaf_of": np.asarray(leaf_of).tolist(), "n_leaves": nl, "nodes": nodes}


def hierarchy(space: str) -> dict:
    """Ward tree. Leaves are images (small sets) or k-means micro-clusters (large sets).
    Returns leaf_of[image] and nodes [{id, left, right, height, size}] with node ids >= n_leaves internal."""

    def run():
        from scipy.cluster.hierarchy import linkage
        X = _prep(space)
        n = len(X)
        if n < 2:
            return {"leaf_of": [0] * n, "n_leaves": n, "nodes": []}
        if n <= DIRECT_LINKAGE_MAX:
            leaf_of = np.arange(n)
            C = X
            w = np.ones(n)
        else:
            with task(f"e-means micro-clusters · {space}"):
                C, leaf_of = emeans(X, MICRO_CLUSTERS, space in COSINE)
            w = np.bincount(leaf_of, minlength=len(C)).astype(float)
            # micro-clusters that ended up empty get dropped by relabelling
            used = np.flatnonzero(w > 0)
            remap = -np.ones(len(C), int)
            remap[used] = np.arange(len(used))
            leaf_of = remap[leaf_of]
            C, w = C[used], w[used]
        with task(f"ward linkage · {space} ({len(C)})"):
            Z = linkage(C, method="ward") if len(C) > 1 else np.zeros((0, 4))
        nl = len(C)
        nodes = []
        sizes = list(w)
        for i, (a, b, h, _) in enumerate(Z):
            a, b = int(a), int(b)
            sizes.append(sizes[a] + sizes[b])
            nodes.append({"id": nl + i, "left": a, "right": b, "height": float(h), "size": int(sizes[-1])})
        return {"leaf_of": leaf_of.tolist(), "n_leaves": nl, "nodes": nodes}

    return _cached(("hier", space), run)


def tree(space: str, metric: str = "", method: str = "ward") -> dict:
    """Hierarchy for the dendrogram view. No metric + ward: the embedding Ward tree (scales via
    micro-clusters). Otherwise a full distance matrix from the metric language (or the space)."""
    from . import metric as M
    if not metric and method == "ward":
        h = dict(hierarchy(space))
    elif method == "emeans":
        h = dict(emeans_tree(metric if metric in STORE.spaces() else space))
    else:
        expr = metric or space

        def run():
            with task(f"distances · {expr}"), config.GPU_LOCK:
                D = M.evaluate(expr)
            if method == "divisive":
                with task(f"divisive · {expr}", len(D) - 1) as t:
                    return M.divisive(D, t)
            with task(f"{method} linkage · {expr}"):
                return M.agglomerative(D, method)
        h = dict(_cached(("tree", expr, method), run))
    h["order"] = M.leaf_order(h)
    return h


def distance(space: str, ids: list[int], agg: str = "mean") -> np.ndarray:
    X = STORE.gpu(space)
    D = STORE.dist_to(space, X[[STORE.index_of(i) for i in ids]])
    D = D.min(0).values if agg == "min" else D.mean(0)
    return D.float().cpu().numpy()


def flat_clusters(space: str, k: int) -> np.ndarray:
    h = hierarchy(space)
    nl = h["n_leaves"]
    nodes = {n["id"]: n for n in h["nodes"]}
    if not nodes:
        return np.zeros(len(h["leaf_of"]), int)
    frontier = {max(nodes)}
    while len(frontier) < k:
        cand = [f for f in frontier if f >= nl]
        if not cand:
            break
        top = max(cand, key=lambda f: nodes[f]["height"])
        frontier.remove(top)
        frontier |= {nodes[top]["left"], nodes[top]["right"]}
    parent = {}
    for n in nodes.values():
        parent[n["left"]] = n["id"]
        parent[n["right"]] = n["id"]
    label_of_leaf = {}
    order = {f: i for i, f in enumerate(sorted(frontier))}
    for leaf in range(nl):
        x = leaf
        while x not in frontier:
            x = parent[x]
        label_of_leaf[leaf] = order[x]
    return np.array([label_of_leaf[l] for l in h["leaf_of"]])


# ---------------------------------------------------------------- queries

def similar(space: str, positives: list[int], negatives: list[int] = ()) -> np.ndarray:
    """Similarity to the positives (minus to the negatives), higher = closer. Distances sign-flipped."""
    X = STORE.gpu(space)
    pi = [STORE.index_of(i) for i in positives]
    d = STORE.dist_to(space, X[pi]).mean(0)
    if negatives:
        ni = [STORE.index_of(i) for i in negatives]
        d = d - 0.5 * STORE.dist_to(space, X[ni]).mean(0)
    return (-d).float().cpu().numpy()


def text(prompts: list[str], weights=None) -> np.ndarray:
    T = torch.from_numpy(embed.clip_text(prompts))
    w = torch.tensor(weights or [1.0] * len(prompts)).view(-1, 1)
    X = STORE.gpu("clip")
    s = (T.to(X.device) @ X.T) * w.to(X.device)
    return s.sum(0).float().cpu().numpy()


def patch_search(image_id: int, box: list[float]) -> tuple[np.ndarray, list]:
    """box = [x0,y0,x1,y1] in 0..1 of the query image. Slides the selected block of patch cells over
    every image's grid. Returns (score per image, best [x0,y0,x1,y1] per image)."""
    G = config.PATCH_GRID
    if STORE.patches is None:
        raise RuntimeError("no patch tokens stored")
    k = int(np.searchsorted(STORE.patch_ids, image_id))
    q = STORE.patches[k].astype(np.float32).reshape(G, G, -1)
    x0, y0, x1, y1 = box
    c0, c1 = int(np.floor(x0 * G)), max(int(np.ceil(x1 * G)), int(np.floor(x0 * G)) + 1)
    r0, r1 = int(np.floor(y0 * G)), max(int(np.ceil(y1 * G)), int(np.floor(y0 * G)) + 1)
    c1, r1 = min(c1, G), min(r1, G)
    block = q[r0:r1, c0:c1]  # (bh, bw, D)
    bh, bw = block.shape[:2]
    dev = config.device()
    P = torch.from_numpy(STORE.patches).to(dev).float().view(-1, G, G, block.shape[-1])  # (N,G,G,D)
    Q = torch.from_numpy(block.reshape(-1, block.shape[-1])).to(dev)
    S = torch.einsum("ngwd,qd->nqgw", P, Q)  # (N, bh*bw, G, G)
    oh, ow = G - bh + 1, G - bw + 1
    acc = torch.zeros(P.shape[0], oh, ow, device=dev)
    for qi in range(bh * bw):
        dy, dx = divmod(qi, bw)
        acc += S[:, qi, dy:dy + oh, dx:dx + ow]
    acc /= bh * bw
    best = acc.flatten(1).max(1)
    score = best.values.cpu().numpy()
    arg = best.indices.cpu().numpy()
    boxes = []
    for a in arg:
        oy, ox = divmod(int(a), ow)
        boxes.append([ox / G, oy / G, (ox + bw) / G, (oy + bh) / G])
    # align with STORE.ids
    out = np.full(len(STORE.ids), np.nan, np.float32)
    outb = [None] * len(STORE.ids)
    pos = np.searchsorted(STORE.ids, STORE.patch_ids)
    out[pos] = score
    for p, b in zip(pos, boxes):
        outb[p] = b
    return out, outb


def _thumb_tensor(ids):
    arrs = []
    for i in ids:
        im = Image.open(config.THUMBS / f"{i}.jpg").convert("RGB").resize((256, 256), Image.BILINEAR)
        arrs.append(np.asarray(im))
    x = torch.from_numpy(np.stack(arrs)).permute(0, 3, 1, 2).float() / 255
    return x.to(config.device())


def lpips_rerank(image_id: int, candidates: list[int]) -> list[float]:
    a = _thumb_tensor([image_id])
    b = _thumb_tensor(candidates)
    return embed.lpips_exact(a.expand(len(candidates), -1, -1, -1), b).tolist()


def neighbours(image_id: int, space: str, k: int = 24) -> list[tuple[int, float]]:
    i = STORE.index_of(image_id)
    X = STORE.gpu(space)
    d = STORE.dist_to(space, X[i:i + 1])[0]
    d[i] = float("inf")
    v, ix = d.topk(min(k, len(d) - 1), largest=False)
    return [(int(STORE.ids[j]), float(x)) for j, x in zip(ix.cpu().numpy(), v.float().cpu().numpy())]
