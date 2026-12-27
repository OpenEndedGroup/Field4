#!/usr/bin/env python3
"""Docs films whose first frame has no picture in it.

A page shows a film's first frame as its poster, so a film that starts before its box has drawn shows an empty
panel until it is played. This compares the first frame of every box and window film with the one a second later,
in 12-pixel tiles. Among the tiles that changed, it counts those that show something: a film whose picture was still
to come has almost none in its first frame. What does not change, such as a slider or a channel's name, is not
counted.

A film of something that grows from nothing also opens empty; `OPENS_EMPTY` names those, with the reason.

    uv run --project . --group docs python tools/check_film_openings.py [--all] [--sheet DIR] [page.md ...]

`--all` lists every film with its score. `--sheet` writes contact sheets of the frames compared, which is how to
judge a film: a low score only says where to look. The whole of the docs take about twenty seconds.
"""

from __future__ import annotations

import argparse
import io
import re
import shutil
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import check_video_clocks  # noqa: E402

docs_hooks, DOCS = check_video_clocks.docs_hooks, check_video_clocks.DOCS

TILE = 12
CHANGED = 20  # grey levels a tile's most different pixel must move by
CONTRAST = 30  # grey levels between a tile's darkest and lightest pixel for it to show something
VIEWER_CONTRAST = 80  # the same in a film with a 3D view, which draws a faint grid while it waits for its scene
EMPTY_BELOW = 0.2
VIEWER_EMPTY_BELOW = 0.3

THREE = re.compile(r"(?<![\w.])three\b")
CONTROLS = re.compile(r"(?<![\w.])(?:controlGroup|slider|button|checkbox|dropdown|colorPicker)\b")
CHANNEL = re.compile(r'(?<![\w.])(?:display|lines|three|markdown)\(\s*"([^"$]+)"')

# Films that rightly open on an empty panel: asset under public/docs/assets -> why.
OPENS_EMPTY: dict[str, str] = {}


@dataclass
class Film:
    page: Path
    line: int
    asset: str
    path: Path
    three: bool
    controls: bool
    named_channels: bool  # beside `main`: a caption or a second picture

    @property
    def several_panels(self) -> bool:
        return self.three or self.controls or self.named_channels


def films(pages: list[Path]) -> list[Film]:
    """The box and window films of `pages`. Editor, `ui` and native-window films open on something else."""
    found = []
    for page in pages:
        for line, _, options, body in check_video_clocks.video_fences(page.read_text(encoding="utf-8"), page):
            if docs_hooks.effective_capture_mode(options) not in ("box", "window"):
                continue
            code = check_video_clocks.filmed_code(body, options, page)
            bare = docs_hooks.KOTLIN_STRING_OR_COMMENT_RE.sub(" ", code)
            channels = set(CHANNEL.findall(code)) | ({options.wait_output_channel} if options.wait_output_channel else set())
            found.append(Film(
                page, line, options.video.removeprefix("assets/"), docs_hooks.resolve_output_path(page, options.video),
                bool(THREE.search(bare)), bool(CONTROLS.search(bare)), bool(channels - {"main"})))
    return found


def frame_at(film: Path, seconds: float):
    """The frame `seconds` into `film` as an image, or None past its end."""
    from PIL import Image

    ffmpeg = shutil.which("ffmpeg")
    if ffmpeg is None:
        raise RuntimeError("check_film_openings needs ffmpeg on PATH")
    done = subprocess.run(
        [ffmpeg, "-nostdin", "-v", "error", "-ss", str(seconds), "-i", str(film), "-frames:v", "1",
         "-f", "image2pipe", "-c:v", "png", "-"], capture_output=True)
    return Image.open(io.BytesIO(done.stdout)).convert("RGB") if done.stdout else None


def opening_score(first, later, contrast: int = CONTRAST) -> float:
    """How much of the picture that `later` shows was there in `first`: near 0 if it had not arrived, about 1 if it had."""
    from PIL import ImageChops

    a, b = first.convert("L"), later.convert("L")
    difference = ImageChops.difference(a, b)

    def contrast_in(image, tile) -> int:
        low, high = image.crop(tile).getextrema()
        return high - low

    then = now = 0
    for y in range(0, a.height - TILE + 1, TILE):
        for x in range(0, a.width - TILE + 1, TILE):
            tile = (x, y, x + TILE, y + TILE)
            if difference.crop(tile).getextrema()[1] > CHANGED:
                then += contrast_in(a, tile) > contrast
                now += contrast_in(b, tile) > contrast
    return then / now if now else 1.0


def score(film: Film) -> tuple[float, bool]:
    """The film's score and whether it opens without its picture."""
    first = frame_at(film.path, 0)
    if first is None:
        raise RuntimeError(f"{film.path} has no frames")
    later = frame_at(film.path, 1.0) or first
    value = opening_score(first, later)
    if film.three and value >= EMPTY_BELOW:
        value = opening_score(first, later, VIEWER_CONTRAST)
        return value, value < VIEWER_EMPTY_BELOW
    return value, value < EMPTY_BELOW


def write_sheets(scored: list[tuple[Film, float, bool]], directory: Path) -> None:
    """Contact sheets, twelve films each: the first frame beside the one a second later."""
    from PIL import Image, ImageDraw

    directory.mkdir(parents=True, exist_ok=True)
    width, height, per_sheet = 380, 250, 12
    for start in range(0, len(scored), per_sheet):
        sheet = Image.new("RGB", (width * 4 + 20, (height + 16) * per_sheet // 2), "#a0a")
        draw = ImageDraw.Draw(sheet)
        for k, (film, value, _) in enumerate(scored[start:start + per_sheet]):
            x, y = (k % 2) * (width * 2 + 20), (k // 2) * (height + 16)
            draw.text((x + 2, y + 2), f"{value:.2f} {film.asset}", fill="white")
            for j, seconds in enumerate((0, 1.0)):
                frame = frame_at(film.path, seconds)
                if frame is not None:
                    frame.thumbnail((width - 4, height - 2))
                    sheet.paste(frame, (x + j * width, y + 15))
        sheet.save(directory / f"openings-{start // per_sheet:02d}.png")


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("pages", nargs="*", type=Path)
    parser.add_argument("--all", action="store_true", help="list every film, not only those that open empty")
    parser.add_argument("--sheet", type=Path, help="write contact sheets of the compared frames here")
    args = parser.parse_args(argv)
    found = films([page.resolve() for page in args.pages] or sorted(DOCS.rglob("*.md")))
    with ThreadPoolExecutor(8) as pool:
        scored = sorted(((film, *result) for film, result in zip(found, pool.map(score, found))), key=lambda row: row[1])
    unexplained = [row for row in scored if row[2] and row[0].asset not in OPENS_EMPTY]
    for film, value, empty in scored if args.all else unexplained:
        kinds = [name for name, has in (("3D", film.three), ("controls", film.controls), ("channels", film.named_channels)) if has]
        verdict = "fine" if not empty else "opens empty" if film.asset not in OPENS_EMPTY else "opens empty, as it should"
        print(f"{value:.2f}  {verdict:<12} {film.page.name}:{film.line} {film.asset}" + (f"  ({', '.join(kinds)})" if kinds else ""))
    if args.sheet:
        write_sheets(scored, args.sheet)
    several = [row for row in scored if row[0].several_panels]
    print(f"check_film_openings: {len(unexplained)} of {len(scored)} films open without their picture; "
          f"{sum(row in unexplained for row in several)} of the {len(several)} with a 3D view, controls or a named channel")
    return 1 if unexplained else 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
