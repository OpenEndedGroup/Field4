#!/usr/bin/env python3
"""Lint: every asset a *published* docs page references must be committed to git.

A docs page can point at an image/video that exists in a warm working tree but was
never ``git add``-ed — a ``diffstatic_runner`` capture that the docs build regenerated,
or a hand-placed hero/still. It renders fine locally and 404s on a clean checkout or in
CI. This script catches that class before it merges.

Scope
-----
By default only pages listed in ``public/zensical.yml`` ``nav:`` are checked — that is
what actually ships. Unpublished POC pages (e.g. ``diff-player.md``) and ``dev_docs``
are skipped. Pass ``--all`` to scan every markdown file under the docs root.

Resolution
----------
References are resolved the way Zensical serves the site, checked against the *source*
tree:

* markdown-processed refs (``screenshot=``, ``poster=``, ``![](...)``, ``<img src>``)
  are relative to the source page's directory;
* raw-HTML refs in a pretty-URL site can carry a leading ``../`` to climb out of the
  page's own URL directory (page served at ``/foo/`` → ``../assets`` = ``/assets``).

So an asset is satisfied if it is git-tracked at *either* resolution. Only assets that
are untracked at both are reported (whether they are absent or merely unstaged — both
break a clean checkout).

Placeholder captures
--------------------
Being committed is necessary but not sufficient: a capture harness that cannot run its
capture may write a *stand-in* image, and a stand-in is a perfectly valid PNG that git
tracks and the page renders. Four figures on ``ray_tracing_examples.md`` shipped that way
for seven weeks -- identical "Ray Tracing / Not Available" cards under a page claiming
every image on it was rendered by Field. So this script also looks at pixels, and rejects
a shipped figure that matches a known placeholder card.

(A capture can also fail to a *black* frame, a different failure with different tells,
not detected here; see ``dev_docs/DOCS_RUNNER_GPU_CAPTURES.md``.)

No placeholder exceptions remain. A docs build can reuse the committed real captures when
its device cannot regenerate them; it must never replace them with an availability card.

Exit status is non-zero when any published page references an untracked asset, or ships an
unexpected placeholder in place of a real capture, so this can gate a merge or run at the
end of a docs build.
"""
from __future__ import annotations

import argparse
import os
import re
import subprocess
import sys
import zlib
from pathlib import Path, PurePosixPath

ASSET_EXTS = (".png", ".svg", ".jpg", ".jpeg", ".gif", ".webp", ".avif", ".mp4", ".webm", ".wav")

# Attribute-style refs (runner-fence headers + raw HTML). Covers runner capture
# outputs (`screenshot=` PNGs, `video=` MP4s, `audio=` WAVs) and HTML `src=`/`poster=`.
# Note this does NOT match `source-image=` (a local /tmp input to the runner, not a
# shipped asset): none of these tokens appears as `…=` inside "source-image".
ATTR_REF = re.compile(r'(?:screenshot|video|audio|poster|src)\s*=\s*"([^"]+)"')
MD_IMG = re.compile(r'!\[[^\]]*\]\(\s*([^)\s]+)')
EXTERNAL = ("http://", "https://", "data:", "mailto:", "#")


def git(repo: Path, *args: str) -> str:
    return subprocess.run(["git", "-C", str(repo), *args], capture_output=True, text=True).stdout


def repo_root() -> Path:
    top = git(Path.cwd(), "rev-parse", "--show-toplevel").strip()
    return Path(top) if top else Path.cwd()


def nav_pages(config_yml: Path) -> set[str]:
    """Collect every `*.md` path listed under the config `nav:` block (relative to docs_dir)."""
    pages: set[str] = set()
    if not config_yml.exists():
        return pages
    in_nav = False
    for line in config_yml.read_text(encoding="utf-8").splitlines():
        if re.match(r"^nav:\s*$", line):
            in_nav = True
            continue
        if in_nav:
            # A new top-level key (non-indented, non-comment) ends the nav block.
            if line and not line[0].isspace() and not line.startswith("#"):
                break
            pages.update(re.findall(r"([\w./-]+\.md)", line))
    return pages


def extract_refs(text: str) -> list[str]:
    return ATTR_REF.findall(text) + MD_IMG.findall(text)


def resolve_candidates(page: Path, ref: str) -> list[Path]:
    """Filesystem candidates for `ref` on `page`, covering both resolution conventions."""
    clean = ref.split("#")[0].split("?")[0].strip()
    if clean.startswith("/"):
        # site-absolute — resolved against the docs root by the caller via `../` walk-up;
        # treated here as relative to the page dir after stripping the leading slash.
        clean = clean.lstrip("/")
    # A: markdown semantics — relative to the source page's directory.
    # B: pretty-URL semantics — page served one level deep (/<stem>/), so a leading
    #    `../` climbs back to the page dir; model that by nesting under the stem.
    return [
        (page.parent / clean).resolve(),
        (page.parent / page.stem / clean).resolve(),
    ]



# ── Placeholder-capture detection ───────────────────────────────────────────────────────
#
# `RayTracingDocsHarness.writeNotSupportedPlaceholder` (removed 2026-08-30) drew a 512x512
# card whenever the device had no VK_KHR_ray_tracing_pipeline: background #1a1a22, a 32px
# grid in #444455, and three centred lines of monospace text in #8888aa. Those three
# colours account for 99.2% of the pixels in each of the four cards it committed; glyph
# antialiasing is the remainder.
#
# The harness no longer writes cards, but the detector stays: it is what makes the failure
# mode *unrepeatable* by any future harness that reaches for the same convenience, and it
# prevents a future regression back to availability cards.
PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
PLACEHOLDER_PALETTE = ((0x1A, 0x1A, 0x22), (0x44, 0x44, 0x55), (0x88, 0x88, 0xAA))
PLACEHOLDER_TOLERANCE = 6          # per channel, to absorb antialiased glyph edges
PLACEHOLDER_MIN_COVERAGE = 0.97    # measured: 0.992 on all four committed cards
PLACEHOLDER_GRID_PITCH = 32
PLACEHOLDER_MIN_GRID_LINE = 0.80   # a grid column/row is mostly grid-coloured
# Decoding is pure Python, so it is spent only on card-sized images. The card is exactly
# 512x512; a hero image or a wide screenshot is not a candidate and is not decoded.
PLACEHOLDER_MAX_PIXELS = 512 * 512


def png_header(data: bytes) -> tuple[int, int, int, int, int] | None:
    """`(width, height, bit_depth, colour_type, interlace)` from IHDR, or None if not a PNG."""
    if not data.startswith(PNG_SIGNATURE) or len(data) < 33:
        return None
    if data[12:16] != b"IHDR":
        return None
    width, height = int.from_bytes(data[16:20], "big"), int.from_bytes(data[20:24], "big")
    return width, height, data[24], data[25], data[28]


def decode_png_rgb(data: bytes) -> tuple[int, int, list[bytes]] | None:
    """Decode 8-bit non-interlaced truecolour PNG to a flat list of RGB triples.

    Returns None for anything else -- 16-bit, palette, greyscale, interlaced, corrupt. That
    is the safe direction for a guard: an image this cannot read is reported as "not a
    placeholder" rather than guessed at, and the card is always 8-bit RGBA from ImageIO.
    """
    header = png_header(data)
    if header is None:
        return None
    width, height, depth, colour, interlace = header
    if depth != 8 or colour not in (2, 6) or interlace != 0:
        return None
    if width * height > PLACEHOLDER_MAX_PIXELS or width == 0 or height == 0:
        return None

    idat = bytearray()
    pos = 8
    while pos + 8 <= len(data):
        length = int.from_bytes(data[pos:pos + 4], "big")
        kind = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        if kind == b"IDAT":
            idat += body
        elif kind == b"IEND":
            break
        pos += 12 + length
    if not idat:
        return None
    try:
        raw = zlib.decompress(bytes(idat))
    except zlib.error:
        return None

    bpp = 3 if colour == 2 else 4
    stride = width * bpp
    if len(raw) < height * (stride + 1):
        return None

    pixels: list[bytes] = []
    prev = bytearray(stride)
    pos = 0
    for _ in range(height):
        filter_type = raw[pos]
        pos += 1
        line = bytearray(raw[pos:pos + stride])
        pos += stride
        if filter_type == 1:
            for i in range(bpp, stride):
                line[i] = (line[i] + line[i - bpp]) & 0xFF
        elif filter_type == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif filter_type == 3:
            for i in range(stride):
                left = line[i - bpp] if i >= bpp else 0
                line[i] = (line[i] + ((left + prev[i]) >> 1)) & 0xFF
        elif filter_type == 4:
            for i in range(stride):
                a = line[i - bpp] if i >= bpp else 0
                b = prev[i]
                c = prev[i - bpp] if i >= bpp else 0
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                predictor = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + predictor) & 0xFF
        elif filter_type != 0:
            return None
        pixels.extend(bytes(line[i:i + 3]) for i in range(0, stride, bpp))
        prev = line
    return width, height, pixels


def _palette_neighbourhood() -> set[bytes]:
    """Every colour within `PLACEHOLDER_TOLERANCE` per channel of a palette entry."""
    span = range(-PLACEHOLDER_TOLERANCE, PLACEHOLDER_TOLERANCE + 1)
    near: set[bytes] = set()
    for r, g, b in PLACEHOLDER_PALETTE:
        for dr in span:
            for dg in span:
                for db in span:
                    rr, gg, bb = r + dr, g + dg, b + db
                    if 0 <= rr <= 255 and 0 <= gg <= 255 and 0 <= bb <= 255:
                        near.add(bytes((rr, gg, bb)))
    return near


_PALETTE_NEAR = _palette_neighbourhood()


def placeholder_report(path: Path) -> tuple[float, float] | None:
    """`(palette_coverage, grid_line_score)` for a decodable candidate, else None."""
    try:
        data = path.read_bytes()
    except OSError:
        return None
    decoded = decode_png_rgb(data)
    if decoded is None:
        return None
    width, height, pixels = decoded

    coverage = sum(1 for px in pixels if px in _PALETTE_NEAR) / len(pixels)

    # The grid is the structural half of the fingerprint: a flat dark image can drift near
    # this palette by accident, but not with a #444455 rule every 32px in both directions.
    grid = bytes(PLACEHOLDER_PALETTE[1])
    lines: list[float] = []
    for x in range(0, width, PLACEHOLDER_GRID_PITCH):
        column = [pixels[y * width + x] for y in range(height)]
        lines.append(sum(1 for px in column if px == grid) / len(column))
    for y in range(0, height, PLACEHOLDER_GRID_PITCH):
        row = pixels[y * width:(y + 1) * width]
        lines.append(sum(1 for px in row if px == grid) / len(row))
    grid_score = min(lines) if lines else 0.0
    return coverage, grid_score


def looks_like_placeholder_card(path: Path) -> bool:
    """True when `path` is a "capture unavailable" card rather than a real capture."""
    report = placeholder_report(path)
    if report is None:
        return False
    coverage, grid_score = report
    return coverage >= PLACEHOLDER_MIN_COVERAGE and grid_score >= PLACEHOLDER_MIN_GRID_LINE


# The four historical RT cards were replaced by verified NVIDIA captures on 2026-09-24.
# Keep detection and stale-exception checking; no published placeholder is currently allowed.
KNOWN_PLACEHOLDERS: set[str] = set()


def stale_placeholder_exceptions(root: Path) -> list[str]:
    """Entries in `KNOWN_PLACEHOLDERS` whose figure is no longer a placeholder."""
    stale = []
    for entry in sorted(KNOWN_PLACEHOLDERS):
        path = root / entry
        if not path.is_file() or not looks_like_placeholder_card(path):
            stale.append(entry)
    return stale


# An alt string describing Kotlin code contains braces -- `petri_nets.md:143` describes
# `.every(4) { it.fast(2) }` -- and a `[^}]*` block cut at the first `}`, dropping
# `embed=true` off the end and reporting a perfectly good embedded figure as an orphaned
# capture fence. `docs_hooks` never had the bug: it splits the opener on the fence name
# and flattens every brace to a space.
#
# Two branches fixed this independently and the merge had to pick one. This is the
# quote-aware form: a brace is allowed inside a quoted value and ends the block outside
# one, which is what the attribute grammar actually means. The other was
# `\{(.*)\}\s*$` with re.M -- greedy to the last brace on the line -- which agrees on
# every fence in the tree but also swallows anything after the block. `tools/docs_voice/
# alt_text.py` and `double_published.py` carry that greedy form for the same bug.
DIFFSTATIC_FENCE = re.compile(r'```diffstatic_runner \{((?:[^{}"\n]|"(?:\\.|[^"\\])*")*)\}')
FENCE_ASSET = re.compile(r'(?:screenshot|video|audio)="([^"]+)"')


def orphaned_capture_fences(text: str) -> list[str]:
    """Assets a fence generates that the page then shows nowhere.

    `embed` defaults to FALSE in `public/docs_hooks.py`, and the `<img>`/`<video>` is only emitted
    when it is true. So a fence declaring `screenshot="..."` without `embed=true` runs its code,
    spends the capture budget, writes the PNG -- and the reader sees nothing. That is invisible from
    either end: the asset exists on disk so the tracked-asset check above is happy, and the page
    renders without error. It shipped on two whole pages (`rectsl_inverse_animation`, `manifold`)
    plus three stragglers before anyone opened them and noticed the code had no pictures.

    Referencing the asset by hand instead -- an ordinary `![](...)` line -- is a legitimate second
    convention and is not reported.
    """
    shown = set(re.findall(r"!\[[^\]]*\]\(([^)]+)\)", text)) | set(re.findall(r'src="([^"]+)"', text))
    shown_names = {PurePosixPath(r.strip()).name for r in shown}
    orphans: list[str] = []
    for match in DIFFSTATIC_FENCE.finditer(text):
        attrs = match.group(1)
        asset = FENCE_ASSET.search(attrs)
        if asset is None or "embed=" in attrs:
            continue
        path = asset.group(1).strip()
        if path in shown or PurePosixPath(path).name in shown_names:
            continue
        orphans.append(path)
    return orphans


# ---------------------------------------------------------------------------------------------
# Size budget
#
# A committed docs asset is downloaded by every reader of its page and by every clone. On
# 2026-11-05 the GPU Physarum figure had to be recaptured 2.6 MB -> 0.9 MB (6291b6ff9) after it
# landed, because nothing said how big a figure may be. Measured on 2026-11-06 over the 1716
# tracked PNGs under public/docs/assets: median 0.30 MB and 1920x1080, p90 1.15 MB, p95 1.9 MB,
# max 47.9 MB (a 6528x3672 path-tracing still). Over the 217 videos: median 0.46 MB, p90 4.7 MB.
#
# The budget sits just above p95 so it catches the tail, not the ordinary capture: a PNG over
# 2 MiB *or* over 4K UHD's pixel count, a video (mp4/webm/gif) over 4 MiB. Today's offenders are
# grandfathered by exact path in BUDGET_REGISTER, enforced both ways like the expected-failure
# registers: an unlisted offender fails, a listed asset that now fits (or is gone) fails until its
# entry is deleted, and a listed asset may not grow past the size it was registered at. No
# wildcards. The fix for a new offender is a smaller capture, not an entry: `max-width=` on the
# docs fence (public/docs_hooks.py) downscales any capture, a native-window one included.
PNG_BUDGET_BYTES = 2 * 1024 * 1024
PNG_BUDGET_PIXELS = 3840 * 2160
VIDEO_BUDGET_BYTES = 4 * 1024 * 1024
VIDEO_EXTS = (".mp4", ".webm", ".gif")
BUDGET_ROOT = "public/docs/assets"
# Published box outputs (one self-contained HTML file per output channel, written by
# tools/docs_publications.py) are downloaded by every reader of a publication page too, and until
# 2026-11-29 no budget saw them: the vector scenes page published 7.85 MB of SVG unseen. Measured
# then over the 1017 tracked outputs: median 0.40 MB, p90 1.2 MB, p95 3.1 MB, max 20.5 MB. The same
# rule as for PNGs: just above p95, today's offenders registered by exact path. Unlike a PNG, an
# output is regenerated by every publication refresh, so `prune_fitting_outputs` (called by the
# refresh) deletes the entry of an output that now fits instead of leaving the guard to fail on it.
PUBLICATION_ROOT = BUDGET_ROOT + "/web_publications"
PUBLICATION_OUTPUT_BUDGET_BYTES = 4 * 1024 * 1024
BUDGET_REGISTER = "dev_docs/testing/doc_asset_budget_exceptions.json"


def is_publication_output(path: str | Path) -> bool:
    """A published box output: `web_publications/<page>/outputs/<n>.html`."""
    parts = Path(path).parts
    return (len(parts) >= 3 and parts[-2] == "outputs" and parts[-1].lower().endswith(".html")
            and "web_publications" in parts[:-3])


def asset_measure(path: Path) -> dict | None:
    """`{"bytes": n}` plus `width`/`height` for a real PNG; None for a file the budget ignores."""
    name = path.name.lower()
    if is_publication_output(path) and path.is_file():
        return {"bytes": path.stat().st_size}
    if not name.endswith((".png",) + VIDEO_EXTS) or not path.is_file():
        return None
    measure = {"bytes": path.stat().st_size}
    if name.endswith(".png"):
        with path.open("rb") as handle:
            header = png_header(handle.read(33))
        if header is not None:
            measure["width"], measure["height"] = header[0], header[1]
    return measure


def over_budget(path: str, measure: dict) -> list[str]:
    """Why `measure` breaks the budget (empty: it fits)."""
    reasons = []
    if is_publication_output(path):
        if measure["bytes"] > PUBLICATION_OUTPUT_BUDGET_BYTES:
            reasons.append(f"{measure['bytes'] / 1e6:.2f} MB > "
                           f"{PUBLICATION_OUTPUT_BUDGET_BYTES / 1e6:.2f} MB published output")
    elif path.lower().endswith(".png"):
        if measure["bytes"] > PNG_BUDGET_BYTES:
            reasons.append(f"{measure['bytes'] / 1e6:.2f} MB > {PNG_BUDGET_BYTES / 1e6:.2f} MB")
        pixels = measure.get("width", 0) * measure.get("height", 0)
        if pixels > PNG_BUDGET_PIXELS:
            reasons.append(f"{measure['width']}x{measure['height']} = {pixels / 1e6:.1f} Mpx > "
                           f"{PNG_BUDGET_PIXELS / 1e6:.1f} Mpx")
    elif measure["bytes"] > VIDEO_BUDGET_BYTES:
        reasons.append(f"{measure['bytes'] / 1e6:.2f} MB > {VIDEO_BUDGET_BYTES / 1e6:.2f} MB")
    return reasons


def load_budget_register(root: Path) -> dict[str, dict]:
    import json

    path = root / BUDGET_REGISTER
    if not path.is_file():
        return {}
    return json.loads(path.read_text(encoding="utf-8")).get("assets", {})


def prune_fitting_outputs(root: Path, page_dirs: list[Path] | None = None) -> list[str]:
    """Delete register entries for published outputs that are gone or fit; returns the paths.

    The publication refresh calls this after it rewrites pages, so the register it would otherwise
    leave stale stays true. PNG and video entries are untouched: those are recaptured by hand.
    """
    import json

    path = root / BUDGET_REGISTER
    if not path.is_file():
        return []
    data = json.loads(path.read_text(encoding="utf-8"))
    assets = data.get("assets", {})
    prefixes = None if page_dirs is None else [p.resolve().relative_to(root.resolve()).as_posix() + "/"
                                                for p in page_dirs]
    removed = []
    for rel in sorted(assets):
        if not is_publication_output(rel) or (prefixes is not None and not any(rel.startswith(p) for p in prefixes)):
            continue
        measure = asset_measure(root / rel)
        if measure is None or not over_budget(rel, measure):
            removed.append(rel)
            del assets[rel]
    if removed:
        path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")
    return removed


def budget_problems(root: Path, tracked: set[str] | None = None,
                    register: dict[str, dict] | None = None) -> tuple[list[str], list[str]]:
    """`(offenders, register_errors)` for the tracked assets under BUDGET_ROOT.

    An offender is an asset over budget and not registered, or registered and grown past its
    entry. A register error is an entry with a wildcard, for a missing asset, or for one that fits.
    """
    if tracked is None:
        tracked = set(git(root, "ls-files", "-z", "--", BUDGET_ROOT).split("\0"))
    if register is None:
        register = load_budget_register(root)
    offenders: list[str] = []
    errors: list[str] = []
    for rel in sorted(p for p in tracked if p.startswith(BUDGET_ROOT + "/")):
        measure = asset_measure(root / rel)
        if measure is None:
            continue
        reasons = over_budget(rel, measure)
        entry = register.get(rel)
        if reasons and entry is None:
            offenders.append(f"{rel}: {'; '.join(reasons)}")
        elif entry is not None and reasons:
            grew = [k for k in ("bytes", "width", "height") if measure.get(k, 0) > entry.get(k, 0)]
            if grew:
                offenders.append(f"{rel}: grew past its {BUDGET_REGISTER} entry "
                                 f"({', '.join(f'{k} {entry.get(k, 0)} -> {measure[k]}' for k in grew)})")
    for rel in sorted(register):
        if any(ch in rel for ch in "*?["):
            errors.append(f"{rel}: wildcards are not allowed; name each asset")
            continue
        if rel not in tracked or not (root / rel).is_file():
            errors.append(f"{rel}: registered but not a tracked asset any more; delete the entry")
            continue
        measure = asset_measure(root / rel)
        if measure is None:
            errors.append(f"{rel}: not a PNG, video or published output; the budget does not cover it; "
                          "delete the entry")
        elif not over_budget(rel, measure):
            errors.append(f"{rel}: fits the budget now ({measure['bytes']} bytes); delete the entry")
    return offenders, errors


def report_budget(root: Path) -> bool:
    """Print the budget verdict; True when it holds."""
    offenders, errors = budget_problems(root)
    if offenders:
        print(f"\nFAIL — {len(offenders)} docs asset(s) over the size budget "
              f"(PNG {PNG_BUDGET_BYTES // 1048576} MiB / {PNG_BUDGET_PIXELS / 1e6:.1f} Mpx, "
              f"video {VIDEO_BUDGET_BYTES // 1048576} MiB, published output "
              f"{PUBLICATION_OUTPUT_BUDGET_BYTES // 1048576} MiB):\n")
        for line in offenders:
            print(f"  {line}")
        print("\nFix: recapture smaller. On a docs fence, `max-width=1600` downscales the capture "
              "(native-window included) before it is written; a coarser render target, a tighter "
              "`clip=`/`trim=true`, or a shorter/lower-bitrate video also work. Do not hand-resize a "
              f"capture, and do not add an entry to {BUDGET_REGISTER} for a new asset. A published "
              "output shrinks by drawing less: fewer SVG elements (merge or decimate geometry, a "
              "coarser mesh) or a raster figure instead of tens of thousands of paths.")
    if errors:
        print(f"\nFAIL — {len(errors)} stale or invalid {BUDGET_REGISTER} entr(y/ies):\n")
        for line in errors:
            print(f"  {line}")
    if not offenders and not errors:
        print(f"OK — every docs PNG, video and published output under {BUDGET_ROOT} fits the size budget or is registered.")
    return not offenders and not errors


# ── Hand-added images (judge backlog N1112-1) ──────────────────────────────────────────────
#
# A figure on a docs page is *owned* when a runner fence declares it (`screenshot=`, `video=`,
# `poster=` -- this also covers retained `capture-profile=` assets, which are declared the same
# way): the docs build regenerates it from real code. A plain `![](x.png)` / `<img src>` whose
# file no fence declares is a hand-placed image. Deliberate hand screenshots stay (Marc: keep
# them), so this is a ratchet, not a ban: every unowned image that existed on 2026-11-12 is
# listed in HAND_IMAGE_REGISTER, a NEW unowned image fails until it is either produced by a runner
# fence or added to the register on purpose, and a register entry whose image is gone (or now
# owned) fails too, so the list only shrinks by deletion.
HAND_IMAGE_REGISTER = "dev_docs/testing/doc_hand_images.json"
HAND_IMAGE_EXTS = (".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".avif")
OWNING_ATTR = re.compile(r'(?:screenshot|video|poster)\s*=\s*"([^"]+)"')
HTML_IMG = re.compile(r'<img[^>]*?\ssrc\s*=\s*"([^"]+)"')
HAND_IMAGE_FLOOR = 1000  # owned figures found on 2026-11-12: 1,596. Fewer means a broken scan.


def _docs_asset(docs_root: Path, page: Path, ref: str) -> str | None:
    clean = ref.split("#")[0].split("?")[0].strip().lstrip("/")
    for cand in (page.parent / clean, page.parent / page.stem / clean, docs_root / clean):
        cand = cand.resolve()
        if cand.is_file() and docs_root in cand.parents:
            return cand.relative_to(docs_root).as_posix()
    return None


def hand_images(docs_root: Path) -> tuple[dict[str, list[str]], int]:
    """`({asset: [pages]}, owned_count)` for every shown image no runner fence declares."""
    docs_root = docs_root.resolve()
    pages = sorted(docs_root.rglob("*.md"))
    texts = {p: p.read_text(encoding="utf-8", errors="ignore") for p in pages}
    owned = {a for p, t in texts.items() for r in OWNING_ATTR.findall(t)
             if (a := _docs_asset(docs_root, p, r))}
    unowned: dict[str, list[str]] = {}
    for p, t in texts.items():
        for r in MD_IMG.findall(t) + HTML_IMG.findall(t):
            r = r.strip("<>")
            if r.startswith(EXTERNAL) or not r.lower().endswith(HAND_IMAGE_EXTS):
                continue
            a = _docs_asset(docs_root, p, r)
            if a and a not in owned:
                unowned.setdefault(a, [])
                page = p.relative_to(docs_root).as_posix()
                if page not in unowned[a]:
                    unowned[a].append(page)
    return unowned, len(owned)


def load_hand_image_register(root: Path) -> list[str]:
    import json

    path = root / HAND_IMAGE_REGISTER
    return json.loads(path.read_text(encoding="utf-8"))["images"] if path.is_file() else []


def hand_image_problems(root: Path, docs_root: Path | None = None,
                        register: list[str] | None = None, floor: int = HAND_IMAGE_FLOOR) -> list[str]:
    docs_root = docs_root or root / "public" / "docs"
    unowned, owned = hand_images(docs_root)
    register = load_hand_image_register(root) if register is None else register
    problems = []
    if owned < floor:
        problems.append(f"only {owned} runner-owned figure(s) found (floor {floor}): the scan is broken")
    for asset in sorted(set(unowned) - set(register)):
        problems.append(f"NEW hand-added image {asset} (on {', '.join(unowned[asset])}): no runner "
                        "fence declares it. Produce it with a runner fence (screenshot=/video=), or, "
                        f"if it is a deliberate hand screenshot, add it to {HAND_IMAGE_REGISTER}.")
    for asset in sorted(set(register) - set(unowned)):
        problems.append(f"STALE {HAND_IMAGE_REGISTER} entry {asset}: no page shows it as a hand "
                        "image any more (removed, or now runner-owned). Delete the entry.")
    return problems


def report_hand_images(root: Path) -> bool:
    problems = hand_image_problems(root)
    for line in problems:
        print(f"FAIL -- {line}")
    if not problems:
        print(f"hand images: {len(load_hand_image_register(root))} registered, no new ones")
    return not problems


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--docs-root", default="public/docs", help="Docs directory (default: public/docs).")
    parser.add_argument("--config", default="public/zensical.yml", help="Zensical config for the nav (default: public/zensical.yml).")
    parser.add_argument("--all", action="store_true", help="Scan every *.md under the docs root, not just nav pages.")
    parser.add_argument("--ignore", action="append", default=[], metavar="PAGE",
                        help="Docs-root-relative page path to skip (repeatable).")
    parser.add_argument("--budget-only", action="store_true",
                        help="Check only the size budget of tracked PNGs, videos and published outputs (fast; the landing guard).")
    parser.add_argument("--hand-images-only", action="store_true",
                        help="Check only that no new unowned (hand-added) image appeared (fast).")
    parser.add_argument("--write-hand-image-register", action="store_true",
                        help="Rewrite the hand-image register to the current tree (deliberate additions only).")
    args = parser.parse_args()

    root = repo_root()
    if args.write_hand_image_register:
        import json
        unowned, _ = hand_images(root / "public" / "docs")
        (root / HAND_IMAGE_REGISTER).write_text(json.dumps(
            {"_comment": "Deliberate hand-placed docs images (no runner fence owns them). "
                         "Ratchet: tools/check_doc_assets.py fails on an unlisted one and on a stale entry.",
             "images": sorted(unowned)}, indent=1) + "\n", encoding="utf-8")
        print(f"wrote {len(unowned)} entries to {HAND_IMAGE_REGISTER}")
        return 0
    if args.hand_images_only:
        return 0 if report_hand_images(root) else 1
    if args.budget_only:
        return 0 if report_budget(root) else 1
    docs_root = (root / args.docs_root).resolve()
    if not docs_root.is_dir():
        print(f"error: docs root {docs_root} not found", file=sys.stderr)
        return 2

    tracked = {line for line in git(root, "ls-files").splitlines()}
    ignore = set(args.ignore)

    if args.all:
        pages = sorted(docs_root.rglob("*.md"))
    else:
        nav = nav_pages(root / args.config)
        pages = sorted(docs_root / p for p in nav if (docs_root / p).exists())

    def rel(p: Path) -> str | None:
        try:
            return p.relative_to(root).as_posix()
        except ValueError:
            return None

    problems: list[tuple[str, str, str]] = []
    orphans: list[tuple[str, str]] = []
    fakes: list[tuple[str, str, str]] = []
    known_fakes: list[tuple[str, str, str]] = []
    checked_pages = 0
    checked_refs = 0
    for page in pages:
        page_rel = rel(page)
        if page_rel is None or page.relative_to(docs_root).as_posix() in ignore:
            continue
        checked_pages += 1
        page_text = page.read_text(encoding="utf-8", errors="ignore")
        for asset in orphaned_capture_fences(page_text):
            orphans.append((page_rel, asset))
        for ref in extract_refs(page.read_text(encoding="utf-8", errors="ignore")):
            r = ref.strip()
            if not r or r.startswith(EXTERNAL) or not r.lower().endswith(ASSET_EXTS):
                continue
            checked_refs += 1
            candidates = resolve_candidates(page, r)
            cand_rels = [c for c in (rel(c) for c in candidates) if c is not None]
            if any(cr in tracked for cr in cand_rels):
                shipped = next((c for c in candidates if c.is_file()), None)
                if shipped is not None and looks_like_placeholder_card(shipped):
                    asset_rel = rel(shipped) or r
                    bucket = known_fakes if asset_rel in KNOWN_PLACEHOLDERS else fakes
                    bucket.append((page_rel, r, asset_rel))
                continue
            on_disk = any(c.exists() for c in candidates)
            state = "unstaged (present, not git-added)" if on_disk else "absent (never generated)"
            problems.append((page_rel, r, state))

    print(f"checked {checked_pages} page(s), {checked_refs} asset ref(s) "
          f"[{'all md' if args.all else 'nav-published only'}]")
    if known_fakes:
        print(f"\nKNOWN GAP — {len(known_fakes)} published figure(s) are still placeholder cards:\n")
        for page_rel, ref, asset_rel in known_fakes:
            print(f"  {asset_rel}  (in {page_rel})")
        print("\nThese are grandfathered in KNOWN_PLACEHOLDERS and do not fail the build. They "
              "still owe a real capture — re-run them on hardware that can produce it, then "
              "delete their entries.")

    for entry in stale_placeholder_exceptions(root):
        print(f"\nNOTE — KNOWN_PLACEHOLDERS lists {entry}, which is no longer a placeholder "
              "(or no longer exists). Delete the entry.")

    if fakes:
        print(f"\nFAIL — {len(fakes)} published figure(s) are placeholder cards, not captures:\n")
        for page_rel, ref, asset_rel in fakes:
            print(f"  {asset_rel}")
            print(f"      in:    {page_rel} (as {ref})")
            print("      state: pixels match a capture harness's \"not available\" card")
        print("\nFix: re-run the capture on hardware that can actually produce it, or drop the "
              "figure from the page. Do not commit the card — an honest gap beats a fake capture.")

    if orphans:
        print(f"\nFAIL — {len(orphans)} capture fence(s) generate an asset the page never shows:\n")
        for page_rel, asset in orphans:
            print(f"  {asset}")
            print(f"      in:    {page_rel}")
            print("      cause: the fence declares it but has no `embed=true`, and no markdown "
                  "reference shows it")
        print("\nFix: add `embed=true` to the fence, or reference the asset with an ordinary "
              "![](...) line.")

    budget_ok = report_budget(root) and report_hand_images(root)
    if not problems:
        if fakes or orphans or not budget_ok:
            return 1
        if known_fakes:
            print(f"\nOK — every referenced asset is committed and shown "
                  f"({len(known_fakes)} known placeholder gap(s) above, not gating).")
        else:
            print("OK — every referenced asset is committed and shown, and none is a placeholder.")
        return 0

    print(f"\nFAIL — {len(problems)} referenced asset(s) not tracked in git:\n")
    for page_rel, ref, state in problems:
        print(f"  {ref}")
        print(f"      in:    {page_rel}")
        print(f"      state: {state}")
    print("\nFix: `git add` the asset (if present) or regenerate it, then commit.")
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
