#!/usr/bin/env python3
"""Record, act in, and publish Field's AI4 conversation demos ("talking a … into existence").

A conversation demo is a Field document with one study box — a function study, a StackSL program,
a RectSL scene — whose AI4 chat has the study's tools. This module is everything the demos share:

  record   send one real AI4 general-chat turn through the ``ai-assist`` RPC Field's chat panel uses,
           and keep what happened under the document's ``conversations/``: the prompt, the turn as
           Field rendered it (images moved to sidecars), the study before and after, the notices,
           and the turn's tool I/O log. No tool call is scripted in place of a model decision, and
           no key is read or recorded.
  act      do the person's half through the surfaces a person uses (StackSL and RectSL cards):
           ``adopt LABEL``, ``keep KNOB VALUE``, ``checkin`` click the study card in Field's
           server-owned browser; ``edit OLD NEW`` writes the program through the editor's sync path;
           ``cursor LINE`` selects the box and puts the editor's cursor on that line, where Inspect's
           ``personAt`` then reports it; ``run`` runs the study box again, as a person would.
           Each action is kept as ``conversations/<label>.human.json``.

and, for the per-demo packagers, the transcript page renderer, the deterministic zip, the listing
sync between ``<!-- MARKER:NAME -->`` markers, and the asset check.

The document is opened with ``keepRunning``, so its window and running boxes outlive each
invocation, and a study tool call names the study box as its focus, exactly as its chat does.

Use:
  uv run --project . --group backdoor python tools/conversation_demo.py record --study stacksl \\
      --document dev_docs/agents/demos/stacksl_conversation_ink --label 01-bloom \\
      --prompt-file dev_docs/agents/demos/stacksl_conversation_ink/prompts/01-bloom.txt --port 9788
  uv run --project . --group backdoor python tools/conversation_demo.py act --study stacksl \\
      --document dev_docs/agents/demos/stacksl_conversation_ink --label 02a-adopt --port 9788 adopt B

The Field on ``--port`` must already be running with the document's workspace (the demo needs it to
stay up between turns); start it with ``./field.sh <workspace>`` and ``PORT=<port>``. Add
``AFIELD_AI_KNOB_NAMES=1`` there too: a document opened through the backdoor does not otherwise ask the
fast model to name the card's sliders, and the names it stores (``studies/<box>/knob-names.json``) are
what the demo's card shows when the docs captures reopen it.
"""
from __future__ import annotations

import argparse
import asyncio
import base64
import hashlib
import io
import json
import re
import time
import zipfile
from dataclasses import dataclass
from html import escape
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def current_kotlin_listing(source: str) -> str:
    """Present saved Kotlin using today's list spelling without editing the recording.

    Only complete, non-spread calls supported by the box-idiom rewriter are adapted.
    Callers disclose this presentation change; transcript readers and downloads keep
    the saved source. This is not a new execution or capture of the example.
    """
    if __package__:
        from .check_box_idioms import list_literals
    else:
        from check_box_idioms import list_literals
    lines = []
    for line in source.splitlines(keepends=True):
        rewrite = list_literals(line, lines[-1] if lines else "")
        lines.append(rewrite[0] if rewrite and rewrite[1] else line)
    return "".join(lines)


@dataclass(frozen=True)
class Study:
    """What distinguishes one kind of study for recording: its box, property, tools and window."""

    box: str
    property: str
    inspect_tool: str
    edit_tool: str
    window_box: str | None = None
    card: str | None = None  # CSS selector of the study card, for person-side actions
    # A stack.auto slot study: the slot every Inspect names (a box with two slots has two studies),
    # and the box that owns the window, which a slot box does not open itself.
    slot: str | None = None
    renderer_box: str | None = None


STUDIES = {
    "function": Study("function_source", "code", "InspectFunctionStudy", "EditFunctionStudy"),
    "stacksl": Study("stacksl_source", "stackSL", "InspectStackSLStudy", "EditStackSLStudy", "stacksl_window", ".stacksl-study"),
    "rectsl": Study("rectsl_source", "rectSL", "InspectRectSLStudy", "EditRectSLStudy", "rectsl_window", ".rectsl-study"),
    # Kotlin that returns a solid; the window root opens its window when the document opens.
    "solidsl": Study("solid_source", "code", "InspectSolidStudy", "EditSolidStudy", "solidsl_window"),
    # StackSL inside a box's own shaders: two slots of one polytope box, one conversation each.
    "stackauto-explode": Study("polytope_source", "code", "InspectStackAutoSlot", "EditStackAutoSlot", "polytope_renderer",
                               ".stack-auto-card", slot="explode", renderer_box="polytope_renderer"),
    "stackauto-decay": Study("polytope_source", "code", "InspectStackAutoSlot", "EditStackAutoSlot", "polytope_renderer",
                             ".stack-auto-card", slot="face_decay", renderer_box="polytope_renderer"),
}

DATA_URL = re.compile(r"data:image/(png|jpeg);base64,([A-Za-z0-9+/=]+)")
# A picture in a chat file Field saved.
SAVED_PICTURE = re.compile(r"\]\(ai4img:([0-9a-f]{16}\.[a-z0-9.+-]+)\)")
# An image link in an externalized transcript.
IMAGE_REF = re.compile(r"\]\((images/[0-9a-f]{20}\.(?:png|jpg))\)")


def image_name(data: bytes, kind: str) -> str:
    """The sidecar name for an image: 20 hex characters of its SHA-256, and its own extension."""
    return hashlib.sha256(data).hexdigest()[:20] + (".jpg" if kind == "jpeg" else ".png")


def externalize_images(text: str, output: Path | None) -> str:
    """Replace each data-URL image with ``images/<hash>.<ext>``, writing the bytes there when [output] is given."""
    def store(match: re.Match) -> str:
        data = base64.b64decode(match.group(2))
        name = image_name(data, match.group(1))
        if output is not None:
            (output / "images").mkdir(exist_ok=True)
            (output / "images" / name).write_bytes(data)
        return "images/" + name
    return DATA_URL.sub(store, text)


def read_chat(path: Path) -> str:
    """A saved AI4 chat with its pictures inline, as Field holds it in memory. The file refers to them as
    ``ai4img:<name>``, with the bytes in ``ai4_blobs/`` beside it; a chat saved before 2026-12-30 has them inline."""
    def picture(match: re.Match) -> str:
        blob = path.parent / "ai4_blobs" / match.group(1)
        if not blob.is_file():
            return match.group(0)
        data = base64.b64encode(blob.read_bytes())
        # Field leaves a reference whose file is not the picture it is named for, and so does this.
        if hashlib.sha256(data).hexdigest()[:16] != blob.name[:16]:
            return match.group(0)
        return f"](data:image/{blob.name[17:]};base64,{data.decode()})"
    return SAVED_PICTURE.sub(picture, path.read_text())


def chat_images(chat: str) -> dict[str, bytes]:
    """Every image in a saved AI4 chat, named as [externalize_images] names them."""
    return {image_name(base64.b64decode(data), kind): base64.b64decode(data) for kind, data in DATA_URL.findall(chat)}


# ---- Recording -------------------------------------------------------------------------------------

def _backdoor():
    from field_python_env import ensure_repo_python

    ensure_repo_python()
    import field_backdoor as fb  # noqa: E402

    return fb


def chat_panel(events: list[dict]) -> dict:
    """The last AI4 chat transcript in EVENTS: a full `set-output`, then the `ai-chat-append` changes to its end.

    Their offsets count UTF-16 units, as Kotlin and the page do.
    """
    panel: dict = {}
    text = b""
    start = 0
    for event in events:
        payload = event.get("payload") or {}
        if event.get("name") == "set-output" and payload.get("channel") == "ai-chat":
            panel = payload
            text = str(payload.get("value", "")).encode("utf-16-le", "surrogatepass")
            start = (payload.get("live") or {}).get("prefixLength", 0)
        elif event.get("name") == "ai-chat-append" and panel and payload.get("uid") == panel.get("uid"):
            text = text[: 2 * (start + payload["keep"])] + payload["text"].encode("utf-16-le", "surrogatepass")
    return {**panel, "value": text.decode("utf-16-le", "replace")} if panel else panel


async def _open(fb, document: Path, port: int, study: Study, label: str, what: str):
    logger = fb.SessionLogger(fb.LOG_ROOT, [f"conversation_demo_{what}", label])
    client = fb.FieldBackdoor(port=port, workspace=str(document.parent), default_timeout=120, logger=logger, attach_existing=True)
    await client.ensure_server()
    await client.connect()
    await client.open_document(document.name, scratch=False, must_exist=True, keep_running=True, timeout=120)
    if study.window_box:
        # The window is the root's own: the study box opens it when it starts — with the document,
        # since it autoruns — and it stays up between invocations (keepRunning). A study box that is
        # not running (its window was closed, which stops it) is started again, reopening the window.
        status = await fb.dispatch_command(client, fb.parse_command("status"), "status")
        running = (status.get("data") or {}).get("runningBoxes", [])
        lines = []
        # A slot box draws under a renderer box, which must be up first.
        if study.renderer_box and study.renderer_box not in running:
            lines += [f"launch {study.renderer_box} --timeout 120", f"wait-native-renderer {study.renderer_box} --frames 3 --timeout 120"]
        lines += [] if study.box in running else [f"{'run' if study.slot else 'launch'} {study.box} --timeout 120"]
        for line in lines + [f"wait-native-renderer {study.window_box} --frames 5 --timeout 120"]:
            result = await fb.dispatch_command(client, fb.parse_command(line), line)
            if not result["ok"]:
                raise RuntimeError(line + " failed: " + json.dumps(result)[:2000])
    return client, logger


async def _inspect(client, study: Study) -> dict:
    last = None
    for _ in range(30):
        last = await client.ai_tool_call(name=study.inspect_tool, arguments={"slot": study.slot} if study.slot else {}, timeout=120, focus_box=study.box)
        if last.get("ok") and last.get("result"):
            return last["result"]
        await asyncio.sleep(1)
    raise RuntimeError(f"{study.inspect_tool} failed: " + json.dumps(last)[:1000])


DONE = ("Finished AI conversation", "Reply ready in the chat.")
FAILED = ("AI general failed", "AI work stopped before finishing", "Stopped. Details are in the chat.", "AI4 setup")


async def record_turn(study: Study, document: Path, label: str, prompt: str, port: int, timeout: float) -> dict:
    """Send one AI4 turn to [study]'s box in [document] and keep the evidence; see the module docs."""
    fb = _backdoor()
    output = document / "conversations"
    output.mkdir(exist_ok=True)
    target = output / label
    if target.with_suffix(".json").exists():
        raise ValueError("Choose a new label; saved conversations are never overwritten")
    client, logger = await _open(fb, document, port, study, label, "record")
    try:
        names = {x.get("name") for x in await client.ai_tools_list(timeout=30, focus_box=study.box)}
        if study.edit_tool not in names:
            raise RuntimeError(f"{study.edit_tool} is not offered for {study.box}; is it a {study.property} study box?")
        source = await client.get_property(uid=study.box, property_name=study.property, timeout=30)
        before = await _inspect(client, study)
        seq = client.event_seq
        start = time.monotonic()
        wall_start = time.time()
        await client.send_message("ai-assist", {"uid": study.box, "property": study.property,
            "prompt": source, "extraPrompt": prompt, "kind": "general", "startLine": 0, "images": []})
        print("AI4 turn started: " + label, flush=True)
        last_notice = ""
        status = "timed_out"
        notices: list[str] = []
        while time.monotonic() - start < timeout:
            await asyncio.sleep(2)
            events = client.events_since(seq)
            notices = [e.get("payload", {}).get("text", "") for e in events if e.get("name") == "notify"]
            if notices and notices[-1] != last_notice:
                last_notice = notices[-1]
                print(last_notice[:240], flush=True)
            # AI4's end-of-turn notices; the first of each pair is the older wording.
            if any(m in n for n in notices for m in DONE + FAILED):
                status = "completed" if any(m in n for n in notices for m in DONE) else "failed"
                break
        events = client.events_since(seq)
        panel = chat_panel(events)
        text = panel.get("message", panel.get("output", panel.get("value", "")))
        if not isinstance(text, str):
            text = json.dumps(text)
        text = externalize_images(text, output)
        after = await _inspect(client, study)
        record = {"label": label, "status": status, "transport": "Field ai-assist kind=general (AI4 UI path)",
                  "prompt": prompt, "elapsedSeconds": round(time.monotonic() - start, 3),
                  "before": before, "after": after, "panel": {**panel, "value": text}, "notices": notices}
        target.with_suffix(".json").write_text(json.dumps(record, indent=2))
        # AI4 writes one tool I/O log per turn; keep this turn's beside it, so the recorded tool calls
        # — every comparison the model cited as proof — can be replayed later.
        tool_logs = Path.home() / ".afield/logs/ai4_tool_io"
        fresh = [p for p in tool_logs.glob("*.jsonl") if p.stat().st_mtime >= wall_start] if tool_logs.is_dir() else []
        # The fast model's side calls (naming a card's knobs, naming the box) write logs of their own, without tools.
        fresh = [p for p in fresh if '"tool_call"' in p.read_text()]
        if len(fresh) == 1:
            (output / "tool-io").mkdir(exist_ok=True)
            (output / "tool-io" / (label + ".jsonl")).write_text(fresh[0].read_text())
        turn = text[text.rfind("<<you>>"):] if "<<you>>" in text else text
        target.with_suffix(".md").write_text("# " + label + "\n\n" + turn)
        print(json.dumps({"saved": str(target.with_suffix(".json")), "seconds": record["elapsedSeconds"],
                          "revisionAfter": after.get("revision"), "notices": notices[-2:]}), flush=True)
        if status != "completed":
            raise RuntimeError("AI4 turn " + status + "; partial evidence saved and the study left as it is")
        return record
    finally:
        await client.close()
        logger.close()


async def act(study: Study, document: Path, label: str, action: str, values: list[str], port: int, timeout: float) -> dict:
    """Do one person-side action in [study]'s card or editor; see the module docs."""
    fb = _backdoor()
    output = document / "conversations"
    output.mkdir(exist_ok=True)
    target = output / f"{label}.human.json"
    if target.exists():
        raise ValueError("Choose a new label; recorded actions are never overwritten")
    client, logger = await _open(fb, document, port, study, label, "act")

    async def page(script: str):
        result = await client.playwright_input(action="pageEval", script=script, script_mode="expression", timeout=120)
        if not result.get("ok"):
            raise RuntimeError(json.dumps(result)[:2000])
        return result.get("result")

    try:
        before = await _inspect(client, study)
        if action == "cursor":
            # The editor's cursor on a line, as a click there puts it: the box selected, then the
            # position set in the editor once it shows the box's text. Nothing is written.
            line = int(values[0])
            await client.open_playwright(timeout=120)
            select = f"click-box {study.box}"
            if not (await fb.dispatch_command(client, fb.parse_command(select), select))["ok"]:
                raise RuntimeError(select + " failed")
            placed = await page(f"""(async () => {{
                for (let i = 0; i < 300 && !(window.globalEditor && window.globalEditor.getModel()); i++) await new Promise(r => setTimeout(r, 100));
                const ed = window.globalEditor;
                for (let i = 0; i < 100 && ed.getModel().getLanguageId() !== {json.dumps("kotlin" if study.property == "code" else study.property.lower())}; i++) await new Promise(r => setTimeout(r, 100));
                for (let i = 0; i < 10; i++) {{
                  ed.focus(); ed.setPosition({{lineNumber: {line}, column: 1}});
                  await new Promise(r => setTimeout(r, 1000));
                  if (ed.getPosition().lineNumber === {line}) break;
                }}
                return {{line: ed.getPosition().lineNumber, text: ed.getModel().getLineContent({line})}}; }})()""")
            if placed["line"] != line:
                raise RuntimeError(f"the editor's cursor did not stay on line {line}: {placed}")
            detail = {"surface": "the editor, in Field's browser", "line": line, "text": placed["text"]}
        elif action == "run":
            # The box run again, as a person runs it: its Kotlin re-executes, which is what a change to
            # its mesh or to what its shaders are given needs. The run's own verdict must be ok.
            line = f"run {study.box} --timeout 180"
            result = await fb.dispatch_command(client, fb.parse_command(line), line)
            if not result["ok"]:
                raise RuntimeError(line + ": " + json.dumps(result.get("data"))[:2000])
            detail = {"surface": "Field's run command on the box (through the backdoor)", "ran": study.box}
        elif action == "edit":
            old, new = values
            source = await client.get_property(uid=study.box, property_name=study.property, timeout=30)
            if source.count(old) != 1:
                raise ValueError(f"'{old}' must occur exactly once in the program")
            await client.set_string(study.box, study.property, source.replace(old, new))
            detail = {"replaced": old, "with": new, "surface": f"program box {study.property} property (the editor's sync path)"}
        else:
            if not study.card:
                raise ValueError(f"a {study.box} study has no card to act in")
            await client.open_playwright(timeout=120)
            card = json.dumps(study.card)
            await page(f"""(async () => {{ for (let i = 0; i < 300; i++) {{ if (document.querySelector({card})) return true;
                await new Promise(r => setTimeout(r, 100)); }} throw new Error('study card did not appear'); }})()""")
            if action == "adopt":
                chosen = json.dumps(values[0])
                script = f"""(() => {{ const c = document.querySelector({card});
                    const b = [...c.querySelectorAll('button[data-act=adopt]')].find(x => x.dataset.label === {chosen});
                    if (!b) throw new Error('no held variant ' + {chosen}); b.click(); return true; }})()"""
            elif action == "keep":
                knob, value = values
                script = f"""(() => {{ const c = document.querySelector({card});
                    const s = c.querySelector('.field-slider[data-knob="{int(knob)}"]');
                    if (!s) throw new Error('no knob {int(knob)}');
                    // Field's slider, moved as a drag moves it: sliders.js updates it and announces the value.
                    window.updateFieldSlider(s, {float(value)});
                    c.querySelector('button[data-act=keep]').click(); return s.dataset.value; }})()"""
            elif action == "checkin":
                script = f"""(() => {{ const b = document.querySelector({card} + ' button[data-act=checkin]');
                    if (!b) throw new Error('the editor holds no unchecked edit'); b.click(); return true; }})()"""
            else:
                raise ValueError(action)
            detail = {"surface": "study card in Field's browser", "clicked": await page(script), "values": values}
        after = before
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            await asyncio.sleep(1)
            after = await _inspect(client, study)
            if after.get("revision") != before.get("revision") or action in ("edit", "cursor", "run"):
                break
        record = {"label": label, "action": action, **detail,
                  "revisionBefore": before.get("revision"), "revisionAfter": after.get("revision"),
                  "dirtyAfter": (after.get("facts") or {}).get("dirty"), "before": before, "after": after}
        print(json.dumps({k: record[k] for k in ("label", "action", "revisionBefore", "revisionAfter", "dirtyAfter")}), flush=True)
        # An action that did not take is not kept, so its label can be used again.
        if action == "cursor" and ((after.get("facts") or {}).get("personAt") or {}).get("line") != int(values[0]):
            raise RuntimeError(f"Inspect does not report the person at line {values[0]}: {(after.get('facts') or {}).get('personAt')}")
        if action not in ("edit", "cursor", "run") and after.get("revision") == before.get("revision"):
            raise RuntimeError("The card action did not produce a revision; see the card's status line")
        target.write_text(json.dumps(record, indent=2))
        return record
    finally:
        await client.close()
        logger.close()


# ---- Publishing -------------------------------------------------------------------------------------

CSS = """@import url("../../stylesheets/fonts.css");
:root{color-scheme:dark;font:16px/1.65 "Iosevka Web",Iosevka,monospace;background:#080808;color:#ddd}
*{box-sizing:border-box}body{margin:0;overflow-wrap:anywhere}main{max-width:1040px;margin:auto;padding:32px 28px 80px}
a{color:inherit;text-underline-offset:4px}a:hover{color:#fff}a:focus-visible,summary:focus-visible{outline:1px solid #ddd;outline-offset:5px}
.top{display:flex;justify-content:space-between;gap:20px;color:#aaa;font-size:.85rem}
header{padding:44px 0 28px;border-bottom:1px solid #333}.eyebrow,.role{color:#999;font-size:.8rem;letter-spacing:.07em;text-transform:uppercase}
h1{font:400 clamp(1.7rem,4vw,2.5rem)/1.2 "Iosevka Web",Iosevka,monospace;color:#f2f2f2;margin:12px 0 18px}
header p{color:#aaa;max-width:76ch}.chapters{display:flex;flex-wrap:wrap;gap:8px;margin-top:24px}
.chapters a{padding:4px 12px;border:1px solid #333;text-decoration:none}.chapters a[aria-current]{background:#ddd;color:#080808;border-color:#ddd}
.turn{margin:32px 0}.turn.you{padding:20px 24px;background:#191919;border-left:2px solid #aaa}.role{margin-bottom:14px}
.turn.person{padding:16px 24px;border:1px dashed #555;color:#bbb}.turn.person ul{margin:0;padding-left:20px}
p{margin:12px 0}strong{color:#eee}pre,code{font:inherit}code{font-size:.9em;background:#222;padding:1px 4px;overflow-wrap:anywhere}
pre{overflow:auto;padding:18px;background:#151515;border:1px solid #333}pre code{background:none;padding:0;white-space:pre-wrap}
img{display:block;max-width:100%;height:auto;margin:18px auto;border:1px solid #333}a:has(img){display:block}
figure{margin:28px 0}figcaption{color:#999;font-size:.85rem;text-align:center}
figure.window img{max-width:min(100%,560px)}
table{border-collapse:collapse;display:block;overflow:auto}td,th{padding:8px 12px;border:1px solid #333;text-align:left}
.tool-run{margin:24px 0;border:1px solid #333;background:#111}.tool-run>summary{padding:12px 18px;color:#aaa}
summary{cursor:pointer}.tool-run ol{padding:0 20px 8px 44px}.tool-run li{padding:8px 0;color:#aaa}.tool-run li summary{color:#ccc}
.tool-run .body{font-size:.85rem;overflow-wrap:anywhere}.tool-run .body p{white-space:pre-wrap}
footer{margin-top:48px;padding-top:24px;border-top:1px solid #333;display:flex;justify-content:space-between;gap:24px;font-size:.9rem}
@media(max-width:600px){main{padding:20px 16px 48px}.turn.you,.turn.person{padding:14px}.top{flex-wrap:wrap}header{padding-top:28px}}
"""


def prose(text: str) -> str:
    """Transcript Markdown as HTML: the text stays text (escaped before Markdown), code spans are not
    escaped twice, and each image links to its full-size file."""
    import markdown

    rendered = markdown.markdown(escape(text, quote=False), extensions=["fenced_code", "tables", "sane_lists"])
    rendered = re.sub(r"<code>(.*?)</code>",
                      lambda m: "<code>" + re.sub(r"&amp;(lt|gt|amp|quot);", r"&\1;", m[1]) + "</code>", rendered, flags=re.DOTALL)
    return re.sub(r'(<img [^>]*src="(images/[^"]+)"[^>]*>)', r'<a href="\2" title="Open full size">\1</a>', rendered)


def section(role: str, label: str, html: str) -> str:
    return f'<section class="turn {role}" aria-label="{escape(label)}"><div class="role">{escape(label)}</div>{html}</section>'


def render_turn(body: str, default_label: str = "AI4") -> str:
    """One recorded turn (``<<you>>``, ``<<progress>>``, ``<<ai>>`` blocks) as HTML sections: the
    request, the tool activity folded away, each tool image as a figure, and the replies."""
    parts = re.split(r"^<<(you|ai|progress)>>\s*\n", body, flags=re.MULTILINE)
    sections: list[str] = [prose(parts[0])] if parts[0].strip() else []
    traces: list[str] = []

    def flush():
        if traces:
            sections.append(f'<details class="tool-run"><summary>Tool activity · {len(traces)} steps</summary><ol>{"".join(traces)}</ol></details>')
            traces.clear()

    for role, text in zip(parts[1::2], parts[2::2]):
        text = text.strip()
        label = default_label
        model = re.match(r"<<model:(\{.*?\})>>\n?", text)
        if model:
            identity = json.loads(model[1])
            label = f"AI4 · {identity.get('responseModel') or identity.get('requestedModel')} / {identity.get('provider')}"
            text = text[model.end():].strip()
        if role == "progress":
            title, _, detail = text.partition("\n")
            try:
                detail_html = "<pre><code>" + escape(json.dumps(json.loads(detail), indent=2)) + "</code></pre>"
            except (ValueError, TypeError):
                detail_html = prose(detail)
            traces.append(f'<li><details><summary>{escape(title)}</summary><div class="body">{detail_html}</div></details></li>')
            continue
        flush()
        image = re.fullmatch(r"_(.+?)_\s*\n\n!\[tool image\]\((images/[^)]+)\)", text, flags=re.DOTALL)
        if image:
            caption, path = image[1], image[2]
            window = caption.startswith(("Vulkan render window", "Field 4 render window"))
            shown = "The live window, captured for the model" if window else caption
            sections.append(f'<figure class="{"window" if window else "evidence"}"><a href="{path}" title="Open full size">'
                            f'<img src="{path}" alt="{escape(shown)}" loading="lazy"></a><figcaption>{escape(shown)}</figcaption></figure>')
        else:
            sections.append(section(role, "You" if role == "you" else label, prose(text)))
    flush()
    return "".join(sections)


def transcript_page(*, title: str, eyebrow: str, titles: dict[str, str], current: str, sections: str,
                    back_href: str, back_label: str, css_href: str = "conversation.css",
                    intro: str = "The recorded exchange: the request, the tool activity, every image the tools returned to the model, and its reply. Expand tool activity to read the steps; open an image to see it full size.") -> bytes:
    """A standalone page for one turn of a series, with chapter links, a raw-transcript link and prev/next."""
    names = list(titles)
    position = names.index(current)
    chapters = "".join(
        f'<a href="{key}.html" title="{escape(t)}" aria-label="{i + 1}: {escape(t)}"' + (' aria-current="page"' if key == current else "") + f">{i + 1:02}</a>"
        for i, (key, t) in enumerate(titles.items()))
    previous = f'<a rel="prev" href="{names[position - 1]}.html">← {escape(titles[names[position - 1]])}</a>' if position else "<span></span>"
    following = (f'<a rel="next" href="{names[position + 1]}.html">{escape(titles[names[position + 1]])} →</a>'
                 if position + 1 < len(names) else f'<a href="{back_href}">Back to the walkthrough →</a>')
    return f"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>{escape(title)} · Field AI4</title><link rel="stylesheet" href="{css_href}"></head>
<body><main><nav class="top" aria-label="Document"><a href="{back_href}">← {escape(back_label)}</a><a href="{current}.txt">Raw transcript</a></nav>
<header><div class="eyebrow">{escape(eyebrow)}</div><h1>{escape(titles[current])}</h1>
<p>{escape(intro)}</p>
<nav class="chapters" aria-label="Recorded turns">{chapters}</nav></header>
{sections}<footer>{previous}{following}</footer></main></body></html>
""".encode()


def deterministic_zip(prefix: str, files: dict[str, bytes], date=(2026, 9, 26, 0, 0, 0)) -> bytes:
    """A zip whose bytes depend only on [files]: fixed dates and modes, sorted entries under [prefix]/."""
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for relative in sorted(files):
            entry = zipfile.ZipInfo(f"{prefix}/{relative}", date_time=date)
            entry.compress_type = zipfile.ZIP_DEFLATED
            entry.external_attr = 0o100644 << 16
            z.writestr(entry, files[relative])
    return buffer.getvalue()


def sync_blocks(page: Path, marker: str, blocks: dict[str, str], check: bool) -> None:
    """Replace the text between ``<!-- MARKER:NAME -->`` and ``<!-- /MARKER:NAME -->`` with each block."""
    original = text = page.read_text()
    for name, source in blocks.items():
        opening, closing = f"<!-- {marker}:{name} -->", f"<!-- /{marker}:{name} -->"
        text, count = re.subn(re.escape(opening) + r".*?" + re.escape(closing),
                              lambda _: opening + "\n" + source + "\n" + closing, text, flags=re.DOTALL)
        assert count == 1, f"Expected one {name} block on {page.name}"
    if text != original:
        if check:
            raise SystemExit(f"{page.relative_to(ROOT)} listings differ from their saved sources; rerun its packager")
        page.write_text(text)


def settle_assets(output: Path, expected: dict[str, bytes], check: bool, label: str,
                  captured: tuple[str, ...] = (), capture_script: str = "", gitignore: str | None = None) -> None:
    """Write [expected] under [output] and delete anything else, or with [check] refuse any
    difference. [captured] files are screenshots another script makes: required, never compared."""
    written = {p.relative_to(output).as_posix() for p in output.rglob("*")
               if p.is_file() and p.name not in {".gitignore", ".DS_Store"}} if output.is_dir() else set()
    if check:
        stale = sorted(n for n, data in expected.items() if not (output / n).is_file() or (output / n).read_bytes() != data)
        stale += [f"{n} (run {capture_script})" for n in captured if not (output / n).is_file()]
        extra = sorted(written - set(expected) - set(captured))
        if stale or extra:
            raise SystemExit(f"Stale {label} assets: " + ", ".join(stale + [f"{n} (not produced)" for n in extra]))
        print(f"{label}: {len(expected)} assets match their recorded sources.")
        return
    for name, data in expected.items():
        (output / name).parent.mkdir(parents=True, exist_ok=True)
        (output / name).write_bytes(data)
    for name in written - set(expected) - set(captured):
        (output / name).unlink()
    if gitignore is not None:
        (output / ".gitignore").write_text(gitignore)
    print(f"Packaged {len(expected)} {label} assets.")


# ---- Shared by the per-demo packagers --------------------------------------------------------------

def recorded_turn(folder: Path, turn: str, chat_file: str, where: str) -> str:
    """The recorded turn as Field rendered it, checked against the chat Field saved. [where] names
    the turn in a failed check."""
    text = (folder / "conversations" / (turn + ".md")).read_text()
    assert text.startswith(f"# {turn}\n\n<<you>>\n"), f"{where}: not a recorded turn"
    body = text.split("\n\n", 1)[1]
    record = json.loads((folder / "conversations" / (turn + ".json")).read_text())
    assert record["status"] == "completed", f"{where}: the recorded turn did not complete"
    prompt = body.split("<<you>>", 1)[1].split("<<", 1)[0].strip()
    assert prompt == record["prompt"].strip(), f"{where}: transcript prompt differs from the record"
    assert body.strip() in externalize_images(read_chat(folder / chat_file), None), \
        f"{where}: transcript is not in the chat history Field saved"
    return text


def numbered_actions(folder: Path, turns: list[str], name: str) -> dict[str, list[dict]]:
    """Attach each person-side action to the turn whose two-digit number its label starts with:
    03a-adopt follows 03-moods."""
    placed: dict[str, list[dict]] = {t: [] for t in turns}
    for path in sorted((folder / "conversations").glob("*.human.json")):
        action = json.loads(path.read_text())
        owner = [t for t in turns if t[:2] == action["label"][:2]]
        assert owner, f"{name}: {action['label']} follows no recorded turn"
        placed[owner[0]].append(action)
    return placed


def person_block(actions: list[dict], heading: str, describe) -> str:
    """What the person did between turns, one list item per action as [describe] words it."""
    if not actions:
        return ""
    items = "".join("<li>" + re.sub(r"^<p>|</p>$", "", prose(describe(a)).strip()) + "</li>" for a in actions)
    return section("person", heading, f"<ul>{items}</ul>")


def turn_sections(turns: list[str], turn: str, text: str, placed: dict[str, list[dict]], describe,
                  after_last: bool = True) -> str:
    """The body of one turn's page: the person's actions before it, the recorded turn [text] without
    its heading and, on the last turn with [after_last], the person's actions after it."""
    position = turns.index(turn)
    sections = ""
    if position:
        sections += person_block(placed[turns[position - 1]], "The person, in Field, before this turn", describe)
    sections += render_turn(text.split("\n\n", 1)[1])
    if after_last and position + 1 == len(turns):
        sections += person_block(placed[turn], "The person, in Field, after this turn", describe)
    return sections


def turn_assets(prefix: str, turn: str, text: str, page: bytes, images: dict[str, bytes], where: str) -> dict[str, bytes]:
    """One turn's published files: its raw transcript, its page and the images the transcript names."""
    result = {f"{prefix}/{turn}.txt": text.encode(), f"{prefix}/{turn}.html": page}
    for path in IMAGE_REF.findall(text):
        image = path.removeprefix("images/")
        assert image in images, f"{where}: {image} is not in the saved chat"
        result[f"{prefix}/{path}"] = images[image]
    return result


def saved_revision(directory: Path, prefix: str, suffix: str, what: str) -> str:
    """The text of the one saved study revision named ``<prefix>-*<suffix>`` in [directory]."""
    matches = sorted(directory.glob(prefix + "-*" + suffix))
    assert len(matches) == 1, f"{what}: expected one revision {prefix}, found {len(matches)}"
    return matches[0].read_text()


def excerpt(source: str, start: str, end: str) -> str:
    """[source] from [start] through the next [end], both included."""
    begin = source.index(start)
    return source[begin:source.index(end, begin) + len(end)].rstrip()


def diffstatic_fence(lang: str, source: str) -> str:
    """A static listing of [source], exactly as given."""
    return f"```diffstatic {{data-lang={lang}}}\n" + source + "\n```"


def diff_fence(lang: str, before: str, after: str) -> str:
    """A before/after listing, both sides exactly as given."""
    return f"```diff {{data-lang={lang}}}\n:::before\n" + before + "\n:::after\n" + after + "\n```"


def folded_example(title: str, fenced: str) -> str:
    """A collapsed ``??? example`` holding the listing [fenced]."""
    body = "\n".join(("    " + line) if line else "" for line in fenced.splitlines())
    return f'??? example "{title}"\n\n{body}'


def packager_main(description: str, page: Path, marker: str, source_blocks, output: Path, assets, label: str,
                  captured: tuple[str, ...], capture_script: str, starter: str) -> None:
    """A packager's command line: sync the page's listings and settle its assets, or ``--check`` both.
    [starter] names the one zip the output folder's ``.gitignore`` lets through."""
    parser = argparse.ArgumentParser(description=description, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--check", action="store_true", help="Verify without writing")
    args = parser.parse_args()
    sync_blocks(page, marker, source_blocks(), args.check)
    settle_assets(output, assets(), args.check, label, captured, capture_script, gitignore=f"!{starter}.zip\n")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    for name in ("record", "act"):
        sub = commands.add_parser(name)
        sub.add_argument("--study", choices=sorted(STUDIES), required=True)
        sub.add_argument("--document", required=True, help="Path to the document folder")
        sub.add_argument("--label", required=True)
        sub.add_argument("--port", type=int, default=9788)
        sub.add_argument("--timeout", type=float, default=900 if name == "record" else 120)
        if name == "record":
            sub.add_argument("--prompt-file", required=True)
        else:
            sub.add_argument("action", choices=["adopt", "keep", "edit", "checkin", "cursor", "run"])
            sub.add_argument("values", nargs="*")
    args = parser.parse_args()
    study = STUDIES[args.study]
    document = Path(args.document).resolve()
    if args.command == "record":
        asyncio.run(record_turn(study, document, args.label, Path(args.prompt_file).read_text(), args.port, args.timeout))
    else:
        asyncio.run(act(study, document, args.label, args.action, args.values, args.port, args.timeout))


if __name__ == "__main__":
    main()
