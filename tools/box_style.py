#!/usr/bin/env python3
"""Read the box style pages (``dev_docs/agents/box_style``) one topic at a time.

    python3 tools/box_style.py                          # the root page: every rule, one line each
    python3 tools/box_style.py plain-vars share-a-value # those topics
    python3 tools/box_style.py redundant-renderer       # the topic that explains a checkBoxIdioms rule

A topic's front matter names the ``check_box_idioms.py`` rules it explains (``checks``), which is how a
finding points at its reason. The MCP tool ``field_box_style`` calls this module; AI4's
``BoxStyleRequest`` (``BoxStyle.kt``) reads the same pages with the same rules.
"""

from __future__ import annotations

import argparse
import re
import sys
from dataclasses import dataclass
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
STYLE_DIR = REPO_ROOT / "dev_docs" / "agents" / "box_style"
ROOT_PAGE = "index"

FRONT_MATTER = re.compile(r"\A---\n(?P<fields>.*?)\n---\n+", re.S)
# Links are written relative to the page; an agent reads them from the top of the repository.
DOC_LINK = re.compile(r"\]\((?:\.\./)+(?=public/)")


class UnknownTopic(ValueError):
    """A name that is neither a topic nor a rule some topic explains."""


@dataclass(frozen=True)
class Topic:
    id: str
    body: str
    checks: tuple[str, ...]
    see: tuple[str, ...]


def _names(fields: str, key: str) -> tuple[str, ...]:
    m = re.search(rf"^{key}:\s*\[(.*)\]\s*$", fields, re.M)
    return tuple(n.strip() for n in m[1].split(",") if n.strip()) if m else ()


def load(directory: Path = STYLE_DIR) -> dict[str, Topic]:
    topics = {}
    for page in sorted(directory.glob("*.md")):
        text = page.read_text(encoding="utf-8")
        front = FRONT_MATTER.match(text)
        fields = front["fields"] if front else ""
        body = DOC_LINK.sub("](", text[front.end():] if front else text).strip()
        topics[page.stem] = Topic(page.stem, body, _names(fields, "checks"), _names(fields, "see"))
    return topics


def topic_for_rule(rule: str, topics: dict[str, Topic] | None = None) -> str | None:
    """The topic that explains a ``check_box_idioms.py`` rule, or None when none does."""
    return next((t.id for t in (load() if topics is None else topics).values() if rule in t.checks), None)


def read(names: list[str], directory: Path = STYLE_DIR) -> str:
    """The named topics' pages, each once and in the order asked; the root page when none are named."""
    topics = load(directory)
    wanted: list[str] = []
    for name in names or [ROOT_PAGE]:
        key = name.strip().strip("[]`").lower()
        found = key if key in topics else topic_for_rule(key, topics)
        if found is None:
            known = ", ".join(t for t in topics if t != ROOT_PAGE)
            raise UnknownTopic(f"No box style topic '{name}'. Topics: {known}.")
        if found not in wanted:
            wanted.append(found)
    return "\n\n".join(topics[t].body for t in wanted)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("topics", nargs="*", help="topic ids or checkBoxIdioms rule names (default: the root page)")
    args = parser.parse_args(argv)
    try:
        print(read(args.topics))
    except UnknownTopic as e:
        print(f"box_style: {e}", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
