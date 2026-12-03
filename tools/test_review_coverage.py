"""Tests for tools/review_coverage.py against a throwaway git repository."""

from __future__ import annotations

import io
import json
import subprocess
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path

from tools import review_coverage as rc


class ReviewCoverageTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.repo = Path(self.tmp.name)
        self.git("init", "-q", "-b", "main")
        self.git("config", "user.email", "test@example.invalid")
        self.git("config", "user.name", "test")
        self.write("docs/a.md", "# A\n\nProse.\n")
        self.write("docs/b.md", "# B\n\n```kotlin\nprintln(1)\n```\n")
        self.write("docs/reference/r.md", "# R\n")
        self.baseline = self.commit("baseline")
        self.ledger = self.repo / "coverage.json"

    def tearDown(self):
        self.tmp.cleanup()

    def git(self, *args: str) -> str:
        return subprocess.run(["git", "-C", str(self.repo), *args], check=True, capture_output=True, text=True).stdout

    def write(self, rel: str, text: str) -> None:
        path = self.repo / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)

    def commit(self, message: str) -> str:
        self.git("add", "-A")
        self.git("commit", "-q", "-m", message)
        return self.git("rev-parse", "HEAD").strip()

    def make_ledger(self, code: bool = False) -> None:
        self.ledger.write_text(json.dumps({
            "routine": "test", "baseline": self.baseline, "include": ["docs/**/*.md"],
            "exclude": ["docs/reference/**"], "code": code, "files": {},
        }))

    def status(self, target: str = "HEAD") -> rc.Status:
        return rc.compute_status(self.repo, rc.load(self.ledger), target)

    def run_cli(self, *argv: str) -> int:
        with redirect_stdout(io.StringIO()), redirect_stderr(io.StringIO()):
            return rc.main(list(argv))

    def test_changed_files_are_unreviewed_and_excludes_are_ignored(self):
        self.make_ledger()
        self.write("docs/a.md", "# A\n\nBetter prose.\n")
        self.write("docs/reference/r.md", "# R, regenerated\n")
        self.write("docs/new.md", "# New\n")
        self.commit("change")
        s = self.status()
        self.assertEqual(sorted(s.unreviewed), ["docs/a.md", "docs/new.md"])
        self.assertFalse(s.done)

    def test_a_recorded_file_is_covered_until_it_changes_again(self):
        self.make_ledger()
        self.write("docs/a.md", "# A\n\nBetter prose.\n")
        self.commit("change")
        self.assertEqual(self.run_cli("record", str(self.ledger), "docs/a.md", "--edited", "--date", "2026-12-02"), 0)
        entry = rc.load(self.ledger)["files"]["docs/a.md"]
        self.assertTrue(entry["edited"])
        self.assertEqual(entry["reviewed"], "2026-12-02")
        self.assertEqual(self.status().covered, ["docs/a.md"])
        self.assertTrue(self.status().done)
        # Someone edits it after the review: only that change is left to read.
        self.write("docs/a.md", "# A\n\nBetter prose, and a new paragraph.\n")
        self.commit("later")
        s = self.status()
        self.assertEqual(s.revisit, ["docs/a.md"])
        self.assertIn(f"git diff {entry['blob']}", s.as_json(rc.load(self.ledger))["revisit"][0]["diff"])

    def test_record_at_a_revision_matches_the_file_there(self):
        self.make_ledger()
        self.write("docs/a.md", "# A\n\nReviewed version.\n")
        reviewed = self.commit("reviewed")
        self.write("docs/a.md", "# A\n\nEdited by someone else.\n")
        self.commit("other")
        self.run_cli("record", str(self.ledger), "docs/a.md", "--at", reviewed)
        self.assertEqual(self.status(reviewed).covered, ["docs/a.md"])
        self.assertEqual(self.status().revisit, ["docs/a.md"])

    def test_record_refuses_a_file_outside_the_ledger(self):
        self.make_ledger()
        with self.assertRaises(SystemExit):
            rc.main(["record", str(self.ledger), "docs/reference/r.md"])

    def test_code_mode_skips_prose_only_markdown_changes(self):
        self.make_ledger(code=True)
        self.write("docs/a.md", "# A\n\nProse only, still.\n")
        self.write("docs/b.md", "# B, retitled\n\n```kotlin\nprintln(1)\n```\n")
        self.commit("prose")
        s = self.status()
        self.assertEqual(sorted(s.prose_only), ["docs/a.md", "docs/b.md"])
        self.assertTrue(s.done)
        self.write("docs/b.md", "# B, retitled\n\n```kotlin\nprintln(2)\n```\n")
        self.commit("code")
        self.assertEqual(self.status().unreviewed, ["docs/b.md"])

    def test_code_mode_counts_a_deleted_fence(self):
        self.make_ledger(code=True)
        self.write("docs/b.md", "# B\n")
        self.commit("drop the example")
        self.assertEqual(self.status().unreviewed, ["docs/b.md"])

    def test_complete_refuses_until_nothing_is_left_then_moves_the_baseline(self):
        self.make_ledger()
        self.write("docs/a.md", "# A\n\nBetter prose.\n")
        target = self.commit("change")
        self.assertEqual(self.run_cli("complete", str(self.ledger), "--target", target), 1)
        self.run_cli("record", str(self.ledger), "docs/a.md")
        self.assertEqual(self.run_cli("complete", str(self.ledger), "--target", target), 0)
        ledger = rc.load(self.ledger)
        self.assertEqual(ledger["baseline"], target)
        self.assertEqual(ledger["files"], {})

    def test_a_baseline_that_is_not_an_ancestor_is_refused(self):
        self.git("checkout", "-q", "-b", "side", self.baseline)
        self.write("docs/a.md", "side\n")
        side = self.commit("side")
        self.git("checkout", "-q", "main")
        self.make_ledger()
        ledger = rc.load(self.ledger)
        ledger["baseline"] = side
        self.ledger.write_text(json.dumps(ledger))
        with self.assertRaises(SystemExit):
            self.status("main")


class RoutineLedgersTest(unittest.TestCase):
    """The two ledgers the routines read must load and name a baseline on main's history."""

    REPO = Path(__file__).resolve().parents[1]

    def test_routine_ledgers_load(self):
        for name in ("docs-voice", "docs-teaching-code"):
            ledger = rc.load(self.REPO / "routines" / name / "coverage.json")
            self.assertEqual(ledger["routine"], name)
            self.assertRegex(ledger["baseline"], r"^[0-9a-f]{40}$")
            for path in ledger["files"]:
                self.assertTrue(rc.in_scope(ledger, path), f"{name}: {path} is outside its own patterns")


if __name__ == "__main__":
    unittest.main()
