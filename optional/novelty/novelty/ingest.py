"""Turn folders, Field keyframe-sweep archives, and uploads into rows + features."""

import hashlib
import json
import time
from pathlib import Path

import numpy as np
from PIL import Image

from . import config, db, features, packs
from .sources import _flat, discover, load, sha1_file  # noqa: F401  (ingest._flat and ingest.discover are used elsewhere)
from .store import STORE

CHUNK = 32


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
