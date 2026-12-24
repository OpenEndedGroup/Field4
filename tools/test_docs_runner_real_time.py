"""`real-time=true` films a box at the speed it plays.

Docs videos normally step `AnimationClock` one movie frame at a time, however long a frame takes to
paint. Patterns and the audio engine keep real time, so a box they drive ran about twice too fast in
its film. A fence without the attribute records and hashes exactly as before.
"""

import shlex
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "public"))

import docs_hooks  # noqa: E402

REPO_ROOT = Path(__file__).resolve().parent.parent
PAGE = REPO_ROOT / "public" / "docs" / "eigendrum.md"


def _options(attrs: str) -> "docs_hooks.RunnerOptions":
    return docs_hooks.parse_runner_options(
        runner_name="diffstatic_runner",
        open_line='```diffstatic_runner {data-lang=kotlin video="assets/x.mp4" execution="launch" ' + attrs + "}",
        page_path=PAGE, line_number=1, block_index=0,
    )


def _recording(options) -> list[str]:
    invocation = docs_hooks.build_backdoor_command(
        repo_root=REPO_ROOT, page_path=PAGE, block_index=0,
        screenshot_path=PAGE.parent / "assets" / "x.mp4", options=options, code="loop { frame() }", is_video=True,
    )
    return next(p for p in map(shlex.split, invocation.backdoor_commands) if p[0].startswith("record-"))


class RealTimeVideoTests(unittest.TestCase):

    def test_it_leaves_the_clock_alone(self):
        for capture in ("box", "editor", "window"):
            with self.subTest(capture=capture):
                real = _recording(_options(f'capture="{capture}" real-time=true'))
                self.assertNotIn("--frame-synchronous", real)
                self.assertNotIn("--restart-target", real)
                plain = _recording(_options(f'capture="{capture}"'))
                self.assertIn("--frame-synchronous", plain)
                self.assertIn("--restart-target", plain)

    def test_it_enters_the_digest_only_when_set(self):
        self.assertIs(docs_hooks.options_digest_payload(_options('capture="box" real-time=true'))["realTime"], True)
        self.assertNotIn("realTime", docs_hooks.options_digest_payload(_options('capture="box"')))


if __name__ == "__main__":
    unittest.main()
