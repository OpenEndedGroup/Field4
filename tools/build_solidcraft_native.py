#!/usr/bin/env python3
"""Build Field's optional SolidCraft bridge from one pinned upstream revision.

The adapter is copied into SolidCraft's workspace so its patched truck crates,
which Cargo does not inherit from a Git dependency, are used by the bridge too.
Nothing from this optional build enters Field's normal compile or check tasks.
"""

from __future__ import annotations

import platform
import re
import shutil
import subprocess
from pathlib import Path


ROOT = Path(__file__).resolve().parent.parent
UPSTREAM = "https://github.com/tangency-labs/solidcraft.git"
# v0.46.2, pinned by commit because a tag can move.
REVISION = "f4990915b4a91c3c82bab0745dd521f95078a2ac"
# That revision's workspace `rust-version`; main() checks the two agree. Ubuntu 26.04's own cargo
# package is 1.93, which is why tools/check_docs_system_prerequisites.py reads this.
RUST_VERSION = "1.95"
SOURCE = ROOT / "build" / "solidcraft-src"
ADAPTER = ROOT / "native" / "field-solidcraft"
STAGED = SOURCE / "crates" / "field4-bridge"
OUTPUT = ROOT / "build" / "native" / "solidcraft"


def run(*argv: str, cwd: Path | None = None) -> str:
    print("+", " ".join(argv), flush=True)
    return subprocess.check_output(argv, cwd=cwd, text=True).strip()


def version_tuple(text: str) -> tuple[int, ...]:
    match = re.search(r"(\d+)\.(\d+)(?:\.(\d+))?", text)
    if match is None:
        raise ValueError(f"no version in {text!r}")
    return tuple(int(part) for part in match.groups() if part is not None)


def main() -> None:
    if shutil.which("cargo") is None:
        raise SystemExit("SolidCraft needs cargo (Rust), which is not on PATH")
    cargo = subprocess.run(["cargo", "--version"], text=True, capture_output=True).stdout.strip()
    if version_tuple(cargo) < version_tuple(RUST_VERSION):
        raise SystemExit(f"SolidCraft needs Rust {RUST_VERSION} or later and this cargo is {cargo}. "
                         "Install a current one with rustup (on Ubuntu: sudo apt install rustup && "
                         "rustup default stable).")
    if not SOURCE.exists():
        SOURCE.parent.mkdir(parents=True, exist_ok=True)
        # Only the pinned commit: a clone of the whole history took 1h43m and then failed (2026-12-20);
        # the depth-1 fetch below takes under a minute.
        run("git", "init", "--quiet", str(SOURCE))
        run("git", "remote", "add", "origin", UPSTREAM, cwd=SOURCE)
    actual = subprocess.run(["git", "rev-parse", "-q", "--verify", "HEAD"], cwd=SOURCE, text=True, capture_output=True).stdout.strip()
    if actual != REVISION:
        # An older pin (or a fresh, empty repository): move it to this one. The checkout is
        # build output; only local edits to tracked upstream files would stop it. Cargo.lock is
        # not one: building the staged bridge adds it to the workspace lockfile.
        checked_out = run("git", "ls-files", cwd=SOURCE) != ""
        if checked_out:
            run("git", "checkout", "--", "Cargo.lock", cwd=SOURCE)
        dirty =checked_out and run("git", "status", "--porcelain", "--untracked-files=no", cwd=SOURCE)
        if dirty:
            raise SystemExit(f"SolidCraft checkout {SOURCE} has local edits; commit or discard them to move to {REVISION}")
        run("git", "remote", "set-url", "origin", UPSTREAM, cwd=SOURCE)
        run("git", "fetch", "--depth=1", "origin", REVISION, cwd=SOURCE)
        run("git", "checkout", "--detach", REVISION, cwd=SOURCE)
        actual = run("git", "rev-parse", "HEAD", cwd=SOURCE)
        if actual != REVISION:
            raise SystemExit(f"SolidCraft checkout is {actual}, expected {REVISION}")
    declared = re.search(r'^rust-version\s*=\s*"([^"]+)"', (SOURCE / "Cargo.toml").read_text(), re.MULTILINE)
    if declared and declared.group(1) != RUST_VERSION:
        raise SystemExit(f"SolidCraft {REVISION} declares rust-version {declared.group(1)}; "
                         f"set RUST_VERSION in {Path(__file__).name} to match")
    if STAGED.exists():
        shutil.rmtree(STAGED)
    shutil.copytree(ADAPTER, STAGED)
    run("cargo", "build", "-p", "field_solidcraft_jvm", "--profile", "ci", cwd=SOURCE)

    system = platform.system()
    name = {"Darwin": "libfield_solidcraft_jvm.dylib", "Linux": "libfield_solidcraft_jvm.so", "Windows": "field_solidcraft_jvm.dll"}.get(system)
    if name is None:
        raise SystemExit(f"unsupported platform: {system}")
    built = SOURCE / "target" / "ci" / name
    if not built.is_file():
        raise SystemExit(f"Cargo succeeded but did not produce {built}")
    OUTPUT.mkdir(parents=True, exist_ok=True)
    shutil.copy2(built, OUTPUT / name)
    print(f"SolidCraft bridge ready: {OUTPUT / name}")


if __name__ == "__main__":
    main()
