"""A targeted recapture keeps other media, even on the same runner fence."""
import sys
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from types import SimpleNamespace

sys.path.insert(0, str(Path(__file__).resolve().parent))
sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "public"))
import docs_hooks
import build_zensical_docs as build


class OutputFilterTests(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.docs = Path(tmp.name) / "docs"
        self.docs.mkdir()
        self.page = self.docs / "one.md"
        self.page.write_text(
            '````markdown\n```diffstatic_runner screenshot="example.png"\n```\n````\n'
            '```diffstatic_runner {path="assets/one.png" video="movie.mp4"}\n1\n```\n'
        )
        (self.docs / "two.md").write_text('```diffstatic_runner screenshot="two.png"\n1\n```\n')

    def test_filename_path_glob_and_page_intersection(self):
        self.assertEqual(build.select_outputs(self.docs, ("one",), ("*.png", "movie.mp4")),
                         {Path("one.md"): {"assets/one.png", "movie.mp4"}})
        for pattern in ("one.png", "assets/one.png"):
            self.assertEqual(build.select_outputs(self.docs, (), (pattern,)), {Path("one.md"): {"assets/one.png"}})
        for missing in ("two.png", "example.png"):
            with self.assertRaisesRegex(RuntimeError, missing):
                build.select_outputs(self.docs, ("one.md",), ("one.png", missing))

    def test_unselected_native_requirement_is_skipped(self):
        self.page.write_text(
            '```diffstatic_runner screenshot="elsewhere.png" requires="unknown"\n1\n```\n'
            '```diffstatic_runner screenshot="still.png"\n1\n```\n')
        build.check_native_prerequisites(
            public_dir=self.docs.parent, repo_root=self.docs, page_filters=("one.md",),
            runner_mode="always", outputs={Path("one.md"): {"still.png"}})

    def test_only_selected_media_run_and_saved_siblings_stay_embedded(self):
        for name in ("still.png", "movie.mp4", "sound.wav"):
            (self.docs / name).touch()
        for ui in (False, True):
            for name in ("still.png", "movie.mp4", "sound.wav"):
                calls = []
                state = SimpleNamespace(
                    docs_dir=self.docs, repo_root=self.docs, runner_mode="always", runner_media="all",
                    config={"site_dir": str(self.docs / "site"), "use_directory_urls": True},
                    assets_reused=0, missing_assets=0, ensure_ui_drive="ui", ensure_screenshot="still.png",
                    ensure_video="movie.mp4", ensure_audio="sound.wav",
                    capture_with_environment=lambda method, **kw: calls.append((method, kw["options"])),
                )
                capture = 'capture="ui"' if ui else ''
                rendered = docs_hooks.process_markdown(
                    markdown=f'```diffstatic_runner embed=true {capture} screenshot="still.png" video="movie.mp4"\n1\n```\n'
                             '```diffstatic_runner embed=true audio="sound.wav" audio-spec="test"\n1\n```\n',
                    page_path=self.page, state=state, files=None, outputs={name})
                self.assertEqual(len(calls), 1)
                method, options = calls[0]
                if ui and name != "sound.wav":
                    self.assertEqual(method, "ui")
                    self.assertEqual({options.video, options.screenshot}, {None, name})
                else:
                    self.assertEqual(method, name)
                for asset in ("still.png", "movie.mp4", "sound.wav"):
                    self.assertIn(asset, rendered)
