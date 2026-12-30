#!/usr/bin/env python3
"""Package the RectSL conversation starter and the three recorded sessions for the public page.

Everything published here comes from a recorded session. Nothing is re-rendered or summarised:

- each turn's transcript page is built from ``conversations/<turn>.md``, and the page's person-side
  actions come from ``conversations/<action>.human.json``;
- the images on those pages are the exact bytes the model was shown, taken out of the chat history
  Field saved (``rectsl_source_ai4_chat_history_.md`` keeps each one, in ``ai4_blobs/`` since 2026-12-30); the
  ``conversations/images`` sidecars the recorder wrote are the same bytes and are not committed;
- the page's listings (starter, final scenes, the edits it discusses) are copied from the saved
  revisions (``studies/rectsl_source/``) between ``<!-- rectsl-study-source:NAME -->`` markers;
- the three screenshots of Field itself come from ``tools/capture_rectsl_conversation.py``; this
  script only requires that they exist.

The rendering, zip and checks are ``tools/conversation_demo.py``'s. Run with --check to verify the
committed page and assets without rewriting them.
Use: uv run --project . --group docs python tools/package_rectsl_conversation.py [--check]
"""

from __future__ import annotations

from pathlib import Path

import conversation_demo as demo

ROOT = demo.ROOT
DEMOS = ROOT / "dev_docs/agents/demos"
OUTPUT = ROOT / "public/docs/assets/rectsl_conversation"
PAGE = ROOT / "public/docs/rectsl_conversation.md"
STARTER = "rectsl_conversation"
CHAT_FILE = "rectsl_source_ai4_chat_history_.md"
SCENE_FILE = "rectsl_source_rectSL_.rectsl"
TOOL_EXAMPLE = ROOT / "src/jvmMain/kotlin/afield/examples/rectsl/RectSLDocumentToolSmoke.kt"
STUDY = "studies/rectsl_source"
STARTER_FILES = ("README.md", "AGENTS.md", "metadata.edn", SCENE_FILE)
TOOLS_SOURCE = ROOT / "src/jvmMain/kotlin/afield/lang/rectsl/study/RectSLStudyTools.kt"
# Screenshots of Field itself, taken by tools/capture_rectsl_conversation.py rather than built here.
CAPTURED = ("card.png", "saved-chat.png", "window.png", "outline.png",
            # One live AI4 turn on the starter (2026-10-31); recapturing it calls a model, so no script does.
            "start-chat.png")

BACK_LABEL = "Talking a scene into existence"

EXAMPLES = {
    "lanterns": {
        "title": "Lanterns at dusk",
        "turns": {
            "01-lanterns": "Paper lanterns",
            "02-scatter": "A less orderly sky",
            "03-moods": "Three skies, motion untouched",
            "04-loop": "A seamless loop, shown",
            "05-flame": "This one, warmer",
        },
        # Exports the session wrote into the document; the clip is shown on the page.
        "files": ("files/lanterns-seam-check-two-loops.mp4",),
    },
    "tide": {
        "title": "A tide under a rising moon",
        "turns": {
            "01-tide": "The tide",
            "02-moon": "A moon and its shimmer",
            "03-faster": "Twice as fast, the moon untouched",
        },
        "files": (),
    },
    "score": {
        "title": "A visual score",
        "turns": {
            "01-score": "A score at 120 bpm",
            "02-canon": "A canon",
            "03-accent": "Which line? A longer accent",
        },
        "files": (),
    },
}


def example_folder(name: str) -> Path:
    return DEMOS / f"rectsl_conversation_{name}"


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
        return (f"Edited the scene by hand: `{action['replaced']}` became `{action['with']}`. "
                "The edit went through the property the editor writes and the window followed it; it was "
                "not checked in, so the study reported the editor as dirty.")
    if kind == "checkin":
        return f"Pressed Check in on the study card → `{after}` “{description}”"
    if kind == "cursor":
        return (f"Put the editor's cursor on line {action['line']}, `{action['text'].strip()}`. The window outlined "
                "the rectangles that line makes; nothing was written, and the study stayed at "
                f"`{after}`.")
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
        back_href="../../../rectsl_conversation/", back_label=BACK_LABEL, css_href="../conversation.css")


def assets() -> dict[str, bytes]:
    folder = DEMOS / STARTER
    result = {
        "conversation.css": demo.CSS.encode(),
        f"{STARTER}.zip": demo.deterministic_zip(STARTER, {f: (folder / f).read_bytes() for f in STARTER_FILES}),
        "RectSLStudyTools.kt": TOOLS_SOURCE.read_bytes(),
    }
    for name, example in EXAMPLES.items():
        folder = example_folder(name)
        images = demo.chat_images(demo.read_chat(folder / CHAT_FILE))
        for turn in example["turns"]:
            result.update(demo.turn_assets(name, turn, turn_text(name, turn), reader(name, turn), images,
                                           f"{name}/{turn}"))
        result[f"{name}/final.rectsl"] = (folder / SCENE_FILE).read_bytes()
        for relative in example["files"]:
            result[f"{name}/{Path(relative).name}"] = (folder / relative).read_bytes()
    return result


def revision(name: str, prefix: str) -> str:
    return demo.saved_revision(example_folder(name) / STUDY, prefix, ".rectsl", name)


def lines_with(source: str, *needles: str) -> str:
    """The lines of [source] containing any of [needles], in order — how an edit's reach is shown."""
    return "\n".join(line for line in source.splitlines() if any(n in line for n in needles))


def fence(source: str) -> str:
    return demo.diffstatic_fence("rectsl", source.rstrip())


def edit(before: str, after: str) -> str:
    return demo.diff_fence("rectsl", before.rstrip(), after.rstrip())


def folded(title: str, source: str) -> str:
    return demo.folded_example(title, fence(source))


def source_blocks() -> dict[str, str]:
    """Listings on the page, each copied from a saved revision."""
    heads = {name: (example_folder(name) / STUDY / "HEAD").read_text().strip() for name in EXAMPLES}
    finals = {name: (example_folder(name) / SCENE_FILE).read_text() for name in EXAMPLES}
    for name in EXAMPLES:
        assert finals[name] == revision(name, heads[name].split("-")[0]), f"{name}: the box does not hold HEAD"
    sky = ("# Blue", '"night" rect')
    example = TOOL_EXAMPLE.read_text().split("// example:start\n", 1)[1].split("// example:end", 1)[0]
    return {
        "starter": fence((DEMOS / STARTER / SCENE_FILE).read_text()),
        "rectangles-tool": demo.diffstatic_fence("kotlin", example.rstrip()),
        "lanterns-dusk": edit(lines_with(revision("lanterns", "r3"), *sky), lines_with(revision("lanterns", "r4"), *sky)),
        "tide-faster": edit(demo.excerpt(revision("tide", "r4"), '"tide" rect', ") array ;"),
                            demo.excerpt(revision("tide", "r5"), '"tide" rect', ") array ;")),
        "lanterns-flame": edit(lines_with(revision("lanterns", "r4"), '"flame" rect'), lines_with(revision("lanterns", "r5"), '"flame" rect')),
        "score-accent": edit(lines_with(revision("score", "r4"), 'linear-track "four-beats"'),
                             lines_with(revision("score", "r5"), 'linear-track "four-beats"')),
        "lanterns-final": folded(f"The complete scene · {heads['lanterns']}", finals["lanterns"]),
        "tide-final": folded(f"The complete scene · {heads['tide']}", finals["tide"]),
        "score-final": folded(f"The complete scene · {heads['score']}", finals["score"]),
    }


def main() -> None:
    demo.packager_main(__doc__, PAGE, "rectsl-study-source", source_blocks, OUTPUT, assets, "RectSL conversation",
                       CAPTURED, "tools/capture_rectsl_conversation.py", STARTER)


if __name__ == "__main__":
    main()
