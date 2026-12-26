"""What the per-language ``*_conversation_documents.py`` scripts share: the ``metadata.edn`` of a
conversation document in the bytes Field's EDN codec writes, and writing or ``--check``-ing files.
Stdlib only.
"""
from __future__ import annotations

from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def edn_string(text: str) -> str:
    return '"' + text.replace("\\", "\\\\").replace('"', '\\"').replace("\n", "\\n") + '"'


def metadata(folder: Path, boxes: tuple[dict, ...], chat_box: str, chat: str, persistent: str) -> str:
    """The ``metadata.edn`` of the document in [folder]: [boxes] under a root, each box's files read
    from [folder], with [chat_box] referring to the recorded [chat] sidecar when there is one.
    [persistent] is the ``"persistentProperties"`` entry and the closing brace."""
    written = []
    for box in boxes:
        def refs(ids):
            return "#{" + " ".join(f"#afield/box {edn_string(i)}" for i in ids) + "}"
        properties = [
            '"children" ' + refs(box["children"]),
            '"parents" ' + refs(box["parents"]),
            f'"name" {edn_string(box["name"])}',
            '"frame" #afield/rect [' + " ".join(repr(v) for v in box["frame"]) + "]",
        ]
        for prop, filename in box["files"].items():
            text = (folder / filename).read_text()
            properties.append(
                f'{edn_string(prop)} #afield/file-inline {{"path" {edn_string(filename)} "inline" {edn_string(text)}}}'
            )
        for key, value in box["extra"].items():
            properties.append(f"{edn_string(key)} {edn_string(value)}")
        properties += ['"preamble" ""', '"attic" ""', f'"autorun" {"true" if box.get("autorun", True) else "false"}', '"nested" #{}']
        if box["id"] == chat_box and (folder / chat).is_file():
            # The chat is megabytes of inline images; Field reads a #afield/file reference from the
            # sidecar on load, so metadata.edn need not carry a second copy of it.
            properties += ['"ai4_chat_running" false', f'"ai4_chat_history" #afield/file {edn_string(chat)}']
        written.append(f'{{"id" {edn_string(box["id"])} "properties" {{{" ".join(properties)}}}}}')
    children = " ".join(f'#afield/box {edn_string(b["id"])}' for b in boxes if "root" in b["parents"])
    written.append(
        '{"id" "root" "properties" {"children" #{' + children + '} "parents" #{#afield/box "metaroot"} '
        '"name" "root" "nested" #{} "fileManagerAccessHistory" []}}'
    )
    # No trailing newline: the bytes must be what Field's EDN codec writes (checkAgentDemos).
    return '{"version" 2 "boxes" [' + " ".join(written) + "] " + persistent


def settle(path: Path, text: str, what: str, check: bool, problems: list[str]) -> None:
    """Make [path] hold [text], or with [check] record in [problems] that it does not."""
    present = path.read_text() if path.is_file() else None
    if present == text:
        return
    if check:
        problems.append(f"{what} differs from what this script writes; rerun without --check")
    else:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        print(f"wrote {path.relative_to(ROOT)}")
