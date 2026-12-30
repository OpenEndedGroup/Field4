"""Keep successful nightly verification output out of the source checkout."""
from __future__ import annotations

import os
import subprocess
import tempfile
from collections.abc import Callable
from pathlib import Path

ASSETS = "public/docs/assets"
PUBLICATIONS = ASSETS + "/web_publications"


def build(root: Path, scope: str, run: Callable[[], int]) -> int:
    """Move freshly generated files aside after the built site has been installed.

    The verification lock spans both snapshots. Only nightly checkouts with an
    initially clean target qualify. Keep failures in place for diagnosis.
    """
    def git(*args, data=None):
        return subprocess.run(["git", *args], cwd=root, input=data, stdout=subprocess.PIPE,
                              check=True).stdout

    def identity():
        return git("branch", "--show-current").strip(), git("rev-parse", "HEAD")

    target = {"ci": ASSETS, "publications": PUBLICATIONS}[scope]

    def changes():
        return git("status", "--porcelain=v1", "-z", "--no-renames", "-uall", "--", target).split(b"\0")[:-1]

    before = identity()
    prefix = b"nightly/ci/" if scope == "ci" else b"nightly/"
    if not before[0].startswith(prefix) or (root / ".reaper-keep").exists():
        raise ValueError(f"Expected a disposable {prefix.decode()} checkout")
    if changes():
        print(f"Keeping {target} in place: pre-existing edits")
        return run()
    result = run()
    if result or identity() != before or (root / ".reaper-keep").exists():
        return result
    entries = changes()
    if not entries:
        return result
    paths = []
    for entry in entries:
        name = os.fsdecode(entry[3:])
        path = root / name
        if (entry[:3] not in (b" M ", b"?? ") or path.resolve() != path
                or not path.is_relative_to(root / target) or not path.is_file()
                or path.suffix not in ({".html", ".json", ".edn", ".js", ".png", ".mp4", ".wav"}
                                       if path.is_relative_to(root / PUBLICATIONS)
                                       else {".png", ".mp4", ".wav"})):
            print(f"Keeping {target} in place: unexpected change {entry!r}")
            return result
        paths.append(path)
    output = root / "build"
    output.mkdir(exist_ok=True)
    if output.resolve() != output:
        raise ValueError(f"Unexpected build directory {output}")
    saved = Path(tempfile.mkdtemp(prefix="nightly-docs-", dir=output))
    print(f"Moving {len(paths)} verification outputs to {saved}", flush=True)
    tracked = []
    for entry, path in zip(entries, paths):
        destination = saved / path.relative_to(root)
        destination.parent.mkdir(parents=True, exist_ok=True)
        path.rename(destination)
        if entry.startswith(b" M "):
            tracked.append(entry[3:] + b"\0")
    if tracked:
        # No --force: a concurrent writer's replacement must survive.
        git("checkout-index", "-z", "--stdin", data=b"".join(tracked))
    return result
