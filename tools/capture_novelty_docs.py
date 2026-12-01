#!/usr/bin/env python3
"""Capture the figures of public/docs/novelty.md from a real novelty server and a real Field box.

Starts a Field from this checkout through the backdoor, makes a box `Explorer` running `novelty(url, ...)`,
and for each figure runs a second box, `Drive`, whose code calls novelty's tools on Explorer's page over
HTTP (`/api/tool/<name>?page=field-<Explorer uid>`), exactly as AI4's tools do. Then it screenshots
Explorer. The last figure is a live AI4 turn (`agent-task`), so it needs an AI provider and
`--allow-remote-provider` when that provider is not local; `--skip-ai` leaves it out.

The server is whatever `--url` reaches; the published figures used the 2,496-image corpus on the GPU box,
through an SSH tunnel. Writes JPEGs to public/docs/assets/novelty/. The published set came from
`--allow-remote-provider --skip-ai`, then `--only ai --allow-remote-provider --width 1000 --height 560`,
with ai.jpg cropped just below the agent's answer (the chat panel continues with the backdoor's check line
and the empty input).
"""
from __future__ import annotations

import argparse
import json
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "public/docs/assets/novelty"
PCP_AXES = ["interest", "nov.dino_norm", "norm.edge", "norm.coverage", "raw.colorful", "raw.warmth", "raw.dark", "boring"]
TOP = [909, 1541, 938, 322, 689, 1468, 2204, 2357]

# (figure, [(tool, arguments), ...]) in order; each figure starts from the state the previous one left.
SHOTS = [
    ("grid", [("filter", {"clear": "all"}), ("axes_config", {"sort": "interest", "desc": True}),
              ("view", {"view": "grid", "side": "inspect", "rail": True}), ("select", {"focus": 909})]),
    ("map", [("view", {"view": "map", "side": "none", "frame": "all",
                       "map": {"method": "umap", "dim": 2, "img": True, "points": True, "contours": True}})]),
    ("map3d", [("view", {"view": "map", "map": {"dim": 3}, "frame": "all"})]),
    ("xy", [("select", {"ids": TOP, "label": "top 8 by interest"}),
            ("view", {"view": "xy", "frame": "all",
                      "xy": {"x": "norm.edge", "y": "raw.colorful", "z": "", "contours": True, "points": True, "img": True}})]),
    ("xyz", [("view", {"view": "xy", "xy": {"z": "raw.warmth"}, "frame": "all"})]),
    ("pcp", [("select", {"ids": []}), ("filter", {"brushes": [{"axis": "boring", "hi": 0.15}]}),
             ("view", {"view": "pcp", "pcp_axes": PCP_AXES})]),
    ("tree", [("filter", {"clear": "all"}), ("view", {"view": "tree", "tree": {"method": "ward", "k": 10}})]),
    ("target", [("target", {"clear": True, "name": "warm and busy",
                            "add_landmarks": [{"id": 909}, {"id": 322}, {"id": 1468}],
                            "ranges": {"boring": [None, 0.2]}, "add_text": [{"t": "glowing orange light"}],
                            "rank": True}),
                ("view", {"view": "grid", "side": "target", "rail": False})]),
]
AI_GOAL = ("Which part of this map is the most colourful? Select the ten most colourful images that are not boring, "
           "look at them, and tell me in two sentences what they have in common.")


def drive_code(url: str, name: str, steps: list) -> str:
    calls = ",\n    ".join(f'"{tool}" to """{json.dumps(args)}"""' for tool, args in steps)
    return f'''import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

// figure "{name}": novelty tool calls on the Explorer box's page, as AI4 makes them
val explorer = inside.boxes.values.first {{ it.name == "Explorer" }}
val http = HttpClient.newHttpClient()
fun tool(name: String, json: String): String =
    http.send(
        HttpRequest.newBuilder(URI("{url}/api/tool/$name?page=field-${{explorer.id}}"))
            .header("content-type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json)).build(),
        HttpResponse.BodyHandlers.ofString(),
    ).body()
for ((name, json) in listOf(
    {calls},
)) {{
    val reply = tool(name, json)
    check(!reply.contains("\\"is_error\\": true") && !reply.contains("\\"is_error\\":true")) {{ "$name: ${{reply.take(400)}}" }}
}}
println("figure {name} ready")
'''


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--url", default="http://127.0.0.1:8078", help="the novelty server")
    parser.add_argument("--skip-ai", action="store_true", help="leave out the live AI4 figure")
    parser.add_argument("--allow-remote-provider", action="store_true", help="let the AI4 figure use a remote provider")
    parser.add_argument("--only", nargs="*", default=[], help="figures to capture (default all); ai is the AI4 figure")
    parser.add_argument("--width", type=int, default=1280)
    parser.add_argument("--height", type=int, default=760)
    args = parser.parse_args(argv)
    url = args.url.rstrip("/")
    with tempfile.TemporaryDirectory(prefix="novelty-docs-") as scratch:
        tmp = Path(scratch)
        (tmp / "explorer.kt").write_text(
            f'novelty("{url}", view = "grid", side = "inspect", width = {args.width}, height = {args.height})\n')
        commands = ["new-box --name Explorer", "new-box --name Drive", f"run Explorer --file {tmp / 'explorer.kt'}",
                    "sleep 12"]
        shots = [shot for shot in SHOTS if not args.only or shot[0] in args.only]
        for name, steps in shots:
            (tmp / f"{name}.kt").write_text(drive_code(url, name, steps))
            commands += [f"run Drive --file {tmp / f'{name}.kt'}",
                         f"wait-output Drive --contains 'figure {name} ready' --timeout 180",
                         "sleep 3", f"screenshot-box Explorer {tmp / f'{name}.png'}"]
        if not args.skip_ai and (not args.only or "ai" in args.only):
            # A real panel turn in Explorer's AI chat, then that panel opened beside the box and the window captured.
            (tmp / "ai.kt").write_text(drive_code(url, "ai", [
                ("filter", {"clear": "all"}), ("select", {"ids": []}),
                ("view", {"view": "map", "side": "none", "rail": False, "frame": "all",
                          "map": {"method": "umap", "dim": 2, "img": True, "points": True, "contours": True}})]))
            (tmp / "open_chat.js").write_text(
                "const f = document.querySelector('iframe[title=novelty]');\n"
                "const uid = new URL(f.src).searchParams.get('page').replace(/^field-/, '');\n"
                "window.openAiChatForBox(uid, 'code');\n"
                "await new Promise(r => setTimeout(r, 1500));\n"
                "const box = [...document.querySelectorAll('.box')].find(b => b.uid === uid);\n"
                "const group = box.querySelector('.outputArea .disclosure-group');\n"
                f"window.disclosureInterface(group).setSize('ai-chat', {args.width}, 620);\n"
                "return uid;\n")
            remote = " --allow-remote-provider" if args.allow_remote_provider else ""
            commands += [f"run Drive --file {tmp / 'ai.kt'}", "wait-output Drive --contains 'figure ai ready' --timeout 120",
                         f"agent-task --chat-box Explorer{remote} --goal {json.dumps(AI_GOAL)} --check box-exists:Explorer",
                         "sleep 3", f"page-eval --body --file {tmp / 'open_chat.js'}", "sleep 3",
                         f"screenshot-box Explorer {tmp / 'ai.png'}"]
            shots.append(("ai", []))
        backdoor = ["uv", "run", "--project", str(ROOT), "--group", "backdoor", "python", str(ROOT / "tools/field_backdoor.py"),
                    "--json", "--with-playwright"]
        for command in commands:
            backdoor += ["--command", command]
        result = subprocess.run(backdoor, cwd=ROOT, capture_output=True, text=True)
        (tmp / "backdoor.json").write_text(result.stdout)
        if result.returncode != 0:
            sys.stderr.write(result.stdout[-4000:] + result.stderr[-4000:])
            raise SystemExit(f"backdoor failed ({result.returncode})")
        for line in result.stdout.split("\n}\n"):
            if '"agent-task' in line:
                print(line[-1500:])
        from PIL import Image
        OUT.mkdir(parents=True, exist_ok=True)
        for name, _ in shots:
            image = Image.open(tmp / f"{name}.png").convert("RGB")
            if image.width > 1800:
                image = image.resize((1800, round(image.height * 1800 / image.width)), Image.LANCZOS)
            image.save(OUT / f"{name}.jpg", quality=86, optimize=True)
            print(f"wrote {OUT / f'{name}.jpg'} {image.width}x{image.height}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
