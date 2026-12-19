#!/usr/bin/env python3
"""Measure where this machine's disk goes, one line per run, so a drop in free space has a place.

On 2026-12-19 free space had fallen from 478 GiB to 203 GiB in three weeks and nothing could say
where it went: the reaper's log recorded only `df`, and `du` overstates every seeded worktree
(its tracked files are APFS clones of the primary checkout's; `tools/worktree_seed.py`). A hand
measurement found 136 GiB of private bytes in 121 worktrees, 56 GiB of them in a location no reaper
root reached. This prints, and appends to a JSON-lines ledger, the numbers that would have shown it:

- every registered worktree's *private* bytes (`cow_clone.tree_bytes`), summed by location:
  `<repo>-worktrees`, `<repo>/.claude/worktrees`, `~/.codex/worktrees`, beside the repository
  (`<repo>-*`), and anywhere else;
- `du` of the primary checkout's `.git` and `build/` and of the large per-user caches. These hold no
  clones, so `du` is honest there and much faster than asking APFS file by file.

The worktree half reads every file's private size and takes about 8 s a tree (17 min for 121 on
2026-12-19), so `routines/reap-worktrees/reap.sh` runs it once a day, not every four hours.
`--compare` prints the change per location since the ledger's previous line.

Stdlib only, for the routines' shell scripts.
"""

from __future__ import annotations

import argparse
import json
import subprocess
import sys
import time
from pathlib import Path
from typing import Dict, List, Optional, Tuple

sys.path.insert(0, str(Path(__file__).resolve().parent))
from cow_clone import tree_bytes  # noqa: E402

GIB = 1024 ** 3
DEFAULT_LEDGER = Path.home() / ".afield/routines/reap-worktrees/footprint.jsonl"

# Per-user caches that each reached tens of GiB on 2026-12-19. Missing ones are skipped.
CACHE_PATHS = (
    "~/.gradle", "~/.field4/lander-gradle-home", "~/.m2", "~/.konan", "~/.cache", "~/.npm",
    "~/.codex/sessions", "~/Library/Developer", "~/Library/Caches", "~/.afield",
)


def worktree_paths(repo: Path) -> List[Path]:
    out = subprocess.run(["git", "-C", str(repo), "worktree", "list", "--porcelain"],
                         capture_output=True, text=True, check=True).stdout
    paths = [Path(line[len("worktree "):]) for line in out.splitlines() if line.startswith("worktree ")]
    return [path for path in paths if path.resolve() != repo.resolve() and path.exists()]


def location(repo: Path, path: Path, home: Path) -> str:
    """The label a worktree is summed under; the same locations the reaper's families name."""
    repo, path = repo.resolve(), path.resolve()
    parent = path.parent
    if parent == repo.with_name(f"{repo.name}-worktrees"):
        return f"{repo.name}-worktrees"
    if parent == repo / ".claude/worktrees":
        return ".claude/worktrees"
    if parent == (home / ".claude-worktrees").resolve():
        return "~/.claude-worktrees"
    if parent.parent == (home / ".codex/worktrees").resolve():
        return "~/.codex/worktrees"
    prefix = f"{repo.name}-"
    if parent == repo.parent and path.name.startswith(prefix):
        return f"{repo.name}-*"
    if parent.parent == repo.parent and parent.name.startswith(prefix):
        return f"{parent.name}/*"
    return "elsewhere"


def du_bytes(path: Path) -> Optional[int]:
    if not path.exists():
        return None
    out = subprocess.run(["du", "-sk", str(path)], capture_output=True, text=True, check=False).stdout
    try:
        return int(out.split()[0]) * 1024
    except (IndexError, ValueError):
        return None


def measure(repo: Path, home: Path, *, worktrees: bool = True) -> Dict[str, object]:
    groups: Dict[str, Tuple[int, int]] = {}
    if worktrees:
        for path in worktree_paths(repo):
            label = location(repo, path, home)
            _, _, private = tree_bytes([path])
            count, total = groups.get(label, (0, 0))
            groups[label] = (count + 1, total + private)
    paths = {f"{repo.name}/.git": repo / ".git", f"{repo.name}/build": repo / "build"}
    paths.update({raw: Path(raw).expanduser() for raw in CACHE_PATHS})
    caches = {label: size for label, path in paths.items() if (size := du_bytes(path)) is not None}
    free = subprocess.run(["df", "-k", str(repo)], capture_output=True, text=True, check=True).stdout
    return {
        "at": time.strftime("%Y-%m-%dT%H:%M:%S%z"),
        "free": int(free.splitlines()[1].split()[3]) * 1024,
        "worktrees": {label: {"count": count, "private": total} for label, (count, total) in groups.items()},
        "paths": caches,
    }


def summary(entry: Dict[str, object], previous: Optional[Dict[str, object]] = None) -> str:
    def gib(value: int) -> str:
        return f"{value / GIB:.1f}"

    def delta(now: int, before: Optional[int]) -> str:
        return "" if before is None else f" ({(now - before) / GIB:+.1f})"

    lines = [f"footprint at {entry['at']}: free {gib(entry['free'])} GiB"
             + delta(entry["free"], previous and previous.get("free"))]
    trees = entry["worktrees"]
    if trees:
        before = (previous or {}).get("worktrees", {})
        total = sum(row["private"] for row in trees.values())
        count = sum(row["count"] for row in trees.values())
        # A --no-worktrees line has no worktree half to compare against.
        before_total = sum(row["private"] for row in before.values()) if before else None
        lines.append(f"  worktrees: {count} trees, {gib(total)} GiB private{delta(total, before_total)}")
        for label, row in sorted(trees.items(), key=lambda item: -item[1]["private"]):
            was = before.get(label, {}).get("private", 0) if before else None
            lines.append(f"    {label:<30} {row['count']:4d}  {gib(row['private']):>7} GiB{delta(row['private'], was)}")
    paths = entry["paths"]
    before_paths = (previous or {}).get("paths", {})
    lines.append("  paths (du):")
    for label, size in sorted(paths.items(), key=lambda item: -item[1]):
        lines.append(f"    {label:<30}       {gib(size):>7} GiB{delta(size, before_paths.get(label) if previous else None)}")
    return "\n".join(lines)


def last_entry(ledger: Path) -> Optional[Dict[str, object]]:
    if not ledger.is_file():
        return None
    for line in reversed(ledger.read_text().splitlines()):
        try:
            return json.loads(line)
        except json.JSONDecodeError:
            continue
    return None


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--repo", type=Path, default=Path(__file__).resolve().parent.parent)
    parser.add_argument("--ledger", type=Path, default=DEFAULT_LEDGER,
                        help=f"JSON-lines file each run appends to (default {DEFAULT_LEDGER})")
    parser.add_argument("--no-worktrees", action="store_true", help="skip the slow per-file worktree half")
    parser.add_argument("--compare", action="store_true",
                        help="print the ledger's last line against the one before it; measure nothing")
    args = parser.parse_args(argv)
    if args.compare:
        lines = [json.loads(line) for line in args.ledger.read_text().splitlines() if line.strip()] \
            if args.ledger.is_file() else []
        if not lines:
            print(f"no ledger entries in {args.ledger}")
            return 1
        print(summary(lines[-1], lines[-2] if len(lines) > 1 else None))
        return 0
    repo = Path(subprocess.run(["git", "-C", str(args.repo), "rev-parse", "--path-format=absolute",
                                "--git-common-dir"], capture_output=True, text=True, check=True).stdout.strip()).parent
    previous = last_entry(args.ledger)
    entry = measure(repo, Path.home(), worktrees=not args.no_worktrees)
    print(summary(entry, previous))
    args.ledger.parent.mkdir(parents=True, exist_ok=True)
    with args.ledger.open("a") as ledger:
        ledger.write(json.dumps(entry, sort_keys=True) + "\n")
    print(f"appended to {args.ledger}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
