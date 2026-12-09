"""A Gradle build repairs LFS pointers left by worktree creation, without a network fetch."""

import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
START = '// --- Materialize cached Git LFS build inputs'
END = "// --- Warn when a live Field runs"


@unittest.skipUnless(shutil.which("git") and shutil.which("git-lfs"), "Git LFS is required")
class LfsGradlePreflightTest(unittest.TestCase):
    def test_cached_pointer_is_restored_and_uncached_pointer_fails_clearly(self):
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp) / "primary"
            repo.mkdir()

            def git(*args):
                return subprocess.run(["git", *args], cwd=repo, check=True, capture_output=True)

            git("init", "-q")
            git("config", "user.name", "test")
            git("config", "user.email", "test@example.org")
            git("lfs", "install", "--local")
            (repo / "libs").mkdir()
            (repo / ".gitattributes").write_text("libs/*.jar filter=lfs diff=lfs merge=lfs -text\n")
            expected = b"test archive content\x00" * 32
            target = repo / "libs/compiler.jar"
            target.write_bytes(expected)
            git("add", ".gitattributes", "libs/compiler.jar")
            git("commit", "-qm", "fixture")
            worktree = repo.parent / (repo.name + "-worktree")
            env = dict(os.environ, GIT_LFS_SKIP_SMUDGE="1")
            subprocess.run(["git", "worktree", "add", "--detach", str(worktree), "HEAD"],
                           cwd=repo, check=True, capture_output=True, env=env)
            repo = worktree
            target = repo / "libs/compiler.jar"
            self.assertTrue(target.read_bytes().startswith(b"version https://git-lfs.github.com/spec/v1"))
            settings = (ROOT / "settings.gradle.kts").read_text()
            (repo / "settings.gradle.kts").write_text(settings[settings.index(START):settings.index(END)])
            (repo / "build.gradle.kts").write_text("")

            def gradle():
                env = dict(os.environ, AFIELD_VERIFICATION_LOCK="off")
                return subprocess.run([str(ROOT / "gradlew"), "-p", str(repo), "--offline", "--no-daemon", "help"],
                                      text=True, capture_output=True, timeout=300, env=env)

            restored = gradle()
            self.assertEqual(restored.returncode, 0, restored.stdout + restored.stderr)
            self.assertEqual(target.read_bytes(), expected)
            self.assertIn("restored 1 Git LFS", restored.stdout)

            missing = repo / "libs/missing.klib"
            pointer = ("version https://git-lfs.github.com/spec/v1\n"
                       + "oid sha256:" + "0" * 64 + "\nsize 100\n")
            missing.write_text(pointer)
            failed = gradle()
            self.assertNotEqual(failed.returncode, 0)
            self.assertIn("Git LFS build inputs are still pointer files", failed.stdout + failed.stderr)
            self.assertIn("libs/missing.klib", failed.stdout + failed.stderr)
            self.assertEqual(missing.read_text(), pointer)
            self.assertEqual(target.read_bytes(), expected)


if __name__ == "__main__":
    unittest.main()
