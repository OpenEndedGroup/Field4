#!/usr/bin/env python3
"""Do messages sent together on Field's /ws socket take effect in the order they were sent?

    uv run --project . --group backdoor python tools/ws_order_race.py --port 9970 [--trials 100] [--only strokes]

Attaches to a running Field, opens a scratch document and, for each scenario, sends a few messages
back to back `--trials` times and reads the document to see which one won. Every scenario is
something the page really sends together. The table gives the wrong outcomes; exit status 1 means
there was at least one. `--latency` instead times the round trip of a slider move, alone and
with edits in flight. How Field orders messages: dev_docs/agents/WS_MESSAGE_ORDER.md.
"""
from __future__ import annotations

import argparse
import asyncio
import json
import re
import statistics
import sys
import time
import uuid
from pathlib import Path
from typing import Any, Awaitable, Callable

from field_python_env import ensure_repo_python

if __name__ == "__main__":
    ensure_repo_python()

import websockets  # noqa: E402
from field_backdoor import BackdoorError, FieldBackdoor, SessionLogger, grade_execution  # noqa: E402

REPO_ROOT = Path(__file__).resolve().parent.parent
TIMEOUT = 60.0

Message = tuple[str, Any]


def rect(x: float, y: float = 0.0, w: float = 120.0, h: float = 80.0) -> dict[str, float]:
    return {"x": x, "y": y, "w": w, "h": h}


def set_string(uid: str, prop: str, value: str) -> Message:
    return "set-string", {"uid": uid, "property": prop, "value": value}


def set_frame(uid: str, value: dict[str, float]) -> Message:
    return "set-rect", {"uid": uid, "property": "frame", "value": value}


def action(name: str, *uids: str) -> Message:
    return "perform-action", {"uid_currentSelection": list(uids), "uid_action": name}


class Race:
    def __init__(self, client: FieldBackdoor) -> None:
        self.client = client

    async def burst(self, *messages: Message) -> None:
        """Send every message without waiting for anything, as one page event handler does."""
        assert self.client.websocket is not None
        frames = [json.dumps({"name": n, "uid": uuid.uuid4().hex, "payload": p}) for n, p in messages]
        async with self.client._send_lock:
            for frame in frames:
                await self.client.websocket.send(frame)

    async def settled(self, delay: float = 0.03) -> dict[str, dict[str, Any]]:
        """The document's boxes once everything sent has had time to apply."""
        await asyncio.sleep(delay)
        snapshot = await self.client.refresh_snapshot(TIMEOUT)
        return {box["uid"]: box for box in snapshot["boxes"]}

    async def property(self, uid: str, name: str) -> str | None:
        event = await self.client.call_for_single_reply("agent-get-property", {"uid": uid, "property": name}, timeout=TIMEOUT)
        return event["payload"].get("value")

    async def box(self, name: str) -> str:
        created = await self.client.create_box(name=name, x=0, y=0, w=120, h=80, timeout=TIMEOUT)
        return created["uid"] if "uid" in created else created["box"]["uid"]

    async def run(self, uid: str, code: str) -> None:
        data, events, timed_out = await self.client.run_box(uid, property_name="code", value=code, timeout=TIMEOUT)
        data, ok = grade_execution(self.client, data, events, timed_out=timed_out, fail_on_error=True)
        if not ok:
            raise SystemExit(f"a scenario's own box failed: {data.get('error', 'timed out')}")

    async def fragment(self, uid: str, code: str, *key: str) -> None:
        """Run [code] in a box that has already run, keeping its variables, and wait until it has."""
        mark = "-".join(key)
        code += f'; thisBox.properties["ran"] = "{mark}"'
        await self.burst(("execute-fragment", {"uid": uid, "type": "fragment", "line": 0, "code": code, "singleLine": True}))
        deadline = time.monotonic() + TIMEOUT
        while await self.property(uid, "ran") != mark:
            if time.monotonic() > deadline:
                raise SystemExit(f"a fragment never finished: {code}")
            await asyncio.sleep(0.02)


Scenario = Callable[[Race, int], Awaitable[int]]


async def frames(race: Race, trials: int) -> int:
    """The last of eight frames sent for one box is the frame it keeps (a drag's end)."""
    uid, wrong = await race.box("frames"), 0
    for t in range(trials):
        await race.burst(*[set_frame(uid, rect(t * 10 + i)) for i in range(8)])
        wrong += (await race.settled())[uid]["frame"].get("x", 0.0) != t * 10 + 7
    return wrong


async def mixed_frames(race: Race, trials: int) -> int:
    """set-rects for two boxes, then set-rect for one of them: the set-rect wins."""
    a, b, wrong = await race.box("a"), await race.box("b"), 0
    for t in range(trials):
        group = {"values": [{"uid": u, "property": "frame", "value": rect(t * 10)} for u in (a, b)]}
        await race.burst(("set-rects", group), set_frame(b, rect(t * 10 + 1)))
        wrong += (await race.settled())[b]["frame"].get("x", 0.0) != t * 10 + 1
    return wrong


async def layers(race: Race, trials: int) -> int:
    """Put a box on a layer and show only that layer: the box is visible."""
    uid, wrong = await race.box("layered"), 0
    for t in range(trials):
        await race.burst(set_string(uid, "layers", f"layer{t}"), ("set-visible-layers", {"layers": [f"layer{t}"]}))
        wrong += not (await race.settled())[uid].get("visible", True)
    await race.burst(("set-visible-layers", {"layers": ["default"]}))
    return wrong


async def layer_frames(race: Race, trials: int) -> int:
    """Move a box, leave the layer, come back: the layer has the position it was moved to."""
    uid, wrong = await race.box("posed"), 0
    await race.burst(set_string(uid, "layers", "one,two"))
    await race.settled()
    await race.burst(("set-active-layer", {"layer": "one"}))
    await race.settled()
    for t in range(trials):
        await race.burst(set_frame(uid, rect(1000 + t)), ("set-active-layer", {"layer": "two"}))
        await race.settled()
        await race.burst(set_frame(uid, rect(5)))
        await race.settled()
        await race.burst(("set-active-layer", {"layer": "one"}))
        wrong += (await race.settled())[uid]["frame"].get("x", 0.0) != 1000 + t
    await race.burst(("set-active-layer", {"layer": None}))
    return wrong


async def new_box_connect(race: Race, trials: int) -> int:
    """Make a box and connect it, as New Text Frame does with a parent selected: it is connected."""
    parent, wrong = await race.box("parent"), 0
    for _ in range(trials):
        uid = str(uuid.uuid4())
        await race.burst(set_string(uid, "name", "child"), set_frame(uid, rect(9)), action("-connect", parent, uid))
        boxes = await race.settled(0.3)
        wrong += uid not in boxes[parent].get("children", [])
    return wrong


async def connect_disconnect(race: Race, trials: int) -> int:
    """Connect two boxes and disconnect them: they end apart."""
    a, b, wrong = await race.box("a"), await race.box("b"), 0
    for _ in range(trials):
        await race.burst(action("-connect", a, b), action("-disconnect", a, b))
        wrong += b in (await race.settled())[a].get("children", [])
        await race.burst(action("-disconnect", a, b))
        await race.settled()
    return wrong


async def strokes(race: Race, trials: int, gap: float = 0.0) -> int:
    """A pen stroke of 12 points on an editable drawing, sent at once, keeps its points in order."""
    uid, wrong = await race.box("drawing"), 0
    await race.run(uid, """val view = lines(fline { moveTo(0, 0); lineTo(500, 300) }, channel = "draw",
    w = 520.0, h = 320.0, editable = true, drawing = true) { edited ->
    thisBox.properties["racePoints"] = edited.last().nodes.joinToString(",") {
        ((it as? FLine.MoveTo)?.to?.x ?: (it as FLine.LineTo).to.x).toInt().toString()
    }
}!!
thisBox.properties["raceSession"] = view.sessionId""")
    session = await race.property(uid, "raceSession")
    xs = [10 + 10 * i for i in range(12)]
    for t in range(trials):
        stroke = {"sessionId": session, "lineId": f"stroke{t}"}
        await race.burst(("fline-edit-clear", {"sessionId": session}))
        await asyncio.sleep(0.02)
        messages = [
            ("fline-edit-begin-line", stroke | {"point": {"x": xs[0], "y": 20}, "space": "MODEL"}),
            *[("fline-edit-append-line", stroke | {"points": [{"x": x, "y": 20}], "space": "MODEL"}) for x in xs[1:]],
            ("fline-edit-end-line", stroke),
        ]
        if gap:
            for message in messages:
                await race.burst(message)
                await asyncio.sleep(gap)
        else:
            await race.burst(*messages)
        await asyncio.sleep(0.05)
        await race.burst(("fline-edit-commit", {"sessionId": session}))
        await asyncio.sleep(0.03)
        wrong += await race.property(uid, "racePoints") != ",".join(map(str, xs))
    return wrong


async def strokes_paced(race: Race, trials: int) -> int:
    """The same stroke at a pen's own pace, one message every 8 ms."""
    return await strokes(race, trials, gap=0.008)


async def runs_in_order(race: Race, trials: int) -> int:
    """Two lines run one after the other, as two Alt+Enters: the second runs second."""
    return await two_runs(race, trials, "execute-fragment")


async def run_then_line(race: Race, trials: int) -> int:
    """The whole box run, then a line of it: the line runs second."""
    return await two_runs(race, trials, "execute-all")


async def two_runs(race: Race, trials: int, first: str) -> int:
    uid, wrong = await race.box("lines"), 0
    await race.run(uid, "1")
    for t in range(trials):
        def run(name: str, mark: str) -> Message:
            code = f'thisBox.properties["log"] = "${{thisBox.properties["log"] ?: ""}} {t}{mark}"'
            return name, {"uid": uid, "type": "fragment", "line": 0, "code": code, "singleLine": True}
        await race.burst(run(first, "a"), run("execute-fragment", "b"))
        deadline, mine = time.monotonic() + 20, []
        while len(mine) < 2 and time.monotonic() < deadline:
            await asyncio.sleep(0.02)
            mine = [m for m in (await race.property(uid, "log") or "").split() if m in (f"{t}a", f"{t}b")]
        wrong += mine != [f"{t}a", f"{t}b"]
    return wrong


async def edit_then_run(race: Race, trials: int) -> int:
    """Edit a property and run a box that reads it: the run sees the edit."""
    uid, wrong = await race.box("reader"), 0
    await race.run(uid, "1")
    for t in range(trials):
        code = f'thisBox.properties["seen"] = "{t}:" + thisBox.properties["wanted"]'
        await race.burst(
            set_string(uid, "wanted", f"v{t}"),
            ("execute-fragment", {"uid": uid, "type": "fragment", "line": 0, "code": code, "singleLine": True}),
        )
        deadline, seen = time.monotonic() + 20, ""
        while not seen.startswith(f"{t}:") and time.monotonic() < deadline:
            await asyncio.sleep(0.02)
            seen = await race.property(uid, "seen") or ""
        wrong += seen != f"{t}:v{t}"
    return wrong


async def launch_then_stop(race: Race, trials: int, first: list[Message] = [], settle: float = 1.0) -> int:
    """Launch a box that animates and stop it at once: it is not running afterwards."""
    uid, wrong = await race.box("looper"), 0
    await race.run(uid, "1")
    code = 'var n = 0\nanimate { thisBox.properties["n"] = "${n++}" }'
    launch = "launch-all", {"uid": uid, "type": "code", "line": 0, "code": code, "singleLine": False}

    async def running(delay: float) -> bool:
        return bool((await race.settled(delay))[uid].get("runningStrands"))

    await race.burst(launch)
    deadline = time.monotonic() + 20
    while not (runs := await running(0.25)) and time.monotonic() < deadline:
        pass
    if not runs:
        raise SystemExit("launch-then-stop: the box does not run even when it is not stopped")
    await race.burst(("stop-box", {"uid": uid}))
    await race.settled(0.3)
    for _ in range(trials):
        await race.burst(*first, launch, ("stop-box", {"uid": uid}))
        wrong += await running(settle)
        await race.burst(("stop-box", {"uid": uid}))
        await race.settled(0.2)
    return wrong


async def slow_edit_launch_stop(race: Race, trials: int) -> int:
    """An action that takes 0.6 s, a launch and its stop, sent together: the box is not running afterwards."""
    slow = await race.box("slow")
    await race.run(slow, 'actionTable["race-slow"] = { _ -> Thread.sleep(600) }')
    return await launch_then_stop(race, trials, first=[action("race-slow", slow)], settle=2.0)


async def hung_action(race: Race, trials: int) -> int:
    """Connect two boxes while an earlier action hangs for 25 s: they are connected, and the page can tell, within 15 s."""
    a, b, hung, wrong = await race.box("a"), await race.box("b"), await race.box("hung"), 0
    await race.run(hung, 'actionTable["race-hang"] = { _ -> Thread.sleep(25000) }')
    for _ in range(trials):
        started = time.monotonic()
        await race.burst(action("race-hang", hung), action("-connect", a, b))
        await asyncio.sleep(13)
        try:
            snapshot = await race.client.refresh_snapshot(2.0)
            wrong += not any(b in box.get("children", []) for box in snapshot["boxes"] if box["uid"] == a)
        except (BackdoorError, TimeoutError):  # the read is stuck behind the action as well
            wrong += 1
        await asyncio.sleep(max(0.0, 27 - (time.monotonic() - started)))
        await race.settled(0.5)
        await race.burst(action("-disconnect", a, b))
        await race.settled(0.3)
    return wrong


async def phone(race: Race, trials: int, setup: str, inputs: list[dict[str, Any]], expect: Callable[[str], bool]) -> int:
    """Send [inputs] together from a phone's controller page and check what the box's callback heard."""
    uid, wrong = await race.box("phone"), 0
    seen = race.client.event_seq
    await race.run(uid, setup)
    await asyncio.sleep(0.3)
    control = re.search(r"(slider|button)-[0-9a-f-]{36}", json.dumps(race.client.events_since(seen)))
    if control is None:
        raise SystemExit("the phone scenario's box displayed no control")
    url = f"wss://localhost:{race.client.port}/controllers/ws"
    async with websockets.connect(url, ssl=race.client.ssl_context, max_size=None) as page:
        for _ in range(trials):
            await race.burst(set_string(uid, "heard", ""))
            await asyncio.sleep(0.02)
            for entry in inputs:
                await page.send(json.dumps(entry | {"controlId": control.group()}))
            await asyncio.sleep(0.05)
            wrong += not expect(await race.property(uid, "heard") or "")
    return wrong


async def phone_slider(race: Race, trials: int) -> int:
    """A slider dragged on the phone's controller page: the last value heard is where it was let go."""
    setup = 'slider("phone", 0.0, 100.0, 1.0, 0.0) { thisBox.properties["heard"] = it.toInt().toString() }'
    return await phone(race, trials, setup, [{"type": "slider", "value": v} for v in range(1, 13)], lambda heard: heard == "12")


async def phone_button(race: Race, trials: int) -> int:
    """A button tapped on the phone: its press is heard before its release."""
    setup = 'button("phone") { thisBox.properties["heard"] = "${thisBox.properties["heard"]}${if (it) "down " else "up "}" }'
    return await phone(race, trials, setup, [{"type": "button", "pressed": p} for p in (True, False)], lambda heard: heard == "down up ")


SCENARIOS: dict[str, tuple[Scenario, float]] = {
    # name: (scenario, the share of --trials it runs: the slow ones run fewer)
    "frames": (frames, 1.0),
    "mixed-frames": (mixed_frames, 1.0),
    "layers": (layers, 1.0),
    "layer-frames": (layer_frames, 0.5),
    "new-box-connect": (new_box_connect, 0.2),
    "connect-disconnect": (connect_disconnect, 1.0),
    "strokes": (strokes, 1.0),
    "strokes-paced": (strokes_paced, 0.5),
    "runs-in-order": (runs_in_order, 0.5),
    "run-then-line": (run_then_line, 0.2),
    "edit-then-run": (edit_then_run, 0.5),
    "launch-then-stop": (launch_then_stop, 0.2),
    "slow-edit-launch-stop": (slow_edit_launch_stop, 0.2),
    "hung-action": (hung_action, 0.03),
    "phone-slider": (phone_slider, 1.0),
    "phone-button": (phone_button, 1.0),
}


async def slider_latency(race: Race, samples: int) -> dict[str, dict[str, float]]:
    """Milliseconds from sending a slider move to its callback running, moves 120 times a second.

    `alone` has nothing else on the socket. `with edits` sends a frame and a property edit of another
    box just before each move, which is a drag on the canvas while a controller turns a slider.
    """
    uid, other = await race.box("slider"), await race.box("moved")
    seen = race.client.event_seq
    await race.run(uid, """val at = java.util.concurrent.ConcurrentLinkedQueue<String>()
slider("race", 0.0, 1000000.0, 1.0, 0.0) {
    val now = java.time.Instant.now()
    at += "${it.toInt()}:${now.epochSecond * 1000000 + now.nano / 1000}"
}""")
    await asyncio.sleep(0.3)
    slider = re.search(r"slider-[0-9a-f-]{36}", json.dumps(race.client.events_since(seen)))
    if slider is None:
        raise SystemExit("the latency box displayed no slider")
    results: dict[str, dict[str, float]] = {}
    for label in ("warm-up", "alone", "with edits"):
        sent: dict[int, float] = {}
        await race.fragment(uid, "at.clear()", "cleared", label)
        for i in range(1, samples + 1):
            noise = [set_frame(other, rect(i)), set_string(other, "noise", str(i))] if label == "with edits" else []
            sent[i] = time.time() * 1e6
            await race.burst(*noise, ("slider-update", {"sliderId": slider.group(), "value": float(i)}))
            await asyncio.sleep(1 / 120)
        await asyncio.sleep(0.2)
        await race.fragment(uid, 'thisBox.properties["arrivals"] = at.joinToString(",")', "read", label)
        arrivals = dict(pair.split(":") for pair in (await race.property(uid, "arrivals") or "").split(",") if pair)
        times = sorted((float(us) - sent[int(value)]) / 1000 for value, us in arrivals.items() if int(value) in sent)
        if label != "warm-up":
            results[label] = {
                "samples": len(times), "median ms": round(statistics.median(times), 3),
                "p95 ms": round(times[int(len(times) * 0.95)], 3), "max ms": round(times[-1], 3),
            }
    return results


async def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--port", type=int, required=True, help="a running Field; the scratch document it opens is discarded")
    parser.add_argument("--trials", type=int, default=100)
    parser.add_argument("--only", action="append", choices=sorted(SCENARIOS), help="repeatable")
    parser.add_argument("--latency", action="store_true")
    parser.add_argument("--json", action="store_true")
    args = parser.parse_args()

    logger = SessionLogger(REPO_ROOT / ".field-backdoor" / "logs", sys.argv)
    client = FieldBackdoor(port=args.port, workspace=None, default_timeout=TIMEOUT, logger=logger, attach_existing=True)
    await client.ensure_server()
    await client.connect()
    results: dict[str, Any] = {}
    try:
        await client.open_document(None, scratch=True, timeout=TIMEOUT)
        race = Race(client)
        if args.latency:
            results = await slider_latency(race, args.trials)
        else:
            for name in args.only or SCENARIOS:
                scenario, share = SCENARIOS[name]
                trials = max(1, round(args.trials * share))
                started = time.monotonic()
                wrong = await scenario(race, trials)
                results[name] = {"wrong": wrong, "trials": trials, "seconds": round(time.monotonic() - started, 1)}
                if not args.json:
                    print(f"{name:22} {wrong:4} wrong of {trials:4}   {(scenario.__doc__ or '').strip()}", flush=True)
    finally:
        await client.close()
        logger.close()
    if args.json or args.latency:
        print(json.dumps(results, indent=2))
    return 0 if args.latency else int(any(r["wrong"] for r in results.values()))


if __name__ == "__main__":
    sys.exit(asyncio.run(main()))
