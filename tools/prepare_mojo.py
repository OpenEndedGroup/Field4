#!/usr/bin/env python3
"""Install Mojo 1.3 where Field's Mojo boxes look for it: ~/.afield/mojo/.venv.

Normally invoked as ./gradlew prepareMojo, or from first-run setup's "mojo" extra. It runs the two
commands public/docs/mojo.md gives by hand,

    uv venv ~/.afield/mojo/.venv
    uv pip install --python ~/.afield/mojo/.venv 'mojo>=1.3,<1.4'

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
EXPECTED = "1.3"


def run(command: list[str]) -> None:
    print("+ " + " ".join(command), flush=True)
    subprocess.run(command, check=True)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--uv", default=os.environ.get("AFIELD_UV") or shutil.which("uv") or "uv",
                        help="the uv executable (default: AFIELD_UV, then uv on PATH)")
    parser.add_argument("--offline", action="store_true", help="install from uv's cache only")
    args = parser.parse_args(argv)

    if platform.system() == "Windows":
        print("Mojo 1.3 has no native Windows build. Run Field under WSL and prepare Mojo there.", file=sys.stderr)
        return 1

    run([args.uv, "venv", "--allow-existing", str(VENV)])
    run([args.uv, "pip", "install", "--python", str(VENV), REQUIREMENT] + (["--offline"] if args.offline else []))

    mojo = VENV / "bin/mojo"
    version = subprocess.run([str(mojo), "--version"], capture_output=True, text=True, check=True).stdout.strip()
    print(f"{mojo}: {version}")
    if not re.search(rf"\b{re.escape(EXPECTED)}\.\d", version):
        print(f"Expected Mojo {EXPECTED}.x; Field's prelude is written against it.", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
