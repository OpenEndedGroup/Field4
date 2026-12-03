import os
import shutil
import subprocess
import tempfile
import unittest
import unittest.mock
from pathlib import Path

from tools.check_staged_generated_artifacts import (
    _PERSONAL_BOUNDARY_REL,
    _REFERENCE_GENERATOR_REL,
    _SOURCE_ROOTS_DECL,
    PersonalBoundaryCorpusUnreadable,
    ReferenceRootsUnreadable,
    _personal_boundary_corpus,
    _parse_reference_source_roots,
    _reference_input,
    _reference_source_roots,
    conflicting_unstaged_paths,
    guards_for_paths,
    python_tool_modules_for_paths,
)
from tools.git_isolation import scrub_process_env  # noqa: E402

# This module builds scratch git repositories; an inherited GIT_DIR would redirect them.
scrub_process_env()

REPO = Path(__file__).resolve().parents[1]


def task_names(paths: list[str]) -> list[str]:
    return [guard.task for guard in guards_for_paths(paths)]


class GeneratedArtifactSelectionTests(unittest.TestCase):
    def test_publication_inputs_select_freshness_guard(self) -> None:
        for path in ('dev_docs/agents/transcripts/new.yaml',
                     'public/docs/assets/fline_examples/metadata.edn',
                     'public/docs/assets/agent_transcripts/new/box_code_.kt',
                     'public/docs/assets/web_publications/catalog.json',
                     'src/commonMain/resources/publication-capture.js',
                     'public/docs/assets/field_probes/particles-galaxy.png',
                     'public/docs/field_probes.md',
                     'src/commonMain/resources/threejs_viewer.html',
                     'src/jvmMain/kotlin/afield/document/workspace/WebPublication.kt'):
            self.assertIn('checkDocsPublications', task_names([path]))
        self.assertNotIn('checkDocsPublications', task_names(['public/docs/stylesheets/extra.css']))
        producer = task_names(['src/jvmMain/kotlin/afield/examples/AgentTranscriptMaterializer.kt'])
        self.assertIn('checkAgentTranscripts', producer)
        self.assertIn('checkDocsPublications', producer)

    def test_completion_scrape_selects_its_producer_inputs_and_outputs(self) -> None:
        from tools.scrape_completion_corpus import DOCS

        for path in [*(f"public/docs/{name}.md" for name in DOCS),
                     "tools/completion-corpus/scraped.tsv", "tools/completion-corpus/name-fixtures.tsv"]:
            with self.subTest(path=path):
                self.assertIn("checkPythonTools", task_names([path]))
        self.assertNotIn("checkPythonTools", task_names(["public/docs/unrelated_page.md"]))

    def test_stdlib_change_selects_reference_and_kdoc_guards(self) -> None:
        self.assertEqual(
            task_names(["src/jvmMain/kotlin/afield/ui/controls/Controls.kt"]),
            ["checkCodebaseReference", "checkKDocAttachment", "citationGates"],
        )

    def test_macro_and_compiler_changes_leave_the_harvest_to_the_nightly_refresh(self) -> None:
        # The corpus moves with these too, but routines/completion-corpus re-harvests main nightly.
        for path in ("src/jvmMain/kotlin/afield/graphics/shader/shaders.kt",
                     "src/jvmMain/kotlin/afield/graphics/scene/simplePLYSupport.kt",
                     "src/jvmMain/kotlin/afield/runtime/kotlin/KotlinInterface.kt"):
            with self.subTest(path=path):
                self.assertNotIn("checkCompletionCorpusFixtures", task_names([path]))

    def test_the_harvester_and_its_fixtures_still_select_the_corpus_guard(self) -> None:
        for path in ("src/jvmMain/kotlin/afield/runtime/completion/CompletionCorpusHarvest.kt",
                     "src/jvmMain/kotlin/afield/runtime/completion/CompletionCorpus.kt",
                     "tools/completion-corpus/boxes/manifest.tsv"):
            with self.subTest(path=path):
                self.assertIn("checkCompletionCorpusFixtures", task_names([path]))

    def test_ordinary_kotlin_source_does_not_become_a_corpus_input(self) -> None:
        self.assertEqual(
            task_names(["src/jvmMain/kotlin/afield/geometry/path/FLine.kt"]),
            ["checkCodebaseReference", "checkKDocAttachment", "citationGates"],
        )

    def test_source_cited_by_close_node_contract_selects_citation_gate(self) -> None:
        self.assertEqual(
            task_names(["src/jvmMain/kotlin/afield/ui/visualization/someSkiko.kt"]),
            ["checkCodebaseReference", "checkKDocAttachment", "citationGates"],
        )

    def test_cited_frontend_resource_is_discovered_from_the_pages(self) -> None:
        self.assertEqual(
            task_names(["src/commonMain/resources/fieldSuggest.js"]),
            ["citationGates"],
        )

    def test_guarded_citation_page_selects_citation_gate(self) -> None:
        self.assertEqual(
            task_names(["dev_docs/small_language_anatomy.md"]),
            ["citationGates"],
        )

    def test_docs_fence_implementation_selects_citation_gate(self) -> None:
        self.assertEqual(task_names(["public/docs_hooks.py"]), ["citationGates"])

    def test_new_asset_guards_select_on_their_inputs(self) -> None:
        # 2026-11-06: a docs figure or video selects the size budget; a docs page does not.
        self.assertIn("checkDocAssetBudget", task_names(["public/docs/assets/alife_examples/physarum-gpu.png"]))
        self.assertIn("checkDocAssetBudget", task_names(["public/docs/assets/x/clip.mp4"]))
        self.assertIn("checkDocAssetBudget", task_names(["dev_docs/testing/doc_asset_budget_exceptions.json"]))
        self.assertNotIn("checkDocAssetBudget", task_names(["public/docs/alife_examples.md"]))
        self.assertIn("checkTranscriptRegistration",
                      task_names(["src/jvmMain/kotlin/afield/examples/DemoTranscriptExecSmokeTest.kt"]))
        self.assertNotIn("checkTranscriptRegistration",
                         task_names(["dev_docs/agents/transcripts/docs_capture/x.yaml"]))

    def test_citation_task_wiring_selects_citation_gate(self) -> None:
        self.assertEqual(task_names(["build.gradle.kts"]), ["checkPythonTools", "citationGates"])

    def test_reference_and_python_producers_select_the_python_suite(self) -> None:
        for path in (_REFERENCE_GENERATOR_REL, "public/docs/reference/graphics.md",
                     "tools/docs_voice/check_anchors.py", "tools/test_guard_corpora.py",
                     "tools/refactor-engine/src/main/kotlin/Parser.kt", "pyproject.toml"):
            with self.subTest(path=path):
                self.assertIn("checkPythonTools", task_names([path]))

    def test_transcript_change_selects_bundle_and_index(self) -> None:
        self.assertEqual(
            task_names(["dev_docs/agents/transcripts/hello.yaml"]),
            # citationGates because PersonalBoundaryTest reads transcript yaml: a box program is
            # committed inside one as literal text, so it can leak a private import.
            [
                "checkAgentTranscripts",
                "checkAgentTranscriptIndex", "checkDocsPublications",
                "checkTranscriptRegistration",
                "checkAgentTranscriptLayouts",
                "checkBoxIdioms",
                "checkBoxCodeFormat",
                "checkBoxCodeCompiles",
                "citationGates",
            ],
        )

    def test_every_population_the_layout_guard_audits_selects_it(self) -> None:
        # 2026-11-10: a docs_capture create with no frame (body_one_live) and two over-ceiling boxes
        # (forth_step_sequencer) landed because only demo paths selected the layout guard.
        for path in (
            "dev_docs/agents/transcripts/forth_step_sequencer.yaml",
            "dev_docs/agents/transcripts/docs_capture/body_one_live.yaml",
            "dev_docs/agents/demos/new_demo/metadata.edn",
            "dev_docs/agents/transcript_layout_exceptions.yaml",
            "src/jvmMain/kotlin/afield/tools/docs/AgentTranscriptLayoutGuard.kt",
        ):
            with self.subTest(path=path):
                self.assertIn("checkAgentTranscriptLayouts", task_names([path]))
        # Negative control: an unrelated agent note still selects nothing of the kind.
        self.assertNotIn("checkAgentTranscriptLayouts", task_names(["dev_docs/agents/notes.md"]))

    def test_new_demo_selects_its_registration_and_drift_guards(self) -> None:
        self.assertEqual(
            task_names(["dev_docs/agents/demos/new_demo/metadata.edn"]),
            ["checkAgentTranscriptLayouts", "checkAgentDemos", "checkPythonTools", "citationGates"],
        )
        # A build script is box code, so it also selects the idiom check.
        self.assertEqual(
            task_names(["dev_docs/agents/demos/new_demo/build.yaml"]),
            ["checkAgentTranscriptLayouts", "checkAgentDemos", "checkPythonTools", "checkBoxIdioms",
             "checkBoxCodeFormat", "citationGates"],
        )

    def test_docs_document_sidecar_selects_the_inline_copy_guard(self) -> None:
        self.assertIn("checkAgentDemos", task_names(["public/docs/assets/canonical_graphics/metadata.edn"]))
        self.assertIn("checkAgentDemos", task_names(["tools/presentation/example/field-demo/a_code_.kt"]))
        self.assertNotIn("checkAgentDemos", task_names(["public/docs/assets/agent_transcripts/x/metadata.edn"]))

    def test_unrelated_agent_document_does_not_select_demo_guards(self) -> None:
        self.assertEqual(task_names(["dev_docs/agents/notes.md"]), ["citationGates"])

    def test_a_lesson_sidecar_selects_the_idiom_check_and_the_boundary_gate(self) -> None:
        # citationGates for PersonalBoundaryTest: a loose `<uid>_code_.kt` sidecar is committed box
        # code, and the canonical_graphics bundle is where a private import once shipped.
        self.assertEqual(
            task_names(["public/docs/assets/canonical_graphics/abc_code_.kt"]),
            ["checkAgentDemos", "checkBoxIdioms", "checkBoxCodeFormat", "citationGates"],
        )

    def test_box_code_format_covers_authored_code_not_generated_or_recorded_copies(self) -> None:
        for path in ("dev_docs/agents/transcripts/hello.yaml", "templates/remote/_code_.kt", "public/docs/tour_data.md"):
            with self.subTest(path=path):
                self.assertIn("checkBoxCodeFormat", task_names([path]))
        for path in ("public/docs/assets/agent_transcripts/hello/abc_code_.kt", "public/docs/function_conversation.md",
                     "dev_docs/agents/demos/function_conversation_example/function_source_code_.kt",
                     "public/docs/reference/graphics.md"):
            with self.subTest(path=path):
                self.assertNotIn("checkBoxCodeFormat", task_names([path]))

    def test_box_code_format_runs_when_the_formatter_changes(self) -> None:
        import tools.check_staged_generated_artifacts as guard
        for path in guard.FORMATTER_INPUTS:
            with self.subTest(path=path):
                self.assertTrue((Path(guard.__file__).parent.parent / path).exists(), path)
                self.assertIn("checkBoxCodeFormat", task_names([path]))
        kotlin = (Path(guard.__file__).parent.parent / "src/jvmMain/kotlin/afield/examples/BoxCodeFormat.kt").read_text()
        for path in guard.FORMATTER_INPUTS:
            self.assertIn(f'"{path}"', kotlin, "BoxCodeFormat.FORMATTER_INPUTS must list the same paths")

    def test_materialized_transcript_selects_bundle_and_index(self) -> None:
        self.assertEqual(
            task_names(["public/docs/assets/agent_transcripts/hello/metadata.edn"]),
            [
                "checkAgentTranscripts",
                "checkAgentTranscriptIndex", "checkDocsPublications",
                "citationGates",
            ],
        )

    def test_template_change_also_selects_the_private_boundary_gate(self) -> None:
        # A template's box code lives in `metadata.edn` as an `#afield/file-inline` string, one of
        # the three committed forms PersonalBoundaryTest reads.
        self.assertEqual(
            task_names(["templates/hello/metadata.edn"]),
            ["checkAgentDemos", "citationGates"],
        )

    def test_unrelated_change_selects_nothing(self) -> None:
        self.assertEqual(task_names(["README.md"]), [])

    def test_relevant_unstaged_output_blocks_worktree_based_check(self) -> None:
        guards = guards_for_paths(["src/jvmMain/kotlin/afield/ui/controls/Controls.kt"])
        self.assertEqual(
            conflicting_unstaged_paths(
                guards,
                ["public/docs/reference/controls.md", "README.md"],
            ),
            ["public/docs/reference/controls.md"],
        )


class PythonToolScopeTests(unittest.TestCase):
    """Which `tools/test_*.py` suites a guard run needs, from what changed."""

    def test_regenerated_reference_pages_run_only_their_readers(self) -> None:
        # The lander's own regeneration commit: every Kotlin landing rewrites these pages, and until
        # 2026-11-10 that ran all ~120 suites. The voice boards read the real reference tree.
        scope = python_tool_modules_for_paths(["public/docs/reference/math.md", "public/docs/reference/index.md"])
        self.assertIsNotNone(scope)
        self.assertIn("tools.test_docs_voice_detectors", scope)
        self.assertIn("tools.test_check_staged_generated_artifacts", scope)
        self.assertNotIn("tools.test_land", scope)
        self.assertLess(len(scope), 20)

    def test_a_new_demo_runs_the_suites_that_read_demos(self) -> None:
        scope = python_tool_modules_for_paths(["dev_docs/agents/demos/new_demo/metadata.edn"])
        self.assertIn("tools.test_check_box_idioms", scope)
        self.assertNotIn("tools.test_docs_voice_detectors", scope)

    def test_the_completion_scrape_runs_its_readers(self) -> None:
        scope = python_tool_modules_for_paths(["tools/completion-corpus/scraped.tsv"])
        self.assertIn("tools.test_completion_diff", scope)

    def test_python_tooling_or_a_build_file_runs_everything(self) -> None:
        for path in ("tools/land.py", "tools/docs_voice/check_anchors.py", "build.gradle.kts", "uv.lock",
                     "tools/refactor-engine/src/main/kotlin/Engine.kt"):
            with self.subTest(path=path):
                self.assertIsNone(python_tool_modules_for_paths(["public/docs/reference/math.md", path]))

    def test_paths_the_suite_does_not_read_select_nothing(self) -> None:
        # Built, not literal: a suite that spells a repo file out in full is taken to read it,
        # and this one would then select itself.
        unread = ["src/jvmMain/kotlin/afield/audio/" + "Piano.kt", "public/docs/" + "eigendrum.md"]
        self.assertEqual(python_tool_modules_for_paths(unread), [])

    def test_a_page_named_only_by_an_imported_checker_runs_its_suite(self) -> None:
        # 2026-11-30: a gallery entry without a figure landed because the scope matched test files
        # alone, and `test_check_transcript_gallery_figures` never names the page;
        # `check_transcript_gallery_figures`, which it imports, does.
        page = "public/docs/agent_transcripts.md"
        self.assertIn("checkPythonTools", task_names([page]))
        scope = python_tool_modules_for_paths([page])
        self.assertIsNotNone(scope)
        self.assertIn("tools.test_check_transcript_gallery_figures", scope)
        self.assertNotIn("tools.test_land", scope)

    def test_every_corpus_input_has_a_scope(self) -> None:
        # A corpus input with no scope would run the whole suite again, silently undoing the saving.
        for path in ("dev_docs/agents/demos/x/metadata.edn", _REFERENCE_GENERATOR_REL,
                     "public/docs/reference/graphics.md", "tools/completion-corpus/name-fixtures.tsv"):
            with self.subTest(path=path):
                self.assertIn("checkPythonTools", task_names([path]))
                self.assertIsNotNone(python_tool_modules_for_paths([path]))


class ReferenceSourceRootsTests(unittest.TestCase):
    """The codebase-reference predicate must select the *generator's* population, not a copy of it.

    Until 2026-09-18 ``_reference_input`` named two source roots while
    ``StdlibReferenceGenerator.SOURCE_ROOTS`` named seventeen. Measured over ``git ls-files`` in a
    nightly worktree at ``4546d72b5``: 402 tracked ``.kt`` files sit under the generator's roots,
    of which the old predicate selected 170, so **232 were staged-able with the staleness guard
    never firing**. Three branches did that on 2026-09-17 and two were caught only because they
    also happened to stage a Markdown file.

    Every test here asserts its own premise first, so that a generator that moves or is reshaped
    fails **by name** rather than turning these into tautologies over an empty root list.
    """

    def test_the_generator_this_predicate_reads_is_where_we_think_it_is(self) -> None:
        generator = REPO / _REFERENCE_GENERATOR_REL
        self.assertTrue(
            generator.is_file(),
            f"{_REFERENCE_GENERATOR_REL} is gone. The predicate derives its population from that "
            "file; if the generator moved, re-point _REFERENCE_GENERATOR_REL rather than letting "
            "the guard fall back to a hand-written list.",
        )
        self.assertIsNotNone(
            _SOURCE_ROOTS_DECL.search(generator.read_text()),
            "no `private val SOURCE_ROOTS = listOf(...)` block in the generator — the declaration "
            "this predicate parses was renamed or reformatted.",
        )

    def test_every_generator_root_selects_the_reference_guard(self) -> None:
        roots = _reference_source_roots()
        self.assertEqual(roots, ("src/jvmMain/kotlin",))
        for root in roots:
            with self.subTest(root=root):
                self.assertIn(
                    "checkCodebaseReference",
                    task_names([f"{root}/Planted.kt"]),
                    f"{root} is a generateCodebaseReference input and the pre-commit predicate "
                    "cannot see it",
                )

    def test_the_packages_that_were_blind_are_still_covered(self) -> None:
        # Named one at a time, not as a loop over the parsed list, so deleting a root from the
        # generator fails here instead of shrinking the loop to nothing. These are the four the
        # 2026-09-17 evidence actually caught: +43 public symbols under `afield/four` went by
        # unguarded, and `afield/stacksl` was in neither branch of the old predicate.
        for root in (
            "src/jvmMain/kotlin/afield/audio/synth",
            "src/jvmMain/kotlin/afield/simulation/physics",
            "src/jvmMain/kotlin/afield/graphics/scene/fabricated",
            "src/jvmMain/kotlin/afield/lang/stacksl",
        ):
            with self.subTest(root=root):
                self.assertIn("checkCodebaseReference", task_names([f"{root}/Planted.kt"]))

    def test_the_generator_itself_is_an_input(self) -> None:
        # Its blurbs and extraction rules affect every page, as well as the source population.
        self.assertIn("checkCodebaseReference", task_names([_REFERENCE_GENERATOR_REL]))

    def test_a_package_outside_the_generator_roots_is_still_not_selected(self) -> None:
        # The complete JVM catalog includes server internals; JS and standalone tool source
        # remain outside this generator's population.
        self.assertIn("checkCodebaseReference", task_names(["src/jvmMain/kotlin/afield/app/server/Server.kt"]))
        self.assertNotIn(
            "checkCodebaseReference",
            task_names(["src/jsMain/kotlin/afield/app/client/Main.kt"]),
        )
        self.assertNotIn("checkCodebaseReference", task_names(["tools/refactor-engine/src/main/kotlin/Main.kt"]))

    def test_single_line_list_does_not_consume_later_comments_and_lists(self) -> None:
        self.assertEqual(_parse_reference_source_roots('''private val SOURCE_ROOTS = listOf("src/jvmMain/kotlin")
/** "read the source" */
private val OTHER = listOf(
    "unrelated/path"
    )
'''), ("src/jvmMain/kotlin",))

    def test_multiline_list_ignores_quoted_comments(self) -> None:
        self.assertEqual(_parse_reference_source_roots('''private val SOURCE_ROOTS = listOf(
    // "not/a/root" )
    "src/first", /* "also/not/a/root" */
    "src/second",
)
'''), ("src/first", "src/second"))

    def test_nonliteral_roots_fail_closed(self) -> None:
        for body in ('rootPath()', '"src/first" + suffix', '"$generated"', ''):
            with self.subTest(body=body), self.assertRaises(ReferenceRootsUnreadable):
                _parse_reference_source_roots('private val SOURCE_ROOTS = listOf(' + body + ')')

    def test_non_kotlin_files_under_a_root_are_not_inputs(self) -> None:
        self.assertFalse(_reference_input("src/jvmMain/kotlin/afield/lang/stacksl/notes.txt"))

    def test_a_missing_generator_raises_instead_of_passing_vacuously(self) -> None:
        # The recorded soft spot is `if (!file.exists()) return`. This asserts the opposite:
        # an unreadable generator is an error, never an empty population.
        _reference_source_roots.cache_clear()
        self.addCleanup(_reference_source_roots.cache_clear)
        try:
            with unittest.mock.patch(
                "tools.check_staged_generated_artifacts.Path.is_file", return_value=False
            ):
                with self.assertRaises(ReferenceRootsUnreadable):
                    _reference_source_roots()
        finally:
            _reference_source_roots.cache_clear()


class PrivateBoundarySelectionTests(unittest.TestCase):
    """The selection of ``citationGates`` for ``PersonalBoundaryTest``'s own corpus.

    That guard walks ``src/**``, ``dev_docs/**``, ``public/docs/**`` and ``templates/**``. Before
    this selection existed, a change staging only ``dev_docs/agents/**`` — an agent's evidence
    directory, where the failure the guard was written for happens — selected nothing, at commit
    time or at landing.
    """

    def test_agent_evidence_kotlin_selects_the_boundary_gate(self) -> None:
        self.assertIn("citationGates", task_names(["dev_docs/agents/demos/house_audit/probe.kt"]))

    def test_agent_evidence_patch_selects_the_boundary_gate(self) -> None:
        # A patch carries the body of what it changes, so it quotes source rather than naming it.
        for path in (
            "dev_docs/agents/demos/house_audit/changes.patch",
            "dev_docs/agents/demos/house_audit/changes.diff",
        ):
            with self.subTest(path=path):
                self.assertIn("citationGates", task_names([path]))

    def test_an_unscanned_extension_under_dev_docs_still_selects_nothing(self) -> None:
        # The widening is the guard's population, not "everything under dev_docs".
        self.assertEqual(task_names(["dev_docs/agents/artifacts/house_audit/window.png"]), [])

    def test_the_private_tree_itself_is_not_an_input(self) -> None:
        # It is gitignored and the guard excludes it; selecting on it would be meaningless.
        self.assertEqual(task_names(["src/personal/x/y.patch"]), [])

    def test_the_population_is_read_from_the_guard(self) -> None:
        roots, extensions = _personal_boundary_corpus()
        for root in ("src/jvmTest", "dev_docs", "public/docs", "templates"):
            with self.subTest(root=root):
                self.assertIn(root, roots)
        for extension in ("kt", "md", "edn", "yaml", "patch", "diff"):
            with self.subTest(extension=extension):
                self.assertIn(extension, extensions)

    def test_an_unreadable_guard_raises_instead_of_selecting_nothing(self) -> None:
        self.assertTrue((REPO / _PERSONAL_BOUNDARY_REL).is_file(), _PERSONAL_BOUNDARY_REL)
        _personal_boundary_corpus.cache_clear()
        self.addCleanup(_personal_boundary_corpus.cache_clear)
        try:
            with unittest.mock.patch(
                "tools.check_staged_generated_artifacts.Path.is_file", return_value=False
            ):
                with self.assertRaises(PersonalBoundaryCorpusUnreadable):
                    _personal_boundary_corpus()
        finally:
            _personal_boundary_corpus.cache_clear()


class MergeSelectionTests(unittest.TestCase):
    """The ``--since`` path, which exists for work that arrives by pull rather than by commit."""

    def test_the_2026_08_13_regression_selects_both_guards_that_went_red(self) -> None:
        # 090279a36 "Bridge Field audio renders into analysis" added a stdlib source file and an
        # agent transcript, regenerated neither artifact, and turned two gates red on main for
        # nearly a day. These are the paths it touched; both guards must be selected from them.
        self.assertEqual(
            task_names(
                [
                    "src/jvmMain/kotlin/afield/audio/ai/RenderedAudioAnalysis.kt",
                    "public/docs/assets/agent_transcripts/audio_render_analysis/metadata.edn",
                ]
            ),
            [
                "checkCodebaseReference",
                "checkKDocAttachment",
                "checkAgentTranscripts",
                "checkAgentTranscriptIndex", "checkDocsPublications",
                "citationGates",
            ],
        )


class HookInstallTests(unittest.TestCase):
    """Installing must not discard Git LFS's hooks, which already own ``post-merge`` here."""

    def setUp(self) -> None:
        self.tmp = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.tmp, ignore_errors=True)
        subprocess.run(["git", "init", "--quiet", str(self.tmp)], check=True)
        (self.tmp / "tools/hooks").mkdir(parents=True)
        for name in ("pre-commit", "post-merge", "reference-transaction"):
            shutil.copyfile(REPO / "tools/hooks" / name, self.tmp / "tools/hooks" / name)
        shutil.copyfile(
            REPO / "tools/install_git_hooks.py", self.tmp / "tools/install_git_hooks.py"
        )
        (self.tmp / "tools/check_staged_generated_artifacts.py").write_text("# stub\n")

    def _install(self) -> subprocess.CompletedProcess[str]:
        return subprocess.run(
            ["python3", "tools/install_git_hooks.py"],
            cwd=self.tmp,
            capture_output=True,
            text=True,
        )

    def _hooks(self) -> Path:
        return self.tmp / ".git/hooks"

    def test_installs_every_hook(self) -> None:
        self.assertEqual(self._install().returncode, 0)
        for name in ("pre-commit", "post-merge", "reference-transaction"):
            hook = self._hooks() / name
            self.assertTrue(hook.exists(), name)
            self.assertTrue(os.access(hook, os.X_OK), f"{name} not executable")

    def test_foreign_hook_is_preserved_and_chained_not_discarded(self) -> None:
        lfs = self._hooks() / "post-merge"
        lfs.parent.mkdir(parents=True, exist_ok=True)
        lfs.write_text("#!/bin/sh\ngit lfs post-merge \"$@\"\n")
        os.chmod(lfs, 0o755)

        self.assertEqual(self._install().returncode, 0)

        preserved = self._hooks() / "post-merge.local"
        self.assertTrue(preserved.exists(), "LFS hook was discarded")
        self.assertIn("git lfs post-merge", preserved.read_text())
        self.assertIn("post-merge.local", (self._hooks() / "post-merge").read_text())

    def test_reinstalling_is_idempotent_and_does_not_chain_to_itself(self) -> None:
        lfs = self._hooks() / "post-merge"
        lfs.parent.mkdir(parents=True, exist_ok=True)
        lfs.write_text("#!/bin/sh\ngit lfs post-merge \"$@\"\n")
        os.chmod(lfs, 0o755)

        self.assertEqual(self._install().returncode, 0)
        self.assertEqual(self._install().returncode, 0)

        preserved = (self._hooks() / "post-merge.local").read_text()
        self.assertIn("git lfs post-merge", preserved)
        self.assertNotIn("check_staged_generated_artifacts", preserved)

    def test_refuses_when_preserving_would_clobber_a_different_saved_hook(self) -> None:
        hooks = self._hooks()
        hooks.mkdir(parents=True, exist_ok=True)
        (hooks / "post-merge").write_text("#!/bin/sh\necho one\n")
        (hooks / "post-merge.local").write_text("#!/bin/sh\necho something else\n")

        result = self._install()

        self.assertEqual(result.returncode, 1)
        self.assertIn("Resolve by hand", result.stderr)
        self.assertEqual((hooks / "post-merge.local").read_text(), "#!/bin/sh\necho something else\n")


class PostMergeHookFiresTests(unittest.TestCase):
    """A real ``git merge``, to prove the ORIG_HEAD wiring and the LFS chain actually work."""

    def setUp(self) -> None:
        self.tmp = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.tmp, ignore_errors=True)
        self.env = {
            **os.environ,
            "GIT_AUTHOR_NAME": "t",
            "GIT_AUTHOR_EMAIL": "t@t",
            "GIT_COMMITTER_NAME": "t",
            "GIT_COMMITTER_EMAIL": "t@t",
        }
        self._git("init", "--quiet", "--initial-branch=main", ".")
        (self.tmp / "tools/hooks").mkdir(parents=True)
        shutil.copyfile(REPO / "tools/hooks/post-merge", self.tmp / "tools/hooks/post-merge")

        # A stub standing in for the real guard: records the arguments it was handed, so the test
        # asserts on the wiring rather than on Gradle.
        (self.tmp / "tools/check_staged_generated_artifacts.py").write_text(
            "import sys, pathlib\n"
            "# accepts \"--report\", which the hook checks for before calling it\n"
            "pathlib.Path('guard-ran.txt').write_text(' '.join(sys.argv[1:]))\n"
        )
        (self.tmp / "seed.txt").write_text("seed\n")
        self._git("add", "-A")
        self._git("commit", "--quiet", "-m", "seed")

        hooks = self.tmp / ".git/hooks"
        hooks.mkdir(parents=True, exist_ok=True)
        (hooks / "post-merge.local").write_text(
            "#!/bin/sh\necho chained >> lfs-ran.txt\n"
        )
        os.chmod(hooks / "post-merge.local", 0o755)
        shutil.copyfile(REPO / "tools/hooks/post-merge", hooks / "post-merge")
        os.chmod(hooks / "post-merge", 0o755)

    def _git(self, *args: str) -> str:
        return subprocess.run(
            ["git", *args], cwd=self.tmp, check=True, capture_output=True, text=True, env=self.env
        ).stdout

    def _merge_a_side_branch(self) -> None:
        self._git("checkout", "--quiet", "-b", "side")
        (self.tmp / "brought-in.txt").write_text("from another clone\n")
        self._git("add", "-A")
        self._git("commit", "--quiet", "-m", "work authored elsewhere")
        self._git("checkout", "--quiet", "main")
        self._git("merge", "--quiet", "--no-ff", "-m", "merge side", "side")

    def test_merge_runs_the_guard_against_orig_head_and_still_runs_lfs(self) -> None:
        self._merge_a_side_branch()

        ran = self.tmp / "guard-ran.txt"
        self.assertTrue(ran.exists(), "post-merge hook did not run the guard")
        self.assertEqual(ran.read_text(), "--since ORIG_HEAD --report")
        self.assertTrue((self.tmp / "lfs-ran.txt").exists(), "chained LFS hook did not run")

    def test_skip_env_var_disables_the_guard_but_not_the_chained_hook(self) -> None:
        self.env["FIELD_SKIP_MERGE_GUARD"] = "1"

        self._merge_a_side_branch()

        self.assertFalse((self.tmp / "guard-ran.txt").exists(), "guard ran despite the opt-out")
        self.assertTrue((self.tmp / "lfs-ran.txt").exists(), "opt-out wrongly skipped LFS too")


if __name__ == "__main__":
    unittest.main()
