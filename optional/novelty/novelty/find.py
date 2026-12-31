"""`novelty find`: query folders of renders from a shell, with no server and no ingest.

    novelty find tonight/ 'boring < 0.3 && norm.edge > 0.04' -l
    novelty find tonight/ 'boring < 0.3' --target packages/warm-and-busy --top 20 --json
    novelty find tonight/ 'nov.dino_norm > 0.25' --against last-week/ --contact-sheet new.jpg

The expression is evaluated in stages, cheapest first: recipe fields, then the handcrafted measures, then one
embedding model or pack at a time. Each stage runs only for images whose answer still depends on it, and everything
measured is kept in a cache keyed by content (findcache.py).
"""

import argparse
import contextlib
import fnmatch
import json
import os
import re
import sys
import traceback
import warnings
from collections import deque
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np

from . import config, expr, findcache, packs, reference, sources, targetscore
from .axes import AXES, COSINE, SPACES, STATS_SPACE_AXES, reference_space

STAGES = ("stats",) + SPACES  # cheapest first; packs come after them
CHUNK = 32
KEEP_PIXELS = 2048  # decoded 256² images held for the next stage (400 MB); past that they are read again
SHEET_MAX = 200
SIZES = ("width", "height")


class Usage(Exception):
    """Something the caller got wrong or has to supply. Exit code 2."""


class NoReference(Usage):
    """Nothing for nov.* and front.* to be distances to."""


def note(msg):
    print(f"novelty: {msg}", file=sys.stderr)


# ---------------------------------------------------------------- images and what is known about them

class PerStage(dict):
    """stage -> something, made when first asked for: a target package can bring stages of its own."""

    def __init__(self, make):
        super().__init__()
        self.make = make

    def __missing__(self, stage):
        self[stage] = v = self.make()
        return v


class Images:
    """Files on disk, measured on demand through the cache. packs: the stages that are packs, by stage name."""

    def __init__(self, paths, cache, pool, packs, label=""):
        self.paths, self.cache, self.pool, self.packs, self.label = paths, cache, pool, packs, label
        self.sha = cache.hashes(paths, pool)
        self.bad = np.array([s is None for s in self.sha], bool)
        n = len(paths)
        self.have = PerStage(lambda: self.bad.copy())
        self.stats = [{} for _ in range(n)]
        self.emb = {}
        self.pixels = {}
        self.count = PerStage(lambda: {"cached": 0, "measured": 0})
        for i in np.flatnonzero(self.bad):
            note(f"can't read {paths[i]}")

    def ensure(self, stage, rows, keep=False):
        """Measure `stage` for the rows (a bool mask) that lack it. keep: a later stage may want the pixels."""
        rows = np.flatnonzero(rows & ~self.have[stage])
        by_sha = {}
        for i in rows:
            by_sha.setdefault(self.sha[i], []).append(i)
        pack = self.packs.get(stage)
        at = findcache.pack_version(pack) if pack else findcache.version(stage)
        hit = self.cache.get(stage, at, list(by_sha))
        self._store(stage, hit, by_sha)
        self.count[stage]["cached"] += sum(len(by_sha[s]) for s in hit)
        todo = [(s, ix[0]) for s, ix in by_sha.items() if s not in hit]
        size = min(CHUNK, pack.spec["model"].get("batch", CHUNK)) if pack else CHUNK
        chunks = [todo[i:i + size] for i in range(0, len(todo), size)]
        ahead, done = deque(), 0
        load = lambda chunk: [(s, i, self.pool.submit(self._read, s, i, pack)) for s, i in chunk]
        for k, chunk in enumerate(chunks):
            while len(ahead) < 2 and k + len(ahead) < len(chunks):
                ahead.append(load(chunks[k + len(ahead)]))
            got = []
            for s, i, f in ahead.popleft():
                try:
                    got.append((s, *f.result()))
                except Exception as e:  # truncated, still being written, not really an image
                    note(f"can't read {self.paths[i]}: {e}")
                    for j in by_sha[s]:
                        self.bad[j] = True
                        for m in self.have.values():
                            m[j] = True
            if got:
                values = self._measure(stage, got)
                self.cache.put(stage, at, values)
                self._store(stage, values, by_sha)
                self.count[stage]["measured"] += sum(len(by_sha[s]) for s in values)
            for s, arr, size in got if pack is None else ():
                if keep and len(self.pixels) < KEEP_PIXELS:
                    self.pixels[s] = (arr, size)
                elif not keep:
                    self.pixels.pop(s, None)
            done += len(chunk)
            if sys.stderr.isatty():
                print(f"\r{self.label}{stage} {done}/{len(todo)} ", end="\n" if done == len(todo) else "", file=sys.stderr, flush=True)

    def _read(self, sha, i, pack=None):
        if pack:  # its own size and framing, from the original
            im, w, h = sources.load(self.paths[i], pack.spec["input"]["size"])
            return packs.prepare(im, pack.spec["input"]), (w, h)
        if sha in self.pixels:
            return self.pixels[sha]
        im, w, h = sources.load(self.paths[i])
        from PIL import Image
        return np.asarray(im.resize((256, 256), Image.BILINEAR)), (w, h)

    def _measure(self, stage, got) -> dict:
        os.environ.setdefault("HF_HUB_VERBOSITY", "error")
        pack = self.packs.get(stage)
        # model libraries chat: stdout is for results, and stderr for what the caller can act on
        with contextlib.redirect_stdout(sys.stderr), warnings.catch_warnings():
            warnings.simplefilter("ignore")
            res = self._compute([a for _, a, _ in got], stage, pack)
        if pack:
            return {s: np.atleast_1d(v) for (s, _, _), v in zip(got, res)}
        if stage != "stats":
            return {s: v for (s, _, _), v in zip(got, res["emb"][stage])}
        return {s: {**{k: v if np.isfinite(v) else None for k, v in st.items()}, "aspect": w / max(1, h), "width": w, "height": h}
                for (s, _, (w, h)), st in zip(got, res["stats"])}

    @staticmethod
    def _compute(arrs, stage, pack=None):
        """One batch, tried again if the GPU drops it (macOS kills GPU work that makes the display stutter), then on the CPU."""
        from . import embed, features

        def work():
            if pack is None:
                return features.compute(arrs, [] if stage == "stats" else [stage], want_stats=stage == "stats", want_patches=False)
            try:
                return packs.run_split(pack, arrs)
            except (OSError, ValueError, ImportError) as e:  # no weights, a wrong checksum, a package that isn't here
                raise Usage(f"pack {pack.name}: {e}") from None

        if config.WORKER and pack is None or config.device().type == "cpu":
            return work()
        for _ in range(2):
            try:
                return work()
            except RuntimeError as e:
                why = str(e).splitlines()[0]
        note(f"the GPU failed twice ({why}); carrying on with the CPU")
        os.environ["NOVELTY_DEVICE"] = "cpu"
        embed._models.clear()
        packs.close()
        return work()

    def _store(self, stage, values, by_sha):
        for s, v in values.items():
            for i in by_sha[s]:
                if stage == "stats":
                    self.stats[i] = v
                else:
                    if stage not in self.emb:
                        self.emb[stage] = np.full((len(self.paths), len(v)), np.nan, np.float32)
                    self.emb[stage][i] = v
                self.have[stage][i] = True

    def vectors(self, space) -> np.ndarray:
        """Embedding rows; for `stats`, the raw axis values (a reference set decides how they are scaled)."""
        if space == "stats":
            return np.array([[reference._num(s.get(a)) for a in STATS_SPACE_AXES] for s in self.stats], np.float32).reshape(len(self.paths), -1)
        return self.emb[space] if space in self.emb else np.full((len(self.paths), 1), np.nan, np.float32)


# ---------------------------------------------------------------- the reference set behind nov.* and front.*

class LocalReference:
    def __init__(self, places, cache, pool, packs):
        self.corpora = [p for p in places if reference.is_corpus(p)]
        files = [f for p in places if p not in self.corpora for f, _, _ in sources.discover(str(p))[1]]
        self.images = Images(list(dict.fromkeys(files)), cache, pool, packs, "reference ")
        self.name = ", ".join(map(str, places))
        self.sets = {}
        if not files and not self.corpora:
            raise Usage(f"--against {self.name}: no images there")

    def load(self, space):
        if space not in self.sets:
            self.images.ensure(space, np.ones(len(self.images.paths), bool))
            ok = np.flatnonzero(~self.images.bad)
            parts = [([self.images.sha[i] for i in ok], self.images.vectors(space)[ok])] if len(ok) else []
            parts += [reference.read_corpus(c, space, findcache.model(space), self.images.packs.get(space)) for c in self.corpora]
            sha, mats, seen = [], [], set()
            for shas, mat in parts:  # the same picture in two places is one reference image
                keep = [k for k, s in enumerate(shas) if not (s in seen or seen.add(s))]
                sha += [shas[k] for k in keep]
                mats.append(mat[keep])
            if len({m.shape[1] for m in mats}) != 1:
                raise Usage(f"--against {self.name}: the {space} vectors come from different models")
            self.sets[space] = sha, np.concatenate(mats)
        return self.sets[space]

    def distances(self, space, Q, q_sha):
        sha, X = self.load(space)
        if X.shape[1] != Q.shape[1]:
            raise Usage(f"--against {self.name}: its {space} vectors come from a different model than {model_of(space, self.images.packs)}")
        return reference.nearest(name_of(space, self.images.packs), Q, X, q_sha, sha)


class ServerReference:
    def __init__(self, url, packs):
        self.name, self.packs = url, packs

    def distances(self, space, Q, q_sha):
        return reference.ask_server(self.name, name_of(space, self.packs), Q, q_sha, model_of(space, self.packs))


def name_of(stage, packs) -> str:
    """A space's own name; a target package's version of a pack runs as a stage called something else."""
    return packs[stage].name if stage in packs else stage


def model_of(space, packs) -> str:
    return packs[space].key if space in packs else findcache.model(space)


def choose_reference(against, cache, pool, packs):
    """What --against names, else the explorer's corpus if one is running."""
    urls = [a for a in against if a.startswith(("http://", "https://"))]
    if urls and len(against) > 1:
        raise Usage("--against takes one explorer address, or any number of folders and data directories")
    if against and not urls:
        for a in against:
            if not Path(a).expanduser().exists():
                raise Usage(f"--against {a}: no such file or directory")
        return LocalReference([Path(a).expanduser() for a in against], cache, pool, packs)
    url = (urls[0] if urls else os.environ.get("NOVELTY_URL") or "http://127.0.0.1:8077").rstrip("/")
    n = reference.server_images(url)
    if n:
        return ServerReference(url, packs)
    why = f"no explorer answers at {url}" if n is None else f"the explorer at {url} holds no images"
    raise NoReference(why + ("" if urls else ". Pass --against with a folder of earlier renders, a novelty data directory or an explorer's address"))


# ---------------------------------------------------------------- the query

class Query:
    def __init__(self, items, opt, cache, pool):
        self.opt, self.cache, self.pool = opt, cache, pool
        self.packs = {}     # stage -> Pack: an embedding under its name, a score under its axis
        for p in packs.scan()[0].values():
            self.add_pack(p, p.axis if p.kind == "scalar" else p.name)
        self.spaces = SPACES + tuple(s for s in self.packs if not s.startswith("score."))
        self.spec = None
        if opt.target:
            self.open_target()
        self.images = Images([p for p, _, _ in items], cache, pool, self.packs)
        self.n = len(items)
        self.meta = [m for _, m, _ in items]
        self.numbers = {k for m in self.meta for k, v in m.items() if isinstance(v, (int, float))}
        self.names = (set(AXES) | set(SIZES) | {"like", "target"} | self.numbers | {s for s in self.packs if s.startswith("score.") and " " not in s}
                      | {f"{f}.{s}" for f in ("nov", "front") for s in ("stats",) + self.spaces}
                      | {f"learned.{n}" for n in (self.spec or {}).get("heads", ())})
        self.cols = {}      # name -> (values, known)
        self.nodes = {}     # d(...) text -> node
        self.refs = {}
        self.reference = None
        self.far = {}       # the target's ranges on nov.* and front.* -> the stage each is measured in
        self.scored = [None] * self.n
        self.last_stage = "stats"

        if opt.space not in self.spaces:
            raise Usage(f"--space {opt.space}: the spaces are {', '.join(self.spaces)}")
        if opt.target:
            old = [a for a in self.spec["ranges"] if a not in self.spec["axes"]]
            lost = [a for a in self.spec["ranges"] if a not in self.names and a not in old and not reference_space(a)]
            if old:
                note(f"--target {opt.target}: the package has no statistics for {', '.join(old)}; those ranges are not scored")
            if lost:
                note(f"--target {opt.target}: these images have no {', '.join(lost)}; those ranges are not scored")

    def add_pack(self, pack, stage):
        self.packs[stage] = pack
        if pack.cosine:
            COSINE.add(pack.name)

    def parse(self, src):
        texts = {k for m in self.meta for k, v in m.items() if isinstance(v, str)} - self.names
        try:
            ast = expr.parse(src, self.names, self.spaces)
        except expr.ExprError as e:
            for k in texts:
                if f"unknown axis {k}" in str(e):
                    raise Usage(f"{k} is text, and expressions compare numbers") from None
            if m := re.search(r"unknown axis (learned|score)\.(\w+)", str(e)):
                raise Usage(self.why_no(*m.groups())) from None
            raise
        for name, node in expr.columns(ast).items():
            self.declare(name, node)
        return ast

    def why_no(self, kind, n):
        if kind == "learned":
            if not self.opt.target:
                return f"learned.{n} needs --target with an exported package, which carries the scores learned by then"
            return f"learned.{n}: {self.opt.target} carries " + (", ".join(f"learned.{h}" for h in self.spec["heads"]) or "no learned score")
        if (packs.SHIPPED / n / packs.FILENAME).is_file():
            return f"score.{n}: that pack is not installed; `novelty packs add {n}` installs it"
        why = next((e for d, e in packs.scan()[1].items() if Path(d).name == n), None)
        return f"score.{n}: " + (f"that pack can't be used: {why}" if why else f"no such pack in {packs.home()}")

    def declare(self, name, node=None):
        """Make a column known to the query, checking that what it needs was given."""
        if name in self.cols:
            return
        self.cols[name] = (np.full(self.n, np.nan), np.zeros(self.n, bool))
        if node is not None and node.t == "call":
            self.nodes[name] = node
        if name == "like" and not self.opt.like:
            raise Usage("`like` needs --like ref.jpg")
        if name == "target":
            if not self.opt.target:
                raise Usage("`target` needs --target package/")
            self.far = self.target_reference()
        if name.startswith(("nov.", "front.")) and self.reference is None:
            try:
                self.reference = choose_reference(self.opt.against, self.cache, self.pool, self.packs)
            except NoReference as e:
                raise Usage(f"{name} is unavailable: it is a distance to a reference set, and {e}") from None
        for s in self.stages(name):
            self.last_stage = max(self.last_stage, s, key=self.order)
        if name in self.numbers and name not in AXES:
            v = np.array([m.get(name) if isinstance(m.get(name), (int, float)) else np.nan for m in self.meta], float)
            self.cols[name] = (v, np.ones(self.n, bool))

    def order(self, stage) -> int:
        return STAGES.index(stage) if stage in STAGES else len(STAGES) + list(self.packs).index(stage)

    def open_target(self):
        try:
            self.spec, self.vectors = targetscore.open_package(Path(self.opt.target).expanduser())
        except (OSError, ValueError, KeyError) as e:
            raise Usage(f"--target {self.opt.target}: not a target package ({e})") from None
        if "stats" in targetscore.needs(self.spec, [])[0]:
            raise Usage(f"--target {self.opt.target}: it scores in the stats space, which can't be done outside the explorer")
        self.heads = {}         # learned score -> its head, once something asks for it
        self.target_packs = {}  # pack name -> the stage that runs the package's version of it
        for n in targetscore.wanted(self.spec):
            self.head(n)
        self.use_packs(targetscore.needs(self.spec, [])[1])

    def target_reference(self) -> dict:
        """{axis: stage} for the target's ranges on nov.* and front.*. With nothing to measure them against they are
        left out of the score, and said to be."""
        far = targetscore.reference_axes(self.spec)
        if far and self.reference is None:
            try:
                self.reference = choose_reference(self.opt.against, self.cache, self.pool, self.packs)
            except NoReference as e:
                if self.opt.against:
                    raise Usage(f"--against {self.opt.against[0]}: {e}") from None
                return self.without(far, e)
        self.use_packs({s for s in far.values() if s not in STAGES})
        return {a: self.target_packs.get(s, s) for a, s in far.items()}

    def without(self, far, why) -> dict:
        note(f"--target {self.opt.target}: not scored: {', '.join(far)}, distances to a reference set: {why}")
        return {}

    def target_distances(self, ix) -> dict:
        """axis -> values for images ix, for the target's ranges on nov.* and front.*."""
        try:
            got = {s: self.distances(s, ix) for s in dict.fromkeys(self.far.values())}
        except reference.Unavailable as e:
            if self.opt.against or any(self.scored):
                raise
            self.far = self.without(self.far, e)  # an explorer nobody named, which can't answer for this space
            got = {}
        return {a: got[s][0 if a.startswith("nov.") else 1] for a, s in self.far.items()}

    def distances(self, space, ix):
        return self.reference.distances(space, self.images.vectors(space)[ix], [self.images.sha[i] for i in ix])

    def use_packs(self, names):
        """Find the packs the target package was made with. One that differs from what is installed gets a stage of its own."""
        try:
            for n, p in packs.resolve(self.spec, set(names) - set(self.target_packs)).items():
                stage = p.axis if p.kind == "scalar" else n
                if stage in self.packs and self.packs[stage].key != p.key:
                    stage = f"{stage} (target)"
                self.target_packs[n] = stage
                self.add_pack(p, stage)
        except packs.Missing as e:
            raise Usage(f"--target {self.opt.target}: {e}") from None

    def head(self, n):
        if n not in self.heads:
            self.use_packs(targetscore.needs({**self.spec, "ranges": {}}, [n])[1])
            self.heads[n] = targetscore.head_of(self.spec, self.vectors, n)
        return self.heads[n]

    def head_stages(self, n) -> list[str]:
        h = self.head(n)
        return ((["stats"] if any(not a.startswith("score.") for a in h["axes"]) else [])
                + [self.target_packs.get(s, s) for s in h["spaces"]] + [self.target_packs[a[6:]] for a in h["axes"] if a.startswith("score.")])

    def for_target(self, i, spaces, axes):
        """({axis: value}, {space: vector}) of image i, as the target package names them."""
        im = self.images
        st = {**self.meta[i], **im.stats[i]}
        for a in axes:
            if a.startswith("score.") and a[6:] in self.target_packs:
                st[a] = float(im.emb[self.target_packs[a[6:]]][i, 0])
        return st, {s: im.emb[self.target_packs.get(s, s)][i] for s in spaces}

    def stages(self, name) -> list[str]:
        if name in self.nodes:
            return [self.space_of(self.nodes[name])]
        if name in self.packs:
            return [name]
        if name.startswith("learned."):
            return self.head_stages(name[8:])
        if name in AXES or name in SIZES:
            return ["stats"]
        if name.startswith(("nov.", "front.")):
            return [name.split(".", 1)[1]]
        if name == "like":
            return [self.opt.space]
        if name == "target":
            spaces, used = targetscore.needs(self.spec, [])
            own = (["stats"] if self.spec["ranges"] else []) + sorted(spaces) + [self.target_packs[n] for n in used] + list(self.far.values())
            return list(dict.fromkeys(own + [s for n in targetscore.wanted(self.spec) for s in self.head_stages(n)]))
        return []

    def space_of(self, node):
        named = [a.v for a in node.kids if a.t == "name"]
        return named[-1] if named else self.opt.space

    # ------------------------------------------------------------ measuring, as little as possible

    def settle(self, ast, rows, truth=True) -> dict:
        """Evaluate, measure the cheapest stage something still hangs on, and repeat until `rows` are settled."""
        while True:
            vals = expr.evaluate(ast, self.cols, self.n)
            want = expr.demand(ast, vals, rows & ~self.images.bad, truth)
            if not want:
                return vals
            self.measure(want)

    def measure(self, want: dict):
        """want: column -> rows. Runs one stage, then fills every wanted column that is now computable."""
        lack = {}
        for name, rows in want.items():
            for s in self.stages(name):
                miss = rows & ~self.images.have[s]
                if miss.any():
                    lack[s] = lack.get(s, False) | miss
        if lack:
            stage = min(lack, key=self.order)
            self.images.ensure(stage, lack[stage], keep=stage != self.last_stage)
        for name, rows in want.items():
            v, known = self.cols[name]
            ready = rows & ~known
            for s in self.stages(name):
                ready &= self.images.have[s]
            ix = np.flatnonzero(ready)
            if len(ix):
                v[ix] = self.values(name, ix)
                known[ix] = True

    def values(self, name, ix):
        im = self.images
        ok = ~im.bad[ix]
        out = np.full(len(ix), np.nan)
        ix = ix[ok]
        if not len(ix):
            return out
        if name in self.nodes:
            node = self.nodes[name]
            D = self.to_paths(self.space_of(node), [a.v for a in node.kids if a.t == "str"], ix)
            agg = D.min(1) if expr.DIST_FNS[node.v] == "min" else D.mean(1)
            out[ok] = -agg if node.v == "sim" else agg
        elif name == "like":
            out[ok] = -self.to_paths(self.opt.space, self.opt.like, ix).mean(1)
        elif name == "target":
            heads = {n: self.head(n) for n in targetscore.wanted(self.spec)}
            spaces, used = targetscore.needs(self.spec, heads)
            spaces |= {n for n in used if self.packs[self.target_packs[n]].kind == "embedding"}
            far = self.target_distances(ix)
            for j, i in enumerate(ix):
                st, emb = self.for_target(i, spaces, [f"score.{n}" for n in used - spaces])
                self.scored[i] = targetscore.score_measures(self.spec, self.vectors, st | {a: float(v[j]) for a, v in far.items()}, emb, heads)
            out[ok] = [self.scored[i]["score"] for i in ix]
        elif name.startswith(("nov.", "front.")):
            nov, front = self.distances(name.split(".", 1)[1], ix)
            out[ok] = nov if name.startswith("nov.") else front
        elif name in self.packs:
            out[ok] = im.emb[name][ix, 0]
        elif name.startswith("learned."):
            h = self.head(name[8:])
            st, emb = zip(*(self.for_target(i, h["spaces"], h["axes"]) for i in ix))
            out[ok] = targetscore.sigmoid(targetscore.apply_head(h, {s: np.stack([e[s] for e in emb]) for s in h["spaces"]}, st))
        else:
            out[ok] = [reference._num(im.stats[i].get(name)) for i in ix]
        return out

    def to_paths(self, space, paths, ix):
        """Distances from images ix to reference pictures named on the command line."""
        key = (space, tuple(paths))
        if key not in self.refs:
            for p in paths:
                if not Path(p).expanduser().is_file():
                    raise Usage(f"{p}: no such image")
            r = Images([Path(p).expanduser().resolve() for p in paths], self.cache, self.pool, self.packs, "reference ")
            r.ensure(space, np.ones(len(paths), bool))
            if r.bad.any():
                raise Usage(f"{paths[int(np.argmax(r.bad))]}: can't read it")
            self.refs[key] = r.vectors(space)
        return targetscore.distance(space, self.images.vectors(space)[ix], self.refs[key])


# ---------------------------------------------------------------- explaining

def num(v):
    return "no value" if v != v else f"{v + 0.0:.4g}"  # + 0.0: no "-0"


def sides(node):
    """The parts of a test worth showing: what stands on each side of a comparison, if it isn't a constant."""
    parts = node.kids if node.t == "bin" and node.v in expr.ORDER + ("==", "!=") else [node]
    return [p for p in parts if expr.columns(p)]


def explain_term(q, node, vals, i) -> dict:
    truth = int(vals[id(node)].truth[i])
    r = {"term": node.text, "result": {1: "pass", 0: "fail", -1: "skipped"}[truth]}
    if node.t == "bin" and node.v in ("&&", "||"):
        r["all" if node.v == "&&" else "any"] = [explain_term(q, k, vals, i) for k in flat(node, node.v)]
        return r
    r["values"] = {}
    for s in sides(node):
        if s.t not in ("name",) and vals[id(s)].known[i]:
            r["values"][s.text] = float(vals[id(s)].v[i])
        for name in expr.columns(s):
            v, known = q.cols[name]
            if known[i]:
                r["values"][name] = float(v[i])
    if truth == 0 and node.t == "bin" and node.v in expr.ORDER:
        a, b = (vals[id(k)].v[i] for k in node.kids)
        if np.isfinite(a) and np.isfinite(b):
            r["off_by"] = float(abs(a - b))
    return r


def flat(node, op):
    if node.t == "bin" and node.v == op:
        return flat(node.kids[0], op) + flat(node.kids[1], op)
    return [node]


def explain_lines(t, depth=0):
    """[(mark, term, why)] for one explained term, nested ones indented."""
    mark = {"pass": "✓", "fail": "✗", "skipped": "·"}[t["result"]]
    kids = t.get("all") or t.get("any")
    if kids:
        head = [] if depth == 0 and "all" in t else [(mark, "  " * depth + ("all of" if "all" in t else "any of"), "")]
        return head + [x for k in kids for x in explain_lines(k, depth + len(head))]
    why = ", ".join(f"{k} = {num(v)}" for k, v in t["values"].items())
    if "off_by" in t:
        why += f"  (off by {num(t['off_by'])})"
    if t["result"] == "skipped":
        why = "not needed: already settled" + (f"  ({why})" if why else "")
    return [(mark, "  " * depth + t["term"], why)]


# ---------------------------------------------------------------- command line

def parser():
    ap = argparse.ArgumentParser(
        prog="novelty find", formatter_class=argparse.RawDescriptionHelpFormatter,
        usage="novelty find PATH... 'EXPR' [options]",
        description="Print the images under PATH... for which EXPR holds. Needs no server and no ingest.",
        epilog="""expressions
  boring < 0.3 && norm.edge > 0.04        axes, comparisons, && || ! and arithmetic
  0.1 < norm.coverage < 0.5               a range
  rank(norm.edge) > 0.9                   rank z norm mean std pct work over all the images given
  d(clip, "ref.jpg") < 0.2                distance to an image; also dmin and sim
  lane.count > 5000                       a render's recipe, or fields of a sidecar .json
  nov.dino_norm > 0.25                    distance to --against, or to a running explorer's corpus
  like, target                            the scores --like and --target give
  score.aesthetic > 5                     a pack's score (see `novelty packs`)
  learned.like > 0.8                      a score learned from your picks, from the --target package
  novelty find --axes lists every axis.

exit status
  0 something matched, 1 nothing matched, 2 an error""")
    ap.add_argument("args", nargs="*", metavar="PATH... 'EXPR'", help="files, folders or sweep archives, then the expression")
    ap.add_argument("-e", "--expr", metavar="EXPR", help="the expression, when it could be mistaken for a path")
    r = ap.add_argument_group("ranking (best first; otherwise results are in path order)")
    r.add_argument("--like", action="append", metavar="IMAGE", help="rank by similarity to this image (repeat for several)")
    r.add_argument("--space", default="dino_norm", help="the space for --like and d(): a built-in one or an embedding pack (default dino_norm)")
    r.add_argument("--target", metavar="PKG", help="rank by an exported target package (folder or zip)")
    r.add_argument("--sort", metavar="EXPR", help="rank by any expression, highest first")
    r.add_argument("--top", type=int, metavar="N", help="only the first N matches")
    r.add_argument("--against", action="append", default=[], metavar="WHERE",
                   help="the reference set for nov.* and front.*: a folder or archive (repeatable), a novelty data directory, "
                        "or an explorer's address (default: the explorer at $NOVELTY_URL or http://127.0.0.1:8077, if it answers)")
    o = ap.add_argument_group("output")
    how = o.add_mutually_exclusive_group()
    how.add_argument("-l", "--paths", action="store_true", help="paths only")
    how.add_argument("-c", "--count", action="store_true", help="only the number of matches")
    how.add_argument("--json", action="store_true", help="one JSON list, with each image's values")
    how.add_argument("--jsonl", action="store_true", help="the same, one object per line")
    o.add_argument("--show", action="append", default=[], metavar="GLOB", help="also report these axes, e.g. 'norm.*'")
    o.add_argument("--explain", action="store_true", help="every image, term by term: its values and why it passed or failed")
    o.add_argument("--contact-sheet", metavar="OUT.jpg", help="also draw the matches as one labelled picture")
    o.add_argument("--axes", action="store_true", help="list the axes (with paths: their recipe fields too) and exit")
    ap.add_argument("--no-cache", action="store_true", help="measure everything afresh and remember nothing")
    return ap


def split_args(opt) -> tuple[list[str], str | None]:
    """The last argument is the expression, unless -e gave one or it names something on disk."""
    paths, e = list(opt.args), opt.expr
    if e is None and paths and not Path(paths[-1]).expanduser().exists():
        e = paths.pop()
    if not paths and not opt.axes:
        raise Usage("no paths to search" if e is None else f"no paths to search (read “{e}” as the expression)")
    for p in paths:
        if not Path(p).expanduser().exists():
            raise Usage(f"{p}: no such file or directory")
    if e is None and not (opt.like or opt.target or opt.sort or opt.axes):
        raise Usage("no expression: give one after the paths, or rank with --like, --target or --sort")
    return paths, e


def gather(paths):
    """[(path, recipe fields, name to print)], each file once, named the way it was asked for."""
    out, seen = [], set()
    for arg in paths:
        root = Path(arg).expanduser()
        base = str(root.resolve())
        for p, meta, _ in sources.discover(arg)[1]:
            full = str(p)
            if full not in seen:
                seen.add(full)
                out.append((p, meta, os.path.join(arg, full[len(base):].lstrip(os.sep)) if full != base else arg))
    return out


def run(opt) -> int:
    if opt.top is not None and opt.top < 1:
        raise Usage("--top takes a positive number")
    if opt.explain and (opt.paths or opt.count):
        raise Usage("--explain reports every image, so it goes with neither -l nor -c")
    if opt.contact_sheet:
        out = Path(opt.contact_sheet).expanduser()
        if out.suffix.lower() not in config.IMAGE_EXT:
            raise Usage(f"--contact-sheet {opt.contact_sheet}: name a .jpg or .png")
        if not out.absolute().parent.is_dir():
            raise Usage(f"--contact-sheet {opt.contact_sheet}: no such folder")
    paths, src = split_args(opt)
    items = gather(paths)
    if opt.axes:
        return list_axes(items)
    if opt.like and opt.target and not opt.sort:
        raise Usage("--like and --target both rank; say how to combine them, e.g. --sort 'target + like'")
    cache = findcache.Cache(None if opt.no_cache else config.CACHE / "find.sqlite")
    with ThreadPoolExecutor(min(8, (os.cpu_count() or 4))) as pool:
        q = Query(items, opt, cache, pool)
        shown = [name for _, _, name in items]
        try:
            ast = q.parse(src) if src is not None else None
        except expr.ExprError as e:
            if opt.expr is None and not any(c.isspace() for c in src):
                raise Usage(f"{e}\n  (and there is no file or folder called {src})") from None
            raise
        sort = q.parse(opt.sort or ("like" if opt.like else "target")) if opt.sort or opt.like or opt.target else None
        extra = [a for a in sorted(q.names) if any(fnmatch.fnmatchcase(a, g) for g in opt.show)
                 and not a.startswith(("nov.", "front.")) and a not in ("like", "target")]
        # `*` stays cheap: a model's score has to be asked for by name
        extra = [a for a in extra if not a.startswith(("score.", "learned.")) or any(g.startswith(a.split(".")[0]) for g in opt.show)]
        for a in extra:
            q.declare(a)
        if not items:
            note(f"no images under {', '.join(paths)}")
            return 1

        everyone = np.ones(q.n, bool)
        vals = q.settle(ast, everyone) if ast else None
        match = (vals[id(ast)].truth == 1 if ast else everyone) & ~q.images.bad
        order = np.flatnonzero(match)
        score = None
        if sort is not None and not opt.count:
            score = q.settle(sort, match, truth=False)[id(sort)].v
            match &= ~q.images.bad  # one may have turned out unreadable only now
            order = np.flatnonzero(match)
            order = order[np.argsort(-np.nan_to_num(score[order], nan=-np.inf, posinf=1e300, neginf=-1e300), kind="stable")]
        if q.images.bad.all():
            raise Usage("none of the images could be read")
        total = len(order)
        best = order[:opt.top]
        if not opt.count:
            mask = np.zeros(q.n, bool)
            mask[best] = True
            while any((mask & ~q.cols[a][1]).any() for a in extra):
                q.measure({a: mask for a in extra})

        def values(i):
            return {k: float(v[i]) for k, (v, known) in q.cols.items() if known[i]}

        def record(i, place=None):
            r = {"path": shown[i]}
            if opt.explain:
                r["match"] = bool(match[i])
            if score is not None and match[i]:
                r["score"] = float(score[i])
            r["values"] = values(i)
            if q.scored[i]:
                r["target"] = {k: q.scored[i][k] for k in ("components", "scores", "advice")} | ({"unscored": u} if (u := q.scored[i]["unscored"]) else {})
            if opt.explain:
                r["terms"] = [explain_term(q, t, vals, i) for t in flat(ast, "&&")] if ast else []
            return r

        rows = list(best)
        if opt.explain:  # everything: in path order, or the ranked matches and then the rest
            rows = np.flatnonzero(~q.images.bad) if score is None else [*order, *np.flatnonzero(~match & ~q.images.bad)]
        if opt.count:
            print(len(best))
        elif opt.paths:
            for i in best:
                print(shown[i])
        elif opt.json:
            print(json.dumps([_clean(record(i)) for i in rows], indent=1))
        elif opt.jsonl:
            for i in rows:
                print(json.dumps(_clean(record(i))))
        elif opt.explain:
            print_explained(q, rows, best, record)
        else:
            for i in best:
                v = values(i)
                print("\t".join([shown[i]] + ([num(score[i])] if score is not None else [])
                                + ([" ".join(f"{k}={num(x)}" for k, x in v.items() if k not in ("like", "target") or score is None)] if v else [])))
        if opt.explain:
            print_plan(q, total, opt)
        if opt.contact_sheet:
            draw_sheet(opt, [(items[i][0], shown[i] + (f"  {num(score[i])}" if score is not None else "")) for i in best])
    return 0 if total else 1


def _clean(o):
    if isinstance(o, dict):
        return {k: _clean(v) for k, v in o.items()}
    if isinstance(o, list):
        return [_clean(v) for v in o]
    return None if isinstance(o, float) and not np.isfinite(o) else o


def print_explained(q, rows, best, record):
    top = set(best)
    for i in rows:
        r = record(i)
        head = "PASS" if r["match"] else "FAIL"
        tail = f"  score {num(r['score'])}" if "score" in r else ""
        if r["match"] and i not in top:
            tail += "  (below --top)"
        print(f"{head}  {r['path']}{tail}")
        lines = [x for t in r["terms"] for x in explain_lines(t)]
        w = max((len(t) for _, t, _ in lines), default=0)
        for mark, term, why in lines:
            print(f"  {mark} {term:<{w}}  {why}".rstrip())
        if "target" in r:
            parts = ", ".join(f"{k} {v:+.2f}" for k, v in r["target"]["components"].items())
            print(f"    target: {parts or 'nothing to score'}; {r['target']['advice']}")


def print_plan(q, total, opt):
    """What it cost, on stderr: how many images each stage was run for."""
    print(f"\n{total} of {q.n} matched", file=sys.stderr)
    for s in sorted({*STAGES, *q.packs}, key=q.order):
        c = q.images.count[s]
        if c["cached"] or c["measured"] or s in {x for n in q.cols for x in q.stages(n)}:
            skipped = q.n - int((q.images.have[s]).sum())
            print(f"  {s:<10} measured {c['measured']}, from cache {c['cached']}, not needed {skipped}", file=sys.stderr)
    if q.reference is not None:
        print(f"  nov.* and front.* against {q.reference.name}", file=sys.stderr)


def draw_sheet(opt, tiles):
    if not tiles:
        note(f"nothing matched, so {opt.contact_sheet} was not written")
        return
    if len(tiles) > SHEET_MAX:
        note(f"{opt.contact_sheet} shows the first {SHEET_MAX} of {len(tiles)} matches")
        tiles = tiles[:SHEET_MAX]
    from . import sheet
    cols = min(len(tiles), 6 if len(tiles) <= 48 else 12)
    im = sheet.compose(tiles, cols, open_image=lambda p: sources.load(p)[0])
    im.save(Path(opt.contact_sheet).expanduser(), quality=88)


def list_axes(items) -> int:
    fields = sorted({k for _, m, _ in items for k, v in m.items() if isinstance(v, (int, float))})
    found = list(packs.scan()[0].values())
    axes = {**AXES, **{p.axis: p.meaning for p in found if p.kind == "scalar"}}
    rows = [(k, f"{label}: {low} ↔ {high}") for k, (label, low, high) in axes.items()] + [(k, "pixels") for k in SIZES]
    rows += [("learned.<name>", "a score learned from your picks, carried by the package --target names")]
    rows += [("nov.<space>", "mean distance to the 5 nearest reference images"), ("front.<space>", "distance to the nearest one"),
             ("<space>", ", ".join(STAGES + tuple(p.name for p in found if p.kind == "embedding")))] + [(k, "from the render's recipe or sidecar") for k in fields]
    w = max(len(k) for k, _ in rows)
    for k, v in rows:
        print(f"{k:<{w}}  {v}")
    return 0


def main(argv) -> int:
    ap = parser()
    opt = ap.parse_intermixed_args(argv)
    try:
        code = run(opt)
        sys.stdout.flush()
        return code
    except (Usage, expr.ExprError, reference.Unavailable) as e:
        note(e)
    except BrokenPipeError:  # `| head` has seen enough
        os.dup2(os.open(os.devnull, os.O_WRONLY), sys.stdout.fileno())
        return 0
    except KeyboardInterrupt:
        return 130
    except Exception:  # Python's own exit status for a crash is 1, which here would mean "nothing matched"
        traceback.print_exc()
    return 2
