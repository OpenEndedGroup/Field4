#!/usr/bin/env python3
"""Build Manifold's C library, ``libmanifoldc``, for `afield.geometry.solid.manifold`, where no
package manager supplies it.

Homebrew has Manifold (``brew install manifold``), and so does Arch; Ubuntu 26.04 does not (its
``libclipper2`` is an unrelated crystallography library). So when ``ManifoldLibrary`` would already
find a system ``libmanifoldc``, this says so and builds nothing; otherwise it builds the pinned
release with the C binding into ``build/field-manifold/install``, the last place ``ManifoldLibrary``
looks.

The build matches Homebrew's: parallel (TBB, the system one when CMake finds it, else Manifold
fetches oneTBB itself), with Manifold's own pinned Clipper2, and no tests or Python binding.

    python3 tools/build_manifold_native.py [--force]
    ./gradlew buildManifoldNative
"""

from __future__ import annotations

import argparse
import hashlib
import os
import platform
import shutil
import subprocess
import sys
import tarfile
import urllib.request
from pathlib import Path

from native_download_cache import native_download_cache

REPO_ROOT = Path(__file__).resolve().parent.parent
WORK = REPO_ROOT / "build" / "field-manifold"
INSTALL = WORK / "install"

# Manifold 3.5.5 (Apache-2.0), the version Homebrew ships. The GitHub tag archive, checksummed here.
MANIFOLD_VERSION = "3.5.5"
MANIFOLD_URL = f"https://github.com/elalish/manifold/archive/refs/tags/v{MANIFOLD_VERSION}.tar.gz"
MANIFOLD_SHA256 = "e4542acaa8852e7151928a78f908711bf30f4da5132c0f735f1ba739997e19d1"

# ManifoldLibrary's conventional places, in its order (ManifoldNative.kt).
SYSTEM_LIBRARIES = {
    "Darwin": [Path("/opt/homebrew/lib/libmanifoldc.dylib"), Path("/usr/local/lib/libmanifoldc.dylib")],
    "Linux": [Path(d, "libmanifoldc.so") for d in
              ("/usr/local/lib", "/usr/lib", "/usr/lib/x86_64-linux-gnu", "/usr/lib/aarch64-linux-gnu")],
}


def library_name() -> str:
    return "libmanifoldc.dylib" if platform.system() == "Darwin" else "libmanifoldc.so"


def run(command: list[str], what: str) -> None:
    print(f"[field-manifold] {what}: {' '.join(command)}", flush=True)
    result = subprocess.run(command)
    if result.returncode != 0:
        raise SystemExit(f"[field-manifold] {what} failed with exit code {result.returncode}")


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def fetch(cache: Path) -> Path:
    """The extracted, checksum-verified source tree."""
    archive = cache / f"manifold-{MANIFOLD_VERSION}.tar.gz"
    source = cache / f"manifold-{MANIFOLD_VERSION}"
    if not archive.exists() or sha256(archive) != MANIFOLD_SHA256:
        cache.mkdir(parents=True, exist_ok=True)
        temporary = archive.with_name(f".{archive.name}.{os.getpid()}.tmp")
        print(f"[field-manifold] download {MANIFOLD_URL}", flush=True)
        with urllib.request.urlopen(MANIFOLD_URL) as response, temporary.open("wb") as out:
            shutil.copyfileobj(response, out)
        got = sha256(temporary)
        if got != MANIFOLD_SHA256:
            temporary.unlink()
            raise SystemExit(f"[field-manifold] checksum mismatch for {MANIFOLD_URL}: {got}")
        temporary.replace(archive)
        if source.exists():
            shutil.rmtree(source)
    if not (source / "CMakeLists.txt").exists():
        staging = cache / f".extract.{os.getpid()}"
        if staging.exists():
            shutil.rmtree(staging)
        with tarfile.open(archive) as tar:
            tar.extractall(staging, filter="data")
        (staging / f"manifold-{MANIFOLD_VERSION}").replace(source)
        shutil.rmtree(staging)
    else:
        print(f"[field-manifold] cached {source}", flush=True)
    return source


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--jobs", type=int, default=os.cpu_count() or 4)
    parser.add_argument("--force", action="store_true", help="build even when a system libmanifoldc exists")
    args = parser.parse_args()

    if os.name == "nt":
        raise SystemExit("[field-manifold] Windows is not supported by this script; build Manifold with "
                         "-DMANIFOLD_CBIND=ON and point AFIELD_MANIFOLD_LIBRARY at its manifoldc.dll")
    if not args.force:
        system = next((p for p in SYSTEM_LIBRARIES.get(platform.system(), []) if p.exists()), None)
        if system is not None:
            print(f"[field-manifold] using the system Manifold at {system}; nothing to build", flush=True)
            return 0
    if shutil.which("cmake") is None:
        raise SystemExit("[field-manifold] cmake is not on PATH")

    source = fetch(native_download_cache("manifold"))
    build = WORK / "build"
    defines = {
        "CMAKE_BUILD_TYPE": "Release", "CMAKE_INSTALL_PREFIX": str(INSTALL), "CMAKE_INSTALL_LIBDIR": "lib",
        "BUILD_SHARED_LIBS": "ON", "MANIFOLD_CBIND": "ON", "MANIFOLD_PAR": "ON",
        "MANIFOLD_TEST": "OFF", "MANIFOLD_PYBIND": "OFF", "MANIFOLD_USE_BUILTIN_CLIPPER2": "ON",
    }
    run(["cmake", "-S", str(source), "-B", str(build), "-Wno-dev"] +
        [f"-D{key}={value}" for key, value in defines.items()], "configure")
    run(["cmake", "--build", str(build), "--parallel", str(args.jobs)], "build")
    run(["cmake", "--install", str(build)], "install")

    library = INSTALL / "lib" / library_name()
    if not library.exists():
        raise SystemExit(f"[field-manifold] built, but no {library}")
    print(f"[field-manifold] built {library}", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
