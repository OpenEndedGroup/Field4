"""A small expression language for pairwise distances, and trees built from them.

    dino_norm + 0.5*clip + 2*|norm.edge|
    max(palette, lpips) * (1 + |cover.left| + |cover.right|)
    sqrt(dino_norm^2 + clip^2)

Names of embedding spaces are pairwise distance matrices, each divided by its median so that they
are commensurable. |axis| is the absolute difference of a z-scored scalar axis. Numbers, + - * / ^,
unary minus, and min/max/sqrt/log/exp/abs(...) work elementwise on the matrices.
"""

import re

import numpy as np
import torch

from . import config
from .store import COSINE, STORE

MAX_N = 14000
_tok = re.compile(r"\s*(?:(\d+\.?\d*(?:[eE][-+]?\d+)?)|([A-Za-z_][\w.\-]*)|(\|)|(.))")


def tokens(s):
    out = []
    for num, name, bar, op in _tok.findall(s):
        if num:
            out.append(("num", float(num)))
        elif name:
            out.append(("name", name))
        elif bar:
            out.append(("bar", "|"))
        elif op.strip():
            out.append(("op", op))
    out.append(("end", None))
    return out


class Parser:
    """Pratt parser -> nested tuples."""
    BIN = {"+": 10, "-": 10, "*": 20, "/": 20, "^": 30}

    def __init__(self, s):
        self.t = tokens(s)
        self.i = 0

    def peek(self):
        return self.t[self.i]

    def next(self):
        tk = self.t[self.i]
        self.i += 1
        return tk

    def parse(self):
        e = self.expr(0)
        if self.peek()[0] != "end":
            raise ValueError(f"unexpected {self.peek()[1]!r}")
        return e

    def expr(self, rbp):
        left = self.nud(self.next())
        while True:
            k, v = self.peek()
            if k != "op" or v not in self.BIN or self.BIN[v] <= rbp:
                return left
            self.next()
            left = (v, left, self.expr(self.BIN[v] - (1 if v == "^" else 0)))

    def nud(self, tk):
        k, v = tk
        if k == "end":
            raise ValueError("incomplete expression")
        if k == "num":
            return ("num", v)
        if k == "bar":
            e = self.expr(0)
            if self.next()[0] != "bar":
                raise ValueError("unclosed |")
            return ("delta", e)
        if k == "op" and v == "-":
            return ("neg", self.expr(25))
        if k == "op" and v == "(":
            e = self.expr(0)
            if self.next()[1] != ")":
                raise ValueError("unclosed (")
            return e
        if k == "name":
            if self.peek() == ("op", "("):
                self.next()
                args = []
                if self.peek() != ("op", ")"):
                    while True:
                        args.append(self.expr(0))
                        if self.peek() == ("op", ","):
                            self.next()
                            continue
                        break
                if self.next()[1] != ")":
                    raise ValueError("unclosed call")
                return ("call", v, args)
            return ("name", v)
        raise ValueError(f"unexpected {v!r}")


def names(ast, out=None):
    out = set() if out is None else out
    if isinstance(ast, tuple):
        if ast[0] == "name":
            out.add(ast[1])
        for a in ast[1:]:
            if isinstance(a, tuple):
                names(a, out)
            elif isinstance(a, list):
                for b in a:
                    names(b, out)
    return out


def _space_dist(space, dev):
    X = STORE.gpu(space)
    D = STORE.dist_to(space, X).float()
    D.fill_diagonal_(0)
    D = D.clamp_min(0)
    n = D.shape[0]
    sample = D[torch.triu_indices(n, n, 1, device=D.device).unbind()] if n < 3000 else D[torch.randint(0, n, (200000,), device=D.device), torch.randint(0, n, (200000,), device=D.device)]
    med = sample.median().clamp_min(1e-9)
    return D / med


def _axis_delta(axis, dev):
    tab = STORE.table()
    c = tab["num"].get(axis)
    if c is None:
        raise ValueError(f"unknown axis {axis}")
    z = (c - np.nanmean(c)) / (np.nanstd(c) + 1e-9)
    z = torch.from_numpy(np.nan_to_num(z, nan=0.0)).float().to(dev)
    return (z[:, None] - z[None, :]).abs()


def evaluate(expr: str) -> torch.Tensor:
    n = len(STORE.ids)
    if n > MAX_N:
        raise ValueError(f"{n} images; metric trees are limited to {MAX_N}")
    ast = Parser(expr).parse()
    dev = config.device()
    spaces = set(STORE.spaces())
    cache = {}

    def ev(a):
        k = a[0]
        if k == "num":
            return a[1]
        if k == "name":
            if a[1] not in spaces:
                raise ValueError(f"unknown space {a[1]} (spaces: {', '.join(sorted(spaces))})")
            if a[1] not in cache:
                cache[a[1]] = _space_dist(a[1], dev)
            return cache[a[1]]
        if k == "delta":
            inner = a[1]
            if inner[0] != "name":
                raise ValueError("|…| takes an axis name")
            return _axis_delta(inner[1], dev)
        if k == "neg":
            return -ev(a[1])
        if k == "call":
            f, args = a[1], [ev(x) for x in a[2]]
            T = lambda x: x if torch.is_tensor(x) else torch.tensor(float(x), device=dev)
            if f == "max":
                out = T(args[0])
                for x in args[1:]:
                    out = torch.maximum(out, T(x))
                return out
            if f == "min":
                out = T(args[0])
                for x in args[1:]:
                    out = torch.minimum(out, T(x))
                return out
            if f in ("sqrt", "log", "exp", "abs"):
                return getattr(torch, f)(T(args[0]))
            if f == "rank":  # rank-normalise every entry of a matrix, 0..1
                x = T(args[0])
                r = torch.empty_like(x).flatten()
                r[x.flatten().argsort()] = torch.linspace(0, 1, x.numel(), device=dev)
                return r.view_as(x)
            raise ValueError(f"unknown function {f}")
        l, r = ev(a[1]), ev(a[2])
        return {"+": lambda: l + r, "-": lambda: l - r, "*": lambda: l * r, "/": lambda: l / (r + 1e-9) if torch.is_tensor(r) else l / r,
                "^": lambda: l ** r}[k]()

    D = ev(ast)
    if not torch.is_tensor(D):
        raise ValueError("metric must involve a space or |axis|")
    D = torch.nan_to_num(D, nan=0.0).clamp_min(0)
    D = 0.5 * (D + D.T)
    D.fill_diagonal_(0)
    return D


# ---------------------------------------------------------------- trees on a distance matrix

def agglomerative(D: torch.Tensor, method: str) -> dict:
    from scipy.cluster.hierarchy import linkage
    from scipy.spatial.distance import squareform
    Dn = D.cpu().double().numpy()
    Z = linkage(squareform(Dn, checks=False), method=method)
    return _from_linkage(Z, len(Dn))


def _from_linkage(Z, n):
    nodes, sizes = [], [1] * n
    for i, (a, b, h, _) in enumerate(Z):
        a, b = int(a), int(b)
        sizes.append(sizes[a] + sizes[b])
        nodes.append({"id": n + i, "left": a, "right": b, "height": float(h), "size": int(sizes[-1])})
    return {"leaf_of": list(range(n)), "n_leaves": n, "nodes": nodes}


def divisive(D: torch.Tensor, progress=None) -> dict:
    """Bisecting 2-medoids, top down. Height of a node = mean pairwise distance inside it, so the
    tree reads like an agglomerative one (heights shrink towards the leaves)."""
    n = D.shape[0]
    Dc = D.float().cpu()
    nodes = []
    next_id = [2 * n - 2]  # root gets the highest id, like scipy
    out_nodes = {}

    def spread(idx):
        if len(idx) < 2:
            return 0.0
        sub = Dc[idx][:, idx]
        return float(sub.sum() / (len(idx) * (len(idx) - 1)))

    def split(idx):
        sub = Dc[idx][:, idx]
        a = int(sub.sum(1).argmax())          # an extreme point
        b = int(sub[a].argmax())              # the point farthest from it
        for _ in range(8):
            left = sub[a] <= sub[b]
            if left.all() or (~left).all():
                break
            la, lb = left.nonzero().flatten(), (~left).nonzero().flatten()
            na = int(la[sub[la][:, la].sum(1).argmin()])
            nb = int(lb[sub[lb][:, lb].sum(1).argmin()])
            if (na, nb) == (a, b):
                break
            a, b = na, nb
        left = sub[a] <= sub[b]
        if left.all() or (~left).all():  # all equidistant: split by order
            left = torch.zeros(len(idx), dtype=torch.bool, device=sub.device)
            left[: len(idx) // 2] = True
        return idx[left], idx[~left]

    # iterative: assign ids top-down, then emit nodes in increasing height order isn't required by
    # the client; it only needs id/left/right/height/size with leaves < n.
    stack = [(torch.arange(n, device=Dc.device), next_id[0])]
    next_id[0] -= 1
    while stack:
        idx, nid = stack.pop()
        L, R = split(idx)
        kids = []
        for part in (L, R):
            if len(part) == 1:
                kids.append(int(part[0]))
            else:
                cid = next_id[0]
                next_id[0] -= 1
                kids.append(cid)
                stack.append((part, cid))
        out_nodes[nid] = {"id": nid, "left": kids[0], "right": kids[1], "height": spread(idx), "size": int(len(idx))}
        if progress is not None:
            progress.step()
    # heights must not increase downwards for a clean cut: enforce monotone
    for nid in sorted(out_nodes):
        nd = out_nodes[nid]
        for c in (nd["left"], nd["right"]):
            if c in out_nodes and out_nodes[c]["height"] > nd["height"]:
                out_nodes[c]["height"] = nd["height"]
    # renumber so internal ids are n..2n-2 with children before parents (scipy convention)
    order = sorted(out_nodes, key=lambda k: (out_nodes[k]["height"], out_nodes[k]["size"]))
    remap = {old: n + i for i, old in enumerate(order)}
    fix = lambda c: remap.get(c, c) if c >= n else c
    for old in order:
        nd = out_nodes[old]
        nodes.append({"id": remap[old], "left": fix(nd["left"]), "right": fix(nd["right"]), "height": nd["height"], "size": nd["size"]})
    nodes.sort(key=lambda x: x["id"])
    return {"leaf_of": list(range(n)), "n_leaves": n, "nodes": nodes}


def leaf_order(tree) -> list[int]:
    """Left-to-right leaf order for drawing."""
    nl = tree["n_leaves"]
    if not tree["nodes"]:
        return list(range(nl))
    node = {x["id"]: x for x in tree["nodes"]}
    out, st = [], [tree["nodes"][-1]["id"]]
    while st:
        x = st.pop()
        if x < nl:
            out.append(x)
        else:
            st.append(node[x]["right"])
            st.append(node[x]["left"])
    return out
