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
KEEP_PX = 40  # rows of the band kept, so the panel still has breathing room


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
    values = list(row_means.get_flattened_data())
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
    return [band for band in bands if _row_is_flat(rgb, (band[0] + band[1]) // 2)]


def _row_is_flat(rgb, y: int, tolerance: int = 12) -> bool:
    """A panel interior is one colour across most of the row; a sky gradient or a render is not."""
    row = list(rgb.crop((0, y, rgb.width, y + 1)).get_flattened_data())
    counts: dict[tuple[int, int, int], int] = {}
    for pixel in row:
        key = tuple(v // tolerance for v in pixel[:3])
        counts[key] = counts.get(key, 0) + 1
    return sum(sorted(counts.values())[-3:]) >= len(row) * ROW_UNIFORM_FRACTION


def strip_threshold(height: int) -> int:
    return max(MIN_STRIP_PX, int(height * MIN_STRIP_FRACTION))


def longest_strip(image) -> tuple[int, int] | None:
    bands = invariant_bands(image)
    if not bands:
        return None
    return max(bands, key=lambda band: band[1] - band[0])


def collapse_empty_strips(image, keep: int = KEEP_PX):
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
