#!/usr/bin/env python3
"""Find and collapse empty strips in docs captures.

An "empty strip" is a run of image rows that are all (nearly) the same as the row above them: an
output panel sized taller than what it shows, so its interior repeats one row of pixels for
hundreds of rows. The 2026-11-27 `chain_kirigami_solid/cut_plate.png` shipped with ~40% of its
height like that.

Detection is by vertical invariance, not by colour, so it does not care what the panel background
is, and the panel chrome survives: the rows that carry the panel's lower border and resize handle
differ from the band above them and are kept. The faint canvas dot grid outside the panel moves a
row's mean by far less than the tolerance.

Used two ways:

- `public/docs_hooks.py` calls `collapse_empty_strips` on every box/panel capture after `trim`
  (fence opt-out: `fit-panel=false`).
- As a guard, `python tools/capture_strip.py [paths...]` reports published PNGs under
  `public/docs/assets` whose longest strip exceeds the threshold.
"""
from __future__ import annotations

import argparse
import sys
from pathlib import Path

ROW_TOLERANCE = 1.5  # mean absolute per-channel difference between neighbouring rows, 0..255
MIN_STRIP_FRACTION = 0.25  # of image height
ROW_UNIFORM_FRACTION = 0.95  # of a band's row covered by its three commonest colours (panel, canvas, border)
MIN_STRIP_PX = 160
KEEP_PX = 40
# The output-area interior as it composites in a capture (outputareas.css stacks translucent blacks
# over the canvas), measured off cut_plate.png and the numbers panel beside it: (6, 6, 6). A band of
# any other colour is a render's own empty space -- a 3D view's floor, a plot's margin -- and cutting
# rows out of it would distort the picture, so it is not a strip.
PANEL_BACKGROUND = (6, 6, 6)
PANEL_BACKGROUND_TOLERANCE = 6  # rows of the band kept, so the panel still has breathing room


def _pixels(image) -> list:
    """Pixel values as a list, on any Pillow the repo allows (pyproject pins pillow>=10.0.0).

    `get_flattened_data` is the Pillow 12 name and `getdata` is deprecated there; Pillow 10 and
    11 only have `getdata`. Ambient python3 crashed on the newer name.
    """
    flat = getattr(image, "get_flattened_data", None)
    return list(flat() if flat is not None else image.getdata())


def invariant_bands(image, tolerance: float = ROW_TOLERANCE) -> list[tuple[int, int]]:
    """Half-open row ranges [start, end) whose every row matches the row above it."""
    from PIL import Image, ImageChops, ImageStat

    rgb = image.convert("RGB")
    width, height = rgb.size
    if height < 3:
        return []
    # Compare each row with the next one in a single image op.
    upper = rgb.crop((0, 0, width, height - 1))
    lower = rgb.crop((0, 1, width, height))
    diff = ImageChops.difference(upper, lower).convert("L")
    # Squash each row to one pixel: its mean difference.
    row_means = diff.resize((1, height - 1), Image.BOX)
    values = _pixels(row_means)
    bands: list[tuple[int, int]] = []
    start = None
    for y, value in enumerate(values):
        same = value <= tolerance
        if same and start is None:
            start = y
        elif not same and start is not None:
            bands.append((start, y + 1))
            start = None
    if start is not None:
        bands.append((start, height))
    del ImageStat
    refined: list[tuple[int, int]] = []
    for band in bands:
        refined.extend(_empty_rows_inside_panel(rgb, band))
    return refined


def _empty_rows_inside_panel(rgb, band: tuple[int, int], tolerance: int = 10) -> list[tuple[int, int]]:
    """Split a candidate band into the runs of rows where the panel interior carries no ink at all.

    The neighbour-row mean is too blunt on its own: a one-pixel curve on a dark panel moves a row's
    mean by less than the canvas dot grid does. So find the panel interior (first to last pixel of
    the band's commonest colour across its middle row), and inside that span demand zero pixels off the
    background colour. The dot grid lives outside the panel and is not looked at.
    """
    from PIL import Image, ImageChops

    start, end = band
    mid = (start + end) // 2
    row = _pixels(rgb.crop((0, mid, rgb.width, mid + 1)))
    counts: dict[tuple[int, int, int], int] = {}
    for pixel in row:
        counts[pixel[:3]] = counts.get(pixel[:3], 0) + 1
    background = max(counts, key=counts.get)
    if max(abs(a - b) for a, b in zip(background, PANEL_BACKGROUND)) > PANEL_BACKGROUND_TOLERANCE:
        return []
    # The panel spans from the first to the last background-coloured pixel of the row. Not the
    # longest run: a diagonal line splits the interior into two runs and the longer one misses it.
    close = [
        x for x, pixel in enumerate(row)
        if max(abs(a - b) for a, b in zip(pixel[:3], background)) <= tolerance
    ]
    best = (close[0], close[-1] + 1)
    x0, x1 = best[0] + 4, best[1] - 4
    if x1 - x0 < rgb.width * 0.25:
        return []
    region = rgb.crop((x0, start, x1, end))
    diff = ImageChops.difference(region, Image.new("RGB", region.size, background))
    r, g, b = diff.split()
    peak = ImageChops.lighter(ImageChops.lighter(r, g), b).point(lambda v: 255 if v > tolerance else 0)
    inked = _pixels(peak.resize((1, region.height), Image.BOX))
    runs: list[tuple[int, int]] = []
    run = None
    for y, value in enumerate(inked + [255]):
        if value == 0 and run is None:
            run = y
        elif value != 0 and run is not None:
            runs.append((start + run, start + y))
            run = None
    return runs


def strip_threshold(height: int) -> int:
    return max(MIN_STRIP_PX, int(height * MIN_STRIP_FRACTION))


def longest_strip(image) -> tuple[int, int] | None:
    bands = invariant_bands(image)
    if not bands:
        return None
    return max(bands, key=lambda band: band[1] - band[0])


def _collapse_once(image, keep: int = KEEP_PX):
    """Return (new_image, removed_rows). Bands longer than the threshold shrink to `keep` rows.

    Bands touching the top or bottom edge are left alone: those are trim's business, and an edge
    band is often canvas, not a panel interior.
    """
    from PIL import Image

    height = image.height
    limit = strip_threshold(height)
    cuts = [
        (start + keep // 2, end - (keep - keep // 2))
        for start, end in invariant_bands(image)
        if end - start >= limit and start > 0 and end < height
    ]
    if not cuts:
        return image, 0
    pieces = []
    cursor = 0
    for cut_start, cut_end in cuts:
        pieces.append(image.crop((0, cursor, image.width, cut_start)))
        cursor = cut_end
    pieces.append(image.crop((0, cursor, image.width, height)))
    out = Image.new(image.mode, (image.width, sum(p.height for p in pieces)))
    y = 0
    for piece in pieces:
        out.paste(piece, (0, y))
        y += piece.height
    return out, height - out.height


def collapse_empty_strips(image, keep: int = KEEP_PX, max_passes: int = 4):
    """Return (new_image, removed_rows), collapsing until no band qualifies.

    One pass can leave a qualifying band behind: the threshold is a fraction of the height, so once
    the first band is gone a second, shorter one can cross it (remote-ar-fline-triangle.png kept a
    265-row band after its first 486-row collapse).
    """
    total = 0
    for _ in range(max_passes):
        image, removed = _collapse_once(image, keep)
        if not removed:
            break
        total += removed
    return image, total


def scan(paths: list[Path]) -> list[tuple[Path, int, int]]:
    from PIL import Image

    hits = []
    for path in paths:
        try:
            with Image.open(path) as source:
                image = source.copy()
        except Exception:
            continue
        band = longest_strip(image)
        if band is None:
            continue
        start, end = band
        # Same rule as the collapse: interior bands only.
        if end - start >= strip_threshold(image.height) and start > 0 and end < image.height:
            hits.append((path, end - start, image.height))
    return hits


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("paths", nargs="*", type=Path)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[1] / "public/docs/assets")
    parser.add_argument("--quiet", action="store_true", help="print only the count")
    args = parser.parse_args(argv)
    paths = args.paths or sorted(args.root.rglob("*.png"))
    hits = scan(paths)
    if not args.quiet:
        for path, strip, height in sorted(hits, key=lambda h: -h[1] / h[2]):
            print(f"{strip:5d}/{height:5d} rows ({100 * strip / height:4.0f}%)  {path}")
    print(f"{len(hits)} of {len(paths)} PNGs carry an empty interior strip")
    return 1 if hits else 0


if __name__ == "__main__":
    sys.exit(main())
