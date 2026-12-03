#!/usr/bin/env python3
"""Measure the code Field4 grew from before its own repo began, into `loc_prehistory.json`.

Field4's git history starts on 3 Nov 2025 with 33k lines already written. They were written
from 25 Jul 2024 on, in the working folder `~/field4` still is (the folder's birth date is the
day of the clone), under a git repo cloned from JetBrains' `kotlin-hands-on/jvm-js-fullstack`
template. That repo never got a commit of its own work: its `.git` was set aside as
`~/temp/jvm_js-fullstack.git.aside` with the template's 38 commits, two indexes of staged files
and ~2,400 loose blobs, and `.git` was made new. So there is no history to walk, only the
snapshots that survive:

* the template itself, the `final` branch of the set-aside repo, on the day it was cloned;
* `~/temp/jvm-js-fullstack copy`, a copy of the working tree, newest file 22 Mar 2025;
* `~/temp/field4`, another copy, newest file 21 Jun 2025 (two files in it were edited again in
  Jul 2026; those count at their version in the previous snapshot instead).

Each is counted with `loc_history`'s rules, plus two vendored paths from the old layout
(`static/remote_3editor/{examples,js}/`, the three.js editor before it moved under
`extensions/`). Not used, because each is a *partial* picture that would read as a dip:

* the two staged indexes (22 Mar and 13 Oct 2025) hold 11k and 22k lines — only what had been
  `git add`ed, which by October was a third of the Kotlin;
* the loose blobs are mostly 4-line stubs the IDE staged when it created each file, so they date
  a file's birth, not its size.

`tools/loc_chart.py` draws these points before the first day of `loc_history`'s series, joined by
straight lines. The old folders are not in the repo, so the measured result is committed and
this script is only re-run if a better snapshot turns up.

Usage:
    python3 tools/loc_prehistory.py              # rewrites tools/loc_prehistory.json
    python3 tools/loc_prehistory.py --check      # measure and print, write nothing
"""

from __future__ import annotations

import argparse
import json
import os
import subprocess
import sys
from collections import defaultdict
from datetime import date, datetime
from pathlib import Path

TOOLS_ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(TOOLS_ROOT))

import loc_history as L  # noqa: E402

OUT = TOOLS_ROOT / "loc_prehistory.json"
TEMP = Path.home() / "temp"

# The three.js editor and its examples, where they sat before moving under `extensions/`.
OLD_VENDORED_DIRS = ("/remote_3editor/examples/", "/remote_3editor/js/")
# Build output, dependency caches and jars: never source, and not tracked once Field4 began.
SKIP_DIRS = frozenset({".git", ".gradle", ".idea", ".vscode", "build", "node_modules",
                       "kotlin-js-store", "libs"})

# (date, label, kind, where). `date` None means "the newest counted file's mtime".
SNAPSHOTS = (
    ("2024-07-25", "the jvm-js-fullstack template, cloned", "git",
     (TEMP / "jvm_js-fullstack.git.aside", "final")),
    (None, "working copy `jvm-js-fullstack copy`", "tree", TEMP / "jvm-js-fullstack copy"),
    (None, "working copy `~/temp/field4`", "tree", TEMP / "field4"),
)
# A file touched after this was edited after its copy was taken (see the module docstring).
FIELD4_EPOCH = "2025-11-03"


def classify(path: str, documents: frozenset[str]) -> str:
    if any(frag in path for frag in OLD_VENDORED_DIRS):
        return "vendored"
    return L.classify(path, documents)


def _git_files(gitdir: Path, ref: str) -> dict[str, tuple[bytes, None]]:
    env = dict(os.environ, GIT_DIR=str(gitdir))
    listing = subprocess.run(["git", "ls-tree", "-r", ref], env=env, capture_output=True,
                             check=True).stdout.decode().splitlines()
    files = {}
    for line in listing:
        meta, path = line.split("\t", 1)
        obj = meta.split()[2]
        if L.COUNTED_EXT.search(path) or path.endswith("/" + L.DOCUMENT_MARKER):
            files[path] = (subprocess.run(["git", "cat-file", "blob", obj], env=env,
                                          capture_output=True, check=True).stdout, None)
    return files


def _tree_files(root: Path) -> dict[str, tuple[bytes, float]]:
    files = {}
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames[:] = [d for d in dirnames if d not in SKIP_DIRS]
        for name in filenames:
            full = Path(dirpath) / name
            path = full.relative_to(root).as_posix()
            if L.COUNTED_EXT.search(path) or name == L.DOCUMENT_MARKER:
                files[path] = (full.read_bytes(), full.stat().st_mtime)
    return files


def measure() -> list[dict]:
    out, previous = [], {}
    epoch = datetime.fromisoformat(FIELD4_EPOCH).timestamp()
    for when, label, kind, where in SNAPSHOTS:
        files = _git_files(*where) if kind == "git" else _tree_files(where)
        stale = sorted(p for p, (_, m) in files.items() if m is not None and m >= epoch)
        for path in stale:  # edited after the copy was taken: fall back to the version before
            if path in previous:
                files[path] = (previous[path], None)
            else:
                del files[path]
        if when is None:
            when = date.fromtimestamp(max(m for _, m in files.values() if m is not None)).isoformat()
        documents = frozenset(p.rpartition("/")[0] for p in files
                              if p.endswith("/" + L.DOCUMENT_MARKER))
        totals = {c: defaultdict(int) for c in L.CATEGORIES}
        for path, (data, _) in files.items():
            if L.COUNTED_EXT.search(path):
                totals[classify(path, documents)][L.language(path)] += L._lines(data)
        out.append({
            "date": when,
            "source": label,
            "ours": {lang: totals["ours"].get(lang, 0) for lang in L.LANGS},
            "examples": dict(totals["examples"]),
            "vendored": sum(totals["vendored"].values()),
            "generated": sum(totals["generated"].values()),
            "earlier_version": stale,
        })
        previous = {p: d for p, (d, _) in files.items()}
    return out


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--check", action="store_true", help="print the measure, write nothing")
    args = ap.parse_args()
    snapshots = measure()
    for s in snapshots:
        print(f"{s['date']}  {sum(s['ours'].values()):>7,}  {s['source']}", file=sys.stderr)
    if not args.check:
        OUT.write_text(json.dumps({"snapshots": snapshots}, indent=1) + "\n")
        print(f"wrote {OUT}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
