#!/usr/bin/env python3
"""Package the StackSL conversation starter and the three recorded sessions for the public page.

Everything published here comes from a recorded session. Nothing is re-rendered or summarised:

- each turn's transcript page is built from ``conversations/<turn>.md``, and the page's person-side
  actions come from ``conversations/<action>.human.json``;
- the images on those pages are the exact bytes the model was shown, taken out of the chat history
  Field saved (``stacksl_source_ai4_chat_history_.md`` keeps each one, in ``ai4_blobs/`` since 2026-12-30); the
  ``conversations/images`` sidecars the recorder wrote are the same bytes and are not committed;
- the page's listings (starter, final programs, the edits it discusses) are copied from the saved
  revisions (``studies/stacksl_source/``) between ``<!-- stacksl-study-source:NAME -->`` markers;
- the two screenshots of Field itself come from ``tools/capture_stacksl_conversation.py``; this
  script only requires that they exist.

The rendering, zip and checks are ``tools/conversation_demo.py``'s. Run with --check to verify the
committed page and assets without rewriting them.
Use: uv run --project . --group docs python tools/package_stacksl_conversation.py [--check]
"""

from __future__ import annotations

from pathlib import Path

import conversation_demo as demo

ROOT = demo.ROOT
DEMOS = ROOT / "dev_docs/agents/demos"
OUTPUT = ROOT / "public/docs/assets/stacksl_conversation"
PAGE = ROOT / "public/docs/stacksl_conversation.md"
STARTER = "stacksl_conversation"
CHAT_FILE = "stacksl_source_ai4_chat_history_.md"
PROGRAM_FILE = "stacksl_source_stackSL_.stacksl"
STUDY = "studies/stacksl_source"
STARTER_FILES = ("README.md", "AGENTS.md", "metadata.edn", PROGRAM_FILE)
TOOLS_SOURCE = ROOT / "src/jvmMain/kotlin/afield/lang/stacksl/study/StackSLStudyTools.kt"
# The page's "adding a tool" example, as the FIELD_TEST stacksl.study.document-tool runs it.
TOOL_EXAMPLE = ROOT / "src/jvmMain/kotlin/afield/examples/stacksl/StackSLDocumentToolSmoke.kt"
# Screenshots of Field itself, taken by tools/capture_stacksl_conversation.py rather than built here.
CAPTURED = ("card.png", "saved-chat.png", "stage.png")

BACK_LABEL = "Talking a shader into existence"

EXAMPLES = {
    "ink": {
        "title": "Ink in amber water",
        "turns": {
            "01-bloom": "An ink bloom",
            "02-structure": "Three ways to give it structure",
            "03-water": "Light in the water, ink untouched",
            "04-export": "A still and a clip",
        },
        # Exports the session wrote into the document; the clip is shown on the page.
        "files": ("files/indigo-amber-clip.mp4",),
    },
    "tiles": {
        "title": "Zellige tiles",
        "turns": {
            "01-zellige": "Eight-point rosettes",
            "02-symmetry": "Six, eight, ten or twelve points",
            "03-recolour": "Recolour, and prove the geometry held",
            "04-grout": "The person's grout, the model's look",
        },
        "files": (),
    },
    "aurora": {
        "title": "An aurora over hills",
        "turns": {
            "01-aurora": "Night sky and aurora",
            "02-still-hills": "Still, black hills",
            "03-mound": "What is that mound?",
            "04-folds": "Folds like fabric, three ways",
            "05-slower": "Half speed, measured",
        },
        "files": (),
    },
}


def example_folder(name: str) -> Path:
    return DEMOS / f"stacksl_conversation_{name}"


def turn_text(name: str, turn: str) -> str:
    return demo.recorded_turn(example_folder(name), turn, CHAT_FILE, f"{name}/{turn}")


def describe_action(action: dict) -> str:
    kind = action["action"]
    after = action["revisionAfter"]
    description = action["after"]["facts"]["description"]
    if kind == "adopt":
        return f"Adopted variant **{action['values'][0]}** in the study card → `{after}` “{description}”"
    if kind == "keep":
        knob, value = action["values"]
        return f"Moved knob {knob} to {value} with its slider in the study card and pressed Keep → `{after}` “{description}”"
    if kind == "edit":
        return (f"Edited the program by hand: `{action['replaced']}` became `{action['with']}`. "
                "The edit went through the property the editor writes; it was not checked in, so the "
                "study reported the editor as dirty.")
    if kind == "checkin":
        return f"Pressed Check in on the study card → `{after}` “{description}”"
    raise ValueError(f"Unknown person-side action {kind}")


def reader(name: str, turn: str) -> bytes:
    example = EXAMPLES[name]
    turns = list(example["turns"])
    placed = demo.numbered_actions(example_folder(name), turns, name)
    return demo.transcript_page(
        title=f"{example['turns'][turn]} · {example['title']}",
        eyebrow=f"Field · AI4 / {example['title']} / turn {turns.index(turn) + 1:02}",
        titles=example["turns"], current=turn,
        sections=demo.turn_sections(turns, turn, turn_text(name, turn), placed, describe_action),
        back_href="../../../stacksl_conversation/", back_label=BACK_LABEL, css_href="../conversation.css")


def assets() -> dict[str, bytes]:
    folder = DEMOS / STARTER
    result = {
        "conversation.css": demo.CSS.encode(),
        f"{STARTER}.zip": demo.deterministic_zip(STARTER, {f: (folder / f).read_bytes() for f in STARTER_FILES}),
        "StackSLStudyTools.kt": TOOLS_SOURCE.read_bytes(),
    }
    for name, example in EXAMPLES.items():
        folder = example_folder(name)
        images = demo.chat_images(demo.read_chat(folder / CHAT_FILE))
        for turn in example["turns"]:
            result.update(demo.turn_assets(name, turn, turn_text(name, turn), reader(name, turn), images,
                                           f"{name}/{turn}"))
        result[f"{name}/final.stacksl"] = (folder / PROGRAM_FILE).read_bytes()
        for relative in example["files"]:
            result[f"{name}/{Path(relative).name}"] = (folder / relative).read_bytes()
    return result


def revision(name: str, prefix: str) -> str:
    return demo.saved_revision(example_folder(name) / STUDY, prefix, ".stacksl", name)


def excerpt(source: str, start: str, end: str | None = None) -> str:
    begin = source.index(start)
    finish = source.index(end, begin) if end else len(source)
    return source[begin:finish].rstrip()


def fence(source: str) -> str:
    return demo.diffstatic_fence("stacksl", source.rstrip())


def edit(before: str, after: str) -> str:
    return demo.diff_fence("stacksl", before.rstrip(), after.rstrip())


def folded(title: str, source: str) -> str:
    return demo.folded_example(title, fence(source))


def source_blocks() -> dict[str, str]:
    """Listings on the page, each copied from a saved revision."""
    heads = {name: (example_folder(name) / STUDY / "HEAD").read_text().strip() for name in EXAMPLES}
    finals = {name: (example_folder(name) / PROGRAM_FILE).read_text() for name in EXAMPLES}
    for name in EXAMPLES:
        assert finals[name] == revision(name, heads[name].split("-")[0]), f"{name}: the box does not hold HEAD"
    ink_before, ink_after = revision("ink", "r4"), revision("ink", "r5")
    tiles_before, tiles_after = revision("tiles", "r3"), revision("tiles", "r4")
    aurora_before, aurora_after = revision("aurora", "r5"), revision("aurora", "r6")
    palette = ("# Cobalt stars", "\n<color\n")
    # The five time rates the half-speed edit changed: two in the curtain's edge, three in the folds.
    rates = lambda source: excerpt(source, "# The curtain's lower edge", "# Emerald lower")
    example = TOOL_EXAMPLE.read_text().split("// example:start\n", 1)[1].split("// example:end", 1)[0]
    return {
        "starter": fence((DEMOS / STARTER / PROGRAM_FILE).read_text()),
        "colour-tool": demo.diffstatic_fence("kotlin", example.rstrip()),
        "ink-water": edit(excerpt(ink_before, "# Fine pale threads"), excerpt(ink_after, "# Fine pale threads")),
        "tiles-recolour": edit(excerpt(tiles_before, *palette), excerpt(tiles_after, *palette)),
        "aurora-slower": edit(rates(aurora_before), rates(aurora_after)),
        "ink-final": folded(f"The complete program · {heads['ink']}", finals["ink"]),
        "tiles-final": folded(f"The complete program · {heads['tiles']}", finals["tiles"]),
        "aurora-final": folded(f"The complete program · {heads['aurora']}", finals["aurora"]),
    }


def main() -> None:
    demo.packager_main(__doc__, PAGE, "stacksl-study-source", source_blocks, OUTPUT, assets, "StackSL conversation",
                       CAPTURED, "tools/capture_stacksl_conversation.py", STARTER)


if __name__ == "__main__":
    main()
