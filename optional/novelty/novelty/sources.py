"""Finding images on disk (folders, Field keyframe-sweep archives) and reading them. No torch."""

import hashlib
import json
import os
from pathlib import Path

from PIL import Image, ImageOps

from . import config

Image.MAX_IMAGE_PIXELS = None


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


# ---------------------------------------------------------------- reading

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
