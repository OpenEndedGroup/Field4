# Documentation capture freshness and determinism

Documentation verification has three independent requirements:

1. **Execution:** every declared capture completes successfully on its first attempt.
2. **Freshness:** every generated asset is invalidated when an input that affects it changes.
3. **Determinism:** two runs from the same commit and capture environment produce the same meaningful
   result.

A green docs build proves execution for the captures it actually ran. It proves freshness only for
inputs represented in the capture cache key, and it proves determinism only when two independent runs
are compared.

Some real captures require an external service or hardware and cannot honestly be recreated by the
ordinary docs runner. Their ownership lives in `dev_docs/docs_capture_owners.json`: the published
asset, page, real generator, strict regeneration command, and produced artifact are all declared
together. `docs_capture_audit.py --inventory` includes these component-owned captures, and the Python
tool gate rejects missing assets, pages, generators, page references, duplicate owners, and paths
outside the docs asset tree. A normal `--repeat 2` pass still covers only runner-managed captures;
run the component command in its required environment before replacing one of these assets.

## Build modes

Run docs through the repository wrapper so Markdown hooks, capture dependencies, and the Zensical
build use one environment:

```sh
FIELD_DOCS_RUNNER_PORT=9477 \
  uv run --project . --group docs python tools/build_zensical_docs.py
```

`FIELD_DOCS_RUNNER_MODE` controls capture selection:

| mode | contract |
| --- | --- |
| `never` | Build HTML and reuse existing assets. This does not verify captures. |
| `incremental` | Capture missing assets and assets whose known inputs changed. |
| `strict` | Invalidate captures when capture-runner code changes. |
| `always` | Recapture runnable declared captures. Protected hardware profiles remain retained unless selected and available; component-owned captures have separate commands. |

The docs runner owns its configured port for the complete invocation. It rejects a foreign or
source-stale Field process and manages the servers it starts. Incremental mode defaults to
continuing after an ordinary capture failure; strict and always modes stop by default. A continued
build is not a successful capture: inspect the failure summary and repair it. Verification
environment failures are recorded separately and make verification incomplete.

The determinism auditor is the deliberate exception to fail-fast traversal: it enables
continue-through-failure so one broken capture does not hide findings later in the corpus. Every
such fallback is recorded as `unknown-failed`, and the audit exits non-zero.

### Video timing

A docs video of a box, the editor or the window is frame-synchronous: the recorder steps
`AnimationClock` by `1 / fps` once per movie frame, however long the frame takes to paint. A clip
holds exactly `ceil(duration × fps)` consecutive Field frames, so host load changes how long the
capture takes and not what is in it. A box that reads any other clock is filmed at the wrong speed.

| What the box follows | How to film it |
| --- | --- |
| `AnimationClock`, `Frames.delay`, `three` turntables and `follow` cameras, FieldML `animate`, Mojo's `now()` | As it is |
| `System.nanoTime()` or `currentTimeMillis()` | Move the box to `AnimationClock` |
| A pattern, the audio engine, or another program or thread | `real-time=true` |
| A wall clock that times work and moves nothing | `wall-clock="<the reason>"` |

`tools/check_video_clocks.py` reads each video fence and the box code of its transcript, macro or
source box, and fails on a wall clock with neither attribute. `tools/test_docs_runner_real_time.py`
runs it. It reads the code a page names: it cannot see a clock inside a library call it has no
pattern for, so a new library that keeps its own time needs a line there.

A `real-time=true` recorder takes screenshots as fast as the host allows, stamps each one, and
gives every movie frame the picture nearest to it in time. Under load the clip is choppier, but its
speed holds. Record these one at a time, on a quiet machine.

Before the first frame the recorder relaunches the target, waits for preparation output to cross a
browser paint acknowledgement, and clears marker and output state. It then
[holds the movie for the box's picture](#what-a-film-opens-on).
Caret and CSS animation and the decorative WebGL background are off. The watchdog budget scales with
the required frame count, while a stuck output drain or a single screenshot stays bounded. Each
capture session has a fresh browser context, so compositor state cannot leak between scratch
documents. Ad-hoc backdoor recordings remain real-time unless `--frame-synchronous --restart-target`
is requested explicitly.

#### Clips refilmed on 2026-12-25

All 28 clips below followed a wall clock and were refilmed. The ratio is film speed over true speed, so
the old `multiply` played 1.9 times too fast.

| Clip | At true speed | Old clip | Old ratio | New clip | New ratio |
| --- | --- | --- | --- | --- | --- |
| `walk_on_spheres/coupled-merge` | 0.35 s a round | 0.1 s | 3.5 | 0.35 s | 1.0 |
| `pinwheel_calculator/multiply` | 12 s cycle | about 6.2 s | 1.9 | one cycle in the 12 s clip | 1.0 |
| `pinwheel_calculator/ripple` | 11 s cycle | 6.33 s | 1.74 | one cycle in the 11 s clip | 1.0 |
| `eigendrum/rhythm` | 4 s cycle | 2.65 s | 1.51 | 4.0 s | 1.0 |
| `gaussian_processes/conformal_alpha_sweep` | 6 s cycle | 4.2 s | 1.43 | turns back at 3.07 s | 1.0 |
| `gaussian_processes/coherent_in_time` | 4 s cycle | 3.33 s | 1.2 | one cycle in the 4 s clip | 1.0 |
| `fieldml_examples/animated_rose` | 4.19 s cycle | about 3.5 s | 1.2 | 4.16 s | 1.0 |
| `visualizers-sequencer-polar` | 2.0 s cycle | 2.0 s | 1.0, by luck | 2.0 s | 1.0 |
| `orca/duet` | 8 steps/s | 7.69 | 0.96 | 7.95 | 0.99 |
| `enigma/typing` | 1.4 s a key | 1.56 s | 0.90 | 1.4 s | 1.0 |
| `visualizers-sequencer` | 2.0 s cycle | 2.35 s | 0.85 | 2.0 s | 1.0 |
| `keyframe_editor/playback` | 4.0 s cycle | 4.8 s | 0.84 | 4.0 s | 1.0 |
| `dmx_lighting/animate_wave` | 3.14 s cycle | 3.73 s | 0.84 | 3.13 s | 1.0 |
| `visualizers-gesture` | 2.0 s cycle | 2.4 s | 0.83 | 2.0 s | 1.0 |
| `messagePassing` | 0.15 s a hop | about 0.194 s | 0.77 | 0.15 s | 1.0 |
| `manchester_baby/running` | 20 updates/s | 10 | 0.5 | 20 | 1.0 |
| `wfc_examples/collapse` | 20 updates/s | about 9.8 | 0.49 | 20 | 1.0 |
| `walk_on_spheres/one-walk` | 25 walks/s | 10 | 0.4 | 25 | 1.0 |
| `mojo/orbit` | 1 s/s | not measured | | 1.0 s/s | 1.0 |
| `lp_curves_3d/turning_fan` | 12 s a turn | not measured | | 11.93 s | 1.0 |
| `sonic_pi/line_activity` | 2 s for two bass notes | not measured | | 2.0 s | 1.0 |

Two have nothing that repeats to measure: `temporal_memory/dance_film`, which now steps by the film's
clock, and `eigendrum/play`, filmed in real time.

The five `python_cv/` clips have no true speed. A `Pipeline` over a movie file does not keep that movie's
rate: it reads the next frame as soon as the detectors finish the last. The films show what the box did
on a loaded machine: `kiki_face` ran about four times faster than its 25 fps source, an earlier take of
`machines_motion` at about 0.7 of it, `first_look` at 0.4, `serpentine` at about half, and `muybridge_trails` looped in
0.87 s instead of 0.75 s. On a quiet machine they would run faster.

The host's load average was high throughout. By clip filmed in real time: `dmx_lighting` 45,
`eigendrum` 36, `orca` 30, `python_cv` 38 to 42, `sonic_pi` 67, `messagePassing` 23.

An incremental build keeps a clip that is already on disk. To refilm one, delete its `.mp4` under
`public/docs/assets/`, then build its page. `FIELD_DOCS_SOURCE_REFS=off` keeps edited library sources
from recapturing anything else:

```bash
FIELD_DOCS_SOURCE_REFS=off FIELD_DOCS_RUNNER_MODE=incremental uv run --project . --group docs python \
  tools/build_zensical_docs.py --page enigma.md
```

The build also refreshes stale `web_publications/`; restore those from git if they are not what you changed.

A box that waits with `if (now - last > 0.35) last = now` loses up to a movie frame each time, so it films
slow: 0.40 s a round at 10 fps. Add the interval instead: `last += 0.35`.

`physics/cloth_grab.png` was recaptured too. It predated the change to the cloth's curvature force
(87577992e7): the sheets hang a little differently, and the comparison it makes is the same.

The two clips with a rendered soundtrack are in step: the picture in
`chain_drawn_score/playheads-timeline.mp4` runs 30 ms behind its sound, and the touch-downs in
`chain_creature_footfalls/walk.mp4` appear within about one 50 ms movie frame of their hits.

### What a film opens on

A page shows a film's first frame as its poster. The recorder holds the first frame, and the film's clock, for:

- every panel that held a picture in the preparation run: a drawing, an image, a canvas, a video or a frame.
  A 3D view counts once its scene has arrived. A panel of controls or of text is not a picture;
- the channel the fence names in `wait-output-channel`. That is often the caption beside the picture (`stats` in
  `implicit_cloth_drape`), so it is waited for as well as the pictures, not in place of them.

A box that drew no picture starts on any panel that is not only controls.

| While | The film waits at most |
| --- | --- |
| the box has drawn nothing | 120 ticks of the run loop, or 20 seconds |
| something is there, but another picture is missing | 10 more ticks |
| everything is there, but the same as in the last run | 10 ticks: some boxes draw the same thing every run |

A film that starts without its picture says so: `captureWarnings` in the result of `record-box`, and
`Field docs runner film warning` in the log of a docs build. `real-time=true` films and films of the editor do not wait.

The box runs while the film waits, and `AnimationClock` stands at zero. So a box that crashes when its first pass comes
at time zero is filmed as an empty panel, with the warning: `torn_sheet` asked for a ball it had not dropped yet.

`tools/check_film_openings.py` lists the committed films that open empty, and `--sheet` draws their first frames beside
those a second later:

```bash
uv run --project . --group docs python tools/check_film_openings.py --all --sheet /tmp/openings
```

The score looks only at what changed in the first second, so read it with the sheet. A film that opens on one brush
stroke and adds another scores as empty.

On 27 December 2026, over the 157 films of boxes and windows:

| Films that open without their picture | Before | After 18 were filmed again |
| --- | --- | --- |
| all | 105 of 157 | 87 of 157 |
| with a 3D view, controls or a named channel | 45 of 84 | 27 of 84 |

Those 27 are 13 in `spatial_rules`, 5 in `spectral_geometry`, 4 in `evolving_creatures`, 2 in `physics` (`slinky_walk`,
`slinky_escalator`), and `explainer_mojo/reaction`, `manim/loop` and `chain_drawn_paint/steps`. The other 60 have one
panel. None of them has been filmed again since the wait changed, except `steps` (below).
`tour_gpu_graphics/spiral-panel` keeps its `macos-electron` capture, and a film that rightly opens on nothing belongs in
`OPENS_EMPTY` in the script.

Compare a new film with the old one along its length, and compare their sizes. The frame is measured once, on the
preparation run, so a box whose panel grows later can be cut off: `chain_drawn_paint/steps` starts on a wide canvas and
moves to a taller one, and its new film lost the bottom of the meadow. The old film was put back.

## Cache coverage

The capture digest currently includes:

- fence code and capture options;
- page path and block index;
- the docs-hook script version and fixed runner-source digest;
- declared bulk-gallery scene inputs;
- referenced macro/transcript contents;
- directly attributable source references found in fence code;
- the same attribution over the box code of the fence's `transcript=` / `macro-file=`, or of its
  `source-box=`, plus that source box's sidecar files.

This gives incremental builds useful direct-source coverage, but it is not a complete dependency
graph. An `always` build bypasses the cache for captures it can run; protected profiles and
component-owned captures still require their own supported environments.

### Source reached through a transcript

A capture whose boxes live in a transcript usually has a fence of one comment line. `setup_source_files`
in `public/docs_hooks.py` parses the transcript, takes the code its boxes and operations run, and maps
the names in it to source files with the rule a fence's own code uses: a name counts only if one
file declares it. `kotlin_names_only` first drops what is not a reference: comments, string text,
import package paths, and names the box declares itself. Shader properties are skipped, because the
index is Kotlin only.

The result is its own cache key, `setupRefsDigest`. A cache written before 2026-12-22 has no such key
and adopts it once without a capture; its `sourceRefsDigest` is still compared, so an edit to source the
fence names itself is recaptured in the same build.

### A checkout with no cache

`public/.field-docs-runner-cache.json` is untracked, so a new worktree starts without one and
incremental mode adopts each committed asset as current. Until 2026-12-22 it did so even when the
branch had already edited the source. That is how `gpu-rd-gallery.png` stayed old on 2026-12-21: the
cache was created 77 seconds after the edit was committed, and the fence already reached the edited
file, by a name in its comment.

`edited_since_capture` now asks git before adopting. If a file the fence reaches (its own names, the
page's `capture-sources`, its transcript) differs from the merge base with `main`, and the branch has
not recaptured the asset since, the asset is captured. The log names the file:

```text
Field docs runner not adopting …/fline_measure.png: this branch edited …/FLineMeasure.kt (through …/fline_measure.yaml) after it was captured
```

This makes the first incremental build in a new worktree expensive when the branch has edited a widely
used file. Of the 2,287 runner fences, an edit to `outputs.kt` reaches 745, to `boxImports.kt` 684 and
to `FLine.kt` 366. Run the `--plan` command below first to see the count for your own edit. If the edit
cannot change the figures, build with `FIELD_DOCS_SOURCE_REFS=off`, which turns both checks off, and
recapture any page you are unsure of with `always --page`.

### Measuring it

```sh
uv run --project . --group docs python tools/docs_capture_audit.py --plan \
  --touched src/jvmMain/kotlin/afield/geometry/path/FLineMeasure.kt
```

lists the fences an edit would recapture, without a JVM, and marks those reached `(through …)` a
transcript. On 2026-12-22, over all 2,287 runner fences, page `capture-sources` included:

| | before | after |
| --- | ---: | ---: |
| fences reaching at least one source file | 2,244 | 2,244 |
| files per fence, mean / max | 6.34 / 53 | 7.39 / 53 |
| the 371 transcript fences: files per fence, mean / max | 3.64 / 23 | 10.07 / 38 |
| transcript fences reaching nothing except `DocumentToTranscript.kt` | 53 | 6 |
| fences recaptured by an edit to `alife_reaction_diffusion_gpu.kt` | 8 | 9 |

The first row does not move because every transcript fence already "reached" `DocumentToTranscript.kt`:
the fence's code carries a comment with the transcript's path, and `transcripts` is a symbol in that
file. The fourth row is the one to watch. 313 fences reach files they did not before.

### What it still misses

- **A name declared in more than one file** is dropped (3,671 of 24,131 names). 1,081 fences call at
  least one function declared in exactly two files.
- **Helpers one call deeper.** Following names one file further takes the mean from about 7 files a
  fence to about 110, so this stays with `capture-sources` and `docs_capture_audit.py`.
- **Resource files.** 1,340 fences reach a Kotlin file that names a `.glsl`, `.js`, `.html` or `.css`
  file under `src/`; an edit to the resource alone is not seen.
- **Names that coincide.** `println`, `toInt` or `maxOf` in a box count as Field's own function of
  that name when one file declares it, which costs needless recaptures.
- **A fence edited before a worktree's first build.** With no cache there is nothing to compare the
  fence's code or options with, and the committed asset is adopted. Use `always --page`.

## Two-run determinism audit

Use the production capture path twice from one unchanged commit:

```sh
uv run --project . --group docs python tools/docs_capture_audit.py \
  --repeat 2 --port 9540
```

The auditor stores both runs under `.field-backdoor/docs-audit/`, restores tracked capture assets,
and compares each run with both `HEAD` and the other run. A page-scoped invocation reports only that
page:

```sh
uv run --project . --group docs python tools/docs_capture_audit.py \
  --page functions_examples --repeat 2 --port 9540
```

For the video determinism gate, skip still and audio captures and compare decoded frames directly:

```sh
uv run --project . --group docs python tools/docs_capture_audit.py \
  --media video --repeat 2 --port 9540
```

Keep the audit commit and capture environment fixed for both passes. Do not move `HEAD` during the
audit. A dedicated worktree is convenient but not required; the runner owns its port and process,
and each scratch document owns a fresh browser context. Other Field instances and worktrees can
compete for CPU/GPU resources and increase wall time, but they do not choose simulation timestamps or
which Field frames enter a frame-synchronous movie. Avoid them when audit throughput matters. The
auditor records its starting commit and aborts if `HEAD` changes.

Verdicts have the following current meaning:

| verdict | meaning |
| --- | --- |
| `identical` | The meaningful content agrees. Video cadence must match; frames may be exact or meet the per-frame SSIM floor described below. Container bytes may differ. |
| `jitter` | Pixel differences remain inside the deliberately small antialiasing tolerance. |
| `stale*` | The runs reproduce one another but not the committed asset. |
| `suspect` | One run differs meaningfully; a second observation is required. |
| `unknown-failed` | The capture did not complete, so no freshness claim is possible. |
| `nondeterministic*` | The two runs disagree meaningfully. |
| `unstable` | At least one run matches the committed asset, but the two runs disagree meaningfully. |
| `new` | The capture has no committed comparison asset. |

`stale*`, `suspect`, `unknown-failed`, `nondeterministic*`, and `unstable` are findings and produce a
non-zero exit. `jitter` is the only tolerated run-to-run pixel difference. Its threshold exists for
rasterizer antialiasing noise, not for changed geometry, labels, dimensions, text, or timing.

MP4 and MOV comparisons decode each movie to cadence metadata plus an ordered RGB `framemd5`
sequence. Different container bytes with identical decoded timing and frames are `identical`. When
frame hashes differ, the audit computes SSIM per corresponding frame and accepts the pair only when
every frame is at least `0.995`; the post-fix visualizer canary's benign codec/raster differences
measured `0.999165` or better. Missing/reordered frames, cadence changes, and structure below that
floor remain semantic video findings. Opaque binary formats such as WAV, EXR, and GLB retain the
`*-binary` verdicts.

## Interpreting results

- Do not adopt a generated asset merely because it differs from `HEAD`; first determine whether the
  difference is a reproducible code change or capture-environment drift.
- Do not turn a nondeterministic verdict green by selecting the run that happens to match `HEAD`.
- Route elapsed-time animation through `AnimationClock`; it is monotonic wall time interactively and
  exact `frameIndex / fps` time during frame-synchronous capture.
- Fix dimension changes by waiting for the owning DOM/output layout condition, not by adding sleep.
- Inspect images and decoded video frames before committing regenerated media.

## Known-stale committed assets

Assets whose published form is known not to match what the page or the code now says, each with
the evidence that settled it. A capture whose staleness is only recorded in a commit message is
not findable — `91ecd5b69` says "THE TWO FIGURES ARE NOT RECAPTURED" in its own body and both were
still stale ten days later — so they are collected here instead. Delete a row when the asset is
re-rendered, not when someone intends to.

| asset | page | what is wrong | since |
| --- | --- | --- | --- |
| `forth_examples/visualization_helpers.png` | `forth_examples.md` | the 948×2340 image still has large empty panel areas, despite `trim=true` | first reported 2026-09-13; inspected 2026-12-03 |
| `fieldml_examples/viz_record_interop.png` | `fieldml_examples.md` | the current 825×510 image shows the record values, but clips the sparkline at the right edge | first reported 2026-09-23; inspected 2026-12-03 |

The twelve `fabricate-*.png` figures were re-rendered in `2635daba2` and later inspected; see
[the row-order evidence](CAPTURE_ROW_ORDER.md). The current Datalog `box_why.png` and Forth
`variables_and_output_channels.png` were inspected on 2026-12-03: the former shows its first line
and derivation and is embedded; the latter shows the current output text and both panels.

Sizes above are `PIL.Image.open(...).size` on the committed file, not what a fence requests.

## Current video acceptance audit

The first complete audit of the frame-synchronous video contract ran on 2026-08-03 from the working
tree based on `08cf87eba32bdc8fe88c695b4a8162d4a6d2c6ed`:

```sh
uv run --project . --group docs python tools/docs_capture_audit.py \
  --media video --repeat 2 --port 9577 --allow-dirty
```

Run 1 completed in 534.7 seconds and regenerated all 22 declared videos with zero capture failures.
Run 2 completed in 513.2 seconds and regenerated all 22 with zero failures. Decoded cadence and
ordered RGB frames agreed across runs for every video; there were no `unknown-failed`,
`nondeterministic`, or `unstable` results.

| verdict | count |
| --- | ---: |
| `stale` | 22 |

`stale` here means the current capture is reproducible but differs from the old committed movie. It
is not a flaky result. After review, this 22-video reproducible set replaced the old committed
movies. Future video changes should pass the same two-run decoded-frame gate before adoption.

## Pages that depend on source their fences do not name

The per-fence digest hashes the source files whose symbols a fence's code, or its transcript's box
code, names directly. A figure
that changes when some other file changes — a helper reached through another call, a bridge in a
different package — needs the page to say so:

```markdown
<!-- capture-sources: src/jvmMain/kotlin/afield/graphics/scene/MeshFromDisk.kt src/jvmMain/kotlin/afield/geometry/mesh/ -->
```

Repo-relative paths, whitespace-separated; a trailing `/` means every `.kt` beneath it. Every capture
on the page then folds those files into its `sourceRefsDigest`, so `incremental` and `strict`
re-run it after an edit there (`page_capture_sources` in `public/docs_hooks.py`,
`tools/test_docs_hooks_capture_sources.py`).
