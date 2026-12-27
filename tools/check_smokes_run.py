#!/usr/bin/env python3
"""Fail when a smoke entrypoint is run by nothing and no reason is recorded.

A smoke that nothing runs reads as coverage and is not. On 2026-12-25 Field had 38 of them:
`PathTracePictureGpuSmoke` had landed the day before with no caller, the emitter and medium
convergence checks hid behind an audit flag no catalog entry passed, and nine Ceres smokes were run
only by a Gradle task that no gate depends on.

An *entrypoint* is `main`, or a public or internal `run` or `runSomething`, of a Kotlin file in
`src/jvmMain/kotlin` or `src/personal/kotlin` whose name contains `Smoke`, or ends in `TestMain`,
`Test` or `UnitTest`. It counts as run when it is

- the `entrypoint` of a FIELD_TEST annotation, or called by such an annotation's snippet, or
- called by name (`PathTraceGpuSmoke.runSeams(...)`, or imported, or from the same file) in a file
  that is itself run. Comments and string literals do not count as calls.

Borrowing a helper does not count: `ClusterGeometrySmoke.readBuffer(...)` in another smoke leaves
`ClusterGeometrySmoke.main` just as unrun. Neither does a Gradle task or a script under `tools/`:
those run only when somebody types them. Such an entrypoint is recorded, with the reason and the
command that runs it, in `dev_docs/testing/smokes_not_in_catalog.json`, and a record whose
entrypoint is gone, or has started to run, fails too.

A smoke must not call Kotlin's `assert` either. It does nothing unless the JVM has `-ea`, and no JVM
that Field starts has it: 21 of the PLY loader's checks never ran for that reason. Use `check`.

The graph knows which file calls which, not which arguments reach it, so a second check covers the
stages of `RayTracingGpuAudit`: each is on by default, or named by a catalog entry's `args`, or
recorded.

Gated by `tools/test_check_smokes_run.py`, which `checkPythonTools` runs for any change to the
catalog's Kotlin. Run directly: `python3 tools/check_smokes_run.py` (`--list` prints every
entrypoint and what runs it).
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

from discover_field_tests import DEFAULT_ROOTS, discover

SOURCE_ROOTS = ("src/jvmMain/kotlin", "src/personal/kotlin")
REGISTER = "dev_docs/testing/smokes_not_in_catalog.json"
AUDIT = "src/jvmMain/kotlin/afield/graphics/scene/fabricated/RayTracingGpuAudit.kt"
AUDIT_ENTRYPOINT = "afield.graphics.scene.fabricated.RayTracingGpuAudit"

#: What kind of thing keeps an entrypoint out of the catalog.
KINDS = ("hardware", "native", "input", "measurement")

SMOKE_NAME = re.compile(r"Smoke|(?:TestMain|UnitTest|Test)(?:Kt)?$")
_MODIFIERS = r"(?:(?:@\w+(?:\([^)]*\))?|public|internal|private|protected|suspend|inline|data|open|override)\s+)*"
_TYPE = re.compile(rf"^(?P<mods>{_MODIFIERS})(?:object|class)\s+(?P<name>\w+)", re.M)
_FUN = re.compile(rf"^[ \t]*(?P<mods>{_MODIFIERS})fun\s+(?P<name>main|run(?:[A-Z]\w*)?)\s*\(", re.M)
# A type's header, up to the brace that opens its body.
_HEAD = re.compile(r"\b(?:object|class|interface)\b(?:\s+(?P<name>\w+))?[^{}=;]*$")
_ASSERT = re.compile(r"(?<![\w.])(?<!fun )assert\s*\(")
_PACKAGE = re.compile(r"^package\s+([\w.]+)", re.M)


# One token to blank, tried left to right. Block comments nest, so they are closed by hand.
_TOKEN = re.compile(
    r"//[^\n]*"
    r"|/\*"
    r'|"""[\s\S]*?"""+'
    r'|"(?:\\.|[^"\\\n])*"?'
    r"|'(?:\\u[0-9a-fA-F]{4}|\\.|[^\\\n'])'"
)
_NESTING = re.compile(r"/\*|\*/")
_NOT_NEWLINE = re.compile(r"[^\n]")


def blank_comments_and_strings(text: str) -> str:
    """[text] with Kotlin comments (which nest) and string literals replaced by spaces, newlines kept."""
    out: list[str] = []
    at = 0
    while (token := _TOKEN.search(text, at)) is not None:
        end = token.end()
        if token.group() == "/*":
            depth = 1
            while depth and (mark := _NESTING.search(text, end)) is not None:
                depth += 1 if mark.group() == "/*" else -1
                end = mark.end()
            if depth:
                end = len(text)
        out.append(text[at:token.start()])
        out.append(_NOT_NEWLINE.sub(" ", text[token.start():end]))
        at = end
    out.append(text[at:])
    return "".join(out)


def enclosing_types(code: str, offset: int) -> list[str] | None:
    """The types [offset] is a direct member of, outermost first; None inside a function body or a lambda."""
    stack: list[str | None] = []
    start = 0
    for m in re.finditer(r"[{};]", code[:offset]):
        if m.group() == "{":
            head = _HEAD.search(code, start, m.start())
            stack.append((head.group("name") or "Companion") if head else None)
        elif m.group() == "}" and stack:
            stack.pop()
        start = m.end()
    return None if None in stack else [name for name in stack if name]


@dataclass
class Source:
    path: str
    package: str
    code: str  # comments and strings blanked
    #: Every name a FIELD_TEST or a caller may use for this file: its types and its `XKt` facade.
    owners: dict[str, set[str]] = field(default_factory=dict)
    imports: set[str] = field(default_factory=set)

    def entries(self) -> list[tuple[str, str]]:
        return [(owner, fun) for owner, funs in self.owners.items() for fun in sorted(funs)]


def parse(path: str, text: str) -> Source:
    code = blank_comments_and_strings(text)
    package = _PACKAGE.search(code)
    source = Source(path, package.group(1) if package else "", code)
    if SMOKE_NAME.search(Path(path).stem):
        for m in _FUN.finditer(code):
            types = enclosing_types(code, m.start("name"))
            if types is None or re.search(r"\b(?:private|protected)\b", m.group("mods")):
                continue
            nested = [name for name in types if name != "Companion"]
            if len(nested) <= 1:  # a member of a nested class is that class's own business
                source.owners.setdefault(nested[0] if nested else Path(path).stem + "Kt", set()).add(m.group("name"))
    source.imports = set(re.findall(r"^import\s+([\w.]+(?:\.\*)?)", code, re.M))
    return source


def calls(code: str, imports: set[str], package: str, same_file: bool, target: Source, owner: str, fun: str) -> bool:
    """Whether [code] calls [fun] of [owner], by qualified name, by import, or unqualified in its own file."""
    if re.search(rf"\b{owner}\s*(?:\.|::)\s*{fun}\b", code):
        return True
    imported = f"{target.package}.{owner}.{fun}" in imports or (
        owner.endswith("Kt") and f"{target.package}.{fun}" in imports)
    return (same_file or imported) and re.search(rf"(?<![\w.])(?<!fun ){fun}\s*\(", code) is not None


@dataclass
class Report:
    #: Entrypoint, as `package.Owner.fun`, to what runs it (None: nothing does).
    ran_by: dict[str, str | None]
    problems: list[str]
    where: dict[str, str]


def load_register(repo: Path) -> tuple[dict[str, dict[str, Any]], list[str]]:
    path = repo / REGISTER
    if not path.is_file():
        return {}, [f"{REGISTER}: missing"]
    problems: list[str] = []
    records: dict[str, dict[str, Any]] = {}
    for record in json.loads(path.read_text())["entries"]:
        name = str(record.get("entrypoint", "?"))
        if name in records:
            problems.append(f"{REGISTER}: {name} is recorded twice")
        if record.get("kind") not in KINDS:
            problems.append(f"{REGISTER}: {name} needs a kind, one of {', '.join(KINDS)}")
        for key in ("reason", "run"):
            if not str(record.get(key) or "").strip():
                problems.append(f"{REGISTER}: {name} has no `{key}`")
        records[name] = record
    return records, problems


def survey(repo: Path, tests: list[dict[str, Any]]) -> Report:
    """Who runs each smoke entrypoint, following calls out from the catalog's own entrypoints."""
    sources: list[Source] = []
    for root in SOURCE_ROOTS:
        for f in sorted((repo / root).rglob("*.kt")):
            text = f.read_text(errors="replace")
            # Only a file that is a smoke, or names one, can be a node or an edge.
            if SMOKE_NAME.search(f.stem) or "Smoke" in text or "TestMain" in text or "fun main" in text:
                sources.append(parse(f.relative_to(repo).as_posix(), text))
    smokes = [(s, owner, fun) for s in sources if SMOKE_NAME.search(Path(s.path).stem) for owner, fun in s.entries()]
    by_owner: dict[str, Source] = {}
    for s in sources:
        for owner in [*s.owners, *(m.group("name") for m in _TYPE.finditer(s.code)), Path(s.path).stem + "Kt"]:
            by_owner.setdefault(f"{s.package}.{owner}", s)

    ran_by: dict[str, str | None] = {f"{s.package}.{o}.{f}": None for s, o, f in smokes}
    queue: list[tuple[str, Source | None, str]] = []  # (label, file, snippet)
    seen: set[str] = set()
    for test in tests:
        label = f"FIELD_TEST {test['id']}"
        entrypoint = str(test.get("entrypoint") or "")
        if entrypoint:
            name = f"{entrypoint}.main"
            if name in ran_by and ran_by[name] is None:
                ran_by[name] = label
            queue.append((label, by_owner.get(entrypoint), ""))
        if test.get("snippet"):
            queue.append((label, None, blank_comments_and_strings(str(test["snippet"]))))
    while queue:
        label, caller, snippet = queue.pop(0)
        if caller is not None:
            if caller.path in seen:
                continue
            seen.add(caller.path)
        code = caller.code if caller else snippet
        words = set(re.findall(r"\w+", code))
        for target, owner, fun in smokes:
            name = f"{target.package}.{owner}.{fun}"
            if ran_by[name] is not None or fun not in words or not (caller is target or owner in words or owner.endswith("Kt")):
                continue
            if calls(code, caller.imports if caller else set(), caller.package if caller else "",
                     caller is target, target, owner, fun):
                via = Path(caller.path).stem if caller else "its snippet"
                ran_by[name] = f"{label} via {via}"
                queue.append((label, target, ""))

    records, problems = load_register(repo)
    where = {f"{s.package}.{o}.{f}": s.path for s, o, f in smokes}
    for name, runner in sorted(ran_by.items()):
        if runner is None and name not in records:
            problems.append(f"{where[name]}: nothing runs {name}")
        elif runner is not None and name in records:
            problems.append(f"{REGISTER}: {name} is recorded as not run, but {runner} runs it; remove the record")
    for source in sorted({s.path: s for s, _, _ in smokes}.values(), key=lambda s: s.path):
        dead = len(_ASSERT.findall(source.code))
        if dead:
            problems.append(f"{source.path}: {dead} call(s) of `assert`, which does nothing without -ea; use `check`")
    for name in sorted(records):
        if name not in ran_by and not name.startswith(f"{AUDIT_ENTRYPOINT}#"):
            problems.append(f"{REGISTER}: {name} is not a smoke entrypoint any more; remove the record")
    audit = repo / AUDIT
    if audit.is_file():
        problems.extend(audit_stage_problems(audit.read_text(), tests, set(records)))
    return Report(ran_by, problems, where)


def audit_stage_problems(source: str, tests: list[dict[str, Any]], recorded: set[str]) -> list[str]:
    """Stages of the ray-tracing audit that no catalog entry's arguments ever select."""
    def names(variable: str) -> list[str]:
        found = re.search(rf"val {variable}\s*=\s*\w+\(([^)]*)\)", source)
        if not found:
            raise ValueError(f"{AUDIT}: no `val {variable} = ...Of(...)`; teach audit_stage_problems its new shape")
        return re.findall(r'"([\w-]+)"', found.group(1))

    default, extended, by_name = names("stages"), names("extended"), names("byName")
    selected: set[str] = set()
    for test in tests:
        if test.get("entrypoint") != AUDIT_ENTRYPOINT:
            continue
        args = [str(a) for a in test.get("args") or []]
        named = [a.split("=", 1)[1] for a in args if a.startswith("--stage=")]
        selected.update(named or default + (extended if "--all" in args else []))
    out = []
    for stage in default + extended + by_name:
        name = f"{AUDIT_ENTRYPOINT}#{stage}"
        if stage not in selected and name not in recorded:
            out.append(f"{AUDIT}: no catalog entry selects stage `{stage}`; name it in an entry's `args`, or record {name}")
        elif stage in selected and name in recorded:
            out.append(f"{REGISTER}: {name} is recorded as not run, but a catalog entry selects it; remove the record")
    return out


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=(__doc__ or "").split("\n")[0])
    parser.add_argument("repo", nargs="?", type=Path, default=Path(__file__).resolve().parent.parent)
    parser.add_argument("--list", action="store_true", help="print every smoke entrypoint and what runs it")
    options = parser.parse_args(argv)
    repo = options.repo.resolve()
    if not (repo / SOURCE_ROOTS[0]).is_dir():
        print(f"check_smokes_run: no {SOURCE_ROOTS[0]} under {repo}", file=sys.stderr)
        return 2
    catalog = discover(repo, DEFAULT_ROOTS, warn_stream=None)
    report = survey(repo, catalog["tests"])
    if options.list:
        for name, runner in sorted(report.ran_by.items()):
            print(f"{name}\t{runner or 'NOTHING'}")
    if report.problems:
        print("A smoke that nothing runs is not coverage. Annotate it with FIELD_TEST, call it from an entrypoint "
              f"that is run, delete it, or record why it stays out of the catalog in {REGISTER}:")
        print("\n".join(report.problems))
        return 1
    unrun = sum(runner is None for runner in report.ran_by.values())
    print(f"check_smokes_run: {len(report.ran_by)} smoke entrypoints, {unrun} not run by the catalog, each with a recorded reason")
    return 0


if __name__ == "__main__":
    sys.exit(main())
