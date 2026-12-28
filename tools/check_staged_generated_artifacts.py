#!/usr/bin/env python3
"""Run artifact and documentation-contract guards affected by a staged commit or merge.

The checks themselves operate on the working tree, not Git's index.  To avoid a
false pass, this command refuses to check an artifact when an unstaged input or
output could make the working tree differ from what is about to be committed.

``--since <rev>`` selects from what changed between ``<rev>`` and ``HEAD`` instead
of from the index.  That is the ``post-merge`` case, and it exists because the
pre-commit path structurally cannot cover it: hooks live in ``.git/hooks``, which
is per-clone and is never transported by Git, so work authored in another clone
and brought in by ``git pull`` has never passed a hook here.  Every generated
artifact that went stale on ``main`` between 2026-08-08 and 2026-08-14 arrived
that way.
"""

from __future__ import annotations

import argparse
import ast
import functools
import json
import re
import subprocess
import sys
from dataclasses import dataclass
from pathlib import Path
from typing import Callable, Iterable


PathPredicate = Callable[[str], bool]


def _under(path: str, root: str) -> bool:
    return path == root or path.startswith(f"{root}/")


def _kotlin_source(path: str) -> bool:
    return _under(path, "src") and path.endswith(".kt")


_REFERENCE_GENERATOR_REL = "src/jvmMain/kotlin/afield/tools/docs/StdlibReferenceGenerator.kt"
_SOURCE_ROOTS_DECL = re.compile(r"\bprivate\s+val\s+SOURCE_ROOTS\s*=\s*listOf\s*\(")
_KOTLIN_STRING = re.compile(r'"([^"\n]+)"')


class ReferenceRootsUnreadable(RuntimeError):
    """`SOURCE_ROOTS` could not be read out of the generator.

    Raised rather than falling back to a hard-coded list, because a silent fallback is the defect
    this whole derivation exists to remove: the guard would keep passing over whatever the fallback
    happened to name on the day the generator moved.
    """


def _parse_reference_source_roots(text: str) -> tuple[str, ...]:
    """Read a literal Kotlin list, stopping at its own closing parenthesis.

    Formatting and comments may change; expressions/interpolations need an explicit
    parser update rather than a guessed population.
    """
    match = _SOURCE_ROOTS_DECL.search(text)
    if match is None:
        raise ReferenceRootsUnreadable("no private val SOURCE_ROOTS = listOf(...) declaration")
    pos, roots, need_value = match.end(), [], True
    while pos < len(text):
        trivia = re.match(r"(?:\s+|//[^\n]*|/\*.*?\*/)+", text[pos:], re.S)
        if trivia:
            pos += trivia.end()
        if text[pos:pos + 1] == ")":
            if not roots:
                raise ReferenceRootsUnreadable("SOURCE_ROOTS is empty")
            return tuple(roots)
        if not need_value:
            if text[pos:pos + 1] != ",":
                break
            pos += 1
            need_value = True
            continue
        if text[pos:pos + 1] != '"':
            break
        try:
            value, end = json.JSONDecoder().raw_decode(text, pos)
        except ValueError as error:
            raise ReferenceRootsUnreadable("invalid SOURCE_ROOTS string") from error
        if not isinstance(value, str) or not value or "$" in value:
            break
        roots.append(value)
        pos, need_value = end, False
    raise ReferenceRootsUnreadable("SOURCE_ROOTS must be a closed list of literal path strings")


@functools.lru_cache(maxsize=1)
def _reference_source_roots() -> tuple[str, ...]:
    """The source roots ``generateCodebaseReference`` actually reads, from the generator itself.

    Derived, never copied. This predicate used to name two roots —
    ``afield/stdlib`` and ``afield/visualization`` — while
    :data:`afield.tools.docs.StdlibReferenceGenerator.SOURCE_ROOTS` named seventeen. Measured over
    ``git ls-files`` in this worktree on 2026-09-18: **402** tracked ``.kt`` files sit under the
    generator's roots and the old two-root predicate selected **170** of them, so **232 (58%)** of
    the generator's own input set could be staged with the staleness guard never firing. Three
    branches did exactly that on 2026-09-17, and two of them were caught only incidentally,
    because they happened to also stage a Markdown file under ``public/docs`` — so whether an
    agent was made to commit regenerated pages was decided by whether it touched a ``.md``, not by
    whether it changed the API.

    Keeping a second hand-written path list is how ``stdlib/shaders.kt`` once escaped the
    completion-corpus guard. One list, read from the thing that owns it.

    Deliberately *not* derived: the generator's ``EXCLUDE_PREFIXES``. Selecting an excluded file
    over-runs one gate, which costs time; failing to select an included one is the defect. The
    asymmetry is the whole point, so the conservative direction is the coarser read.
    """
    repo = Path(__file__).resolve().parents[1]
    generator = repo / _REFERENCE_GENERATOR_REL
    if not generator.is_file():
        raise ReferenceRootsUnreadable(
            f"{_REFERENCE_GENERATOR_REL} is missing — the codebase-reference generator moved. "
            "Point _REFERENCE_GENERATOR_REL at its new home; do not re-introduce a copy of "
            "SOURCE_ROOTS here."
        )
    return _parse_reference_source_roots(generator.read_text())


def _reference_input(path: str) -> bool:
    # The generator is its own input: every page's text comes out of this file's blurbs, category
    # map and renderers, so editing it restages all 20 committed pages. It is not under any of
    # SOURCE_ROOTS, so it has to be named.
    if path == _REFERENCE_GENERATOR_REL:
        return True
    if _under(path, "public/docs") and path.endswith(".md"):
        return True
    return path.endswith(".kt") and any(
        _under(path, root) for root in _reference_source_roots()
    )


def _transcript_input(path: str) -> bool:
    return (
        _under(path, "dev_docs/agents/transcripts")
        or _under(path, "public/docs/assets/agent_transcripts")
        or path == "public/docs/agent_transcripts.md"
        or path == "src/jvmMain/kotlin/afield/examples/AgentTranscriptMaterializer.kt"
        # Every starting point ships a copy of this as its AGENTS.md.
        or path == "templates/WORKSPACE_AGENTS.md"
    )


def _demo_input(path: str) -> bool:
    # A new demo has no existing ledger entry to touch, so its own path must select the guards.
    return _under(path, "dev_docs/agents/demos")


def _transcript_layout_input(path: str) -> bool:
    # AgentTranscriptLayoutGuard audits every create frame under dev_docs/agents/transcripts as well as
    # the demos. Selecting it on demo paths alone let two transcripts land with a frameless box and two
    # over-ceiling boxes (aa84996868, 5bd7b02d7a, 2026-11-10), because no landing ran the guard.
    return (
        _demo_input(path)
        or _under(path, "dev_docs/agents/transcripts")
        or path in {
            "dev_docs/agents/transcript_layout_exceptions.yaml",
            "src/jvmMain/kotlin/afield/tools/docs/AgentTranscriptLayoutGuard.kt",
        }
    )


# The authored documents AgentDemoDriftGuard visits beside the demos: each directory directly under
# one of these roots. Keep in step with AUTHORED_ROOTS there.
_AUTHORED_DOCUMENT_ROOTS = ("public/docs/assets", "templates", "tools/presentation/example")
_SIDECAR_SUFFIXES = (".edn", ".kt", ".glsl", ".js", ".yaml")


def _saved_document_input(path: str) -> bool:
    # metadata.edn or a sidecar directly in an authored document: either side of an inline copy.
    if _demo_input(path):
        return True
    return path.endswith(_SIDECAR_SUFFIXES) and any(
        path.startswith(root + "/") and path.count("/") == root.count("/") + 2 for root in _AUTHORED_DOCUMENT_ROOTS
    )


def _box_code_input(path: str) -> bool:
    # The checker's own definition of its corpus, so the two cannot disagree about a path.
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    from check_box_idioms import in_corpus

    return in_corpus(path)


_PACKAGED_PAGES = frozenset(
    f"public/docs/{name}_conversation.md" for name in ("function", "rectsl", "stacksl", "stackauto")
)


# The formatter itself. A change here can reformat files the branch never touched, so the guard
# selects on it and BoxCodeFormat.guardScope then checks the whole corpus. Keep the two lists equal.
FORMATTER_INPUTS = (
    "src/jvmMain/kotlin/afield/examples/BoxCodeFormat.kt",
    "libs/ktfmt-0.65-SNAPSHOT-kotlin-2.5.jar",
)


def _formatted_box_code(path: str) -> bool:
    if path in FORMATTER_INPUTS:
        return True
    # BoxCodeFormat.allCorpora: top-level transcripts, *_code_.kt sidecars outside the generated
    # starting points, and the docs pages directly under public/docs.
    if path.startswith(("public/docs/assets/agent_transcripts/", "dev_docs/agents/demos/function_conversation_example/")) or path in _PACKAGED_PAGES:
        return False
    return (
        _compiled_transcript(path)
        or path.endswith("_code_.kt")
        or (_demo_input(path) and path.count("/") == 4 and path.endswith(("/build.yaml", "/verify.yaml")))
        or (path.startswith("public/docs/") and path.count("/") == 2 and path.endswith(".md"))
    )


def _compiled_transcript(path: str) -> bool:
    # Top-level transcripts only: that is what BoxCodeCompileGuard compiles.
    return path.startswith("dev_docs/agents/transcripts/") and path.count("/") == 3 and path.endswith(".yaml")


def _completion_input(path: str) -> bool:
    """Whether a landing must re-harvest ``tools/completion-corpus/boxes``.

    Only when the harvester or its committed output changes. A transcript, template, macro or
    compiler change also moves the harvest, but those were most landings, and the harvest cost
    each of them one to three minutes (ten on 2026-11-11, on a loaded machine) for fixtures that
    feed only ``jvmTest``, which no landing runs. The ``completion-corpus`` routine
    (``routines/completion-corpus/``) re-harvests ``main`` nightly and lands the refresh before
    nightly CI's ``docsGates`` checks it, so the corpus trails the transcripts by at most a day.
    """
    return _under(path, "tools/completion-corpus/boxes") or path in {
        "src/jvmMain/kotlin/afield/runtime/completion/CompletionCorpus.kt",
        "src/jvmMain/kotlin/afield/runtime/completion/CompletionCorpusHarvest.kt",
    }


_CITATION_TEST_SOURCES = {
    "src/jvmTest/kotlin/afield/tools/docs/CitationContractTest.kt",
    "src/jvmTest/kotlin/afield/tools/docs/CitationGuard.kt",
    "src/jvmTest/kotlin/afield/tools/docs/DocsFenceTreatmentTest.kt",
    "src/jvmTest/kotlin/afield/tools/docs/DocsGatesWiringTest.kt",
    "src/jvmTest/kotlin/afield/tools/docs/SmallLanguageAnatomyTest.kt",
    "src/jvmTest/kotlin/afield/geometry/path/CloseNodeCitationDriftTest.kt",
    "src/jvmTest/kotlin/afield/app/server/ServerSurfaceLedgerTest.kt",
}
_CITATION_EXTENSIONS = "kt|js|md|py|kts|html|swift|glsl|json|yml|yaml"
_CITATION_LEDGER_PATH = re.compile(
    rf"`([A-Za-z0-9_./-]+\.(?:{_CITATION_EXTENSIONS})):\d+`\s*\|"
)
_CITATION_SYMBOL_PATH = re.compile(
    rf"`([A-Za-z0-9_./-]+\.(?:{_CITATION_EXTENSIONS}))(?::\d+)?#[^`]+`"
)
_GUARDED_PAGE = re.compile(r'"(dev_docs/[^"\n]+\.md)"\s+to\s+\d+')
_CLOSE_NODE_PATH = re.compile(
    rf'Triple\("([A-Za-z0-9_./-]+\.(?:{_CITATION_EXTENSIONS}))",\s*\d+,'
)


@functools.lru_cache(maxsize=1)
def _citation_input_paths() -> frozenset[str]:
    """Read the citation registries instead of maintaining a second source-path list here."""
    repo = Path(__file__).resolve().parents[1]
    contract_source = repo / "src/jvmTest/kotlin/afield/tools/docs/CitationContractTest.kt"
    close_source = repo / "src/jvmTest/kotlin/afield/geometry/path/CloseNodeCitationDriftTest.kt"

    guarded_pages = set(_GUARDED_PAGE.findall(contract_source.read_text()))
    guarded_pages.add("dev_docs/fline_close_nodes.md")

    cited_names: set[str] = set()
    for page in guarded_pages:
        page_file = repo / page
        if not page_file.is_file():
            # Keep the missing page itself in the input set. citationGates will explain the broken
            # registry; selection must not crash before Gradle gets that chance.
            continue
        text = page_file.read_text()
        cited_names.update(_CITATION_LEDGER_PATH.findall(text))
        cited_names.update(_CITATION_SYMBOL_PATH.findall(text))
    if close_source.is_file():
        cited_names.update(_CLOSE_NODE_PATH.findall(close_source.read_text()))

    # Read both the staged tree and HEAD. A deleted cited file is absent from `git ls-files` after
    # `git add -u`, but its old path must still select the guard that reports the broken citation.
    tracked = set(_git_paths(repo, "ls-files"))
    tracked.update(_git_paths(repo, "ls-tree", "-r", "--name-only", "HEAD"))
    resolved = set(guarded_pages)
    for cited in cited_names:
        # Full repo-relative citations take this branch. Abbreviated citations deliberately match
        # every tracked suffix here: a newly ambiguous path must still select the guard that will
        # reject it, rather than disappearing from the pre-commit input set.
        if cited in tracked:
            resolved.add(cited)
        else:
            suffix = f"/{cited}"
            resolved.update(path for path in tracked if path.endswith(suffix))

    resolved.update(_CITATION_TEST_SOURCES)
    resolved.update({"build.gradle.kts", "public/docs_hooks.py"})
    return frozenset(resolved)


_PERSONAL_BOUNDARY_REL = "src/jvmTest/kotlin/afield/tools/docs/PersonalBoundaryTest.kt"
_SCAN_ROOTS_DECL = re.compile(r"private val SCAN_ROOTS = listOf\((.*?)\n\s*\)", re.DOTALL)
_SCAN_EXTENSIONS_DECL = re.compile(r"private val SCAN_EXTENSIONS = setOf\((.*?)\)", re.DOTALL)


class PersonalBoundaryCorpusUnreadable(RuntimeError):
    """``SCAN_ROOTS`` / ``SCAN_EXTENSIONS`` could not be read out of ``PersonalBoundaryTest``.

    Raised rather than falling back to a copy, for the reason :class:`ReferenceRootsUnreadable`
    gives: a silent fallback would keep selecting whatever the copy named on the day the guard moved.
    """


@functools.lru_cache(maxsize=1)
def _personal_boundary_corpus() -> tuple[tuple[str, ...], frozenset[str]]:
    """The roots and extensions ``PersonalBoundaryTest`` walks, read out of the guard itself.

    ``citationGates`` runs that guard, and its subject is not the citation corpus: it walks
    ``src/**``, ``dev_docs/**``, ``public/docs/**`` and ``templates/**`` for a committed file that
    imports a private package, declares itself into one, or cites a path inside ``src/personal/``.
    The citation selection below reaches ``src/jvmMain/**.kt``, ``public/docs/**.md`` and the files
    the citation registries name, so a change staging only ``dev_docs/agents/**`` — an agent's
    evidence directory, which is where that guard's failure happens — or only a template's
    ``metadata.edn`` selected no gate that reads it, at commit time or at landing.

    Derived rather than copied: widening ``SCAN_ROOTS`` or ``SCAN_EXTENSIONS`` there widens the
    trigger here.
    """
    repo = Path(__file__).resolve().parents[1]
    guard = repo / _PERSONAL_BOUNDARY_REL
    if not guard.is_file():
        raise PersonalBoundaryCorpusUnreadable(
            f"{_PERSONAL_BOUNDARY_REL} is missing — the private-boundary guard moved. Point "
            "_PERSONAL_BOUNDARY_REL at its new home; do not copy its corpus here."
        )
    source = guard.read_text()
    roots_match = _SCAN_ROOTS_DECL.search(source)
    extensions_match = _SCAN_EXTENSIONS_DECL.search(source)
    if roots_match is None or extensions_match is None:
        raise PersonalBoundaryCorpusUnreadable(
            f"no `private val SCAN_ROOTS = listOf(...)` / `private val SCAN_EXTENSIONS = setOf(...)` "
            f"in {_PERSONAL_BOUNDARY_REL} — the declarations this predicate reads were renamed or "
            "reshaped. Update the regexes; do not copy the lists here."
        )
    roots = tuple(_KOTLIN_STRING.findall(roots_match.group(1)))
    extensions = frozenset(_KOTLIN_STRING.findall(extensions_match.group(1)))
    if not roots or not extensions:
        raise PersonalBoundaryCorpusUnreadable(
            f"SCAN_ROOTS or SCAN_EXTENSIONS in {_PERSONAL_BOUNDARY_REL} parsed to an empty list"
        )
    return roots, extensions


def _personal_boundary_input(path: str) -> bool:
    """Whether ``path`` is in the population ``PersonalBoundaryTest`` reads."""
    roots, extensions = _personal_boundary_corpus()
    if _under(path, "src/personal"):
        return False
    return any(_under(path, root) for root in roots) and path.rsplit(".", 1)[-1] in extensions


def _citation_input(path: str) -> bool:
    if path in _citation_input_paths():
        return True
    # Three tests intentionally discover their inputs rather than cite a fixed list:
    # DocsFenceTreatmentTest checks every published Markdown page, ServerSurfaceLedgerTest
    # inventories the complete server route/command source surface, and PersonalBoundaryTest walks
    # the corpus `_personal_boundary_corpus` reads out of it.
    return (
        (_under(path, "public/docs") and path.endswith(".md"))
        or (_under(path, "src/jvmMain/kotlin/afield") and path.endswith(".kt"))
        or _personal_boundary_input(path)
    )


@dataclass(frozen=True)
class Guard:
    task: str
    description: str
    input_matches: PathPredicate
    output_roots: tuple[str, ...] = ()

    def is_relevant(self, path: str) -> bool:
        return self.input_matches(path) or any(_under(path, root) for root in self.output_roots)


@functools.lru_cache(maxsize=1)
def _scraped_completion_docs() -> frozenset[str]:
    producer = Path(__file__).with_name("scrape_completion_corpus.py")
    for node in ast.parse(producer.read_text()).body:
        if isinstance(node, ast.Assign) and any(
            isinstance(target, ast.Name) and target.id == "DOCS" for target in node.targets
        ):
            return frozenset(f"public/docs/{name}.md" for name in ast.literal_eval(node.value))
    raise RuntimeError(f"cannot read the completion scrape's DOCS manifest: {producer}")


def _python_tool_input(path: str) -> bool:
    # The reference catalog is read by Python guard-selection and documentation
    # detector tests. Its producer and generated pages must run those tests too.
    return (
        _demo_input(path)
        or path in _scraped_completion_docs()
        or path in {"tools/completion-corpus/scraped.tsv", "tools/completion-corpus/name-fixtures.tsv"}
        or path == _REFERENCE_GENERATOR_REL
        or _under(path, "public/docs/reference")
        or (_under(path, "tools") and path.endswith(".py"))
        or _under(path, "tools/refactor-engine")
        or path in {"build.gradle.kts", "pyproject.toml", "uv.lock"}
        or _jvm_test_source(path)
        or _smoke_source(path)
    )


def _jvm_test_source(path: str) -> bool:
    # check_native_gated_tests.py scans these; no landing runs jvmTest, so its suite is the gate.
    return (_under(path, "src/jvmTest/kotlin") or _under(path, "src/jvmFastTest/kotlin")) and path.endswith(".kt")


def _smoke_source(path: str) -> bool:
    # check_smokes_run.py follows calls between these from the FIELD_TEST catalog. A smoke that stops
    # being called loses its caller in a file of any name, so a file counts by what it contains.
    if path == "dev_docs/testing/smokes_not_in_catalog.json":
        return True
    if not (_under(path, "src/jvmMain/kotlin") and path.endswith(".kt")):
        return False
    if re.search(r"Smoke|Test|Audit", Path(path).name):
        return True
    try:
        text = (Path(__file__).resolve().parents[1] / path).read_text(errors="replace")
    except OSError:
        return False
    return "FIELD_TEST" in text or "Smoke" in text


# The corpus inputs of `_python_tool_input` that are not Python code, each with the strings that
# mark a `tools/test_*.py` module as reading that corpus. A change to only these runs only those
# modules. Before this, regenerating `public/docs/reference/` (which almost every Kotlin change
# does) ran all ~120 modules, ~6.5 min, in 157 of the lander's 224 rounds in November 2026, although
# five modules name that tree. A module that reads a corpus without naming it is missed here; the
# full suite still runs in `check` and `docsGates`, and for any change to tooling itself.
_PYTHON_CORPUS_SCOPES: tuple[tuple[PathPredicate, tuple[str, ...]], ...] = (
    (_demo_input, ("agents/demos",)),
    (lambda path: path == _REFERENCE_GENERATOR_REL or _under(path, "public/docs/reference"),
     ("docs/reference", "StdlibReferenceGenerator")),
    (lambda path: path in _scraped_completion_docs()
     or path in {"tools/completion-corpus/scraped.tsv", "tools/completion-corpus/name-fixtures.tsv"},
     ("completion-corpus", "scrape_completion_corpus")),
    (_jvm_test_source, ("check_native_gated_tests",)),
    (_smoke_source, ("check_smokes_run",)),
)


def _local_imports(source: str, tools_root: Path) -> list[Path]:
    """The `tools/` modules [source] imports directly: `import x`, `from x import y`, `import x as z`."""
    try:
        tree = ast.parse(source)
    except SyntaxError:
        return []
    names: set[str] = set()
    for node in ast.walk(tree):
        if isinstance(node, ast.Import):
            names.update(alias.name for alias in node.names)
        elif isinstance(node, ast.ImportFrom) and node.module and not node.level:
            names.add(node.module)
    found: list[Path] = []
    for name in sorted(names):
        rel = Path(*name.removeprefix("tools.").split("."))
        for candidate in (tools_root / rel.with_suffix(".py"), tools_root / rel / "__init__.py"):
            if candidate.is_file():
                found.append(candidate)
                break
    return found


@functools.lru_cache(maxsize=4)
def _suite_sources(tools_root: Path) -> tuple[tuple[str, str, str], ...]:
    """Each `tools/test_*.py` as (module, its own source, the `tools/` modules it imports directly).

    A suite usually tests a checker it imports, and the checker, not the test, names the file it
    reads. `test_check_transcript_gallery_figures` never says `agent_transcripts.md`;
    `check_transcript_gallery_figures` does. Matching the test file alone missed it, so on
    2026-11-30 a gallery entry without a figure landed through a guard that never ran the
    gallery check, and the next two branches to run the whole suite bounced for it.
    """
    suites: list[tuple[str, str, str]] = []
    for test in sorted(tools_root.glob("test_*.py")):
        own = test.read_text(errors="replace")
        # Not this module: its guard predicates name a hundred paths it routes on, not reads.
        imported = [module.read_text(errors="replace") for module in _local_imports(own, tools_root)
                    if not module.name.startswith("test_") and module.name != Path(__file__).name]
        suites.append((f"tools.{test.stem}", own, "\n".join(imported)))
    return tuple(suites)


# A string literal that is a repo-relative path to one file, e.g. "public/docs/agent_transcripts.md".
_REPO_FILE_LITERAL = re.compile(r"^(?:public|dev_docs|src|templates|routines|python|native)/[\w./-]+\.\w+$")


@functools.lru_cache(maxsize=4)
def _files_named_by_suites(tools_root: Path) -> frozenset[str]:
    """Every repo file a `tools/` module that some suite imports names by its full relative path.

    The imported checker, not the test: a test's own path literals are mostly fixtures for
    constructed trees, and harvesting them would tie a suite to files it never reads.
    """
    named: set[str] = set()
    for _, _, text in _suite_sources(tools_root):
        for literal in re.findall(r"""["']([^"'\n]+)["']""", text):
            if _REPO_FILE_LITERAL.match(literal):
                named.add(literal)
    return frozenset(named)


def _python_tool_guard_input(path: str) -> bool:
    """Starts `checkPythonTools`: a corpus or tooling input, or a file some suite reads by name."""
    return _python_tool_input(path) or path in _files_named_by_suites(Path(__file__).resolve().parent)


def python_tool_modules_for_paths(paths: Iterable[str], tools_root: Path | None = None) -> list[str] | None:
    """The `tools.test_*` modules a change to [paths] needs, or None for the whole suite.

    None whenever a path is Python tooling, the refactor engine or a build/dependency file, since
    anything may import those. Otherwise each corpus path selects the modules that name that
    corpus (`_PYTHON_CORPUS_SCOPES`) in their own source or a `tools/` module they import, and a
    file such an imported module names by its full repo-relative path selects that suite
    (`_files_named_by_suites`). A path nothing names selects nothing.
    """
    root = (tools_root or Path(__file__).resolve().parent).resolve()
    named_files = _files_named_by_suites(root)
    needles: set[str] = set()
    files: set[str] = set()
    for path in paths:
        if path in named_files:
            files.add(path)
        if not _python_tool_input(path):
            continue
        scoped = [marks for matches, marks in _PYTHON_CORPUS_SCOPES if matches(path)]
        if not scoped:
            return None
        for marks in scoped:
            needles.update(marks)
    return [name for name, own, imported in _suite_sources(root)
            if any(needle in own or needle in imported for needle in needles)
            or any(f'"{file}"' in imported or f"'{file}'" in imported for file in files)]


def _transcript_registration_input(path: str) -> bool:
    # A new or renamed top-level transcript, or any of the registers it must appear in.
    return (
        _compiled_transcript(path)
        or path in {
            "public/docs/agent_transcripts.md",
            "src/jvmMain/kotlin/afield/examples/DemoTranscriptExecSmokeTest.kt",
            "src/jvmMain/kotlin/afield/examples/AgentTranscriptMaterializer.kt",
            "tools/check_transcript_registration.py",
        }
    )


def _doc_asset_budget_input(path: str) -> bool:
    # A docs PNG, video or published box output, the register that grandfathers today's oversized ones, or the checker.
    return (
        (_under(path, "public/docs/assets") and path.lower().endswith((".png", ".mp4", ".webm", ".gif")))
        or (_under(path, "public/docs/assets/web_publications") and "/outputs/" in path
            and path.lower().endswith(".html"))
        or path in {"dev_docs/testing/doc_asset_budget_exceptions.json", "tools/check_doc_assets.py"}
    )


def _publication_input(path: str) -> bool:
    return (_transcript_input(path) or _under(path, 'public/docs/assets/web_publications')
            or _under(path, 'public/docs/assets/fline_examples')
            or _under(path, 'public/docs/assets/three_output_gallery')
            or (path.startswith('public/docs/') and path.endswith(('.md', '.png')))
            or path in {'tools/docs_publications.py', 'tools/build_zensical_docs.py',
                        'src/jvmMain/kotlin/afield/examples/DemoTranscriptExecSmokeTest.kt',
                        'src/jvmMain/kotlin/afield/examples/AgentTranscriptMaterializer.kt',
                        'src/commonMain/resources/publication-capture.js',
                        'src/commonMain/resources/publication-three.js',
                        'src/commonMain/resources/publishDocument.js',
                        'src/commonMain/resources/threejs_viewer.html',
                        'src/commonMain/resources/threejs_tools.js',
                        'src/commonMain/resources/threejs_shot.js',
                        'src/commonMain/resources/threejs_camera_link.js',
                        'src/jvmMain/kotlin/afield/document/workspace/WebPublication.kt'})


def _paint_input(path: str) -> bool:
    """Whether a change can move the paint JVM tests: the native crate or the Kotlin on either side."""
    return (_under(path, "native/field-paint")
            or _under(path, "src/jvmMain/kotlin/afield/graphics/paint")
            or _under(path, "src/jvmTest/kotlin/afield/graphics/paint"))


GUARDS = (
    Guard(
        "checkCodebaseReference",
        "codebase reference and KDoc worklist",
        _reference_input,
        ("public/docs/reference", "dev_docs/kdoc_worklist.md"),
    ),
    Guard("checkKDocAttachment", "KDoc attachment", _kotlin_source),
    Guard(
        "checkAgentTranscripts",
        "materialized agent transcript bundle",
        _transcript_input,
        ("public/docs/assets/agent_transcripts",),
    ),
    Guard("checkAgentTranscriptIndex", "agent transcript index", _transcript_input),
    Guard("checkDocsPublications", "published document freshness and coverage", _publication_input),
    Guard("checkTranscriptRegistration", "agent transcript registration", _transcript_registration_input),
    Guard("checkDocAssetBudget", "docs asset size budget", _doc_asset_budget_input),
    Guard("checkAgentTranscriptLayouts", "agent transcript and demo layouts", _transcript_layout_input),
    Guard("checkAgentDemos", "saved document inline copies", _saved_document_input),
    Guard("checkPythonTools", "Python tools and their corpus contracts", _python_tool_guard_input),
    Guard(
        "checkCompletionCorpusFixtures",
        "completion-corpus fixtures",
        _completion_input,
        ("tools/completion-corpus/boxes",),
    ),
    Guard("checkBoxIdioms", "box-code idioms", _box_code_input),
    Guard("checkBoxCodeFormat", "box code and docs fences formatted", _formatted_box_code),
    Guard("checkBoxCodeCompiles", "box code compiles", _compiled_transcript),
    # jvmTest is in no landing, and without build/field-paint every paint test skips; this one builds
    # the native and refuses a skip, so a paint change is exercised before it lands.
    Guard("checkPaintTests", "paint JVM tests against the built paint native", _paint_input),
    Guard(
        "citationGates",
        "citation and documentation contracts",
        _citation_input,
    ),
)


def guards_for_paths(paths: Iterable[str]) -> list[Guard]:
    changed = tuple(paths)
    return [guard for guard in GUARDS if any(guard.is_relevant(path) for path in changed)]


def conflicting_unstaged_paths(guards: Iterable[Guard], paths: Iterable[str]) -> list[str]:
    selected = tuple(guards)
    return sorted(path for path in paths if any(guard.is_relevant(path) for guard in selected))


def _git_paths(repo: Path, *args: str) -> list[str]:
    result = subprocess.run(
        ["git", *args, "-z"],
        cwd=repo,
        check=True,
        stdout=subprocess.PIPE,
    )
    return [item.decode("utf-8", "surrogateescape") for item in result.stdout.split(b"\0") if item]


def _repo_root() -> Path:
    result = subprocess.run(
        ["git", "rev-parse", "--show-toplevel"],
        check=True,
        stdout=subprocess.PIPE,
        text=True,
    )
    return Path(result.stdout.strip()).resolve()


def _parse_args(argv: list[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--all",
        action="store_true",
        help="run every registered repository guard instead of selecting from staged paths",
    )
    parser.add_argument(
        "--since",
        metavar="REV",
        help=(
            "select from paths changed between REV and HEAD instead of from the index "
            "(the post-merge case: work that arrived by pull never passed a hook here)"
        ),
    )
    parser.add_argument(
        "--skip",
        metavar="TASK,...",
        default="",
        help=(
            "guard tasks not to run because the caller just regenerated their artifacts, which makes "
            "their drift check true by construction (tools/merge_regen.py passes these)"
        ),
    )
    parser.add_argument(
        "--report",
        action="store_true",
        help=(
            "name the guards the paths select and the command that runs them, without running Gradle "
            "(what the hooks do; the full check runs once per landing, in tools/merge_regen.py)"
        ),
    )
    return parser.parse_args(argv)


def _report(selected: list[Guard], scope: str) -> int:
    # The hooks used to run these Gradle guards themselves: minutes per commit and per merge, in
    # every worktree, and refusing whenever a related file was unstaged. That made the commit the
    # bottleneck for every agent. They run once per landing now; a hook only says what is affected.
    if not selected:
        return 0
    tasks = " ".join(guard.task for guard in selected)
    print(
        f"generated-artifact guard ({scope}): affects "
        + ", ".join(guard.description for guard in selected)
        + f". Not run here; landing runs it. To check now: ./gradlew --continue {tasks}"
    )
    return 0


def _run_merge_check(repo: Path, since: str, report: bool = False, skip: frozenset[str] = frozenset()) -> int:
    """Guard whatever a merge just brought in.

    Deliberately advisory. Git ignores a ``post-merge`` hook's exit status, so this cannot and
    should not try to block: the merge has already happened and un-doing it is not the hook's
    business. What it owes the reader is the thing that was missing — the news, on the day, with
    the command that fixes it, instead of a red gate the next morning.
    """
    if not _rev_exists(repo, since):
        print(f"generated-artifact guard: no such revision {since}, skipping")
        return 0

    changed = _git_paths(repo, "diff", "--name-only", "--diff-filter=ACMRD", f"{since}..HEAD")
    selected = [guard for guard in guards_for_paths(changed) if guard.task not in skip]
    if not selected:
        return 0
    if report:
        return _report(selected, f"changed by {since}..HEAD")

    print(
        "generated-artifact guard: checking "
        + ", ".join(guard.description for guard in selected)
        + f" (changed by {since}..HEAD)"
    )
    from verification_runtime import pinned_graalvm_args  # noqa: PLC0415
    command = [str(repo / "gradlew"), *pinned_graalvm_args(repo), "--continue", *(guard.task for guard in selected)]
    code = _run_with_change_list(command, repo, changed)
    if code != 0:
        tasks = " ".join(guard.task for guard in selected)
        print(
            "\n"
            "  A generated artifact is stale after this merge.\n"
            "  It was not your commit that broke it and no hook ran on the clone that did:\n"
            "  .git/hooks is per-clone and Git never transports it.\n"
            "\n"
            f"  Reproduce:  ./gradlew {tasks}\n"
            "  The failing task names the artifact and the command that regenerates it.\n"
            "  Regenerate and commit that, or `main` is red until someone else finds it.\n"
            "\n"
            "  Set FIELD_SKIP_MERGE_GUARD=1 to skip this check.\n",
            file=sys.stderr,
        )
    return code


def _run_with_change_list(command: list[str], repo: Path, changed: Iterable[str]) -> int:
    """Run *command* with AFIELD_GUARD_CHANGED_PATHS_FILE naming the changed paths.

    The box-code guards read it to check only what changed; the other guards ignore it.
    """
    import os
    import tempfile

    with tempfile.NamedTemporaryFile("w", suffix=".txt", prefix="guard-changed-", delete=False) as listing:
        listing.write("\n".join(changed) + "\n")
    try:
        env = {**os.environ, "AFIELD_GUARD_CHANGED_PATHS_FILE": listing.name}
        return subprocess.run(command, cwd=repo, env=env).returncode
    finally:
        os.unlink(listing.name)


def _rev_exists(repo: Path, rev: str) -> bool:
    return (
        subprocess.run(
            ["git", "rev-parse", "--verify", "--quiet", f"{rev}^{{commit}}"],
            cwd=repo,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        ).returncode
        == 0
    )


def main(argv: list[str] | None = None) -> int:
    args = _parse_args(argv or sys.argv[1:])
    repo = _repo_root()

    if args.since:
        return _run_merge_check(repo, args.since, args.report, frozenset(filter(None, args.skip.split(","))))

    staged = _git_paths(repo, "diff", "--cached", "--name-only", "--diff-filter=ACMRD")
    selected = list(GUARDS) if args.all else guards_for_paths(staged)

    from conversation_packagers import packagers_for_paths  # noqa: PLC0415
    for packager in packagers_for_paths(staged, repo):
        print(
            f"conversation page: this commit feeds public/docs/{packager.stem}.md. "
            f"Re-run `uv run python {packager.script}` and commit what it writes "
            "(landing repackages it too, but your branch's tests will see it stale)."
        )

    if not selected:
        print("generated-artifact guard: no affected staged paths")
        return 0
    if args.report:
        return _report(selected, "staged")

    if not args.all:
        unstaged = _git_paths(repo, "diff", "--name-only", "--diff-filter=ACMRD")
        conflicts = conflicting_unstaged_paths(selected, unstaged)
        if conflicts:
            print(
                "generated-artifact guard: cannot verify the staged snapshot while relevant "
                "working-tree changes are unstaged:",
                file=sys.stderr,
            )
            for path in conflicts:
                print(f"  {path}", file=sys.stderr)
            print("Stage those changes or set them aside, then commit again.", file=sys.stderr)
            return 1

    print("generated-artifact guard: " + ", ".join(guard.description for guard in selected))
    from verification_runtime import pinned_graalvm_args  # noqa: PLC0415
    command = [str(repo / "gradlew"), *pinned_graalvm_args(repo), "--continue", *(guard.task for guard in selected)]
    if args.all:
        return subprocess.run(command, cwd=repo).returncode
    return _run_with_change_list(command, repo, staged)


if __name__ == "__main__":
    raise SystemExit(main())
