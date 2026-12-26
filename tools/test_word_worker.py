"""Pins the parts of `python/fieldvoice/word_worker.py` that need no model: what it says when its packages
are missing or too old, and its line protocol, with `WordTimer` replaced by a stand-in.

How good the real model's times are is measured in `dev_docs/HEAR_WORD_TIMES.md`.
"""

from __future__ import annotations

import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
WORKER = ROOT / "python" / "fieldvoice" / "word_worker.py"

# Runs the worker's own main() with a timer that says what it was asked.
STAND_IN = f"""
import sys
sys.path.insert(0, {str(WORKER.parent)!r})
import word_worker

class Timer:
    backend = "stand-in"
    def transcribe(self, audio, language):
        print("a library printing to stdout")
        return {{"text": f"heard {{len(audio)}} {{language}}", "words": [], "unaligned": [], "note": ""}}
    def align(self, audio, text, language):
        if text == "wrong":
            raise ValueError("the text does not match the recording")
        return {{"text": text, "words": [], "unaligned": [], "note": ""}}

word_worker.WordTimer = Timer
sys.exit(word_worker.main())
"""


class WordWorkerTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.dir = Path(self.tmp.name)
        # numpy is one of the optional packages too: this is all the worker asks of it.
        (self.dir / "numpy.py").write_text(
            "import array\ndef fromfile(path, dtype):\n    return array.array('f', open(path, 'rb').read())\n"
        )
        self.env = {**os.environ, "PYTHONPATH": str(self.dir)}

    def tearDown(self):
        self.tmp.cleanup()

    def with_packages(self, **sources: str) -> dict:
        """The worker's first line when these packages, stubbed, are the ones Python finds."""
        for name, source in sources.items():
            (self.dir / f"{name}.py").write_text(source)
        done = subprocess.run(
            [sys.executable, "-u", str(WORKER)], input="", capture_output=True, text=True,
            env=self.env,
        )
        self.assertEqual(1, done.returncode)
        return json.loads(done.stdout.splitlines()[0])

    def test_missing_packages_name_the_install_command(self):
        ready = self.with_packages(torch="raise ImportError(\"No module named 'torch'\")\n")
        self.assertFalse(ready["ready"])
        self.assertIn("are not installed (No module named 'torch')", ready["error"])
        self.assertIn("uv sync --inexact --group hear", ready["error"])

    def test_missing_numpy_does_too(self):
        ready = self.with_packages(numpy="raise ImportError(\"No module named 'numpy'\")\n")
        self.assertIn("uv sync --inexact --group hear", ready["error"])

    def test_an_old_transformers_is_named(self):
        ready = self.with_packages(
            torch="", torchaudio="",
            transformers="__version__ = '5.25.0'\nAutoModelForSpeechSeq2Seq = AutoProcessor = None\n",
        )
        self.assertFalse(ready["ready"])
        self.assertIn("transformers 5.25.0 is too old", ready["error"])

    def test_one_reply_per_request_and_errors_keep_it_alive(self):
        clip = self.dir / "clip.f32"
        clip.write_bytes(bytes(4 * 160))
        requests = [
            {"id": 1, "pcm": str(clip), "text": None, "language": "fr"},
            {"id": 2, "pcm": str(clip), "text": "wrong"},
            {"id": 3, "pcm": str(clip), "text": " one two "},
        ]
        done = subprocess.run(
            [sys.executable, "-u", "-c", STAND_IN], capture_output=True, text=True, env=self.env,
            input="".join(json.dumps(r) + "\n" for r in requests),
        )
        ready, first, second, third = [json.loads(line) for line in done.stdout.splitlines()]
        self.assertTrue(ready["ready"])
        self.assertEqual((1, True, "heard 160 fr"), (first["id"], first["ok"], first["text"]))
        self.assertEqual((2, False, "the text does not match the recording"), (second["id"], second["ok"], second["error"]))
        self.assertEqual((3, True, "one two"), (third["id"], third["ok"], third["text"]))


if __name__ == "__main__":
    unittest.main()
