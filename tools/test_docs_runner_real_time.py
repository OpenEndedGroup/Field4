"""`real-time=true` films a box at the speed it plays.

Docs videos normally step `AnimationClock` one movie frame at a time, however long a frame takes to
paint. Patterns and the audio engine keep real time, so a box they drive ran about twice too fast in
its film. A fence without the attribute records and hashes exactly as before. `check_video_clocks` finds the fences
that need it, or need `AnimationClock`.
"""

import shlex
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "public"))

import docs_hooks  # noqa: E402

sys.path.insert(0, str(Path(__file__).resolve().parent))

import check_video_clocks  # noqa: E402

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

    def test_it_can_start_the_box_again(self):
        flags = _recording(_options('capture="box" real-time=true restart-target=true'))
        self.assertIn("--restart-target", flags)
        self.assertNotIn("--frame-synchronous", flags)

    def test_it_enters_the_digest_only_when_set(self):
        self.assertIs(docs_hooks.options_digest_payload(_options('capture="box" real-time=true'))["realTime"], True)
        self.assertNotIn("realTime", docs_hooks.options_digest_payload(_options('capture="box"')))


class VideoClockTests(unittest.TestCase):
    """A video of a box that keeps real time says so, or moves to `AnimationClock`."""

    def _problems(self, code: str, attrs: str = "", language: str = "kotlin") -> list[str]:
        fence = f'```diffstatic_runner {{data-lang={language} video="assets/x.mp4" capture="box" execution="launch" {attrs}}}\n{code}\n```\n'
        return check_video_clocks.problems_in(fence, PAGE)

    def test_every_page_passes(self):
        self.assertEqual([], check_video_clocks.check(sorted(check_video_clocks.DOCS.rglob("*.md"))))

    def test_it_flags_each_kind_of_real_time_clock(self):
        for clock, code in {
            "System.nanoTime": "val start = System.nanoTime()\nloop { draw(System.nanoTime() - start) }",
            "audio": "val drum = drum()\nloop { draw(drum) } + audio(drum, gain = 1f)",
            "respond": 'beat.respond(cps = 0.5) { hit(it) }',
            "delay outside loop/frames": "go { while (true) { step(); delay(50) } }",
        }.items():
            with self.subTest(clock=clock):
                problems = self._problems(code)
                self.assertEqual(1, len(problems), problems)
                self.assertIn(clock, problems[0])
        self.assertEqual(1, len(self._problems("p = cv4.Pipeline(source).start()", language="python")))

    def test_it_reads_the_boxes_a_transcript_builds(self):
        relays = 'transcript="../../dev_docs/agents/transcripts/actor_relay.yaml" capture-box="actor_relay_ring"'
        self.assertIn("delay outside loop/frames", self._problems("// see the transcript", relays)[0])

    def test_it_passes_animation_clock_frame_delays_comments_and_stated_reasons(self):
        self.assertEqual([], self._problems("val start = AnimationClock.nowSeconds()\nloop { draw(AnimationClock.nowSeconds() - start) }"))
        self.assertEqual([], self._problems("loop { step(); delay(50) } // not System.nanoTime()"))
        nano = "val t = System.nanoTime()"
        self.assertEqual([], self._problems(nano, "real-time=true"))
        self.assertEqual([], self._problems(nano, 'wall-clock="times each solve"'))
        self.assertEqual(1, len(self._problems(nano, 'wall-clock=""')))


if __name__ == "__main__":
    unittest.main()
