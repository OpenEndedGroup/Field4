#!/usr/bin/env python3
"""Docs videos that film a wall clock.

A docs video normally steps `AnimationClock` one movie frame at a time, however long a frame takes to paint. A
box that reads the time any other way keeps real time, so its film runs too fast on a slow capture and too slow on
a quick one: `pinwheel_calculator/multiply.mp4` ran 1.9 times too fast. This lists every video fence whose box reads
such a clock, in its own code or in the code of its `transcript=`, `macro-file=` or `source-box=`.

A fence passes when it

- times its motion with `AnimationClock.nowSeconds()`, or with the `delay(ms)` of a `loop`, `forever` or `frames`,
  which waits on the same clock;
- films in real time, with `real-time=true`, because a pattern, live audio or a sender thread keeps the time;
- says why the clock does not reach the picture, with `wall-clock="only times each solve"`.

`capture="ui"` and `capture="native-window"` record in real time already and are not checked. A clock read inside a
library call is seen only if the call is listed in `REAL_TIME_CALLS`.

    uv run --project . --group docs python tools/check_video_clocks.py [page.md ...]
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO_ROOT / "public"))

import docs_hooks  # noqa: E402

DOCS = REPO_ROOT / "public" / "docs"
FENCE_RE = re.compile(r"^\s*(?P<ticks>`{3,}|~{3,})(?P<name>\w+_runner)\b(?P<rest>.*)$")
REAL_TIME_CAPTURES = {"ui", "native-window"}

# Clocks a box reads itself, in Kotlin, Python and JavaScript.
CLOCK_READS = re.compile(
    r"System\s*\.\s*(?:nanoTime|currentTimeMillis)|\b(?:Instant|LocalTime|LocalDateTime)\s*\.\s*now\b|\bTimeSource\b"
    r"|\bThread\s*\.\s*sleep\b|\btime\s*\.\s*(?:time|monotonic|perf_counter|sleep)\s*\(|\bperformance\s*\.\s*now\b|\bDate\s*\.\s*now\b"
)
# Library calls that keep real time: patterns and audio, and players and senders with threads of their own.
REAL_TIME_CALLS = re.compile(
    r"(?<![\w.])(?:audio|pat|orca|sonicPi|artnetOut|sacnOut)\s*\(|\bcv4\s*\.\s*Pipeline\s*\(|\.\s*respond(?:Ahead)?\s*\("
)
# `delay` is the frame builders' own, on AnimationClock, except in the coroutines a box starts beside them.
COROUTINES = re.compile(r"(?<![\w.])(?:go|start|inMain|launch|async)\s*(?:\([^()]*\)\s*)?\{|\bonMessage\s*<")
DELAY = re.compile(r"(?<![\w.])delay\s*\(")
PYTHON_COMMENT = re.compile(r"#[^\n]*")


def clocks_in(code: str, language: str = "kotlin") -> list[str]:
    """The real-time clocks `code` uses, as it spells them, leaving out comments and strings."""
    if language in ("python", "mojo"):
        code = PYTHON_COMMENT.sub(" ", code)
    else:
        code = docs_hooks.KOTLIN_STRING_OR_COMMENT_RE.sub(" ", code)
    found = [m.group().rstrip("( ").lstrip(". ") for pattern in (CLOCK_READS, REAL_TIME_CALLS) for m in pattern.finditer(code)]
    if COROUTINES.search(code) and DELAY.search(code):
        found.append("delay outside loop/frames")
    return sorted(set(found))


def filmed_code(code: str, options: "docs_hooks.RunnerOptions", page: Path) -> str:
    """The fence's own code, with that of the boxes its options name."""
    parts = [code]
    if options.macro_file:
        path = docs_hooks.resolve_macro_file_path(repo_root=REPO_ROOT, page_path=page, macro_file=options.macro_file)
        parts.append(docs_hooks.transcript_box_code(path.read_text(encoding="utf-8")))
    elif options.source_box:
        parts += [
            path.read_text(encoding="utf-8")
            for _, path in docs_hooks.source_box_properties_on_disk(
                repo_root=REPO_ROOT, source_box=options.source_box, source_box_properties=options.source_box_properties)
            if path.name.endswith("_code_.kt")
        ]
    return "\n".join(parts)


def video_fences(markdown: str, page: Path):
    """Each video fence of `page`: its 1-based line, its attributes, its parsed options and its body."""
    lines, i = markdown.split("\n"), 0
    while i < len(lines):
        opened = FENCE_RE.match(lines[i])
        if not opened:
            i += 1
            continue
        end = next((k for k in range(i + 1, len(lines)) if lines[k].strip() == opened["ticks"]), len(lines))
        attrs = docs_hooks.parse_attrs(opened["rest"])
        if docs_hooks.first_attr(attrs, "video"):
            options = docs_hooks.parse_runner_options(
                runner_name=opened["name"], open_line=lines[i].strip(), page_path=page, line_number=i + 1, block_index=0)
            yield i + 1, attrs, options, "\n".join(lines[i + 1:end])
        i = end + 1


def problems_in(markdown: str, page: Path) -> list[str]:
    """One line per video fence of `page` that films a wall clock without saying so."""
    problems = []
    for line, attrs, options, body in video_fences(markdown, page):
        language = docs_hooks.first_attr(attrs, "data-lang") or "kotlin"
        excused = options.real_time or options.source_image or (docs_hooks.first_attr(attrs, "wall-clock") or "").strip()
        if docs_hooks.effective_capture_mode(options) not in REAL_TIME_CAPTURES and not excused:
            clocks = clocks_in(filmed_code(body, options, page), language)
            if clocks:
                problems.append(
                    f"{page.name}:{line} {options.video} films {', '.join(clocks)}. Use AnimationClock.nowSeconds(), or "
                    f"real-time=true if a pattern or live audio keeps the time, or wall-clock=\"why it does not show\".")
    return problems


def check(pages: list[Path]) -> list[str]:
    return [problem for page in pages for problem in problems_in(page.read_text(encoding="utf-8"), page)]


def main(argv: list[str]) -> int:
    pages = [Path(a).resolve() for a in argv] or sorted(DOCS.rglob("*.md"))
    problems = check(pages)
    print("\n".join(problems) or f"check_video_clocks: {len(pages)} pages, no video films a wall clock unannounced")
    return 1 if problems else 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
