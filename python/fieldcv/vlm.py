"""Name a film still's shot size and angle by asking a vision model to look at it.

The rules in :mod:`fieldcv.shots` (and ``FilmShots.kt``) read the size from body landmarks and
stop where detection stops: a man behind a car window, a figure a few pixels tall, legs behind a
railing. A model that reads images can name those frames the way a person would. This module sends
one frame per shot with the definitions the rules use, and reads back JSON:

    import fieldcv as cv4
    from fieldcv import vlm
    path = cv4.sample_path("charade")
    for name in vlm.name_shots(path, registration="or_6.1_sol"):
        print(name.size, name.angle, name.subject, name.reason)

Which model answers is a registration in Field's LLM registry (``~/.afield/llms.json``,
``tools/llms.py``): by default whatever the ``ai4.film-shots`` use resolves to, or a registration
named outright. API registrations (``openai``, ``openrouter``, ``local``) get an OpenAI-style chat
request with the image inline; a ``claude`` CLI registration gets the image as a file it reads.
"""

from __future__ import annotations

import base64
import json
import os
import re
import subprocess
import sys
import tempfile
import time
import urllib.request
from dataclasses import asdict, dataclass, field
from pathlib import Path

USE = "ai4.film-shots"
SIZES = ("EW", "W", "F", "MW", "M", "MCU", "CU", "ECU", "-")
ANGLES = ("BirdsEye", "High", "EyeLevel", "Low", "WormsEye", "Dutch", "-")

PROMPT = """You are naming the shot in one still from a film, the way a script supervisor would.

Pick the subject: the person the shot is framed on (usually the largest, sharpest, most central
figure; in an over-the-shoulder shot, the person facing the camera, not the back in the
foreground). Then name the size by where the frame cuts that person's body:

- EW  extreme wide: the person is a small part of a large view, under a fifth of the frame's height
- W   wide: the whole body with plenty of place around it, under 45% of the frame's height
- F   full: the whole body, head to feet, filling most of the frame's height
- MW  medium wide: the bottom edge cuts across the legs, at the knees or thighs
- M   medium: the frame cuts at the waist
- MCU medium close-up: the frame cuts across the chest
- CU  close-up: the head and the top of the shoulders
- ECU extreme close-up: part of the face; the frame cuts above the chin
- "-" no person in the frame

Judge where the body would be cut if nothing hid it: legs hidden behind a desk or a gravestone are
occluded, not cut by the frame; a body bent over or sitting is judged by which parts are in frame.

Name the angle by where the camera is relative to the subject's eyes:
BirdsEye (straight down, 60 degrees or more above), High (above the eyes, looking down),
EyeLevel (within about 10 degrees of the eyes' height), Low (below the eyes, looking up),
WormsEye (from the ground, straight up), Dutch (horizon clearly tilted). "-" when there is no person.

Answer with one JSON object and nothing else:
{"size": "<one of EW W F MW M MCU CU ECU ->", "angle": "<one of BirdsEye High EyeLevel Low WormsEye Dutch ->",
 "subject": "<who you judged, a few words>", "reason": "<one line: where the frame cuts them>"}"""


@dataclass
class VlmShotName:
    """One model's answer for one frame, with what it cost."""
    size: str
    angle: str
    subject: str = ""
    reason: str = ""
    registration: str = ""
    model: str = ""
    seconds: float = 0.0
    input_tokens: int = 0
    output_tokens: int = 0
    cost_usd: float | None = None
    error: str = ""
    raw: str = field(default="", repr=False)

    def as_json(self) -> dict:
        return asdict(self)


def parse_answer(text: str) -> dict:
    """The JSON object in a model's reply, with size and angle normalised to :data:`SIZES` /
    :data:`ANGLES`. Accepts a fenced block or prose around it; raises ``ValueError`` without one."""
    match = re.search(r"\{.*\}", text or "", re.S)
    if not match:
        raise ValueError(f"no JSON object in {text[:200]!r}")
    got = json.loads(match.group(0))
    size = str(got.get("size", "")).strip().upper().replace(" ", "")
    size = {"NONE": "-", "": "-", "EWS": "EW", "WS": "W", "FS": "F", "MS": "M", "XCU": "ECU"}.get(size, size)
    angle = str(got.get("angle", "")).strip()
    angle = next((a for a in ANGLES if a.lower() == angle.lower().replace(" ", "").replace("-", "").replace("'", "")),
                 {"eye": "EyeLevel", "none": "-", "": "-", "birdseyeview": "BirdsEye"}.get(angle.lower().replace(" ", ""), angle))
    if size not in SIZES:
        raise ValueError(f"size {size!r} is not one of {SIZES}")
    if size == "-":
        angle = "-"
    return {"size": size, "angle": angle, "subject": str(got.get("subject", "")), "reason": str(got.get("reason", ""))}


def _llms():
    """tools/llms.py, from the checkout this package ships in."""
    tools = Path(__file__).resolve().parents[2] / "tools"
    if str(tools) not in sys.path:
        sys.path.insert(0, str(tools))
    import llms
    return llms


def registration_for(registration: str | None = None) -> tuple[str, dict]:
    """(name, registration): *registration* by name, or what :data:`USE` resolves to."""
    llms = _llms()
    if registration:
        regs = llms.load()["registrations"]
        if registration not in regs:
            raise KeyError(f"{registration!r} is not registered in {llms.registry_path()}")
        return registration, dict(regs[registration])
    got = llms.resolve(USE)
    return got.name, dict(got.registration)


def _png(image) -> bytes:
    if isinstance(image, (str, Path)):
        return Path(image).read_bytes()
    import cv2
    ok, buf = cv2.imencode(".png", image)
    if not ok:
        raise ValueError("could not encode the frame")
    return buf.tobytes()


def _ask_api(name: str, reg: dict, png: bytes, timeout: float) -> VlmShotName:
    llms = _llms()
    key = llms.read_key(reg)
    url = llms.base_url(reg) + "/chat/completions"
    body = {"model": reg.get("model", ""),
            "messages": [{"role": "user", "content": [
                {"type": "text", "text": PROMPT},
                {"type": "image_url", "image_url": {"url": "data:image/png;base64," + base64.b64encode(png).decode()}}]}]}
    if reg.get("effort") and reg.get("provider") in ("openai", "openrouter"):
        body["reasoning_effort"] = reg["effort"]
    if reg.get("provider") == "openrouter":
        body["usage"] = {"include": True}
    headers = {"Content-Type": "application/json", **({"Authorization": f"Bearer {key[0]}"} if key and key[0] else {})}
    start = time.monotonic()
    request = urllib.request.Request(url, json.dumps(body).encode(), headers)
    with urllib.request.urlopen(request, timeout=timeout) as response:
        reply = json.loads(response.read())
    usage = reply.get("usage") or {}
    text = reply["choices"][0]["message"].get("content") or ""
    return VlmShotName("", "", registration=name, model=reply.get("model", reg.get("model", "")),
                       seconds=time.monotonic() - start, input_tokens=int(usage.get("prompt_tokens", 0)),
                       output_tokens=int(usage.get("completion_tokens", 0)),
                       cost_usd=usage.get("cost"), raw=text)


def _ask_cli(name: str, reg: dict, png: bytes, timeout: float) -> VlmShotName:
    llms = _llms()
    argv = llms.headless_argv(reg)
    if argv is None:
        raise RuntimeError(f"{reg.get('cli')} is not installed")
    if reg.get("cli") == "claude":                       # JSON output carries the run's cost
        argv = [("json" if a == "text" and argv[i - 1] == "--output-format" else a) for i, a in enumerate(argv)]
        argv += ["--allowedTools", "Read"]
    with tempfile.TemporaryDirectory() as folder:
        image = Path(folder) / "frame.png"
        image.write_bytes(png)
        prompt = f"Read the image file {image} (a film still), then answer.\n\n{PROMPT}"
        start = time.monotonic()
        done = subprocess.run(argv, input=prompt, capture_output=True, text=True, timeout=timeout, cwd=folder)
    if done.returncode != 0:
        raise RuntimeError(done.stderr.strip()[-400:] or f"exit {done.returncode}")
    text, cost, tokens = done.stdout, None, (0, 0)
    if reg.get("cli") == "claude":
        with_meta = json.loads(done.stdout)
        text, cost = with_meta.get("result", ""), with_meta.get("total_cost_usd")
        u = with_meta.get("usage") or {}
        tokens = (int(u.get("input_tokens", 0)) + int(u.get("cache_read_input_tokens", 0))
                  + int(u.get("cache_creation_input_tokens", 0)), int(u.get("output_tokens", 0)))
    return VlmShotName("", "", registration=name, model=reg.get("model", "") or reg.get("cli", ""),
                       seconds=time.monotonic() - start, input_tokens=tokens[0], output_tokens=tokens[1],
                       cost_usd=cost, raw=text)


def name_frame(image, registration: str | None = None, timeout: float = 180.0, ask=None) -> VlmShotName:
    """Ask a vision model for one frame's shot size and angle. *image* is a BGR array or an image
    file. A failure comes back as a name with ``size="?"`` and the ``error``, not an exception, so a
    batch keeps going. *ask* replaces the transport (tests pass a fixture)."""
    name, reg = registration_for(registration)
    png = _png(image)
    transport = ask or (_ask_cli if "cli" in reg else _ask_api)
    try:
        got = transport(name, reg, png, timeout)
    except Exception as e:  # noqa: BLE001 - a batch reports the failure per frame
        return VlmShotName("?", "?", registration=name, model=reg.get("model", ""), error=f"{type(e).__name__}: {e}")
    try:
        got.__dict__.update(parse_answer(got.raw))
    except (ValueError, json.JSONDecodeError) as e:
        got.size, got.angle, got.error = "?", "?", str(e)
    return got


def shot_frame(path: str, shot) -> int:
    """The frame a shot is named by: its middle frame (the one the sample labels were given on)."""
    return (shot.start + shot.end) // 2


def name_shots(path: str, shots=None, registration: str | None = None, cache: str | None = None,
               **kwargs) -> list[VlmShotName]:
    """Name every shot of the film at *path* (``fieldcv.find_shots`` by default) from its middle
    frame. With *cache*, a JSON file of answers by frame, a frame already answered by the same
    registration is not asked again."""
    from .shots import find_shots, read_frame
    shots = find_shots(path) if shots is None else shots
    name, _ = registration_for(registration)
    store = json.loads(Path(cache).read_text()) if cache and os.path.exists(cache) else {}
    out = []
    for shot in shots:
        index = shot_frame(path, shot)
        key = f"{name}:{Path(path).name}:{index}"
        if key in store and store[key].get("size") != "?":
            out.append(VlmShotName(**store[key]))
            continue
        got = name_frame(read_frame(path, index), name, **kwargs)
        out.append(got)
        if cache:
            store[key] = got.as_json()
            Path(cache).write_text(json.dumps(store, indent=1))
    return out
