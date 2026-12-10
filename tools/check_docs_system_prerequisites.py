#!/usr/bin/env python3
"""Check, before any native build starts, the system tools and libraries the documentation's native
prerequisites need, and print one install command for everything missing.

`./gradlew buildDocsNativePrerequisites` builds a dozen native libraries, each of which used to
discover its own missing tool partway through: a fresh Ubuntu 26.04 install failed on `flex`, then
on `cargo`, then on OpenCV, one Gradle run at a time. This runs first and names them all.

Linux only. macOS and Windows hosts are skipped; their docs builds have not shown this problem.
"""

from __future__ import annotations

import shutil
import subprocess
import sys
from dataclasses import dataclass
from pathlib import Path


@dataclass(frozen=True)
class Requirement:
    name: str
    needed_by: str
    # One of these must hold: a command on PATH, a pkg-config module, or a header in a system include dir.
    command: str | None = None
    pkg_config: tuple[str, ...] = ()
    header: str | None = None
    # Package names by package manager.
    apt: str = ""
    dnf: str = ""
    pacman: str = ""


REQUIREMENTS = [
    Requirement("cmake", "every native build", command="cmake", apt="cmake", dnf="cmake", pacman="cmake"),
    Requirement("git", "libpd, SolidCraft", command="git", apt="git", dnf="git", pacman="git"),
    Requirement("a C/C++ compiler", "every native build", command="c++", apt="build-essential",
                dnf="gcc-c++", pacman="base-devel"),
    Requirement("pkg-config", "finding the libraries below", command="pkg-config", apt="pkg-config",
                dnf="pkgconf-pkg-config", pacman="pkgconf"),
    Requirement("flex", "Csound", command="flex", apt="flex", dnf="flex", pacman="flex"),
    Requirement("bison", "Csound", command="bison", apt="bison", dnf="bison", pacman="bison"),
    Requirement("libsndfile", "Csound", pkg_config=("sndfile",), apt="libsndfile1-dev",
                dnf="libsndfile-devel", pacman="libsndfile"),
    Requirement("cargo (Rust)", "the paint library, SolidCraft", command="cargo", apt="cargo",
                dnf="cargo", pacman="rust"),
    Requirement("OpenCV", "Polyvector", pkg_config=("opencv4", "opencv"), apt="libopencv-dev",
                dnf="opencv-devel", pacman="opencv"),
    Requirement("Boost", "Polyvector", header="boost/version.hpp", apt="libboost-dev",
                dnf="boost-devel", pacman="boost"),
    Requirement("Eigen", "Polyvector", pkg_config=("eigen3",), header="eigen3/Eigen/Core",
                apt="libeigen3-dev", dnf="eigen3-devel", pacman="eigen"),
]

INCLUDE_DIRS = [Path("/usr/include"), Path("/usr/local/include")]


def has_command(name: str) -> bool:
    if shutil.which(name):
        return True
    # rustup installs into ~/.cargo/bin, which non-login shells often lack.
    return name == "cargo" and (Path.home() / ".cargo" / "bin" / "cargo").exists()


def has_pkg_config(module: str) -> bool:
    if not shutil.which("pkg-config"):
        return False
    return subprocess.run(["pkg-config", "--exists", module]).returncode == 0


def present(req: Requirement) -> bool:
    if req.command and has_command(req.command):
        return True
    if any(has_pkg_config(m) for m in req.pkg_config):
        return True
    if req.header and any((d / req.header).exists() for d in INCLUDE_DIRS):
        return True
    return False


def install_command(missing: list[Requirement]) -> str:
    for manager, attribute, prefix in (("apt-get", "apt", "sudo apt install"),
                                       ("dnf", "dnf", "sudo dnf install"),
                                       ("pacman", "pacman", "sudo pacman -S --needed")):
        if shutil.which(manager):
            packages = sorted({getattr(r, attribute) for r in missing if getattr(r, attribute)})
            return f"{prefix} {' '.join(packages)}"
    return "install them with your distribution's package manager"


def main() -> int:
    if not sys.platform.startswith("linux"):
        print(f"docs system prerequisites: not checked on {sys.platform}")
        return 0
    missing = [r for r in REQUIREMENTS if not present(r)]
    if not missing:
        print("docs system prerequisites: all present")
        return 0
    lines = [f"  {r.name} (for {r.needed_by})" for r in missing]
    print("The documentation's native prerequisites need tools and libraries this machine lacks:\n"
          + "\n".join(lines) + "\nInstall them with:\n  " + install_command(missing), file=sys.stderr)
    return 1


if __name__ == "__main__":
    sys.exit(main())
