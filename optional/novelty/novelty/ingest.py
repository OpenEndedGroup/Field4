"""Turn folders, Field keyframe-sweep archives, and uploads into rows + features."""

import hashlib
import json
import os
import time
from pathlib import Path

import numpy as np
from PIL import Image, ImageOps

from . import config, db, features, packs
from .store import STORE

Image.MAX_IMAGE_PIXELS = None
CHUNK = 32


# ---------------------------------------------------------------- discovery

def is_sweep_archive(p: Path) -> bool:
    return (p / "sweep.json").exists() or (p / "renders").is_dir() and any((p / "renders").glob("*/manifest.json"))


def flatten_key(key: dict) -> dict:
    """Field KeyDTO -> flat lanes. vec3 'camera.at' -> lane.camera.at.x/y/z; strings stay strings."""
    out = {}
    for name, v in (key.get("values") or {}).items():
        t = v.get("type")
        if t in ("num", "long"):
            out[f"lane.{name}"] = v.get("value")
        elif t == "bool":
            out[f"lane.{name}"] = 1.0 if v.get("value") else 0.0
        elif t in ("vec2", "vec3", "vec4", "quat"):
            for c in "xyzw":
                if c in v:
                    out[f"lane.{name}.{c}"] = v[c]
        elif t in ("dualquat", "cameraPose"):
            for c, val in v.items():
                if c != "type":
                    out[f"lane.{name}.{c}"] = val
        elif t in ("string",):
            out[f"lane.{name}"] = v.get("value")
        elif t in ("stacksl", "sourceBlock", "sourceFunction"):
            src = v.get("source") or v.get("value") or ""
            out[f"lane.{name}"] = "code:" + hashlib.sha1(src.encode()).hexdigest()[:8]
    return out


def sweep_items(root: Path):
    for mf in sorted((root / "renders").glob("*/manifest.json")):
        d = mf.parent
        try:
            man = json.loads(mf.read_text())
        except Exception:
            continue
        if man.get("status") not in (None, "done", "ok", "completed", "complete"):
            if man.get("status") in ("running", "failed"):
                continue
        img = None
        for a in man.get("artifacts", []):
            f = a.get("file")
            if f and Path(f).suffix.lower() in config.IMAGE_EXT and (d / f).exists():
                img = d / f
                break
        if img is None:
            cands = sorted(p for p in d.iterdir() if p.suffix.lower() in config.IMAGE_EXT)
            if not cands:
                continue
            img = cands[0]
        key = {}
        if (d / "key.json").exists():
            try:
                key = json.loads((d / "key.json").read_text())
            except Exception:
                key = {}
        meta = {
            "_name": d.name,
            "sweep.index": man.get("index"),
            "sweep.seed": man.get("seed"),
            "sweep.anchor": man.get("anchor"),
            "sweep.pole": man.get("extrapolationPole") or "",
            "sweep.gain": man.get("extrapolationGain"),
            "sweep.extrapolated": 1.0 if man.get("extrapolationGain") else 0.0,
            "sweep.arity": len(man.get("parents", [])),
            "sweep.duration_ms": man.get("durationMs"),
        }
        for p in man.get("parents", []):
            meta[f"parent.{p['key']}"] = p.get("weight")
        meta.update(flatten_key(key))
        recipe = {"key": key, "manifest": man, "dir": str(d)}
        yield img, meta, recipe


def folder_items(root: Path):
    for dp, dn, fn in os.walk(root):
        dn[:] = sorted(x for x in dn if not x.startswith("."))
        for f in sorted(fn):
            p = Path(dp) / f
            if p.suffix.lower() not in config.IMAGE_EXT or f.startswith("."):
                continue
            meta, recipe = {}, None
            for side in (p.with_suffix(".json"), Path(str(p) + ".json")):
                if side.exists():
                    try:
                        j = json.loads(side.read_text())
                        recipe = j
                        meta.update({k: v for k, v in _flat(j).items()})
                    except Exception:
                        pass
                    break
            rel = p.parent.relative_to(root)
            if str(rel) != ".":
                meta["folder"] = str(rel)
            yield p, meta, recipe


def _flat(d, prefix="meta."):
    out = {}
    if isinstance(d, dict):
        for k, v in d.items():
            if isinstance(v, (dict,)):
                out.update(_flat(v, f"{prefix}{k}."))
            elif isinstance(v, (int, float, str, bool)) or v is None:
                out[f"{prefix}{k}"] = float(v) if isinstance(v, bool) else v
    return out


def discover(path: str):
    root = Path(path).expanduser().resolve()
    if root.is_file():
        return "file", [(root, {}, None)]
    if is_sweep_archive(root):
        return "sweep", list(sweep_items(root))
    if any(root.glob("*/sweep.json")) or any(root.glob("*/renders/*/manifest.json")):
        items = []
        for sub in sorted(root.iterdir()):
            if sub.is_dir() and is_sweep_archive(sub):
                for img, meta, rec in sweep_items(sub):
                    meta["sweep.run"] = sub.name
                    items.append((img, meta, rec))
        return "sweeps", items
    return "folder", list(folder_items(root))


# ---------------------------------------------------------------- processing

def load(path: Path, at_least: int = 0):
    """(RGB image, width, height). A large JPEG is decoded at reduced size, but not below at_least pixels."""
    im = Image.open(path)
    w, h = im.size
    if im.format == "JPEG":
        side = max(config.THUMB_SIZE * 2, at_least)
        im.draft("RGB", (side, side))
    im = ImageOps.exif_transpose(im)
    if im.mode in ("RGBA", "LA", "P"):
        im = im.convert("RGBA")
        bg = Image.new("RGBA", im.size, (0, 0, 0, 255))
        im = Image.alpha_composite(bg, im)
    im = im.convert("RGB")
    return im, w, h


def sha1_file(p: Path) -> str:
    h = hashlib.sha1()
    with open(p, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def ingest(items, source: str, src_path: str, progress=None) -> dict:
    """items: iterable of (path, meta, recipe). Skips known paths (same mtime) and known content."""
    config.ensure_dirs()
    known_paths = {r["path"]: r["mtime"] for r in db.q("SELECT path, mtime FROM seen")}
    known_sha = {r["sha1"] for r in db.q("SELECT sha1 FROM images")}
    todo = []
    for p, meta, recipe in items:
        p = Path(p)
        try:
            mt = p.stat().st_mtime
        except FileNotFoundError:
            continue
        if known_paths.get(str(p)) == mt:
            continue
        todo.append((p, mt, meta, recipe))
    if not todo:
        return {"added": 0, "skipped": "all known"}
    batch = None
    added = 0
    spaces = config.SPACES
    for i0 in range(0, len(todo), CHUNK):
        chunk = todo[i0:i0 + CHUNK]
        rows, arrs = [], []
        for p, mt, meta, recipe in chunk:
            try:
                sha = sha1_file(p)
                db.conn().execute("INSERT OR REPLACE INTO seen(path, mtime, sha1) VALUES (?,?,?)", (str(p), mt, sha))
                if sha in known_sha:
                    continue
                im, w, h = load(p)
            except Exception as e:  # unreadable file
                print("skip", p, e)
                continue
            known_sha.add(sha)
            arrs.append(np.asarray(im.resize((256, 256), Image.BILINEAR)))
            th = im.copy()
            th.thumbnail((config.THUMB_SIZE, config.THUMB_SIZE), Image.LANCZOS)
            name = meta.pop("_name", p.name)
            rows.append(dict(sha1=sha, path=str(p), mtime=mt, name=name, w=w, h=h, meta=meta, recipe=recipe, thumb=th))
        db.conn().commit()
        if not rows:
            continue
        if batch is None:
            batch = db.new_batch(source, src_path)
        res = features.compute(arrs, spaces)
        ids = []
        c = db.conn()
        for r, st in zip(rows, res["stats"]):
            st["aspect"] = r["w"] / max(1, r["h"])
            st = {k: (v if v == v and abs(v) != float("inf") else None) for k, v in st.items()}
            cur = c.execute(
                "INSERT INTO images(sha1,path,mtime,name,source,batch,added,width,height,meta,recipe,stats) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                (r["sha1"], r["path"], r["mtime"], r["name"], source, batch, time.time(), r["w"], r["h"],
                 json.dumps(r["meta"]), json.dumps(r["recipe"]) if r["recipe"] is not None else None, json.dumps(st)),
            )
            ids.append(cur.lastrowid)
            r["thumb"].save(config.THUMBS / f"{cur.lastrowid}.jpg", quality=88)
        c.commit()
        STORE.append(batch, np.array(ids, dtype=np.int64), res["emb"], res["patches"])
        added += len(ids)
        if progress:
            progress(added, len(todo))
    if batch is not None:
        db.x("UPDATE batches SET count=? WHERE id=?", (added, batch))
        packs.fill(progress)
    return {"added": added, "batch": batch, "duplicates": len(todo) - added}


def ingest_path(path: str, source: str | None = None, progress=None) -> dict:
    kind, items = discover(path)
    root = str(Path(path).expanduser().resolve())
    name = source or Path(root).name
    db.x("INSERT OR REPLACE INTO sources(path, name, watch, last_scan) VALUES (?,?,COALESCE((SELECT watch FROM sources WHERE path=?),0),?)",
         (root, name, root, time.time()))
    r = ingest(items, name, root, progress)
    r["kind"] = kind
    r["found"] = len(items)
    return r


def save_upload(data: bytes, filename: str) -> Path:
    config.ensure_dirs()
    sha = hashlib.sha1(data).hexdigest()
    ext = Path(filename).suffix.lower() or ".png"
    p = config.IMAGES / f"{sha}{ext}"
    if not p.exists():
        p.write_bytes(data)
    return p
