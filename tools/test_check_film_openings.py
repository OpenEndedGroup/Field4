"""A docs film's first frame, its poster on the page, shows the picture (`check_film_openings`).

The frame-synchronous recorder holds a film for its box's first picture (`openingPicture` in screenshot.kt), and
reports one that starts without it as a capture warning. These cover the check of the films that are committed,
and the flags and warnings that pass between the docs hooks and the recorder.
"""

import json
import shlex
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from PIL import Image, ImageDraw

sys.path.insert(0, str(Path(__file__).resolve().parent))

import check_film_openings as openings  # noqa: E402
import field_backdoor  # noqa: E402

docs_hooks = openings.docs_hooks
PAGE = openings.DOCS / "physics.md"


def _frame(drawing_at: int | None = None, slider: bool = True) -> Image.Image:
    image = Image.new("RGB", (360, 240), "#0a0a0a")
    draw = ImageDraw.Draw(image)
    if slider:
        draw.line((20, 20, 200, 20), fill="#4ac0ff", width=3)
    if drawing_at is not None:
        for k in range(6):
            draw.ellipse((drawing_at + 12 * k, 80 + 9 * k, drawing_at + 60 + 12 * k, 140 + 9 * k), outline="white")
    return image


class OpeningScoreTests(unittest.TestCase):
    def test_a_picture_that_arrives_later_scores_near_zero_whatever_else_is_shown(self):
        self.assertLess(openings.opening_score(_frame(), _frame(drawing_at=100)), 0.02)

    def test_a_picture_that_moved_scores_about_one(self):
        self.assertGreater(openings.opening_score(_frame(drawing_at=60), _frame(drawing_at=130)), 0.8)

    def test_a_film_that_does_not_change_is_not_called_empty(self):
        self.assertEqual(1.0, openings.opening_score(_frame(), _frame()))


def _record_command(attrs: str) -> list[str]:
    options = docs_hooks.parse_runner_options(
        runner_name="diffstatic_runner",
        open_line='```diffstatic_runner {data-lang=kotlin video="assets/x.mp4" capture="box" execution="launch" ' + attrs + "}",
        page_path=PAGE, line_number=1, block_index=0)
    invocation = docs_hooks.build_backdoor_command(
        repo_root=PAGE.parents[2], page_path=PAGE, block_index=0,
        screenshot_path=PAGE.parent / "assets" / "x.mp4", options=options, code="loop { frame() }", is_video=True)
    return next(p for p in map(shlex.split, invocation.backdoor_commands) if p[0].startswith("record-"))


class RecorderWiringTests(unittest.TestCase):
    def test_the_named_channel_reaches_the_recorder(self):
        command = _record_command('wait-output=true wait-output-channel="heat map"')
        parsed = field_backdoor.parse_command(shlex.join(command))
        self.assertEqual("heat map", parsed.output_channel)

    def test_a_film_that_does_not_wait_for_a_channel_says_nothing(self):
        for attrs in ("wait-output=true", 'real-time=true wait-output=true wait-output-channel="x"',
                      'wait-output=true wait-output-kind="inline" wait-output-channel="x"'):
            with self.subTest(attrs=attrs):
                self.assertNotIn("--output-channel", _record_command(attrs))

    def test_the_recorders_warning_reaches_the_docs_build(self):
        data = field_backdoor.attach_film_warnings({"ok": True, "warnings": ["x.mp4 starts without its picture"]})
        self.assertNotIn("warnings", data)
        result = {"command": "record-box", "ok": True, "data": data}
        for text in (json.dumps(result), json.dumps([result], indent=2)):
            self.assertEqual(["x.mp4 starts without its picture"], docs_hooks.film_warnings(text))
        self.assertEqual([], docs_hooks.film_warnings(json.dumps({"data": field_backdoor.attach_film_warnings({"ok": True, "warnings": []})})))


@unittest.skipUnless(shutil.which("ffmpeg") and shutil.which("ffprobe"), "needs ffmpeg")
class ShrinkVideoTests(unittest.TestCase):
    """`video-width` on a film of a box, which only `record-native` applied before."""

    def _size_after(self, width: int) -> tuple[int, int, int]:
        with tempfile.TemporaryDirectory() as directory:
            film = Path(directory) / "x.mp4"
            subprocess.run(["ffmpeg", "-v", "error", "-f", "lavfi", "-i", "testsrc=s=640x360:r=10:d=1", str(film)], check=True)
            docs_hooks.shrink_video(film, width=width, crf=32)
            shown = subprocess.run(
                ["ffprobe", "-v", "error", "-show_entries", "stream=width,height,nb_frames", "-of", "csv=p=0", str(film)],
                capture_output=True, text=True, check=True).stdout
            return tuple(int(v) for v in shown.strip().strip(",").split(","))

    def test_it_makes_a_film_smaller_and_keeps_every_frame(self):
        self.assertEqual((320, 180, 10), self._size_after(320))

    def test_it_never_makes_one_larger(self):
        self.assertEqual((640, 360, 10), self._size_after(960))


if __name__ == "__main__":
    unittest.main()
