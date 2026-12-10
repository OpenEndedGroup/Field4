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

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_solidcraft_native import RUST_VERSION as SOLIDCRAFT_RUST_VERSION  # noqa: E402
from build_solidcraft_native import version_tuple  # noqa: E402


@dataclass(frozen=True)
class Requirement:
    name: str
    needed_by: str
    # One of these must hold: a command on PATH, a pkg-config module, a header in a system include
    # dir, or a shared library in a system library dir.
    command: str | None = None
    pkg_config: tuple[str, ...] = ()
    header: str | None = None
    shared_library: str | None = None
    # Package names by package manager.
    apt: str = ""
    dnf: str = ""
    pacman: str = ""
    # For a command: the oldest `<command> --version` that will do.
    minimum: str = ""
    # A command to run after the apt install.
    apt_then: str = ""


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
    # Ubuntu 26.04's cargo package is Rust 1.93, older than SolidCraft's minimum, so apt gets rustup.
    Requirement("cargo (Rust)", "the paint library, SolidCraft", command="cargo", apt="rustup",
                dnf="cargo", pacman="rust", minimum=SOLIDCRAFT_RUST_VERSION,
                apt_then="rustup default stable"),
    Requirement("OpenCV", "Polyvector", pkg_config=("opencv4", "opencv"), apt="libopencv-dev",
                dnf="opencv-devel", pacman="opencv"),
    Requirement("Boost", "Polyvector", header="boost/version.hpp", apt="libboost-dev",
                dnf="boost-devel", pacman="boost"),
    Requirement("LuaJIT", "Lua boxes", shared_library="libluajit-5.1.so.2",
                apt="libluajit-5.1-2", dnf="luajit", pacman="luajit"),
    Requirement("Eigen", "Polyvector", pkg_config=("eigen3",), header="eigen3/Eigen/Core",
                apt="libeigen3-dev", dnf="eigen3-devel", pacman="eigen"),
]

INCLUDE_DIRS = [Path("/usr/include"), Path("/usr/local/include")]
# The directories LuaLibrary searches on Linux, and Fedora's lib64.
LIBRARY_DIRS = [Path("/usr/local/lib"), Path("/usr/lib"), Path("/usr/lib/x86_64-linux-gnu"),
                Path("/usr/lib/aarch64-linux-gnu"), Path("/usr/lib64")]


def find_command(name: str) -> str | None:
    if found := shutil.which(name):
        return found
    # rustup installs into ~/.cargo/bin, which non-login shells often lack.
    home_cargo = Path.home() / ".cargo" / "bin" / "cargo"
    return str(home_cargo) if name == "cargo" and home_cargo.exists() else None


def command_version(path: str) -> str:
    return subprocess.run([path, "--version"], text=True, capture_output=True).stdout.strip()


def has_command(req: Requirement) -> bool:
    path = find_command(req.command)
    if path is None:
        return False
    if not req.minimum:
        return True
    try:
        return version_tuple(command_version(path)) >= version_tuple(req.minimum)
    except ValueError:
        return False


def has_pkg_config(module: str) -> bool:
    if not shutil.which("pkg-config"):
        return False
    return subprocess.run(["pkg-config", "--exists", module]).returncode == 0


def present(req: Requirement) -> bool:
    if req.command and has_command(req):
        return True
    if any(has_pkg_config(m) for m in req.pkg_config):
        return True
    if req.header and any((d / req.header).exists() for d in INCLUDE_DIRS):
        return True
    if req.shared_library and any((d / req.shared_library).exists() for d in LIBRARY_DIRS):
        return True
    return False


def install_command(missing: list[Requirement]) -> str:
    for manager, attribute, prefix in (("apt-get", "apt", "sudo apt install"),
                                       ("dnf", "dnf", "sudo dnf install"),
                                       ("pacman", "pacman", "sudo pacman -S --needed")):
        if shutil.which(manager):
            packages = sorted({getattr(r, attribute) for r in missing if getattr(r, attribute)})
            then = [r.apt_then for r in missing if r.apt_then] if attribute == "apt" else []
            return " && ".join([f"{prefix} {' '.join(packages)}", *then])
    return "install them with your distribution's package manager"


def main() -> int:
    if not sys.platform.startswith("linux"):
        print(f"docs system prerequisites: not checked on {sys.platform}")
        return 0
    missing = [r for r in REQUIREMENTS if not present(r)]
    if not missing:
        print("docs system prerequisites: all present")
        return 0
    def describe(r: Requirement) -> str:
        path = find_command(r.command) if r.command else None
        too_old = f": {command_version(path)} is older than {r.minimum}" if path and r.minimum else ""
        return f"  {r.name} (for {r.needed_by}){too_old}"

    lines = [describe(r) for r in missing]
    print("The documentation's native prerequisites need tools and libraries this machine lacks:\n"
          + "\n".join(lines) + "\nInstall them with:\n  " + install_command(missing), file=sys.stderr)
    return 1


if __name__ == "__main__":
    sys.exit(main())
