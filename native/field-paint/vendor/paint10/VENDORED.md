# claude-paint's `paint` crate, vendored: engines 7 to 10

This directory is `crates/paint` of [claude-paint](https://github.com/aliceisjustplaying/claude-paint),
by alice ([@aliceisjustplaying](https://github.com/aliceisjustplaying); MIT, `LICENSE`; third-party
notices in `THIRD_PARTY_NOTICES.md`), at upstream commit
`1aa656777c8cc961821748d09154ba02342dafcc` (engines 1 to 5 and 7 to 10; upstream's new paintings use
10), plus Field's additions.

It is built by `native/field-paint/engine10` into `libfield_paint10_jvm`, for canvases of engines 7 to
10. Engines 1 to 5 stay with the older copy in `../paint` and its own library: this crate still names
those numbers, but mixes their paint with its new pigment mixer, so it would neither repaint nor
reopen what Field has already painted with them.

Copied: `Cargo.toml` and `src/` of `crates/paint`, and the repository's `LICENSE` and
`THIRD_PARTY_NOTICES.md`. Also copied, because the crate's own unit tests read them:
`crates/paint/tests/support/image_tolerance.rs`, `tests/golden_scene.png`,
`tests/golden_scene.platform` and `tests/plough_volume_cure.png`; and the repository's
`scripts/pigment_data/revigo/` (the measured oil-paint spectra the mixer was built from, CC0, its
`LICENSE` beside it) as `pigment_data/revigo/`. The tables compiled into `src/mixer/` also draw on two
other measured sets, whose attributions and licences are in `pigment_data/bath00183/` and
`pigment_data/hyperspectral-pigments/`. Not copied: the rest of `crates/paint/tests`,
`examples` and its `Cargo.lock` (`native/field-paint/engine10/Cargo.lock` pins the dependencies).
Upstream no longer has a `build.rs`.

Upstream replaced Mixbox (CC BY-NC 4.0, non-commercial only) with its own pigment mixer, MIT, built
from measurements of real paint (`src/mixer.rs`), so this crate does not depend on Mixbox. The copy in
`../paint` still does.

Upstream's own unit test `bristle::knife_skim::a_skimming_knife_keeps_its_light_on_wet_dark_paint`
fails at this commit, with or without Field's hooks.

## Field's changes

Everything Field adds lives under `src/field/` (`paint::field`): it is Field's code, not alice's, and
its bugs are Field's. Upstream files are changed only by these hooks:

- `src/lib.rs`: `pub mod field;`, after `pub mod surface;`.
- `src/bristle.rs`: fields widened to `pub(crate)` so `field` can read and rebuild tools — `Held`'s
  `shows_solvent`, `shows_oil`, `shows_packing`, `model`; `Knife`'s `vol`, `solvent`,
  `lat`, `hide`, `cure`, `shows_packing`, `spectral_films`, `model`; and `DRY_TH` (below).
  (`Bristle`'s fields and `exchange`, `cohesion` and `feed`, which the segmented brush
  `field::bristles` uses, are `pub(crate)` upstream now.)
- Dials past their range: Field refuses only values that would break the simulation, not values
  outside the range a dial is meant for, so a brush or paint can be set past it.
  - `src/bristle.rs`, `Tool::validate`: only `width > 0` and `bristles >= 1` are checked (and
    every value finite); the 0..1 ranges of stiffness, pickup, push and point, and the signs of
    length, lay, splay and ragged, are no longer refused.
  - The plough, in `src/bristle.rs` `exchange` and `src/engine7/exchange.rs`: a hair moves at most
    the paint under it (`.min(v)`), so a push past 1 cannot leave negative paint behind.
  - `src/wet.rs`, `Paint::with_thinner`: any finite share, not clamped to 0..0.95.
  - Clumping, in both `exchange`s, and `src/surface.rs`, `rheology_at`: paint stiffness past 1
    keeps acting (fewer, wider clumps; a stiffer paste that levels less), capped at 10 in the
    rheology where its exponentials would overflow; a clump's deposit is kept from going negative.
  - `src/field/tool_checks.rs`, `invalid_tools_are_rejected`: what is still refused, and what is
    not (upstream's own version of the test went with the trimming of its `tests.rs`).
  Within the old ranges every engine paints exactly as upstream does.

- Stereo pairs (two canvases, one per eye, whose noise corresponds):
  - `src/canvas.rs`, `Canvas`: `stroke_noise` and `stroke_arc` fields (set through
    `Canvas::set_stroke_noise` / `set_stroke_arc` in `src/field/mod.rs`), taken by the next stroke.
  - `src/bristle.rs`: `Surf` gains `noise`, `arc`/`arc_n` and `travel`. `drag` and `touch` set
    `noise` from `stroke_noise`; `drag` hands the stroke's world arc to `drag_on`, which keys the
    hand's drift and breathing, the bristles' wander and the pressure profile on it and sets
    `travel` (world per canvas length) for `exchange`. `exchange` scales a step's travel by it, and
    with a world arc lays `dep / travel` while the hair loses `dep` (same thickness at matching
    places in either eye). Stiff paint's clumping hashes `noise` instead of the stroke id.
  - `src/engine7/exchange.rs`: the same in engine 7's exchange (both travels, `dep / travel`, the
    hair's loss, clumping on `noise`, tacky paint's grab on the warp), so an engine 7 canvas paints
    stereo pairs as engine 5 does.
  - `src/bristle.rs`, `Canvas::knife`: the tears' seed from `stroke_noise`; the pressure profile,
    tears and leading edge along the world arc.
  - `src/rag.rs`, `rag_wipe3` and `pad3`: `Seg` gains `ws`/`wk`; the pad's wander, pressure, frayed
    sides and creases along the world arc.
  - `src/field/bristles.rs`, `stroke` (the brush of moving hairs): takes the world arc per sample
    and sets `Surf::travel` for each substep's `exchange` from the sample window it is in.
  - The warp (`src/field/warp.rs`, new): `src/canvas.rs`, `Canvas` gains `warp`; `src/bristle.rs`,
    `Surf` gains `warp` (set in `surf()`), and both `exchange`s key tacky paint's grab
    (`drying::stick`) on the warped place; `src/graphite.rs`, `Canvas::draw` keys the lead's grain
    on it. `Canvas::warp_ground` and `Water::warp_sheet` resample a fresh ground and sheet.
  - `src/graphite.rs`: `hand_line_world` and `sketch_marks_world` (the old functions call them with
    no world arc).
  - `src/pastel.rs`, `Canvas::stick_stroke`: takes both. With a noise key each step's crumbs are
    drawn from the key and the step's place along the world arc. `warp_ground` resamples the
    paper's fine tooth (`micro`) with the rest of the ground.

- Dry bristles on the tooth: `src/bristle.rs`, `Tool` gains `tooth` (0 in every preset); in both
  `exchange`s, as a bristle dries, the height it reaches down to by pressure is drawn up toward
  `DRY_TH` (just above the ground's local median) and its push falls, both by `tooth` times its
  dryness. At 0, exactly as before.

- Fold, press and rub (`src/field/squish.rs`, new): `Canvas::fold_press`, `press_peel`, `rub_wet`
  and `wet_mm3` move the wet layer (`Wet::vol`, `lat`, `hide`, `cover`; a plate scales `solv`)
  through upstream's `mix_into`, so a pixel's pigment parts travel with its paint, and touch no
  upstream file. (`rub_wet` was `rub` until upstream's pastel took `Canvas::rub`.) Method after
  Dan Fountain's "Fold & Squish" write-up; no code from it.

- Blowing (`src/field/fingers.rs`, new): `Canvas::blow`, a jet of air that pushes the wet layer
  (`vol`, `lat`, `hide`, `cover`; scales `solv`) into viscous fingers grown by the dielectric
  breakdown model (`Hele`), drawn along their growth segments at a caller-set width. Uses
  `squish.rs`'s `move_paint`, `spread_pressed` and `mm3_per_coat_px` (made `pub(crate)`). Touches no
  upstream file.

- Kept tools (`src/field/state.rs`): `FPB2`, `FPK2` and `FPR2` write a paint's latent whole (its
  colour, its pigment parts and its retained layers, as `checkpoint.rs` keeps a pixel's), all ten
  properties, the brush's and knife's flags, and which model's latents they are (engines 7 and 8, 9,
  or 10). Version 1, `../paint`'s, is refused.

- Pigments (`src/field/mod.rs`): `Canvas::wet_parts_at`, the tubes in the wet paint at a place.

- Colours that thin as themselves (`src/mixer/rgb10.rs`): engine 10 paints a colour with at most five
  pigments that show it in a full coat. Upstream picks them by their coefficients alone, and a near black
  comes out as red, green and blue pigments that cancel only when thick: its glazes are mauve, and
  `rgb(0, 0, 0)`'s are pink. `mixer::hold_thin_films(true)` also holds the fit to the colours of thin
  films, and keeps the best of upstream's fit and two of those. Off by default, and Field's library turns
  it on (`engine_of` in `../../src/tools.rs`). `fit` is upstream's `encode`, its selection moved to `stand_in`.

- What Field's wrapper uses and upstream has dropped, in `src/field/mod.rs`: `Style::oil_red_ground`,
  `hatch_marks` (over `hatch_marks_graded`) and `mix_ks`.

- `src/field/clumping_before.rs` pins the moving hairs at `clumping` 0 to this crate's own digests, not
  `../paint`'s: the engines round differently and moving hairs amplify it, by as much as changing the
  load by 1e-7 does.

- Test data: `src/style.rs`, `src/mixer.rs` and `src/mixer/calibration.rs` read
  `pigment_data/revigo/` beside `Cargo.toml` instead of upstream's `../../scripts/pigment_data/`.

## Taking a newer upstream

Merge, don't copy. Build a scratch repository with three commits — upstream's `crates/paint` (and
`LICENSE`, `THIRD_PARTY_NOTICES.md`) at the commit named above, then this directory, then upstream's
at the new commit as a branch off the first — and `git merge` the new commit into this directory's
(diff3 conflict style). Upstream's commit is in its history, so the merge base is real. Then:

- check each hook above against what the merge produced, whether or not it conflicted (upstream
  may have widened a field itself, or moved or deleted the code a hook sat in);
- mirror any change to `bristle::exchange` in `engine7::exchange` (engine 7 reimplements it);
- copy the test fixtures and `pigment_data` again, and repoint the test-data includes;
- update the commit here, then build and test:

```bash
cargo test --release --manifest-path native/field-paint/vendor/paint10/Cargo.toml --target-dir build/field-paint-tests --lib
./gradlew checkPaintTests
```

`checkPaintTests` includes `LegacyPaintFixturesTest`, which only `../paint` can satisfy; leave that copy
and its library alone. With every dial of Field's at its default this crate paints bit for bit as
upstream does, on every engine: a merge should keep that true.

A new upstream engine number is a new behaviour, not a fix to an old one: keep `engine = N` canvases
painting as they did where upstream does (upstream gates its changes on the canvas's engine, and so
must anything here).
