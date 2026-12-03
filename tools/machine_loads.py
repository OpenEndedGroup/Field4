#!/usr/bin/env python3
"""Machine-wide load slots: one heavy verification at a time on this machine, each with a name.

The per-checkout locks (`.field-backdoor/verification.lock`, `gradle-build.lock`) keep two builds
out of one checkout's outputs; nothing kept five checkouts from running their heaviest guards at
once. On 2026-12-03 five `checkBoxCodeCompiles` JVMs (8 GiB heaps), each in its own worktree and
none of them the lander's, ran beside an 11 GiB Kotlin daemon: 25 GiB in swap, load 150, and
nobody could say whose they were.

A heavy job takes a slot before it starts and gives it back when it ends:

- Gradle builds that ask for a check, test or guard task (settings.gradle.kts, through `hold`);
- the smoke, UI-regression and docs wrappers (`verification_runtime.verification_lock`);
- the lander's guard (it runs Gradle with AFIELD_LOAD_PRIORITY=0, so it goes first).

A slot is an OS lock on `~/.afield/loads/slot-<n>.lock`, released by the kernel if its holder dies,
so it is never stale. The file's text names the holder: what it runs, in which checkout, on which
branch, for which routine or agent session. Waiters write `waiting/<pid>.json` and take free slots
in order of (priority, arrival). `status` lists holders and waiters; the lander's
`status --watch` shows them as "loads".

- AFIELD_MACHINE_SLOTS (default 1) is how many heavy jobs may run at once. Every process reads it
  for itself, so set it where all of them see it (the shell profile), or in ~/.afield/loads/slots.
- AFIELD_MACHINE_SLOT=off skips the slot (a one-off you are watching yourself).
- A job a holder starts carries AFIELD_MACHINE_SLOT_TOKEN and runs inside its parent's slot.

    python3 tools/machine_loads.py status [--json]
    python3 tools/machine_loads.py hold --label TEXT --checkout PATH [--priority N]   # for Gradle
"""

from __future__ import annotations

import argparse
import contextlib
import json
import os
import subprocess
import sys
import threading
import time
import uuid
from pathlib import Path
from typing import Callable, Iterator

TOKEN_ENV = "AFIELD_MACHINE_SLOT_TOKEN"
MODE_ENV = "AFIELD_MACHINE_SLOT"
SLOTS_ENV = "AFIELD_MACHINE_SLOTS"
PRIORITY_ENV = "AFIELD_LOAD_PRIORITY"
DEFAULT_PRIORITY = 5
REPORT_EVERY = 60.0


def loads_dir() -> Path:
    return Path(os.environ.get("AFIELD_LOADS_DIR") or Path.home() / ".afield" / "loads")


def slot_count() -> int:
    raw = os.environ.get(SLOTS_ENV)
    if not raw:
        try:
            raw = (loads_dir() / "slots").read_text().strip()
        except OSError:
            raw = ""
    try:
        return max(1, int(raw))
    except ValueError:
        return 1


def _alive(pid: int) -> bool:
    try:
        os.kill(pid, 0)
    except ProcessLookupError:
        return False
    except PermissionError:
        return True
    return True


def _branch(checkout: Path) -> str:
    """The checkout's branch, read from its HEAD file (no git process)."""
    git = checkout / ".git"
    try:
        if git.is_file():
            git = Path(git.read_text().split("gitdir:", 1)[1].strip())
            if not git.is_absolute():
                git = (checkout / git).resolve()
        head = (git / "HEAD").read_text().strip()
    except (OSError, IndexError):
        return ""
    return head.removeprefix("ref: refs/heads/") if head.startswith("ref: ") else f"(detached {head[:10]})"


def describe(label: str, checkout: Path, *, priority: int | None = None, owner_pid: int | None = None) -> dict:
    """Who a load is, for whoever is waiting on it and for the watch screen."""
    env = os.environ
    if env.get("CLAUDECODE") or env.get("CLAUDE_CODE_ENTRYPOINT"):
        agent = "claude"
    elif any(k.startswith("CODEX_") for k in env):
        agent = "codex"
    else:
        agent = ""
    return {
        "pid": os.getpid(),
        "owner": owner_pid or os.getpid(),
        "label": label,
        "checkout": str(checkout),
        "branch": _branch(checkout),
        "routine": env.get("FIELD_ROUTINE_NAME", ""),
        "agent": agent,
        "lander": env.get(PRIORITY_ENV) == "0",
        "priority": priority if priority is not None else _priority(),
        "since": time.time(),
    }


def _priority() -> int:
    try:
        return int(os.environ.get(PRIORITY_ENV, DEFAULT_PRIORITY))
    except ValueError:
        return DEFAULT_PRIORITY


def name(record: dict) -> str:
    """One line naming a load: "lander · gradle checkPythonTools · claude/x in field4-worktrees/lander"."""
    who = "lander" if record.get("lander") else record.get("routine") or (f"{record['agent']} session" if record.get("agent") else "by hand")
    where = record.get("checkout", "?").replace(str(Path.home()) + "/", "")
    branch = f"{record['branch']} in " if record.get("branch") else ""
    return f"{who} · {record.get('label', '?')} · {branch}{where}"


def _read(path: Path) -> dict | None:
    try:
        return json.loads(path.read_text())
    except (OSError, ValueError):
        return None


def waiters() -> list[dict]:
    """Live waiters in the order they will be served; dead ones' records are removed."""
    found = []
    folder = loads_dir() / "waiting"
    for path in folder.glob("*.json") if folder.is_dir() else []:
        record = _read(path)
        if not record or not _alive(int(record.get("pid", 0))):
            path.unlink(missing_ok=True)
            continue
        found.append(record)
    return sorted(found, key=lambda r: (r.get("priority", DEFAULT_PRIORITY), r.get("since", 0)))


def holders() -> list[dict]:
    """The loads holding a slot now. A slot whose lock is free holds nothing, whatever its text says."""
    import fcntl
    found = []
    folder = loads_dir()
    for path in sorted(folder.glob("slot-*.lock")) if folder.is_dir() else []:
        try:
            with path.open("r") as handle:
                try:
                    fcntl.flock(handle, fcntl.LOCK_SH | fcntl.LOCK_NB)
                except BlockingIOError:
                    record = _read(path)
                    if record:
                        record["slot"] = path.stem
                        found.append(record)
                else:
                    fcntl.flock(handle, fcntl.LOCK_UN)
        except OSError:
            continue
    return found


def _inside_parent_slot() -> bool:
    token = os.environ.get(TOKEN_ENV, "").strip()
    return bool(token) and any(h.get("token") == token for h in holders())


@contextlib.contextmanager
def slot(label: str, checkout: Path, *, priority: int | None = None, owner_pid: int | None = None,
         progress: Callable[[str], None] = print, on_acquired: Callable[[str], None] | None = None) -> Iterator[str | None]:
    """Hold a machine slot for the body; yields its token (None when off, or inside a parent's)."""
    if os.environ.get(MODE_ENV, "").strip().lower() == "off" or os.name == "nt" or _inside_parent_slot():
        yield None
        return
    import fcntl
    folder = loads_dir()
    (folder / "waiting").mkdir(parents=True, exist_ok=True)
    record = describe(label, checkout, priority=priority, owner_pid=owner_pid)
    record["token"] = uuid.uuid4().hex
    waiting = folder / "waiting" / f"{os.getpid()}-{record['token'][:8]}.json"
    waiting.write_text(json.dumps(record))
    handle = None
    started = time.monotonic()
    next_report = started
    try:
        while handle is None:
            count = slot_count()
            queue = waiters()
            mine = next((i for i, w in enumerate(queue) if w.get("token") == record["token"]), 0)
            busy = holders()
            if mine < max(0, count - len(busy)):
                for n in range(count):
                    candidate = (folder / f"slot-{n}.lock").open("a+")
                    try:
                        fcntl.flock(candidate, fcntl.LOCK_EX | fcntl.LOCK_NB)
                    except BlockingIOError:
                        candidate.close()
                        continue
                    handle = candidate
                    break
            if handle is not None:
                break
            now = time.monotonic()
            if now >= next_report:
                held = "; ".join(name(h) for h in busy) or "nobody (a slot is being handed over)"
                ahead = f"; {mine} waiting ahead" if mine else ""
                progress(f"WAIT machine slot: {round((now - started) / 60)} min, held by {held}{ahead}. "
                         f"AFIELD_MACHINE_SLOT=off to run anyway.")
                next_report = now + REPORT_EVERY
            time.sleep(0.5)
        record["since"] = time.time()
        handle.seek(0)
        handle.truncate()
        handle.write(json.dumps(record))
        handle.flush()
        waiting.unlink(missing_ok=True)
        if time.monotonic() - started > 1:
            progress(f"machine slot acquired after {round(time.monotonic() - started)}s; continuing.")
        if on_acquired:
            on_acquired(record["token"])
        previous = os.environ.get(TOKEN_ENV)
        os.environ[TOKEN_ENV] = record["token"]
        try:
            yield record["token"]
        finally:
            if previous is None:
                os.environ.pop(TOKEN_ENV, None)
            else:
                os.environ[TOKEN_ENV] = previous
    finally:
        waiting.unlink(missing_ok=True)
        if handle is not None:
            with contextlib.suppress(OSError):
                handle.seek(0)
                handle.truncate()
                fcntl.flock(handle, fcntl.LOCK_UN)
            handle.close()


# ------------------------------------------------------------------------- what runs outside a slot

_WORKTREES: tuple[float, list[Path]] = (0.0, [])
_OUTSIDE: tuple[float, list[dict]] = (0.0, [])
OUTSIDE_TTL = 10.0


def _worktrees(repo: Path) -> list[Path]:
    """The repository's worktrees, asked of git at most once a minute."""
    global _WORKTREES
    if time.monotonic() - _WORKTREES[0] > 60 or not _WORKTREES[1]:
        try:
            listing = subprocess.run(["git", "-C", str(repo), "worktree", "list", "--porcelain"],
                                     capture_output=True, text=True, timeout=20).stdout
        except (OSError, subprocess.TimeoutExpired):
            listing = ""
        _WORKTREES = (time.monotonic(), [Path(l[9:]) for l in listing.splitlines() if l.startswith("worktree ")])
    return _WORKTREES[1]


def _checkout_of(command: str, trees: list[Path]) -> Path | None:
    best = None
    for tree in trees:
        root = str(tree).rstrip("/")
        if (root + "/") in command or command.endswith(root) or f" {root} " in command:
            if best is None or len(root) > len(str(best)):
                best = tree
    return best


def _kind(command: str) -> str:
    for marker, label in (("KotlinCompileDaemon", "Kotlin compile daemon"), ("kotlin-daemon", "Kotlin compile daemon"),
                          ("kotlin-build-tools", "Kotlin compile daemon"), ("GradleDaemon", "Gradle daemon"),
                          ("GradleWorkerMain", "Gradle worker"), ("BoxCodeCompileGuard", "box-code compile guard"),
                          ("afield.app.server.Server", "Field"), ("CodeUseSemanticSidecar", "code-use sidecar")):
        if marker in command:
            return label
    main = __import__("re").search(r"\s(afield\.[\w.$]+)", command)
    return main.group(1) if main else "JVM"


_CWD: dict[int, str] = {}


def _cwd(pid: int) -> str:
    """A process's working directory (one lsof, remembered per pid: a daemon's cwd does not move)."""
    if pid not in _CWD:
        try:
            out = subprocess.run(["lsof", "-a", "-p", str(pid), "-d", "cwd", "-Fn"], capture_output=True, text=True, timeout=10).stdout
        except (OSError, subprocess.TimeoutExpired):
            out = ""
        _CWD[pid] = next((l[1:] for l in out.splitlines() if l.startswith("n")), "")
    return _CWD[pid]


def _cwd_checkout(pid: int, trees: list[Path]) -> Path | None:
    cwd = _cwd(pid)
    return _checkout_of(cwd + "/", trees) if cwd else None


def outside(repo: Path, min_gib: float = 1.0) -> list[dict]:
    """Large JVMs that hold no slot and run under nothing that does: the loads nobody queued.
    One `ps` every OUTSIDE_TTL seconds, so the watch screen can afford it."""
    global _OUTSIDE
    if time.monotonic() - _OUTSIDE[0] < OUTSIDE_TTL:
        return _OUTSIDE[1]
    try:
        listing = subprocess.run(["ps", "-Ao", "pid=,ppid=,rss=,command="], capture_output=True, text=True, timeout=10).stdout
    except (OSError, subprocess.TimeoutExpired):
        listing = ""
    parent, rows = {}, []
    for line in listing.splitlines():
        parts = line.split(None, 3)
        if len(parts) < 4:
            continue
        pid, ppid, rss, command = int(parts[0]), int(parts[1]), int(parts[2]), parts[3]
        parent[pid] = ppid
        program = command.split(" ", 1)[0]
        if (program.endswith("/java") or program == "java") and rss >= min_gib * 1024 * 1024:
            rows.append((pid, rss, command))
    queued = {int(h.get(k, 0)) for h in holders() for k in ("pid", "owner")}
    trees = _worktrees(repo)
    found = []
    for pid, rss, command in rows:
        chain, cur = set(), pid
        while cur and cur not in chain and cur != 1:
            chain.add(cur)
            cur = parent.get(cur, 0)
        if chain & queued:
            continue
        checkout = _checkout_of(command, trees) or _cwd_checkout(pid, trees)
        kind = _kind(command)
        if checkout is None and "lander-gradle-home" in command + _cwd(pid):
            checkout = Path("the lander")
        found.append({"pid": pid, "gib": rss / 1024 / 1024, "kind": kind,
                      "checkout": str(checkout) if checkout else ("shared by every checkout" if kind == "Kotlin compile daemon" else "?"),
                      "branch": _branch(checkout) if checkout and checkout.is_dir() else ""})
    _OUTSIDE = (time.monotonic(), sorted(found, key=lambda r: -r["gib"]))
    return _OUTSIDE[1]


def cmd_hold(args: argparse.Namespace) -> int:
    """For Gradle: wait for a slot (WAIT lines on stdout), print `ACQUIRED <token>`, then hold it until
    stdin closes (the build ended) or the process that started this one is gone (the daemon died)."""
    parent = os.getppid()
    out = lambda line: (print(line), sys.stdout.flush())  # noqa: E731
    with slot(args.label, Path(args.checkout), priority=args.priority, owner_pid=parent, progress=out,
              on_acquired=lambda token: out(f"ACQUIRED {token}")) as token:
        if token is None:
            out("ACQUIRED -")
        done = threading.Event()
        threading.Thread(target=lambda: (sys.stdin.read(), done.set()), daemon=True).start()
        while not done.wait(1.0):
            if os.getppid() != parent or not _alive(parent):
                break
    return 0


def cmd_status(args: argparse.Namespace) -> int:
    held, waiting = holders(), waiters()
    if args.json:
        print(json.dumps({"slots": slot_count(), "holders": held, "waiting": waiting}, indent=2))
        return 0
    now = time.time()
    print(f"{len(held)} of {slot_count()} machine slot(s) held")
    for h in held:
        print(f"  {round((now - h.get('since', now)) / 60):>3} min  {name(h)}  (pid {h.get('owner')})")
    for w in waiting:
        print(f"  waiting {round((now - w.get('since', now)) / 60):>3} min  {name(w)}  (pid {w.get('owner')})")
    return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    sub = parser.add_subparsers(dest="command", required=True)
    p = sub.add_parser("status", help="who holds a slot and who waits")
    p.add_argument("--json", action="store_true")
    p.set_defaults(run=cmd_status)
    p = sub.add_parser("hold", help="hold a slot for a Gradle build until stdin closes")
    p.add_argument("--label", required=True)
    p.add_argument("--checkout", required=True)
    p.add_argument("--priority", type=int, default=None)
    p.set_defaults(run=cmd_hold)
    args = parser.parse_args(argv)
    return args.run(args)


if __name__ == "__main__":
    sys.exit(main())
