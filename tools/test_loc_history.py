#!/usr/bin/env python3
"""Pin `loc_history.classify` — the part of the LOC count that rots silently.

The counting itself is arithmetic and cannot drift. The classification is a list of path
substrings, and every one of them breaks *quietly* when a directory moves: a renamed vendor
drop starts counting as ours, and the headline number grows by tens of thousands of lines
with nothing to show for it. Vendored code is a third of the raw `.kt`/`.js`/`.html` line
count in this repo, so the rules are not a rounding detail.

So every rule is checked against **every path the repo has ever had**, not against HEAD. The
tool walks history, so a rule may legitimately match nothing in the current tree and still be
load-bearing: `public/min/vs/` (a Monaco copy) and the three.js editor's `examples/` tree were
both deleted along the way, and dropping their rules would silently inflate 2025-2026.
"""

from __future__ import annotations

import functools
import subprocess
import tempfile
import unittest
from unittest import mock
from pathlib import Path

import loc_history
from loc_history import (COUNTED_EXT, DOCUMENT_MARKER, EXT_LANG, GENERATED_DIRS,
                         GENERATED_PAGE, LANGS, OURS_DIRS, SUBMODULES, VENDORED_DIRS,
                         VENDORED_NAMES, _git, classify, docs_lines, language, nav_pages)

REPO_ROOT = Path(__file__).resolve().parent.parent
IGNORED_UNINITIALIZED_SUBMODULE_ENTRIES = {".DS_Store"}


def submodule_checkout_state(checkout: Path) -> str:
    """Classify an optional submodule checkout as absent, present, or partially broken."""
    if (checkout / ".git").exists():
        return "present"
    if not checkout.exists():
        return "absent"
    meaningful = [
        entry for entry in checkout.iterdir()
        if entry.name not in IGNORED_UNINITIALIZED_SUBMODULE_ENTRIES
    ]
    return "broken" if meaningful else "absent"


@functools.cache
def added_ever() -> frozenset[str]:
    """Every path added anywhere in Field4's history.

    Two flags carry weight here:

    * `--no-renames` — with rename detection on, a file moved into place is reported as `R`
      and `--diff-filter=A` never sees it, so paths that arrived by rename go missing.
    * `--diff-merges=first-parent` — the visionOS app was brought in by a *subtree merge*
      (`Add 'native/field-visionos/' from commit ...`), and plain `git log --name-only`
      shows no diff for a merge commit. Without this, 7 of the 36 Swift files are invisible.
    """
    out = subprocess.run(
        ["git", "-C", str(REPO_ROOT), "log", "--all", "--pretty=format:",
         "--name-only", "--diff-filter=A", "--no-renames",
         "--diff-merges=first-parent"],
        capture_output=True, check=True,
    ).stdout.decode(errors="replace")
    return frozenset(line for line in out.splitlines() if line)


@functools.cache
def paths_ever() -> frozenset[str]:
    """Every counted-language path added anywhere in Field4's history."""
    return frozenset(p for p in added_ever() if COUNTED_EXT.search(p))


@functools.cache
def documents_ever() -> frozenset[str]:
    """Every folder that has ever held a saved document's `metadata.edn`."""
    return frozenset(p.rpartition("/")[0] for p in added_ever()
                     if p.endswith("/" + DOCUMENT_MARKER))


VENDORED = (
    "src/jsMain/resources/monaco/min/vs/language/typescript/tsWorker.js",
    "src/commonMain/resources/extensions/remote_3editor/examples/jsm/controls/OrbitControls.js",
    "src/commonMain/resources/extensions/remote_3editor/js/Editor.js",
    "src/commonMain/resources/extensions/remote_ar/vendor/super-three/0.184.0/three.module.js",
    "src/commonMain/resources/extensions/remote_ar/vendor/aframe/1.8.0/aframe-v1.8.0.js",
    "src/commonMain/resources/extensions/remote_ar/ar/tess2.js",
    "src/commonMain/resources/extensions/remote_3editor/field/acorn.js",
    "src/jsMain/resources/plotly-2.24.1.min.js",
    "public/docs/assets/codemirror.js",
    "public/docs/assets/mode/clike/clike.js",
    # native/: alice's claude-paint crate, FFmpeg's NVENC headers, Steam Audio's C API.
    "native/field-paint/vendor/paint/src/bristle.rs",
    "native/field-encode-linux/third_party/ffnvcodec/nvEncodeAPI.h",
    "native/steamaudio/include/phonon.h",
)

# Saved documents that are still generated: a template sheet and a gallery wrapper both sit
# beside a metadata.edn, and GENERATED_DIRS must win over the document rule.
GENERATED = (
    "src/generatedLinalg/kotlin/afield/stdlib/linalg/Vectors.kt",
    "templates/first-steps/first_steps_drawing_code_.kt",
    "public/docs/assets/stacksl_gallery/auto-after_code_.kt",
    "templates/remote/_code_.kt",
)

# Box code in saved documents: starting points, graphics lessons, agent demos.
EXAMPLES = (
    "public/docs/assets/agent_transcripts/confluence_grid/confluence_grid_code_.kt",
    "public/docs/assets/canonical_graphics/05adaae8-82c5-4273-b3b2-8db72b4a3435_code_.kt",
    "public/docs/assets/canonical_graphics/c1046457-6538-4bb2-84ab-b3ba06f0d557_compute_.glsl",
    "dev_docs/agents/demos/confluence_grid/8b9d6031-73d8-4a82-95db-b40acfdd2806_code_.kt",
)

OURS = (
    "src/jvmMain/kotlin/afield/stdlib/Functions.kt",
    "src/jsMain/kotlin/afield/Main.kt",
    "src/jvmTest/kotlin/afield/ArraySparklineVisualizerTest.kt",
    "src/commonMain/resources/welcome.html",
    "src/commonMain/resources/extensions/remote_ar/field/field.js",
    "src/commonMain/resources/extensions/remote_ar/ar/fline.js",
    "public/docs/assets/code-diff-player/code-diff-player.js",
    "tools/webosc/static/touch.js",
    "electron/main.js",
    # Swift: the visionOS head and its encoder, both ours, no vendored Swift.
    "native/field-visionos/Field4Vision/RTT/RTTReceiver.swift",
    "native/field-encode/Sources/field-encode/Encoder.swift",
    # Python: Field4's own tooling. The submodule's Python is covered by
    # SubmoduleTest, because it does not appear in Field4's own history at all.
    "tools/run_field_tests.py",
    "tools/field_backdoor.py",
    # native/: the Field side of the paint engine, our C/C++/ObjC helpers, Go, shaders.
    "native/field-paint/src/lib.rs",
    "native/ken-ceres/src/ken_ceres.cpp",
    "native/field-syphon/field_syphon.m",
    "native/field-encode-linux/src/Engine.hpp",
    "native/field-d2-layout/main.go",
    "native/field-opendlssnr/shaders/field_nr_preprocess.comp",
    "src/jvmMain/resources/afield/four/pathtracing/trace.comp",
)


class ClassifyTest(unittest.TestCase):
    def test_vendored(self) -> None:
        for path in VENDORED:
            self.assertEqual(classify(path, documents_ever()), "vendored", path)

    def test_generated(self) -> None:
        for path in GENERATED:
            self.assertEqual(classify(path, documents_ever()), "generated", path)

    def test_ours(self) -> None:
        for path in OURS:
            self.assertEqual(classify(path, documents_ever()), "ours", path)

    def test_examples(self) -> None:
        for path in EXAMPLES:
            self.assertEqual(classify(path, documents_ever()), "examples", path)

    def test_examples_need_a_document_beside_them(self) -> None:
        """The rule is the metadata.edn in the same folder, not the folder's name."""
        for path in EXAMPLES:
            self.assertEqual(classify(path), "ours", path)
        nested = "public/docs/assets/agent_transcripts/confluence_grid/sub/x_code_.kt"
        self.assertEqual(classify(nested, documents_ever()), "ours")

    def test_forked_crate_keeps_our_subtree(self) -> None:
        """`vendor/paint` is alice's crate except `src/field/`, which is Field's own."""
        crate = "native/field-paint/vendor/paint/src"
        self.assertEqual(classify(f"{crate}/field/aqueous.rs"), "ours")
        self.assertEqual(classify(f"{crate}/field/mod.rs"), "ours")
        self.assertEqual(classify(f"{crate}/canvas.rs"), "vendored")
        self.assertEqual(classify(f"{crate}/lib.rs"), "vendored")

    def test_our_code_is_not_shadowed_by_a_vendor_rule(self) -> None:
        """`remote_ar/` holds our code beside a `vendor/` drop — the split must stay exact."""
        base = "src/commonMain/resources/extensions/remote_ar"
        self.assertEqual(classify(f"{base}/field/runners.js"), "ours")
        self.assertEqual(classify(f"{base}/vendor/tone/Tone.js"), "vendored")


class RulesStillMatchHistoryTest(unittest.TestCase):
    """A rule matching nothing in *any* commit is dead weight or a typo."""

    def test_sample_paths_are_real(self) -> None:
        for path in VENDORED + GENERATED + EXAMPLES + OURS:
            self.assertIn(path, paths_ever(), f"{path} was never in the repo — fix the sample")

    def test_every_dir_rule_matches_something(self) -> None:
        ever = paths_ever()
        for frag in VENDORED_DIRS:
            self.assertTrue(any(frag in p for p in ever), f"no file ever matched {frag!r}")
        for prefix in GENERATED_DIRS + OURS_DIRS:
            self.assertTrue(any(p.startswith(prefix) for p in ever),
                            f"no file ever matched {prefix!r}")

    def test_every_name_rule_matches_something(self) -> None:
        names = {p.rsplit("/", 1)[-1] for p in paths_ever()}
        for name in VENDORED_NAMES:
            self.assertIn(name, names, f"no file ever named {name} — drop it from VENDORED_NAMES")


class SubmoduleTest(unittest.TestCase):
    """Submodule files are classified under their prefixed path, by the same rules."""

    def test_submodule_python_is_ours(self) -> None:
        self.assertEqual(
            classify("services/field-audio-ai/src/field_audio/jobs.py"), "ours")
        self.assertEqual(language("services/field-audio-ai/src/field_audio/jobs.py"), "py")

    def test_a_vendor_drop_inside_a_submodule_would_still_be_caught(self) -> None:
        self.assertEqual(
            classify("services/field-audio-ai/web/vendor/chart.js"), "vendored")

    def test_declared_submodules_are_gitlinks(self) -> None:
        """A stale SUBMODULES entry silently contributes nothing — enforce it at HEAD."""
        for path in SUBMODULES:
            line = subprocess.run(
                ["git", "-C", str(REPO_ROOT), "ls-files", "--stage", "--", path],
                capture_output=True, check=True, text=True,
            ).stdout.strip()
            self.assertTrue(line, f"{path} is not tracked at HEAD")
            self.assertEqual(line.split(maxsplit=1)[0], "160000", f"{path} is not a gitlink")

    def test_populated_submodules_are_real_checkouts(self) -> None:
        """An untouched fresh-worktree submodule is optional; partial content is not."""
        absent: list[str] = []
        for path, checkout in SUBMODULES.items():
            state = submodule_checkout_state(checkout)
            self.assertNotEqual(
                state,
                "broken",
                f"{path} is partially populated at {checkout} but has no .git metadata",
            )
            if state == "absent":
                absent.append(path)
        if absent:
            self.skipTest(
                "optional submodule checkout absent: " + ", ".join(absent) +
                " (initialize only for Field Audio integration work)"
            )

    def test_submodule_contributes_counted_files(self) -> None:
        """If the pin holds no counted language the band would be flat at zero."""
        absent: list[str] = []
        for path, checkout in SUBMODULES.items():
            state = submodule_checkout_state(checkout)
            self.assertNotEqual(
                state,
                "broken",
                f"{path} is partially populated at {checkout} but has no .git metadata",
            )
            if state == "absent":
                absent.append(path)
                continue
            tracked = subprocess.run(
                ["git", "-C", str(checkout), "ls-files"],
                capture_output=True, check=True).stdout.decode().splitlines()
            hits = [f for f in tracked if COUNTED_EXT.search(f)]
            self.assertTrue(hits, f"{path} has no .{{{','.join(LANGS)}}} files")
        if absent:
            self.skipTest(
                "optional submodule checkout absent: " + ", ".join(absent) +
                " (count remains pinned by the Field4 gitlink)"
            )

    def test_checkout_state_distinguishes_absent_from_broken(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.assertEqual(submodule_checkout_state(root / "missing"), "absent")

            checkout = root / "checkout"
            checkout.mkdir()
            self.assertEqual(submodule_checkout_state(checkout), "absent")
            (checkout / ".DS_Store").write_bytes(b"finder metadata")
            self.assertEqual(submodule_checkout_state(checkout), "absent")

            (checkout / "README.md").write_text("partial checkout", encoding="utf-8")
            self.assertEqual(submodule_checkout_state(checkout), "broken")
            (checkout / ".git").write_text("gitdir: elsewhere", encoding="utf-8")
            self.assertEqual(submodule_checkout_state(checkout), "present")


class SubmoduleCheckoutContractTest(unittest.TestCase):
    def run_checkout_test(self, checkout: Path) -> unittest.TestResult:
        result = unittest.TestResult()
        with mock.patch.dict(SUBMODULES, {"services/example": checkout}, clear=True):
            SubmoduleTest("test_populated_submodules_are_real_checkouts").run(result)
        return result

    def test_uninitialized_fresh_worktree_checkout_is_skipped(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            checkout = Path(directory) / "services" / "example"
            checkout.mkdir(parents=True)
            result = self.run_checkout_test(checkout)
        self.assertEqual(result.failures, [])
        self.assertEqual(result.errors, [])
        self.assertEqual(len(result.skipped), 1)
        self.assertIn("optional submodule checkout absent", result.skipped[0][1])

    def test_partially_populated_checkout_still_fails(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            checkout = Path(directory) / "services" / "example"
            checkout.mkdir(parents=True)
            (checkout / "README.md").write_text("partial", encoding="utf-8")
            result = self.run_checkout_test(checkout)
        self.assertEqual(result.errors, [])
        self.assertEqual(result.skipped, [])
        self.assertEqual(len(result.failures), 1)
        self.assertIn("partially populated", result.failures[0][1])


class SubmoduleRepoTest(unittest.TestCase):
    """A worktree without the submodule checked out must still count it."""

    PATH = "services/example"

    def setUp(self) -> None:
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        root = Path(directory.name).resolve()
        self.main, self.worktree = root / "main", root / "worktree"
        self.git("init", "-q", str(self.main))
        self.commit(self.main, "field.py", "1\n")
        self.git("-C", str(self.main), "worktree", "add", "-q", "--detach", str(self.worktree))
        self.checkout = self.worktree / self.PATH
        self.checkout.mkdir(parents=True)
        for patch in (mock.patch.object(loc_history, "REPO_ROOT", self.worktree),
                      mock.patch.dict(SUBMODULES, {self.PATH: self.checkout}, clear=True)):
            patch.start()
            self.addCleanup(patch.stop)

    def git(self, *args: str) -> str:
        return subprocess.run(
            ["git", "-c", "user.name=t", "-c", "user.email=t@example.com",
             "-c", "core.hooksPath=/dev/null", "-c", "commit.gpgsign=false", *args],
            capture_output=True, check=True, text=True).stdout.strip()

    def commit(self, repo: Path, name: str, text: str) -> str:
        (repo / name).write_text(text, encoding="utf-8")
        self.git("-C", str(repo), "add", name)
        self.git("-C", str(repo), "commit", "-qm", name)
        return self.git("-C", str(repo), "rev-parse", "HEAD")

    def shared_store(self) -> tuple[Path, str]:
        """The main clone's submodule store, with its own checkout gone."""
        store, source = self.main / ".git/modules" / self.PATH, self.main / self.PATH
        store.parent.mkdir(parents=True)
        self.git("init", "-q", f"--separate-git-dir={store}", str(source))
        self.git("-C", str(store), "config", "core.worktree", str(source))
        sha = self.commit(source, "jobs.py", "1\n2\n3\n")
        for entry in source.iterdir():
            entry.unlink()
        source.rmdir()
        return store, sha

    def test_empty_checkout_reads_the_shared_store(self) -> None:
        store, sha = self.shared_store()
        trees = {"x": ([], {self.PATH: sha}, frozenset())}
        repo, blobs, _ = loc_history._load_submodule_trees(trees)[(self.PATH, sha)]
        self.assertEqual(repo, store)
        self.assertEqual([path for path, _ in blobs], [f"{self.PATH}/jobs.py"])
        counts = loc_history._line_counts(repo, {blob for _, blob in blobs})
        self.assertEqual(list(counts.values()), [3])

    def test_checkout_missing_the_pin_falls_back_to_the_store(self) -> None:
        store, sha = self.shared_store()
        self.git("init", "-q", str(self.checkout))
        own = self.commit(self.checkout, "new.py", "1\n")
        self.assertEqual(loc_history._submodule_repo(self.PATH, own), self.checkout)
        self.assertEqual(loc_history._submodule_repo(self.PATH, sha), store)

    def test_a_pin_held_nowhere_is_none_even_if_field4_has_it(self) -> None:
        head = self.git("-C", str(self.main), "rev-parse", "HEAD")
        self.assertIsNone(loc_history._submodule_repo(self.PATH, head))


class LanguageSetTest(unittest.TestCase):
    def test_counted_extensions_map_into_langs(self) -> None:
        for ext, lang in EXT_LANG.items():
            self.assertTrue(COUNTED_EXT.search(f"x.{ext}"), ext)
            self.assertEqual(language(f"x.{ext.upper()}"), lang)
            self.assertIn(lang, LANGS, ext)

    def test_every_lang_has_an_extension(self) -> None:
        self.assertEqual(set(EXT_LANG.values()), set(LANGS))

    def test_uncounted_languages_stay_out(self) -> None:
        """Java is jextract output; Markdown is measured as docs, not code."""
        for path in ("src/jvmMain/java/afield/X.java", "a/b.md", "a/b.yaml", "a/metadata.edn",
                     "a/x_stackSL_.stacksl"):
            self.assertIsNone(COUNTED_EXT.search(path), path)


class DocsTest(unittest.TestCase):
    def test_nav_pages_reads_only_the_nav_block(self) -> None:
        config = "\n".join((
            "site_name: Field",
            "docs_dir: not_a_page.md",
            "nav:",
            "  - Home: index.md",
            "  # a comment naming commented_out.md",
            "  - Tour:",
            "    - First: tour/first.md  # trailing comment.md",
            "    - \"Quoted\": 'quoted.md'",
            "    - bare.md",
            "    - Elsewhere: https://example.com/remote.md",
            "    - Again: index.md",
            "",
            "markdown_extensions:",
            "  - after.md",
        ))
        self.assertEqual(nav_pages(config),
                         ["index.md", "tour/first.md", "quoted.md", "bare.md"])

    def test_generated_page_markers(self) -> None:
        for head in (b"<!-- DO NOT EDIT \xe2\x80\x94 generated by afield.tools.docs.Gen -->\n# Math",
                     b"<!-- Generated by scripts/generate-docs.py; do not edit. -->\n"):
            self.assertTrue(GENERATED_PAGE.match(head), head)
        for head in (b"# Graphics\n<!-- generated by nobody -->",
                     b"Pages generated by the runner are listed below.\n"):
            self.assertIsNone(GENERATED_PAGE.match(head), head)

    def test_head_skips_the_kdoc_reference_and_counts_the_rest(self) -> None:
        head = _git(REPO_ROOT, "rev-parse", "HEAD").strip()
        record = docs_lines({head}, 1)[head]
        generated = {page for _, page in record["generated"]}
        counted = {page for _, page in record["counted"]}
        self.assertIn("reference/math.md", generated)
        self.assertIn("linear_algebra_api.md", generated)
        self.assertFalse({p for p in counted if p.startswith("reference/")},
                         "a reference/ page lost its DO NOT EDIT header")
        self.assertIn("index.md", counted)
        self.assertEqual(record["missing"], [])


class PrehistoryTest(unittest.TestCase):
    """The snapshots from before Field4's repo, as `loc_chart` lays them before its series."""

    def test_snapshots_are_kept_and_the_days_between_interpolated(self) -> None:
        from loc_chart import with_prehistory
        series = [{"date": "2025-01-05", "ours": {"kt": 100}, "docs": {"lines": 0, "pages": 0}}]
        snaps = [{"date": "2025-01-01", "source": "a", "ours": {"kt": 0}},
                 {"date": "2025-01-03", "source": "b", "ours": {"kt": 40}}]
        rows, notes = with_prehistory(series, snaps)
        self.assertEqual([r["date"] for r in rows],
                         ["2025-01-01", "2025-01-02", "2025-01-03", "2025-01-04", "2025-01-05"])
        self.assertEqual([r["ours"]["kt"] for r in rows], [0, 20, 40, 70, 100])
        self.assertEqual(notes, {0: "snapshot: a", 1: "between snapshots", 2: "snapshot: b",
                                 3: "between snapshots", 4: "Field4's first commit"})

    def test_committed_snapshots_precede_field4_and_grow(self) -> None:
        import json
        snaps = json.loads((REPO_ROOT / "tools/loc_prehistory.json").read_text())["snapshots"]
        dates = [s["date"] for s in snaps]
        self.assertEqual(dates, sorted(dates))
        self.assertLess(dates[-1], "2025-11-03")
        totals = [sum(s["ours"].values()) for s in snaps]
        self.assertEqual(totals, sorted(totals))


if __name__ == "__main__":
    unittest.main()
