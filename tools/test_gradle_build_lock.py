"""The root Gradle build serialises on `.field-backdoor/gradle-build.lock` (settings.gradle.kts).

On 2026-11-28 two raw ./gradlew builds in one checkout overlapped and crashed compileKotlinJs:
the settings script only waited on the Python wrappers' verification.lock and never took a lock.
This test holds the build lock the way a running Gradle build does (a POSIX record lock, which is
what Java's FileChannel.lock takes on macOS and Linux) and checks that a second build refuses to
start in `fail` mode, and goes straight through when it carries the holder's token.

It configures the real root build (tens of seconds), so it only runs with
AFIELD_RUN_GRADLE_LOCK_TEST=1:

    AFIELD_RUN_GRADLE_LOCK_TEST=1 uv run --project . python tools/test_gradle_build_lock.py
"""

from __future__ import annotations

import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from verification_runtime import gradle_build_lock_holder  # noqa: E402

REPO = Path(__file__).resolve().parent.parent
LOCK = REPO / ".field-backdoor" / "gradle-build.lock"


def gradle(env_extra: dict[str, str]) -> subprocess.CompletedProcess[str]:
    env = dict(os.environ)
    env.pop("AFIELD_GRADLE_BUILD_LOCK_TOKEN", None)
    env.update(env_extra)
    return subprocess.run(
        ["./gradlew", "--console=plain", "--offline", "help"],
        cwd=REPO, env=env, text=True, capture_output=True, timeout=900,
    )


HOLD = """
import fcntl, sys, time
f = open(sys.argv[1], "a+")
fcntl.lockf(f.fileno(), fcntl.LOCK_EX)
f.seek(0); f.truncate(); f.write(sys.argv[2]); f.flush()
print("held", flush=True)
time.sleep(60)
"""


@unittest.skipIf(os.name == "nt", "POSIX record locks")
class GradleBuildLockHolderTest(unittest.TestCase):
    """verification_runtime reports who holds the build lock, and nothing when nobody does."""

    def test_reports_the_holder_then_nothing(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            lock = root / ".field-backdoor" / "gradle-build.lock"
            lock.parent.mkdir()
            self.assertIsNone(gradle_build_lock_holder(root))
            text = json.dumps({"pid": 4242, "command": "gradle compileKotlinJs"})
            child = subprocess.Popen([sys.executable, "-c", HOLD, str(lock), text], stdout=subprocess.PIPE, text=True)
            try:
                self.assertEqual(child.stdout.readline().strip(), "held")
                holder = gradle_build_lock_holder(root)
                self.assertEqual(holder, {"pid": 4242, "command": "gradle compileKotlinJs"})
            finally:
                child.kill()
                child.wait()
            self.assertIsNone(gradle_build_lock_holder(root))


@unittest.skipIf(os.name == "nt", "POSIX record locks")
@unittest.skipUnless(os.environ.get("AFIELD_RUN_GRADLE_LOCK_TEST") == "1", "set AFIELD_RUN_GRADLE_LOCK_TEST=1")
class GradleBuildLockTest(unittest.TestCase):
    def test_second_build_is_refused_then_nested_build_passes(self) -> None:
        import fcntl

        LOCK.parent.mkdir(parents=True, exist_ok=True)
        token = "test-token-0000"
        with LOCK.open("a+") as handle:
            fcntl.lockf(handle.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
            try:
                handle.seek(0)
                handle.truncate()
                handle.write(json.dumps({"pid": os.getpid(), "label": "gradle", "token": token,
                                         "tasks": "test holder"}, separators=(",", ":")))
                handle.flush()

                refused = gradle({"AFIELD_VERIFICATION_LOCK": "fail"})
                output = refused.stdout + refused.stderr
                self.assertNotEqual(refused.returncode, 0, output[-2000:])
                self.assertIn("gradle-build.lock", output)
                self.assertIn("test holder", output)

                nested = gradle({"AFIELD_VERIFICATION_LOCK": "fail", "AFIELD_GRADLE_BUILD_LOCK_TOKEN": token})
                self.assertEqual(nested.returncode, 0, (nested.stdout + nested.stderr)[-2000:])
            finally:
                handle.seek(0)
                handle.truncate()
                handle.flush()
                fcntl.lockf(handle.fileno(), fcntl.LOCK_UN)


if __name__ == "__main__":
    unittest.main()
