#!/usr/bin/env python3
"""Stop this checkout's JVMs, and nobody else's: what `./gradlew --stop` does in this repo.

Plain `gradle --stop` stops every daemon on the Gradle user home, and every worktree of this repo
shares `~/.gradle`. On 2026-12-03 one `--stop` in a stale worktree printed "13 Daemons stopped"
and killed five other worktrees' live builds, their box-code guards and the Fields they had
started. `gradlew` sends `--stop` here instead (`AFIELD_GRADLE_STOP_ALL=1` keeps Gradle's own).

A JVM is this checkout's when its working directory, or a path on its command line, is inside
this checkout and not inside another worktree nested in it (`~/field4/.claude/worktrees/...`).
A Gradle daemon started here can later run another worktree's build; one with files open in
another worktree is left running and named. The Kotlin compile daemon is shared by every
checkout and is never this checkout's. Stopping is SIGTERM, which runs a JVM's shutdown hooks
(Field saves its documents); `--force` follows with SIGKILL for whatever is still there after
the wait.

    python3 tools/gradle_stop_here.py [--checkout PATH] [--dry-run] [--force] [--wait SECONDS]
"""

from __future__ import annotations

import argparse
import os
import re
import signal
import subprocess
import sys
import time
from pathlib import Path

PATHS_IN_ARGS = re.compile(r"(/[^\s:=\"']+)")


def worktrees(checkout: Path) -> list[Path]:
    """Every registered worktree of the repository, this checkout included."""
    try:
        listing = subprocess.run(["git", "-C", str(checkout), "worktree", "list", "--porcelain"],
                                 capture_output=True, text=True, timeout=30).stdout
    except (OSError, subprocess.TimeoutExpired):
        listing = ""
    found = [Path(line[len("worktree "):]) for line in listing.splitlines() if line.startswith("worktree ")]
    return found or [checkout]


def owner(path: str, trees: list[Path]) -> Path | None:
    """The worktree a path belongs to: the deepest registered worktree that contains it."""
    best = None
    for tree in trees:
        root = str(tree).rstrip("/")
        if path == root or path.startswith(root + "/"):
            if best is None or len(root) > len(str(best)):
                best = tree
    return best


def java_processes() -> list[tuple[int, str]]:
    out = subprocess.run(["ps", "-Ao", "pid=,command="], capture_output=True, text=True).stdout
    found = []
    for line in out.splitlines():
        pid, _, command = line.strip().partition(" ")
        program = command.split(" ", 1)[0]
        if program.endswith("/java") or program == "java":
            found.append((int(pid), command))
    return found


def open_paths(pid: int) -> tuple[str | None, list[str]]:
    """A process's working directory and the paths of its open files (lsof)."""
    try:
        out = subprocess.run(["lsof", "-n", "-P", "-p", str(pid), "-Fn"], capture_output=True, text=True, timeout=30).stdout
    except (OSError, subprocess.TimeoutExpired):
        return None, []
    cwd, paths, fd = None, [], ""
    for line in out.splitlines():
        if line.startswith("f"):
            fd = line[1:]
        elif line.startswith("n"):
            if fd == "cwd":
                cwd = line[1:]
            else:
                paths.append(line[1:])
    return cwd, paths


def kind(command: str) -> str:
    for marker, name in (("GradleDaemon", "Gradle daemon"), ("GradleWorkerMain", "Gradle worker"),
                         ("gradle-wrapper.jar", "Gradle client"), ("KotlinCompileDaemon", "Kotlin compile daemon"),
                         ("kotlin-daemon", "Kotlin compile daemon")):
        if marker in command:
            return name
    main = re.search(r"\s(afield\.[\w.$]+)", command)
    return main.group(1) if main else "JVM"


def classify(checkout: Path, trees: list[Path], command: str, cwd: str | None, paths: list[str]) -> tuple[bool, str]:
    """(stop it?, why): this checkout's own, or the reason it is left alone."""
    here = checkout.resolve()
    if kind(command) == "Kotlin compile daemon":
        return False, "shared by every checkout"
    owners = {owner(p, trees) for p in ([cwd] if cwd else []) + PATHS_IN_ARGS.findall(command)}
    owners.discard(None)
    if here not in {o.resolve() for o in owners}:
        return False, "another checkout's"
    elsewhere = {o for o in (owner(p, trees) for p in paths) if o is not None and o.resolve() != here}
    if elsewhere:
        return False, "this checkout's, but now has files open in " + ", ".join(sorted(str(o) for o in elsewhere))
    return True, "working directory here" if cwd and owner(cwd, trees) and owner(cwd, trees).resolve() == here else "started from here"


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--checkout", type=Path, default=Path(__file__).resolve().parent.parent)
    parser.add_argument("--dry-run", action="store_true", help="say what would be stopped, stop nothing")
    parser.add_argument("--force", action="store_true", help="SIGKILL what SIGTERM did not end within --wait")
    parser.add_argument("--wait", type=float, default=15.0)
    args = parser.parse_args(argv)
    checkout = args.checkout.resolve()
    trees = worktrees(checkout)
    mine, others = [], []
    for pid, command in java_processes():
        if pid == os.getpid():
            continue
        cwd, paths = open_paths(pid)
        stop, why = classify(checkout, trees, command, cwd, paths)
        (mine if stop else others).append((pid, kind(command), why))
    for pid, name, why in others:
        if why.startswith("this checkout's") or name == "Kotlin compile daemon":
            print(f"leaving {pid} ({name}): {why}")
    if not mine:
        print(f"No JVMs of {checkout} are running. ({len(others)} other JVMs left alone.)")
        return 0
    for pid, name, why in mine:
        print(f"{'would stop' if args.dry_run else 'stopping'} {pid} ({name}): {why}")
    if args.dry_run:
        return 0
    for pid, _, _ in mine:
        try:
            os.kill(pid, signal.SIGTERM)
        except ProcessLookupError:
            pass
    deadline = time.monotonic() + args.wait
    alive = [pid for pid, _, _ in mine]
    while alive and time.monotonic() < deadline:
        time.sleep(0.25)
        alive = [pid for pid in alive if _alive(pid)]
    if alive and args.force:
        for pid in alive:
            try:
                os.kill(pid, signal.SIGKILL)
            except ProcessLookupError:
                pass
        alive = []
    print(f"Stopped {len(mine) - len(alive)} of this checkout's JVMs; left {len(others)} belonging to other checkouts."
          + (f" Still running after {args.wait:g}s: {', '.join(map(str, alive))} (--force to SIGKILL)." if alive else ""))
    print("Every daemon on this Gradle home, all worktrees': AFIELD_GRADLE_STOP_ALL=1 ./gradlew --stop")
    return 1 if alive else 0


def _alive(pid: int) -> bool:
    try:
        os.kill(pid, 0)
    except ProcessLookupError:
        return False
    except PermissionError:
        return True
    return True


if __name__ == "__main__":
    sys.exit(main())
