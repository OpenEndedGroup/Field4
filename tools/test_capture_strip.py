"""capture_strip: flags and collapses an empty panel interior, leaves real content alone."""
from __future__ import annotations

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from PIL import Image, ImageDraw  # noqa: E402

from capture_strip import _pixels, collapse_empty_strips, longest_strip, scan  # noqa: E402


def panel_with_strip(empty_rows: int) -> Image.Image:
    """Canvas, a bordered panel with text-ish content on top, then `empty_rows` of flat interior."""
    height = 40 + 200 + empty_rows + 40
    image = Image.new("RGB", (600, height), (28, 28, 28))
    draw = ImageDraw.Draw(image)
    draw.rectangle((20, 20, 500, height - 20), fill=(6, 6, 6), outline=(60, 60, 60))
    for y in range(40, 240, 10):
        draw.line((40, y, 40 + (y * 7) % 400, y), fill=(220, 220, 220))
    draw.line((480, height - 30, 495, height - 25), fill=(200, 200, 200))  # resize handle
    return image


def scan_image(image):
    band = longest_strip(image)
    from capture_strip import strip_threshold
    if band and band[1] - band[0] >= strip_threshold(image.height) and band[0] > 0 and band[1] < image.height:
        return band
    return None


class CaptureStripTest(unittest.TestCase):
    def test_negative_control_flags_and_collapses(self):
        image = panel_with_strip(600)
        start, end = longest_strip(image)
        self.assertGreater(end - start, 500)
        fitted, removed = collapse_empty_strips(image)
        self.assertGreater(removed, 500)
        # The bottom chrome (border + handle) survives.
        self.assertEqual(fitted.getpixel((490, fitted.height - 28)), image.getpixel((490, image.height - 28)))

    def test_tight_panel_is_untouched(self):
        image = panel_with_strip(30)
        fitted, removed = collapse_empty_strips(image)
        self.assertEqual(removed, 0)
        self.assertIs(fitted, image)

    def test_horizontal_gradient_is_not_a_strip(self):
        image = Image.new("RGB", (400, 800))
        for x in range(400):
            ImageDraw.Draw(image).line((x, 100, x, 700), fill=(x % 256, 80, 255 - x % 256))
        self.assertEqual(collapse_empty_strips(image)[1], 0)

    def test_diagonal_line_is_content(self):
        # A diagonal splits the interior into two flat runs; neither is empty (moveto_overloads.png).
        image = Image.new("RGB", (800, 900), (28, 28, 28))
        draw = ImageDraw.Draw(image)
        draw.rectangle((20, 20, 780, 880), fill=(6, 6, 6))
        draw.line((60, 60, 740, 840), fill=(230, 230, 230), width=2)
        self.assertEqual(collapse_empty_strips(image)[1], 0)

    def test_pixels_without_get_flattened_data(self):
        # Pillow 10/11 (pyproject allows >=10.0.0) have only getdata().
        class OldPillowImage:
            def getdata(self):
                return [1, 2, 3]

        self.assertEqual(_pixels(OldPillowImage()), [1, 2, 3])
        self.assertEqual(len(_pixels(Image.new("L", (4, 3)))), 12)

    def test_collapse_repeats_until_stable(self):
        # Two empty stretches separated by a line of content: the second only crosses the
        # height-relative threshold once the first is gone.
        image = Image.new("RGB", (600, 2000), (28, 28, 28))
        draw = ImageDraw.Draw(image)
        draw.rectangle((20, 20, 580, 1980), fill=(6, 6, 6))
        draw.line((40, 60, 500, 60), fill=(220, 220, 220))
        draw.line((40, 1530, 500, 1530), fill=(220, 220, 220))
        fitted, removed = collapse_empty_strips(image)
        self.assertIsNone(scan_image(fitted))
        self.assertGreater(removed, 1300 + 400)

    def test_scan_reports_the_bad_file(self):
        import tempfile

        with tempfile.TemporaryDirectory() as tmp:
            bad = Path(tmp) / "bad.png"
            good = Path(tmp) / "good.png"
            panel_with_strip(600).save(bad)
            panel_with_strip(30).save(good)
            self.assertEqual([hit[0] for hit in scan([bad, good])], [bad])


if __name__ == "__main__":
    unittest.main()
