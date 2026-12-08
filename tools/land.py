#!/usr/bin/env python3
"""The landing queue: agents enqueue a branch and stop; one lander puts it on `main`.

    uv run python tools/land.py precheck [--plan]                 # first: the guards this diff can trip
    uv run python tools/land.py enqueue [branch] [--note "..."]   # agents: this, then stop
    uv run python tools/land.py status [id] [--watch]             # what is queued, landed, bounced
    uv run python tools/land.py wait <id> [--timeout S]           # block until it lands or bounces (3: timed out)
    uv run python tools/land.py mine [branch]                     # the mailbox: this branch's attempts
    uv run python tools/land.py retract [branch|id]               # take a queued item back out
    uv run python tools/land.py sync [--push]                     # bring origin/main in via the queue
    uv run python tools/land.py doc                               # build the local docs when its turn arrives
    uv run python tools/land.py huh [--context]                   # ask the agent what the queue is doing
    uv run python tools/land.py bouncy [--hours 12] [--context]   # ask the agent about stranded bounces
    uv run python tools/land.py run [--once]                      # the lander (one per clone)

Why: every agent used to land itself. Each merged `main`, ran ~45 minutes of guards, found `main` had
moved, and merged again, colliding with everyone else doing the same. Here only the lander writes to
`main`, one item at a time, so nobody races and nobody needs to wait for a landing.

Batching: the lander takes up to --batch (default 8) of the oldest items per round, merges each as
its own commit, and runs ONE regeneration and ONE guard for all of them. A red round is bisected:
the batch halves and retries from the oldest until the culprit bounces alone, and every retry builds
on the current main, so a pair that only breaks together lands the first and bounces the second. A
branch that conflicts only with another branch in its batch is deferred to a later round, not bounced.

What the lander does with each round:

1. Resets its own worktree to `main` (it never touches yours).
2. Skips the item as already landed if its commit is already on `main`.
3. `tools/merge_regen.py <commit>`: merges, regenerates the generated artifacts on the merged tree,
   runs the full generated-artifact guard once, and commits `Land <branch> (<who>)`. That commit is
   the record of who landed what.
4. Fast-forwards `main` to it. If `main` moved meanwhile (a human merged by hand), it starts the item
   again from step 1.
5. On a red guard it first re-runs each failure on plain `main` ("red on main already", below). If
   every one fails there the same way, the round is no worse than `main`: it lands, `status` names
   the red, and `events.jsonl` records a `main-red` event. Otherwise it asks the fixer (below), and
   if the fixer declines it bounces the item: the reason and the log path go in `status`, and
   `main` is untouched. Fix the branch, commit, and enqueue again. A bounce is also posted to the
   mailbox of the routine that made the branch (the run that enqueued it, or the routine whose
   `branches:` pattern names it), which its next run reads in `mail inbox` (routines/MAILBOX.md).

The fixer: at a red round, the agent chosen for `lander.fixer` (`claude -p`, `codex exec`, `pi` or
Field AI4; see tools/llms.py) runs in the lander's worktree on the exact tree that failed,
once per item, for up to FIELD_LAND_FIXER_MIN (15) minutes. It decides whether the failure is a
small mechanical slip one branch made (a missed count, a citation to something that moved, a
misplaced KDoc). If so it edits; the lander checks the edit (at most 6 files and 60 lines, no
deletions, no edits to the accepted-red registers, the guards, the hooks, the build or this script,
no disabled tests), commits it on the culprit's tip as `fixup/<branch>` without moving the branch
itself, and runs the whole round again with the full guard. If not, its diagnosis goes into the
bounce. Every attempt is in `field-land-queue/fixer.jsonl`. FIELD_LAND_FIXER=off turns it off.

`doc` is a queue barrier: preceding landings finish before it builds `public/field4/` in the
checkout holding `main`; later landings wait until the build finishes. It reuses committed captures
and reports its own failure without undoing a landing. It refuses to build while that checkout has
uncommitted changes under src/ or public/docs, because the site would mix them with pages generated
from HEAD. Docs builds back to back coalesce: `doc` joins one already waiting at the tail of the
queue (printing its id), and the lander answers consecutive docs items with a single build. A docs item
queued while a build was running is answered by that build if it succeeds and main has not moved. The
running lander must be restarted after
changes to this script are landed, because Python does not reload it while running.

The queue is plain JSON files in the clone's common git dir (`field-land-queue/`), so every worktree
of the clone sees the same queue. The commit is pinned at enqueue time: later commits on the branch
are not landed until it is enqueued again.
"""

from __future__ import annotations

import argparse
import contextlib
import dataclasses
import datetime as dt
import fcntl
import io
import json
import os
import re
import shutil
import signal
import subprocess
import sys
import tempfile
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import field_agent  # noqa: E402  (which agent to ask: tools/llms.py's lander.fixer and lander.ask)

PENDING, LANDED, BOUNCED = "pending", "landed", "bounced"
DOC = "doc"
POLL_SECONDS = 15
# The lander's worktree sits on this branch rather than a detached HEAD, because a clean, merged,
# detached worktree is exactly what tools/reap_merged_worktrees.py removes; it protects this name.
LANDER_BRANCH = "land/lander"
MAX_MAIN_RACES = 3
# merge_regen's exit when the only failures were machine state (a capture timing out, the watchdog,
# a port another checkout took, a full disk) in documents no branch in the batch changes. The batch
# goes again as it is, without bisecting or the fixer; the MAX_MACHINE_RETRIES-th time it bounces,
# so a page that is slow on this machine cannot hold the queue forever.
MACHINE_STATE_EXIT = 75
MAX_MACHINE_RETRIES = 2
# A landing no longer recaptures the publications that only a change to the capture code made stale
# (merge_regen's `sync --defer-digest-only`): they keep their previous capture, recorded under
# `deferred` in the catalog. While the queue is empty the lander recaptures them, CATCH_UP_PAGES at a
# time, each chunk its own commit on main, so a landing that arrives waits for one chunk, not for all
# of them. On 2026-11-16/17 each viewer change held its landing for 60-90 minutes of recapture.
CATCH_UP_PAGES = int(os.environ.get("FIELD_LAND_CATCH_UP_PAGES", "12"))
CATCHUP_FILE = "catchup.json"
CATALOG = "public/docs/assets/web_publications/catalog.json"


def _git(cwd: Path, *args: str, check: bool = True) -> str:
    return subprocess.run(["git", *args], cwd=cwd, check=check, stdout=subprocess.PIPE, text=True).stdout.strip()


def _ok(cwd: Path, *args: str) -> bool:
    return subprocess.run(["git", *args], cwd=cwd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL).returncode == 0


def _common_dir(cwd: Path) -> Path:
    return Path(_git(cwd, "rev-parse", "--path-format=absolute", "--git-common-dir"))


_PRIMARY: dict[str, Path] = {}


def _primary(cwd: Path) -> Path:
    # The first `worktree` line of the porcelain listing is the main working tree. It never moves,
    # so it is asked once per process (`status --watch` asked three times a frame).
    key = str(cwd.resolve())
    if key not in _PRIMARY:
        _PRIMARY[key] = Path(_git(cwd, "worktree", "list", "--porcelain").splitlines()[0].split(" ", 1)[1])
    return _PRIMARY[key]


def _queue_dir(cwd: Path) -> Path:
    queue = _common_dir(cwd) / "field-land-queue"
    for state in (PENDING, LANDED, BOUNCED):
        (queue / state).mkdir(parents=True, exist_ok=True)
    (queue / "logs").mkdir(exist_ok=True)
    return queue


def _now() -> str:
    return dt.datetime.now().astimezone().isoformat(timespec="seconds")


# `status` reads queue items through a cache. The queue keeps every item it ever landed or bounced
# (about 1,300 on 2026-12-03) and a frame lists them seven times: re-reading 9,000 files a frame held
# half a core under `status --watch`. A state's listing is reused while its directory's mtime is
# unchanged (an item is written by unlinking and creating its file, which changes it), and each file's
# parse while its (inode, mtime, size) is. Only `status` turns it on, and it hands out copies: the
# lander edits the items it reads before writing them back, and must always read what is on disk.
_CACHE_ITEMS = False
_ITEM_CACHE: dict[str, tuple[tuple[int, int, int], dict]] = {}
_LISTING_CACHE: dict[str, tuple[tuple[int, int], list[dict]]] = {}


def _items(queue: Path, state: str) -> list[dict]:
    if not _CACHE_ITEMS:
        return _read_items(queue, state)
    folder = queue / state
    try:
        stat = folder.stat()
    except OSError:
        return []
    stamp = (stat.st_ino, stat.st_mtime_ns)
    cached = _LISTING_CACHE.get(str(folder))
    if cached is None or cached[0] != stamp:
        cached = (stamp, _read_items(queue, state))
        _LISTING_CACHE[str(folder)] = cached
    return [dict(item) for item in cached[1]]


def _read_items(queue: Path, state: str) -> list[dict]:
    items = []
    try:
        entries = list(os.scandir(queue / state))
    except OSError:
        entries = []
    for entry in entries:
        if not entry.name.endswith(".json"):
            continue
        try:
            if not _CACHE_ITEMS:
                items.append(json.loads(Path(entry.path).read_text()))
                continue
            stat = entry.stat()
            stamp = (stat.st_ino, stat.st_mtime_ns, stat.st_size)
            cached = _ITEM_CACHE.get(entry.path)
            if cached is None or cached[0] != stamp:
                cached = (stamp, json.loads(Path(entry.path).read_text()))
                _ITEM_CACHE[entry.path] = cached
            items.append(cached[1])
        except (OSError, json.JSONDecodeError):
            continue
    # Arrival order; items queued before `seq` existed fall back to their id, which is a timestamp.
    return sorted(items, key=lambda item: (item.get("seq", 0), item["id"]))


def _find(queue: Path, item_id: str) -> tuple[str, dict] | None:
    for state in (PENDING, LANDED, BOUNCED):
        path = queue / state / f"{item_id}.json"
        if path.exists():
            return state, json.loads(path.read_text())
    return None


def _move(queue: Path, item: dict, to_state: str) -> None:
    for state in (PENDING, LANDED, BOUNCED):
        (queue / state / f"{item['id']}.json").unlink(missing_ok=True)
    (queue / to_state / f"{item['id']}.json").write_text(json.dumps(item, indent=2) + "\n")


def _is_doc(item: dict) -> bool:
    return item.get("kind") == DOC


# ---------------------------------------------------------------------------- enqueue / status / wait


def _routine_refusal(here: Path) -> str | None:
    """Why a routine's run may not enqueue, or None. A run carries FIELD_ROUTINE_NAME
    (tools/routines.py), and a routine whose ROUTINE.md on main says `lands: no` leaves its
    branches for Marc's review: self-improve and consolidate are speculative and usually get
    another round first. On 2026-12-03 resumed runs told to "land" enqueued five unreviewed
    branches. Main's copy decides, so a branch cannot lift the gate on itself."""
    name = os.environ.get("FIELD_ROUTINE_NAME", "").strip()
    if not name or not re.fullmatch(r"[a-z][a-z0-9-]{1,40}", name):
        return None
    text = subprocess.run(["git", "show", f"refs/heads/main:routines/{name}/ROUTINE.md"], cwd=here,
                          stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True).stdout
    head = text.split("\n---\n", 1)[0]
    if re.search(r"(?m)^lands:\s*no\s*$", head):
        return (f"land: refusing: this is a run of the routine {name!r}, whose branches wait for Marc's review "
                f"(lands: no in routines/{name}/ROUTINE.md). Recommend merge / continue / delete in the report; "
                "Marc lands what he chooses.")
    return None


# ---------------------------------------------------------------------------- telling a routine


def _routines_on_main(here: Path) -> list:
    """Main's copies of the routines, as tools/routines.py reads them: a branch cannot point its own
    bounces somewhere else."""
    import routines  # noqa: PLC0415

    listed = subprocess.run(["git", "ls-tree", "--name-only", "refs/heads/main", "routines/"], cwd=here,
                            stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True).stdout.split()
    found = []
    for folder in listed:
        name = folder.rsplit("/", 1)[-1]
        text = subprocess.run(["git", "show", f"refs/heads/main:routines/{name}/ROUTINE.md"], cwd=here,
                              stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True).stdout
        if text:
            found.append(routines.parse_routine_text(name, here / "routines" / name, text))
    return found


def _owning_routine(here: Path, branch: str, started_by: str = "") -> str | None:
    """The routine whose agent made *branch*: the run that enqueued it (FIELD_ROUTINE_NAME), else the
    routine whose `branches:` pattern on main matches it. A `lands: no` routine's branch is enqueued
    by whoever reviewed it, so only the name says whose it was."""
    import routines  # noqa: PLC0415

    on_main = _routines_on_main(here)
    if started_by and started_by in {r.name for r in on_main}:
        return started_by
    return routines.branch_owner(branch, on_main)


def _bounce_message(item: dict) -> tuple[str, str]:
    subject = _subject(item)
    lines = [f"The lander bounced `{item['branch']}` at {item.get('finished') or _now()}.", "",
             f"- commit: {item['sha'][:12]}" + (f" “{subject}”" if subject else ""),
             f"- enqueued by: {item.get('by', '?')} at {item.get('enqueued', '?')}",
             f"- queue item: {item['id']} (`uv run python tools/land.py status {item['id']}`)"]
    if item.get("log"):
        lines.append(f"- log: {item['log']}")
        failures = Path(item["log"]).with_suffix(".failures.txt")
        if failures.exists():
            lines.append(f"- failures: {failures}")
    lines += ["", "Why:", "", "    " + " ".join(str(item.get("reason", "?")).split())]
    text, what = "", ""
    with contextlib.suppress(OSError):
        failures = Path(item["log"]).with_suffix(".failures.txt") if item.get("log") else None
        if failures and failures.exists():
            text, what = failures.read_text(errors="replace"), "The failures, as the guard reported them:"
        elif failures:
            attempt = _log_lines(item)
            text, what = "\n".join(_failed_task_excerpts(attempt, len(attempt))).strip(), "From the log:"
    if text:
        lines += ["", what, "", "```text", text[:4000].rstrip()
                  + ("\n[… cut; the whole file is named above]" if len(text) > 4000 else ""), "```"]
    lines += ["", f"If `{item['branch']}` is still this routine's to fix, fix it on that branch, commit, and enqueue "
              "it again; a routine whose branches wait for Marc's review (`lands: no`) fixes it and says so in its "
              "report instead. If a later commit already fixed it, or Marc dropped the branch, say so and leave it."]
    return f"Bounced: {item['branch']}"[:200], "\n".join(lines) + "\n"


def _tell_routine(queue: Path, item: dict) -> None:
    """Post the bounce to the mailbox of the routine that made the branch, so its next run reads it
    in `mail inbox` (routines/MAILBOX.md). Never stops the bounce itself. FIELD_LAND_ROUTINE_MAIL=off
    turns it off; a path there is the mailboxes' root instead of ~/.afield/routines (the tests)."""
    setting = os.environ.get("FIELD_LAND_ROUTINE_MAIL", "").strip()
    if setting == "off" or _is_doc(item) or item.get("told") or not item.get("branch"):
        return
    try:
        import routines  # noqa: PLC0415

        name = item.get("routine") or _owning_routine(queue.parent, item["branch"])
        if not name:
            return
        if setting:
            routines.RUN_LOGS = Path(setting)
        subject, body = _bounce_message(item)
        posted = routines.post(name, "lander", subject, body)
        item["told"] = {"routine": name, "message": posted["id"]}
    except (Exception, SystemExit) as error:  # noqa: BLE001  (routines.py refuses with SystemExit)
        item["told_error"] = f"{type(error).__name__}: {error}"[:300]


def _bounce(queue: Path, item: dict) -> None:
    """A branch's item to bounced, telling the routine that made it. Retracts and docs builds are not
    bounces of anyone's work and go straight through `_move`."""
    _tell_routine(queue, item)
    _move(queue, item, BOUNCED)


def cmd_enqueue(args: argparse.Namespace) -> int:
    here = Path.cwd()
    branch = args.branch or _git(here, "branch", "--show-current")
    if not branch:
        print("land: not on a branch; name the branch to land", file=sys.stderr)
        return 2
    if branch == "main":
        print("land: refusing to enqueue main itself; commit on a topic branch", file=sys.stderr)
        return 2
    if refusal := _routine_refusal(here):
        print(refusal, file=sys.stderr)
        return 2
    if not _ok(here, "rev-parse", "--verify", "--quiet", f"refs/heads/{branch}"):
        print(f"land: no local branch {branch}", file=sys.stderr)
        return 2
    if not args.branch:
        # Only uncommitted work in *this* worktree can be meant for this branch.
        dirty = _git(here, "status", "--porcelain", "--untracked-files=no")
        if dirty:
            print("land: this worktree has uncommitted changes, which would not land:", file=sys.stderr)
            print(dirty, file=sys.stderr)
            print("Commit them (or pass the branch name explicitly to land only what is committed).", file=sys.stderr)
            return 2
    sha = _git(here, "rev-parse", f"refs/heads/{branch}")
    queue = _queue_dir(here)
    if _ok(here, "merge-base", "--is-ancestor", sha, "refs/heads/main"):
        print(f"land: {branch} ({sha[:9]}) is already on main; nothing to land")
        return 0
    try:
        # Warn, not refuse: a clean duplicate lands harmlessly, and precheck is where it is refused.
        from land_precheck import describe_duplicates, duplicate_patches  # noqa: PLC0415

        duplicates = duplicate_patches(here, "refs/heads/main", sha)
    except (ImportError, subprocess.CalledProcessError):
        duplicates = []
    if duplicates:
        print(f"land: warning: {len(duplicates)} commit(s) on {branch} repeat a patch main already has:\n  "
              + describe_duplicates(duplicates, "main"), file=sys.stderr)
    replaced: dict | None = None
    for item in _items(queue, PENDING):
        # An item the lander has started stays: removing its file mid-landing hid it from status
        # while it landed anyway. The new commit queues behind it instead.
        if item.get("branch") == branch and not item.get("started"):
            # A re-enqueue replaces the older request: the newest commit is the one meant. It keeps
            # the older one's place in line, and says whose it was, since two agents can enqueue
            # the same branch and one would otherwise silently undo the other.
            (queue / PENDING / f"{item['id']}.json").unlink(missing_ok=True)
            replaced = item
            print(f"land: replacing queued {item['id']} ({item['sha'][:9]}, enqueued by {item['by']}), keeping its place")
    stamp = dt.datetime.now().strftime("%Y%m%d-%H%M%S")
    replaced_seq = replaced.get("seq") if replaced else None
    item = {
        "id": f"{stamp}-{re.sub(r'[^A-Za-z0-9._-]+', '-', branch)}",
        "branch": branch,
        "sha": sha,
        "by": args.by or os.environ.get("FIELD_LAND_BY") or f"{_git(here, 'config', 'user.name', check=False) or 'unknown'} @ {here.name}",
        "note": args.note or "",
        # Push main to origin once this lands (and only if it lands).
        "push": bool(getattr(args, "push", False)),
        "enqueued": _now(),
        # Queue order. Ids only resolve to the second, so sorting by them put two branches enqueued in
        # the same second in alphabetical order instead of the order they arrived.
        "seq": replaced_seq or time.time_ns(),
    }
    try:
        if routine := _owning_routine(here, branch, os.environ.get("FIELD_ROUTINE_NAME", "").strip()):
            # Whose mailbox hears about it if it bounces (_tell_routine).
            item["routine"] = routine
    except (ImportError, OSError, subprocess.SubprocessError):
        pass
    # Ids are per second; a second enqueue of the same branch within it must not overwrite the first.
    base, n = item["id"], 1
    while _find(queue, item["id"]):
        n += 1
        item["id"] = f"{base}-{n}"
    _move(queue, item, PENDING)
    ahead = len(_items(queue, PENDING)) - 1
    print(f"land: queued {item['id']} ({sha[:9]}), {ahead} ahead of it.")
    print("You are done: the lander merges, regenerates, checks and fast-forwards main.")
    print(f"Progress: uv run python tools/land.py status {item['id']}")
    print("If you need the outcome, wait for it with one command; it prints a line when the item moves up the")
    print("queue or the landing changes step, and exits 0 when landed, 1 when bounced, 3 at --timeout:")
    print(f"  uv run python tools/land.py wait {item['id']} --timeout 540")
    print("Its output is the progress: do not poll `status` or tail a log beside it. Exit 3 means run it again.")
    print("Coming back to this branch later: uv run python tools/land.py mine")
    return 0


def cmd_doc(args: argparse.Namespace) -> int:
    """Queue one HTML build in the checkout whose `main` Field normally serves."""
    here = Path.cwd()
    primary = _primary(here)
    holder = _main_holder(primary)
    if holder is None:
        print("land: doc needs a checkout with main checked out", file=sys.stderr)
        return 2
    queue = _queue_dir(here)
    by = os.environ.get("FIELD_LAND_BY") or f"{_git(here, 'config', 'user.name', check=False) or 'unknown'} @ {here.name}"
    # A docs build already waiting at the tail of the queue will build exactly what this one would:
    # nothing can land between them. Join it rather than queue a second identical build.
    pending = _items(queue, PENDING)
    if (pending and _is_doc(pending[-1]) and not pending[-1].get("started")
            and pending[-1]["checkout"] == str(holder.resolve())):
        # Not rewritten: the lander may be moving it right now, and a stale write would resurrect it.
        item = pending[-1]
        print(f"land: docs build {item['id']} for {holder} is already queued with nothing after it; joined it "
              f"({len(pending) - 1} ahead of it).")
        print(f"Progress: uv run python tools/land.py status {item['id']}")
        print(f"Outcome: uv run python tools/land.py wait {item['id']}")
        return 0
    stamp = dt.datetime.now().strftime("%Y%m%d-%H%M%S")
    item = {
        "id": f"{stamp}-doc",
        "kind": DOC,
        "checkout": str(holder.resolve()),
        "by": by,
        "enqueued": _now(),
        "seq": time.time_ns(),
    }
    base, n = item["id"], 1
    while _find(queue, item["id"]):
        n += 1
        item["id"] = f"{base}-{n}"
    _move(queue, item, PENDING)
    print(f"land: queued docs build {item['id']} for {holder}; {len(_items(queue, PENDING)) - 1} ahead of it.")
    if dirty := _dirty_doc_inputs(holder):
        print(f"land: warning: it will be refused unless this changes by its turn: {_dirty_doc_reason(holder, dirty)}", file=sys.stderr)
    print(f"Progress: uv run python tools/land.py status {item['id']}")
    print(f"Outcome: uv run python tools/land.py wait {item['id']}")
    return 0


_SUBJECTS: dict[str, str] = {}


def _subject(item: dict) -> str:
    """The first line of the branch tip's commit message: a branch name like
    claude/distracted-mccarthy-deeb34 says nothing about what is landing."""
    if _is_doc(item):
        return "Build the local documentation site"
    sha = item.get("fixup", {}).get("from", item["sha"])  # the branch's own subject, not the fixup's
    if sha not in _SUBJECTS:
        result = subprocess.run(["git", "log", "-1", "--format=%s", sha], stdout=subprocess.PIPE,
                                stderr=subprocess.DEVNULL, text=True)
        _SUBJECTS[sha] = result.stdout.strip()
    return _SUBJECTS[sha]


def _when(iso: str | None) -> dt.datetime | None:
    try:
        return dt.datetime.fromisoformat(iso) if iso else None
    except ValueError:
        return None


def _span(seconds: float) -> str:
    seconds = int(max(seconds, 0))
    if seconds < 60:
        return f"{seconds}s"
    if seconds < 3600:
        return f"{seconds // 60}m{seconds % 60:02d}s"
    return f"{seconds // 3600}h{(seconds % 3600) // 60:02d}m"


def _since(iso: str | None) -> float:
    start = _when(iso)
    return (dt.datetime.now().astimezone() - start).total_seconds() if start else 0.0


def _took(item: dict) -> float | None:
    start, end = _when(item.get("started")), _when(item.get("finished"))
    return (end - start).total_seconds() if start and end else None


_ATTEMPT_HEADER = re.compile(r"=== \d{4}-\d\d-\d\dT")


def _log_lines(item: dict) -> list[str]:
    try:
        text = Path(item["log"]).read_text(errors="replace").splitlines()
    except (KeyError, OSError):
        return []
    # Only the latest attempt: a landing that restarted after main moved begins again at the dated
    # "=== <ISO time> <batch>" header. Only that header: tools/run_python_tests.py prints
    # "=== tools.test_x" before each suite, which once made every Gradle line look like an
    # earlier attempt, so `status` said "(no Gradle)" for a landing whose guard build ran.
    starts = [i for i, line in enumerate(text) if _ATTEMPT_HEADER.match(line)]
    return [line for line in text[starts[-1] if starts else 0 :] if line.strip()]


# _ran_gradle per log, keyed by the log's (mtime, size). `_typical` asks about the last 20 landings
# three times a frame, and each of their logs runs to ~140,000 lines: uncached, one `status` frame
# cost 2-4 s of CPU, so `status --watch` (a frame every 2 s) held a core on 2026-11-10.
_RAN_GRADLE: dict[str, tuple[tuple[float, int], bool]] = {}


def _ran_gradle(item: dict) -> bool:
    if _is_doc(item):
        return False
    try:
        stat = Path(item["log"]).stat()
    except (KeyError, OSError):
        return False
    key, stamp = item["log"], (stat.st_mtime, stat.st_size)
    cached = _RAN_GRADLE.get(key)
    if cached is None or cached[0] != stamp:
        cached = (stamp, any(line.startswith("> Task :") for line in _log_lines(item)))
        _RAN_GRADLE[key] = cached
    return cached[1]


def _phase(item: dict) -> tuple[str, str]:
    """(what the landing is doing, the last thing it printed), read from its log."""
    lines = _log_lines(item)
    if _is_doc(item):
        return "building local docs", (lines[-1][:400] if lines else "")
    if not lines:
        return "starting", ""
    # The fixer prints nothing while it works (its reply goes to the log at the end), so the line
    # announcing it is the newest one until it answers.
    asked = [n for n, line in enumerate(lines) if line.startswith("land: ") and "asking the fixer" in line]
    if asked and not any(line.startswith("land: fixer: ") for line in lines[asked[-1]:]):
        return "red; " + lines[asked[-1]].split("red; ", 1)[-1], lines[asked[-1]][:400]
    steps = [line for line in lines if line.startswith("merge_regen:")]
    tasks = [line[len("> Task "):].split()[0] for line in lines if line.startswith("> Task :")]
    step = steps[-1][len("merge_regen: "):] if steps else "merging onto main"
    if tasks and not lines[-1].startswith("merge_regen:"):
        step += f"; Gradle at {tasks[-1]}"
        # citationGates names each guard class as it goes (build.gradle.kts adds a test listener).
        done = [line for line in lines if line.startswith("citationGates: [")]
        running = [line for line in lines if line.startswith("citationGates: running ")]
        if tasks[-1] == ":citationGates" and (done or running):
            count = done[-1].split("]")[0][len("citationGates: ["):] if done else "0/?"
            current = running[-1][len("citationGates: running "):] if running else ""
            finished_current = done and current and f"] {current} " in done[-1]
            step += f" {count}" + (f", running {current}" if current and not finished_current else "")
    return step, lines[-1][:400]


def _typical(queue: Path, gradle: bool) -> float | None:
    """Median duration of recent landings of the same kind (with or without a Gradle guard)."""
    took = [t for item in _items(queue, LANDED)[-20:] if not _is_doc(item) and _ran_gradle(item) == gradle and (t := _took(item)) is not None]
    return sorted(took)[len(took) // 2] if took else None


def _superseded_by(queue: Path, item: dict) -> dict | None:
    """A later landing of the same branch, which makes this bounce history rather than news."""
    # Doc builds (`land.py doc`) are queue items with no branch; they never supersede anything.
    if _is_doc(item) or not item.get("branch"):
        return None
    # A later attempt: enqueued later (seq is nanoseconds; finished times are per-second, so a fix
    # landing in the bounce's own second was missed), falling back to time for items without seq.
    def later_than(other: dict) -> bool:
        if other.get("seq") and item.get("seq"):
            return other["seq"] > item["seq"]
        return other.get("finished", "") > item.get("finished", "")
    later = [other for other in _items(queue, LANDED)
             if other.get("branch") == item["branch"] and other["id"] != item["id"] and later_than(other)]
    return later[0] if later else None


def _content_on_main(item: dict) -> bool:
    """The bounced commit's changes are already on `main`: merging it now would change nothing.
    True when it was merged into a branch that landed, and also when its changes were copied onto
    one with new SHAs (cherry-picked, or a subset of a bigger branch). Such a bounce needs nobody."""
    sha = item.get("sha")
    if not sha:
        return False
    repo = _primary(Path.cwd())
    if _ok(repo, "merge-base", "--is-ancestor", sha, "refs/heads/main"):
        return True
    if not _ok(repo, "cat-file", "-e", f"{sha}^{{commit}}"):
        return False
    merged = subprocess.run(["git", "merge-tree", "--write-tree", "refs/heads/main", sha], cwd=repo,
                            stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
    return merged.returncode == 0 and merged.stdout.split("\n", 1)[0] == _git(repo, "rev-parse", "refs/heads/main^{tree}")


def _branch_gone(item: dict) -> bool:
    """Its branch has been deleted, so nobody is going to fix and re-enqueue it: abandoned on purpose."""
    branch = item.get("branch")
    return bool(branch) and not _ok(_primary(Path.cwd()), "show-ref", "--verify", "--quiet", f"refs/heads/{branch}")


# _settled answers by item id for SETTLED_TTL seconds: each answer costs up to four git commands,
# and `status --watch` asked again for every old bounce every two seconds.
SETTLED_TTL = 30.0
_SETTLED: dict[str, tuple[float, str | None]] = {}


def _settled(item: dict) -> str | None:
    """Why a bounce with no later landing of its own branch still needs nobody, or None if it does."""
    key = str(item.get("id", ""))
    cached = _SETTLED.get(key)
    if key and cached and time.monotonic() - cached[0] < SETTLED_TTL and not item.get("retracted"):
        return cached[1]
    answer = _settled_now(item)
    if key:
        _SETTLED[key] = (time.monotonic(), answer)
    return answer


def _settled_now(item: dict) -> str | None:
    if item.get("retracted"):
        return f"retracted by {item['retracted'].get('by', '?')}"
    if _content_on_main(item):
        return "its changes reached main another way"
    if _branch_gone(item):
        return "its branch was deleted"
    return None


def _describe(state: str, item: dict, queue: Path | None = None) -> str:
    if _is_doc(item):
        head = f"{item['id']}  docs for {item['checkout']}  by {item['by']}"
        lines = [f"{'building' if state == PENDING and item.get('started') else 'queued' if state == PENDING else 'built' if state == LANDED else 'failed':8} {head}"]
        if state == PENDING and item.get("started"):
            lines.append(f"         building for {_span(_since(item['started']))}; log: {item.get('log', '')}")
        elif state == LANDED:
            lines.append(f"         main {item.get('built_from', '')[:9]}, {_span(_since(item.get('finished')))} ago"
                         + (f"; built by {item['coalesced_into']}" if item.get("coalesced_into") else ""))
        elif state == BOUNCED:
            lines.append(f"         {_span(_since(item.get('finished')))} ago: {item.get('reason', '?')}")
            lines.append(f"         log: {item.get('log', '')}")
        return "\n".join(lines)
    head = f"{item['id']}  {item['sha'][:9]}  by {item['by']}"
    lines = [f"{state:8} {head}"]
    if _subject(item):
        lines.append(f"         \u201c{_subject(item)}\u201d")
    if item.get("note"):
        lines.append(f"         note: {item['note']}")
    if state == PENDING and item.get("fixup"):
        lines.append(f"         lander fixup {item['fixup']['sha'][:9]} on {item['fixup']['branch']}: {item['fixup'].get('reason', '')}")
    if state == PENDING and item.get("started"):
        waited = (_when(item["started"]) - _when(item["enqueued"])).total_seconds() if _when(item.get("enqueued")) else 0
        running = _since(item["started"])
        step, last = _phase(item)
        lines[0] = f"landing  {head}"
        lines.append(f"         landing for {_span(running)} (waited {_span(waited)} in the queue)")
        lines.append(f"         now: {step}")
        if last:
            lines.append(f"         last log line: {last}")
        if queue is not None:
            gradle = _ran_gradle(item)
            typical = _typical(queue, gradle)
            kind = "with a Gradle guard" if gradle else "without Gradle so far"
            if typical:
                left = typical - running
                lines.append(
                    f"         typical landing {kind}: {_span(typical)}"
                    + (f", so about {_span(left)} to go" if left > 0 else f"; this one is {_span(-left)} over")
                )
        lines.append(f"         log: {item.get('log', '')}")
    elif state == PENDING:
        lines.append(f"         waiting {_span(_since(item.get('enqueued')))}")
        if item.get("blocked"):
            b = item["blocked"]
            lines.append(f"         BLOCKED {_span(_since(b.get('since')))}: uncommitted edits in {b.get('where')} to "
                         + ", ".join(b.get("files", [])) + " (lands as soon as they are committed)")
    elif state == LANDED:
        took = _took(item)
        how = "Gradle guard" if _ran_gradle(item) else "no Gradle"
        lines.append(
            f"         -> main {item.get('landed_as', '')[:9]}, {_span(_since(item.get('finished')))} ago"
            + (f", took {_span(took)} ({how})" if took is not None else "")
            + (f"; {item['reason']}" if item.get("reason") else "")
        )
        if item.get("fixup"):
            f = item["fixup"]
            lines.append(f"         with a lander fixup {f['sha'][:9]} on {f['branch']} ({f.get('reason', '')}); "
                         f"your branch lacks it: git merge {f['branch']}")
        if item.get("pushed_as"):
            lines.append(f"         pushed main {item['pushed_as'][:9]} to origin")
        elif item.get("push_error"):
            lines.append(f"         NOT pushed: {item['push_error']}")
        elif item.get("push"):
            lines.append("         push requested")
        if item.get("main_red"):
            lines.append(f"         landed over a red main (not this branch's): {item['main_red'][:220]}")
    elif state == BOUNCED:
        fixed = _superseded_by(queue, item) if queue is not None else None
        if fixed:
            lines[0] = f"resolved {head}"
            lines.append(f"         bounced {_span(_since(item.get('finished')))} ago, then landed as {fixed['id']} "
                         f"-> main {fixed.get('landed_as', '')[:9]}")
            return "\n".join(lines)
        if why := _settled(item):
            lines[0] = f"resolved {head}"
            lines.append(f"         bounced {_span(_since(item.get('finished')))} ago; {why}")
            return "\n".join(lines)
        lines.append(f"         {_span(_since(item.get('finished')))} ago: {' '.join(str(item.get('reason', '?')).split())}")
        lines.append(f"         log: {item.get('log', '')}")
        if item.get("told"):
            lines.append(f"         told {item['told']['routine']}'s mailbox ({item['told']['message']})")
    return "\n".join(lines)


def _lander_running(queue: Path) -> bool:
    # Ask the lock itself: a PID file outlives a killed lander, the kernel's flock does not.
    path = queue / "lander.lock"
    if not path.exists():
        return False
    with path.open("a") as probe:
        try:
            fcntl.flock(probe, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            return True
        fcntl.flock(probe, fcntl.LOCK_UN)
        return False


def _lander_line(queue: Path) -> str:
    if not _lander_running(queue):
        return "lander: NOT RUNNING, so nothing lands. Start it: uv run python tools/land.py run"
    try:
        info = json.loads((queue / "lander.json").read_text())
    except (OSError, json.JSONDecodeError):
        return "lander: running"
    mode = "one-off --once run, exits when the queue is empty" if info.get("once") else f"via {info.get('via', '?')}"
    return f"lander: running, pid {info.get('pid')}, up {_span(_since(info.get('started')))} ({mode}), worktree {info.get('worktree')}"


# ---------------------------------------------------------------------------- huh?


def _huh_context(queue: Path) -> str:
    """Everything a person would look at when the queue seems stuck, as one plain-text bundle."""
    here = Path.cwd()
    primary = _primary(here)
    out: list[str] = []

    def section(title: str, body: str) -> None:
        out.append(f"===== {title} =====\n{body.rstrip()}\n")

    def run(*cmd: str, cwd: Path = primary) -> str:
        try:
            r = subprocess.run(cmd, cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=20)
            return r.stdout
        except (OSError, subprocess.TimeoutExpired) as e:
            return f"({' '.join(cmd)} failed: {e})"

    buf = io.StringIO()
    with contextlib.redirect_stdout(buf):
        cmd_status(argparse.Namespace(id=None, recent=8, plain=True, watch=False))
    section("land.py status --plain", buf.getvalue())
    try:
        section("lander.json", (queue / "lander.json").read_text())
    except OSError:
        section("lander.json", "(missing)")
    active = [i for i in _items(queue, PENDING) if i.get("started")]
    if active and active[0].get("log"):
        try:
            lines = Path(active[0]["log"]).read_text(errors="replace").splitlines()
            section(f"tail of the current round's log ({len(lines)} lines total)", "\n".join(lines[-150:]))
            log_age = time.time() - Path(active[0]["log"]).stat().st_mtime
            section("current log last written", f"{int(log_age)} s ago")
        except OSError:
            pass
    for item in _items(queue, BOUNCED)[-3:]:
        if item.get("log"):
            failures = Path(item["log"]).with_suffix(".failures.txt")
            if failures.exists():
                section(f"failures of bounced {item['id']}", failures.read_text()[:3000])
    section("load", run("uptime"))
    section("lander, gradle and kotlin processes",
            "\n".join(l for l in run("ps", "-eo", "pid,ppid,etime,pcpu,rss,command").splitlines()
                      if any(k in l for k in ("land.py", "merge_regen", "GradleDaemon", "GradleWrapperMain", "KotlinCompileDaemon", "gradlew")))[:6000])
    holder = _main_holder(primary)
    if holder:
        section(f"uncommitted files in main's checkout ({holder})", run("git", "status", "--porcelain", cwd=holder)[:3000])
    section("main", run("git", "log", "-5", "--format=%h %cr %s", "refs/heads/main"))
    section("verification locks", run("sh", "-c", "ls -la .field-backdoor/verification.lock* 2>/dev/null; "
                                       f"ls -la {_lander_worktree_path(primary)}/.field-backdoor/verification.lock* 2>/dev/null"))
    return "\n".join(out)


def _lander_worktree_path(primary: Path) -> Path:
    try:
        return Path(json.loads((_queue_dir(primary) / "lander.json").read_text())["worktree"])
    except (OSError, KeyError, json.JSONDecodeError):
        return primary.parent / f"{primary.name}-worktrees" / "lander"


HUH_PROMPT = """You are looking at Field4's landing queue (tools/land.py): agents enqueue branches, and one lander
merges them in batches, regenerates generated files, runs one guard (Gradle), and fast-forwards main.
The person asking pressed "huh?" because something looks wrong or slow. From the context below:
1. Say in one or two sentences what the queue is doing right now.
2. Say whether it is stuck or merely slow, and the evidence (log age, CPU of the Gradle processes,
   load, a lock, a blocked item, a dead lander).
3. Give the one or two concrete things to do next, as commands where possible. Do not suggest
   merging into main by hand: only the lander may move main.
Be brief and specific. Plain text, no markdown headers.

"""


def _ask_huh(queue: Path) -> str:
    return _ask_agent(HUH_PROMPT, _huh_context(queue), timeout=240)


def _ask_agent(prompt: str, context: str, timeout: int = 300) -> str:
    """Ask the agent chosen for `lander.ask` (tools/llms.py) about [context], read-only."""
    who = field_agent.resolved("lander.ask")
    agent = field_agent.describe(use="lander.ask")
    argv = field_agent.llms.headless_argv(who)
    if argv is None:
        return f"`{who.cli}` is not installed, so there is nothing to ask. The context it would have read:\n\n" + context
    try:
        # stdout is the answer; codex narrates its progress on stderr, kept only for when there is no answer.
        result = subprocess.run(argv, input=prompt + context, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                                text=True, timeout=timeout)
        return result.stdout.strip() or result.stderr.strip()[-2000:] or f"({agent} returned nothing)"
    except subprocess.TimeoutExpired:
        return f"{agent} took more than {timeout // 60} minutes; giving up."


# ---------------------------------------------------------------------------- bouncy?


def _stranded_bounces(queue: Path, hours: float) -> list[dict]:
    """Bounces in the last [hours] that nothing has followed up: no later landing of the branch and
    no attempt of it still queued. The ones somebody has to act on."""
    cutoff = time.time() - hours * 3600
    queued = {i.get("branch") for i in _items(queue, PENDING)}
    out = []
    for item in _items(queue, BOUNCED):
        when = _when(item.get("finished"))
        if _is_doc(item) or not when or when.timestamp() < cutoff:
            continue
        if _superseded_by(queue, item) or item.get("branch") in queued:
            continue
        # Landed some other way, or its branch was deleted: not stranded.
        if _settled(item):
            continue
        out.append(item)
    # One per branch: the newest attempt is the one that matters.
    newest: dict[str, dict] = {}
    for item in out:
        newest[item["branch"]] = item
    return list(newest.values())


def _bouncy_context(queue: Path, items: list[dict]) -> str:
    primary = _primary(Path.cwd())
    worktrees = {}
    current = None
    for line in _git(primary, "worktree", "list", "--porcelain").splitlines():
        if line.startswith("worktree "):
            current = line.split(" ", 1)[1]
        elif line.startswith("branch refs/heads/"):
            worktrees[line[len("branch refs/heads/"):]] = current
    out = []
    for item in items:
        branch = item["branch"]
        tip = _git(primary, "rev-parse", "-q", "--verify", f"refs/heads/{branch}", check=False)
        moved = ""
        if tip and tip != item["sha"]:
            moved = _git(primary, "log", "--format=%h %cr %s", f"{item['sha']}..{tip}", check=False) or "(rewritten)"
        on_main = _ok(primary, "merge-base", "--is-ancestor", item["sha"], "refs/heads/main")
        out.append(f"===== bounce {item['id']} =====")
        out.append(f"branch: {branch}\nbounced commit: {item['sha']}  \u201c{_subject(item)}\u201d")
        out.append(f"enqueued by: {item.get('by')}\nbounced: {item.get('finished')} ({_span(_since(item.get('finished')))} ago)")
        out.append(f"history: {item.get('history', [])}")
        out.append(f"reason: {' '.join(str(item.get('reason', '?')).split())}")
        out.append(f"branch tip now: {tip or '(branch deleted)'}; worktree: {worktrees.get(branch, '(none)')}")
        out.append(f"bounced commit already on main: {on_main}")
        out.append("commits on the branch since the bounce (fixed but never re-enqueued?):\n" + (moved or "(none)"))
        log = Path(item.get("log", ""))
        failures = log.with_suffix(".failures.txt") if item.get("log") else None
        if failures and failures.exists():
            out.append("failure messages:\n" + failures.read_text()[:4000])
        if log.is_file():
            lines = log.read_text(errors="replace").splitlines()
            out.append("log tail:\n" + "\n".join(lines[-60:]))
        out.append("")
    return "\n".join(out)


BOUNCY_PROMPT = """You are looking at Field4's landing queue (tools/land.py). Agents enqueue branches; a lander merges
them onto main, regenerates generated files, runs a guard, and bounces a branch that fails, with a
reason. The bounces below happened recently and nothing followed them up: the branch has not landed
since and is not queued again. For EACH bounce, briefly:
1. Whose fault: the branch's own change, or the lander/tooling/environment (a false alarm, a killed
   build, a dirty checkout, a hang)? Give the evidence.
2. What has happened since: fixed on the branch but never re-enqueued, untouched, or already on main.
3. What to do: if it was not the branch's fault, or it is already fixed, the exact
   `uv run python tools/land.py enqueue <branch>` to run. Otherwise the concrete fix.
4. A short message (3-5 sentences) Marc can paste to the agent that owns the branch.
Be brief and specific. Plain text, no markdown headers. Never suggest merging into main by hand.

"""


def _ask_bouncy(queue: Path, hours: float) -> str:
    items = _stranded_bounces(queue, hours)
    if not items:
        return f"Nothing bounced in the last {hours:g} h is left stranded: every bounce since then has landed or is queued again."
    head = f"{len(items)} stranded bounce(s) in the last {hours:g} h: " + ", ".join(i["branch"] for i in items) + "\n\n"
    return head + _ask_agent(BOUNCY_PROMPT, _bouncy_context(queue, items))


def cmd_bouncy(args: argparse.Namespace) -> int:
    queue = _queue_dir(Path.cwd())
    items = _stranded_bounces(queue, args.hours)
    if args.context:
        print(_bouncy_context(queue, items) if items else "(no stranded bounces)")
        return 0
    print(_ask_bouncy(queue, args.hours))
    return 1 if items else 0


def cmd_huh(args: argparse.Namespace) -> int:
    queue = _queue_dir(Path.cwd())
    if args.context:
        print(_huh_context(queue))
        return 0
    print(_ask_huh(queue))
    return 0


def _pager(text: str, stdin: int) -> None:
    """A small pager on the alternate screen: j/k or arrows to scroll, space for a page, q back."""
    import textwrap
    cols, rows = shutil.get_terminal_size((100, 24))
    lines = [w for para in text.splitlines() for w in (textwrap.wrap(para, cols - 2) or [""])]
    top = 0
    while True:
        view = lines[top: top + rows - 2]
        sys.stdout.write("\033[H" + "\033[K\n".join(view) + "\033[K\n\033[J")
        sys.stdout.write(_Style().dim(f"huh? \u00b7 {top + 1}-{min(top + rows - 2, len(lines))} of {len(lines)} "
                                      "\u00b7 j/k scroll \u00b7 space page \u00b7 q back"))
        sys.stdout.flush()
        key = os.read(stdin, 3)
        if key in (b"q", b"Q", b"\x1b", b"h"):
            return
        if key in (b"j", b"\x1b[B"):
            top = min(top + 1, max(len(lines) - (rows - 2), 0))
        elif key in (b"k", b"\x1b[A"):
            top = max(top - 1, 0)
        elif key == b" ":
            top = min(top + rows - 3, max(len(lines) - (rows - 2), 0))


# ---------------------------------------------------------------------------- terminal rendering
#
# Only when stdout is a terminal: agents and pipes get the plain text above, which stays stable.
# NO_COLOR (https://no-color.org) turns colour off; FIELD_LAND_PLAIN=1 swaps Nerd Font glyphs for ASCII.


class _Style:
    def __init__(self) -> None:
        self.color = "NO_COLOR" not in os.environ
        nerd = os.environ.get("FIELD_LAND_PLAIN") != "1"
        self.g = {
            "up": "\uf111" if nerd else "*", "down": "\uf05e" if nerd else "x",
            "land": "\uf135" if nerd else ">", "wait": "\uf017" if nerd else "~",
            "ok": "\uf00c" if nerd else "+", "bounce": "\uf00d" if nerd else "!",
            "branch": "\ue0a0" if nerd else "", "user": "\uf007" if nerd else "",
            "gradle": "\ue660" if nerd else "", "note": "\uf249" if nerd else "#",
            "log": "\uf15c" if nerd else "", "main": "\uf126" if nerd else "",
            "push": "\uf062" if nerd else "^", "pull": "\uf063" if nerd else "v",
            "fix": "\uf0ad" if nerd else "%",
        }
        if nerd:
            # Nerd Font icons draw wider than the one cell the terminal gives them; pad so they don't touch the text.
            self.g = {k: v + " " for k, v in self.g.items()}

    def c(self, code: str, text: str) -> str:
        return f"\033[{code}m{text}\033[0m" if self.color else text

    def dim(self, t: str) -> str: return self.c("2", t)
    def bold(self, t: str) -> str: return self.c("1", t)
    def green(self, t: str) -> str: return self.c("32", t)
    def red(self, t: str) -> str: return self.c("31", t)
    def yellow(self, t: str) -> str: return self.c("33", t)
    def cyan(self, t: str) -> str: return self.c("36", t)
    def magenta(self, t: str) -> str: return self.c("35", t)


def _bar(fraction: float, width: int = 24) -> str:
    full = max(0, min(width, round(fraction * width)))
    return "\u2588" * full + "\u2591" * (width - full)


def _loads_section(rule, st, width: int) -> None:
    """The machine's heavy jobs, by name: who holds a load slot, who waits for one, and the large
    JVMs running outside the queue (tools/machine_loads.py)."""
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    import machine_loads  # noqa: PLC0415
    held, waiting = machine_loads.holders(), machine_loads.waiters()
    stray = machine_loads.outside(_primary(Path.cwd()))
    home = str(Path.home()) + "/"
    used, total = sum(len(h.get("slots", [1])) for h in held), machine_loads.slot_count()
    rule(f"loads \u00b7 {used} of {total} slot{'s' if total != 1 else ''} held"
         + (f" \u00b7 {len(waiting)} waiting" if waiting else ""))
    now = time.time()
    running, queued_mark = st.yellow("\u25b6"), st.cyan("\u2026")
    if not held and not waiting:
        print(st.dim("  no slot held"))
    for h in held:
        print(f"  {running} {st.bold(_span(now - h.get('since', now)))}  {machine_loads.name(h)}  {st.dim('pid ' + str(h.get('owner')))}")
    for n, w in enumerate(waiting, 1):
        print(f"  {st.dim(str(n) + '.')} {queued_mark} {st.dim('waiting ' + _span(now - w.get('since', now)))}  {machine_loads.name(w)}")
    if stray:
        print(f"  {st.dim('outside the queue (JVMs over 1 GiB):')}")
        for r in stray[:8]:
            where = r["checkout"].replace(home, "")
            branch = f"{r['branch']} in " if r.get("branch") else ""
            print(f"    {r['gib']:4.1f}G  {r['kind']}  {st.dim(branch + where + '  pid ' + str(r['pid']))}")
    print()


def _pretty_status(queue: Path, recent: int) -> None:
    st = _Style()
    g = st.g
    cols = shutil.get_terminal_size((100, 20)).columns
    width = min(cols, 110)  # rules only; text lines use the whole terminal
    rule = lambda title: print(st.dim("\u2500\u2500 ") + st.bold(title) + " " + st.dim("\u2500" * max(width - len(title) - 4, 0)))

    def clip(text: str, indent: int) -> str:
        """Fit `text` after `indent` columns of the terminal, marking a cut with an ellipsis."""
        room = max(cols - indent - 1, 20)
        return text if len(text) <= room else text[: room - 1] + "\u2026"

    def who(item: dict) -> str:
        if _is_doc(item):
            return f"{st.magenta('docs')}  {st.dim(item['checkout'])}  {st.dim(g['user'] + ' ' + item['by'])}"
        line = f"{st.magenta(g['branch'] + ' ' + item['branch'])}  {st.dim(item['sha'][:9])}  {st.dim(g['user'] + ' ' + item['by'])}"
        subject = _subject(item)
        # The tip's commit subject, on its own line: the branch name rarely says what is landing.
        return line + (f"\n      {clip(subject, 6)}" if subject else "")

    # Lander
    if _lander_running(queue):
        try:
            info = json.loads((queue / "lander.json").read_text())
        except (OSError, json.JSONDecodeError):
            info = {}
        mode = "--once, exits when empty" if info.get("once") else f"via {info.get('via', '?')}"
        print(f"{st.green(g['up'])} {st.bold('lander up')}  "
              + st.dim(f"pid {info.get('pid', '?')} \u00b7 {_span(_since(info.get('started')))} \u00b7 {mode}"))
    else:
        print(f"{st.red(g['down'])} {st.bold(st.red('lander down'))}  nothing lands. "
              + st.cyan("uv run python tools/land.py run"))
    if catch_up := _catch_up_line(queue, _primary(Path.cwd())):
        print(st.dim(catch_up))
    print()

    def fixed_line(item: dict) -> str:
        f = item["fixup"]
        head = f"{g['fix']} fixer {f['sha'][:9]} on {f['branch']}: "
        return st.yellow(head) + clip(f.get("reason", ""), 6 + len(head))

    pending = _items(queue, PENDING)
    active = [i for i in pending if i.get("started")]
    waiting = [i for i in pending if not i.get("started")]

    rule("landing")
    if not active:
        print(st.dim("  idle"))
    # One progress block per batch: its branches share one merge, one regeneration and one guard.
    batches: dict[str, list[dict]] = {}
    for item in active:
        batches.setdefault(item.get("batch", item["id"]), []).append(item)
    for members in batches.values():
        item = members[0]
        running = _since(item["started"])
        step, last = _phase(item)
        gradle = _ran_gradle(item)
        typical = _typical(queue, gradle)
        if len(members) > 1:
            print(f"  {st.dim('batch of ' + str(len(members)) + ', one guard for all:')}")
        for member in members:
            print(f"  {st.yellow(g['land'])} {who(member)}")
            if member.get("note"):
                print(f"    {st.dim(g['note'] + ' ' + clip(member['note'], 6))}")
            if member.get("fixup"):
                print(f"    {fixed_line(member)}")
        if typical:
            frac = running / typical
            tail = f"~{_span(typical - running)} left" if running < typical else st.yellow(f"{_span(running - typical)} over typical")
            print(f"    {st.cyan(_bar(min(frac, 1.0)))}  {st.bold(_span(running))} {st.dim('/ ~' + _span(typical))}  {tail}")
        else:
            print(f"    {st.bold(_span(running))} {st.dim('elapsed, no typical duration yet')}")
        print(f"    {st.dim('step')}  {clip(step, 10)}")
        if last:
            print(f"    {st.dim('last')}  {st.dim(clip(last, 10))}")
        print(f"    {st.dim(g['log'] + ' ' + item.get('log', ''))}")
    print()

    rule(f"queued \u00b7 {len(waiting)}")
    if not waiting:
        print(st.dim("  empty"))
    typical = _typical(queue, True) or _typical(queue, False) or 0.0
    ahead = 0.0
    if active:
        ahead = max((_typical(queue, _ran_gradle(active[0])) or typical) - _since(active[0]["started"]), 0.0)
    for n, item in enumerate(waiting, 1):
        eta = f"  starts ~{_span(ahead)}" if typical else ""
        print(f"  {st.dim(str(n) + '.')} {st.cyan(g['wait'])} {who(item)}  {st.dim('waiting ' + _span(_since(item.get('enqueued'))) + eta)}")
        if item.get("fixup"):
            print(f"     {fixed_line(item)}")
        if item.get("blocked"):
            b = item["blocked"]
            print(f"     {st.yellow(g['bounce'] + ' blocked ' + _span(_since(b.get('since'))))} "
                  + st.yellow("by uncommitted edits in " + str(b.get("where")) + ": " + ", ".join(b.get("files", []))))
        ahead += typical
    print()

    _loads_section(rule, st, width)

    finished = sorted(
        [(LANDED, i) for i in _items(queue, LANDED)] + [(BOUNCED, i) for i in _items(queue, BOUNCED)]
        + [("push", e) for e in _events(queue, "push")],
        key=lambda pair: pair[1].get("finished", ""),
    )[-recent:]
    rule("recent")
    if not finished:
        print(st.dim("  nothing yet"))
    for state, item in reversed(finished):
        ago = _span(_since(item.get("finished")))
        if state == "push":
            commits = item.get("commits", "?")
            what = f"main {item.get('sha', '')[:9]} \u2192 origin  ({commits} commit{'s' if commits != '1' else ''})"
            if item.get("error"):
                print(f"  {st.red(g['push'] + ' push failed')}  {what}  {st.dim(ago + ' ago')}")
                print(f"    {st.red(clip(item['error'], 4))}")
            else:
                print(f"  {st.cyan(g['push'] + ' pushed')}  {what}  {st.dim(ago + ' ago')}")
            continue
        took = _took(item)
        if _is_doc(item):
            label = st.green(g['ok'] + ' built') if state == LANDED else st.red(g['bounce'] + ' docs failed')
            print(f"  {label}  {who(item)}  {st.dim(ago + ' ago')}")
            if state == BOUNCED:
                print(f"    {st.red(clip(str(item.get('reason', '?')), 4))}")
            continue
        if state == LANDED and _is_pull(item):
            origin_note = "from origin \u00b7 " + g["main"] + " " + item.get("landed_as", "")[:9]
            print(f"  {st.cyan(g['pull'] + ' pulled')}  {who(item)}  {st.dim(origin_note)}"
                  f"  {st.dim(ago + ' ago')}" + (st.dim(f" \u00b7 took {_span(took)}") if took is not None else ""))
            continue
        if state == LANDED:
            how = (g["gradle"] + " guard") if _ran_gradle(item) else "no gradle"
            print(f"  {st.green(g['ok'])} {who(item)}  {st.dim(g['main'] + ' ' + item.get('landed_as', '')[:9])}"
                  f"  {st.dim(ago + ' ago')}" + (st.dim(f" \u00b7 took {_span(took)} \u00b7 {how}") if took is not None else ""))
            if item.get("fixup"):
                print(f"      {fixed_line(item)}")
        elif _superseded_by(queue, item) or _settled(item):
            continue  # bounced, then landed (or landed another way, or abandoned): history, not news
        else:
            reason = " ".join(str(item.get("reason", "?")).split())
            print(f"  {st.red(g['bounce'])} {who(item)}  {st.dim(ago + ' ago')}")
            print(f"    {st.red(clip(reason, 4))}")


def cmd_status(args: argparse.Namespace) -> int:
    global _CACHE_ITEMS
    _CACHE_ITEMS = True
    queue = _queue_dir(Path.cwd())
    if args.id:
        found = _find(queue, args.id)
        if not found:
            print(f"land: no item {args.id}", file=sys.stderr)
            return 2
        print(_describe(found[0], found[1], queue))
        return {PENDING: 3, LANDED: 0, BOUNCED: 1}[found[0]]
    if sys.stdout.isatty() and not args.plain:
        if not args.watch:
            _pretty_status(queue, args.recent)
            return 0
        # Read keys one at a time without echo, so `q` or Esc quits: not every embedded terminal
        # delivers ctrl-c. The tty is restored however the loop ends.
        import select, termios, tty
        stdin = sys.stdin.fileno() if sys.stdin.isatty() else None
        saved = termios.tcgetattr(stdin) if stdin is not None else None
        try:
            if stdin is not None:
                tty.setcbreak(stdin)
            # The alternate screen, as top and less use: the redraw never reaches the scrollback, and
            # the shell's screen comes back untouched on exit.
            sys.stdout.write("\033[?1049h\033[?25l\033[2J")
            while True:
                frame = io.StringIO()
                with contextlib.redirect_stdout(frame):
                    _pretty_status(queue, args.recent)
                # Clip to the window: a frame taller than the terminal scrolls on every redraw, which
                # stacked frames into the scrollback. Clear each line's tail, since a shorter line
                # would otherwise keep the old text.
                rows = shutil.get_terminal_size((100, 24)).lines
                lines = frame.getvalue().split("\n")
                if len(lines) > rows - 2:
                    lines = lines[: rows - 3] + [_Style().dim(f"  \u2026 {len(lines) - rows + 3} more lines (make the window taller)")]
                footer = _Style().dim(f"{_now()} \u00b7 every 2s \u00b7 h huh? \u00b7 b bouncy? \u00b7 q to quit")
                sys.stdout.write("\033[H" + "\033[K\n".join(lines) + "\033[K\n" + footer + "\033[K\033[J")
                sys.stdout.flush()
                if stdin is None:
                    time.sleep(2)
                elif select.select([stdin], [], [], 2)[0]:
                    key = os.read(stdin, 1)
                    # b"": the terminal hung up. Its stdin stays readable forever after, so without
                    # this the loop redraws flat out for a screen nobody can see or quit.
                    if key in (b"", b"q", b"Q", b"\x1b", b"\x03"):
                        break
                    if key in (b"b", b"B"):
                        sys.stdout.write("\033[2J\033[H" + _Style().yellow("bouncy? looking for bounces nobody followed up (then the agent; ~30-60 s)") + "\n")
                        sys.stdout.flush()
                        _pager(_ask_bouncy(queue, 12), stdin)
                        sys.stdout.write("\033[2J")
                    if key in (b"h", b"H"):
                        sys.stdout.write("\033[2J\033[H" + _Style().yellow("huh? asking the agent about the queue (gathering context, then the agent; ~30-60 s)") + "\n")
                        sys.stdout.flush()
                        _pager(_ask_huh(queue), stdin)
                        sys.stdout.write("\033[2J")
        except KeyboardInterrupt:
            pass
        finally:
            if saved is not None:
                termios.tcsetattr(stdin, termios.TCSADRAIN, saved)
            sys.stdout.write("\033[?25h\033[?1049l")
        return 0
    print(_lander_line(queue))
    pending = _items(queue, PENDING)
    active = [item for item in pending if item.get("started")]
    waiting = [item for item in pending if not item.get("started")]
    print()
    for item in active:
        print(_describe(PENDING, item, queue))
    if not active:
        print("landing  nothing")
    if catch_up := _catch_up_line(queue, _primary(Path.cwd())):
        print(catch_up)
    if waiting:
        # A rough start time: what is left of the current landing plus a typical landing per item ahead.
        typical = _typical(queue, True) or _typical(queue, False) or 0.0
        ahead = 0.0
        if active:
            ahead = max((_typical(queue, _ran_gradle(active[0])) or typical) - _since(active[0]["started"]), 0.0)
        print(f"\nqueued ({len(waiting)}), in landing order:")
        for n, item in enumerate(waiting, 1):
            estimate = f", starts in about {_span(ahead)}" if typical else ""
            detail = f"docs for {item['checkout']}" if _is_doc(item) else item['sha'][:9]
            print(f"  {n}. {item['id']}  {detail}  by {item['by']}  waiting {_span(_since(item.get('enqueued')))}{estimate}")
            if item.get("blocked"):
                b = item["blocked"]
                print(f"     BLOCKED {_span(_since(b.get('since')))} by uncommitted edits in {b.get('where')}: " + ", ".join(b.get("files", [])))
            ahead += typical
    else:
        print("\nqueued   nothing")
    pushes = _events(queue, "push")[-args.recent:]
    if pushes:
        print("\nrecent pushes (oldest first):")
        for e in pushes:
            line = f"push     main {e.get('sha', '')[:9]} -> origin, {e.get('commits', '?')} commit(s), {_span(_since(e.get('finished')))} ago"
            print(line + (f"\n         FAILED: {e['error']}" if e.get("error") else ""))
    for state in (BOUNCED, LANDED):
        recent = _items(queue, state)[-args.recent:]
        if recent:
            print(f"\nrecent {state} (oldest first):")
            for item in recent:
                print(_describe(state, item, queue))
    return 0


def cmd_mine(args: argparse.Namespace) -> int:
    """The mailbox: every attempt to land this branch, newest first. Exit 1 if the newest bounced."""
    here = Path.cwd()
    branch = args.branch or _git(here, "branch", "--show-current")
    queue = _queue_dir(here)
    attempts = sorted(
        ((state, item) for state in (PENDING, LANDED, BOUNCED) for item in _items(queue, state) if item.get("branch") == branch),
        key=lambda pair: pair[1]["id"], reverse=True,
    )
    if not attempts:
        print(f"land: nothing has been enqueued from {branch}")
        return 0
    for state, item in attempts:
        print(_describe(state, item, queue))
    newest = attempts[0][0]
    if newest == BOUNCED and attempts[0][1].get("retracted"):
        print(f"\nThe latest attempt was retracted. Enqueue {branch} again when it is ready.")
    elif newest == BOUNCED:
        print(f"\nThe latest attempt bounced. Fix it on {branch}, commit, and enqueue again.")
    return {PENDING: 3, LANDED: 0, BOUNCED: 1}[newest]


def cmd_retract(args: argparse.Namespace) -> int:
    """Take queued items back out: by id, or every waiting item of a branch (default: this one)."""
    here = Path.cwd()
    target = args.target or _git(here, "branch", "--show-current")
    if not target:
        print("land: not on a branch; name the branch or item id to retract", file=sys.stderr)
        return 2
    queue = _queue_dir(here)
    by = args.by or os.environ.get("FIELD_LAND_BY") or f"{_git(here, 'config', 'user.name', check=False) or 'unknown'} @ {here.name}"
    matches = [item for item in _items(queue, PENDING) if target in (item["id"], item.get("branch"))]
    if not matches:
        found = _find(queue, target)
        print(f"land: {target} is already {found[0]}; nothing to retract" if found else f"land: nothing queued for {target}",
              file=sys.stderr)
        return 2
    code = 0
    for item in matches:
        # Read again at the last moment: the lander may have just taken it. An item it has started
        # stays, as with a re-enqueue: removing its file mid-landing hid it while it landed anyway.
        current = _find(queue, item["id"])
        if current is None or current[0] != PENDING or current[1].get("started"):
            state = "being landed" if current and current[0] == PENDING else (current[0] if current else "gone")
            print(f"land: {item['id']} is {state}; too late to retract it", file=sys.stderr)
            code = 1
            continue
        item = current[1]
        item.update(retracted={"by": by, "at": _now()}, reason=f"retracted by {by}", finished=_now())
        _move(queue, item, BOUNCED)
        print(f"land: retracted {item['id']}" + (f" ({item['sha'][:9]})" if item.get("sha") else ""))
    return code


def cmd_sync(args: argparse.Namespace) -> int:
    """Bring origin/main in through the queue (and optionally push after), never by merging main."""
    here = Path.cwd()
    primary = _primary(here)
    fetch = subprocess.run(["git", "fetch", "origin", "main"], cwd=primary)
    if fetch.returncode != 0:
        print("land: git fetch origin main failed", file=sys.stderr)
        return fetch.returncode
    upstream = _git(primary, "rev-parse", "refs/remotes/origin/main")
    behind = int(_git(primary, "rev-list", "--count", "refs/heads/main..refs/remotes/origin/main"))
    ahead = int(_git(primary, "rev-list", "--count", "refs/remotes/origin/main..refs/heads/main"))
    print(f"land: main is {ahead} ahead of origin/main and {behind} behind")
    if behind == 0:
        if not args.push or ahead == 0:
            print("land: nothing to bring in" + ("" if args.push else "; pass --push to push main"))
            return 0
        with (_queue_dir(here) / "logs" / "push.log").open("a") as out:
            why = _push_main(primary, _git(primary, "rev-parse", "refs/heads/main"), out)
        print("land: pushed main to origin" if why is None else f"land: push failed: {why}")
        return 0 if why is None else 1
    branch = f"sync/origin-main-{dt.datetime.now().strftime('%Y%m%d-%H%M%S')}"
    _git(primary, "branch", branch, upstream)
    print(f"land: {branch} = origin/main {upstream[:9]}")
    return cmd_enqueue(argparse.Namespace(
        branch=branch, by=args.by, push=args.push,
        note=f"bring in {behind} commit(s) from origin/main" + ("; push after" if args.push else ""),
    ))


def _wait_progress(queue: Path, item: dict) -> tuple[tuple, str]:
    """(what counts as a change, the line saying it) for an item still pending."""
    if not _lander_running(queue):
        return ("down",), "lander NOT RUNNING, so nothing lands until it starts (uv run python tools/land.py run)"
    if item.get("started"):
        step = _phase(item)[0] if not _is_doc(item) else "building local docs"
        # The Gradle task changes every few seconds; a line per task would be the poll it replaces.
        return ("landing", step.split("; Gradle at ")[0]), f"landing for {_span(_since(item['started']))}: {step}"
    order = [i["id"] for i in _items(queue, PENDING)]
    ahead = order.index(item["id"]) if item["id"] in order else 0
    if item.get("blocked"):
        return ("blocked", ahead), f"queued, {ahead} ahead; BLOCKED by uncommitted edits in {item['blocked'].get('where')}"
    return ("queued", ahead), f"queued, {ahead} ahead of it"


def cmd_wait(args: argparse.Namespace) -> int:
    """Block until the item lands or bounces, printing a line whenever where it stands changes.

    The lines are the progress: an agent reading this command's output has no reason to poll
    `status` or the log beside it. `--timeout` bounds the wait for a caller whose tool calls have a
    ceiling (a foreground command in Claude Code or Codex): exit 3 says it is still pending, and the
    same command carries on.
    """
    queue = _queue_dir(Path.cwd())
    deadline = time.monotonic() + args.timeout if args.timeout else None
    said = None
    while True:
        found = _find(queue, args.id)
        if not found:
            print(f"land: no item {args.id}", file=sys.stderr)
            return 2
        if found[0] != PENDING:
            print(_describe(found[0], found[1], queue), flush=True)
            return 0 if found[0] == LANDED else 1
        key, line = _wait_progress(queue, found[1])
        if key != said:
            print(f"land wait {dt.datetime.now().strftime('%H:%M:%S')}: {line}", flush=True)
            said = key
        if deadline is not None and time.monotonic() >= deadline:
            print(f"land wait: still {key[0]} after {_span(args.timeout)}; exit 3. Run the same command "
                  "again to keep waiting.", flush=True)
            return 3
        time.sleep(POLL_SECONDS if deadline is None else max(0.2, min(POLL_SECONDS, deadline - time.monotonic())))


# ---------------------------------------------------------------------------- the lander


def _lander_worktree(primary: Path, requested: str | None) -> Path:
    path = Path(requested) if requested else primary.parent / f"{primary.name}-worktrees" / "lander"
    if not (path / ".git").exists():
        path.parent.mkdir(parents=True, exist_ok=True)
        # The checkout clones the primary's unedited tracked files (tools/worktree_seed.py). Sharing
        # blocks with a checkout other sessions edit is safe: a write to either file, in place or by
        # rename, gives that file new blocks and never changes the other, so an edit in the primary
        # cannot reach a landing and a landing's merge cannot reach the primary. The sharing decays
        # as `_reset` checks out newer mains, which costs disk, not correctness.
        import worktree_seed  # noqa: PLC0415

        print(worktree_seed.add_worktree(primary, path, "main", reset_branch=LANDER_BRANCH).summary(), flush=True)
        subprocess.run(["git", "lfs", "checkout"], cwd=path)
        # yarn.lock is untracked but the JS build needs it.
        lock = primary / "kotlin-js-store/yarn.lock"
        if lock.exists() and not (path / "kotlin-js-store/yarn.lock").exists():
            (path / "kotlin-js-store").mkdir(exist_ok=True)
            shutil.copyfile(lock, path / "kotlin-js-store/yarn.lock")
    return path


def _reset(wt: Path, main_sha: str) -> None:
    if _ok(wt, "rev-parse", "-q", "--verify", "MERGE_HEAD"):
        _git(wt, "merge", "--abort", check=False)
    _git(wt, "checkout", "-q", "--force", "-B", LANDER_BRANCH, main_sha)
    _git(wt, "reset", "-q", "--hard", main_sha)
    # Untracked files only; ignored build output stays, which keeps Gradle warm between items.
    _git(wt, "clean", "-q", "-fd")


def _fast_forward_main(primary: Path, old: str, new: str) -> str | None:
    """Move main from old to new. Returns None on success, or why not."""
    holder = None
    current = None
    for line in _git(primary, "worktree", "list", "--porcelain").splitlines() + [""]:
        if line.startswith("worktree "):
            current = Path(line.split(" ", 1)[1])
        elif line == "branch refs/heads/main":
            holder = current
    if _git(primary, "rev-parse", "refs/heads/main") != old:
        return "main moved"
    # The reference-transaction hook refuses every other writer of main.
    env = {**os.environ, "FIELD_LANDER": "1"}
    if holder is None:
        moved = subprocess.run(["git", "update-ref", "refs/heads/main", new, old], cwd=primary, env=env)
        return None if moved.returncode == 0 else "main moved"
    # Some worktree has main checked out (usually the primary, with other sessions' edits in it).
    # --ff-only refuses rather than overwrite a dirty file, so their work is safe either way.
    result = subprocess.run(
        ["git", "merge", "--ff-only", "-q", new], cwd=holder, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True
    )
    if result.returncode == 0:
        return None
    if _git(primary, "rev-parse", "refs/heads/main") != old:
        return "main moved"
    return f"fast-forward refused in {holder}: {' '.join(result.stdout.split())}"


def _first_error(log: Path) -> str:
    text = log.read_text(errors="replace").splitlines()
    # Most specific first: the docs builder's own verdict, a failing test, a compiler error, Gradle's
    # own account, and only then merge_regen's summary line, which names no cause.
    for pattern in (r"^docs build failed: ", r" > .* FAILED$", r"^e: ", r"source conflicts", r"What went wrong", r"FAILED",
                    r"merge_regen: .*fail", r"[Ee]rror"):
        for i, line in enumerate(text):
            if re.search(pattern, line):
                return " | ".join(" ".join(l.split()) for l in text[i : i + 3] if l.strip())[:400]
    return (text[-1] if text else "no output")[:400]


def _message(item: dict) -> str:
    message = f"Land {item['branch']} ({item['by']})\n\nLanding queue item {item['id']}, commit {item['sha']}."
    if item.get("note"):
        message += f"\n\n{item['note']}"
    if item.get("fixup"):
        f = item["fixup"]
        message += (f"\n\nThe guard failed on {f['from'][:12]}; the lander's fixer added {f['sha'][:12]} "
                    f"({f['branch']}): {f.get('reason', '')}")
    return message


def _requeue(queue: Path, item: dict, why: str) -> None:
    """Back to waiting, as if never started: a later round takes it again."""
    for key in ("started", "batch", "batch_size", "merged_as", "log"):
        item.pop(key, None)
    item.setdefault("history", []).append(f"{_now()} {why}")
    _move(queue, item, PENDING)


def _main_holder(primary: Path) -> Path | None:
    """The worktree with main checked out, if any (usually the primary)."""
    current = None
    for line in _git(primary, "worktree", "list", "--porcelain").splitlines():
        if line.startswith("worktree "):
            current = Path(line.split(" ", 1)[1])
        elif line == "branch refs/heads/main":
            return current
    return None


def _blocking_edits(primary: Path, item: dict) -> list[str]:
    """Uncommitted files in main's checkout that this branch changes: a fast-forward would refuse
    to overwrite them. That is nobody's fault in the branch, so it waits rather than bounces."""
    holder = _main_holder(primary)
    if holder is None:
        return []
    # Raw output: _git strips, and stripping eats the leading space of " M path", the first line's
    # status column, which turned "seed.txt" into "eed.txt".
    status = subprocess.run(["git", "status", "--porcelain", "-uall"], cwd=holder,
                            stdout=subprocess.PIPE, text=True).stdout
    dirty = {line[3:].split(" -> ")[-1].strip('"') for line in status.splitlines() if len(line) > 3}
    if not dirty:
        return []
    changed = set(_git(primary, "diff", "--name-only", f"refs/heads/main...{item['sha']}", check=False).split())
    return sorted(dirty & changed)


# The lander's own Gradle user home. Sharing ~/.gradle with every other session's daemons made the
# lander's build wait on their cross-process cache locks: at load 90 one round spent an hour in
# configuration, handing the file-hash cache lock back and forth with another daemon. Its own home
# means its own daemons and caches; seeded as an APFS copy-on-write clone (cp -c) of ~/.gradle, so
# it starts warm and costs almost no disk. FIELD_LAND_GRADLE_HOME=shared opts out.
WATCHDOG_MINUTES = float(os.environ.get("FIELD_LAND_WATCHDOG_MIN", "30"))


def _lander_gradle_home() -> Path | None:
    setting = os.environ.get("FIELD_LAND_GRADLE_HOME", "")
    if setting == "shared":
        return None
    home = Path(setting) if setting else Path.home() / ".field4" / "lander-gradle-home"
    if (home / ".seeded").exists():
        return home
    source = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    home.mkdir(parents=True, exist_ok=True)
    print(f"land: seeding the lander's Gradle home {home} from {source} (copy-on-write)", flush=True)
    for entry in sorted(source.iterdir()) if source.is_dir() else []:
        # Daemon state and profiling output are per-process; the rest is what makes a build warm.
        if entry.name in ("daemon", "kotlin-profile", "build-scan-data") or (home / entry.name).exists():
            continue
        for cmd in (["cp", "-cR", str(entry), str(home / entry.name)],              # macOS APFS clone
                    ["cp", "-a", "--reflink=auto", str(entry), str(home / entry.name)]):  # Linux
            if subprocess.run(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL).returncode == 0:
                break
    # Locks and the file-hash databases are the shared-state part: start them fresh.
    for stale in list(home.glob("**/*.lock")) + list(home.glob("caches/*/fileHashes")):
        if stale.is_dir():
            shutil.rmtree(stale, ignore_errors=True)
        else:
            stale.unlink(missing_ok=True)
    (home / ".seeded").write_text(f"seeded {_now()} from {source}\n")
    return home


# What keeps the machine awake while a build runs: macOS's `caffeinate`. The lander runs on a laptop,
# and asleep a build makes no progress. FIELD_LAND_CAFFEINATE names another command, or "off".
CAFFEINATE = os.environ.get("FIELD_LAND_CAFFEINATE", "caffeinate" if sys.platform == "darwin" else "off")


def _hold_awake(pid: int) -> subprocess.Popen | None:
    """Keeps the machine from idle sleep until [pid] exits (`caffeinate -i -w <pid>`), or None where
    there is no such command. Closing a laptop's lid still sleeps it; see _run_watched for why that
    no longer bounces the build."""
    exe = shutil.which(CAFFEINATE) if CAFFEINATE and CAFFEINATE != "off" else None
    if not exe:
        return None
    try:
        return subprocess.Popen([exe, "-i", "-w", str(pid)], stdin=subprocess.DEVNULL,
                                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    except OSError:
        return None


_CURRENT_BUILD: dict[str, int] = {}


def _group_alive(pgid: int) -> bool:
    try:
        os.killpg(pgid, 0)
        return True
    except (ProcessLookupError, PermissionError):
        return False


def _stop_group(pgid: int) -> None:
    """TERM the build's process group, then KILL whatever is left after 10 s."""
    with contextlib.suppress(OSError):
        os.killpg(pgid, 15)
    deadline = time.monotonic() + 10
    while time.monotonic() < deadline and _group_alive(pgid):
        time.sleep(0.2)
    with contextlib.suppress(OSError):
        os.killpg(pgid, 9)


def _stop_orphaned_build(queue: Path) -> None:
    """A lander that died without cleaning up (kill -9, a crash) leaves its build running under the
    next one: two builds in one worktree, which corrupts Kotlin output. Stop it before landing."""
    record = queue / "build.json"
    try:
        info = json.loads(record.read_text())
    except (OSError, json.JSONDecodeError):
        return
    pgid = int(info.get("pgid", 0))
    if pgid and info.get("lander") != os.getpid() and _group_alive(pgid):
        leader = subprocess.run(["ps", "-o", "command=", "-p", str(pgid)], stdout=subprocess.PIPE, text=True).stdout
        if "merge_regen" in leader or not leader.strip():  # only ever the lander's own build
            print(f"land: stopping an orphaned build from a previous lander (process group {pgid})", flush=True)
            _stop_group(pgid)
    record.unlink(missing_ok=True)


def _run_watched(cmd: list[str], cwd: Path, env: dict, log: Path, out) -> int | None:
    """Run [cmd] with its output in [log], holding the machine awake while it runs. None if it went
    silent for WATCHDOG_MINUTES: a build that writes nothing for that long is wedged (the hour in
    configuration), and waiting longer only holds up everyone behind it. Its whole process group and
    the lander's Gradle daemons are stopped.

    Silence is timed on the monotonic clock, which on macOS stops while the machine sleeps, so a
    build that a closed lid paused is not taken for a wedged one. Timing it from the log's mtime
    with the wall clock bounced a whole batch of seven on 2026-10-07."""
    proc = subprocess.Popen(cmd, cwd=cwd, stdout=out, stderr=subprocess.STDOUT, env=env, start_new_session=True)
    awake = _hold_awake(proc.pid)
    # Its own session, so the watchdog can stop the whole build: which also means stopping the lander
    # no longer stops it. Record it, so a SIGTERM'd lander stops it and a new lander finds an orphan.
    record = log.parent.parent / "build.json"
    pending = record.with_suffix(".json.tmp")
    pending.write_text(json.dumps({"pgid": proc.pid, "lander": os.getpid(), "started": _now(), "log": str(log)}) + "\n")
    pending.replace(record)
    _CURRENT_BUILD["pgid"] = proc.pid
    try:
        return _watch(proc, cwd, env, log, out)
    finally:
        _CURRENT_BUILD.pop("pgid", None)
        record.unlink(missing_ok=True)
        if awake is not None and awake.poll() is None:
            awake.terminate()
            with contextlib.suppress(subprocess.TimeoutExpired):
                awake.wait(timeout=5)


def _watch(proc: subprocess.Popen, cwd: Path, env: dict, log: Path, out) -> int | None:
    last_write = log.stat().st_mtime
    quiet_since = time.monotonic()
    while True:
        try:
            return proc.wait(timeout=min(30.0, max(WATCHDOG_MINUTES * 60 / 4, 0.5)))
        except subprocess.TimeoutExpired:
            pass
        written = log.stat().st_mtime
        if written != last_write:
            last_write = written
            quiet_since = time.monotonic()
            continue
        silent = time.monotonic() - quiet_since
        if silent < WATCHDOG_MINUTES * 60:
            continue
        out.write(f"\nland: watchdog: no output for {silent / 60:.0f} min; stopping the build\n")
        out.flush()
        try:
            os.killpg(proc.pid, 15)
            proc.wait(timeout=30)
        except (OSError, subprocess.TimeoutExpired):
            try:
                os.killpg(proc.pid, 9)
            except OSError:
                pass
        # The daemon outlives its client; stop the ones in the lander's own Gradle home.
        if env.get("GRADLE_USER_HOME"):
            subprocess.run([str(cwd / "gradlew"), "--stop"], cwd=cwd, env=env, stdout=out, stderr=subprocess.STDOUT)
        return None


def _push_main(primary: Path, sha: str, out) -> str | None:
    """Push main to origin. None on success, else why not. Never forces, never touches local main."""
    out.write(f"merge_regen: pushing main {sha[:9]} to origin\n")
    out.flush()
    count = _git(primary, "rev-list", "--count", f"refs/remotes/origin/main..{sha}", check=False) or "?"
    result = subprocess.run(["git", "push", "origin", f"{sha}:refs/heads/main"], cwd=primary,
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    out.write(result.stdout)
    why = None
    if result.returncode != 0:
        if "rejected" in result.stdout or "fetch first" in result.stdout or "non-fast-forward" in result.stdout:
            why = "origin/main has commits main lacks; run `uv run python tools/land.py sync --push`"
        else:
            why = " ".join(result.stdout.split())[-300:] or f"git push exited {result.returncode}"
    _record_event(_queue_dir(primary), "push", sha=sha, commits=count, error=why)
    return why


def _record_event(queue: Path, kind: str, **fields) -> None:
    """Pushes (and anything else that is not a queue item) for status's `recent`, one JSON per line."""
    with (queue / "events.jsonl").open("a") as f:
        f.write(json.dumps({"kind": kind, "finished": _now(), **fields}) + "\n")


def _events(queue: Path, kind: str) -> list[dict]:
    try:
        lines = (queue / "events.jsonl").read_text().splitlines()
    except OSError:
        return []
    out = []
    for line in lines:
        try:
            event = json.loads(line)
        except json.JSONDecodeError:
            continue
        if event.get("kind") == kind:
            out.append(event)
    return out


def _is_pull(item: dict) -> bool:
    """A sync item: origin's main, landed through the queue."""
    return not _is_doc(item) and item["branch"].startswith("sync/origin")


def _round_failures(wt: Path, since: float, results: Path | None = None) -> list[tuple[str, str, str, str, str]]:
    """(results dir, classname, name, message, body) for every failing test case written since
    [since], under [wt]'s build/test-results (or in [results], whose cases count as pythonTools)."""
    import xml.etree.ElementTree as ET
    found: list[tuple[str, str, str, str, str]] = []
    xmls = sorted(results.glob("TEST-*.xml")) if results else sorted((wt / "build" / "test-results").glob("*/TEST-*.xml"))
    for xml in xmls:
        if xml.stat().st_mtime < since:
            continue
        try:
            root = ET.parse(xml).getroot()
        except ET.ParseError:
            continue
        for case in root.iter("testcase"):
            for failure in list(case.findall("failure")) + list(case.findall("error")):
                message = (failure.get("message") or "").strip()
                body = (failure.text or "").strip()
                found.append(("pythonTools" if results else xml.parent.name, case.get("classname", ""), case.get("name", ""),
                              message or body, body if body != message else ""))
    return found


def _collect_failures(wt: Path, since: float, log: Path) -> str | None:
    """Gradle prints a failing test as "AssertionError at Foo.kt:769"; the message itself is only in
    the JUnit XML inside the lander's worktree, which the next round overwrites. Copy every failure
    written during this round next to the log, and return a one-line summary of the first.
    `checkPythonTools` writes the same XML (build/test-results/pythonTools), message = exception
    line, body = traceback; both are kept."""
    found = [(f"{classname.rsplit('.', 1)[-1]}.{name}", message, body)
             for _, classname, name, message, body in _round_failures(wt, since)]
    if not found:
        return None
    path = log.with_suffix(".failures.txt")
    path.write_text("".join(f"## {name}\n{message}\n" + (f"{body}\n" if body else "") + "\n"
                            for name, message, body in found))
    first_name, first_message, _ = found[0]
    first_line = next((line.strip() for line in first_message.splitlines() if line.strip()), "")
    more = f" (+{len(found) - 1} more)" if len(found) > 1 else ""
    return f"{first_name}: {first_line[:220]}{more}; full messages: {path}"


# ---------------------------------------------------------------------------- red on main already


# A red round used to be blamed on its branches. On 2026-11-30 a gallery entry without a figure
# reached main through a guard that never ran the gallery check (its suite was scoped away), and the
# next two branches that ran the whole suite each bounced for it after an hour of bisecting. So
# before the fixer or bisection, the lander re-runs each failure on plain main: when every one fails
# there too, the round is no worse than main, and it lands with the red named. A failure the check
# cannot re-run by itself (a JVM test, a hung module, a Gradle task with nothing to point at) leaves
# the round to the usual path, which only ever errs toward blaming a branch, as before.
MAIN_RED_MAX_RERUNS = 12
_FAILED_TASK = re.compile(r"Execution failed for task ':([\w-]+)'")
# Tasks whose failures are test cases (re-run by suite) or that only mean something beside others.
_NOT_RERUN_ALONE = {"checkPythonTools", "checkTestTreeWrites", "recordTestTreeBaseline"}


@dataclasses.dataclass
class MainRedPlan:
    """What a red round must reproduce on plain main to be main's red: each failing Python case,
    by suite, and each failed Gradle task that is not a test task."""
    cases: dict[str, set[tuple[str, str]]]
    tasks: list[str]

    def size(self) -> int:
        return len(self.cases) + len(self.tasks)


def main_red_plan(failures: list[tuple[str, str, str, str, str]], log_text: str) -> MainRedPlan | None:
    """The re-runs that would show a red round's failures are all main's own, or None when one of
    them cannot be re-run on its own (and so the round cannot be cleared)."""
    cases: dict[str, set[tuple[str, str]]] = {}
    for results_dir, classname, name, _message, _body in failures:
        # Only a named case in a named class. A setUpModule / import holder or a hung module would
        # "reproduce" on a main that lacks the module altogether.
        if results_dir != "pythonTools" or not classname.startswith("tools.test_") \
                or classname.count(".") < 2 or name == "module timed out":
            return None
        cases.setdefault(classname.rsplit(".", 1)[0], set()).add((classname, name))
    tasks = list(dict.fromkeys(_FAILED_TASK.findall(log_text)))
    if "checkPythonTools" in tasks and not cases:
        return None  # the task failed without a failing case to point at
    plan = MainRedPlan(cases, [task for task in tasks if task not in _NOT_RERUN_ALONE])
    if not plan.size() or plan.size() > MAIN_RED_MAX_RERUNS:
        return None
    return plan


def _red_on_main(wt: Path, main_sha: str, plan: MainRedPlan, env: dict, log: Path, out) -> bool:
    """True when every failure in [plan] fails the same way on plain [main_sha]: the same case in
    the same suite, or Gradle's own "Execution failed for task" for the same task. An exit code
    alone is not enough: a test or task the batch adds fails on main for not existing. Leaves [wt]
    at main."""
    _reset(wt, main_sha)
    env = {k: v for k, v in env.items() if k != "AFIELD_GUARD_CHANGED_PATHS_FILE"}
    out.write(f"main-red check: re-running {plan.size()} failure(s) on plain main {main_sha[:9]}\n")
    out.flush()
    with tempfile.TemporaryDirectory(prefix="main-red-") as scratch:
        for module, wanted in plan.cases.items():
            results = Path(scratch) / module
            results.mkdir()
            out.write(f"main-red check: {module} ({len(wanted)} failing case(s))\n")
            out.flush()
            python = os.environ.get("FIELD_LAND_MAIN_RED_PYTHON", "").split() or \
                ["uv", "run", "--project", ".", "--group", "backdoor", "--frozen", "python"]  # as checkPythonTools runs it
            code = _run_watched([*python, "tools/run_python_tests.py", "--module", module],
                                wt, {**env, "FIELD_PYTHON_TEST_RESULTS_DIR": str(results)}, log, out)
            seen = {(classname, name) for _, classname, name, _, _ in _round_failures(wt, 0.0, results)}
            missing = wanted - seen
            if code is None or missing:
                out.write("main-red check: " + ("went silent" if code is None else
                          "passes on main: " + ", ".join(f"{c}.{n}" for c, n in sorted(missing)))
                          + "; the failure is the batch's\n")
                return False
        for task in plan.tasks:
            out.write(f"main-red check: ./gradlew {task}\n")
            out.flush()
            before = log.stat().st_size
            code = _run_watched(["./gradlew", task], wt, env, log, out)
            with log.open("rb") as f:
                f.seek(before)
                failed = f"Execution failed for task ':{task}'" in f.read().decode(errors="replace")
            if code is None or code == 0 or not failed:
                out.write(f"main-red check: :{task} does not fail on main; the failure is the batch's\n")
                return False
    out.write("main-red check: every failure fails on main too\n")
    return True


# ---------------------------------------------------------------------------- the fixer


# Most bounces are a missed number, a citation pointing at a symbol that moved, a KDoc in the wrong
# place: a minute's fix, followed by a re-enqueue and (in a batch) an hour of bisecting. At a red
# round the lander gives the agent (field_agent.py) one chance, in its own worktree on the exact tree that failed,
# to make the fix and say whose branch it belongs to. A fix that passes the checks below is committed
# onto that branch's tip as `fixup/<branch>` (the branch itself is never moved: it is usually checked
# out in somebody's worktree) and the whole batch goes round again with the full guard. The guard,
# not the fixer, decides whether it lands. FIELD_LAND_FIXER=off turns it off.
FIXER = os.environ.get("FIELD_LAND_FIXER", "on")
FIXER_MINUTES = float(os.environ.get("FIELD_LAND_FIXER_MIN", "15"))
FIXUP_MAX_FILES = 6
FIXUP_MAX_LINES = 60
# Making the guard pass by changing the guard is not a fix: the registers of accepted reds, the guards
# themselves, the landing machinery, and the hooks are refused outright.
FIXUP_DENIED_PATHS = re.compile(
    r"^(dev_docs/testing/expected_\w+\.json|tools/(land|merge_regen|install_git_hooks)\.py|tools/check_[^/]+\.py"
    r"|\.githooks/|githooks/|build\.gradle\.kts|settings\.gradle\.kts|gradle/)")
# ...and so is switching a test off, including by an assumption that reports it skipped.
FIXUP_DENIED_ADDED = re.compile(r"@Ignore|@Disabled|pytest\.mark\.skip|unittest\.skip|\bxit\(|\bxdescribe\("
                                r"|\bassume(True|False|That|NotNull)\(|\bassumeAvailable\(|\brequirePaintLibrary\(")
FIXER_VERDICT = "FIXER-VERDICT:"

FIXER_PROMPT = """You are the landing queue's fixer for the Field repository. The lander merged the
branches below onto main and the guard failed. You are in the lander's own worktree, on the exact
merged tree that failed; build output is warm, and nothing else is building here. AGENTS.md in this
directory is the repo guide.

Your job is a judgement call: is this failure a small, mechanical slip that one of these branches
obviously made (a count or number not updated, a citation pointing at something that moved or was
renamed, a KDoc in the wrong place, a missing entry in a list a guard checks, a typo in a reference)?

- If yes: fix it with the smallest edit that is plainly right, then re-run the narrowest command that
  reproduces the failing check (one test class, one checker script, one Gradle task) and confirm it
  passes. Do not run the whole guard; the lander does that afterwards.
- If the failure is about behaviour, timing, flakiness, design, or anything you would have to explain
  with "probably", or it needs more than a few lines, do not edit anything; say why. Your diagnosis
  goes into the bounce and is useful on its own.

Hard rules (the lander rejects a fix that breaks them):
- Do not run git commands that change anything: no commit, stash, checkout, reset, merge, or branch.
  The lander commits your edit itself.
- Do not edit dev_docs/testing/expected_*.json, tools/check_*.py, tools/land.py, tools/merge_regen.py,
  the git hooks, or the Gradle build files; do not delete files; do not disable or skip a test.
- Do not clear a finding by widening the guard that made it: no new allowlist entry, exemption, root
  or known-benign site in the check's own source. Change what it flagged. Adding the row or entry a
  ledger check asks for (a missing inventory row, a COMPILE_ONLY entry, a corpus name) is not widening.
- At most {max_files} files and {max_lines} changed lines.
- The fix must belong to ONE branch below: the one whose change the failure follows from.

End your reply with exactly one line, and nothing after it:
{verdict} {{"verdict": "fix" or "decline", "culprit": "<branch name>" or null, "reason": "<one sentence>"}}

"""


def _fixer_command() -> list[str] | None:
    custom = os.environ.get("FIELD_LAND_FIXER_CMD")
    if custom:
        import shlex
        return shlex.split(custom)
    return field_agent.headless_argv(edits=True, use="lander.fixer")


def _fixer_context(members: list[dict], main_sha: str, wt: Path, log: Path, failures: str | None, queue: Path) -> str:
    return fixer_context_text(members, main_sha, wt, log.read_text(errors="replace").splitlines(),
                              log.with_suffix(".failures.txt"), failures, _fixer_ledger(queue), subject=_subject)


# A failed Gradle task prints its finding where it runs, often a thousand lines above the end of the
# log (KDocAttachmentGuard, AgentTranscriptIndexGuard), so the 200-line tail can hold only "Execution
# failed for task ':checkKDocAttachment'". Measured 2026-10-29 with tools/field_fixer_bench.py: AI4
# declined 77996cfc5 because "the supplied log omits the finding".
FAILED_TASK = re.compile(r"^> Task :(\S+) FAILED")


def _failed_task_excerpts(lines: list[str], tail_from: int, limit: int = 40) -> list[str]:
    # Gradle prints a task's output first and its `> Task :x FAILED` header after it, so the finding
    # is the run of lines between the previous `> Task :` line and that header (its last [limit]).
    out = []
    start = 0
    for n, line in enumerate(lines[:tail_from]):
        m = FAILED_TASK.match(line)
        if m:
            body = [l for l in lines[start:n] if l.strip()][-limit:]
            out.append(f"\nWhat :{m.group(1)} printed when it failed:\n" + "\n".join([*body, line]))
        if line.startswith("> Task :"):
            start = n + 1
    return out


def fixer_context_text(members: list[dict], main_sha: str, wt: Path, log_lines: list[str], failures_file: Path,
                       failures: str | None, ledger: list[dict], subject=lambda m: m.get("subject", "")) -> str:
    """The context after FIXER_PROMPT, from the round's log lines and the ledger as they stand.
    tools/field_fixer_bench.py replays past rounds through this with both cut at the round's time."""
    parts = [f"main before this round: {main_sha}\n\nBranches in the round, each merged as its own commit:"]
    for m in members:
        stat = _git(wt, "diff", "--stat=120", f"{main_sha}...{m['sha']}", check=False)
        commits = _git(wt, "log", "--oneline", "-n", "15", f"{main_sha}..{m['sha']}", check=False)
        # Measured 2026-10-29 (tools/field_fixer_bench.py): AI4 declined real fixups because it judged
        # the branch by `git show <tip>` alone and found the culprit lines in an earlier commit of it.
        parts.append(f"\n## {m['branch']} ({m['sha'][:9]}, by {m['by']})\n{subject(m) or ''}\n{stat}\n"
                     f"Its commits (the branch is all of them, not only the tip; its whole change is "
                     f"`git diff {main_sha[:12]}...{m['sha'][:12]}`):\n{commits}")
    if failures:
        parts.append(f"\nFailing tests (first): {failures}")
        if failures_file.exists():
            parts.append(failures_file.read_text(errors="replace")[:6000])
    tail_from = max(0, len(log_lines) - 200)
    parts.extend(_failed_task_excerpts(log_lines, tail_from))
    parts.append("\nThe end of the landing log:\n" + "\n".join(log_lines[tail_from:]))
    ledger = ledger[-8:]
    if ledger:
        parts.append("\nWhat the fixer did on recent reds (for calibration):\n"
                     + "\n".join(f"- {e.get('outcome')}: {e.get('reason', '')}" for e in ledger))
    return "\n".join(parts)


def _fixer_ledger(queue: Path) -> list[dict]:
    try:
        lines = (queue / "fixer.jsonl").read_text().splitlines()
    except OSError:
        return []
    out = []
    for line in lines:
        with contextlib.suppress(json.JSONDecodeError):
            out.append(json.loads(line))
    return out


def _record_fixer(queue: Path, out, **fields) -> None:
    fields = {"finished": _now(), **fields}
    with (queue / "fixer.jsonl").open("a") as f:
        f.write(json.dumps(fields) + "\n")
    out.write(f"land: fixer: {fields.get('outcome')}: {fields.get('reason', '')}\n")
    out.flush()


def _run_fixer(cmd: list[str], prompt: str, wt: Path, env: dict, out) -> str | None:
    """The fixer's whole reply, or None if it overran FIXER_MINUTES (its process group is stopped)."""
    proc = subprocess.Popen(cmd, cwd=wt, env=env, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, text=True, start_new_session=True)
    awake = _hold_awake(proc.pid)
    _CURRENT_BUILD["pgid"] = proc.pid
    try:
        reply, _ = proc.communicate(prompt, timeout=FIXER_MINUTES * 60)
        return reply
    except subprocess.TimeoutExpired:
        _stop_group(proc.pid)
        proc.communicate()
        return None
    finally:
        _CURRENT_BUILD.pop("pgid", None)
        if awake is not None and awake.poll() is None:
            awake.terminate()
        out.flush()


def _fixer_verdict(reply: str) -> dict | None:
    for line in reversed(reply.splitlines()):
        if line.strip().startswith(FIXER_VERDICT):
            with contextlib.suppress(json.JSONDecodeError):
                verdict = json.loads(line.strip()[len(FIXER_VERDICT):])
                return verdict if isinstance(verdict, dict) else None
    return None


def _fixup_problem(wt: Path, base: str) -> str | None:
    """Why the staged edit is not acceptable as a fixup, or None."""
    status = _git(wt, "diff", "--cached", "--name-status", base, check=False).splitlines()
    if not status:
        return "it changed nothing"
    paths = [line.split("\t")[-1] for line in status]
    if any(line.startswith("D") for line in status):
        return "it deletes a file"
    denied = [p for p in paths if FIXUP_DENIED_PATHS.search(p)]
    if denied:
        return f"it edits {', '.join(denied)}, which a fixup may not touch"
    if len(paths) > FIXUP_MAX_FILES:
        return f"it touches {len(paths)} files (at most {FIXUP_MAX_FILES})"
    lines = 0
    for row in _git(wt, "diff", "--cached", "--numstat", base, check=False).splitlines():
        added, removed = row.split("\t")[:2]
        lines += int(added) if added.isdigit() else FIXUP_MAX_LINES
        lines += int(removed) if removed.isdigit() else 0
    if lines > FIXUP_MAX_LINES:
        return f"it changes {lines} lines (at most {FIXUP_MAX_LINES})"
    diff = _git(wt, "diff", "--cached", "-U0", base, check=False)
    if any(FIXUP_DENIED_ADDED.search(l) for l in diff.splitlines() if l.startswith("+") and not l.startswith("+++")):
        return "it disables or skips a test"
    return None


def _try_fixer(members: list[dict], main_sha: str, wt: Path, queue: Path, log: Path, failures: str | None,
               env: dict, out) -> tuple[dict, str] | None:
    """Give the fixer one go at the red tree in [wt]. On an accepted fix returns (culprit item, the
    fixup commit on the culprit's tip, also at refs/heads/fixup/<branch>); otherwise None, with the
    fixer's reason in the log and the ledger. The caller resets [wt] either way."""
    # One attempt per item: the bisect rounds after a decline would only ask the same question again.
    eligible = [m for m in members if not _is_pull(m) and not m.get("fixer_tried")]
    cmd = _fixer_command() if FIXER != "off" else None
    if not eligible or cmd is None:
        return None
    for m in eligible:
        m["fixer_tried"] = True
    # The failed tree, regeneration output included, as a scratch commit on the lander's own branch:
    # whatever the fixer changes is then exactly the diff against it. Plumbing, so no hook runs.
    _git(wt, "add", "-A")
    base = _git(wt, "commit-tree", _git(wt, "write-tree"), "-p", "HEAD", "-m", "lander: the tree that failed")
    _git(wt, "update-ref", "HEAD", base)
    names = ", ".join(m["branch"] for m in eligible)
    out.write(f"\nland: {_now()} red; asking the fixer (up to {FIXER_MINUTES:.0f} min) about {names}\n")
    out.flush()
    prompt = FIXER_PROMPT.format(max_files=FIXUP_MAX_FILES, max_lines=FIXUP_MAX_LINES, verdict=FIXER_VERDICT)
    reply = _run_fixer(cmd, prompt + _fixer_context(eligible, main_sha, wt, log, failures, queue), wt, env, out)
    if reply is None:
        _record_fixer(queue, out, outcome="timeout", reason=f"no verdict within {FIXER_MINUTES:.0f} min", branches=names)
        return None
    out.write("land: fixer reply:\n" + "\n".join("  | " + l for l in reply.splitlines()[-40:]) + "\n")
    verdict = _fixer_verdict(reply) or {}
    reason = " ".join(str(verdict.get("reason") or "no verdict line").split())[:300]
    culprit = next((m for m in eligible if m["branch"] == verdict.get("culprit")), None)
    for m in eligible:
        m["fixer_note"] = reason
    if verdict.get("verdict") != "fix":
        _record_fixer(queue, out, outcome="declined", reason=reason, branches=names)
        return None
    if _git(wt, "rev-parse", "HEAD") != base:
        _record_fixer(queue, out, outcome="rejected", reason=f"it moved HEAD itself ({reason})", branches=names)
        return None
    if culprit is None:
        _record_fixer(queue, out, outcome="rejected", reason=f"culprit {verdict.get('culprit')!r} is not in the round ({reason})", branches=names)
        return None
    _git(wt, "add", "-A")
    problem = _fixup_problem(wt, base)
    if problem:
        _record_fixer(queue, out, outcome="rejected", reason=f"{problem} ({reason})", branch=culprit["branch"])
        return None
    files = _git(wt, "diff", "--cached", "--name-only", base).split()
    fix = _git(wt, "commit-tree", _git(wt, "write-tree"), "-p", base, "-m", "lander fixer edit")
    # The same edit on the culprit's own tip: a three-way merge in the object store, nothing checked out.
    merged = subprocess.run(["git", "merge-tree", "--write-tree", f"--merge-base={base}", culprit["sha"], fix],
                            cwd=wt, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if merged.returncode != 0:
        _record_fixer(queue, out, outcome="rejected", branch=culprit["branch"],
                      reason=f"the fix does not apply to {culprit['branch']} on its own, so it is not that branch's alone ({reason})")
        return None
    message = (f"Lander fixup: {reason}\n\nMade by the landing queue's fixer ({field_agent.describe(use='lander.fixer')}) when {log.stem} went red;\n"
               f"the full guard ran again on it before landing.\n\n"
               f"Lander-Fixup: {culprit['id']} {culprit['sha'][:12]}\n")
    fixer_env = {**env, "GIT_AUTHOR_NAME": "Field lander fixer", "GIT_AUTHOR_EMAIL": "lander-fixer@field.invalid"}
    tip = subprocess.run(["git", "commit-tree", merged.stdout.split()[0], "-p", culprit["sha"], "-m", message],
                         cwd=wt, env=fixer_env, check=True, stdout=subprocess.PIPE, text=True).stdout.strip()
    _git(wt, "update-ref", f"refs/heads/fixup/{culprit['branch']}", tip)
    _record_fixer(queue, out, outcome="fixed", reason=reason, branch=culprit["branch"], item=culprit["id"],
                  files=files, sha=tip)
    return culprit, tip


def _land_batch(items: list[dict], primary: Path, wt: Path, queue: Path, bisecting: int | None) -> str:
    """Land [items] together: one merge commit each, then one regeneration and one guard for all.

    Returns "green" (everything that could land did), "red" (the combined guard failed with more
    than one branch in it: all of them are back in the queue and the caller halves the batch), or
    "bounced" (a single branch failed on its own and has been bounced).
    """
    batch_id = f"batch-{dt.datetime.now().strftime('%Y%m%d-%H%M%S-%f')}"
    log = queue / "logs" / f"{batch_id}.log"
    for item in items:
        item.update(log=str(log), started=_now(), batch=batch_id, batch_size=len(items))
        _move(queue, item, PENDING)
    live = []
    for item in items:
        if _ok(primary, "cat-file", "-e", f"{item['sha']}^{{commit}}"):
            live.append(item)
        else:
            item.update(reason="its commit no longer exists", finished=_now())
            _bounce(queue, item)
    env = {**os.environ, "PYTHONUNBUFFERED": "1"}
    gradle_home = _lander_gradle_home()
    if gradle_home:
        env["GRADLE_USER_HOME"] = str(gradle_home)
        # The lander is served first by the machine-wide load slots (tools/machine_loads.py).
        env["AFIELD_LOAD_PRIORITY"] = "0"

    for _attempt in range(MAX_MAIN_RACES):
        main_sha = _git(primary, "rev-parse", "refs/heads/main")
        todo = []
        for item in live:
            if _ok(primary, "merge-base", "--is-ancestor", item["sha"], main_sha):
                item.update(landed_as=main_sha, finished=_now(), reason="already on main")
                _move(queue, item, LANDED)
            else:
                todo.append(item)
        if not todo:
            return "green"
        _reset(wt, main_sha)
        round_started = time.time()
        members: list[dict] = []
        with log.open("a") as out:
            out.write(f"\n=== {_now()} {batch_id}: {len(todo)} branch(es) onto main {main_sha}"
                      + (f" (bisecting a red batch of {bisecting})" if bisecting else "") + "\n")
            for item in todo:
                out.write(f"merge_regen: merging {item['branch']} {item['sha'][:9]}\n")
                out.flush()
                subprocess.run(["git", "merge", "--no-ff", "--no-commit", item["sha"]], cwd=wt, stdout=out,
                               stderr=subprocess.STDOUT, env=env)
                conflicts = _git(wt, "diff", "--name-only", "--diff-filter=U", check=False).split()
                merging = _ok(wt, "rev-parse", "-q", "--verify", "MERGE_HEAD")
                if conflicts or not merging:
                    if merging:
                        _git(wt, "merge", "--abort", check=False)
                    files = ", ".join(conflicts) or "see the log"
                    if members:
                        # It may only conflict with a batch member that has yet to pass the guard; try
                        # it again in a later round rather than blame it for someone else's change.
                        out.write(f"merge_regen: {item['branch']} conflicts with an earlier branch in this batch ({files}); deferred\n")
                        _requeue(queue, item, f"deferred: conflicted with {', '.join(m['branch'] for m in members)} in {batch_id}")
                    else:
                        item.update(reason=f"merge conflict with main: {files}", finished=_now())
                        _bounce(queue, item)
                    continue
                # A publication's catalog entry and captured files must come from one side, or the
                # sync recaptures every publication (tools/publication_merge.py says why).
                if (wt / "tools/publication_merge.py").is_file():
                    subprocess.run([sys.executable, str(wt / "tools/publication_merge.py")], cwd=wt, stdout=out,
                                   stderr=subprocess.STDOUT, env=env)
                subprocess.run(["git", "commit", "-q", "-m", _message(item)], cwd=wt, stdout=out, stderr=subprocess.STDOUT, env=env)
                item["merged_as"] = _git(wt, "rev-parse", "HEAD")
                members.append(item)
            if not members:
                return "green"
            names = "\n".join(f"- {m['branch']} ({m['id']})" for m in members)
            out.write(f"merge_regen: one regeneration and one guard for {len(members)} branch(es)\n")
            out.flush()
            guard_from = log.stat().st_size
            code = _run_watched(
                [sys.executable, str(wt / "tools/merge_regen.py"), "--regen-since", main_sha,
                 "-m", f"Regenerate generated artifacts after landing {len(members)} branch(es)\n\n{names}"],
                wt, env, log, out,
            )
        if code is None:
            # Wedged, which says nothing about the branches. Retry the round once; a second
            # wedge bounces them, so a build that always hangs cannot hold the queue forever.
            _reset(wt, main_sha)
            for item in members:
                item["watchdog"] = item.get("watchdog", 0) + 1
                if item["watchdog"] >= 2:
                    item.update(reason=f"the landing build went silent for {WATCHDOG_MINUTES:.0f} min twice "
                                       f"(watchdog); see the log", finished=_now())
                    _bounce(queue, item)
                else:
                    _requeue(queue, item, f"{batch_id}: watchdog stopped a build silent for {WATCHDOG_MINUTES:.0f} min; retrying")
            return "blocked"
        if code == MACHINE_STATE_EXIT:
            failures = _collect_failures(wt, round_started, log)
            _reset(wt, main_sha)
            for item in members:
                item["machine_retries"] = item.get("machine_retries", 0) + 1
                if item["machine_retries"] >= MAX_MACHINE_RETRIES:
                    item.update(reason=f"machine state {MAX_MACHINE_RETRIES} times running, in documents no branch "
                                       f"in the batch changes: {failures or _first_error(log)}", finished=_now())
                    _bounce(queue, item)
                else:
                    _requeue(queue, item, f"{batch_id}: machine state in untouched documents "
                                          f"({failures or 'see the log'}); retrying")
            return "blocked"
        if code != 0:
            failures = _collect_failures(wt, round_started, log)
            with log.open("rb") as f:
                f.seek(guard_from)
                guard_text = f.read().decode(errors="replace")
            plan = (main_red_plan(_round_failures(wt, round_started), guard_text)
                    if "merge_regen: a guard failed on the batch" in guard_text else None)
            if plan:
                tip = _git(wt, "rev-parse", "HEAD")  # merge_regen committed the regeneration before its guard
                with log.open("a") as out:
                    red_on_main = _red_on_main(wt, main_sha, plan, env, log, out)
                if red_on_main:
                    red = failures or _first_error(log)
                    _record_event(queue, "main-red", sha=main_sha, failures=red, log=str(log))
                    why = _fast_forward_main(primary, main_sha, tip)
                    if why is None:
                        for item in members:
                            item.update(landed_as=item["merged_as"], finished=_now(),
                                        main_red=f"main {main_sha[:9]} was already red on this: {red}")
                            _move(queue, item, LANDED)
                        return "green"
                    for item in members:
                        _requeue(queue, item, f"{batch_id}: red only where main already is; {why}; retrying")
                    return "blocked"
                _git(wt, "checkout", "-q", "--force", "-B", LANDER_BRANCH, tip)  # back to the batch for the fixer
            with log.open("a") as out:
                fixed = _try_fixer(members, main_sha, wt, queue, log, failures, env, out)
            _reset(wt, main_sha)
            if fixed:
                culprit, tip = fixed
                culprit["fixup"] = {"sha": tip, "branch": f"fixup/{culprit['branch']}", "from": culprit["sha"],
                                    "reason": culprit.get("fixer_note", "")}
                culprit["sha"] = tip
                for item in members:
                    item.pop("fixer_note", None)
                    _requeue(queue, item, f"red {batch_id}; the fixer committed {tip[:9]} on fixup/{culprit['branch']}; "
                                          f"the round goes again with the full guard")
                return "fixed"
            if len(members) == 1:
                item = members[0]
                found = f" (found by bisecting a red batch of {bisecting})" if bisecting else ""
                note = f"; fixer: {item.pop('fixer_note')}" if item.get("fixer_note") else ""
                item.update(reason=(failures or _first_error(log)) + found + note, finished=_now())
                _bounce(queue, item)
                return "bounced"
            for item in members:
                _requeue(queue, item, f"in red {batch_id} of {len(members)}; bisecting")
            return "red"
        new = _git(wt, "rev-parse", "HEAD")
        why = _fast_forward_main(primary, main_sha, new)
        if why is None:
            for item in members:
                item.update(landed_as=item["merged_as"], finished=_now())
            if any(item.get("push") for item in members):
                with log.open("a") as out:
                    pushed = _push_main(primary, new, out)
                for item in members:
                    if item.get("push"):
                        item.update(pushed_as=new) if pushed is None else item.update(push_error=pushed)
            for item in members:
                _move(queue, item, LANDED)
            return "green"
        if why != "main moved":
            # Someone made an edit in main's checkout during the round. The branches are fine; they
            # wait (the next poll marks exactly which are blocked, and by which files). A refusal the
            # pre-check cannot explain must not loop forever, so the third one bounces.
            for item in members:
                item["ff_refusals"] = item.get("ff_refusals", 0) + 1
                if item["ff_refusals"] >= 3:
                    item.update(reason=why, finished=_now())
                    _bounce(queue, item)
                else:
                    _requeue(queue, item, f"{batch_id}: {why}")
            return "blocked"
        with log.open("a") as out:
            out.write("main moved during the landing; starting again on the new main\n")
        live = members
    for item in live:
        _requeue(queue, item, f"main moved under the lander {MAX_MAIN_RACES} times")
    return "green"


# What the docs build reads from the working tree rather than from a commit: the source mirror
# (`generateSourcePages`) walks every `.kt` under src/, tracked or not, and the site is built from
# public/docs. The committed reference pages cite source lines as of HEAD, so a build over uncommitted
# edits installs source pages whose line anchors no longer match those citations, and the link check
# fails on links that are fine on main (20261022-111619-doc: 116 `#L` anchors, all into files edited
# but not committed).
DOC_BUILD_INPUTS = ("src", "public/docs")


def _dirty_doc_inputs(checkout: Path) -> list[str]:
    """Paths under DOC_BUILD_INPUTS that differ from HEAD: modified, staged, or untracked and not ignored."""
    changed = _git(checkout, "diff", "--name-only", "HEAD", "--", *DOC_BUILD_INPUTS, check=False).splitlines()
    untracked = _git(checkout, "ls-files", "--others", "--exclude-standard", "--", *DOC_BUILD_INPUTS, check=False).splitlines()
    return sorted({p for p in changed + untracked if p})


def _dirty_doc_reason(checkout: Path, dirty: list[str]) -> str:
    shown = ", ".join(dirty[:5]) + (f" and {len(dirty) - 5} more" if len(dirty) > 5 else "")
    return (f"{checkout} has {len(dirty)} uncommitted change(s) under {' or '.join(DOC_BUILD_INPUTS)} that the docs "
            f"build would read ({shown}); commit or set them aside, then queue `land.py doc` again")


def _covering_doc(queue: Path, item: dict, head: str) -> dict | None:
    """A docs build of this checkout that was already running when [item] was queued, built [head],
    and succeeded. Nothing lands between two docs items, so [item] would build the same site again."""
    queued = _when(item.get("enqueued"))
    if queued is None:
        return None
    for done in _items(queue, LANDED):
        start, end = _when(done.get("started")), _when(done.get("finished"))
        if (_is_doc(done) and done["checkout"] == item["checkout"] and done.get("built_from") == head
                and start is not None and end is not None and start <= queued <= end):
            return done
    return None


def _main_deferrals(primary: Path) -> int:
    """How many publications main's catalog has deferred to the catch-up."""
    try:
        return len(json.loads(_git(primary, "show", f"refs/heads/main:{CATALOG}", check=False) or "{}").get("deferred", {}))
    except json.JSONDecodeError:
        return 0


def _catch_up_publications(primary: Path, wt: Path, queue: Path) -> str:
    """Recapture up to CATCH_UP_PAGES deferred publications on main and fast-forward main to the result.

    Returns "more" when a chunk landed and deferred pages are left to try, "done" when there is
    nothing (more) to do on this main, and "failed" when the catch-up or its check failed; the caller
    waits for main to move before trying again after "done" or "failed"."""
    if not _main_deferrals(primary):
        return "done"
    main_sha = _git(primary, "rev-parse", "refs/heads/main")
    log = queue / "logs" / f"catchup-{dt.datetime.now().strftime('%Y%m%d-%H%M%S')}.log"
    record = queue / CATCHUP_FILE
    record.write_text(json.dumps({"started": _now(), "log": str(log), "main": main_sha,
                                  "deferred": _main_deferrals(primary)}) + "\n")
    env = {**os.environ, "PYTHONUNBUFFERED": "1"}
    if gradle_home := _lander_gradle_home():
        env["GRADLE_USER_HOME"] = str(gradle_home)
        # The lander is served first by the machine-wide load slots (tools/machine_loads.py).
        env["AFIELD_LOAD_PRIORITY"] = "0"
    try:
        _reset(wt, main_sha)
        script = wt / "tools/docs_publications.py"
        with log.open("w") as out:
            out.write(f"=== {_now()} publication catch-up on main {main_sha[:9]}: up to {CATCH_UP_PAGES} page(s)\n")
            out.flush()
            code = _run_watched([sys.executable, str(script), "catch-up", "--limit", str(CATCH_UP_PAGES)], wt, env, log, out)
            try:
                summary = json.loads((wt / "build/docs-publications-catch-up.json").read_text())
            except (OSError, json.JSONDecodeError):
                summary = {}
            changed = _git(wt, "status", "--porcelain", "--", "public/docs/assets/web_publications", check=False)
            if code != 0:
                out.write(f"land: catch-up {'went silent' if code is None else f'exited {code}'}; main unchanged\n")
                _record_event(queue, "catch-up", main=main_sha, error=_first_error(log), log=str(log))
                return "failed"
            if not changed:
                return "done"
            out.write("land: checking the catalog before committing\n")
            out.flush()
            if subprocess.run([sys.executable, str(script), "check"], cwd=wt, stdout=out, stderr=subprocess.STDOUT, env=env).returncode:
                _record_event(queue, "catch-up", main=main_sha, error="docs_publications.py check failed", log=str(log))
                return "failed"
            done = summary.get("recaptured", [])
            message = (f"Publication catch-up: recaptured {len(done)} page(s), {summary.get('remaining', '?')} still deferred\n\n"
                       + "".join(f"- {name}\n" for name in done)
                       + ("".join(f"- failed: {name}\n" for name in summary.get("failed", []))))
            _git(wt, "add", "-A", "--", "public/docs/assets/web_publications")
            subprocess.run(["git", "commit", "-q", "-m", message], cwd=wt, stdout=out, stderr=subprocess.STDOUT, env=env)
            new = _git(wt, "rev-parse", "HEAD")
            why = _fast_forward_main(primary, main_sha, new) if new != main_sha else "nothing committed"
            out.write(f"land: catch-up {'landed ' + new[:9] if why is None else 'not landed: ' + why}\n")
        _record_event(queue, "catch-up", main=main_sha, sha=new if why is None else None, recaptured=len(done),
                      failed=len(summary.get("failed", [])), remaining=summary.get("remaining"), error=why, log=str(log))
        if why is not None:
            return "failed"
        return "more" if summary.get("retryable") else "done"
    finally:
        record.unlink(missing_ok=True)


def _catch_up_line(queue: Path, primary: Path) -> str | None:
    """What the catch-up is doing, or how many publications wait for it; None when neither."""
    try:
        info = json.loads((queue / CATCHUP_FILE).read_text())
        return (f"catch-up  recapturing deferred publications ({info.get('deferred', '?')} deferred on main) for "
                f"{_span(_since(info.get('started')))}; a landing waits for this chunk only\n         log: {info.get('log')}")
    except (OSError, json.JSONDecodeError):
        pass
    deferred = _main_deferrals(primary)
    if deferred:
        last = (_events(queue, "catch-up") or [{}])[-1]
        tail = f"; last catch-up: {last['error']}" if last.get("error") else ""
        return f"deferred {deferred} publication(s) keep their previous capture until the idle catch-up{tail}"
    return None


def _run_doc(item: dict, primary: Path, queue: Path) -> None:
    """Build the served checkout after earlier queue items, without changing Git history."""
    checkout = Path(item["checkout"])
    log = queue / "logs" / f"{item['id']}.log"
    item.update(started=_now(), log=str(log))
    _move(queue, item, PENDING)
    holder = _main_holder(primary)
    if holder is None or holder.resolve() != checkout.resolve():
        item.update(reason="the checkout holding main changed; queue a new doc item for the current checkout", finished=_now())
        _move(queue, item, BOUNCED)
        return
    # Asked for while the previous build was running, with main unchanged since: that build answers it.
    # A request made after a build finished is honoured, even for the same commit.
    head = _git(checkout, "rev-parse", "HEAD")
    if covering := _covering_doc(queue, item, head):
        item.update(built_from=head, log=covering.get("log", str(log)), coalesced_into=covering["id"], finished=_now())
        _move(queue, item, LANDED)
        return
    script = checkout / "tools" / "build_zensical_docs.py"
    if not script.is_file():
        item.update(reason=f"docs builder missing in {checkout}", finished=_now())
        _move(queue, item, BOUNCED)
        return
    # Refuse rather than build a site that is neither main nor the working tree. Checked here, at the
    # item's turn, because the tree it would build is the one on disk now, not at enqueue time.
    if dirty := _dirty_doc_inputs(checkout):
        item.update(reason=_dirty_doc_reason(checkout, dirty), finished=_now())
        _move(queue, item, BOUNCED)
        return
    item["built_from"] = _git(checkout, "rev-parse", "HEAD")
    _move(queue, item, PENDING)
    env = {**os.environ, "FIELD_DOCS_RUNNER_MODE": "never", "PYTHONUNBUFFERED": "1"}
    with log.open("w") as out:
        out.write(f"land: building local docs in {checkout} from main {item['built_from'][:9]}\n")
        out.flush()
        # The builder stops a wedged zensical itself within minutes (FIELD_DOCS_ZENSICAL_STALL_SEC),
        # refuses a site missing pages, and only then replaces public/field4/; --gate-site-links makes
        # a failing link check fail the job too, so "built" means a site that was checked.
        code = _run_watched([sys.executable, str(script), "--gate-site-links"], checkout, env, log, out)
    if code == 0:
        item["finished"] = _now()
        _move(queue, item, LANDED)
    else:
        item.update(reason=(f"docs build went silent for {WATCHDOG_MINUTES:.0f} min" if code is None else _first_error(log)), finished=_now())
        _move(queue, item, BOUNCED)


def cmd_run(args: argparse.Namespace) -> int:
    here = Path.cwd()
    primary = _primary(here)
    queue = _queue_dir(here)
    lock_file = (queue / "lander.lock").open("w")
    try:
        fcntl.flock(lock_file, fcntl.LOCK_EX | fcntl.LOCK_NB)
    except BlockingIOError:
        print("land: another lander is already running for this clone", file=sys.stderr)
        return 2
    try:
        if not _git(primary, "config", "--get", "merge.field-generated.driver", check=False):
            print("land: run `uv run python tools/install_git_hooks.py` first (merge driver missing)", file=sys.stderr)
            return 2
        wt = _lander_worktree(primary, args.worktree)
        via = "launchd" if os.environ.get("XPC_SERVICE_NAME", "").startswith("com.field") else (
            "a terminal" if sys.stdin.isatty() else "a background process")
        (queue / "lander.json").write_text(json.dumps(
            {"pid": os.getpid(), "started": _now(), "once": args.once, "via": via, "worktree": str(wt)}) + "\n")
        _stop_orphaned_build(queue)

        def stop(signum, _frame):
            # launchd's kickstart -k and bootout send SIGTERM. Take the build down with us, or it
            # keeps running under the next lander.
            pgid = _CURRENT_BUILD.get("pgid")
            if pgid:
                print(f"land: signal {signum}; stopping the running build (process group {pgid})", flush=True)
                _stop_group(pgid)
                (queue / "build.json").unlink(missing_ok=True)
            raise SystemExit(128 + signum)

        signal.signal(signal.SIGTERM, stop)
        signal.signal(signal.SIGINT, stop)
        print(f"land: lander up in {wt}; queue {queue}", flush=True)
        limit, bisecting, suspects = args.batch, None, set()
        catch_up_seen = None
        while True:
            pending = _items(queue, PENDING)
            # A docs item is an exact boundary. Later landings cannot pass it, and it cannot
            # pass an earlier landing that is waiting on edits in main's checkout.
            doc_index = next((n for n, item in enumerate(pending) if _is_doc(item)), None)
            before_doc = pending[:doc_index] if doc_index is not None else pending
            ready = []
            for item in before_doc:
                blocking = _blocking_edits(primary, item)
                if blocking:
                    if item.get("blocked", {}).get("files") != blocking:
                        item["blocked"] = {"files": blocking, "since": item.get("blocked", {}).get("since", _now()),
                                           "where": str(_main_holder(primary))}
                        _move(queue, item, PENDING)
                elif item.get("blocked"):
                    item.pop("blocked")
                    _move(queue, item, PENDING)
                    ready.append(item)
                else:
                    ready.append(item)
            if ready:
                batch = ready[:limit]
                wt = _lander_worktree(primary, args.worktree)  # re-created if something removed it
                print(f"land: {_now()} landing {len(batch)}: " + ", ".join(i["branch"] for i in batch), flush=True)
                result = _land_batch(batch, primary, wt, queue, bisecting)
                if result in ("blocked", "fixed"):
                    continue
                if result == "red":
                    # Halve and retry from the oldest. Each round builds on the current main, so a pair
                    # that only breaks together is caught too: the earlier lands, the later fails on it.
                    if not suspects:
                        bisecting, suspects = len(batch), {item["id"] for item in batch}
                    limit = max(1, len(batch) // 2)
                else:
                    # Keep halving through the rest of the red batch; back to full batches once every
                    # branch that was in it has landed or bounced (or the red was a flake).
                    suspects -= {item["id"] for item in batch if (_find(queue, item["id"]) or (PENDING,))[0] != PENDING}
                    if not suspects:
                        limit, bisecting = args.batch, None
                for item in batch:
                    state, done = _find(queue, item["id"]) or ("?", item)
                    print(_describe(state, done, queue), flush=True)
                continue
            if doc_index == 0:
                item = pending[0]
                # Docs items back to back (queued before enqueue-time joining, or brought together by a
                # branch between them bouncing) would build the same tree: one build answers them all.
                joined = []
                for other in pending[1:]:
                    if not _is_doc(other) or other["checkout"] != item["checkout"]:
                        break
                    joined.append(other)
                print(f"land: {_now()} building docs in {item['checkout']}"
                      + (f" (also for {', '.join(o['id'] for o in joined)})" if joined else ""), flush=True)
                _run_doc(item, primary, queue)
                state, done = _find(queue, item["id"]) or ("?", item)
                print(_describe(state, done, queue), flush=True)
                if state in (LANDED, BOUNCED):
                    for other in joined:
                        other.update({k: done[k] for k in ("started", "finished", "log", "built_from", "reason") if k in done},
                                     coalesced_into=item["id"])
                        _move(queue, other, state)
                continue
            if not pending and not args.once:
                head = _git(primary, "rev-parse", "refs/heads/main")
                if catch_up_seen != head:
                    print(f"land: {_now()} queue empty; publication catch-up on main {head[:9]}", flush=True)
                    result = _catch_up_publications(primary, _lander_worktree(primary, args.worktree), queue)
                    print(f"land: catch-up {result}", flush=True)
                    if result != "more":
                        catch_up_seen = _git(primary, "rev-parse", "refs/heads/main")
                    continue
            if args.once and not _items(queue, PENDING):
                return 0
            if args.once:
                print("land: everything left is blocked by uncommitted edits in main's checkout; exiting", flush=True)
                return 0
            time.sleep(POLL_SECONDS)
    finally:
        lock_file.close()


def cmd_precheck(argv: list[str]) -> int:
    # Imported here: it pulls in the guard selection, which the queue commands never need (and which a
    # copy of this script used on its own, as tools/test_docs_notes.py makes, does not have).
    import land_precheck  # noqa: PLC0415

    return land_precheck.main(argv)


def main(argv: list[str] | None = None) -> int:
    argv = sys.argv[1:] if argv is None else argv
    if argv[:1] == ["precheck"]:
        return cmd_precheck(argv[1:])
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    # Dispatched above, before parsing; listed here so `land.py --help` names it.
    sub.add_parser("precheck", help="before enqueue: merge main, run only the guards this diff can trip (minutes)")
    p = sub.add_parser("enqueue", help="queue a branch for landing, then stop")
    p.add_argument("branch", nargs="?", help="default: the current branch")
    p.add_argument("--note", help="one line for the landing commit, e.g. what to look at if it bounces")
    p.add_argument("--push", action="store_true", help="push main to origin once this lands (only if it lands)")
    p.add_argument("--by", help="who is asking (default: $FIELD_LAND_BY, else user @ worktree)")
    p.set_defaults(func=cmd_enqueue)
    p = sub.add_parser("doc", help="queue a local docs build after preceding landings")
    p.set_defaults(func=cmd_doc)
    p = sub.add_parser("status", help="show the queue, or one item (exit 0 landed, 1 bounced, 3 pending)")
    p.add_argument("id", nargs="?")
    p.add_argument("--recent", type=int, default=5)
    p.add_argument("--plain", action="store_true", help="the plain text agents see, even on a terminal")
    p.add_argument("--watch", action="store_true", help="on a terminal, redraw every 2 seconds; q, Esc or ctrl-c quits")
    p.set_defaults(func=cmd_status)
    p = sub.add_parser("bouncy", help="ask the agent about recent bounces nobody followed up (what --watch's b key does)")
    p.add_argument("--hours", type=float, default=12.0, help="how far back to look (default 12)")
    p.add_argument("--context", action="store_true", help="print the context it would send, and do not ask")
    p.set_defaults(func=cmd_bouncy)
    p = sub.add_parser("huh", help="ask the agent what is going on with the queue (what --watch's h key does)")
    p.add_argument("--context", action="store_true", help="print the context it would send, and do not ask")
    p.set_defaults(func=cmd_huh)
    p = sub.add_parser("sync", help="fetch origin/main and land it through the queue (--push: push main after)")
    p.add_argument("--push", action="store_true", help="push main to origin once it has landed")
    p.add_argument("--by", help="who is asking (default: $FIELD_LAND_BY, else user @ worktree)")
    p.set_defaults(func=cmd_sync)
    p = sub.add_parser("mine", help="every landing attempt for this branch, newest first (exit 1 if it bounced)")
    p.add_argument("branch", nargs="?", help="default: the current branch")
    p.set_defaults(func=cmd_mine)
    p = sub.add_parser("retract", help="take a queued item back out before the lander starts it")
    p.add_argument("target", nargs="?", help="an item id, or a branch (all its waiting items); default: the current branch")
    p.add_argument("--by", help="who is asking (default: $FIELD_LAND_BY, else user @ worktree)")
    p.set_defaults(func=cmd_retract)
    p = sub.add_parser("wait", help="block until an item lands (exit 0) or bounces (exit 1), saying each change on the way")
    p.add_argument("id")
    p.add_argument("--timeout", type=float, default=None, metavar="SECONDS",
                   help="give up after this long with exit 3 (still pending); run it again to keep waiting")
    p.set_defaults(func=cmd_wait)
    p = sub.add_parser("run", help="the lander: drain the queue onto main, one item at a time")
    p.add_argument("--once", action="store_true", help="drain the queue and exit instead of polling")
    p.add_argument("--batch", type=int, default=int(os.environ.get("FIELD_LAND_BATCH", "8")),
                   help="most branches landed together, sharing one regeneration and one guard "
                        "(default $FIELD_LAND_BATCH or 8; 1 lands them one at a time)")
    p.add_argument("--worktree", help="the lander's own worktree (default: <primary>-worktrees/lander)")
    p.set_defaults(func=cmd_run)
    args = parser.parse_args(argv)
    return args.func(args)


if __name__ == "__main__":
    raise SystemExit(main())
