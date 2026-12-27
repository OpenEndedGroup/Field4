#!/usr/bin/env python3
"""Flag (and with --fix, rewrite) box-code idioms that agents keep writing and Field does not need.

Box code is read by every agent that starts from it, so a redundant line in a transcript or a
lesson is copied into the next fifty boxes. AGENTS.md said so in prose; agents kept writing them.
This is the check that retires the prose. The rules:

- ``redundant-renderer``: ``val renderer: Renderer = fromContext()`` (or ``fromContext<Renderer>()``).
  The renderer box publishes ``prop<Renderer>(renderer)``, so ``renderer`` already resolves in every
  box beneath it through the box's implicit receiver. The one place a local copy earns its line is
  coroutine work: code inside ``start { }`` / ``launch { }`` runs after an async boundary and must
  capture the renderer first. In a box that starts coroutines the line is therefore only a note:
  printed, never rewritten, and not a failure.
- ``bind-push-constant``: ``mesh.push.bindPushConstant("n", { e }) { throw ... }``. ``moduleHere``
  generates ``var Mesh.n`` for every push-constant member it sees, so this is ``mesh.n = { e }``.
- ``box-context-lookup``: ``Box.context.get()!!`` (or ``afield.document.graph.Box.context.get() ?: throw ...``). That
  is ``thisBox``, and ``thisBox`` itself is rarely needed: the box is the implicit receiver, so
  ``thisBox.foo`` is ``foo``. (It cannot be spelled ``this``.) Rewritten to ``thisBox``. An alias
  (``val historyOwner = thisBox``) is usually a smell but not always wrong, so it is a note: printed,
  never rewritten, and not a failure. Removing one means rewriting each use (``historyOwner.foo`` is
  ``foo``, ``historyOwner`` as an argument is ``thisBox``), which the revision pass or a person does.
- ``raw-shader-property``: a literal shader-stage read through ``getPropertyRaw`` in box code.
  Use the existing typed ``vertex`` / ``fragment`` / ``compute`` / ``task`` / ``mesh`` property
  instead. Reported for review rather than blindly rewriting nullable casts or guard semantics.
- ``frames-name-shadow``: a box that animates (``loop { }``, ``frames { }``, ``forever { }``,
  ``eachFrame { }``, ``animate { }``) declaring its own ``fun frame()``, ``delay()``, ``end()`` or
  ``wait()``. Inside the animation's body those names are ``Frames`` members, so a call meant for the
  helper advances or ends the animation instead, with no error: the Sound deck's ``pulsing_sphere``
  never moved because its drawing helper was called ``frame()``. Rename the helper. Blocking.
- ``math-name-shadow``: a block declaring ``val floor`` / ``fun min`` (a kotlin.math name) that also
  calls ``floor(...)`` / ``min(a, b)`` as the math function. Docs fences are not compiled by the
  lander, and the reader cannot tell which one the call means. A ``fun`` counts only when a call has
  the math arity; a local never called is fine. Rename the local. Blocking, never rewritten.
- ``svg-markup`` (``public/docs`` pages and transcripts): a figure built as SVG strings, an opening
  ``<svg`` or a ``<g``/``<text``/``<path``/... element with attributes inside a string literal, or a
  string spliced into a figure's SVG (``html.replace("</svg>", ...)``). Docs figures are Plotly or a
  ``Chart``; a judge that sees only the PNG cannot tell (the hand-labelled ``planeFigureHtml`` figure
  of 2026-12-27). Comments are not read. Blocks that build SVG today are listed by name in
  ``SVG_MARKUP_BLOCKS``: "allowed" (the markup is the point) is silent, "debt" is a note until it is
  rewritten. New markup that is the point says ``idiom-ok: svg-markup``. Blocking, never rewritten.
- ``spaced-fragment-marker``: ``// %-``. The splitter accepts it (``isFragmentBreak``), but until
  2026-10-05 it matched ``//%-`` exactly, so older Field ran a spaced marker as one fragment;
  published code uses the one documented spelling.
- ``list-literal`` (hand-written ``public/docs`` pages only, until the transcript refactor lands): ``listOf(a, b, c)``. Field compiles with collection literals
  (``-Xcollection-literals``), so a list is written ``[a, b, c]``; with a declared type the same
  brackets build a ``Set``, ``MutableList`` or array. A call on one line is rewritten. One spanning
  lines is a note, since a literal takes no spread and this line-by-line check cannot see one on a
  later line. ``listOf()``, ``listOf<T>(...)``, a spread (``listOf(*xs)``) and an operand of an
  arithmetic operator (``xs + listOf(a)``, ``xs -= listOf(a)``: no expected type, so ``plus`` is
  ambiguous), a `to` operand (a heterogeneous map can infer a numeric vector for the literal),
  a receiver (``listOf(a, b).map { ... }``), and a call that is a lambda's last
  expression (inline or before its closing ``}``: no expected type, so ``[a, b]`` does not compile)
  are left alone.

- Approved helpers (``dev_docs/agents/box_code_helpers/ADOPTION.md``), each replacing the verbose form
  the corpus used before the helper existed:

  - ``key-pairs``: ``scope.Key(mutableMapOf<String, Any?>("a" to x))`` is ``scope.Key("a" to x)``.
  - ``fixed-format``: ``"%.3f".format(x)`` is ``x.f3`` (``Number.f0`` .. ``f9``, ``Locale.ROOT``). A
    compound argument is parenthesised: ``(a / b).f2``. Only a single-argument call of exactly
    ``"%.Nf"`` is touched; ``"%6.2f"``, ``"%.2f%%"`` and multi-argument formats are left alone.
  - ``starting-value-cast``: ``(q as NeedsStartingValue<T>).startAt(v)`` is ``q.startAt(v)``:
    ``smoothTo`` and ``inertialTo`` return ``Interpolant<T>``.
  - ``uint-push-lambda``: ``m.count = { n.toUInt() }`` is ``m.count = { n }``: generated ``uint``
    push members take an ``Int`` lambda. Rewritten only in a block that builds a module or mesh
    (where such members come from); elsewhere a note, since a plain ``UInt`` property needs it.
  - ``compute-barrier``: a ``computeTask { _, cmd, _ -> ... }`` holding nothing but
    ``computeMemoryBarrier(cmd)`` (and ``graphicsMemoryBarrier(cmd)``) is ``computeBarrier()``
    (``computeBarrier(graphics = true)``).
  - ``wall-projection``: a RectSL ``m.push["worldToClip"] = Matrix4f().ortho(...)`` built by hand from
    the wall's size is ``program.wall.worldToClip()`` (``import afield.lang.rectsl.worldToClip``),
    which also honours a top-left origin. Not rewritten: the wall is named differently per box.
  - ``fullscreen-triangle``: ``tri.resize(3, 0, module)`` is ``fullscreenTriangle(module)`` when
    the vertex shader draws from ``gl_VertexIndex``. A note: a three-vertex mesh with attributes
    is legitimate.

Use ``--collection-literals --paths <files>`` during the code revision pass to include
those selected transcripts/demos/templates in the list-literal audit. Default landing scope stays
limited to handwritten docs until the wider corpus conversion finishes.

Where it looks: Kotlin in ``code: |`` block scalars of ``dev_docs/agents/transcripts/**.yaml`` and
of each demo's ``build.yaml`` / ``verify.yaml``, ``*.kt`` files under the published corpora,
```` ```kotlin ```` fences in ``public/docs/**.md``, and the Field-written ``document.md`` mirror of
each demo. Generated copies (``public/docs/assets/agent_transcripts``) are skipped: fix the
transcript and regenerate. So are ``backups/`` and a demo's ``operations.yaml``, which record what
the code used to be. With no scope the corpus is what git tracks, so an ignored local document
under ``demos/`` is not reported.

A fixed demo sidecar leaves two copies behind: ``metadata.edn``'s inline fallback (refresh it with
``./gradlew regenerateAgentDemos -Ponly=<demo>``) and ``document.md``. ``--fix`` rewrites the
``document.md`` fence like any other and then refreshes the ``lines`` / ``characters`` / ``sha256``
of every block whose fence now matches its sidecar.

Scope: with ``--paths`` (or ``AFIELD_GUARD_CHANGED_PATHS_FILE``, one repo-relative path per line,
which the landing guard writes) only those files are checked; this is how existing debt stays out
of the way of a landing while every file a landing touches must come out clean. With no scope, the
whole corpus is reported.

``--fix`` rewrites in place, line by line, so YAML indentation and Markdown fences are untouched.
A rewrite is a claim about resolution, not a proof: check transcripts with
``./gradlew checkBoxCodeCompiles`` afterwards.

Exit status: 0 clean, 1 findings (listed), 2 on a usage or I/O problem.
"""

from __future__ import annotations

import argparse
import hashlib
import os
import re
import subprocess
import sys
from dataclasses import dataclass
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import box_style  # noqa: E402

REPO_ROOT = Path(__file__).resolve().parent.parent

CORPUS_ROOTS = (
    "dev_docs/agents/transcripts",
    "dev_docs/agents/demos",
    "public/docs",
    "templates",
)
GENERATED_ROOTS = ("public/docs/assets/agent_transcripts",)

RENDERER_LINE = re.compile(
    r"^\s*va[lr]\s+renderer\s*(?::\s*Renderer\s*)?=\s*fromContext(?:<Renderer>)?\(\)\s*(?://.*)?$"
)
# A call of the box's own start/launch, not a method of the same name (`streamer.start()`).
COROUTINE_START = re.compile(r"(?<![.\w])(?:start|launch)\s*(?:\(|\{)")
BIND_PUSH = re.compile(
    r"^(?P<indent>\s*)(?P<target>[A-Za-z_][\w.]*)\.push\.bindPushConstant\(\s*\"(?P<name>\w+)\"\s*,\s*"
    r"(?P<lambda>\{.*\})\s*\)\s*\{\s*throw\b[^{}]*\}\s*$"
)
BOX_CONTEXT = re.compile(r"(?<![\w.])(?:afield\.(?:document\.graph\.)?)?Box\.context\.get\(\)(?:!!)?")
# `val owner = Box.context.get() ?: throw IllegalStateException("...")`: the lookup and its guard are one
# `thisBox`, which cannot be null.
LOOKUP_ALIAS = re.compile(
    r"^(?P<head>\s*va[lr]\s+(?P<name>\w+)\s*(?::\s*Box\??\s*)?=\s*)(?:afield\.(?:document\.graph\.)?)?Box\.context\.get\(\)"
    r"(?:!!|\s*\?:\s*(?:throw\s+\w+\(.*\)|error\(.*\)))?(?P<tail>\s*(?://.*)?)$"
)
BOX_ALIAS = re.compile(r"^\s*va[lr]\s+(?P<name>\w+)\s*(?::\s*Box\??\s*)?=\s*thisBox\s*(?://.*)?$")
SPACED_MARKER = re.compile(r"^(?P<indent>\s*)//\s+%-(?P<rest>.*)$")
# A box that animates, and a function of its own named like a Frames member (frame, delay, end, wait).
ANIMATES = re.compile(r"(?<![.\w])(?:loop|frames|forever|eachFrame|animate)\s*\{")
FRAMES_SHADOW = re.compile(r"^\s*(?:(?:private|internal|suspend|inline|local)\s+)*fun\s+(?P<name>frame|delay|end|wait)\s*\(")
# Where `list-literal` applies: the hand-written docs pages. Transcripts, demos, templates and the lesson
# and demo sidecars under public/docs/assets still use listOf and are about to be refactored; the
# reference pages are generated from KDoc. Widen this once the refactor lands.
LIST_LITERAL_ROOT = "public/docs"
LIST_LITERAL_EXCLUDED = ("public/docs/assets", "public/docs/reference")


def lists_as_literals(path: str) -> bool:
    return (_under(path, LIST_LITERAL_ROOT) and path.endswith(".md")
            and not any(_under(path, root) for root in LIST_LITERAL_EXCLUDED))

LIST_OF = re.compile(r"(?<![\w.])listOf\(")
# Operator operands have no reliable expected collection type. `+` is ambiguous, and `to` can
# infer a numeric vector in a heterogeneous map. Keep factories, including across a line break.
OPERATOR_BEFORE = re.compile(r"(?:[-+*/%]=?|\bto)\s*$")
KEY_MAP = re.compile(r"(?<!\w)Key\(\s*mutableMapOf(?:<\s*String\s*,\s*Any\?\s*>)?\(")
FIXED_FORMAT = re.compile(r'(?<!\\)"%\.(?P<digits>\d)f"\.format\(')
SIMPLE_RECEIVER = re.compile(r"^[A-Za-z_]\w*(?:\.[A-Za-z_]\w*|\(\)|\[[^\[\]()]*\])*$|^\d+(?:\.\d+)?$")
STARTING_CAST = re.compile(r"\((?P<name>[A-Za-z_]\w*)\s+as\s+(?:afield\.animation\.interpolation\.)?NeedsStartingValue<[^()]*>\)\.startAt\(")
UINT_PUSH = re.compile(
    r"^(?P<head>\s*[A-Za-z_][\w.]*\.\w+\s*=\s*\{\s*)(?P<expr>.+?)\.toUInt\(\)(?P<tail>\s*\}\s*(?://.*)?)$")
MAKES_PUSH_MEMBERS = re.compile(r"\b(?:moduleHere|computeModuleHere|meshModuleHere|ComputeMesh|Mesh|fullscreenTriangle)\b")
BARRIER_TASK = re.compile(r"^(?P<head>.*?)computeTask\s*\{\s*_\s*,\s*cmd\s*,\s*_\s*->\s*$")
BARRIER_ARG = r"cmd(?:\s*,\s*null(?:\s+as\s+VulkanBuffer\?)?)?"
COMPUTE_BARRIER_LINE = re.compile(rf"^\s*computeMemoryBarrier\({BARRIER_ARG}\)\s*$")
GRAPHICS_BARRIER_LINE = re.compile(rf"^\s*graphicsMemoryBarrier\({BARRIER_ARG}\)\s*$")
CLOSE_BRACE = re.compile(r"^\s*\}(?P<rest>.*)$")
HAND_WALL_ORTHO = re.compile(r"""push\[\s*"worldToClip"\s*\]\s*=\s*(?:afield\.math\.linalg\.)?Matrix4f\(\)\.ortho\(""")
TRIANGLE_RESIZE = re.compile(r"(?<![\w.])(?P<mesh>[A-Za-z_]\w*)\.resize\(\s*3\s*,\s*0\s*,\s*(?P<module>[^,()]+?)\s*\)")
# `qualified-math`: `kotlin.math.cos(x)` in box code, where `cos` already resolves (box code sees
# kotlin.math by default). Import lines are fine.
QUALIFIED_MATH = re.compile(r"(?<![\w.])kotlin\.math\.(?P<name>[A-Za-z_]\w*)\b")
IMPORT_LINE = re.compile(r"^\s*import\s")
# Receivers whose members shadow the kotlin.math names: inside `with(Functions) { ... }` a bare
# `sin(t)` is the Fn oscillator `Functions.sin(frequency)`, so the qualified name is load-bearing.
# FnRangeMath and the spreadsheet formula helpers do the same. In a block that names one, only the
# constants (`PI`, `E`) are reported.
MATH_SHADOW_SCOPE = re.compile(r"\b(?:Functions|FnRangeMath|SpreadsheetEvalHelpers)\b")
MATH_CONSTANTS = {"PI", "E"}
# `math-name-shadow`: a block that declares a value or function named like a kotlin.math function and
# also calls that name as the math function. Docs fences are not compile-checked by the lander, and
# a reader of `val floor = fline { ... floor(x) ... }` cannot tell which `floor` the call means (nor
# can the compiler, once the local is a lambda or the local fun's parameters fit). Only a call is
# reported: a local `val min` that is never called is just a name. A `fun` counts only when the block
# calls the name with the math function's arity, so `fun round() = brush` called as `round()` passes.
MATH_ARITY = {**{n: {1} for n in (
    "abs sin cos tan asin acos atan sinh cosh tanh asinh acosh atanh sqrt cbrt exp expm1 ln ln1p "
    "log2 log10 floor ceil round truncate sign").split()},
    "min": {2}, "max": {2}, "atan2": {2}, "hypot": {2}, "log": {2}}
MATH_DECL = re.compile(r"^\s*(?:(?:private|internal|local|inline|const|override)\s+)*(?P<kind>fun|val|var)\s+"
                       r"(?:<[^>]*>\s*)?(?P<name>%s)\b(?!\s*\.)" % "|".join(MATH_ARITY))
# `array-literal`: `val xs = doubleArrayOf(1.0, 2.0)` is `val xs: DoubleArray = [1.0, 2.0]`.
ARRAY_FACTORY = re.compile(r"(?<![\w.])(?P<fn>arrayOf|doubleArrayOf|floatArrayOf|intArrayOf|longArrayOf)\s*\(")
ARRAY_TYPES = {"doubleArrayOf": "DoubleArray", "floatArrayOf": "FloatArray", "intArrayOf": "IntArray",
               "longArrayOf": "LongArray"}
ARRAY_DECL = re.compile(
    r"^(?P<head>\s*(?:(?:private|internal|const)\s+)*va[lr]\s+(?P<name>\w+))\s*(?::\s*(?P<type>[\w<>, ?]+?)\s*)?=\s*"
    r"(?P<fn>arrayOf|doubleArrayOf|floatArrayOf|intArrayOf|longArrayOf)\(")
# `html-table`: a `<table` built as a string in box code. Tables go through `markdown(channel, text)`.
HTML_TABLE = re.compile(r"<table\b", re.I)
# `svg-markup`: SVG built as strings in docs box code (an opening `<svg`, or a `<g`/`<text`/`<path`/...
# element with attributes), or a string spliced into a figure's SVG (`html.replace("</svg>", ...)`).
# Only string literals and code are read, never comments, so prose that names `<path>` is fine.
SVG_ELEMENT = re.compile(r"<svg[\s>]|<(?:g|text|tspan|line|polyline|polygon|rect|path|circle|ellipse)\s+[\w:-]+\s*=")
SVG_SPLICE = re.compile(
    r"""\.(?:replace(?:First)?|substring(?:Before|After)(?:Last)?|(?:last)?[iI]ndexOf)\(\s*"</?(?:svg|g)[\s>"]""")
SVG_MARKUP_ROOTS = ("public/docs", "dev_docs/agents/transcripts")
SVG_MARKUP_EXCLUDED = ("public/docs/assets", "public/docs/reference")
# The docs blocks that build SVG today, each by (path, block name: a fence's `name="..."`, a transcript's
# `box:`). "allowed": the markup is the point, so the block is not reported. "debt": a figure still to be
# rewritten with Plotly, `showSignals` or FLines; printed as a note until it is, then its entry goes. A
# whole-corpus run fails on an entry that names no block holding SVG, so the list cannot outlive its
# reasons. New code whose markup is the point says `idiom-ok: svg-markup` in a comment instead.
SVG_MARKUP_BLOCKS: dict[tuple[str, str], tuple[str, str]] = {
    ("public/docs/box_output.md", "box-output-open-and-clear"):
        ("allowed", "the section teaches what a panel holds; the bars are just some HTML for `display`"),
    ("dev_docs/agents/transcripts/nile_gezira_svg.yaml", "gezira_svg_reader"):
        ("allowed", "the SVG is GeziraSvg.parse's input, not a figure"),
    ("public/docs/smpte_timecode.md", "smpte-ltc-roundtrip"):
        ("debt", "a two-series plot with hand-placed axis text: `showSignals` or `linePlot`"),
    ("dev_docs/agents/transcripts/smpte_timecode.yaml", "tc_ltc_roundtrip"):
        ("debt", "the transcript copy of smpte_timecode.md's LTC plot"),
    ("public/docs/visualizers.md", "mixed-controls"):
        ("debt", "a controls preview drawn as an SVG circle: draw it with an FLine"),
    ("dev_docs/agents/transcripts/simulation_clock.yaml", "simulation_owner"):
        ("debt", "the per-frame view is SVG; draw it with FLines (tools/ui_regressions keeps its own copy)"),
}


def svg_markup_scope(path: str) -> bool:
    return (any(_under(path, r) for r in SVG_MARKUP_ROOTS) and not any(_under(path, r) for r in SVG_MARKUP_EXCLUDED)
            and path.endswith((".md", ".yaml", ".yml")))


CHAR_LITERAL = re.compile(r"'(?:\\u[0-9a-fA-F]{4}|\\.|[^'\\])'")


def code_and_strings(lines: list[str], start: int, end: int) -> list[tuple[str, str]]:
    """Per line of a Kotlin block: (the line without its comments, the text of its string literals).

    Raw strings and block comments run across lines, `${...}` templates nest, and adjacent literals are
    kept apart by a NUL so `"<g" + " x="` does not read as one element.
    """
    out: list[tuple[str, str]] = []
    stack = ["code"]  # code | tmpl (code inside ${}) | str | raw | block
    braces: list[int] = []
    for i in range(start, end):
        line, code, text, j = lines[i], [], [], 0
        while j < len(line):
            st, ch = stack[-1], line[j]
            if st == "block":
                if line.startswith("*/", j):
                    stack.pop()
                    j += 2
                elif line.startswith("/*", j):
                    stack.append("block")
                    j += 2
                else:
                    j += 1
                continue
            if st in ("code", "tmpl"):
                if line.startswith("//", j):
                    break
                if line.startswith("/*", j):
                    stack.append("block")
                    j += 2
                    continue
                if line.startswith('"""', j):
                    stack.append("raw")
                    code.append('"""')
                    j += 3
                    continue
                if ch == '"':
                    stack.append("str")
                elif ch == "'" and (m := CHAR_LITERAL.match(line, j)):
                    code.append(m[0])
                    j = m.end()
                    continue
                elif st == "tmpl" and ch == "{":
                    braces[-1] += 1
                elif st == "tmpl" and ch == "}":
                    if braces[-1] == 0:
                        braces.pop()
                        stack.pop()
                    else:
                        braces[-1] -= 1
                code.append(ch)
                j += 1
                continue
            # Inside a string literal.
            if st == "str" and ch == "\\":
                text.append(line[j:j + 2])
                code.append(line[j:j + 2])
                j += 2
            elif line.startswith("${", j):
                stack.append("tmpl")
                braces.append(0)
                code.append("${")
                text.append("\0")
                j += 2
            elif st == "raw" and line.startswith('"""', j):
                k = j
                while k < len(line) and line[k] == '"':
                    k += 1
                text.append(line[j:k - 3] + "\0")  # the closing quotes are the last three of the run
                code.append(line[j:k])
                stack.pop()
                j = k
            elif st == "str" and ch == '"':
                text.append("\0")
                code.append(ch)
                stack.pop()
                j += 1
            else:
                text.append(ch)
                code.append(ch)
                j += 1
        while stack[-1] in ("str", "tmpl"):  # a one-line string cannot outlive its line
            stack.pop()
        braces = braces[:stack.count("tmpl")]
        out.append(("".join(code), "".join(text) + "\n"))
    return out


def svg_markup(lines: list[str], start: int, end: int) -> list[tuple[int, str]]:
    """(line index, what was found) for each line of the block that builds or splices SVG."""
    found = []
    for k, (code, text) in enumerate(code_and_strings(lines, start, end)):
        if m := SVG_SPLICE.search(code):
            found.append((start + k, f"`{m[0]}` splices markup into a figure's SVG"))
        elif m := SVG_ELEMENT.search(text):
            found.append((start + k, f"`{m[0].rstrip('=').strip()}` builds SVG as a string"))
    return found


BLOCK_NAME_MD = re.compile(r'\bname="(?P<name>[^"]+)"')
BLOCK_NAME_YAML = re.compile(r"^\s*(?:-\s+)?box:\s*(?P<name>[\w.-]+)\s*$")


def block_name(path: str, lines: list[str], start: int) -> str | None:
    """A block's name: the `name="..."` on its opening fence, or the `box:` of the transcript operation
    that holds it."""
    if path.endswith(".md"):
        m = BLOCK_NAME_MD.search(lines[start - 1]) if start else None
        return m["name"] if m else None
    for i in range(start - 1, -1, -1):
        if m := BLOCK_NAME_YAML.match(lines[i]):
            return m["name"]
        if re.match(r"^\s*-\s", lines[i]):  # the operation's own list item: its `box:` comes after it
            break
    return None


# A block holding `idiom-ok: <rule>` (in a comment, or an HTML comment inside a string) is exempt
# from that rule: the escape for code where the flagged form is the point (a page that *is* HTML,
# a test of how a panel sizes a wide table).
EXEMPTION = re.compile(r"idiom-ok:\s*(?P<rules>[\w-]+(?:\s*,\s*[\w-]+)*)")


def key_pairs(line: str) -> str | None:
    """The line with each one-line ``Key(mutableMapOf(...))`` reduced to ``Key(...)``, or None."""
    out, pos, changed = [], 0, False
    while m := KEY_MAP.search(line, pos):
        inner_open = m.end() - 1
        inner_close = _closing_paren(line, inner_open)
        outer_close = _closing_paren(line, line.index("(", m.start()))
        if inner_close < 0 or outer_close < 0 or line[inner_close + 1:outer_close].strip():
            out.append(line[pos:m.end()])
            pos = m.end()
            continue
        args = line[inner_open + 1:inner_close]
        if not args.strip() or _spread(args):
            out.append(line[pos:m.end()])
            pos = m.end()
            continue
        out.append(line[pos:m.start()] + "Key(" + args + ")")
        pos = outer_close + 1
        changed = True
    if not changed:
        return None
    out.append(line[pos:])
    return "".join(out)


def _top_level_comma(args: str) -> bool:
    depth, j = 0, 0
    while j < len(args):
        c = args[j]
        if c == '"':
            j += 1
            while j < len(args) and args[j] != '"':
                j += 2 if args[j] == "\\" else 1
        elif c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
        elif c == "," and depth == 0:
            return True
        j += 1
    return False


def _strip_parens(expr: str) -> str:
    expr = expr.strip()
    while expr.startswith("(") and _closing_paren(expr, 0) == len(expr) - 1:
        expr = expr[1:-1].strip()
    return expr


def _postfix(expr: str) -> bool:
    """Whether ``expr`` is one postfix chain (``a.b(c)[d] { e }.f``), so ``.fN`` binds to all of it."""
    if not re.match(r"[A-Za-z_]|\d+(?:\.\d+)?$", expr):
        return False
    depth, j = 0, 0
    while j < len(expr):
        c = expr[j]
        if c == '"':
            j += 1
            while j < len(expr) and expr[j] != '"':
                j += 2 if expr[j] == "\\" else 1
        elif c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
        elif depth == 0 and c == " " and re.match(r" *\{", expr[j:]):
            pass  # a trailing lambda: `xs.maxOf { ... }`
        elif depth == 0 and not (c.isalnum() or c in "_.!"):
            return False
        j += 1
    return depth == 0


def fixed_formats(line: str) -> str | None:
    """The line with each single-argument ``"%.Nf".format(x)`` written ``x.fN``, or None."""
    out, pos, changed = [], 0, False
    while m := FIXED_FORMAT.search(line, pos):
        close = _closing_paren(line, m.end() - 1)
        args = line[m.end():close] if close >= 0 else ""
        if close < 0 or not args.strip() or _top_level_comma(args) or _spread(args):
            out.append(line[pos:m.end()])
            pos = m.end()
            continue
        inner = fixed_formats(args)
        expr = _strip_parens(inner if inner is not None else args)
        receiver = expr if _postfix(expr) else f"({expr})"
        out.append(line[pos:m.start()] + f"{receiver}.f{m['digits']}")
        pos = close + 1
        changed = True
    if not changed:
        return None
    out.append(line[pos:])
    return "".join(out)


def uint_lambda(line: str) -> str | None:
    if not (m := UINT_PUSH.match(line)):
        return None
    expr = m["expr"].strip()
    if expr.startswith("(") and _closing_paren(expr, 0) == len(expr) - 1:
        expr = expr[1:-1].strip()
    elif not SIMPLE_RECEIVER.match(expr):
        return None
    return f"{m['head']}{expr}{m['tail']}"


def barrier_task(lines: list[str], i: int, end: int) -> tuple[int, str] | None:
    """For a ``computeTask { _, cmd, _ ->`` at ``i`` whose body is only memory barriers:
    (index of its closing line, the replacement line)."""
    if not (m := BARRIER_TASK.match(lines[i])):
        return None
    j, compute, graphics = i + 1, False, False
    while j < end and (COMPUTE_BARRIER_LINE.match(lines[j]) or GRAPHICS_BARRIER_LINE.match(lines[j])):
        compute |= bool(COMPUTE_BARRIER_LINE.match(lines[j]))
        graphics |= bool(GRAPHICS_BARRIER_LINE.match(lines[j]))
        j += 1
    if not compute or j >= end or not (c := CLOSE_BRACE.match(lines[j])):
        return None
    call = "computeBarrier(graphics = true)" if graphics else "computeBarrier()"
    return j, f"{m['head']}{call}{c['rest']}"


UNUSED_IMPORTS = {
    "import afield.graphics.vulkan.Renderer": re.compile(r"\bRenderer\b"),
    "import afield.document.context.fromContext": re.compile(r"\bfromContext\b"),
}


# Rules whose unfixable findings are judgement calls: printed as notes, never a failure.
NOTE_RULES = {"redundant-renderer", "box-alias", "list-literal", "array-literal", "uint-push-lambda",
              "fullscreen-triangle", "qualified-math"}


@dataclass(frozen=True)
class Finding:
    path: str
    line: int  # 1-based, in the file
    rule: str
    message: str
    fixable: bool
    blocking: bool = True  # False: printed as a note, does not fail the check


DEMOS = "dev_docs/agents/demos"


def _under(path: str, root: str) -> bool:
    return path == root or path.startswith(root + "/")


def _is_demo_file(path: str, *names: str) -> bool:
    parts = path.split("/")
    return _under(path, DEMOS) and len(parts) == 5 and parts[-1] in names


def in_corpus(path: str) -> bool:
    if any(_under(path, root) for root in GENERATED_ROOTS):
        return False
    if not any(_under(path, root) for root in CORPUS_ROOTS):
        return False
    if "backups" in path.split("/")[:-1]:
        return False
    if path.endswith(".kt"):
        return True
    if path.endswith(".md"):
        return _under(path, "public/docs") or _is_demo_file(path, "document.md")
    if path.endswith((".yaml", ".yml")):
        return _under(path, "dev_docs/agents/transcripts") or _is_demo_file(path, "build.yaml", "verify.yaml")
    return False


def kotlin_blocks(path: str, lines: list[str]) -> list[tuple[int, int]]:
    """Half-open [start, end) line ranges holding Kotlin, by file kind."""
    if path.endswith(".kt"):
        return [(0, len(lines))]
    blocks: list[tuple[int, int]] = []
    if path.endswith(".md"):
        start = None
        for i, line in enumerate(lines):
            stripped = line.strip()
            # ```kotlin, ```{.kotlin}, and the docs runner's ```diffstatic {data-lang=kotlin ...}.
            if start is None and re.match(r"^`{3,}\s*(?:\{?\s*\.?kotlin\b|\S*\s*\{[^}]*\bdata-lang=kotlin\b)", stripped):
                start = i + 1
            elif start is not None and re.match(r"^`{3,}\s*$", stripped):
                blocks.append((start, i))
                start = None
        return blocks
    # YAML: a `code: |` (or `|-`, `|+`) key, then every line indented deeper than the key or blank.
    i = 0
    while i < len(lines):
        m = re.match(r"^(\s*)(?:-\s+)?code:\s*\|[-+]?\s*$", lines[i])
        if not m:
            i += 1
            continue
        key_indent = len(m.group(1))
        j = i + 1
        while j < len(lines):
            line = lines[j]
            if line.strip() and len(line) - len(line.lstrip()) <= key_indent:
                break
            j += 1
        blocks.append((i + 1, j))
        i = j
    return blocks


def _closing_paren(line: str, open_at: int) -> int:
    """Index of the `)` matching `line[open_at]`, or -1 if it is not on this line. Skips string and
    char literals; a `//` comment ends the search."""
    depth, j = 0, open_at
    while j < len(line):
        c = line[j]
        if c == '"':
            j += 1
            while j < len(line) and line[j] != '"':
                j += 2 if line[j] == "\\" else 1
        elif c == "'" and (m := re.match(r"'(\\.|[^\\'])'", line[j:])):
            j += m.end() - 1
        elif line.startswith("//", j):
            return -1
        elif c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
            if depth == 0:
                return j if c == ")" else -1
        j += 1
    return -1


def _spread(args: str) -> bool:
    depth = 0
    for k, c in enumerate(args):
        if c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
        elif c == "*" and depth == 0 and not re.search(r"[\w)\]]\s*$", args[:k]):
            return True
    return False


def list_literals(line: str, prev: str = "", next: str = "") -> tuple[str, bool] | None:
    """`(rewritten line, every call converted)` if the line holds a `listOf(...)` with arguments.
    `prev` is the line before, whose trailing operator makes a call opening this line an operand.
    `next` is the line after: a call that is the whole statement right before a closing `}` is a
    lambda's result, which has no expected type, so a literal there does not compile (11-02's
    flow_matching capture failure, reintroduced by a lander fixup on 11-03)."""
    out, pos, found, complete = [], 0, False, True
    while m := LIST_OF.search(line, pos):
        close = _closing_paren(line, m.end() - 1)
        args = line[m.end():close] if close >= 0 else line[m.end():]
        before = line[:m.start()]
        after = line[close + 1:].split("//")[0].strip() if close >= 0 else ""
        operand = bool(OPERATOR_BEFORE.search(before) or
                       (not before.strip() and OPERATOR_BEFORE.search(prev.split("//")[0])) or
                       (close >= 0 and re.match(r"[-+*/%]", after)))
        receiver = close >= 0 and (after.startswith((".", "?.", "!!")) or
                                   (not after and next.strip().startswith((".", "?."))))
        result = close >= 0 and (
            (not before.strip() and not after and next.strip().startswith("}")) or
            (re.search(r"(?:->|\{)\s*$", before) and after.startswith("}"))
        )
        if operand or receiver or result or (close >= 0 and (not args.strip() or _spread(args))):
            out.append(line[pos:m.end()])
            pos = m.end()
            continue
        found = True
        if close < 0:
            complete = False
            break
        out.append(line[pos:m.start()] + "[")
        pos = m.end()
        inner = list_literals(args)
        out.append((inner[0] if inner else args) + "]")
        complete = complete and (inner is None or inner[1])
        pos = close + 1
    if not found:
        return None
    out.append(line[pos:])
    return "".join(out), complete


def qualified_math(line: str, shadowed: bool, own: set[str]) -> tuple[str, bool] | None:
    """`(line without the reportable kotlin.math. prefixes, all of them removable)`, or None.

    ``shadowed``: the block names a receiver whose members shadow the math names, so only the
    constants are reported. ``own``: names the block declares itself, where the prefix picks the
    library function over the local one; those are reported but not rewritten."""
    if IMPORT_LINE.match(line):
        return None
    found, complete = False, True

    def strip(m: re.Match) -> str:
        nonlocal found, complete
        name = m["name"]
        if shadowed and name not in MATH_CONSTANTS:
            return m[0]
        found = True
        if name in own:
            complete = False
            return m[0]
        return name

    out = QUALIFIED_MATH.sub(strip, line)
    return (out, complete) if found else None


def declared_names(text: str) -> set[str]:
    return set(re.findall(r"(?<![\w.])(?:fun|val|var)\s+(?:<[^>]*>\s*)?(\w+)", text))


def _call_arities(text: str, name: str) -> list[int]:
    """Argument counts of each bare `name(...)` call in ``text`` (not `x.name(`, not a declaration)."""
    out = []
    for line in text.split("\n"):
        for m in re.finditer(r"(?<![\w.`])%s\s*\(" % re.escape(name), line):
            if re.search(r"\bfun\s+(?:<[^>]*>\s*)?$", line[:m.start()]):
                continue
            close = _closing_paren(line, m.end() - 1)
            if close < 0:
                out.append(-1)  # spans lines: arity unknown
                continue
            args = line[m.end():close]
            out.append(0 if not args.strip() else 1 + sum(
                1 for k, c in enumerate(args) if c == "," and _depth(args, k) == 0))
    return out


def _depth(s: str, k: int) -> int:
    depth = 0
    for c in s[:k]:
        depth += 1 if c in "([{" else (-1 if c in ")]}" else 0)
    return depth


def math_shadows(lines: list[str], start: int, end: int) -> list[tuple[int, str, str]]:
    """(line index, name, kind) of each declaration that shadows a kotlin.math name the block calls."""
    text = "\n".join(lines[start:end])
    out = []
    for i in range(start, end):
        if not (m := MATH_DECL.match(lines[i])):
            continue
        calls = _call_arities(text, m["name"])
        if m["kind"] == "fun":
            calls = [a for a in calls if a in MATH_ARITY[m["name"]]]
        if calls:
            out.append((i, m["name"], m["kind"]))
    return out


def array_literal(line: str) -> tuple[str, bool] | None:
    """`(rewritten line, rewritable)` for a line holding an array factory call with arguments.

    Only a declaration whose whole initializer is the call is rewritten (`val xs = doubleArrayOf(..)`
    becomes `val xs: DoubleArray = [..]`): there the declared type is the literal's expected type. A
    declaration spanning lines, or `arrayOf` with no declared `Array<T>`, is a note. An argument
    position is not reported at all: an overloaded or generic parameter leaves the literal without
    an expected type, and this line-by-line check cannot see the callee."""
    m = ARRAY_FACTORY.search(line)
    if not m:
        return None
    close = _closing_paren(line, m.end() - 1)
    if close >= 0 and not line[m.end():close].strip():
        return None  # an empty array: `intArrayOf()` has no literal spelling worth a finding
    d = ARRAY_DECL.match(line)
    if not d or d.end() != m.end():
        return None  # an argument or nested element: whether `[..]` has a type there is the callee's
    if close < 0:
        return line, False
    args = line[m.end():close]
    rest = line[close + 1:]
    if rest.split("//")[0].strip():
        return None  # a receiver (`doubleArrayOf(..).toFn()`): the initializer is not the array
    if _spread(args) or ARRAY_FACTORY.search(args):
        return line, False
    declared = d["type"].strip() if d["type"] else None
    target = declared or ARRAY_TYPES.get(d["fn"])
    if target is None:
        return line, False
    return f"{d['head']}: {target} = [{args}]{rest}", True


def _helper_findings(lines: list[str], i: int, end: int, makes_push: bool) -> list[tuple[int, str, str, bool]]:
    """Findings of the approved-helper rules on line ``i``."""
    line, out = lines[i], []
    if key_pairs(line) is not None:
        out.append((i, "key-pairs",
                    "write `scope.Key(\"name\" to value, ...)`: `Key` takes the pairs itself", True))
    if fixed_formats(line) is not None:
        out.append((i, "fixed-format",
                    "write `x.f3` for `\"%.3f\".format(x)` (Number.f0..f9, Locale.ROOT)", True))
    if STARTING_CAST.search(line):
        out.append((i, "starting-value-cast",
                    "write `q.startAt(v)`: smoothTo/inertialTo return Interpolant<T>, no cast needed", True))
    if uint_lambda(line) is not None:
        if makes_push:
            out.append((i, "uint-push-lambda",
                        "write `{ n }`: generated uint push members take an Int lambda", True))
        else:
            out.append((i, "uint-push-lambda",
                        "if this is a generated uint push member, drop `.toUInt()`: it takes an Int lambda", False))
    if barrier_task(lines, i, end) is not None:
        out.append((i, "compute-barrier",
                    "write `computeBarrier()` (`computeBarrier(graphics = true)` when it also publishes to "
                    "graphics) instead of a computeTask of memory barriers", True))
    if HAND_WALL_ORTHO.search(line):
        out.append((i, "wall-projection",
                    "write `m.push[\"worldToClip\"] = program.wall.worldToClip()` (import "
                    "afield.lang.rectsl.worldToClip): it also honours a top-left wall origin", False))
    if m := TRIANGLE_RESIZE.search(line):
        out.append((i, "fullscreen-triangle",
                    f"if the vertex shader draws from gl_VertexIndex with no attributes, write "
                    f"`val {m['mesh']} = fullscreenTriangle({m['module'].strip()})` instead of a Mesh resized to 3", False))
    return out


RAW_SHADER_PROPERTY = re.compile(
    r'^\s*(?:(?:val|var)\s+\w+(?:\s*:[^=]+)?\s*=\s*)?'
    r'(?:(?P<receiver>[A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*)\.)?'
    r'getPropertyRaw\(\s*"(?P<stage>vertex|fragment|compute|task|mesh)"\s*\)'
)


def check_block(lines: list[str], start: int, end: int, literals: bool = False,
                helpers: bool = True, markup: bool = False) -> list[tuple[int, str, str, bool]]:
    """(line index, rule, message, fixable) for one Kotlin block. ``helpers`` False skips the
    approved-helper rules (a listing quoting recorded source); ``markup`` adds ``svg-markup`` (docs pages
    and transcripts)."""
    text = "\n".join(lines[start:end])
    starts_coroutines = bool(COROUTINE_START.search(text))
    makes_push = bool(MAKES_PUSH_MEMBERS.search(text))
    animates = bool(ANIMATES.search(text))
    math_shadowed = bool(MATH_SHADOW_SCOPE.search(text))
    own = declared_names(text)
    out = []
    if not math_shadowed:
        for i, name, kind in math_shadows(lines, start, end):
            out.append((i, "math-name-shadow",
                        f"rename this `{kind} {name}`: the block also calls `{name}(...)`, which reads as "
                        f"kotlin.math.{name} but may resolve to the local one", False))
    for i in range(start, end):
        line = lines[i]
        if qm := qualified_math(line, math_shadowed, own):
            out.append((i, "qualified-math",
                        "write the bare name (`cos(x)`, `PI`): box code already sees kotlin.math" if qm[1] else
                        "this block declares a function or value of the same name, so the `kotlin.math.` prefix "
                        "may be choosing the library one: rename the local one, then drop the prefix", qm[1]))
        if HTML_TABLE.search(line):
            out.append((i, "html-table",
                        "build the table as Markdown and show it with `markdown(\"channel\", text)`; a page "
                        "that has to be HTML says so with `idiom-ok: html-table` in a comment", False))
        if animates and (m := FRAMES_SHADOW.match(line)):
            out.append((i, "frames-name-shadow",
                        f"rename `{m['name']}()`: inside loop {{ }} / frames {{ }} `{m['name']}()` is the animation's own "
                        f"Frames.{m['name']}(), so a call meant for this helper {'advances a frame' if m['name'] in ('frame', 'delay', 'wait') else 'ends the animation'} instead", False))
        if RENDERER_LINE.match(line):
            if starts_coroutines:
                out.append((i, "redundant-renderer",
                            "`renderer` is inherited from the renderer box; this box starts coroutines, so keep the "
                            "copy only if a `start { }` body uses it, and otherwise delete it", False))
            else:
                out.append((i, "redundant-renderer",
                            "delete: `renderer` is inherited from the renderer box (prop<Renderer>(renderer))", True))
        elif m := BIND_PUSH.match(line):
            out.append((i, "bind-push-constant",
                        f"write `{m['target']}.{m['name']} = {m['lambda']}`: moduleHere generates the property", True))
        elif m := LOOKUP_ALIAS.match(line):
            out.append((i, "box-context-lookup",
                        f"write `val {m['name']} = thisBox`, and consider removing `{m['name']}`: the box is the "
                        f"implicit receiver", True))
        elif m := BOX_ALIAS.match(line):
            out.append((i, "box-alias",
                        f"`{m['name']}` is the box this code runs in, already the implicit receiver; unless it earns "
                        f"its line, write `foo` for `{m['name']}.foo` and `thisBox` where the box is an argument", False))
        elif BOX_CONTEXT.search(line):
            out.append((i, "box-context-lookup",
                        "write `thisBox` (and usually not even that: the box is the implicit receiver)", True))
        elif SPACED_MARKER.match(line):
            out.append((i, "spaced-fragment-marker",
                        "write `//%-`, the documented spelling of a fragment break", True))
        if helpers:
            if raw := RAW_SHADER_PROPERTY.match(line):
                receiver = raw['receiver']
                typed = (receiver + '.' if receiver and receiver != 'thisBox' else '') + raw['stage']
                out.append((i, "raw-shader-property",
                            f"use typed `{typed}`; shader properties already exist on Box, no raw cast/helper needed", False))
            out.extend(_helper_findings(lines, i, end, makes_push))
        if literals and (lit := list_literals(line, lines[i - 1] if i > start else "",
                                                    lines[i + 1] if i + 1 < end else "")):
            out.append((i, "list-literal",
                        "write the list as a collection literal, `[a, b, c]`" if lit[1] else
                        "if no argument is a spread (`*xs`), write the list as a collection literal: change "
                        "`listOf(` to `[` and its `)` to `]`", lit[1]))
        if literals and (arr := array_literal(line)):
            out.append((i, "array-literal",
                        "write the array as a collection literal with its type declared, `val xs: DoubleArray = "
                        "[a, b]`" if arr[1] else
                        "declare the type and write a collection literal: `val xs: DoubleArray = [a, b]` "
                        "(`Array<T>` for arrayOf)", arr[1]))
    if markup and (hits := svg_markup(lines, start, end)):
        i, what = hits[0]
        more = f" (and {len(hits) - 1} more line(s) of it below)" if len(hits) > 1 else ""
        out.append((i, "svg-markup",
                    f"{what}{more}: draw a docs figure with Plotly (`showSignals`, `linePlot`, `scatter`; "
                    "public/docs/chart.md \"Reach for Plotly first\", src/jvmMain/kotlin/afield/ui/visualization/"
                    "plotly.kt) or a `Chart` (`showChart`), and label it there, not with SVG text; markup "
                    "that is the point says `idiom-ok: svg-markup` in a comment", False))
    return out


def _fix_helpers(line: str, makes_push: bool) -> str:
    if (rewritten := key_pairs(line)) is not None:
        line = rewritten
    if (rewritten := fixed_formats(line)) is not None:
        line = rewritten
    line = STARTING_CAST.sub(lambda m: f"{m['name']}.startAt(", line)
    if makes_push and (rewritten := uint_lambda(line)) is not None:
        line = rewritten
    return line


def fix_block(lines: list[str], start: int, end: int, literals: bool = False, helpers: bool = True,
              path: str = "", whole: str = "") -> list[str]:
    """The block's lines with every fixable finding rewritten, and imports it orphaned removed."""
    block = lines[start:end]
    text = "\n".join(block)
    starts_coroutines = bool(COROUTINE_START.search(text))
    makes_push = bool(MAKES_PUSH_MEMBERS.search(text))
    math_shadowed = bool(MATH_SHADOW_SCOPE.search(text))
    own = declared_names(text)
    exempt = exempt_rules(text, path, whole)
    out: list[str] = []
    removed_renderer = False
    skip_to = -1
    for k, line in enumerate(block):
        if k <= skip_to:
            continue
        if helpers and (barrier := barrier_task(block, k, len(block))):
            skip_to, line = barrier
            out.append(line)
            continue
        if helpers:
            line = _fix_helpers(line, makes_push)
        if helpers and "qualified-math" not in exempt and (qm := qualified_math(line, math_shadowed, own)) and qm[1]:
            line = qm[0]
        if literals and "array-literal" not in exempt and (arr := array_literal(line)) and arr[1]:
            line = arr[0]
        if RENDERER_LINE.match(line) and not starts_coroutines:
            removed_renderer = True
            continue
        if m := BIND_PUSH.match(line):
            out.append(f"{m['indent']}{m['target']}.{m['name']} = {m['lambda']}")
            continue
        if m := SPACED_MARKER.match(line):
            out.append(f"{m['indent']}//%-{m['rest']}")
            continue
        if m := LOOKUP_ALIAS.match(line):
            out.append(f"{m['head']}thisBox{m['tail']}")
            continue
        if BOX_CONTEXT.search(line):
            out.append(BOX_CONTEXT.sub("thisBox", line))
            continue
        if literals and (lit := list_literals(line, block[k - 1] if k else "",
                                                    block[k + 1] if k + 1 < len(block) else "")) and lit[1]:
            line = lit[0]
        out.append(line)
    if removed_renderer:
        for imp, use in UNUSED_IMPORTS.items():
            rest = [l for l in out if l.strip() != imp]
            if len(rest) != len(out) and not use.search("\n".join(rest)):
                out = rest
        # A deleted line between two blank lines leaves a double blank; keep one.
        collapsed: list[str] = []
        for line in out:
            if not line.strip() and collapsed and not collapsed[-1].strip():
                continue
            collapsed.append(line)
        # Nor may the block now open on a blank line where the imports were.
        while collapsed and not collapsed[0].strip():
            collapsed.pop(0)
        out = collapsed
    return out


# The reference pages are generated from KDoc in src/; their samples are fixed at the source, and
# the KDoc samples are not box-code corpus yet.
GENERATED_REFERENCE = "public/docs/reference"
REFERENCE_EXEMPT = {"qualified-math", "math-name-shadow", "html-table", "array-literal"}


# Kotlin compiled to JS (RemoteAR, visionOS, RemoteJS boxes) has no kotlin.math default import, so
# there the prefix is load-bearing (remotear_scene_motion's bounce, 2026-12-07).
KOTLIN_JS = re.compile(r"mainLanguage:\s*(?:kotlinjs|remotejs)\b|data-lang=kotlinjs\b")


def exempt_rules(text: str, path: str = "", whole: str = "") -> set[str]:
    rules = {r.strip() for m in EXEMPTION.finditer(text) for r in m["rules"].split(",")}
    if KOTLIN_JS.search(whole):
        rules.add("qualified-math")
    return rules | REFERENCE_EXEMPT if _under(path, GENERATED_REFERENCE) else rules


# A quoted listing shows recorded bytes (and an excerpt can lose the `with(Functions)` around it).
RECORDED_EXEMPT = {"qualified-math", "math-name-shadow", "array-literal", "html-table"}

RECORDED_OPEN = re.compile(r"^<!-- (?P<marker>[\w-]+-source):(?P<name>[\w-]+) -->\s*$")


def recorded_regions(lines: list[str]) -> list[tuple[int, int]]:
    """Line ranges between `<!-- X-source:N -->` and `<!-- /X-source:N -->`, which `conversation_demo.sync_blocks` fills."""
    regions, open_at = [], {}
    for i, line in enumerate(lines):
        if (m := RECORDED_OPEN.match(line)):
            open_at[(m["marker"], m["name"])] = i
        elif line.startswith("<!-- /"):
            key = tuple(line[6:].removesuffix(" -->").strip().split(":", 1))
            if key in open_at:
                regions.append((open_at.pop(key), i))
    return regions


def _svg_listed(path: str, lines: list[str], start: int, seen: set[tuple[str, str]] | None) -> str | None:
    """How ``SVG_MARKUP_BLOCKS`` lists this block ("allowed", "debt"), or None; records the entry in ``seen``."""
    key = (path, block_name(path, lines, start) or "")
    if key not in SVG_MARKUP_BLOCKS:
        return None
    if seen is not None:
        seen.add(key)
    return SVG_MARKUP_BLOCKS[key][0]


def process(path: str, root: Path, fix: bool, collection_literals: bool = False,
            seen_svg: set[tuple[str, str]] | None = None) -> list[Finding]:
    file = root / path
    try:
        original = file.read_text(encoding="utf-8")
    except (OSError, UnicodeDecodeError):
        return []
    lines = original.split("\n")
    blocks = kotlin_blocks(path, lines)
    literals = collection_literals or lists_as_literals(path)
    recorded = recorded_regions(lines)
    # A listing a packager copies from saved source (between `<!-- NAME-source:BLOCK -->` markers) shows the
    # recorded bytes; rewriting its lists would make the page disagree with the record it quotes.
    quoted = lambda start: any(a <= start < b for a, b in recorded)
    spelled = lambda start: literals and not quoted(start)
    markup = svg_markup_scope(path)
    findings = []
    for start, end in blocks:
        exempt = exempt_rules("\n".join(lines[start:end]), path, original) | (RECORDED_EXEMPT if quoted(start) else set())
        listed = None
        for i, rule, message, fixable in check_block(lines, start, end, spelled(start), not quoted(start), markup):
            if rule in exempt:
                continue
            blocking = fixable or rule not in NOTE_RULES
            if rule == "svg-markup":
                listed = listed or _svg_listed(path, lines, start, seen_svg) or "unlisted"
                if listed == "allowed":
                    continue
                if listed == "debt":
                    blocking, message = False, f"known debt, listed in SVG_MARKUP_BLOCKS: {message}"
            findings.append(Finding(path, i + 1, rule, message, fixable, blocking=blocking))
    if fix and any(f.fixable for f in findings):
        for start, end in reversed(blocks):
            lines[start:end] = fix_block(lines, start, end, spelled(start), not quoted(start), path, original)
        file.write_text("\n".join(lines), encoding="utf-8")
    return findings


MIRROR_FENCE = re.compile(r'^(`{3,})\w* \[field-property box="[^"]+" name="[^"]+" path="(?P<path>[^"]+)"\]\n'
                          r'(?P<body>.*?)^\1[ \t]*$', re.M | re.S)


def refresh_mirror_digests(document_md: Path) -> None:
    """Re-derive document.md's ``lines``/``characters``/``sha256`` for blocks whose fence is their sidecar.

    The counts are ``SavingContext``'s: characters is the Kotlin string's length (UTF-16 units), lines
    counts newlines plus an unterminated last line. Blocks that already disagree with their sidecar are
    left alone: that drift predates this edit and is a re-save in Field, not a digest.
    """
    demo = document_md.parent
    original = text = document_md.read_text(encoding="utf-8")
    for m in MIRROR_FENCE.finditer(original):
        sidecar = demo / m["path"]
        if not sidecar.is_file():
            continue
        source = sidecar.read_text(encoding="utf-8")
        if m["body"].rstrip("\n") != source.rstrip("\n"):
            continue
        lines = source.count("\n") + (0 if not source or source.endswith("\n") else 1)
        characters = len(source.encode("utf-16-le")) // 2
        digest = hashlib.sha256(source.encode("utf-8")).hexdigest()
        text = re.sub(
            r'("path" "%s" "lines" )\d+( "characters" )\d+( "sha256" ")\w+(")' % re.escape(m["path"]),
            lambda d: f"{d[1]}{lines}{d[2]}{characters}{d[3]}{digest}{d[4]}", text,
        )
    if text != original:
        document_md.write_text(text, encoding="utf-8")


def tracked_paths(root: Path) -> list[str] | None:
    """What git tracks under the corpus roots, or None when ``root`` is not itself a checkout's top.

    An inherited ``GIT_DIR`` / ``GIT_WORK_TREE`` (a hook, the lander) would point git at some other
    repository than ``root``; the bounce of 2026-10-08 was the tests' fixture directory answered
    with the real repository's files, so neither is passed on and the top level must be ``root``.
    """
    env = {k: v for k, v in os.environ.items() if k not in ("GIT_DIR", "GIT_WORK_TREE")}

    def git(*args: str) -> str:
        return subprocess.run(["git", "-C", str(root), *args], capture_output=True, check=True,
                              env=env).stdout.decode("utf-8")

    try:
        if Path(git("rev-parse", "--show-toplevel").strip()).resolve() != root.resolve():
            return None
        return [p for p in git("ls-files", "-z", "--", *CORPUS_ROOTS).split("\0") if p]
    except (OSError, subprocess.CalledProcessError):
        return None


def corpus_paths(root: Path) -> list[str]:
    tracked = tracked_paths(root)
    if tracked is not None:
        return sorted(p for p in tracked if in_corpus(p) and (root / p).is_file())
    # Not a checkout (the tests' fixture directories): every file on disk.
    paths = []
    for corpus in CORPUS_ROOTS:
        base = root / corpus
        if not base.exists():
            continue
        for file in base.rglob("*"):
            if file.is_file():
                rel = file.relative_to(root).as_posix()
                if in_corpus(rel):
                    paths.append(rel)
    return sorted(paths)


def scoped_paths(args: argparse.Namespace) -> list[str] | None:
    """The scope as paths relative to ``--root``. An absolute path is taken relative to the root; one
    outside it is a usage error (OSError), not a silently empty scope: before 2026-12-10 an absolute
    path, or any path under another tree than ``--root``, dropped out and the run said "clean"."""
    if args.paths:
        raw = args.paths
    elif listing := os.environ.get("AFIELD_GUARD_CHANGED_PATHS_FILE"):
        raw = [l.strip() for l in Path(listing).read_text(encoding="utf-8").splitlines() if l.strip()]
    else:
        return None
    root = args.root.resolve()
    out = []
    for p in raw:
        path = Path(p)
        if path.is_absolute():
            try:
                path = path.resolve().relative_to(root)
            except ValueError:
                raise OSError(f"{p} is not under --root {root}") from None
        out.append(path.as_posix())
    return out


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--paths", nargs="*", help="repo-relative files to check (default: the whole corpus)")
    parser.add_argument("--collection-literals", action="store_true",
                        help="also audit collection literals in selected transcripts, demos and templates")
    parser.add_argument("--fix", action="store_true", help="rewrite fixable findings in place")
    parser.add_argument("--root", type=Path, default=REPO_ROOT, help=argparse.SUPPRESS)
    args = parser.parse_args(argv)

    try:
        scope = scoped_paths(args)
    except OSError as e:
        print(f"check_box_idioms: {e}", file=sys.stderr)
        return 2
    paths = corpus_paths(args.root) if scope is None else sorted(
        p for p in scope if in_corpus(p) and (args.root / p).is_file()
    )

    seen_svg: set[tuple[str, str]] = set()
    findings = [f for path in paths for f in process(path, args.root, args.fix, args.collection_literals, seen_svg)]
    # An entry for a checked file whose block no longer builds SVG (rewritten, renamed) has outlived its reason.
    checked = set(paths)
    findings += [
        Finding(path, 1, "svg-markup", f"SVG_MARKUP_BLOCKS in tools/check_box_idioms.py lists block `{name}` "
                f"({kind}), but no block of that name here builds SVG any more: delete the entry", False)
        for (path, name), (kind, _) in sorted(SVG_MARKUP_BLOCKS.items())
        if path in checked and (path, name) not in seen_svg
    ]
    if args.fix:
        # A fixed demo file has copies in its document.md mirror: fix those fences too (even when the
        # mirror was not in scope), then bring the mirror's digests up to date.
        demos = sorted({"/".join(f.path.split("/")[:4]) for f in findings if f.fixable and _under(f.path, DEMOS)})
        for demo in demos:
            mirror = f"{demo}/document.md"
            if (args.root / mirror).is_file():
                if mirror not in paths:
                    process(mirror, args.root, True, args.collection_literals)
                refresh_mirror_digests(args.root / mirror)
        if demos:
            print("check_box_idioms: refresh the inline copies with ./gradlew regenerateAgentDemos -Ponly="
                  + ",".join(d.split("/")[-1] for d in demos))
    remaining = [f for f in findings if not (args.fix and f.fixable)]
    notes = [f for f in remaining if not f.blocking]
    remaining = [f for f in remaining if f.blocking]
    for f in notes:
        print(f"{f.path}:{f.line}: note [{f.rule}] {f.message}")
    pages = box_style.load()
    explained = sorted({t for f in notes + remaining if (t := box_style.topic_for_rule(f.rule, pages))})
    if args.fix:
        fixed = len(findings) - len(remaining)
        if fixed:
            print(f"check_box_idioms: fixed {fixed} finding(s); now run ./gradlew checkBoxCodeCompiles")
    for f in remaining:
        print(f"{f.path}:{f.line}: [{f.rule}] {f.message}")
    if explained:
        # Once, not on every line: a file with twenty findings has two or three reasons.
        print("check_box_idioms: why, with examples: python3 tools/box_style.py " + " ".join(explained))
    if remaining:
        hint = " (re-run with --fix)" if any(f.fixable for f in remaining) else ""
        print(f"check_box_idioms: {len(remaining)} finding(s) in {len({f.path for f in remaining})} file(s){hint}",
              file=sys.stderr)
        return 1
    scope_word = "the corpus" if scope is None else f"{len(paths)} file(s)"
    print(f"check_box_idioms: clean ({scope_word})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
