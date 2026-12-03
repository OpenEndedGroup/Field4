"""Regression guard for the placeholder-capture detector in `check_doc_assets.py`.

Background: `RayTracingDocsHarness` used to write a "Ray Tracing / Not Available" card
whenever the device had no `VK_KHR_ray_tracing_pipeline`, so that docs builds would
succeed anywhere. On 2026-07-09 four of those cards were committed as the worked-example
figures on `ray_tracing_examples.md` and shipped for seven weeks under a page claiming
every image on it was rendered by Field. The detector exists so that cannot recur.

The threshold numbers below are **real measurements** taken on 2026-08-30 by running the
detector over all 744 PNGs under `public/docs`: 123 were card-sized and therefore decoded,
and exactly 4 -- the known fakes -- were flagged. Both sides of the margin are pinned here,
because a detector that quietly drifts past either edge is worse than none: too loose and
it condemns real captures, too tight and it waves the next card through.

The hand-written PNG unfilter is the riskiest code in the detector, so it is round-tripped
against all five filter types rather than trusted.

Run with:  uv run --group docs python -m unittest tools.test_check_doc_assets
"""

import struct
import subprocess
import sys
import unittest
import zlib
from pathlib import Path
from tempfile import TemporaryDirectory

from tools.check_doc_assets import (
    KNOWN_PLACEHOLDERS,
    PLACEHOLDER_GRID_PITCH,
    PLACEHOLDER_MAX_PIXELS,
    PLACEHOLDER_MIN_COVERAGE,
    PLACEHOLDER_MIN_GRID_LINE,
    PLACEHOLDER_PALETTE,
    decode_png_rgb,
    looks_like_placeholder_card,
    orphaned_capture_fences,
    placeholder_report,
    png_header,
    stale_placeholder_exceptions,
)
from tools import check_doc_assets as cda  # noqa: E402
from tools.git_isolation import scrub_process_env  # noqa: E402

# This module builds scratch git repositories; an inherited GIT_DIR would redirect them.
scrub_process_env()

REPO_ROOT = Path(__file__).resolve().parent.parent
CHECKER = REPO_ROOT / "tools" / "check_doc_assets.py"

# Measured across the four committed cards (rt-uv-gradient, rt-triangle-scene,
# rt-shader-tiles, rt-mirror-balls); the minimum of each score.
REAL_CARD_COVERAGE = 0.9944
REAL_CARD_GRID = 0.8770

# The closest *real* capture in the tree to the card's palette: a dark 512x512 figure,
# the reflective-tree figure on the visualizers page (since replaced by a box capture). It has no grid at all.
NEAREST_REAL_COVERAGE = 0.8492
NEAREST_REAL_GRID = 0.0

BACKGROUND, GRID, TEXT = PLACEHOLDER_PALETTE


def encode_png(rows: list[list[tuple[int, int, int]]], *, filter_type: int = 0, alpha: bool = True) -> bytes:
    """An 8-bit truecolour PNG, every scanline written with `filter_type`.

    Encoding (rather than hand-rolling bytes) is the point: the decoder has to *reverse*
    a real filter, so the test has to apply one.
    """
    height, width = len(rows), len(rows[0])
    bpp = 4 if alpha else 3
    stride = width * bpp

    raw = bytearray()
    for row in rows:
        for r, g, b in row:
            raw += bytes((r, g, b, 255)) if alpha else bytes((r, g, b))

    def paeth(a: int, b: int, c: int) -> int:
        p = a + b - c
        pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
        return a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)

    body = bytearray()
    prev = bytearray(stride)
    for y in range(height):
        line = raw[y * stride:(y + 1) * stride]
        out = bytearray(stride)
        for i in range(stride):
            left = line[i - bpp] if i >= bpp else 0
            up = prev[i]
            upleft = prev[i - bpp] if i >= bpp else 0
            if filter_type == 0:
                out[i] = line[i]
            elif filter_type == 1:
                out[i] = (line[i] - left) & 0xFF
            elif filter_type == 2:
                out[i] = (line[i] - up) & 0xFF
            elif filter_type == 3:
                out[i] = (line[i] - ((left + up) >> 1)) & 0xFF
            elif filter_type == 4:
                out[i] = (line[i] - paeth(left, up, upleft)) & 0xFF
            else:
                raise ValueError(filter_type)
        body += bytes((filter_type,)) + out
        prev = line

    def chunk(kind: bytes, payload: bytes) -> bytes:
        return (struct.pack(">I", len(payload)) + kind + payload
                + struct.pack(">I", zlib.crc32(kind + payload) & 0xFFFFFFFF))

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6 if alpha else 2, 0, 0, 0)
    return (b"\x89PNG\r\n\x1a\x0a"
            + chunk(b"IHDR", ihdr)
            + chunk(b"IDAT", zlib.compress(bytes(body)))
            + chunk(b"IEND", b""))


def placeholder_card(size: int = 512, *, text: bool = True) -> list[list[tuple[int, int, int]]]:
    """Reproduce `writeNotSupportedPlaceholder`'s geometry: flat ground, 32px grid, text.

    Scores 1.00 / 0.95 where the committed cards scored 0.9944 / 0.8770. The gap is the
    third line: the real cards spell out a long label ("UV Gradient (RT not available)"),
    whose glyphs cut across more of each grid rule than this fixture's short lines do, and
    whose antialiasing frays the palette. Both are well inside the thresholds, which is all
    this fixture is asked to show -- the real numbers are pinned in `Thresholds` instead.
    """
    rows = [[BACKGROUND] * size for _ in range(size)]
    for y in range(size):
        for x in range(size):
            if x % PLACEHOLDER_GRID_PITCH == 0 or y % PLACEHOLDER_GRID_PITCH == 0:
                rows[y][x] = GRID
    if text:
        # Three centred lines of 14pt monospace. Drawn as glyph-like rings on an 8px
        # advance rather than solid bars: real strokes only nick the grid rules they
        # cross, which is why the committed cards score 0.877 rather than 0.0.
        for line in range(3):
            top = size // 2 - 30 + line * 20
            left = size // 2 - 56
            for cell in range(14):
                x0 = left + cell * 8
                for y in range(top, top + 9):
                    for x in range(x0, x0 + 5):
                        edge = y in (top, top + 8) or x in (x0, x0 + 4)
                        if edge:
                            rows[y][x] = TEXT
    return rows


def gradient(size: int = 512) -> list[list[tuple[int, int, int]]]:
    """Stand-in for the render the card was covering for: a UV gradient."""
    scale = 255 / max(size - 1, 1)
    return [[(int(x * scale), int(y * scale), 128) for x in range(size)] for y in range(size)]


class PngDecoding(unittest.TestCase):
    def test_round_trips_every_filter_type(self):
        rows = [[(x * 7 % 256, y * 13 % 256, (x + y) % 256) for x in range(16)] for y in range(12)]
        expected = [bytes(px) for row in rows for px in row]
        for filter_type in range(5):
            with self.subTest(filter_type=filter_type):
                decoded = decode_png_rgb(encode_png(rows, filter_type=filter_type))
                self.assertIsNotNone(decoded)
                width, height, pixels = decoded
                self.assertEqual((width, height), (16, 12))
                self.assertEqual(pixels, expected)

    def test_decodes_truecolour_without_alpha(self):
        rows = [[(10, 20, 30), (40, 50, 60)]]
        decoded = decode_png_rgb(encode_png(rows, filter_type=4, alpha=False))
        self.assertIsNotNone(decoded)
        self.assertEqual(decoded[2], [bytes((10, 20, 30)), bytes((40, 50, 60))])

    def test_header_reads_geometry(self):
        self.assertEqual(png_header(encode_png([[(0, 0, 0)] * 5] * 3))[:2], (5, 3))

    def test_rejects_non_png_and_truncated_input(self):
        for junk in (b"", b"not a png at all", b"\x89PNG\r\n\x1a\x0a" + b"\x00" * 10):
            with self.subTest(junk=junk[:12]):
                self.assertIsNone(decode_png_rgb(junk))
                self.assertIsNone(png_header(junk))

    def test_declines_images_larger_than_the_decode_bound(self):
        """Decoding is pure Python, so oversized assets must not be decoded at all."""
        side = 1024
        self.assertGreater(side * side, PLACEHOLDER_MAX_PIXELS)
        header = struct.pack(">IIBBBBB", side, side, 8, 6, 0, 0, 0)

        def chunk(kind, payload):
            return (struct.pack(">I", len(payload)) + kind + payload
                    + struct.pack(">I", zlib.crc32(kind + payload) & 0xFFFFFFFF))

        oversized = b"\x89PNG\r\n\x1a\x0a" + chunk(b"IHDR", header) + chunk(b"IEND", b"")
        self.assertEqual(png_header(oversized)[:2], (side, side))
        self.assertIsNone(decode_png_rgb(oversized))


class PlaceholderDetection(unittest.TestCase):
    def _write(self, rows, name="figure.png", **kwargs):
        path = Path(self.tmp.name) / name
        path.write_bytes(encode_png(rows, **kwargs))
        return path

    def setUp(self):
        self.tmp = TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)

    def test_flags_the_placeholder_card(self):
        card = self._write(placeholder_card())
        coverage, grid = placeholder_report(card)
        self.assertGreaterEqual(coverage, PLACEHOLDER_MIN_COVERAGE)
        self.assertGreaterEqual(grid, PLACEHOLDER_MIN_GRID_LINE)
        self.assertTrue(looks_like_placeholder_card(card))

    def test_does_not_flag_a_real_render(self):
        self.assertFalse(looks_like_placeholder_card(self._write(gradient())))

    def test_does_not_flag_a_dark_image_without_the_grid(self):
        """Palette drift alone is not enough -- the 32px rule is the structural half."""
        flat = [[BACKGROUND] * 512 for _ in range(512)]
        path = self._write(flat)
        coverage, grid = placeholder_report(path)
        self.assertGreaterEqual(coverage, PLACEHOLDER_MIN_COVERAGE)
        self.assertLess(grid, PLACEHOLDER_MIN_GRID_LINE)
        self.assertFalse(looks_like_placeholder_card(path))

    def test_does_not_flag_a_grid_that_is_not_the_card(self):
        """A 32px grid in unrelated colours -- a graph-paper figure -- is left alone."""
        rows = [[(240, 240, 240)] * 512 for _ in range(512)]
        for y in range(512):
            for x in range(512):
                if x % PLACEHOLDER_GRID_PITCH == 0 or y % PLACEHOLDER_GRID_PITCH == 0:
                    rows[y][x] = (200, 200, 200)
        self.assertFalse(looks_like_placeholder_card(self._write(rows)))

    def test_unreadable_asset_is_not_a_placeholder(self):
        missing = Path(self.tmp.name) / "nope.png"
        self.assertIsNone(placeholder_report(missing))
        self.assertFalse(looks_like_placeholder_card(missing))


class Thresholds(unittest.TestCase):
    """Both edges of the margin, against measurements from the real tree."""

    def test_thresholds_admit_the_four_committed_cards(self):
        self.assertLess(PLACEHOLDER_MIN_COVERAGE, REAL_CARD_COVERAGE)
        self.assertLess(PLACEHOLDER_MIN_GRID_LINE, REAL_CARD_GRID)

    def test_thresholds_exclude_the_nearest_real_capture(self):
        self.assertGreater(PLACEHOLDER_MIN_COVERAGE, NEAREST_REAL_COVERAGE)
        self.assertGreater(PLACEHOLDER_MIN_GRID_LINE, NEAREST_REAL_GRID)


class CaptureFences(unittest.TestCase):
    def test_braces_in_quoted_alt_do_not_hide_embed(self):
        fence = '```diffstatic_runner {screenshot="assets/example.png" alt=".every(4) { it.fast(2) }" embed=true}\n'
        self.assertEqual(orphaned_capture_fences(fence), [])
        self.assertEqual(orphaned_capture_fences(fence.replace(' embed=true', '')), ['assets/example.png'])


class KnownPlaceholders(unittest.TestCase):
    """The grandfathered list is a debt. These tests are what stop it becoming furniture."""

    def test_every_exception_still_names_a_placeholder(self):
        stale = stale_placeholder_exceptions(REPO_ROOT)
        self.assertEqual(
            stale, [],
            "these figures are real captures now (or are gone) — delete their entries from "
            "KNOWN_PLACEHOLDERS in tools/check_doc_assets.py",
        )

    def test_an_unlisted_placeholder_fails_the_check(self):
        """The whole point: every unlisted placeholder fails, even when no exceptions remain."""
        with TemporaryDirectory() as tmp:
            repo = Path(tmp)
            subprocess.run(["git", "init", "-q"], cwd=repo, check=True)
            assets = repo / "docs" / "assets"
            assets.mkdir(parents=True)
            (assets / "fake.png").write_bytes(encode_png(placeholder_card()))
            (assets / "real.png").write_bytes(encode_png(gradient()))
            (repo / "docs" / "page.md").write_text(
                "# Page\n\n![fake](assets/fake.png)\n\n![real](assets/real.png)\n",
                encoding="utf-8",
            )
            subprocess.run(["git", "add", "-A"], cwd=repo, check=True)

            done = subprocess.run(
                [sys.executable, str(CHECKER), "--docs-root", "docs", "--all"],
                cwd=repo, capture_output=True, text=True,
            )

        self.assertEqual(done.returncode, 1, done.stdout + done.stderr)
        self.assertIn("are placeholder cards", done.stdout)
        self.assertIn("assets/fake.png", done.stdout)
        self.assertNotIn("assets/real.png", done.stdout)


class OrphanedCaptureFences(unittest.TestCase):
    """The attribute block runs to the last `}` on the line, not the first.

    An alt string describing Kotlin code contains braces. `petri_nets.md:143`
    describes `.every(4) { it.fast(2) }`, and cutting the block at that inner brace
    dropped `embed=true` off the end -- so a figure the page shows perfectly well was
    reported as an orphaned capture fence, and the check failed on `main`.
    """

    def fence(self, attrs):
        return f"```diffstatic_runner {{{attrs}}}\n// body\n```\n"

    def test_embedding_fence_is_not_an_orphan(self):
        text = self.fence('screenshot="a/b.png" embed=true')
        self.assertEqual(orphaned_capture_fences(text), [])

    def test_a_brace_in_an_alt_string_does_not_hide_embed(self):
        text = self.fence(
            'screenshot="a/b.png" '
            'alt="a ring where .every(4) { it.fast(2) } doubles the onsets" embed=true')
        self.assertEqual(orphaned_capture_fences(text), [])

    def test_a_fence_with_no_embed_and_no_reference_is_an_orphan(self):
        text = self.fence('screenshot="a/b.png"')
        self.assertEqual(orphaned_capture_fences(text), ["a/b.png"])

    def test_a_hand_written_reference_excuses_a_missing_embed(self):
        text = self.fence('screenshot="a/b.png"') + "\n![a description](a/b.png)\n"
        self.assertEqual(orphaned_capture_fences(text), [])


def _png_bytes(width: int, height: int, padding: int = 0) -> bytes:
    """A valid header for a `width`x`height` PNG, padded to a chosen size (the budget reads no pixels)."""
    ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    chunk = struct.pack(">I", len(ihdr)) + b"IHDR" + ihdr + struct.pack(">I", zlib.crc32(b"IHDR" + ihdr))
    return b"\x89PNG\r\n\x1a\n" + chunk + b"\0" * padding


class SizeBudgetTest(unittest.TestCase):
    """The docs asset size budget: positive controls on a scratch tree, negative on the committed one."""

    def scratch(self, files: dict[str, bytes]) -> tuple[Path, set[str]]:
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        root = Path(tmp.name)
        for rel, data in files.items():
            (root / rel).parent.mkdir(parents=True, exist_ok=True)
            (root / rel).write_bytes(data)
        return root, set(files)

    def test_an_unregistered_oversized_png_fails_by_bytes_and_by_pixels(self) -> None:
        # The physarum-gpu shape of 6291b6ff9: a 2.6 MB still.
        heavy = "public/docs/assets/alife_examples/physarum-gpu.png"
        huge = "public/docs/assets/x/huge.png"
        fine = "public/docs/assets/x/fine.png"
        root, tracked = self.scratch({
            heavy: _png_bytes(1600, 900, 2_600_000),
            huge: _png_bytes(6528, 3672, 10),
            fine: _png_bytes(1920, 1080, 300_000),
        })
        offenders, errors = cda.budget_problems(root, tracked, register={})
        self.assertEqual([], errors)
        self.assertEqual(2, len(offenders), offenders)
        self.assertIn("MB >", next(o for o in offenders if o.startswith(heavy)))
        self.assertIn("Mpx >", next(o for o in offenders if o.startswith(huge)))

    def test_an_oversized_video_fails(self) -> None:
        video = "public/docs/assets/x/clip.mp4"
        root, tracked = self.scratch({video: b"\0" * (cda.VIDEO_BUDGET_BYTES + 1),
                                      "public/docs/assets/x/ok.mp4": b"\0" * 1000})
        offenders, _ = cda.budget_problems(root, tracked, register={})
        self.assertEqual([video], [o.split(":")[0] for o in offenders])

    def test_an_oversized_published_output_fails(self) -> None:
        # The vector_scenes shape of 2026-11-29: a 4.4 MB SVG panel nothing measured.
        heavy = "public/docs/assets/web_publications/vector_scenes/outputs/5.html"
        light = "public/docs/assets/web_publications/vector_scenes/outputs/1.html"
        other = "public/docs/assets/web_publications/vector_scenes/document/notes.html"
        root, tracked = self.scratch({heavy: b"<" * (cda.PUBLICATION_OUTPUT_BUDGET_BYTES + 1),
                                      light: b"<" * 30_000,
                                      other: b"<" * (cda.PUBLICATION_OUTPUT_BUDGET_BYTES + 1)})
        offenders, errors = cda.budget_problems(root, tracked, register={})
        self.assertEqual([], errors)
        self.assertEqual([heavy], [o.split(":")[0] for o in offenders])
        self.assertIn("published output", offenders[0])

    def test_a_publication_refresh_prunes_entries_of_outputs_that_now_fit(self) -> None:
        import json
        shrunk = "public/docs/assets/web_publications/a/outputs/0.html"
        still = "public/docs/assets/web_publications/a/outputs/1.html"
        elsewhere = "public/docs/assets/web_publications/b/outputs/0.html"
        png = "public/docs/assets/x/listed.png"
        root, _ = self.scratch({shrunk: b"<" * 1000,
                                still: b"<" * (cda.PUBLICATION_OUTPUT_BUDGET_BYTES + 1),
                                elsewhere: b"<" * 1000,
                                png: _png_bytes(10, 10)})
        entries = {shrunk: {"bytes": 5_000_000}, still: {"bytes": 5_000_000},
                   elsewhere: {"bytes": 5_000_000}, png: {"bytes": 3_000_000}}
        (root / cda.BUDGET_REGISTER).parent.mkdir(parents=True)
        (root / cda.BUDGET_REGISTER).write_text(json.dumps({"assets": entries}))
        removed = cda.prune_fitting_outputs(root, [root / "public/docs/assets/web_publications/a"])
        self.assertEqual([shrunk], removed)
        self.assertEqual({still, elsewhere, png}, set(cda.load_budget_register(root)))

    def test_the_register_is_enforced_both_ways(self) -> None:
        listed = "public/docs/assets/x/listed.png"
        fits = "public/docs/assets/x/fits.png"
        root, tracked = self.scratch({listed: _png_bytes(100, 100, 3_000_000), fits: _png_bytes(10, 10)})
        register = {
            listed: {"bytes": 3_000_100, "width": 100, "height": 100},
            fits: {"bytes": 999, "width": 10, "height": 10},
            "public/docs/assets/x/gone.png": {"bytes": 3_000_000},
            "public/docs/assets/x/*.png": {"bytes": 1},
        }
        offenders, errors = cda.budget_problems(root, tracked, register=register)
        self.assertEqual([], offenders)
        joined = "\n".join(errors)
        self.assertIn("fits.png: fits the budget now", joined)
        self.assertIn("gone.png: registered but not a tracked asset", joined)
        self.assertIn("wildcards are not allowed", joined)
        self.assertNotIn("listed.png", joined)

    def test_a_registered_asset_may_not_grow(self) -> None:
        listed = "public/docs/assets/x/listed.png"
        root, tracked = self.scratch({listed: _png_bytes(100, 100, 3_000_000)})
        offenders, errors = cda.budget_problems(root, tracked, register={listed: {"bytes": 2_500_000,
                                                                                    "width": 100, "height": 100}})
        self.assertEqual([], errors)
        self.assertEqual(1, len(offenders))
        self.assertIn("grew past", offenders[0])

    def test_the_committed_tree_holds_its_budget(self) -> None:
        # Negative control: today's offenders are exactly the register.
        offenders, errors = cda.budget_problems(REPO_ROOT)
        self.assertEqual([], offenders)
        self.assertEqual([], errors)
        self.assertGreater(len(cda.load_budget_register(REPO_ROOT)), 0)

    def test_budget_only_cli_is_green_on_the_committed_tree(self) -> None:
        completed = subprocess.run([sys.executable, str(CHECKER), "--budget-only"], cwd=REPO_ROOT,
                                   capture_output=True, text=True)
        self.assertEqual(0, completed.returncode, completed.stdout + completed.stderr)


class HandImageRatchet(unittest.TestCase):
    """N1112-1: a NEW hand-added image fails, an established registered one passes, a stale entry fails."""

    def tree(self, tmp: str) -> Path:
        docs = Path(tmp) / "public" / "docs"
        (docs / "assets").mkdir(parents=True)
        for name in ("cap.png", "hand.png", "new.png"):
            (docs / "assets" / name).write_bytes(b"x")
        (docs / "page.md").write_text(
            '```kotlin runner screenshot="assets/cap.png"\n```\n![](assets/cap.png)\n![](assets/hand.png)\n')
        return docs

    def test_registered_hand_image_and_runner_capture_pass(self):
        with TemporaryDirectory() as tmp:
            docs = self.tree(tmp)
            self.assertEqual(cda.hand_image_problems(Path(tmp), docs, ["assets/hand.png"], floor=1), [])

    def test_new_unowned_image_fails(self):
        with TemporaryDirectory() as tmp:
            docs = self.tree(tmp)
            (docs / "other.md").write_text('<img src="assets/new.png">\n')
            problems = cda.hand_image_problems(Path(tmp), docs, ["assets/hand.png"], floor=1)
            self.assertEqual(len(problems), 1)
            self.assertIn("NEW hand-added image assets/new.png", problems[0])

    def test_stale_entry_and_empty_scan_fail(self):
        with TemporaryDirectory() as tmp:
            docs = self.tree(tmp)
            problems = cda.hand_image_problems(Path(tmp), docs, ["assets/hand.png", "assets/gone.png"])
            self.assertTrue(any("STALE" in p and "gone.png" in p for p in problems))
            self.assertTrue(any("scan is broken" in p for p in problems))

    def test_real_tree_has_no_new_hand_images(self):
        root = Path(__file__).resolve().parent.parent
        self.assertEqual(cda.hand_image_problems(root), [])


if __name__ == "__main__":
    unittest.main()
