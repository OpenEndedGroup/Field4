import subprocess
import tempfile
import unittest
from pathlib import Path

from tools import nightly_docs_outputs as outputs
from tools.git_isolation import scrub_process_env

scrub_process_env()


class NightlyOutputsTest(unittest.TestCase):
    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.root)

    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name).resolve()
        self.git("init", "-q", "-b", "nightly/ci/example")
        self.capture = self.root / outputs.ASSETS / "two words.png"
        self.page = self.root / outputs.PUBLICATIONS / "example" / "0.html"
        self.page.parent.mkdir(parents=True)
        self.capture.write_bytes(b"old")
        self.git("add", ".")
        self.git("-c", "user.name=Test", "-c", "user.email=test@example.org", "commit", "-qm", "base")

    def generate(self):
        self.capture.write_bytes(b"new")
        self.page.write_text("page")
        return 0

    def test_ci_preserves_site_bytes_and_restores_sources(self):
        def run():
            self.generate()
            (self.root / "site.png").hardlink_to(self.capture)
            return 0

        self.assertEqual(outputs.build(self.root, "ci", run), 0)
        self.assertEqual((self.root / "site.png").read_bytes(), b"new")
        self.assertEqual(self.capture.read_bytes(), b"old")
        self.assertFalse(self.page.exists())
        self.assertEqual(self.git("status", "--porcelain", "--", outputs.ASSETS), b"")
        self.assertEqual(next((self.root / "build").rglob("0.html")).read_text(), "page")

    def test_preview_keeps_page_captures(self):
        self.git("switch", "-qc", "nightly/consolidate/example")
        outputs.build(self.root, "publications", self.generate)
        self.assertEqual(self.capture.read_bytes(), b"new")
        self.assertFalse(self.page.exists())

    def test_failure_and_existing_edits_stay(self):
        self.assertEqual(outputs.build(self.root, "ci", lambda: self.generate() or 2), 2)
        self.assertTrue(self.page.exists())
        outputs.build(self.root, "ci", self.generate)
        self.assertEqual(self.capture.read_bytes(), b"new")
        self.assertTrue(self.page.exists())

    def test_refuse_other_branch(self):
        self.git("switch", "-qc", "topic")
        with self.assertRaises(ValueError):
            outputs.build(self.root, "ci", self.generate)
        self.assertFalse(self.page.exists())

    def test_staging_during_build_stays(self):
        def stage():
            self.generate()
            self.git("add", ".")
            return 0

        outputs.build(self.root, "ci", stage)
        self.assertTrue(self.page.exists())
        self.assertEqual(self.capture.read_bytes(), b"new")

    def test_unexpected_file_keeps_entire_set(self):
        def run():
            self.generate()
            self.capture.with_suffix(".kt").write_text("val authored = true")
            return 0

        outputs.build(self.root, "ci", run)
        self.assertTrue(self.page.exists())
        self.assertEqual(self.capture.read_bytes(), b"new")

    def test_protected_checkout(self):
        (self.root / ".reaper-keep").touch()
        with self.assertRaises(ValueError):
            outputs.build(self.root, "ci", self.generate)
        self.assertFalse(self.page.exists())
