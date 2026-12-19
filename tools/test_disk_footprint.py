"""`tools/disk_footprint.py`: worktrees are summed under the locations the reaper's families name.

The ledger exists because on 2026-12-19 a 275 GiB fall in free space had no place: 56 GiB sat in
checkouts beside the repository that no reaper root reached, and only a hand measurement found it.
"""

from __future__ import annotations

import io
import json
import sys
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))

import disk_footprint  # noqa: E402

GIB = disk_footprint.GIB


class LocationTests(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.home = Path(self._tmp.name).resolve()
        self.repo = self.home / "field4"

    def test_each_reaper_location_has_its_own_label(self) -> None:
        cases = {
            self.home / "field4-worktrees" / "2026-12-19-1-x": "field4-worktrees",
            self.repo / ".claude/worktrees" / "session": ".claude/worktrees",
            self.home / ".claude-worktrees" / "app": "~/.claude-worktrees",
            self.home / ".codex/worktrees" / "a95d" / "field4": "~/.codex/worktrees",
            self.home / "field4-nest-list": "field4-*",
            self.home / "field4-wt" / "creature-marathon": "field4-wt/*",
            self.home / "elsewhere" / "x": "elsewhere",
            self.home / "x": "elsewhere",
        }
        for path, label in cases.items():
            with self.subTest(path=path):
                self.assertEqual(disk_footprint.location(self.repo, path, self.home), label)


class SummaryTests(unittest.TestCase):
    ENTRY = {
        "at": "2026-12-20T04:20:00+0800", "free": 250 * GIB,
        "worktrees": {"field4-*": {"count": 2, "private": 10 * GIB},
                      "field4-worktrees": {"count": 5, "private": 20 * GIB}},
        "paths": {"~/.gradle": 25 * GIB},
    }

    def test_a_first_line_has_no_deltas(self) -> None:
        text = disk_footprint.summary(self.ENTRY)
        self.assertIn("7 trees, 30.0 GiB private", text)
        self.assertNotIn("(+", text)

    def test_deltas_are_against_the_previous_line(self) -> None:
        before = json.loads(json.dumps(self.ENTRY))
        before["free"] = 260 * GIB
        before["worktrees"]["field4-*"]["private"] = 4 * GIB
        before["paths"]["~/.gradle"] = 24 * GIB
        text = disk_footprint.summary(self.ENTRY, before)
        self.assertIn("free 250.0 GiB (-10.0)", text)
        self.assertRegex(text, r"field4-\*\s+2\s+10\.0 GiB \(\+6\.0\)")
        self.assertIn("(+1.0)", text)

    def test_a_previous_line_without_worktrees_gives_no_worktree_delta(self) -> None:
        before = dict(self.ENTRY, worktrees={})
        text = disk_footprint.summary(self.ENTRY, before)
        self.assertIn("30.0 GiB private\n", text)

    def test_main_appends_one_line_and_compare_reads_it_back(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            ledger = Path(tmp) / "footprint.jsonl"
            with mock.patch.object(disk_footprint, "measure", return_value=self.ENTRY), \
                    redirect_stdout(io.StringIO()):
                self.assertEqual(disk_footprint.main(["--ledger", str(ledger)]), 0)
                self.assertEqual(disk_footprint.main(["--ledger", str(ledger)]), 0)
            self.assertEqual(len(ledger.read_text().splitlines()), 2)
            out = io.StringIO()
            with redirect_stdout(out):
                self.assertEqual(disk_footprint.main(["--ledger", str(ledger), "--compare"]), 0)
            self.assertIn("(+0.0)", out.getvalue())


if __name__ == "__main__":
    unittest.main()
