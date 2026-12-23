"""The per-fence source coverage of the capture digest, and the index it is read out of.

`load_source_symbol_index` reads symbol → file out of the generated codebase reference. When the
reference's format moves and the parser does not, the index is silently empty and every capture
digest quietly stops covering the source its fence calls — no error, just an incremental build that
never recaptures. That happened: 42d3c5e954 (2026-08-26) appended "— [read the source](…)" to each
section's path line, `REFERENCE_SOURCE_PATH_RE` still wanted the path alone, and coverage was off
until 2026-11-20. `AgainstTheRealReference` is the guard that would have said so on the first day.

`RecaptureDecisionTests` runs the real `ensure_screenshot` in a small git checkout and asks only
whether it decided to capture: source reached through a transcript, the one-time adoption of that
coverage, and a new worktree with no cache.
"""

import json
import os
import re
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

REPO_ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO_ROOT / "public"))

import docs_hooks  # noqa: E402

REFERENCE_DIR = REPO_ROOT / docs_hooks.REFERENCE_DIR_RELATIVE
# Any line that starts with a backticked src/….kt path — the shape a section's path line has,
# whatever follows it. Deliberately looser than the parser, so the two can disagree.
PATH_LINE_RE = re.compile(r"^`src/[^`]+\.kt`", re.M)


class ReferenceSourcePathPatternTests(unittest.TestCase):
    def test_the_bare_path_line(self):
        match = docs_hooks.REFERENCE_SOURCE_PATH_RE.search("x\n`src/jvmMain/kotlin/afield/a/B.kt`\ny")
        self.assertEqual(match.group(1), "src/jvmMain/kotlin/afield/a/B.kt")

    def test_the_path_line_with_its_read_the_source_link(self):
        line = "`src/jvmMain/kotlin/afield/a/B.kt` — [read the source](source/jvmMain/afield/a/B/)"
        match = docs_hooks.REFERENCE_SOURCE_PATH_RE.search(f"x\n{line}\ny")
        self.assertEqual(match.group(1), "src/jvmMain/kotlin/afield/a/B.kt")

    def test_a_path_inside_a_sentence_is_not_a_section_path(self):
        self.assertIsNone(docs_hooks.REFERENCE_SOURCE_PATH_RE.search("See `src/jvmMain/kotlin/afield/a/B.kt` for more."))


@unittest.skipUnless(any(REFERENCE_DIR.glob("*.md")), "codebase reference not generated")
class AgainstTheRealReference(unittest.TestCase):
    def test_the_parser_reads_every_section_path_line(self):
        unread = []
        for page in sorted(REFERENCE_DIR.glob("*.md")):
            text = page.read_text(encoding="utf-8")
            loose = len(PATH_LINE_RE.findall(text))
            parsed = len(docs_hooks.REFERENCE_SOURCE_PATH_RE.findall(text))
            if parsed != loose:
                unread.append(f"{page.name}: {parsed} of {loose} path lines parsed")
        self.assertEqual(unread, [], "REFERENCE_SOURCE_PATH_RE no longer matches the reference's path lines")

    def test_the_symbol_index_is_not_empty(self):
        index = docs_hooks.load_source_symbol_index(REPO_ROOT)
        files = {source for sources in index.values() for source in sources}
        # 18,549 symbols over 1,713 files on 2026-11-20. The floor is far below that on purpose:
        # this is the "silently empty" guard, not a census.
        self.assertGreater(len(index), 1000, "per-fence source coverage would be off")
        self.assertGreater(len(files), 200)


class RunnerDigestSourceFiles(unittest.TestCase):
    def test_every_runner_source_exists(self):
        # A missing one hashes as "<missing>", so edits to the file it used to name stop counting.
        absent = [name for name in docs_hooks.RUNNER_DIGEST_SOURCE_FILES if not (REPO_ROOT / name).is_file()]
        self.assertEqual(absent, [], "RUNNER_DIGEST_SOURCE_FILES names files that moved or were deleted")


TRANSCRIPT = """
name: scene
description: this prose says proseHelper
operations:
  - create:
      box: proseHelper
      name: proseHelper
      properties:
        notes: proseHelper
        fragment: "vec4 proseHelper;"
        code: |
          import a.proseHelper.Thing
          // proseHelper in a comment, and /* proseHelper */
          val url = "https://proseHelper/${templateHelper(1)}"
          val ownName = 2; println(ownName)
          val calledToo = calledToo()
          boxHelper()
  - execute: { box: x, code: "inlineHelper()" }
  - edit: { box: x, property: code, from: "proseHelper", to: "editHelper()" }
  - await: {}
"""


class TranscriptBoxCodeTests(unittest.TestCase):
    def test_only_what_the_code_names_is_kept(self):
        code = docs_hooks.kotlin_names_only(docs_hooks.transcript_box_code(TRANSCRIPT))
        names = set(docs_hooks.IDENTIFIER_RE.findall(code))
        self.assertLessEqual({"Thing", "templateHelper", "boxHelper", "inlineHelper", "editHelper", "calledToo"}, names)
        self.assertNotIn("ownName", names)
        self.assertNotIn("proseHelper", names)


class CaptureRequested(Exception):
    """Raised in place of running Field: the runner decided to capture."""


class RecaptureDecisionTests(unittest.TestCase):
    INDEX = {"boxHelper": ("src/box.kt",), "ownHelper": ("src/own.kt",), "sidecarHelper": ("src/sidecar.kt",)}
    TRANSCRIPT_FENCE = 'transcript="scene.yaml"'

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name).resolve()
        for name, text in {
            "src/box.kt": "fun boxHelper() = 1\n", "src/own.kt": "fun ownHelper() = 1\n",
            "src/sidecar.kt": "fun sidecarHelper() = 1\n", "src/unrelated.kt": "fun unrelated() = 1\n",
            "public/docs/page.md": "# Page\n", "public/docs/scene.yaml": TRANSCRIPT,
            "public/docs/look_code_.kt": "sidecarHelper()\n", "public/docs/still.png": "committed figure",
            ".gitignore": "cache.json\n",
        }.items():
            path = self.root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
        self.page = self.root / "public/docs/page.md"
        self.git("init", "-q", "-b", "main")
        self.commit("base")
        self.git("checkout", "-q", "-b", "topic")

    def git(self, *arguments):
        env = {k: v for k, v in os.environ.items() if not k.startswith("GIT_")}
        subprocess.run(["git", "-C", str(self.root), "-c", "user.name=t", "-c", "user.email=t@t", "-c", "commit.gpgsign=false",
                        "-c", "core.hooksPath=/dev/null", *arguments], check=True, capture_output=True, env=env)

    def commit(self, message):
        self.git("add", "-A")
        self.git("commit", "-q", "-m", message)

    def edit(self, name):
        path = self.root / name
        path.write_text(path.read_text() + "// edited\n")

    def captures(self, attrs=TRANSCRIPT_FENCE, code="// the boxes are in the transcript\n", mode="direct"):
        """Whether a fresh incremental build of this fence captures; if not, it saves its cache."""
        state = docs_hooks.RunnerState.__new__(docs_hooks.RunnerState)
        state.repo_root, state.docs_dir = self.root, self.page.parent
        state.cache_path = self.root / "cache.json"
        state.runner_mode, state.runner_source_digest = "incremental", "runner"
        state.source_symbol_index, state.source_refs_mode = self.INDEX, mode
        state._source_file_digests, state._branch_edits = {}, None
        state.cache, state.cache_metadata = state._load_cache()
        state.dirty, state.cache_hits, state.assets_reused, state._captures_since_server_restart = False, 0, 0, 0
        options = docs_hooks.parse_runner_options(
            runner_name="diffstatic_runner", page_path=self.page, line_number=1, block_index=1,
            open_line=f'```diffstatic_runner {{screenshot="still.png" capture="box" {attrs}}}')
        code = docs_hooks.code_with_macro_digest(code=code, options=options, repo_root=self.root, page_path=self.page)
        with patch.object(docs_hooks, "build_backdoor_command", Mock(side_effect=CaptureRequested)), \
                self.assertLogs(docs_hooks.LOG, "INFO") as logs:
            try:
                state.ensure_screenshot(code=code, options=options, page_path=self.page, block_index=1)
                captured = False
            except CaptureRequested:
                captured = True
        self.log = "\n".join(logs.output)
        return captured

    def forget_setup_coverage(self):
        """Rewrite the cache as a build from before 2026-12-22 left it."""
        path = self.root / "cache.json"
        payload = json.loads(path.read_text())
        for entry in payload["entries"].values():
            self.assertIn("setupRefsDigest", entry["metadata"])
            del entry["metadata"]["setupRefsDigest"], entry["metadata"]["setupRefsOrigin"]
            entry["digest"] = "digest of the older payload"
        path.write_text(json.dumps(payload))

    def test_source_a_transcript_box_calls_is_recaptured(self):
        self.assertFalse(self.captures())
        self.edit("src/unrelated.kt")
        self.assertFalse(self.captures(), "a file nothing names")
        self.edit("src/box.kt")
        self.assertTrue(self.captures())
        self.assertIn("source reached through scene.yaml changed", self.log)

    def test_source_box_sidecar_and_the_source_it_calls_are_recaptured(self):
        for name in ("src/sidecar.kt", "public/docs/look_code_.kt"):
            with self.subTest(name):
                (self.root / "cache.json").unlink(missing_ok=True)
                self.git("checkout", "-q", "--", ".")
                self.assertFalse(self.captures('source-box="look"'))
                self.edit(name)
                self.assertTrue(self.captures('source-box="look"'))

    def test_an_older_cache_adopts_transcript_coverage_without_a_capture(self):
        self.captures()
        self.forget_setup_coverage()
        self.assertFalse(self.captures())
        self.edit("src/box.kt")
        self.assertTrue(self.captures(), "the next edit is seen")

    def test_adoption_does_not_hide_an_edit_to_the_fences_own_source(self):
        self.captures(code="ownHelper()\n")
        self.forget_setup_coverage()
        self.edit("src/own.kt")
        self.assertTrue(self.captures(code="ownHelper()\n"))

    def test_a_new_worktree_adopts_what_its_branch_did_not_edit(self):
        self.edit("src/unrelated.kt")
        self.assertFalse(self.captures())

    def test_a_new_worktree_recaptures_what_its_branch_edited(self):
        # gpu-rd-gallery.png, 2026-12-21: edit, commit, then the worktree's first docs build.
        for committed in (False, True):
            with self.subTest(committed=committed):
                self.edit("src/box.kt")
                if committed:
                    self.commit("edit the source")
                self.assertTrue(self.captures())
                self.assertIn("src/box.kt (through scene.yaml)", self.log)
        self.assertFalse(self.captures(mode="off"))

    def test_a_new_worktree_recaptures_a_directly_named_source_too(self):
        self.edit("src/own.kt")
        self.assertTrue(self.captures(attrs="", code="ownHelper()\n"))

    def test_a_figure_the_branch_recaptured_after_its_edit_is_adopted(self):
        self.edit("src/box.kt")
        self.commit("edit the source")
        self.edit("public/docs/still.png")
        self.assertFalse(self.captures(), "captured, not committed yet")
        (self.root / "cache.json").unlink()
        self.commit("recapture")
        self.assertFalse(self.captures())
        (self.root / "cache.json").unlink()
        self.edit("src/box.kt")
        self.assertTrue(self.captures(), "edited again after the recapture")

    def test_what_main_changed_is_not_this_branchs_edit(self):
        self.git("checkout", "-q", "main")
        self.edit("src/box.kt")
        self.commit("main moves")
        self.git("checkout", "-q", "topic")
        self.git("merge", "-q", "main")
        self.assertFalse(self.captures())


@unittest.skipUnless(any(REFERENCE_DIR.glob("*.md")), "codebase reference not generated")
class AgainstTheRealGalleryTranscript(unittest.TestCase):
    def test_the_gallery_reaches_its_catalogue_through_the_transcript(self):
        page = REPO_ROOT / "public/docs/alife_examples.md"
        options = docs_hooks.parse_runner_options(
            runner_name="diffstatic_runner", page_path=page, line_number=1, block_index=1,
            open_line='```diffstatic_runner {screenshot="x.png" transcript="dev_docs/agents/transcripts/docs_capture/gpu_rd_gallery.yaml"}')
        setup = docs_hooks.setup_source_files(
            repo_root=REPO_ROOT, page_path=page, options=options, symbol_index=docs_hooks.load_source_symbol_index(REPO_ROOT))
        self.assertIn("src/jvmMain/kotlin/afield/simulation/agents/alife_reaction_diffusion_gpu.kt", setup.sources)


if __name__ == "__main__":
    unittest.main()
