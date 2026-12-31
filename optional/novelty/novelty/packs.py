"""Packs: embedding spaces and per-image scores added by a manifest (manifest.py) instead of by code.

A pack is active when its directory is in $NOVELTY_DATA/packs, or in a directory named by
$NOVELTY_PACKS. Results are cached under data/scores/<name>/<key>, where key is the pack's fingerprint:
change the model, its version or its preprocessing and that pack alone is computed again; change it
back and the old results are still there.
"""

import hashlib
import importlib.util
import os
import shutil
import sys
import threading
import types
import urllib.request
from pathlib import Path

import numpy as np

from . import config, db
from .manifest import FILENAME, ManifestError, Pack, load
from .progress import task

SHIPPED = Path(__file__).resolve().parent.parent / "packs"  # examples; `novelty packs add <name>` copies one in

_fill_lock = threading.Lock()   # one fill at a time
_open_lock = threading.Lock()   # guards _runners; never held while waiting for GPU_LOCK, which callers may hold
_runners: dict[str, object] = {}
FAILED: dict[str, tuple[str, str]] = {}  # name -> (key, why it could not run)


def home() -> Path:
    return config.DATA / "packs"


def scan() -> tuple[dict[str, Pack], dict[str, str]]:
    """(usable packs by name, problems by directory). The first directory to claim a name keeps it."""
    packs, problems = {}, {}
    roots = [home()] + [Path(p).expanduser() for p in os.environ.get("NOVELTY_PACKS", "").split(os.pathsep) if p]
    for root in roots:
        # a root is a directory of packs, or one pack
        dirs = [root] if (root / FILENAME).is_file() else sorted(p for p in root.iterdir() if p.is_dir()) if root.is_dir() else []
        for d in dirs:
            if d.name.startswith("."):
                continue
            try:
                p = load(d)
            except (ManifestError, OSError) as e:
                problems[str(d)] = str(e)
                continue
            if p.name in packs:
                problems[str(d)] = f"name: {p.name!r} is already taken by {packs[p.name].dir}"
            else:
                packs[p.name] = p
    return packs, problems


class Missing(RuntimeError):
    """A pack that a target package needs and that isn't here."""


def resolve(spec: dict, names) -> dict[str, Pack]:
    """The packs a target package names, exactly as it used them: installed here, or shipped with novelty. The
    package's own copy is not run: a python pack is code, and installing it is the user's decision."""
    here, out = scan()[0], {}
    for n in names:
        want = spec["packs"][n]
        p = here.get(n)
        if p is None or p.key != want["key"]:
            try:
                p = load(SHIPPED / n)
            except ManifestError:
                p = None
        if p is None or p.key != want["key"]:
            raise Missing(f"this target was made with pack {n} {want['version']} ({want['key']}), which is not installed: "
                          f"run `novelty packs add <package>/packs/{n}`")
        out[n] = p
    return out


def add(src: str) -> Pack:
    """Install a pack: a directory, or the name of a shipped one. Replaces a pack of the same name."""
    d = Path(src).expanduser()
    if not (d / FILENAME).is_file() and (SHIPPED / src / FILENAME).is_file():
        d = SHIPPED / src
    p = load(d)
    dst = home() / p.name
    if dst.resolve() == d.resolve():
        return p
    tmp = home() / f".{p.name}"
    shutil.rmtree(tmp, ignore_errors=True)
    shutil.copytree(d, tmp, ignore=shutil.ignore_patterns("__pycache__"))
    shutil.rmtree(dst, ignore_errors=True)
    tmp.rename(dst)
    return load(dst)


def remove(name: str):
    """Uninstall. Its cached results stay, so adding it again is free; prune() drops them."""
    dst = home() / name
    if not (dst / FILENAME).is_file():
        raise ManifestError(f"no pack {name!r} in {home()}")
    shutil.rmtree(dst)


# ---------------------------------------------------------------- model files

def _sha256(p: Path) -> str:
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def weights(pack: Pack) -> dict[str, Path]:
    """Every [[files]] entry on disk with its checksum verified, downloading what is missing."""
    out = {}
    for f in pack.files.values():
        local = pack.dir / f["name"]
        if not local.is_file():
            local = config.DATA / "weights" / f["sha256"][:16] / f["name"]
            if not local.is_file():
                _download(f, local)
        got = _sha256(local)
        if got != f["sha256"]:
            raise ManifestError(f"{f['name']}: sha256 is {got}, the manifest says {f['sha256']}")
        out[f["name"]] = local
    return out


def _download(f, dst: Path):
    dst.parent.mkdir(parents=True, exist_ok=True)
    part = dst.with_name(f"{dst.name}.{os.getpid()}.part")
    h = hashlib.sha256()
    try:
        req = urllib.request.Request(f["url"], headers={"User-Agent": "novelty"})
        with task(f"download {f['name']}") as t, urllib.request.urlopen(req, timeout=60) as r, open(part, "wb") as o:
            total = int(r.headers.get("Content-Length") or 0) >> 20
            done = 0
            while chunk := r.read(1 << 20):
                o.write(chunk)
                h.update(chunk)
                done += len(chunk)
                t.update(done >> 20, total)
        if h.hexdigest() != f["sha256"]:
            raise ManifestError(f"{f['name']}: downloaded sha256 is {h.hexdigest()}, the manifest says {f['sha256']}")
        part.rename(dst)
    finally:
        part.unlink(missing_ok=True)


# ---------------------------------------------------------------- running

def prepare(im, inp: dict) -> np.ndarray:
    """One RGB image -> (3, size, size) float32 in 0..1, before mean and std."""
    from PIL import Image, ImageOps
    s = inp["size"]
    how = {"bilinear": Image.BILINEAR, "bicubic": Image.BICUBIC, "lanczos": Image.LANCZOS}[inp.get("interpolation", "bilinear")]
    fit = inp.get("fit", "stretch")
    if fit == "crop":
        im = ImageOps.fit(im, (s, s), how)
    elif fit == "pad":
        im = ImageOps.pad(im, (s, s), how, color=(0, 0, 0))
    else:
        im = im.resize((s, s), how)
    return np.asarray(im, np.float32).transpose(2, 0, 1) / 255.0


def close():
    """Forget the loaded models, so the next run opens them on whatever device is current."""
    with _open_lock:
        _runners.clear()


def _runner(pack: Pack):
    with _open_lock:
        if pack.key not in _runners:
            _runners[pack.key] = _open(pack)
        return _runners[pack.key]


def _open(pack: Pack):
    import torch
    files = weights(pack)
    m = pack.spec["model"]
    dev = config.device()
    if m["runtime"] == "onnx":
        import onnxruntime as ort
        ort.set_default_logger_severity(3)
        have = ort.get_available_providers()
        s = ort.InferenceSession(str(files[m["file"]]), providers=[p for p in ("CUDAExecutionProvider", "CPUExecutionProvider") if p in have])
        name = s.get_inputs()[0].name
        return lambda x: s.run(None, {name: x.cpu().numpy()})[0]
    if m["runtime"] == "torch":
        path = files[m["file"]]
        net = torch.export.load(path).module() if path.suffix == ".pt2" else torch.jit.load(str(path), map_location="cpu").eval()
        return net.to(dev)
    mod, fn = m["callable"].split(":")
    name = f"novelty_pack_{pack.name}_{pack.key}"
    # its own package, so a pack's modules can import each other (`from . import x`) and two packs can both have a scorer.py
    pkg = types.ModuleType(name)
    pkg.__path__ = [str(pack.dir)]
    sys.modules[name] = pkg
    sp = importlib.util.spec_from_file_location(f"{name}.{mod}", pack.dir / f"{mod}.py")
    module = importlib.util.module_from_spec(sp)
    sys.modules[sp.name] = module
    sp.loader.exec_module(module)
    return getattr(module, fn)(files, dev)


def run(pack: Pack, images: list) -> np.ndarray:
    """RGB PIL images, or what prepare() made of them -> (N,) for a scalar pack, (N, dim) for an embedding
    (unit length if it is cosine)."""
    import torch
    from .stats import levels_normalise
    inp, out = pack.spec["input"], pack.spec["output"]
    x = torch.from_numpy(np.stack([im if isinstance(im, np.ndarray) else prepare(im, inp) for im in images]))
    f = _runner(pack)
    with config.GPU_LOCK, torch.no_grad():
        x = x.to(config.device())
        if inp.get("levels"):
            x = levels_normalise(x)[0].expand(-1, 3, -1, -1)
        mean, std = (torch.tensor(inp.get(k, d), dtype=x.dtype, device=x.device).view(1, 3, 1, 1)
                     for k, d in (("mean", [0, 0, 0]), ("std", [1, 1, 1])))
        y = f((x - mean) / std)
    y = y.detach().float().cpu().numpy() if isinstance(y, torch.Tensor) else np.asarray(y, np.float32)
    y = y.reshape(len(images), -1).astype(np.float32)
    if pack.kind == "embedding":
        if y.shape[1] != out["dim"]:
            raise ValueError(f"{pack.name}: the model gives {y.shape[1]} numbers, output.dim says {out['dim']}")
        return y / (np.linalg.norm(y, axis=1, keepdims=True) + 1e-8) if pack.cosine else y
    if "weights" in out:
        if y.shape[1] != len(out["weights"]):
            raise ValueError(f"{pack.name}: the model gives {y.shape[1]} numbers, output.weights has {len(out['weights'])}")
        return y @ np.asarray(out["weights"], np.float32)
    if y.shape[1] != 1:
        raise ValueError(f"{pack.name}: the model gives {y.shape[1]} numbers per image; output.weights says how to make one")
    return y[:, 0]


def run_split(pack: Pack, images: list) -> np.ndarray:
    """run, in halves when a batch is too much: out of memory, or macOS stopping work that holds up the display."""
    try:
        return run(pack, images)
    except RuntimeError:
        if len(images) == 1:
            raise
        h = len(images) // 2
        return np.concatenate([run_split(pack, images[:h]), run_split(pack, images[h:])])


# ---------------------------------------------------------------- cached results

def cache_dir(pack: Pack) -> Path:
    return config.DATA / "scores" / pack.name / pack.key


def cached(pack: Pack) -> tuple[np.ndarray, np.ndarray]:
    """(ids, values) computed so far under this pack's current key."""
    parts = []
    for f in sorted(cache_dir(pack).glob("*.npz")):
        with np.load(f) as z:
            parts.append((z["ids"], z["values"]))
    if not parts:
        shape = (0,) if pack.kind == "scalar" else (0, pack.spec["output"]["dim"])
        return np.zeros(0, np.int64), np.zeros(shape, np.float32)
    return np.concatenate([p[0] for p in parts]), np.concatenate([p[1] for p in parts])


def cached_ids(pack: Pack) -> np.ndarray:
    parts = []
    for f in cache_dir(pack).glob("*.npz"):
        with np.load(f) as z:
            parts.append(z["ids"])
    return np.concatenate(parts) if parts else np.zeros(0, np.int64)


def _keep(pack: Pack, ids, values):
    d = cache_dir(pack)
    d.mkdir(parents=True, exist_ok=True)
    dst = d / f"{int(ids[0]):09d}_{len(ids):05d}.npz"
    part = d / f".{dst.name}"
    with open(part, "wb") as f:
        np.savez(f, ids=np.asarray(ids, np.int64), values=values)
    part.rename(dst)


def prune() -> list[str]:
    """Delete cached results that no active pack uses. Returns the directories removed."""
    keep = {cache_dir(p) for p in scan()[0].values()}
    gone = [d for d in sorted((config.DATA / "scores").glob("*/*")) if d.is_dir() and d not in keep]
    for d in gone:
        shutil.rmtree(d)
    return [str(d.relative_to(config.DATA)) for d in gone]


def pixels(image_id: int, path: str, at_least: int):
    """The image as RGB: the original when it is still there, else its thumbnail; None if neither reads."""
    from .sources import load as load_image
    for p in (Path(path or ""), config.THUMBS / f"{image_id}.jpg"):
        try:
            if p.is_file():
                return load_image(p, at_least)[0]
        except Exception as e:
            print("unreadable", p, e)
    return None


def stale() -> bool:
    """Whether the packs on disk differ from what the corpus has loaded, leaving out known failures."""
    from .store import STORE
    want = {n: p.key for n, p in scan()[0].items() if FAILED.get(n, ("",))[0] != p.key}
    return want != {n: p.key for n, p in STORE.packs.items() if n not in FAILED}


def fill(progress=None, retry=True) -> dict:
    """Compute every result that is missing: built-in spaces whose model changed, and active packs. A pack
    that cannot run is reported in FAILED and leaves the others alone."""
    from .store import STORE
    with _fill_lock:
        packs, problems = scan()
        paths = {r["id"]: r["path"] for r in db.q("SELECT id, path FROM images")}
        done = {}
        for space in config.SPACES:
            if n := _fill_builtin(space, paths, progress):
                done[space] = n
        for name in [n for n in STORE.packs if n not in packs]:
            STORE.drop_pack(name)
        for name in [n for n in FAILED if n not in packs]:
            del FAILED[name]
        with _open_lock:
            for key in set(_runners) - {p.key for p in packs.values()}:
                del _runners[key]
        for p in packs.values():
            if not retry and FAILED.get(p.name, ("",))[0] == p.key:
                continue
            before = len(cached_ids(p))
            try:
                _fill_pack(p, paths, progress)
                FAILED.pop(p.name, None)
            except Exception as e:
                FAILED[p.name] = (p.key, f"{type(e).__name__}: {e}")
                print(f"pack {p.name}: {FAILED[p.name][1]}", file=sys.stderr)
            after = len(cached_ids(p))
            if after > before:
                done[p.name] = after - before
            old = STORE.packs.get(p.name)
            if p.name in FAILED and not after:
                if old:
                    STORE.drop_pack(p.name)
            elif old is None or old.key != p.key or after > before:
                STORE.set_pack(p, *cached(p))
        return {"computed": done, "failed": {n: w for n, (_, w) in FAILED.items()}, "invalid": problems}


def _fill_pack(pack, paths, progress):
    have = set(cached_ids(pack).tolist())
    todo = [i for i in sorted(paths) if i not in have]
    batch = pack.spec["model"].get("batch", 32)
    if not todo:
        return
    with task(f"pack {pack.name}", len(todo)) as t:
        for k in range(0, len(todo), batch):
            ids = todo[k:k + batch]
            ims = [pixels(i, paths[i], pack.spec["input"]["size"]) for i in ids]
            good = [j for j, im in enumerate(ims) if im is not None]
            out = np.full((len(ids),) + (() if pack.kind == "scalar" else (pack.spec["output"]["dim"],)), np.nan, np.float32)
            if good:
                out[good] = run_split(pack, [ims[j] for j in good])
            _keep(pack, ids, out)
            t.update(min(len(todo), k + batch))
            if progress:
                progress(min(len(todo), k + batch), len(todo))


def _fill_builtin(space, paths, progress):
    from . import features
    from .store import STORE
    from PIL import Image
    todo = [i for i in STORE.missing(space) if i in paths]
    if not todo:
        return 0
    with task(f"space {space}", len(todo)) as t:
        for k in range(0, len(todo), 32):
            ids = todo[k:k + 32]
            ims = [(i, pixels(i, paths[i], 0)) for i in ids]
            ims = [(i, im) for i, im in ims if im is not None]
            if ims:
                res = features.compute([np.asarray(im.resize((256, 256), Image.BILINEAR)) for _, im in ims], [space])
                STORE.fill(np.array([i for i, _ in ims], np.int64), res["emb"], res["patches"])
            t.update(min(len(todo), k + 32))
            if progress:
                progress(min(len(todo), k + 32), len(todo))
    STORE.touch()
    return len(todo)


def report() -> list[dict]:
    """What is installed, for `novelty packs`, /api/packs and the chat's overview."""
    packs, problems = scan()
    n = len(db.q("SELECT id FROM images"))
    out = []
    for p in packs.values():
        r = {"name": p.name, "kind": p.kind, "axis" if p.kind == "scalar" else "space": p.axis if p.kind == "scalar" else p.name,
             "version": p.version, "license": p.license, "source": p.spec.get("source"), "key": p.key, "dir": str(p.dir),
             "computed": int(len(cached_ids(p))), "images": n}
        if p.name in FAILED:
            r["error"] = FAILED[p.name][1]
        out.append(r)
    return out + [{"dir": d, "error": e} for d, e in problems.items()]
