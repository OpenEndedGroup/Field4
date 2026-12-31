"""What `novelty find` remembers: each image's measures and embeddings, by content.

An entry is keyed by the image's sha1, the space, and that space's *version*: the model it uses and a digest
of the code that computes it. Change NOVELTY_DINO and only dino and dino_norm are measured again; change it
back and the old entries still count. Renaming or copying an image costs one hash. Editing a comment
invalidates nothing. No torch: a query answered from here never loads it.
"""

import ast
import functools
import hashlib
import json
import sqlite3
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np

from . import config
from .sources import sha1_file

HERE = Path(__file__).parent
_DINO = ("embed.py", ("IN_MEAN", "IN_STD", "dino"))
# the definitions each space's numbers depend on (None: the whole file but the names after it)
CODE = {
    "stats": (("stats.py", None, ("palette",)),),
    "palette": (("stats.py", ("palette",)),),
    "lpips": (("embed.py", ("LPIPS_DIM", "LPIPS_RES", "_lpips_layers", "lpips_sketch")),),
    "clip": (("embed.py", ("CLIP_MEAN", "CLIP_STD", "clip_image")),),
    "dino": (_DINO,),
    "dino_norm": (_DINO, ("stats.py", ("levels_normalise", "_quantile"))),
}
READING = ("sources.py", ("load",))  # how a file becomes pixels: part of every space


def model(space: str) -> str:
    """The model behind a space; "code" for the ones that are only arithmetic."""
    return {"clip": config.CLIP_MODEL, "dino": config.DINO_MODEL, "dino_norm": config.DINO_MODEL, "lpips": "alex"}.get(space, "code")


@functools.lru_cache(None)
def _definitions(name: str) -> dict[str, str]:
    """Top-level definitions of a module as normalised source: no comments, no formatting."""
    out = {}
    for k, n in enumerate(ast.parse((HERE / name).read_text()).body):
        names = [n.name] if hasattr(n, "name") else [t.id for t in getattr(n, "targets", []) if isinstance(t, ast.Name)] or [f"#{k}"]
        if k == 0 and isinstance(n, ast.Expr):
            continue  # the docstring
        for x in names:
            out[x] = ast.unparse(n)
    return out


def _digest(parts) -> str:
    h = hashlib.sha1()
    for name, names, *without in parts:
        defs = _definitions(name)
        for x in names or [x for x in defs if x not in without[0]]:
            h.update(defs[x].encode())  # a KeyError here means CODE names something that moved
    return h.hexdigest()[:12]


@functools.lru_cache(None)
def version(space: str) -> str:
    m = model(space)
    # a remote worker's models are set by the worker's environment, so its results are kept apart
    at = f"@{config.WORKER}" if config.WORKER and m != "code" else ""
    return f"{m}{at}:{_digest(CODE[space] + (READING,))}"


SCHEMA = """
CREATE TABLE IF NOT EXISTS files (path TEXT PRIMARY KEY, stamp TEXT, sha1 TEXT) WITHOUT ROWID;
CREATE TABLE IF NOT EXISTS measures (space TEXT, version TEXT, sha1 TEXT, data BLOB, PRIMARY KEY (space, version, sha1));
"""


def pack_version(pack) -> str:
    return f"{pack.key}:{_digest((READING,))}"


class Cache:
    def __init__(self, path: Path | None):
        """path None: nothing is kept."""
        try:
            if path is not None:
                path.parent.mkdir(parents=True, exist_ok=True)
            self.db = self._open(path or ":memory:")
        except (OSError, sqlite3.Error) as e:
            print(f"novelty: no cache at {path} ({e}); measuring without one", file=sys.stderr)
            self.db = self._open(":memory:")

    @staticmethod
    def _open(path):
        c = sqlite3.connect(path, timeout=30)
        c.execute("PRAGMA journal_mode=WAL")
        c.execute("PRAGMA synchronous=NORMAL")
        c.executescript(SCHEMA)
        return c

    def _lookup(self, sql, args, keys) -> dict:
        out = {}
        for i in range(0, len(keys), 500):
            part = keys[i:i + 500]
            out.update((r[0], r[1:]) for r in self.db.execute(sql + f" IN ({','.join('?' * len(part))})", [*args, *part]))
        return out

    def hashes(self, paths: list[Path], pool: ThreadPoolExecutor) -> list[str | None]:
        """Content sha1 per path (None: unreadable). A file whose size and times haven't moved isn't read again."""
        def stamp(p):
            try:
                s = p.stat()
                return f"{s.st_size}:{s.st_mtime_ns}:{s.st_ctime_ns}"
            except OSError:
                return None

        def sha(p):
            try:
                return sha1_file(p)
            except OSError:
                return None

        names = [str(p) for p in paths]
        stamps = [stamp(p) for p in paths]
        known = self._lookup("SELECT path, stamp, sha1 FROM files WHERE path", [], names)
        out = [known[n][1] if n in known and known[n][0] == s else None for n, s in zip(names, stamps)]
        todo = [i for i, (h, s) in enumerate(zip(out, stamps)) if h is None and s is not None]
        for i, h in zip(todo, pool.map(sha, [paths[i] for i in todo])):
            out[i] = h
        with self.db:
            self.db.executemany("INSERT OR REPLACE INTO files VALUES (?,?,?)", [(names[i], stamps[i], out[i]) for i in todo if out[i]])
        return out

    def get(self, space: str, at: str, shas: list[str]) -> dict:
        """sha1 -> value, for those already measured at a version: a dict of axes for stats, a vector for an
        embedding, a vector of one for a pack's score."""
        rows = self._lookup("SELECT sha1, data FROM measures WHERE space=? AND version=? AND sha1", [space, at], shas)
        return {s: json.loads(d) if space == "stats" else np.frombuffer(d, np.float32) for s, (d,) in rows.items()}

    def put(self, space: str, at: str, values: dict):
        blob = (lambda v: json.dumps(v).encode()) if space == "stats" else (lambda v: np.asarray(v, np.float32).tobytes())
        with self.db:
            self.db.executemany("INSERT OR REPLACE INTO measures VALUES (?,?,?,?)",
                                [(space, at, s, blob(v)) for s, v in values.items()])
