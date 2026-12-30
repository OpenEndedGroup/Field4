"""What the ``capture_*_conversation.py`` scripts share: a Field each script starts and owns over
copies of the demo documents, the restored-chat check, and cutting a measured region out of one
capture of the whole window. Used by the RectSL, StackSL and stack.auto captures, which move to the
repo's Python environment (``ensure_repo_python``) before importing this.
"""
from __future__ import annotations

import argparse
import asyncio
import json
import shutil
import tempfile
from pathlib import Path

import conversation_demo as demo
import field_backdoor as fb
from PIL import Image

ROOT = fb.REPO_ROOT
DEMOS = ROOT / "dev_docs/agents/demos"


class CaptureSession:
    """One Field on [port] over [workspace], logging as [log_name]."""

    def __init__(self, port: int, workspace: Path, log_name: str) -> None:
        self.workspace = workspace
        self.log = fb.SessionLogger(fb.LOG_ROOT, [log_name])
        self.field = fb.FieldBackdoor(port=port, workspace=str(workspace), logger=self.log, default_timeout=120)

    async def command(self, line: str) -> dict:
        """Run one backdoor command, raising with its reply unless it succeeded."""
        result = await fb.dispatch_command(self.field, fb.parse_command(line), line)
        if not result["ok"]:
            raise RuntimeError(line + ": " + json.dumps(result)[:2000])
        return result

    async def evaluate(self, script: str):
        """The value of a JavaScript expression evaluated in the page."""
        result = await self.field.playwright_input(action="pageEval", script=script, script_mode="expression", timeout=120)
        if not result.get("ok"):
            raise RuntimeError(json.dumps(result)[:2000])
        return result.get("result")

    async def serve(self, demos: tuple[str, ...], ignore) -> None:
        """Start a Field of this script's own and copy [demos] into its workspace."""
        await self.field.ensure_server()
        assert self.field.managed_process is not None, "Use a free port; the capture must own its server"
        await self.field.connect()
        for name in demos:
            shutil.copytree(DEMOS / name, self.workspace / name, ignore=ignore)

    async def open(self, name: str) -> None:
        await self.field.open_document(name, scratch=False, must_exist=True, keep_running=True, timeout=60)

    async def check_restored_chat(self, document: str, box: str, chat_file: str) -> None:
        """Open [document] and require the chat Field restores for [box] to be the saved one, pictures and all."""
        await self.open(document)
        reply = await self.field.call_for_single_reply("ai-chat-history", {"uid": box}, timeout=30)
        saved = demo.read_chat(self.workspace / document / chat_file)
        assert reply["payload"]["history"] == saved, "The restored chat differs from the saved sidecar"
        print("restored chat matches its sidecar:", len(saved), "characters", flush=True)

    async def shoot(self, region_js: str, inner: str, path: Path, margin: int = 16) -> None:
        """Cut the region [region_js] measures for [inner] out of one capture of the whole window,
        plus [margin] CSS pixels of canvas. Nothing inside is altered."""
        measured = await self.evaluate(region_js + f"('{inner}')")
        window = self.workspace / f"window-{inner}.png"
        await self.command(f"screenshot-window {window} --no-pan --preserve-selection")
        with Image.open(window) as shot:
            scale = shot.width / measured["width"]
            left, top, right, bottom = (round(v * scale) for v in measured["region"])
            pad = round(margin * scale)
            shot.crop((max(0, left - pad), max(0, top - pad), min(shot.width, right + pad),
                       min(shot.height, bottom + pad))).save(path)
        print("captured", path.name, measured["region"], flush=True)

    async def close(self) -> None:
        await self.field.close()
        self.log.close()


def capture_main(description: str, default_port: int, workspace_prefix: str, capture) -> None:
    """A capture script's command line: ``--port``, then [capture] over a temporary workspace."""
    parser = argparse.ArgumentParser(description=description, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--port", type=int, default=default_port)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix=workspace_prefix) as workspace:
        asyncio.run(capture(args.port, Path(workspace)))
