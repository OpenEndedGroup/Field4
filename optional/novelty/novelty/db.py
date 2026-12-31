import json
import sqlite3
import threading
import time

from . import config

_local = threading.local()

SCHEMA = """
CREATE TABLE IF NOT EXISTS images (
  id INTEGER PRIMARY KEY,
  sha1 TEXT UNIQUE,
  path TEXT,
  mtime REAL,
  name TEXT,
  source TEXT,
  batch INTEGER,
  added REAL,
  width INTEGER,
  height INTEGER,
  meta TEXT,
  recipe TEXT,
  stats TEXT
);
CREATE INDEX IF NOT EXISTS images_path ON images(path);
CREATE TABLE IF NOT EXISTS seen (
  path TEXT PRIMARY KEY,
  mtime REAL,
  sha1 TEXT
);
CREATE TABLE IF NOT EXISTS batches (
  id INTEGER PRIMARY KEY,
  source TEXT,
  path TEXT,
  created REAL,
  count INTEGER DEFAULT 0
);
CREATE TABLE IF NOT EXISTS sources (
  path TEXT PRIMARY KEY,
  name TEXT,
  watch INTEGER DEFAULT 0,
  last_scan REAL
);
CREATE TABLE IF NOT EXISTS targets (
  id INTEGER PRIMARY KEY,
  name TEXT,
  def TEXT,
  updated REAL
);
CREATE TABLE IF NOT EXISTS labels (
  name TEXT,
  image INTEGER,
  w INTEGER,
  t REAL,
  PRIMARY KEY (name, image)
);
CREATE TABLE IF NOT EXISTS learned (
  name TEXT PRIMARY KEY,
  def TEXT
);
CREATE TABLE IF NOT EXISTS probes (
  id INTEGER PRIMARY KEY,
  name TEXT UNIQUE,
  kind TEXT,
  def TEXT
);
"""


def conn() -> sqlite3.Connection:
    c = getattr(_local, "c", None)
    if c is None:
        config.ensure_dirs()
        c = sqlite3.connect(config.DB_PATH, timeout=30)
        c.row_factory = sqlite3.Row
        c.execute("PRAGMA journal_mode=WAL")
        c.executescript(SCHEMA)
        _local.c = c
    return c


def q(sql, args=()):
    return conn().execute(sql, args).fetchall()


def x(sql, args=()):
    c = conn()
    cur = c.execute(sql, args)
    c.commit()
    return cur.lastrowid


def new_batch(source, path) -> int:
    return x("INSERT INTO batches(source, path, created) VALUES (?,?,?)", (source, path, time.time()))


def image_rows(cols="*"):
    return q(f"SELECT {cols} FROM images ORDER BY id")


def get_image(i):
    r = q("SELECT * FROM images WHERE id=?", (i,))
    return r[0] if r else None


def targets():
    return [dict(id=r["id"], name=r["name"], **json.loads(r["def"])) for r in q("SELECT * FROM targets ORDER BY id")]


def get_target(tid):
    r = q("SELECT * FROM targets WHERE id=?", (tid,))
    if not r:
        return None
    return dict(id=r[0]["id"], name=r[0]["name"], **json.loads(r[0]["def"]))


def save_target(t: dict) -> int:
    d = {k: v for k, v in t.items() if k not in ("id", "name")}
    if t.get("id"):
        x("UPDATE targets SET name=?, def=?, updated=? WHERE id=?", (t.get("name", ""), json.dumps(d), time.time(), t["id"]))
        return t["id"]
    return x("INSERT INTO targets(name, def, updated) VALUES (?,?,?)", (t.get("name", "target"), json.dumps(d), time.time()))
