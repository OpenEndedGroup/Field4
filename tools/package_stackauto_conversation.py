#!/usr/bin/env python3
"""Package the stack.auto conversation starter and its recorded session for the public page.

Everything published here comes from the recorded session. Nothing is re-rendered or summarised:

- each turn's transcript page is built from ``conversations/<turn>.md``, and the person's action
  from ``conversations/<action>.human.json``;
- the images on those pages, and the ones the page shows, are the exact bytes the model was shown,
  taken out of the chat history Field saved (``polytope_source_ai4_chat_history_.md`` keeps each one
  in ``ai4_blobs/`` since 2026-12-30); the ``conversations/images`` sidecars the recorder wrote are the same bytes and
  are not committed;
- the page's listings are copied from the saved revisions of each slot
  (``studies/polytope_source/stack.auto/<slot>/revisions/``), the starter, and the recorded box's
  shaders and code, between ``<!-- stackauto-study-source:NAME -->`` markers;
- the pictures of Field itself come from ``tools/capture_stackauto_conversation.py``; this script
  only requires that they exist.

The rendering, zip and checks are ``tools/conversation_demo.py``'s. Run with --check to verify the
committed page and assets without rewriting them.
Use: uv run --project . --group docs python tools/package_stackauto_conversation.py [--check]
"""

from __future__ import annotations

import json
import re
from pathlib import Path

import conversation_demo as demo

ROOT = demo.ROOT
DEMOS = ROOT / "dev_docs/agents/demos"
OUTPUT = ROOT / "public/docs/assets/stackauto_conversation"
PAGE = ROOT / "public/docs/stackauto_conversation.md"
STARTER = "stackauto_conversation"
EXAMPLE = "stackauto_conversation_polytope"
CHAT_FILE = "polytope_source_ai4_chat_history_.md"
CODE_FILE = "polytope_source_code_.kt"
STARTER_FILES = ("README.md", "AGENTS.md", "metadata.edn", "polytope_renderer_code_.kt", CODE_FILE,
                 "polytope_source_vertex_.glsl", "polytope_source_fragment_.glsl")
TOOLS_SOURCE = ROOT / "src/jvmMain/kotlin/afield/lang/stacksl/study/StackAutoStudyTools.kt"
CAPTURED = ("starter.png", "burst.mp4", "card.png", "in-shader.png", "saved-chat.png")
TITLE = "A polytope that bursts and burns"
TURNS = {
    "explode-01-burst": "A burst, the top first",
    "explode-02-shrink": "Open it up: out fast, back slowly",
    "decay-01-embers": "Hot metal, cooling",
    "decay-02-burn": "Burning through at the peak",
    "decay-03-ragged": "Ragged frames, not dots",
    "decay-04-look": "Is it what I asked for?",
}


def folder() -> Path:
    return DEMOS / EXAMPLE


def turn_text(turn: str) -> str:
    return demo.recorded_turn(folder(), turn, CHAT_FILE, turn)


def describe_action(action: dict) -> str:
    if action["action"] == "run":
        return ("Ran the polytope box. Its Kotlin ran again, which built the mesh the model had written, "
                "and the window drew the burn-through as frames; the slots stayed at "
                f"`{action['revisionAfter']}`.")
    raise ValueError(f"Unknown person-side action {action['action']}")


def actions_after() -> dict[str, list[dict]]:
    """Attach each person-side action to the turn it follows: decay-03a-run follows decay-03-ragged."""
    placed: dict[str, list[dict]] = {t: [] for t in TURNS}
    for path in sorted((folder() / "conversations").glob("*.human.json")):
        action = json.loads(path.read_text())
        prefix = re.match(r"^[a-z]+-\d+", action["label"]).group(0)
        owner = [t for t in TURNS if t.startswith(prefix + "-")]
        assert len(owner) == 1, f"{action['label']} follows no recorded turn"
        placed[owner[0]].append(action)
    return placed


def reader(turn: str) -> bytes:
    turns = list(TURNS)
    return demo.transcript_page(
        title=f"{TURNS[turn]} · {TITLE}", eyebrow=f"Field · AI4 / {TITLE} / turn {turns.index(turn) + 1:02}",
        titles=TURNS, current=turn,
        sections=demo.turn_sections(turns, turn, turn_text(turn), actions_after(), describe_action, after_last=False),
        back_href="../../../stackauto_conversation/", back_label="Talking to the StackSL in your shader",
        css_href="../conversation.css")


def assets() -> dict[str, bytes]:
    starter = DEMOS / STARTER
    result = {
        "conversation.css": demo.CSS.encode(),
        f"{STARTER}.zip": demo.deterministic_zip(STARTER, {f: (starter / f).read_bytes() for f in STARTER_FILES}),
        "StackAutoStudyTools.kt": TOOLS_SOURCE.read_bytes(),
    }
    images = demo.chat_images(demo.read_chat(folder() / CHAT_FILE))
    for turn in TURNS:
        result.update(demo.turn_assets("polytope", turn, turn_text(turn), reader(turn), images, turn))
    result["polytope/final-code.kt"] = (folder() / CODE_FILE).read_bytes()
    return result


def revision(slot: str, prefix: str) -> str:
    return demo.saved_revision(folder() / f"studies/polytope_source/stack.auto/{slot}/revisions", prefix, ".stacksl", slot)


def head(slot: str) -> str:
    revisions = folder() / f"studies/polytope_source/stack.auto/{slot}/revisions"
    return (revisions / (revisions / "HEAD").read_text().strip()).with_suffix(".stacksl").read_text()


def fence(source: str, lang: str = "stacksl") -> str:
    if lang == "kotlin":
        source = demo.current_kotlin_listing(source)
    return demo.diffstatic_fence(lang, source.strip("\n"))


def edit(before: str, after: str, lang: str) -> str:
    return demo.diff_fence(lang, before.strip("\n"), after.strip("\n"))


def folded(title: str, source: str, lang: str = "stacksl") -> str:
    return demo.folded_example(title, fence(source, lang))


def source_blocks() -> dict[str, str]:
    """Listings from saved sources, with the disclosed current Kotlin list spelling."""
    starter = DEMOS / STARTER
    code = (folder() / CODE_FILE).read_text()
    for slot in ("explode", "face_decay"):
        assignment = rf'module\.{re.escape(slot)}\s*=\s*"""{re.escape(head(slot))}"""'
        assert re.search(assignment, code), f"the box's code does not hold stack.auto.{slot}'s HEAD"
    starter_fragment = (starter / "polytope_source_fragment_.glsl").read_text()
    final_fragment = (folder() / "polytope_source_fragment_.glsl").read_text()
    return {
        "starter-slots": fence(demo.excerpt((starter / CODE_FILE).read_text(), "// The vertex shader's slot", '[0.75,0.72,0.68,1]\n"""'), "kotlin"),
        "starter-vertex": fence(demo.excerpt((starter / "polytope_source_vertex_.glsl").read_text(), "// explode(vec4", "* e.x;"), "glsl"),
        "starter-fragment": fence(demo.excerpt(starter_fragment, "// face_decay(vec4", "discard;"), "glsl"),
        "explode-burst": fence(revision("explode", "r2")),
        "explode-shrink": fence(revision("explode", "r3")),
        "decay-embers": fence(revision("face_decay", "r2")),
        "decay-burn": folded("face_decay after decay-02 · small round holes", revision("face_decay", "r3")),
        "decay-host": edit(demo.excerpt(starter_fragment, "// face_decay(vec4", "discard;"),
                           demo.excerpt(final_fragment, "// face_decay(vec4", "discard;"), "glsl"),
        "decay-mesh": folded("The mesh the model rebuilt, in the box's Kotlin — since shortened with faces, vertexMap and faceCentroids",
                             demo.excerpt(code, "val solid = canonicalConway", "\n// Time,").removesuffix("\n// Time,"), "kotlin"),
        "decay-final": fence(head("face_decay")),
    }


def main() -> None:
    demo.packager_main(__doc__, PAGE, "stackauto-study-source", source_blocks, OUTPUT, assets, "stack.auto conversation",
                       CAPTURED, "tools/capture_stackauto_conversation.py", STARTER)


if __name__ == "__main__":
    main()
