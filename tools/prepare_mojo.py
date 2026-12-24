#!/usr/bin/env python3
"""Install Mojo 1.3 where Field's Mojo boxes look for it: ~/.afield/mojo/.venv.

Normally invoked as ./gradlew prepareMojo, or from first-run setup's "mojo" extra. It runs the two
commands public/docs/mojo.md gives by hand,

    uv venv ~/.afield/mojo/.venv
    uv pip install --python ~/.afield/mojo/.venv 'mojo>=1.3,<1.4'

and with --gpu (./gradlew prepareMojoGpu) adds Modular's max-core, which GPU kernels need, about 75 MB:

    uv pip install --python ~/.afield/mojo/.venv 'mojo>=1.3,<1.4' max-core

keeping an environment that is already there, then asks the installed `mojo` for its version. Field
reads ~/.afield/mojo/.venv/bin/mojo on the next box run (MojoToolchain), so nothing else is recorded.
Mojo has no native Windows build; there it says to run Field under WSL and stops.
"""
from __future__ import annotations

import argparse
import os
from pathlib import Path
import platform
import re
import shutil
import subprocess
import sys

VENV = Path.home() / ".afield/mojo/.venv"
REQUIREMENT = "mojo>=1.3,<1.4"
GPU_REQUIREMENT = "max-core"
EXPECTED = "1.3"


def run(command: list[str]) -> None:
    print("+ " + " ".join(command), flush=True)
    subprocess.run(command, check=True)


def has_gpu_package(venv: Path) -> bool:
    return any(venv.glob("lib/python*/site-packages/max_core-*.dist-info"))


def requirements(gpu: bool, venv: Path = VENV) -> list[str]:
    """What to install. max-core pins the exact Mojo it was built for, so once it is there both are resolved together."""
    return [REQUIREMENT, GPU_REQUIREMENT] if gpu or has_gpu_package(venv) else [REQUIREMENT]


def metal_toolchain_missing() -> bool:
    return platform.system() == "Darwin" and subprocess.run(
        ["xcrun", "metal", "--version"], capture_output=True).returncode != 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--uv", default=os.environ.get("AFIELD_UV") or shutil.which("uv") or "uv",
                        help="the uv executable (default: AFIELD_UV, then uv on PATH)")
    parser.add_argument("--gpu", action="store_true", help="also install max-core, for GPU kernels")
    parser.add_argument("--offline", action="store_true", help="install from uv's cache only")
    args = parser.parse_args(argv)

    if platform.system() == "Windows":
        print("Mojo 1.3 has no native Windows build. Run Field under WSL and prepare Mojo there.", file=sys.stderr)
        return 1

    run([args.uv, "venv", "--allow-existing", str(VENV)])
    run([args.uv, "pip", "install", "--python", str(VENV), *requirements(args.gpu)] + (["--offline"] if args.offline else []))

    mojo = VENV / "bin/mojo"
    version = subprocess.run([str(mojo), "--version"], capture_output=True, text=True, check=True).stdout.strip()
    print(f"{mojo}: {version}")
    if not re.search(rf"\b{re.escape(EXPECTED)}\.\d", version):
        print(f"Expected Mojo {EXPECTED}.x; Field's prelude is written against it.", file=sys.stderr)
        return 1
    if args.gpu and metal_toolchain_missing():
        print("GPU kernels on a Mac also need Apple's Metal Toolchain (about 840 MB, with Xcode installed):\n"
              "    xcodebuild -downloadComponent MetalToolchain")
    return 0


if __name__ == "__main__":
    sys.exit(main())
