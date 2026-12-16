"""Tests for tools/check_no_joml.py, including a run over the real tree."""

from __future__ import annotations

import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
sys.path.insert(0, str(TOOLS))

import check_no_joml as checker  # noqa: E402


class FixtureTree(unittest.TestCase):
    def test_an_import_and_a_type_argument_are_both_found(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "lesson_code_.kt").write_text("import org.joml.Vector3f\nval v = Vector3f()\n")
            (root / "metadata.edn").write_text('{"preamble" "by Mesh.BoundFromStructure<org.joml.Matrix4f>()"}\n')
            (root / "fine.kt").write_text("import afield.math.linalg.Vector3f\n// a jomlish word\n")
            found = checker.violations(root, ["lesson_code_.kt", "metadata.edn", "fine.kt"])
        self.assertEqual(2, len(found), found)
        self.assertTrue(found[0].startswith("lesson_code_.kt:1:"))

    def test_allowances_cover_exact_paths_and_directory_prefixes_only(self) -> None:
        self.assertTrue(checker.allowed("tools/linalg-bench/src/jmh/kotlin/X.kt"))
        self.assertFalse(checker.allowed("tools/linalg-bench-other/X.kt"))
        self.assertFalse(checker.allowed("public/docs/assets/canonical_graphics/metadata.edn"))
        self.assertTrue(all(reason.strip() for reason in checker.ALLOWED.values()))


class AgainstTheRealTree(unittest.TestCase):
    def test_the_repository_is_clean(self) -> None:
        result = subprocess.run(
            [sys.executable, str(TOOLS / "check_no_joml.py")],
            capture_output=True,
            text=True,
            cwd=TOOLS.parent,
        )
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_the_real_tree_has_lessons_to_check(self) -> None:
        """A checker that finds nothing to look at passes vacuously."""
        paths = checker.tracked_files(TOOLS.parent)
        self.assertIn("public/docs/assets/canonical_graphics/metadata.edn", paths)
        self.assertGreater(len(paths), 1000)


if __name__ == "__main__":
    unittest.main()
