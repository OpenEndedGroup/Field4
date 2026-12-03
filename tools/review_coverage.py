#!/usr/bin/env python3
"""A review routine's ledger: which changed files a partial pass has already reviewed.

The docs-voice and docs-teaching-code routines review what changed on `main` since their last
whole-range checkpoint (a `Docs-*-Reviewed-Through` trailer). A pass that runs out of time used to
leave no record of what it had done, so every later pass started again from that checkpoint and
re-chose pages it had already reviewed. The ledger is that record. It lives on `main` beside the
routine and lands in the same commit as the batch it describes, so it only ever claims work that
landed.

Each entry is a file and the git blob it was reviewed as. A file counts as covered while its blob
at the target is still that blob; once someone changes it, it is to revisit, and only the change
since the review needs reading (`git diff <blob> <target>:<path>`). When nothing is left, `complete`
moves the baseline to the target and empties the ledger, and the pass writes its trailer.

    review_coverage.py status   LEDGER [--target REV] [--json] [--list N]
    review_coverage.py record   LEDGER PATH... [--at REV] [--edited] [--note TEXT] [--date YYYY-MM-DD]
    review_coverage.py complete LEDGER --target REV

The ledger is JSON:

    {
      "routine": "docs-voice",
      "baseline": "<full SHA of the last whole-range checkpoint>",
      "include": ["public/docs/**/*.md"],          # git glob pathspecs
      "exclude": ["public/docs/reference/**"],
      "code": false,                               # true: a Markdown file counts only when a
                                                   # changed line is inside a code fence
      "files": {"public/docs/web.md": {"blob": "...", "reviewed": "2026-12-02", "edited": true}}
    }
"""

from __future__ import annotations

import argparse
import datetime as _dt
import fnmatch
import json
import re
import subprocess
import sys
from dataclasses import dataclass, field
from pathlib import Path

HUNK = re.compile(r"^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@")
FENCE = re.compile(r"^\s*(```+|~~~+)")


def git(repo: Path, *args: str, check: bool = True) -> str:
    result = subprocess.run(["git", "-C", str(repo), *args], capture_output=True, text=True)
    if check and result.returncode != 0:
        raise SystemExit(f"git {' '.join(args)}: {result.stderr.strip() or result.returncode}")
    return result.stdout


def load(path: Path) -> dict:
    ledger = json.loads(path.read_text())
    for key in ("routine", "baseline", "include"):
        if key not in ledger:
            raise SystemExit(f"{path}: the ledger has no '{key}'")
    ledger.setdefault("exclude", [])
    ledger.setdefault("code", False)
    ledger.setdefault("files", {})
    return ledger


def save(path: Path, ledger: dict) -> None:
    ledger["files"] = dict(sorted(ledger["files"].items()))
    path.write_text(json.dumps(ledger, indent=2, ensure_ascii=False) + "\n")


def repo_of(path: Path) -> Path:
    return Path(git(path.resolve().parent, "rev-parse", "--show-toplevel").strip())


def pathspecs(ledger: dict) -> list[str]:
    return [f":(glob){p}" for p in ledger["include"]] + [f":(exclude,glob){p}" for p in ledger["exclude"]]


def in_scope(ledger: dict, path: str) -> bool:
    def match(pattern: str) -> bool:
        # git's `**/` also matches no directory at all; fnmatch's `*` already crosses `/`.
        return fnmatch.fnmatchcase(path, pattern) or fnmatch.fnmatchcase(path, pattern.replace("**/", ""))

    return any(match(p) for p in ledger["include"]) and not any(match(p) for p in ledger["exclude"])


def blob(repo: Path, rev: str, path: str) -> str | None:
    out = subprocess.run(["git", "-C", str(repo), "rev-parse", "--verify", "--quiet", f"{rev}:{path}"],
                         capture_output=True, text=True)
    return out.stdout.strip() or None


def fenced_lines(text: str) -> set[int]:
    """1-based numbers of the lines inside (and including) Markdown code fences."""
    inside, opener, lines = False, "", set()
    for number, line in enumerate(text.splitlines(), start=1):
        match = FENCE.match(line)
        if not inside and match:
            inside, opener = True, match.group(1)[0] * 3
            lines.add(number)
        elif inside:
            lines.add(number)
            if line.strip().startswith(opener) and line.strip().strip(opener[0]) == "":
                inside = False
    return lines


def touches_code(repo: Path, old: str | None, new: str, path: str) -> bool:
    """Whether the change from blob `old` to blob `new` alters a fenced line (always, outside Markdown)."""
    if not path.endswith(".md"):
        return True
    new_text = git(repo, "cat-file", "-p", new)
    if old is None:
        return bool(fenced_lines(new_text))
    old_fenced = fenced_lines(git(repo, "cat-file", "-p", old))
    new_fenced = fenced_lines(new_text)
    for line in git(repo, "diff", "-U0", old, new).splitlines():
        hunk = HUNK.match(line)
        if not hunk:
            continue
        a, b = int(hunk.group(1)), int(hunk.group(2) or "1")
        c, d = int(hunk.group(3)), int(hunk.group(4) or "1")
        if any(n in old_fenced for n in range(a, a + b)) or any(n in new_fenced for n in range(c, c + d)):
            return True
    return False


@dataclass
class Status:
    baseline: str
    target: str
    covered: list[str] = field(default_factory=list)
    revisit: list[str] = field(default_factory=list)
    unreviewed: list[str] = field(default_factory=list)
    prose_only: list[str] = field(default_factory=list)
    deleted: list[str] = field(default_factory=list)

    @property
    def done(self) -> bool:
        return not self.revisit and not self.unreviewed

    def as_json(self, ledger: dict) -> dict:
        return {
            "routine": ledger["routine"], "baseline": self.baseline, "target": self.target, "done": self.done,
            "covered": self.covered,
            "revisit": [{"path": p, "reviewedBlob": ledger["files"][p]["blob"],
                         "diff": f"git diff {ledger['files'][p]['blob']} {self.target}:{p}"} for p in self.revisit],
            "unreviewed": self.unreviewed, "proseOnly": self.prose_only, "deleted": self.deleted,
        }


def compute_status(repo: Path, ledger: dict, target: str) -> Status:
    target = git(repo, "rev-parse", "--verify", f"{target}^{{commit}}").strip()
    baseline = git(repo, "rev-parse", "--verify", f"{ledger['baseline']}^{{commit}}").strip()
    if subprocess.run(["git", "-C", str(repo), "merge-base", "--is-ancestor", baseline, target]).returncode != 0:
        raise SystemExit(f"baseline {baseline[:10]} is not an ancestor of target {target[:10]}")
    status = Status(baseline, target)
    changed = git(repo, "diff", "--name-status", "--no-renames", baseline, target, "--", *pathspecs(ledger))
    for line in changed.splitlines():
        kind, _, path = line.partition("\t")
        if kind.startswith("D"):
            status.deleted.append(path)
            continue
        now = blob(repo, target, path)
        entry = ledger["files"].get(path)
        if entry and entry["blob"] == now:
            status.covered.append(path)
            continue
        since = entry["blob"] if entry else blob(repo, baseline, path)
        if ledger["code"] and not touches_code(repo, since, now, path):
            # Reviewed as code and changed only in prose since, or never had a code change: nothing
            # for a code review to read.
            (status.covered if entry else status.prose_only).append(path)
            continue
        (status.revisit if entry else status.unreviewed).append(path)
    return status


def cmd_status(args) -> int:
    ledger_path = Path(args.ledger)
    ledger, repo = load(ledger_path), repo_of(ledger_path)
    status = compute_status(repo, ledger, args.target)
    if args.json:
        print(json.dumps(status.as_json(ledger), indent=2))
        return 0
    print(f"{ledger['routine']}: {status.baseline[:10]}..{status.target[:10]}")
    print(f"  covered {len(status.covered)}, to revisit {len(status.revisit)}, unreviewed {len(status.unreviewed)}"
          + (f", prose-only {len(status.prose_only)}" if ledger["code"] else "") + f", deleted {len(status.deleted)}")
    for path in status.revisit[: args.list]:
        print(f"  revisit    {path}   git diff {ledger['files'][path]['blob'][:12]} {status.target[:10]}:{path}")
    for path in status.unreviewed[: args.list]:
        print(f"  unreviewed {path}")
    hidden = max(0, len(status.revisit) - args.list) + max(0, len(status.unreviewed) - args.list)
    if hidden:
        print(f"  ... and {hidden} more (--list N, or --json)")
    if status.done:
        print("  nothing left: run `complete` and land the whole-range trailer")
    return 0


def cmd_record(args) -> int:
    ledger_path = Path(args.ledger)
    ledger, repo = load(ledger_path), repo_of(ledger_path)
    day = args.date or _dt.date.today().isoformat()
    for raw in args.paths:
        path = Path(raw)
        rel = (path.resolve().relative_to(repo.resolve()) if path.is_absolute() or path.exists() else path).as_posix()
        if not in_scope(ledger, rel):
            raise SystemExit(f"{rel} is outside {ledger['routine']}'s include/exclude patterns")
        if args.at:
            sha = blob(repo, args.at, rel) or sys.exit(f"{rel} does not exist at {args.at}")
        else:
            file = repo / rel
            if not file.is_file():
                raise SystemExit(f"{rel} is not a file in the working tree")
            sha = git(repo, "hash-object", "--path", rel, str(file)).strip()
        entry = {"blob": sha, "reviewed": day, "edited": bool(args.edited)}
        if args.note:
            entry["note"] = args.note
        ledger["files"][rel] = entry
        print(f"recorded {rel} as {sha[:12]}")
    save(ledger_path, ledger)
    return 0


def cmd_complete(args) -> int:
    ledger_path = Path(args.ledger)
    ledger, repo = load(ledger_path), repo_of(ledger_path)
    status = compute_status(repo, ledger, args.target)
    if not status.done:
        print(f"not complete: {len(status.revisit)} to revisit, {len(status.unreviewed)} unreviewed", file=sys.stderr)
        for path in (status.revisit + status.unreviewed)[:20]:
            print(f"  {path}", file=sys.stderr)
        return 1
    ledger["baseline"], ledger["files"] = status.target, {}
    save(ledger_path, ledger)
    print(f"{ledger['routine']}: baseline is now {status.target}; trailer it on the commit that lands this ledger")
    return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    sub = parser.add_subparsers(dest="command", required=True)
    s = sub.add_parser("status", help="what is covered, to revisit and unreviewed between the baseline and a target")
    s.add_argument("ledger")
    s.add_argument("--target", default="main")
    s.add_argument("--json", action="store_true")
    s.add_argument("--list", type=int, default=40)
    s.set_defaults(func=cmd_status)
    r = sub.add_parser("record", help="record files as reviewed, at their working-tree content or at --at REV")
    r.add_argument("ledger")
    r.add_argument("paths", nargs="+")
    r.add_argument("--at", help="record the file as it is at this revision instead of in the working tree")
    r.add_argument("--edited", action="store_true", help="the pass changed this file")
    r.add_argument("--note")
    r.add_argument("--date")
    r.set_defaults(func=cmd_record)
    c = sub.add_parser("complete", help="move the baseline to the target once nothing is left")
    c.add_argument("ledger")
    c.add_argument("--target", required=True)
    c.set_defaults(func=cmd_complete)
    args = parser.parse_args(argv)
    return args.func(args)


if __name__ == "__main__":
    sys.exit(main())
