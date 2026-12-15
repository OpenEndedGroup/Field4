#!/usr/bin/env python3
"""Fail on `org.joml` in anything an agent or a box might copy from.

Field removed JOML: its vectors, matrices and `Rectanglef` live in `afield.math.linalg` and keep
JOML's names, which is exactly why a model reading Field code reaches for `org.joml` from memory.
A lesson or example that still says `org.joml` confirms the wrong prior. The canonical graphics
lessons did, in two boxes' imports and in 38 saved preamble lines, and agents kept writing
`import org.joml.Vector3f` about once a week. AGENTS.md had no rule about it; this check is the
rule.

Scans tracked text files (Kotlin, Gradle Kotlin, EDN, Markdown, YAML, GLSL, Java). The few files
that mention JOML on purpose are listed in ALLOWED, each with a reason.

Exit status: 0 clean, 1 violations (listed), 2 when git cannot list the tree.
"""

from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

SUFFIXES = {".kt", ".kts", ".edn", ".md", ".yaml", ".yml", ".glsl", ".java"}
PATTERN = re.compile(r"\borg\.joml\b")

# Exact paths, or a directory prefix ending in "/". Each says why.
ALLOWED: dict[str, str] = {
    "tools/linalg-bench/": "JOML is the benchmark's baseline, by design; it is not a Field dependency",
    "tools/imaging-bench/build.gradle.kts": "compares itself to the linalg bench's JOML baseline in a comment",
    "src/jvmMain/kotlin/afield/runtime/execution/PreambleFailureStopsExecutionTest.kt":
        "uses an org.joml type on purpose to make a preamble fail",
    "dev_docs/stdlib/GENERATED_LINALG_ARCHITECTURE.md": "says there is no org.joml package",
    "tools/check_no_joml.py": "this checker",
    "tools/test_check_no_joml.py": "this checker's tests",
}


def allowed(path: str) -> bool:
    return any(path == key or (key.endswith("/") and path.startswith(key)) for key in ALLOWED)


def tracked_files(repo: Path) -> list[str]:
    out = subprocess.run(["git", "ls-files", "-z"], cwd=repo, capture_output=True, check=True).stdout
    return [p for p in out.decode("utf-8", "replace").split("\0") if p and Path(p).suffix in SUFFIXES]


def violations(repo: Path, paths: list[str]) -> list[str]:
    found: list[str] = []
    for rel in paths:
        if allowed(rel):
            continue
        try:
            text = (repo / rel).read_text(encoding="utf-8", errors="replace")
        except (FileNotFoundError, IsADirectoryError):
            continue  # sparse checkouts and deleted-but-tracked files
        for number, line in enumerate(text.splitlines(), 1):
            if PATTERN.search(line):
                snippet = line.strip()
                hit = PATTERN.search(snippet)
                start = max(0, (hit.start() if hit else 0) - 40)
                found.append(f"{rel}:{number}: {snippet[start:start + 120]}")
    return found


def main() -> int:
    repo = Path(__file__).resolve().parent.parent
    try:
        paths = tracked_files(repo)
    except (OSError, subprocess.CalledProcessError) as exc:
        print(f"check_no_joml: cannot list tracked files: {exc}", file=sys.stderr)
        return 2
    found = violations(repo, paths)
    if found:
        print("org.joml found. Field has no JOML: use the same names from afield.math.linalg "
              "(Vector3f, Matrix4f, Quaternionf, Rectanglef, ...).")
        print("\n".join(found))
        return 1
    print(f"check_no_joml: {len(paths)} tracked text files, no org.joml")
    return 0


if __name__ == "__main__":
    sys.exit(main())
